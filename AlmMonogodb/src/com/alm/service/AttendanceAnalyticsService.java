package com.alm.service;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import org.bson.Document;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * AttendanceAnalyticsService — Rich attendance analytics using MongoDB Aggregation Pipelines.
 *
 * ── Why this is valuable ───────────────────────────────────────────────────
 * The basic AttendanceDAO only retrieves raw records. This service builds
 * higher-level insights on top:
 *   • Trend analysis — is a student improving or declining month-by-month?
 *   • Subject comparison — which subject is a student struggling in?
 *   • Department overview — which class needs intervention?
 *   • Day-of-week patterns — are students skipping Mondays / Fridays?
 *   • Detention risk alerts — students approaching the 65% danger zone
 *
 * All computation is pushed to the MongoDB aggregation engine (server-side),
 * keeping the Java layer thin and performant even for large datasets.
 *
 * ── Usage examples ─────────────────────────────────────────────────────────
 *   AttendanceAnalyticsService svc = new AttendanceAnalyticsService();
 *
 *   // Monthly trend for a student in one subject
 *   List<Document> trend = svc.getMonthlyTrend("studentId", "subjectId");
 *   // → [{ month:"2026-01", percentage:78.5 }, { month:"2026-02", percentage:72.0 }, ...]
 *
 *   // All subjects comparison for a student
 *   List<Document> compare = svc.getSubjectComparison("studentId");
 *   // → [{ subjectId:"CS101", percentage:88.0 }, { subjectId:"MA101", percentage:62.5 }, ...]
 *
 *   // Department-wide attendance summary for a date
 *   Document deptSummary = svc.getDepartmentSummary("deptId", "2026-05");
 *
 *   // Students at detention risk (<= 65%) in a subject
 *   List<Document> risk = svc.getDetentionRiskStudents("subjectId");
 *
 *   // Attendance trend direction
 *   String trend = svc.getTrendDirection("studentId", "subjectId"); // "IMPROVING", "DECLINING", "STABLE"
 */
public class AttendanceAnalyticsService {

    private static final DateTimeFormatter MONTH_FMT = DateTimeFormatter.ofPattern("yyyy-MM");
    private static final double DETENTION_THRESHOLD = 65.0;
    private static final double WARNING_THRESHOLD   = 75.0;

    private final MongoCollection<Document> attendanceCol;

    public AttendanceAnalyticsService() {
        attendanceCol = MongoDBConnection.getInstance()
                                        .getDatabase()
                                        .getCollection("attendance");
    }

    // ── Credit helper (shared $addFields stage) ───────────────────────────────
    private Document creditStage() {
        return new Document("$addFields", new Document("credit",
            new Document("$switch", new Document("branches", Arrays.asList(
                new Document("case", new Document("$in", Arrays.asList("$status",
                        Arrays.asList("PRESENT", "OD", "MEDICAL", "LEAVE")))).append("then", 1.0),
                new Document("case", new Document("$eq",  Arrays.asList("$status", "LATE"))).append("then", 0.5)
            )).append("default", 0.0))
        ));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // 1. MONTHLY TREND
    // Returns attendance % per month for a student in one subject.
    // Used in a line chart on the Student Dashboard.
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Calculates monthly attendance percentage for a student in a subject.
     *
     * Result: [{ month:"2026-01", attendancePercent:78.5, totalPeriods:32 }, ...]
     * Sorted chronologically (oldest first).
     *
     * @param studentId  Student ObjectId hex.
     * @param subjectId  Subject code or ObjectId hex.
     * @param months     How many past months to include (e.g. 6).
     */
    public List<Document> getMonthlyTrend(String studentId, String subjectId, int months) {
        // Calculate the cutoff date: N months ago
        String cutoffDate = LocalDate.now()
                .minusMonths(months)
                .withDayOfMonth(1)
                .format(DateTimeFormatter.ofPattern("yyyy-MM-dd"));

        List<Document> pipeline = Arrays.asList(
            // Match student + subject + date range
            new Document("$match", new Document("studentId", studentId)
                    .append("subjectId", subjectId)
                    .append("date", new Document("$gte", cutoffDate))),

            creditStage(),

            // Extract month as "yyyy-MM" using $substr of the date string
            new Document("$addFields", new Document("month",
                new Document("$substr", Arrays.asList("$date", 0, 7)))),

            // Group by month
            new Document("$group", new Document("_id", "$month")
                    .append("totalPeriods", new Document("$sum", 1))
                    .append("presentEquiv", new Document("$sum", "$credit"))),

            // Compute percentage
            new Document("$project", new Document("_id", 0)
                    .append("month", "$_id")
                    .append("totalPeriods", 1)
                    .append("attendancePercent", new Document("$round", Arrays.asList(
                        new Document("$multiply", Arrays.asList(
                            new Document("$divide", Arrays.asList("$presentEquiv", "$totalPeriods")),
                            100.0)), 1)))),

            new Document("$sort", new Document("month", 1))
        );

        List<Document> results = new ArrayList<>();
        try (MongoCursor<Document> cur = attendanceCol.aggregate(pipeline).iterator()) {
            while (cur.hasNext()) results.add(cur.next());
        }
        return results;
    }

    /** Convenience overload — defaults to last 6 months. */
    public List<Document> getMonthlyTrend(String studentId, String subjectId) {
        return getMonthlyTrend(studentId, subjectId, 6);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // 2. SUBJECT COMPARISON
    // Returns attendance % for every subject a student is enrolled in.
    // Used in a bar chart on the Student Dashboard.
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns overall attendance % per subject for a student.
     *
     * Result: [{ subjectId:"CS101", totalPeriods:80, attendancePercent:88.0 }, ...]
     * Sorted ascending by percentage (worst first) — useful for warning display.
     */
    public List<Document> getSubjectComparison(String studentId) {
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("studentId", studentId)),
            creditStage(),
            new Document("$group", new Document("_id", "$subjectId")
                    .append("totalPeriods", new Document("$sum", 1))
                    .append("presentEquiv", new Document("$sum", "$credit"))),
            new Document("$project", new Document("subjectId", "$_id").append("_id", 0)
                    .append("totalPeriods", 1)
                    .append("attendancePercent", new Document("$round", Arrays.asList(
                        new Document("$multiply", Arrays.asList(
                            new Document("$divide", Arrays.asList("$presentEquiv", "$totalPeriods")),
                            100.0)), 1)))
                    .append("status", new Document("$switch", new Document("branches", Arrays.asList(
                        new Document("case", new Document("$lt", Arrays.asList(
                            new Document("$divide", Arrays.asList("$presentEquiv", "$totalPeriods")),
                            DETENTION_THRESHOLD / 100.0))).append("then", "DETAINED"),
                        new Document("case", new Document("$lt", Arrays.asList(
                            new Document("$divide", Arrays.asList("$presentEquiv", "$totalPeriods")),
                            WARNING_THRESHOLD / 100.0))).append("then", "WARNING")
                    )).append("default", "OK")))),
            new Document("$sort", new Document("attendancePercent", 1))
        );

        List<Document> results = new ArrayList<>();
        try (MongoCursor<Document> cur = attendanceCol.aggregate(pipeline).iterator()) {
            while (cur.hasNext()) results.add(cur.next());
        }
        return results;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // 3. TREND DIRECTION
    // Compares last-month vs this-month attendance to detect improvement/decline.
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns the attendance trend direction for a student in a subject.
     *
     * @return "IMPROVING" | "DECLINING" | "STABLE" | "INSUFFICIENT_DATA"
     */
    public String getTrendDirection(String studentId, String subjectId) {
        String thisMonth  = LocalDate.now().format(MONTH_FMT);
        String lastMonth  = LocalDate.now().minusMonths(1).format(MONTH_FMT);

        List<Document> trend = getMonthlyTrend(studentId, subjectId, 3);
        if (trend.size() < 2) return "INSUFFICIENT_DATA";

        // Find last and second-last months in results
        Double thisPct = null, lastPct = null;
        for (Document d : trend) {
            String month = d.getString("month");
            if (thisMonth.equals(month))  thisPct = getDouble(d, "attendancePercent");
            if (lastMonth.equals(month))  lastPct = getDouble(d, "attendancePercent");
        }

        if (thisPct == null || lastPct == null) return "INSUFFICIENT_DATA";

        double delta = thisPct - lastPct;
        if (delta >  3.0) return "IMPROVING";
        if (delta < -3.0) return "DECLINING";
        return "STABLE";
    }

    // ══════════════════════════════════════════════════════════════════════════
    // 4. DETENTION RISK STUDENTS
    // Returns all students below 65% in a given subject.
    // Used by HOD and Faculty dashboards for intervention.
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns students at detention risk (attendance < 65%) in a subject.
     *
     * Result: [{ studentId:"...", attendancePercent:58.3, totalPeriods:60 }, ...]
     */
    public List<Document> getDetentionRiskStudents(String subjectId) {
        return getStudentsBelowThreshold(subjectId, DETENTION_THRESHOLD);
    }

    /**
     * Returns students with attendance below the warning threshold (< 75%) in a subject.
     */
    public List<Document> getWarningStudents(String subjectId) {
        return getStudentsBelowThreshold(subjectId, WARNING_THRESHOLD);
    }

    private List<Document> getStudentsBelowThreshold(String subjectId, double threshold) {
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("subjectId", subjectId)),
            creditStage(),
            new Document("$group", new Document("_id", "$studentId")
                    .append("totalPeriods", new Document("$sum", 1))
                    .append("presentEquiv", new Document("$sum", "$credit"))),
            new Document("$project", new Document("studentId", "$_id").append("_id", 0)
                    .append("totalPeriods", 1)
                    .append("attendancePercent", new Document("$round", Arrays.asList(
                        new Document("$multiply", Arrays.asList(
                            new Document("$divide", Arrays.asList("$presentEquiv", "$totalPeriods")),
                            100.0)), 1)))),
            new Document("$match", new Document("attendancePercent",
                    new Document("$lt", threshold))),
            new Document("$sort",  new Document("attendancePercent", 1))
        );

        List<Document> results = new ArrayList<>();
        try (MongoCursor<Document> cur = attendanceCol.aggregate(pipeline).iterator()) {
            while (cur.hasNext()) results.add(cur.next());
        }
        return results;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // 5. DEPARTMENT ATTENDANCE SUMMARY
    // Returns class-wide stats for a month — used in HOD / Principal dashboard.
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns department-wide attendance statistics for a given month.
     *
     * @param departmentId  Department ObjectId hex.
     * @param yearMonth     "yyyy-MM" e.g. "2026-05"
     *
     * Result: {
     *   totalStudents : int,
     *   avgAttendance : double,
     *   belowWarning  : int,     // students < 75%
     *   belowDetention: int,     // students < 65%
     *   subjectSummaries: [ { subjectId, avgPercent, studentCount }, ... ]
     * }
     */
    public Document getDepartmentSummary(String departmentId, String yearMonth) {
        // Summary across all subjects in the department for the given month
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("departmentId", departmentId)
                    .append("date", new Document("$regex", "^" + yearMonth))),
            creditStage(),
            // Per-student per-subject group
            new Document("$group", new Document("_id", new Document("studentId", "$studentId")
                        .append("subjectId", "$subjectId"))
                    .append("totalPeriods", new Document("$sum", 1))
                    .append("presentEquiv", new Document("$sum", "$credit"))),
            // Compute percentage per student-subject
            new Document("$project", new Document("studentId", "$_id.studentId")
                    .append("subjectId", "$_id.subjectId").append("_id", 0)
                    .append("pct", new Document("$multiply", Arrays.asList(
                        new Document("$divide", Arrays.asList("$presentEquiv", "$totalPeriods")),
                        100.0)))),
            // Aggregate across all combinations
            new Document("$group", new Document("_id", null)
                    .append("totalRecords",    new Document("$sum", 1))
                    .append("avgAttendance",   new Document("$avg", "$pct"))
                    .append("belowWarning",    new Document("$sum", new Document("$cond",
                        Arrays.asList(new Document("$lt", Arrays.asList("$pct", WARNING_THRESHOLD)), 1, 0))))
                    .append("belowDetention",  new Document("$sum", new Document("$cond",
                        Arrays.asList(new Document("$lt", Arrays.asList("$pct", DETENTION_THRESHOLD)), 1, 0))))),
            new Document("$project", new Document("_id", 0)
                    .append("departmentId",   departmentId)
                    .append("yearMonth",      yearMonth)
                    .append("totalRecords",   1)
                    .append("avgAttendance",  new Document("$round", Arrays.asList("$avgAttendance", 1)))
                    .append("belowWarning",   1)
                    .append("belowDetention", 1))
        );

        Document result = attendanceCol.aggregate(pipeline).first();
        return result != null ? result : new Document("departmentId", departmentId)
                .append("yearMonth", yearMonth).append("totalRecords", 0)
                .append("avgAttendance", 0.0).append("belowWarning", 0).append("belowDetention", 0);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // 6. DAY-OF-WEEK PATTERN
    // Reveals whether a student tends to miss specific weekdays.
    // Useful for HOD counselling sessions.
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Calculates attendance percentage by day of week for a student.
     *
     * Result: [{ dayOfWeek:2, dayName:"Monday", attendancePercent:70.0 }, ...]
     * dayOfWeek: 1=Sunday, 2=Monday, ... 7=Saturday (ISO convention).
     *
     * Useful to spot patterns like "always absent on Mondays".
     */
    public List<Document> getDayOfWeekPattern(String studentId) {
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("studentId", studentId)),
            creditStage(),
            // Convert "yyyy-MM-dd" string to a Date for $dayOfWeek extraction
            new Document("$addFields", new Document("dateObj",
                new Document("$dateFromString", new Document("dateString", "$date")))),
            new Document("$addFields", new Document("dow",
                new Document("$dayOfWeek", "$dateObj"))),
            new Document("$group", new Document("_id", "$dow")
                    .append("totalPeriods", new Document("$sum", 1))
                    .append("presentEquiv", new Document("$sum", "$credit"))),
            new Document("$project", new Document("dayOfWeek", "$_id").append("_id", 0)
                    .append("totalPeriods", 1)
                    .append("attendancePercent", new Document("$round", Arrays.asList(
                        new Document("$multiply", Arrays.asList(
                            new Document("$divide", Arrays.asList("$presentEquiv", "$totalPeriods")),
                            100.0)), 1)))),
            new Document("$sort", new Document("dayOfWeek", 1))
        );

        // Inject human-readable day names
        String[] dayNames = {"", "Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"};
        List<Document> results = new ArrayList<>();
        try (MongoCursor<Document> cur = attendanceCol.aggregate(pipeline).iterator()) {
            while (cur.hasNext()) {
                Document d = cur.next();
                int dow = d.getInteger("dayOfWeek", 0);
                if (dow >= 1 && dow <= 7) d.append("dayName", dayNames[dow]);
                results.add(d);
            }
        }
        return results;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // 7. OVERALL STUDENT ANALYTICS CARD
    // Single call to get everything for the student dashboard stats card.
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns a single analytics summary Document for a student.
     *
     * Result: {
     *   studentId         : String,
     *   overallPercent    : double,   // across all subjects
     *   bestSubject       : String,   // highest attendance
     *   worstSubject      : String,   // lowest attendance (risk area)
     *   trendThisMonth    : String,   // "IMPROVING" | "DECLINING" | "STABLE"
     *   subjectsAtRisk    : int,      // count of subjects below 75%
     *   subjectsInDanger  : int,      // count of subjects below 65%
     * }
     */
    public Document getStudentAnalyticsSummary(String studentId) {
        List<Document> subjects = getSubjectComparison(studentId);

        double overallSum = 0;
        String bestSubject = null, worstSubject = null;
        double bestPct = -1, worstPct = 101;
        int atRisk = 0, inDanger = 0;

        for (Document d : subjects) {
            double pct = getDouble(d, "attendancePercent");
            String sub = d.getString("subjectId");
            overallSum += pct;
            if (pct > bestPct)  { bestPct = pct;  bestSubject  = sub; }
            if (pct < worstPct) { worstPct = pct; worstSubject = sub; }
            if (pct < WARNING_THRESHOLD)   atRisk++;
            if (pct < DETENTION_THRESHOLD) inDanger++;
        }

        double overall = subjects.isEmpty() ? 0.0
                : Math.round((overallSum / subjects.size()) * 10.0) / 10.0;

        // Trend: use worst subject (most critical)
        String trend = "INSUFFICIENT_DATA";
        if (worstSubject != null) {
            trend = getTrendDirection(studentId, worstSubject);
        }

        return new Document("studentId",       studentId)
                .append("overallPercent",      overall)
                .append("subjectCount",        subjects.size())
                .append("bestSubject",         bestSubject != null ? bestSubject : "N/A")
                .append("bestSubjectPercent",  Math.round(bestPct  * 10.0) / 10.0)
                .append("worstSubject",        worstSubject != null ? worstSubject : "N/A")
                .append("worstSubjectPercent", Math.round(worstPct * 10.0) / 10.0)
                .append("trendThisMonth",      trend)
                .append("subjectsAtRisk",      atRisk)
                .append("subjectsInDanger",    inDanger)
                .append("generatedAt",         System.currentTimeMillis());
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static double getDouble(Document d, String key) {
        Object v = d.get(key);
        return v instanceof Number ? ((Number) v).doubleValue() : 0.0;
    }
}
