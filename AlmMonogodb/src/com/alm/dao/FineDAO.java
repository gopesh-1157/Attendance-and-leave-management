package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;

/**
 * FineDAO — tracks leave fine payments per student per semester.
 *
 * Collection: leave_fines
 * Schema:
 * {
 *   studentId       : String,   // ObjectId hex
 *   academicYear    : String,   // "2024-25"
 *   semester        : int,
 *   totalLeaveDays  : int,      // recomputed from LeaveDAO on each update
 *   excessDays      : int,      // totalLeaveDays - FINE_FREE_DAYS (0 if <= threshold)
 *   fineAmount      : double,   // INR
 *   paidAmount      : double,   // cumulative amount paid so far
 *   status          : String,   // "NO_FINE" | "PENDING" | "PARTIAL" | "PAID" | "WAIVED"
 *   raisedAt        : long,     // epoch ms when fine was first raised
 *   lastUpdatedAt   : long,
 *   paidAt          : long,     // epoch ms of full payment (null until PAID)
 *   collectedBy     : String,   // staff userId who collected payment
 *   waivedBy        : String,   // HOD/Admin who waived
 *   waivedReason    : String
 * }
 */
public class FineDAO {

    public static final String STATUS_NO_FINE = "NO_FINE";
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_PARTIAL = "PARTIAL";
    public static final String STATUS_PAID    = "PAID";
    public static final String STATUS_WAIVED  = "WAIVED";

    /** Must match LeaveDAO.FINE_FREE_DAYS and FINE_PER_DAY */
    public static final int    FINE_FREE_DAYS = 10;
    public static final double FINE_PER_DAY   = 200.0;

    private final MongoCollection<Document> col;
    private final AuditLogDAO auditDAO;
    private final NotificationDAO notifDAO;

    public FineDAO() {
        col      = MongoDBConnection.getInstance().getDatabase().getCollection("leave_fines");
        auditDAO = new AuditLogDAO();
        notifDAO = new NotificationDAO();
    }

    // ── Upsert / recalculate ──────────────────────────────────────────────────

    /**
     * Creates or updates the fine record for a student in a given semester.
     * Call this whenever a leave request is approved for that student.
     *
     * @param studentId     ObjectId hex.
     * @param academicYear  e.g. "2024-25".
     * @param semester      1–8.
     * @param totalLeaveDays Total approved leave days computed by LeaveDAO.getFineBreakdown().
     * @param raisedBy      userId of whoever triggered the recalculation (usually the HOD).
     */
    public void upsertFine(String studentId, String academicYear, int semester,
                            int totalLeaveDays, String raisedBy) {
        int    excessDays  = Math.max(0, totalLeaveDays - FINE_FREE_DAYS);
        double fineAmount  = excessDays * FINE_PER_DAY;
        String newStatus   = excessDays == 0 ? STATUS_NO_FINE : STATUS_PENDING;
        long   now         = System.currentTimeMillis();

        Document existing = col.find(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("semester",     semester)
                )
        ).first();

        if (existing == null) {
            // Create new fine record
            Document doc = new Document()
                    .append("studentId",      studentId)
                    .append("academicYear",   academicYear)
                    .append("semester",       semester)
                    .append("totalLeaveDays", totalLeaveDays)
                    .append("excessDays",     excessDays)
                    .append("fineAmount",     fineAmount)
                    .append("paidAmount",     0.0)
                    .append("status",         newStatus)
                    .append("raisedAt",       now)
                    .append("lastUpdatedAt",  now);
            col.insertOne(doc);

            if (excessDays > 0) {
                auditDAO.log(AuditLogDAO.ENTITY_FINE, doc.getObjectId("_id").toHexString(),
                        AuditLogDAO.ACTION_CREATED,
                        null, "PENDING ₹" + String.format("%.0f", fineAmount), raisedBy,
                        "Raised after " + totalLeaveDays + " approved leave days");
            }
        } else {
            String oldStatus = existing.getString("status");
            // Don't downgrade a PAID or WAIVED fine
            if (STATUS_PAID.equals(oldStatus) || STATUS_WAIVED.equals(oldStatus)) return;
            // Preserve PARTIAL status — student already started paying
            if (STATUS_PARTIAL.equals(oldStatus) && excessDays > 0) newStatus = STATUS_PARTIAL;

            col.updateOne(
                    Filters.eq("_id", existing.getObjectId("_id")),
                    Updates.combine(
                            Updates.set("totalLeaveDays", totalLeaveDays),
                            Updates.set("excessDays",     excessDays),
                            Updates.set("fineAmount",     fineAmount),
                            Updates.set("status",         newStatus),
                            Updates.set("lastUpdatedAt",  now)
                    )
            );

            if (!oldStatus.equals(newStatus)) {
                auditDAO.log(AuditLogDAO.ENTITY_FINE,
                        existing.getObjectId("_id").toHexString(),
                        AuditLogDAO.ACTION_STATUS_CHANGED,
                        oldStatus, newStatus, raisedBy,
                        "Fine recalculated: " + totalLeaveDays + " days, ₹" +
                                String.format("%.0f", fineAmount));
            }
        }
    }

    // ── Payment recording ─────────────────────────────────────────────────────

    /**
     * Records a payment against a student's fine.
     * Automatically transitions status from PENDING → PARTIAL → PAID.
     *
     * @param fineId      ObjectId hex of the fine document.
     * @param amount      Amount paid in this transaction.
     * @param collectedBy Staff userId collecting the payment.
     * @param receiptNo   Optional receipt / transaction reference number.
     */
    public void recordPayment(String fineId, double amount,
                               String collectedBy, String receiptNo) {
        Document fine = col.find(Filters.eq("_id", new ObjectId(fineId))).first();
        if (fine == null) throw new IllegalArgumentException("Fine record not found: " + fineId);

        String status = fine.getString("status");
        if (STATUS_PAID.equals(status))   throw new IllegalStateException("Fine is already fully paid.");
        if (STATUS_WAIVED.equals(status)) throw new IllegalStateException("Fine has been waived.");
        if (STATUS_NO_FINE.equals(status))throw new IllegalStateException("No fine applicable.");

        double fineAmt    = fine.getDouble("fineAmount");
        double alreadyPaid= fine.getDouble("paidAmount") != null ? fine.getDouble("paidAmount") : 0.0;
        double newPaid    = alreadyPaid + amount;
        if (newPaid > fineAmt + 0.01)
            throw new IllegalArgumentException(
                    String.format("Payment ₹%.0f exceeds outstanding ₹%.0f.", amount, fineAmt - alreadyPaid));

        String newStatus = newPaid >= fineAmt - 0.01 ? STATUS_PAID : STATUS_PARTIAL;
        long   now       = System.currentTimeMillis();

        col.updateOne(
                Filters.eq("_id", new ObjectId(fineId)),
                Updates.combine(
                        Updates.set("paidAmount",    newPaid),
                        Updates.set("status",         newStatus),
                        Updates.set("collectedBy",    collectedBy),
                        Updates.set("lastUpdatedAt",  now),
                        STATUS_PAID.equals(newStatus)
                                ? Updates.set("paidAt", now) : Updates.set("lastUpdatedAt", now)
                )
        );

        auditDAO.log(AuditLogDAO.ENTITY_FINE, fineId,
                AuditLogDAO.ACTION_FINE_PAID,
                STATUS_PENDING, newStatus, collectedBy,
                "Paid ₹" + String.format("%.0f", amount) +
                        (receiptNo != null ? ", Receipt: " + receiptNo : ""));
        
        notifDAO.create(fine.getString("studentId"), "Payment of ₹" + String.format("%.0f", amount) + " towards your leave fine has been recorded.", NotificationDAO.TYPE_FINE);
    }

    /**
     * Waives a fine entirely (HOD/Admin authority).
     *
     * @param fineId   ObjectId hex.
     * @param waivedBy HOD or Admin userId.
     * @param reason   Mandatory reason for waiver.
     */
    public void waiveFine(String fineId, String waivedBy, String reason) {
        if (reason == null || reason.isBlank())
            throw new IllegalArgumentException("Waiver reason is required.");

        Document fine = col.find(Filters.eq("_id", new ObjectId(fineId))).first();
        if (fine == null) throw new IllegalArgumentException("Fine record not found.");
        if (STATUS_PAID.equals(fine.getString("status")))
            throw new IllegalStateException("Cannot waive a fine that has already been paid.");

        col.updateOne(
                Filters.eq("_id", new ObjectId(fineId)),
                Updates.combine(
                        Updates.set("status",        STATUS_WAIVED),
                        Updates.set("waivedBy",      waivedBy),
                        Updates.set("waivedReason",  reason),
                        Updates.set("lastUpdatedAt", System.currentTimeMillis())
                )
        );

        auditDAO.log(AuditLogDAO.ENTITY_FINE, fineId,
                AuditLogDAO.ACTION_STATUS_CHANGED,
                fine.getString("status"), STATUS_WAIVED, waivedBy, reason);
                
        notifDAO.create(fine.getString("studentId"), "Your leave fine has been waived.", NotificationDAO.TYPE_FINE);
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /** Fine record for a specific student+semester. Returns null if none. */
    public Document findForStudent(String studentId, String academicYear, int semester) {
        return col.find(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("semester",     semester)
                )
        ).first();
    }

    /** All fine records for a student across semesters, newest first. */
    public List<Document> findAllForStudent(String studentId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(Filters.eq("studentId", studentId))
                .sort(Sorts.descending("academicYear", "semester")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** All PENDING/PARTIAL fines in a department for the HOD overview. */
    public List<Document> findPendingFinesByDept(String departmentId) {
        // We join via the users collection in the service layer;
        // here we return all unpaid fine records and let the caller filter by dept.
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.in("status", STATUS_PENDING, STATUS_PARTIAL)
        ).sort(Sorts.descending("fineAmount")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** Count of outstanding fines for a student (sum of unpaid amounts). */
    public double totalOutstanding(String studentId) {
        List<Document> records = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("studentId", studentId),
                        Filters.in("status", STATUS_PENDING, STATUS_PARTIAL)
                )
        ).iterator()) {
            while (cur.hasNext()) records.add(cur.next());
        }
        return records.stream()
                .mapToDouble(d -> {
                    double fine = d.getDouble("fineAmount") != null ? d.getDouble("fineAmount") : 0.0;
                    double paid = d.getDouble("paidAmount") != null ? d.getDouble("paidAmount") : 0.0;
                    return fine - paid;
                })
                .sum();
    }
}