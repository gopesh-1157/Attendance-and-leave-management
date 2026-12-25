package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * AttendanceCorrectionDAO — manages the attendance correction request workflow.
 *
 * Why a separate collection instead of directly editing the attendance record:
 *   1. Provides a full audit trail of every correction request.
 *   2. Allows HOD to approve/reject before the record is changed.
 *   3. Faculty submit a correction request; HOD approves it.
 *      On approval, AttendanceDAO.adminCorrectStatus() is called to update
 *      the actual attendance record.
 *
 * Collection: attendance_corrections
 * Schema:
 * {
 *   attendanceId  : String,   // ObjectId hex of the original attendance doc
 *   studentId     : String,
 *   subjectId     : String,
 *   date          : String,   // "YYYY-MM-DD"
 *   periodNumber  : int,
 *   oldStatus     : String,   // original status
 *   newStatus     : String,   // requested corrected status
 *   reason        : String,   // mandatory correction reason
 *   requestedBy   : String,   // facultyId
 *   requestedAt   : long,
 *   status        : String,   // "PENDING" | "APPROVED" | "REJECTED"
 *   reviewedBy    : String,   // HOD userId
 *   reviewedAt    : long,
 *   reviewRemarks : String
 * }
 */
public class AttendanceCorrectionDAO {

    public static final String STATUS_PENDING  = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";

    private final MongoCollection<Document> col;
    private final AttendanceDAO             attendanceDAO;
    private final AuditLogDAO              auditDAO;

    public AttendanceCorrectionDAO() {
        var db        = MongoDBConnection.getInstance().getDatabase();
        col           = db.getCollection("attendance_corrections");
        attendanceDAO = new AttendanceDAO();
        auditDAO      = new AuditLogDAO();
    }

    // ── Submit correction request ─────────────────────────────────────────────

    /**
     * Faculty submits a correction request for a specific attendance record.
     *
     * @param attendanceId  ObjectId hex of the attendance document to correct.
     * @param studentId     Student's id.
     * @param subjectId     Subject id.
     * @param date          Date of the class.
     * @param periodNumber  1–8.
     * @param oldStatus     Current (wrong) status.
     * @param newStatus     Requested (correct) status.
     * @param reason        Mandatory explanation.
     * @param requestedBy   Faculty's userId.
     * @throws IllegalArgumentException if a PENDING correction already exists for this record.
     */
    public void submitRequest(String attendanceId, String studentId, String subjectId,
                               LocalDate date, int periodNumber,
                               String oldStatus, String newStatus,
                               String reason, String requestedBy) {
        if (reason == null || reason.isBlank())
            throw new IllegalArgumentException("A reason is required for correction requests.");
        if (oldStatus.equals(newStatus))
            throw new IllegalArgumentException("New status must differ from old status.");

        // Check for existing pending request
        boolean pendingExists = col.find(
                Filters.and(
                        Filters.eq("attendanceId", attendanceId),
                        Filters.eq("status",       STATUS_PENDING)
                )
        ).first() != null;

        if (pendingExists)
            throw new IllegalStateException(
                    "A pending correction request already exists for this record.");

        Document doc = new Document()
                .append("attendanceId",  attendanceId)
                .append("studentId",     studentId)
                .append("subjectId",     subjectId)
                .append("date",          date.toString())
                .append("periodNumber",  periodNumber)
                .append("oldStatus",     oldStatus)
                .append("newStatus",     newStatus)
                .append("reason",        reason)
                .append("requestedBy",   requestedBy)
                .append("requestedAt",   System.currentTimeMillis())
                .append("status",        STATUS_PENDING);
        col.insertOne(doc);

        auditDAO.log(AuditLogDAO.ENTITY_ATTENDANCE, attendanceId,
                AuditLogDAO.ACTION_CORRECTED,
                oldStatus, "CORRECTION_REQUESTED(" + newStatus + ")",
                requestedBy, reason);
    }

    // ── HOD review ────────────────────────────────────────────────────────────

    /**
     * HOD approves a correction request.
     * This immediately calls AttendanceDAO.adminCorrectStatus() to update the
     * actual attendance record, then marks the correction request as APPROVED.
     *
     * @param correctionId ObjectId hex of the correction request document.
     * @param reviewedBy   HOD's userId.
     * @param remarks      Optional remark.
     */
    public void approve(String correctionId, String reviewedBy, String remarks) {
        Document req = col.find(Filters.eq("_id", new ObjectId(correctionId))).first();
        if (req == null) throw new IllegalArgumentException("Correction request not found.");
        if (!STATUS_PENDING.equals(req.getString("status")))
            throw new IllegalStateException("Request is no longer PENDING.");

        // Apply the correction to the actual attendance record
        try {
            attendanceDAO.adminCorrectStatus(
                    req.getString("studentId"),
                    req.getString("subjectId"),
                    LocalDate.parse(req.getString("date")),
                    req.getInteger("periodNumber", 1),
                    req.getString("newStatus"),
                    reviewedBy
            );
        } catch (Exception e) {
            throw new RuntimeException("Failed to apply correction: " + e.getMessage(), e);
        }

        long now = System.currentTimeMillis();
        col.updateOne(
                Filters.eq("_id", new ObjectId(correctionId)),
                Updates.combine(
                        Updates.set("status",        STATUS_APPROVED),
                        Updates.set("reviewedBy",    reviewedBy),
                        Updates.set("reviewedAt",    now),
                        Updates.set("reviewRemarks", remarks != null ? remarks : "")
                )
        );

        auditDAO.log(AuditLogDAO.ENTITY_ATTENDANCE,
                req.getString("attendanceId"),
                AuditLogDAO.ACTION_CORRECTED,
                req.getString("oldStatus"), req.getString("newStatus"),
                reviewedBy, "HOD approved correction: " + remarks);
    }

    /**
     * HOD rejects a correction request. The attendance record is NOT changed.
     *
     * @param correctionId ObjectId hex of the correction request.
     * @param reviewedBy   HOD's userId.
     * @param remarks      Mandatory rejection reason.
     */
    public void reject(String correctionId, String reviewedBy, String remarks) {
        if (remarks == null || remarks.isBlank())
            throw new IllegalArgumentException("Rejection remarks are required.");

        Document req = col.find(Filters.eq("_id", new ObjectId(correctionId))).first();
        if (req == null) throw new IllegalArgumentException("Correction request not found.");
        if (!STATUS_PENDING.equals(req.getString("status")))
            throw new IllegalStateException("Request is no longer PENDING.");

        col.updateOne(
                Filters.eq("_id", new ObjectId(correctionId)),
                Updates.combine(
                        Updates.set("status",        STATUS_REJECTED),
                        Updates.set("reviewedBy",    reviewedBy),
                        Updates.set("reviewedAt",    System.currentTimeMillis()),
                        Updates.set("reviewRemarks", remarks)
                )
        );

        auditDAO.log(AuditLogDAO.ENTITY_ATTENDANCE,
                req.getString("attendanceId"),
                AuditLogDAO.ACTION_STATUS_CHANGED,
                STATUS_PENDING, STATUS_REJECTED,
                reviewedBy, "Correction rejected: " + remarks);
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /** All PENDING correction requests for a department (HOD queue). */
    public List<Document> findPendingForDept(String departmentId) {
        List<Document> list = new ArrayList<>();
        // We filter by departmentId via a join with the faculty collection in the service layer;
        // here we return all PENDING and let the HOD screen filter by their dept.
        try (MongoCursor<Document> cur = col.find(Filters.eq("status", STATUS_PENDING))
                .sort(Sorts.ascending("requestedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** All correction requests submitted by a specific faculty. */
    public List<Document> findByFaculty(String facultyId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(Filters.eq("requestedBy", facultyId))
                .sort(Sorts.descending("requestedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** All correction history for a specific attendance record. */
    public List<Document> findForRecord(String attendanceId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(Filters.eq("attendanceId", attendanceId))
                .sort(Sorts.descending("requestedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }
}