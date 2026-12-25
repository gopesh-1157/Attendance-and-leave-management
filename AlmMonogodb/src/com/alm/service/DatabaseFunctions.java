package com.alm.service;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import org.bson.Document;


import java.util.*;

/**
 * DatabaseFunctions — MongoDB Aggregation-Pipeline equivalents of SQL Functions.
 *
 * SQL equivalent concept:
 *   CREATE FUNCTION fn_name(...) RETURNS ... AS $$ ... $$ LANGUAGE plpgsql;
 *
 * Functions implemented:
 *  1. fn_calculate_attendance_percentage(studentId, subjectId)        → double
 *  2. fn_get_student_leave_balance(studentId, leaveType, year, sem)   → int
 *  3. fn_count_pending_leave_requests(userId)                         → long
 *  4. fn_get_low_attendance_students(subjectId, threshold)            → List<Document>
 *  5. fn_calculate_leave_fine(studentId, academicYear)                → Document
 *  6. fn_is_attendance_below_threshold(studentId, subjectId)          → boolean
 *  7. fn_get_subject_attendance_summary(subjectId)                    → Document
 */
public class DatabaseFunctions {

    private final MongoCollection<Document> attendanceCol;
    private final MongoCollection<Document> leaveCol;
    private final MongoCollection<Document> leaveBalanceCol;

    private static final double THRESHOLD_WARNING = 75.0;
    private static final int    FINE_FREE_DAYS    = 10;
    private static final double FINE_PER_DAY      = 200.0;

    public DatabaseFunctions() {
        var db          = MongoDBConnection.getInstance().getDatabase();
        attendanceCol   = db.getCollection("attendance");
        leaveCol        = db.getCollection("leave_requests");
        leaveBalanceCol = db.getCollection("leave_balances");
    }

    // ── Helper: credit addFields stage ────────────────────────────────────────
    private Document creditAddFields() {
        return new Document("$addFields", new Document("credit",
            new Document("$switch", new Document("branches", Arrays.asList(
                new Document("case", new Document("$in", Arrays.asList("$status",
                        Arrays.asList("PRESENT","OD","MEDICAL","LEAVE")))).append("then", 1.0),
                new Document("case", new Document("$eq",  Arrays.asList("$status","LATE"))).append("then", 0.5)
            )).append("default", 0.0))
        ));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTION 1 — fn_calculate_attendance_percentage
    // SQL: CREATE FUNCTION fn_calculate_attendance_percentage(VARCHAR, VARCHAR)
    //      RETURNS DECIMAL(5,2)
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Calculates attendance percentage for a student in a subject using
     * a MongoDB aggregation pipeline ($match → $addFields → $group → $project).
     *
     * @param studentId  Student ObjectId hex.
     * @param subjectId  Subject code or ObjectId hex.
     * @return           Attendance percentage 0.0–100.0.
     */
    public double fn_calculate_attendance_percentage(String studentId, String subjectId) {
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("studentId", studentId).append("subjectId", subjectId)),
            creditAddFields(),
            new Document("$group", new Document("_id", null)
                .append("totalPeriods", new Document("$sum", 1))
                .append("presentEquiv", new Document("$sum", "$credit"))),
            new Document("$project", new Document("_id", 0)
                .append("percentage", new Document("$multiply", Arrays.asList(
                    new Document("$divide", Arrays.asList("$presentEquiv","$totalPeriods")), 100.0))))
        );
        Document r = attendanceCol.aggregate(pipeline).first();
        if (r == null) return 0.0;
        Object pct = r.get("percentage");
        return pct instanceof Number ? ((Number) pct).doubleValue() : 0.0;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTION 2 — fn_get_student_leave_balance
    // SQL: CREATE FUNCTION fn_get_student_leave_balance(VARCHAR,VARCHAR,VARCHAR,INT)
    //      RETURNS INT
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Returns the remaining leave balance for a specific leave type.
     * Reads from leave_balances collection using a $match + $project pipeline.
     */
    public int fn_get_student_leave_balance(String studentId, String leaveType,
                                            String academicYear, int semester) {
        // Schema uses flat fields: casualTotal/casualUsed, sickTotal/sickUsed,
        // odTotal/odUsed, emergencyTotal/emergencyUsed
        String typeKey;
        switch (leaveType.toUpperCase()) {
            case "CASUAL":    typeKey = "casual";    break;
            case "SICK":      typeKey = "sick";      break;
            case "OD":        typeKey = "od";        break;
            case "EMERGENCY": typeKey = "emergency"; break;
            default: return 0;  // PERSONAL/EARNED — no quota tracked
        }

        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("studentId",    studentId)
                    .append("academicYear", academicYear)
                    .append("semester",     semester)),
            // remaining = total - used
            new Document("$project", new Document("_id", 0)
                    .append("remaining", new Document("$subtract",
                            Arrays.asList("$" + typeKey + "Total", "$" + typeKey + "Used"))))
        );
        Document r = leaveBalanceCol.aggregate(pipeline).first();
        if (r == null) return 0;
        Object bal = r.get("remaining");
        return bal instanceof Number ? ((Number) bal).intValue() : 0;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTION 3 — fn_count_pending_leave_requests
    // SQL: CREATE FUNCTION fn_count_pending_leave_requests(VARCHAR)
    //      RETURNS BIGINT
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Returns count of PENDING leave requests for a user.
     * Uses MongoDB $count aggregation stage — equivalent to SQL COUNT(*).
     */
    public long fn_count_pending_leave_requests(String userId) {
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("userId", userId).append("status", "PENDING")),
            new Document("$count", "pendingCount")
        );
        Document r = leaveCol.aggregate(pipeline).first();
        if (r == null) return 0L;
        Object count = r.get("pendingCount");
        return count instanceof Number ? ((Number) count).longValue() : 0L;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTION 4 — fn_get_low_attendance_students  (table-valued function)
    // SQL: CREATE FUNCTION fn_get_low_attendance_students(VARCHAR, DECIMAL)
    //      RETURNS TABLE (studentId VARCHAR, attendancePercent DECIMAL)
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Returns students with attendance below the given threshold.
     * Equivalent to a SQL table-valued function returning multiple rows.
     *
     * Each result Document: { "studentId": "...", "attendancePercent": 62.5, "totalPeriods": 40 }
     */
    public List<Document> fn_get_low_attendance_students(String subjectId, double threshold) {
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("subjectId", subjectId)),
            creditAddFields(),
            new Document("$group", new Document("_id", "$studentId")
                .append("totalPeriods", new Document("$sum", 1))
                .append("presentEquiv", new Document("$sum", "$credit"))),
            new Document("$project", new Document("studentId", "$_id").append("_id", 0)
                .append("totalPeriods", 1)
                .append("attendancePercent", new Document("$multiply", Arrays.asList(
                    new Document("$divide", Arrays.asList("$presentEquiv","$totalPeriods")), 100.0)))),
            new Document("$match",  new Document("attendancePercent", new Document("$lt", threshold))),
            new Document("$sort",   new Document("attendancePercent", 1))
        );
        List<Document> results = new ArrayList<>();
        try (MongoCursor<Document> cur = attendanceCol.aggregate(pipeline).iterator()) {
            while (cur.hasNext()) results.add(cur.next());
        }
        return results;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTION 5 — fn_calculate_leave_fine
    // SQL: CREATE FUNCTION fn_calculate_leave_fine(VARCHAR, VARCHAR)
    //      RETURNS TABLE (totalApprovedDays INT, excessDays INT, fineAmount DECIMAL)
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Calculates leave fine for a student using a MongoDB aggregation pipeline.
     * Excludes SICK and EMERGENCY leave types from fine computation.
     *
     * Returns: { studentId, academicYear, totalApprovedDays, excessDays, fineAmount }
     */
    public Document fn_calculate_leave_fine(String studentId, String academicYear) {
        int startYear;
        try { startYear = Integer.parseInt(academicYear.substring(0, 4)); }
        catch (Exception e) { startYear = java.time.LocalDate.now().getYear(); }

        String yearStart = startYear + "-06-01";
        String yearEnd   = (startYear + 1) + "-05-31";

        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("userId",   studentId)
                    .append("userRole", "STUDENT")
                    .append("status",   "APPROVED")
                    .append("leaveType", new Document("$nin", Arrays.asList("SICK","EMERGENCY")))
                    .append("fromDate",  new Document("$gte", yearStart).append("$lte", yearEnd))),
            new Document("$group", new Document("_id", null)
                    .append("totalApprovedDays", new Document("$sum", "$durationDays"))),
            new Document("$project", new Document("_id", 0)
                    .append("studentId",        studentId)
                    .append("academicYear",      academicYear)
                    .append("totalApprovedDays", 1)
                    .append("freeThreshold",     FINE_FREE_DAYS)
                    .append("excessDays", new Document("$max", Arrays.asList(0,
                            new Document("$subtract", Arrays.asList("$totalApprovedDays", FINE_FREE_DAYS)))))
                    .append("fineAmount", new Document("$multiply", Arrays.asList(
                            new Document("$max", Arrays.asList(0, new Document("$subtract",
                                    Arrays.asList("$totalApprovedDays", FINE_FREE_DAYS)))),
                            FINE_PER_DAY))))
        );

        Document r = leaveCol.aggregate(pipeline).first();
        if (r == null) return new Document("studentId", studentId)
                .append("academicYear", academicYear).append("totalApprovedDays", 0)
                .append("freeThreshold", FINE_FREE_DAYS).append("excessDays", 0).append("fineAmount", 0.0);
        return r;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTION 6 — fn_is_attendance_below_threshold
    // SQL: CREATE FUNCTION fn_is_attendance_below_threshold(VARCHAR, VARCHAR)
    //      RETURNS BOOLEAN
    // ══════════════════════════════════════════════════════════════════════════
    /** Returns true if student's attendance < 75% for the subject. */
    public boolean fn_is_attendance_below_threshold(String studentId, String subjectId) {
        return fn_calculate_attendance_percentage(studentId, subjectId) < THRESHOLD_WARNING;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTION 7 — fn_get_subject_attendance_summary  (aggregate function)
    // SQL: CREATE FUNCTION fn_get_subject_attendance_summary(VARCHAR)
    //      RETURNS TABLE (avgAttendance DECIMAL, minAttendance DECIMAL,
    //                     maxAttendance DECIMAL, totalStudents INT, detainedCount INT)
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Returns subject-wide attendance statistics (avg / min / max / detained count).
     * Uses a nested aggregation: first group per-student, then aggregate across all.
     */
    public Document fn_get_subject_attendance_summary(String subjectId) {
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("subjectId", subjectId)),
            creditAddFields(),
            new Document("$group", new Document("_id", "$studentId")
                .append("totalPeriods", new Document("$sum", 1))
                .append("presentEquiv", new Document("$sum", "$credit"))),
            new Document("$project", new Document("attendancePercent", new Document("$multiply", Arrays.asList(
                new Document("$divide", Arrays.asList("$presentEquiv","$totalPeriods")), 100.0)))),
            new Document("$group", new Document("_id", null)
                .append("totalStudents", new Document("$sum", 1))
                .append("avgAttendance", new Document("$avg", "$attendancePercent"))
                .append("minAttendance", new Document("$min", "$attendancePercent"))
                .append("maxAttendance", new Document("$max", "$attendancePercent"))
                .append("detainedCount", new Document("$sum", new Document("$cond",
                        Arrays.asList(new Document("$lt", Arrays.asList("$attendancePercent", 65.0)), 1, 0))))),
            new Document("$project", new Document("_id", 0)
                .append("subjectId",     subjectId)
                .append("totalStudents", 1)
                .append("avgAttendance", new Document("$round", Arrays.asList("$avgAttendance", 2)))
                .append("minAttendance", new Document("$round", Arrays.asList("$minAttendance", 2)))
                .append("maxAttendance", new Document("$round", Arrays.asList("$maxAttendance", 2)))
                .append("detainedCount", 1))
        );
        Document r = attendanceCol.aggregate(pipeline).first();
        if (r == null) return new Document("subjectId", subjectId).append("totalStudents", 0)
                .append("avgAttendance", 0.0).append("minAttendance", 0.0)
                .append("maxAttendance", 0.0).append("detainedCount", 0);
        return r;
    }
}
