package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.conversions.Bson;

import java.time.LocalDate;
import java.util.*;

/**
 * Data Access Object for the attendance collection.
 *
 * ── Schema change (period-level attendance) ───────────────────────────────
 *  Each document now represents ONE student's attendance for ONE period
 *  (H1–H8) in ONE subject on ONE date.  The "periodNumber" field (1–8)
 *  is the new discriminator that makes the per-cell grid possible.
 *
 *  {
 *    studentId    : "...",
 *    subjectId    : "...",
 *    date         : "2026-01-02",   // ISO string "YYYY-MM-DD"
 *    periodNumber : 3,              // 1 = H1, 2 = H2, … 8 = H8
 *    status       : "PRESENT",      // see STATUS_* constants
 *    markedBy     : "...",          // facultyId
 *    markedAt     : 1725523200000,  // epoch ms
 *    editedAt     : ...,            // populated on correction
 *    editedBy     : "..."
 *  }
 *
 * ── Backward-compatibility note ───────────────────────────────────────────
 *  Old documents without "periodNumber" are treated as period 1 by the
 *  reading helpers (via getOrDefault).  Run a one-time migration script
 *  to set periodNumber = 1 on legacy records if needed.
 *
 * ── Attendance status values ──────────────────────────────────────────────
 *  PRESENT  — attended the period
 *  ABSENT   — did not attend
 *  LATE     — arrived after grace period (counts as 0.5 for % calc)
 *  OD       — On-Duty; treated as PRESENT for % calc
 *  MEDICAL  — Medical leave; institution may condone separately
 *
 * ── Real-world constraints ────────────────────────────────────────────────
 *  1. Faculty marks attendance per period, per subject they are assigned to.
 *  2. Faculty can correct within 24 h; after that only HOD/Admin can correct.
 *  3. OD is entered by the coordinator / student-affairs office.
 *  4. Students with < 75% are flagged; < 65% are detained.
 */
public class AttendanceDAO {

    // ── Status constants ───────────────────────────────────────────────────────
    public static final String STATUS_PRESENT = "PRESENT";
    public static final String STATUS_ABSENT  = "ABSENT";
    public static final String STATUS_LATE    = "LATE";
    public static final String STATUS_OD      = "OD";
    public static final String STATUS_MEDICAL = "MEDICAL";
    public static final String STATUS_LEAVE   = "LEAVE";   // generic excused absence (casual/personal/emergency/earned)

    private static final Set<String> COUNTED_AS_PRESENT =
            new HashSet<>(Arrays.asList(STATUS_PRESENT, STATUS_OD, STATUS_MEDICAL, STATUS_LEAVE));
    private static final Set<String> COUNTED_AS_HALF =
            Collections.singleton(STATUS_LATE);

    /** Faculty edit window — 24 hours in milliseconds. */
    private static final long EDIT_WINDOW_MS = 24L * 60 * 60 * 1000;

    public static final double THRESHOLD_WARNING  = 75.0;
    public static final double THRESHOLD_DETAINED = 65.0;

    private final MongoCollection<Document> col;
    private final NotificationDAO notificationDAO;

    public AttendanceDAO() {
        col = MongoDBConnection.getInstance().getDatabase().getCollection("attendance");
        notificationDAO = new NotificationDAO();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MARKING ATTENDANCE (FACULTY) — period-level
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Bulk-mark attendance for an entire class for ONE period of ONE subject
     * on a given date.  Skips students who already have a record for the same
     * studentId + subjectId + date + periodNumber combination.
     *
     * Build each document with {@link #buildRecord(String, String, LocalDate, int, String, String)}.
     */
    public void bulkUpsert(List<Document> records) {
        if (records == null || records.isEmpty()) return;

        List<com.mongodb.client.model.WriteModel<Document>> updates = new ArrayList<>();
        Set<String> studentIds = new HashSet<>();

        for (Document r : records) {
            Bson filter = Filters.and(
                    Filters.eq("studentId",    r.getString("studentId")),
                    Filters.eq("subjectId",    r.getString("subjectId")),
                    Filters.eq("date",         r.getString("date")),
                    Filters.eq("periodNumber", r.getInteger("periodNumber", 1))
            );
            
            // Check if record exists to determine if we should enforce 24h window
            // (Optional: for simplicity in bulkUpsert, we might just allow it, 
            // but the UI already warns about it).
            
            updates.add(new com.mongodb.client.model.ReplaceOneModel<>(filter, r, 
                    new com.mongodb.client.model.ReplaceOptions().upsert(true)));
            
            studentIds.add(r.getString("studentId"));
        }

        if (!updates.isEmpty()) {
            col.bulkWrite(updates);
            
            // Notify students
            for (String studentId : studentIds) {
                notificationDAO.create(
                        studentId,
                        "Attendance updated for one or more periods.",
                        NotificationDAO.TYPE_ATTENDANCE
                );
            }
        }
    }

    /**
     * @deprecated Use {@link #bulkUpsert(List)} to ensure existing records are updated.
     */
    @Deprecated
    public void bulkInsert(List<Document> records) {
        bulkUpsert(records);
    }

    /** Builds a compound key string for dedup lookups. */
    private static String compoundKey(Document d) {
        return d.getString("studentId") + "|" + d.getString("subjectId")
             + "|" + d.getString("date") + "|" + d.getInteger("periodNumber", 1);
    }

    private void notifyStudentsForAttendance(List<Document> insertedRecords) {
        // Notify each student once per bulk save so their dashboard refreshes on next poll.
        Set<String> studentIds = new HashSet<>();
        for (Document record : insertedRecords) {
            String studentId = record.getString("studentId");
            if (studentId != null && !studentId.isBlank()) {
                studentIds.add(studentId);
            }
        }

        for (String studentId : studentIds) {
            notificationDAO.create(
                    studentId,
                    "Attendance updated for one or more periods.",
                    NotificationDAO.TYPE_ATTENDANCE
            );
        }
    }

    /**
     * Builds one period-level attendance document.
     *
     * @param studentId    Student's ObjectId string.
     * @param subjectId    Subject identifier (code or ObjectId string).
     * @param date         Class date.
     * @param periodNumber Hour slot: 1 = H1, 2 = H2, … 8 = H8.
     * @param status       One of the STATUS_* constants.
     * @param markedBy     Faculty's userId string.
     */
    public static Document buildRecord(String studentId, String subjectId,
                                       LocalDate date, int periodNumber,
                                       String status, String markedBy) {
        if (!isValidStatus(status))
            throw new IllegalArgumentException("Invalid attendance status: " + status);
        if (periodNumber < 1 || periodNumber > 8)
            throw new IllegalArgumentException("periodNumber must be 1–8, got: " + periodNumber);

        return new Document("studentId",    studentId)
                .append("subjectId",    subjectId)
                .append("date",         date.toString())
                .append("periodNumber", periodNumber)
                .append("status",       status)
                .append("markedBy",     markedBy)
                .append("markedAt",     System.currentTimeMillis());
    }

    /**
     * Legacy overload (no periodNumber) — defaults to period 1.
     * Kept for backward compatibility with existing faculty screens that
     * have not yet been updated.
     */
    public static Document buildRecord(String studentId, String subjectId,
                                       LocalDate date, String status, String markedBy) {
        return buildRecord(studentId, subjectId, date, 1, status, markedBy);
    }

    private static boolean isValidStatus(String s) {
        return STATUS_PRESENT.equals(s) || STATUS_ABSENT.equals(s)
            || STATUS_LATE.equals(s)    || STATUS_OD.equals(s)
            || STATUS_MEDICAL.equals(s) || STATUS_LEAVE.equals(s);
    }

    /**
     * Reconciles attendance after a leave request is finally approved.
     *
     * Rule:
     * - For the approved date(s)/period(s), convert ABSENT -> leave equivalent.
     * - OD leave uses STATUS_OD.
     * - Other leave types use STATUS_MEDICAL as an excused status.
     *
     * This keeps existing PRESENT/LATE/OD entries untouched.
     */
    public void applyApprovedLeave(String studentId, String leaveType,
                                   String fromDate, String toDate, String periodsCsv,
                                   String approvedBy) {
        if (studentId == null || studentId.isBlank() || fromDate == null || toDate == null) {
            return;
        }

        String replacementStatus;
        if ("OD".equalsIgnoreCase(leaveType)) {
            replacementStatus = STATUS_OD;
        } else if ("SICK".equalsIgnoreCase(leaveType) || "MEDICAL".equalsIgnoreCase(leaveType)) {
            replacementStatus = STATUS_MEDICAL;
        } else {
            replacementStatus = STATUS_LEAVE; // CASUAL, PERSONAL, EMERGENCY, EARNED
        }
        LocalDate from = LocalDate.parse(fromDate);
        LocalDate to   = LocalDate.parse(toDate);
        if (to.isBefore(from)) return;

        // If periods specified, apply only to those; otherwise all 8 periods (full-day)
        List<Integer> periodNumbers = parsePeriodNumbers(periodsCsv);
        List<Integer> targetPeriods = periodNumbers.isEmpty()
                ? List.of(1, 2, 3, 4, 5, 6, 7, 8)
                : periodNumbers;

        long nowMs = System.currentTimeMillis();
        String by  = approvedBy != null ? approvedBy : "SYSTEM";

        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            String dateStr = date.toString();

            for (int period : targetPeriods) {
                // Try to find an existing record for this slot
                Document existing = col.find(Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("date",         dateStr),
                        Filters.eq("periodNumber", period)
                )).first();

                if (existing != null) {
                    // Record exists — update ABSENT/LATE to approved leave status
                    // (don't overwrite PRESENT or OD already marked by faculty)
                    String curStatus = existing.getString("status");
                    if (STATUS_ABSENT.equals(curStatus) || STATUS_LATE.equals(curStatus)) {
                        col.updateOne(
                                Filters.eq("_id", existing.getObjectId("_id")),
                                Updates.combine(
                                        Updates.set("status",   replacementStatus),
                                        Updates.set("editedAt", nowMs),
                                        Updates.set("editedBy", by)
                                )
                        );
                    }
                } else {
                    // No record at all — insert a new OD/MEDICAL record so it appears in
                    // the attendance grid and graph even if faculty never marked that slot
                    col.insertOne(new Document("studentId",    studentId)
                            .append("subjectId",    "LEAVE")   // placeholder subject
                            .append("date",         dateStr)
                            .append("periodNumber", period)
                            .append("status",       replacementStatus)
                            .append("markedBy",     by)
                            .append("markedAt",     nowMs)
                            .append("source",       "LEAVE_APPROVED")
                    );
                }
            }
        }

        System.out.println("[AttendanceDAO] applyApprovedLeave: updated/inserted slots for "
                + studentId + " from " + fromDate + " to " + toDate
                + " as " + replacementStatus);
    }


    private static List<Integer> parsePeriodNumbers(String periodsCsv) {
        List<Integer> periods = new ArrayList<>();
        if (periodsCsv == null || periodsCsv.isBlank()) {
            return periods;
        }
        for (String token : periodsCsv.split(",")) {
            String t = token.trim().toUpperCase();
            if (t.startsWith("H")) {
                try {
                    int n = Integer.parseInt(t.substring(1));
                    if (n >= 1 && n <= 8) {
                        periods.add(n);
                    }
                } catch (NumberFormatException ignored) {}
            }
        }
        return periods;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // CORRECTING ATTENDANCE
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Faculty corrects a single student's attendance for a specific
     * date + period.  Enforces the 24-hour edit window.
     *
     * @throws IllegalStateException    if the edit window has passed.
     * @throws IllegalArgumentException if no record exists.
     */
    public void correctStatus(String studentId, String subjectId,
                              LocalDate date, int periodNumber,
                              String newStatus, String correctedBy) {
        if (!isValidStatus(newStatus))
            throw new IllegalArgumentException("Invalid status: " + newStatus);

        Document existing = col.find(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("subjectId",    subjectId),
                        Filters.eq("date",         date.toString()),
                        Filters.eq("periodNumber", periodNumber)
                )
        ).first();

        if (existing == null)
            throw new IllegalArgumentException(
                    "No attendance record found for student/subject/date/period.");

        if (System.currentTimeMillis() - existing.getLong("markedAt") > EDIT_WINDOW_MS)
            throw new IllegalStateException(
                    "The 24-hour edit window has passed. Contact the HOD for corrections.");

        col.updateOne(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("subjectId",    subjectId),
                        Filters.eq("date",         date.toString()),
                        Filters.eq("periodNumber", periodNumber)
                ),
                Updates.combine(
                        Updates.set("status",   newStatus),
                        Updates.set("editedAt", System.currentTimeMillis()),
                        Updates.set("editedBy", correctedBy)
                )
        );

        notificationDAO.create(
                studentId,
                "Attendance corrected for " + date + " (Period " + periodNumber + ").",
                NotificationDAO.TYPE_ATTENDANCE
        );
    }

    /**
     * Legacy correctStatus without periodNumber — defaults to period 1.
     */
    public void correctStatus(String studentId, String subjectId,
                              LocalDate date, String newStatus, String correctedBy) {
        correctStatus(studentId, subjectId, date, 1, newStatus, correctedBy);
    }

    /**
     * HOD/Admin override — no time-window restriction.
     */
    public void adminCorrectStatus(String studentId, String subjectId,
                                   LocalDate date, int periodNumber,
                                   String newStatus, String correctedBy) {
        if (!isValidStatus(newStatus))
            throw new IllegalArgumentException("Invalid status: " + newStatus);

        col.updateOne(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("subjectId",    subjectId),
                        Filters.eq("date",         date.toString()),
                        Filters.eq("periodNumber", periodNumber)
                ),
                Updates.combine(
                        Updates.set("status",   newStatus),
                        Updates.set("editedAt", System.currentTimeMillis()),
                        Updates.set("editedBy", correctedBy)
                )
        );

        notificationDAO.create(
                studentId,
                "Attendance updated by HOD/Admin for " + date + " (Period " + periodNumber + ").",
                NotificationDAO.TYPE_ATTENDANCE
        );
    }

    /**
     * Legacy admin override without periodNumber — defaults to period 1.
     */
    public void adminCorrectStatus(String studentId, String subjectId,
                                   LocalDate date, String newStatus, String correctedBy) {
        adminCorrectStatus(studentId, subjectId, date, 1, newStatus, correctedBy);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // QUERIES — STUDENT VIEW
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * All attendance records for one student in one subject, sorted by date
     * then periodNumber.  Each document has { date, periodNumber, status, … }.
     */
    public List<Document> findForStudentSubject(String studentId, String subjectId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("studentId", studentId),
                        Filters.eq("subjectId", subjectId)
                )
        ).sort(new Document("date", 1).append("periodNumber", 1)).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * All attendance records for one student across ALL subjects, sorted by
     * date then periodNumber.  Used to build the full day-wise grid on the
     * student dashboard (one row per date, H1–H8 columns).
     */
    public List<Document> findAllForStudent(String studentId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.eq("studentId", studentId)
        ).sort(new Document("date", -1).append("periodNumber", 1)).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Builds the MSEC-style day-wise attendance grid for a student.
     *
     * Returns a list of rows (newest date first).  Each row is a Map:
     *   "date"  → "2026-01-02"
     *   "h1"    → "CS3301 (P)"   or "-"  (subject shortcode + status symbol)
     *   "h2"    → …
     *   …
     *   "h8"    → …
     *
     * Status symbols:
     *   P  = PRESENT
     *   A  = ABSENT
     *   L  = LATE
     *   OD = OD
     *   M  = MEDICAL
     *   C  = class cancelled / no record for that slot
     *
     * The cell value format is  "<SubjectCode> (<StatusSymbol>)"
     * e.g.  "CS3301 (P)",  "MA3351 (A)",  "-"
     */
    public List<Map<String, String>> buildDayWiseGrid(String studentId) {
        List<Document> all = findAllForStudent(studentId);

        // Group by date, then by periodNumber (1–8)
        // TreeMap with reverse order → newest date first
        Map<String, Map<Integer, Document>> byDatePeriod =
                new TreeMap<>(Collections.reverseOrder());

        for (Document d : all) {
            String date   = d.getString("date");
            int    period = d.getInteger("periodNumber", 1);
            byDatePeriod
                    .computeIfAbsent(date, k -> new HashMap<>())
                    .put(period, d);
        }

        List<Map<String, String>> rows = new ArrayList<>();
        for (Map.Entry<String, Map<Integer, Document>> entry : byDatePeriod.entrySet()) {
            Map<String, String> row = new LinkedHashMap<>();
            row.put("date", entry.getKey());

            Map<Integer, Document> periods = entry.getValue();
            for (int h = 1; h <= 8; h++) {
                Document rec = periods.get(h);
                if (rec == null) {
                    row.put("h" + h, "-");
                } else {
                    String subj   = rec.getString("subjectId");
                    String symbol = statusSymbol(rec.getString("status"));
                    // Shorten the subject code to at most 6 chars for display
                    String code   = subj != null && subj.length() > 6
                                    ? subj.substring(0, 6) : subj;
                    row.put("h" + h, code + " (" + symbol + ")");
                }
            }
            rows.add(row);
        }
        return rows;
    }

    /** Maps a STATUS_* string to a short display symbol. */
    private static String statusSymbol(String status) {
        if (status == null)         return "?";
        switch (status) {
            case STATUS_PRESENT: return "P";
            case STATUS_ABSENT:  return "A";
            case STATUS_LATE:    return "L";
            case STATUS_OD:      return "OD";
            case STATUS_MEDICAL: return "M";
            case STATUS_LEAVE:   return "EL";  // Excused Leave
            default:             return "?";
        }
    }

    /**
     * Attendance percentage for one student in one subject.
     *
     * Formula:
     *   presentEquiv = (PRESENT + OD) × 1.0  +  LATE × 0.5
     *   percentage   = presentEquiv / totalPeriods × 100
     */
    public double getAttendancePercentForSubject(String studentId, String subjectId) {
        List<Document> records = findForStudentSubject(studentId, subjectId);
        if (records.isEmpty()) return 0.0;
        return calcPercent(records);
    }

    /**
     * Returns { subjectId → attendancePercentage } for all subjects of a student.
     * Used on the dashboard summary cards.
     */
    public Map<String, Double> getAttendancePercent(String studentId) {
        Map<String, List<Document>> bySubject = new HashMap<>();

        try (MongoCursor<Document> cur = col.find(
                Filters.eq("studentId", studentId)).iterator()) {
            while (cur.hasNext()) {
                Document d = cur.next();
                bySubject
                        .computeIfAbsent(d.getString("subjectId"), k -> new ArrayList<>())
                        .add(d);
            }
        }

        Map<String, Double> result = new HashMap<>();
        bySubject.forEach((subjectId, records) ->
                result.put(subjectId, calcPercent(records)));
        return result;
    }

    /**
     * Summary stats for a student: total periods conducted, total periods
     * attended (equiv), and overall percentage across all subjects.
     *
     * Returns a Map with keys:
     *   "totalConducted"  → int (total period records)
     *   "totalAttended"   → double (present-equivalent count)
     *   "percentage"      → double
     */
    public Map<String, Object> getOverallStats(String studentId) {
        List<Document> all = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.eq("studentId", studentId)).iterator()) {
            while (cur.hasNext()) all.add(cur.next());
        }

        double presentEquiv = 0;
        for (Document d : all) {
            String st = d.getString("status");
            if (COUNTED_AS_PRESENT.contains(st))  presentEquiv += 1.0;
            else if (COUNTED_AS_HALF.contains(st)) presentEquiv += 0.5;
        }

        int total = all.size();
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalConducted", total);
        stats.put("totalAttended",  (int) Math.round(presentEquiv));
        stats.put("percentage",     total == 0 ? 0.0 : presentEquiv / total * 100.0);
        return stats;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // QUERIES — FACULTY VIEW
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * All attendance records for one subject on one date (all periods),
     * sorted by periodNumber then studentId.
     * Faculty uses this for the daily register view.
     */
    public List<Document> findForClassOnDate(String subjectId, LocalDate date) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("subjectId", subjectId),
                        Filters.eq("date",       date.toString())
                )
        ).sort(new Document("periodNumber", 1).append("studentId", 1)).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * All records for one subject, one date, one period.
     * Used when a faculty wants to view or correct attendance for a specific hour.
     */
    public List<Document> findForClassOnDatePeriod(String subjectId,
                                                    LocalDate date, int periodNumber) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("subjectId",    subjectId),
                        Filters.eq("date",         date.toString()),
                        Filters.eq("periodNumber", periodNumber)
                )
        ).sort(new Document("studentId", 1)).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Monthly attendance roster for a subject (all periods in the month).
     * Sorted by date → periodNumber → studentId.
     *
     * @param yearMonth  e.g. "2026-01" — prefix-matched against the date field.
     */
    public List<Document> findMonthlyRoster(String subjectId, String yearMonth) {
        // Validate yearMonth to prevent regex injection
        if (yearMonth == null || !yearMonth.matches("^\\d{4}-\\d{2}$")) {
            throw new IllegalArgumentException(
                    "yearMonth must be in YYYY-MM format, got: " + yearMonth);
        }

        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("subjectId", subjectId),
                        Filters.regex("date",   "^" + yearMonth)
                )
        ).sort(new Document("date", 1)
                .append("periodNumber", 1)
                .append("studentId", 1)).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // QUERIES — HOD / ADMIN DASHBOARD
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Students whose attendance in a subject is below the given threshold.
     * Returns { studentId → percentage }, sorted ascending (worst first).
     */
    public Map<String, Double> getLowAttendanceStudents(String subjectId, double threshold) {
        Map<String, List<Document>> byStudent = new HashMap<>();

        try (MongoCursor<Document> cur = col.find(
                Filters.eq("subjectId", subjectId)).iterator()) {
            while (cur.hasNext()) {
                Document d = cur.next();
                byStudent
                        .computeIfAbsent(d.getString("studentId"), k -> new ArrayList<>())
                        .add(d);
            }
        }

        Map<String, Double> lowStudents = new LinkedHashMap<>();
        byStudent.forEach((sid, records) -> {
            double pct = calcPercent(records);
            if (pct < threshold)
                lowStudents.put(sid, Math.round(pct * 100.0) / 100.0);
        });

        List<Map.Entry<String, Double>> entries = new ArrayList<>(lowStudents.entrySet());
        entries.sort(Map.Entry.comparingByValue());
        Map<String, Double> sorted = new LinkedHashMap<>();
        entries.forEach(e -> sorted.put(e.getKey(), e.getValue()));
        return sorted;
    }

    /**
     * Total distinct periods held for a subject (unique date+period combinations).
     * More accurate than just counting distinct dates because multiple periods
     * per day are possible.
     */
    public long countClassesHeld(String subjectId) {
        // Use distinct on a compound key is not directly available; aggregate instead
        List<Document> pipeline = Arrays.asList(
                new Document("$match",  new Document("subjectId", subjectId)),
                new Document("$group",  new Document("_id",
                        new Document("date", "$date")
                                .append("period", "$periodNumber"))),
                new Document("$count",  "total")
        );

        Document result = col.aggregate(pipeline).first();
        return result != null ? result.getInteger("total", 0) : 0L;
    }

    /**
     * Daily present-count for a subject (counts all periods within each date).
     * Returns Map&lt;date-string, presentCount&gt;, sorted by date ascending.
     */
    public Map<String, Long> getDailyPresentCount(String subjectId) {
        Map<String, Long> daily = new TreeMap<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("subjectId", subjectId),
                        Filters.in("status", STATUS_PRESENT, STATUS_OD, STATUS_LATE)
                )
        ).iterator()) {
            while (cur.hasNext())
                daily.merge(cur.next().getString("date"), 1L, Long::sum);
        }
        return daily;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Calculates attendance percentage from a list of period records.
     * Treats PRESENT + OD as 1.0, LATE as 0.5, everything else as 0.
     */
    private double calcPercent(List<Document> records) {
        if (records.isEmpty()) return 0.0;
        double presentEquiv = 0;
        for (Document d : records) {
            String st = d.getString("status");
            if (COUNTED_AS_PRESENT.contains(st))  presentEquiv += 1.0;
            else if (COUNTED_AS_HALF.contains(st)) presentEquiv += 0.5;
        }
        return presentEquiv / records.size() * 100.0;
    }
}