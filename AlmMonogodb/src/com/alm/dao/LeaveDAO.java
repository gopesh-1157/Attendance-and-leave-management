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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for the leave_requests collection.
 *
 * ── Approval chain ────────────────────────────────────────────────────────
 *
 *  STUDENT OD requests:
 *    1. Student submits → status = PENDING
 *    2. Event Incharge faculty approves → status = INCHARGE_APPROVED
 *    3. Staff Advisor approves          → status = ADVISOR_APPROVED
 *    4. HOD approves                    → status = APPROVED
 *       (Any stage) Reject              → status = REJECTED
 *
 *  STUDENT LEAVE requests (non-OD):
 *    1. Student submits → status = PENDING
 *    2. Staff Advisor approves → status = ADVISOR_APPROVED
 *    3. HOD approves           → status = APPROVED
 *
 *  FACULTY requests:
 *    1. Faculty submits → status = PENDING
 *    2. HOD approves   → status = APPROVED
 *
 * ── Fine policy ───────────────────────────────────────────────────────────
 *  If a student's total APPROVED leave days in a semester exceeds 10,
 *  each additional day incurs a fine of Rs.200/day.
 *  Call {@link #calculateFine(String, String)} to get the fine amount.
 *
 * ── Collection schema (leave_requests) ───────────────────────────────────
 *  {
 *    userId          : String,   // submitter's ObjectId hex
 *    userRole        : String,   // "STUDENT" | "FACULTY"
 *    departmentId    : String,
 *    leaveType       : String,   // SICK|CASUAL|PERSONAL|EMERGENCY|EARNED|OD
 *    fromDate        : String,   // "YYYY-MM-DD"
 *    toDate          : String,   // "YYYY-MM-DD"
 *    durationDays    : int,      // inclusive calendar days
 *    reason          : String,
 *    documentUrl     : String,
 *    eventInchargeId : String,   // OD only
 *    status          : String,
 *    approvedBy      : String,
 *    remarks         : String,
 *    submittedAt     : long,
 *    resolvedAt      : long
 *  }
 */
public class LeaveDAO {

    // ── Status constants ───────────────────────────────────────────────────────
    public static final String STATUS_PENDING            = "PENDING";
    public static final String STATUS_INCHARGE_APPROVED  = "INCHARGE_APPROVED";
    public static final String STATUS_ADVISOR_APPROVED   = "ADVISOR_APPROVED";
    public static final String STATUS_APPROVED           = "APPROVED";
    public static final String STATUS_REJECTED           = "REJECTED";
    public static final String STATUS_CANCELLED          = "CANCELLED";

    /** Days per semester before fine kicks in. */
    public static final int    FINE_FREE_DAYS  = 10;
    /** Fine per day (INR) beyond the threshold. */
    public static final double FINE_PER_DAY    = 200.0;

    private final MongoCollection<Document> col;
    private final MongoCollection<Document> userCol;
    private final MongoCollection<Document> notifCol;
    private final LeaveBalanceDAO balanceDAO;
    private final AttendanceDAO   attendanceDAO;
    private final FineDAO         fineDAO;

    public LeaveDAO() {
        com.mongodb.client.MongoDatabase db = MongoDBConnection.getInstance().getDatabase();
        col           = db.getCollection("leave_requests");
        userCol       = db.getCollection("users");
        notifCol      = db.getCollection("notifications");
        balanceDAO    = new LeaveBalanceDAO();
        attendanceDAO = new AttendanceDAO();
        fineDAO       = new FineDAO();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SUBMIT
    // ══════════════════════════════════════════════════════════════════════════

    public void insertLeave(String userId, String leaveType, String fromDate,
                            String toDate, String reason, String documentUrl) {
        insertLeave(userId, leaveType, fromDate, toDate, reason, documentUrl, null, null);
    }

    public void insertLeave(String userId, String leaveType, String fromDate,
                            String toDate, String reason, String documentUrl,
                            String eventInchargeId) {
        insertLeave(userId, leaveType, fromDate, toDate, reason, documentUrl, eventInchargeId, null);
    }

    /**
     * Inserts a new leave/OD request with optional eventInchargeId and optional periods.
     *
     * @param periods  Comma-separated period list e.g. "H1,H2" for period-level leave.
     *                 Pass null or blank for a full-day leave request.
     */
    public void insertLeave(String userId, String leaveType, String fromDate,
                            String toDate, String reason, String documentUrl,
                            String eventInchargeId, String periods) {
        if (userId == null || userId.isBlank())
            throw new IllegalArgumentException("userId is required.");
        if (reason == null || reason.isBlank())
            throw new IllegalArgumentException("reason is required.");
        if (fromDate == null || toDate == null)
            throw new IllegalArgumentException("fromDate and toDate are required.");

        boolean isPeriodLevel = periods != null && !periods.isBlank();

        LocalDate from = LocalDate.parse(fromDate);
        LocalDate to   = LocalDate.parse(toDate);
        if (to.isBefore(from))
            throw new IllegalArgumentException("toDate cannot be before fromDate.");

        int durationDays;
        if (isPeriodLevel) {
            durationDays = 0;
        } else {
            durationDays = (int) ChronoUnit.DAYS.between(from, to) + 1;
            if (durationDays > 30)
                throw new IllegalArgumentException("Single request cannot exceed 30 days.");
        }

        // Prevent overlapping leave requests
        long overlapping = col.countDocuments(
                Filters.and(
                        Filters.eq("userId", userId),
                        Filters.nin("status", STATUS_REJECTED, STATUS_CANCELLED),
                        Filters.lte("fromDate", toDate),
                        Filters.gte("toDate",   fromDate)
                )
        );
        if (overlapping > 0)
            throw new IllegalArgumentException(
                    "You already have a pending/approved leave request for overlapping dates.");

        String userRole = "STUDENT";
        String deptId   = "";
        Document userDoc = userCol.find(Filters.eq("_id", new ObjectId(userId))).first();
        if (userDoc != null) {
            String role = userDoc.getString("role");
            if (role != null) userRole = role;
            String dept = userDoc.getString("departmentId");
            if (dept != null) deptId = dept;
        }

        Document doc = new Document("userId",       userId)
                .append("userRole",      userRole)
                .append("departmentId",  deptId)
                .append("leaveType",     leaveType)
                .append("fromDate",      fromDate)
                .append("toDate",        toDate)
                .append("durationDays",  durationDays)
                .append("reason",        reason)
                .append("documentUrl",   documentUrl != null ? documentUrl : "")
                .append("status",        STATUS_PENDING)
                .append("submittedAt",   System.currentTimeMillis());

        if (eventInchargeId != null && !eventInchargeId.isBlank())
            doc.append("eventInchargeId", eventInchargeId);
        if (isPeriodLevel)
            doc.append("periods", periods);

        col.insertOne(doc);

        // Deduct leave balance at submission time
        if ("STUDENT".equals(userRole) && durationDays > 0) {
            int semester = 1;
            if (userDoc != null && userDoc.getInteger("semester") != null)
                semester = userDoc.getInteger("semester");
            String academicYear = deriveAcademicYear();
            balanceDAO.deductBalance(userId, academicYear, semester, leaveType, durationDays);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // APPROVER QUERIES
    // ══════════════════════════════════════════════════════════════════════════

    public List<Document> findPendingForApprover(String approverRole, String approverDeptId) {
        List<Document> list = new ArrayList<>();
        org.bson.conversions.Bson filter;

        if ("ADMIN".equalsIgnoreCase(approverRole)) {
            filter = Filters.eq("status", STATUS_PENDING);

        } else if ("PRINCIPAL".equalsIgnoreCase(approverRole)) {
            filter = Filters.and(
                    Filters.in("userRole", "HOD", "PRINCIPAL"),
                    Filters.eq("status", STATUS_PENDING)
            );

        } else if ("HOD".equalsIgnoreCase(approverRole)) {
            filter = Filters.and(
                    Filters.eq("departmentId", approverDeptId),
                    Filters.or(
                            Filters.and(Filters.eq("userRole", "FACULTY"),
                                        Filters.eq("status", STATUS_PENDING)),
                            Filters.and(Filters.eq("userRole", "STUDENT"),
                                        Filters.eq("status", STATUS_ADVISOR_APPROVED))
                    )
            );

        } else {
            // FACULTY as advisor
            filter = Filters.and(
                    Filters.eq("userRole",     "STUDENT"),
                    Filters.eq("departmentId", approverDeptId),
                    Filters.or(
                            Filters.and(
                                    Filters.eq("status", STATUS_PENDING),
                                    Filters.ne("leaveType", "OD")
                            ),
                            Filters.eq("status", STATUS_INCHARGE_APPROVED)
                    )
            );
        }

        try (MongoCursor<Document> cur = col.find(filter)
                .sort(Sorts.ascending("submittedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** Returns PENDING OD requests where this faculty is the event incharge. */
    public List<Document> findPendingForEventIncharge(String facultyId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("eventInchargeId", facultyId),
                        Filters.eq("leaveType",       "OD"),
                        Filters.eq("status",          STATUS_PENDING)
                )
        ).sort(Sorts.ascending("submittedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** All requests by a specific user, newest first. */
    public List<Document> findByUser(String userId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(Filters.eq("userId", userId))
                .sort(Sorts.descending("submittedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** All requests for a department (any status), newest first. */
    public List<Document> findByDepartment(String departmentId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(Filters.eq("departmentId", departmentId))
                .sort(Sorts.descending("submittedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /** Count of PENDING requests for a user. */
    public long countPendingForUser(String userId) {
        return col.countDocuments(
                Filters.and(
                        Filters.eq("userId", userId),
                        Filters.eq("status", STATUS_PENDING)
                )
        );
    }

    /** Finds a specific leave request by its ID. */
    public Document findById(String leaveId) {
        return col.find(Filters.eq("_id", new ObjectId(leaveId))).first();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FINE CALCULATION
    // ══════════════════════════════════════════════════════════════════════════

    public double calculateFine(String studentId, String academicYear) {
        long totalApprovedDays = countApprovedDays(studentId, academicYear);
        long excessDays = Math.max(0, totalApprovedDays - FINE_FREE_DAYS);
        return excessDays * FINE_PER_DAY;
    }

    /**
     * Returns a breakdown document for display on the student/HOD dashboard.
     * Keys: "totalApprovedDays", "excessDays", "fineAmount", "threshold"
     */
    public Document getFineBreakdown(String studentId, String academicYear) {
        long   totalApprovedDays = countApprovedDays(studentId, academicYear);
        long   excessDays  = Math.max(0, totalApprovedDays - FINE_FREE_DAYS);
        double fineAmount  = excessDays * FINE_PER_DAY;

        return new Document("totalApprovedDays", totalApprovedDays)
                .append("threshold",         FINE_FREE_DAYS)
                .append("excessDays",         excessDays)
                .append("fineAmount",         fineAmount)
                .append("finePerDay",         FINE_PER_DAY);
    }

    /**
     * Counts total approved leave days for a student, filtered by academic year.
     * SICK and EMERGENCY leaves are excluded (they don't count toward fine).
     */
    private long countApprovedDays(String studentId, String academicYear) {
        List<org.bson.conversions.Bson> filters = new ArrayList<>();
        filters.add(Filters.eq("userId",   studentId));
        filters.add(Filters.eq("userRole", "STUDENT"));
        filters.add(Filters.eq("status",   STATUS_APPROVED));
        filters.add(Filters.nin("leaveType", "SICK", "EMERGENCY"));

        if (academicYear != null && !academicYear.isBlank()) {
            try {
                int startYear = Integer.parseInt(academicYear.substring(0, 4));
                String yearStart = startYear + "-06-01";
                String yearEnd   = (startYear + 1) + "-05-31";
                filters.add(Filters.gte("fromDate", yearStart));
                filters.add(Filters.lte("fromDate", yearEnd));
            } catch (NumberFormatException | IndexOutOfBoundsException e) {
                System.err.println("[LeaveDAO] Invalid academicYear format: " + academicYear);
            }
        }

        long totalApprovedDays = 0;
        try (MongoCursor<Document> cur = col.find(Filters.and(filters)).iterator()) {
            while (cur.hasNext()) {
                Document d = cur.next();
                Integer dur = d.getInteger("durationDays");
                if (dur != null) {
                    totalApprovedDays += dur;
                } else {
                    try {
                        LocalDate f = LocalDate.parse(d.getString("fromDate"));
                        LocalDate t = LocalDate.parse(d.getString("toDate"));
                        totalApprovedDays += ChronoUnit.DAYS.between(f, t) + 1;
                    } catch (Exception e) {
                        System.err.println("[LeaveDAO] Bad date in leave doc: " + d.getObjectId("_id"));
                    }
                }
            }
        }
        return totalApprovedDays;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // UPDATE STATUS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Advances or resolves a leave request's status.
     * After APPROVED: syncs attendance + persists fine record + notifies student.
     * After REJECTED: restores balance + recalculates fine + notifies student.
     */
    public void updateStatus(String leaveId, String status,
                             String approvedBy, String remarks) {
        if (STATUS_REJECTED.equals(status)
                && (remarks == null || remarks.isBlank())) {
            throw new IllegalArgumentException(
                "Remarks are mandatory when rejecting a leave request.");
        }

        col.updateOne(
                Filters.and(
                        Filters.eq("_id", new ObjectId(leaveId)),
                        Filters.in("status", STATUS_PENDING, STATUS_INCHARGE_APPROVED,
                                             STATUS_ADVISOR_APPROVED)
                ),
                Updates.combine(
                        Updates.set("status",     status),
                        Updates.set("approvedBy", approvedBy),
                        Updates.set("remarks",    remarks != null ? remarks : ""),
                        Updates.set("resolvedAt", System.currentTimeMillis())
                )
        );

        // Fetch the leave document ONCE for all post-update processing
        Document leaveDoc = null;
        try {
            leaveDoc = col.find(Filters.eq("_id", new ObjectId(leaveId))).first();
        } catch (Exception e) {
            System.err.println("[LeaveDAO] Failed to fetch leave doc after status update: " + e.getMessage());
        }
        if (leaveDoc == null) return;

        String userId = leaveDoc.getString("userId");

        // ── Real-time notification to student ────────────────────────────────
        try {
            String type      = leaveDoc.getString("leaveType");
            String from      = leaveDoc.getString("fromDate");
            String to        = leaveDoc.getString("toDate");
            String dateRange = from != null && to != null && !from.equals(to)
                               ? " (" + from + " to " + to + ")"
                               : (from != null ? " (" + from + ")" : "");
            String periodInfo = leaveDoc.getString("periods");
            if (periodInfo != null && !periodInfo.isBlank())
                dateRange = " (" + from + ", periods: " + periodInfo + ")";

            String friendlyStatus;
            switch (status) {
                case STATUS_INCHARGE_APPROVED:
                    friendlyStatus = "approved by Event Incharge — awaiting Staff Advisor"; break;
                case STATUS_ADVISOR_APPROVED:
                    friendlyStatus = "approved by Staff Advisor — awaiting HOD"; break;
                case STATUS_APPROVED:
                    friendlyStatus = "APPROVED by HOD"; break;
                case STATUS_REJECTED:
                    friendlyStatus = "REJECTED" + (remarks != null && !remarks.isBlank()
                                      ? " — " + remarks : ""); break;
                default:
                    friendlyStatus = status.toLowerCase().replace("_", " ");
            }

            String msg = type + " request" + dateRange + " " + friendlyStatus;
            notifCol.insertOne(new Document("userId",    userId)
                    .append("type",      "LEAVE")
                    .append("message",   msg)
                    .append("isRead",    false)
                    .append("createdAt", System.currentTimeMillis()));

            // ── If final APPROVED: update attendance + persist fine ────────────
            if (STATUS_APPROVED.equals(status)) {
                attendanceDAO.applyApprovedLeave(
                        userId, type, from, to,
                        leaveDoc.getString("periods"), approvedBy);

                notifCol.insertOne(new Document("userId", userId)
                        .append("type", "ATTENDANCE")
                        .append("message", "Attendance updated based on approved leave.")
                        .append("isRead", false)
                        .append("createdAt", System.currentTimeMillis()));

                // Persist official fine record
                Document uDoc2 = userCol.find(Filters.eq("_id", new ObjectId(userId))).first();
                int sem = (uDoc2 != null && uDoc2.getInteger("semester") != null)
                          ? uDoc2.getInteger("semester") : 1;
                String acYear = deriveAcademicYear();
                Document breakdown = getFineBreakdown(userId, acYear);
                Long totalDaysLong = breakdown.getLong("totalApprovedDays");
                int totalDays = totalDaysLong != null ? totalDaysLong.intValue() : 0;
                fineDAO.upsertFine(userId, acYear, sem, totalDays, approvedBy);

                long excessDays = breakdown.getLong("excessDays") != null
                        ? breakdown.getLong("excessDays") : 0L;
                if (excessDays > 0) {
                    double fine = breakdown.getDouble("fineAmount");
                    String fineMsg = "Leave fine: You have " + totalDays
                            + " approved leave days this semester. "
                            + excessDays + " day(s) exceed the " + FINE_FREE_DAYS
                            + "-day limit — fine of Rs." + String.format("%.0f", fine) + " applicable.";
                    notifCol.insertOne(new Document("userId",    userId)
                            .append("type",      "LEAVE")
                            .append("message",   fineMsg)
                            .append("isRead",    false)
                            .append("createdAt", System.currentTimeMillis()));
                }
            }
        } catch (Exception e) {
            System.err.println("[LeaveDAO] Error sending notification for leave " + leaveId + ": " + e.getMessage());
        }

        // ── If REJECTED: restore balance + recalculate fine ───────────────────
        if (STATUS_REJECTED.equals(status) && "STUDENT".equals(leaveDoc.getString("userRole"))) {
            try {
                Integer dur = leaveDoc.getInteger("durationDays");
                if (dur != null && dur > 0) {
                    Document uDoc = userCol.find(Filters.eq("_id", new ObjectId(userId))).first();
                    int sem = (uDoc != null && uDoc.getInteger("semester") != null)
                              ? uDoc.getInteger("semester") : 1;
                    String acYear = deriveAcademicYear();
                    balanceDAO.restoreBalance(userId, acYear, sem,
                            leaveDoc.getString("leaveType"), dur);

                    // Recalculate fine — rejection reduces total approved days
                    try {
                        Document bd = getFineBreakdown(userId, acYear);
                        Long tdLong = bd.getLong("totalApprovedDays");
                        int td = tdLong != null ? tdLong.intValue() : 0;
                        fineDAO.upsertFine(userId, acYear, sem, td, approvedBy);
                    } catch (Exception fe) {
                        System.err.println("[LeaveDAO] Fine recalc after rejection failed: " + fe.getMessage());
                    }
                }
            } catch (Exception e) {
                System.err.println("[LeaveDAO] Error restoring balance for leave " + leaveId + ": " + e.getMessage());
            }
        }
    }

    /**
     * Cancels a leave request still in the approval pipeline.
     * Restores balance and recalculates the fine so Payment Records stay in sync.
     */
    public void cancelLeave(String leaveId) {
        Document leaveDoc = col.find(
                Filters.and(
                        Filters.eq("_id",    new ObjectId(leaveId)),
                        Filters.in("status", STATUS_PENDING, STATUS_INCHARGE_APPROVED,
                                             STATUS_ADVISOR_APPROVED)
                )
        ).first();

        col.updateOne(
                Filters.and(
                        Filters.eq("_id",    new ObjectId(leaveId)),
                        Filters.in("status", STATUS_PENDING, STATUS_INCHARGE_APPROVED,
                                             STATUS_ADVISOR_APPROVED)
                ),
                Updates.combine(
                        Updates.set("status",     STATUS_CANCELLED),
                        Updates.set("resolvedAt", System.currentTimeMillis())
                )
        );

        // Restore balance and recalculate fine
        if (leaveDoc != null && "STUDENT".equals(leaveDoc.getString("userRole"))) {
            Integer dur = leaveDoc.getInteger("durationDays");
            if (dur != null && dur > 0) {
                String uid = leaveDoc.getString("userId");
                Document uDoc = userCol.find(Filters.eq("_id", new ObjectId(uid))).first();
                int sem = (uDoc != null && uDoc.getInteger("semester") != null)
                          ? uDoc.getInteger("semester") : 1;
                String acYear = deriveAcademicYear();
                balanceDAO.restoreBalance(uid, acYear, sem,
                        leaveDoc.getString("leaveType"), dur);

                // Recalculate fine — cancellation reduces total approved days,
                // so the leave_fines record must be updated immediately.
                try {
                    Document bd = getFineBreakdown(uid, acYear);
                    Long tdLong = bd.getLong("totalApprovedDays");
                    int td = tdLong != null ? tdLong.intValue() : 0;
                    fineDAO.upsertFine(uid, acYear, sem, td, uid);
                } catch (Exception fe) {
                    System.err.println("[LeaveDAO] Fine recalc after cancel failed: " + fe.getMessage());
                }
            }
        }
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    /** Derives the academic year string (e.g. "2025-26") from the current date. */
    private static String deriveAcademicYear() {
        int year  = LocalDate.now().getYear();
        int month = LocalDate.now().getMonthValue();
        int start = month >= 6 ? year : year - 1;
        return start + "-" + String.format("%02d", (start + 1) % 100);
    }

    /**
     * Checks if a user has an approved leave for a specific date and period.
     * Returns the leaveType (e.g. "OD", "SICK") if found, otherwise null.
     */
    public String getApprovedLeaveType(String userId, LocalDate date, Integer periodNumber) {
        if (userId == null || date == null) return null;

        List<org.bson.conversions.Bson> filters = new ArrayList<>();
        filters.add(Filters.eq("userId", userId));
        filters.add(Filters.eq("status", STATUS_APPROVED));
        filters.add(Filters.lte("fromDate", date.toString()));
        filters.add(Filters.gte("toDate", date.toString()));

        try (MongoCursor<Document> cur = col.find(Filters.and(filters)).iterator()) {
            while (cur.hasNext()) {
                Document leave = cur.next();
                String periodsStr = leave.getString("periods");
                if (periodsStr != null && !periodsStr.isBlank() && periodNumber != null) {
                    String targetPeriod = "H" + periodNumber;
                    boolean found = false;
                    for (String p : periodsStr.split(",")) {
                        if (p.trim().equalsIgnoreCase(targetPeriod)) { found = true; break; }
                    }
                    if (!found) continue;
                }
                return leave.getString("leaveType");
            }
        } catch (Exception e) {
            System.err.println("[LeaveDAO] Error getting approved leave type: " + e.getMessage());
        }
        return null;
    }
}
