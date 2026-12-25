package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.ReplaceOptions;
import com.mongodb.client.model.Sorts;
import org.bson.Document;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * TimetableDAO — manages the weekly class schedule (timetable collection).
 *
 * Replaces the hardcoded ClassRow demo data in FacultyDashboard.showDashboard().
 *
 * Collection: timetable
 * Schema per document:
 * {
 *   facultyId    : String,   // references users._id (role=FACULTY)
 *   subjectId    : String,   // subject code or ObjectId hex
 *   departmentId : String,
 *   semester     : int,
 *   section      : String,
 *   dayOfWeek    : String,   // "MONDAY" … "SATURDAY"
 *   periodNumber : int,      // 1–8
 *   startTime    : String,   // "09:00"
 *   endTime      : String,   // "10:00"
 *   academicYear : String,   // "2024-25"
 *   active       : boolean
 * }
 *
 * Unique constraint (managed by the application, not a DB index):
 *   (facultyId, dayOfWeek, periodNumber, academicYear) must be unique.
 *   (departmentId, semester, section, dayOfWeek, periodNumber, academicYear) must be unique.
 */
public class TimetableDAO {

    private static final String[] PERIOD_TIMES = {
        "", "08:00-09:00", "09:00-10:00", "10:00-11:00", "11:00-12:00",
            "12:00-13:00", "13:00-14:00", "14:00-15:00", "15:00-16:00"
    };

    private final MongoCollection<Document> col;

    public TimetableDAO() {
        col = MongoDBConnection.getInstance().getDatabase().getCollection("timetable");
    }

    // ── Write ─────────────────────────────────────────────────────────────────

    /**
     * Inserts or replaces a timetable slot.
     * Upserts on (facultyId, dayOfWeek, periodNumber, academicYear).
     */
    public void upsertSlot(String facultyId, String subjectId,
                            String departmentId, int semester, String section,
                            String dayOfWeek, int periodNumber,
                            String academicYear) {
        if (periodNumber < 1 || periodNumber > 8)
            throw new IllegalArgumentException("periodNumber must be 1–8");

        Document doc = new Document()
                .append("facultyId",    facultyId)
                .append("subjectId",    subjectId)
                .append("departmentId", departmentId)
                .append("semester",     semester)
                .append("section",      section)
                .append("dayOfWeek",    dayOfWeek.toUpperCase())
                .append("periodNumber", periodNumber)
                .append("startTime",    PERIOD_TIMES[periodNumber].split("-")[0])
                .append("endTime",      PERIOD_TIMES[periodNumber].split("-")[1])
                .append("academicYear", academicYear)
                .append("active",       true);

        col.replaceOne(
                Filters.and(
                        Filters.eq("facultyId",    facultyId),
                        Filters.eq("dayOfWeek",    dayOfWeek.toUpperCase()),
                        Filters.eq("periodNumber", periodNumber),
                        Filters.eq("academicYear", academicYear)
                ),
                doc,
                new ReplaceOptions().upsert(true)
        );
    }

    /** Deactivates a timetable slot (soft delete). */
    public void deactivateSlot(String facultyId, String dayOfWeek,
                                int periodNumber, String academicYear) {
        col.updateOne(
                Filters.and(
                        Filters.eq("facultyId",    facultyId),
                        Filters.eq("dayOfWeek",    dayOfWeek.toUpperCase()),
                        Filters.eq("periodNumber", periodNumber),
                        Filters.eq("academicYear", academicYear)
                ),
                new Document("$set", new Document("active", false))
        );
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /**
     * Returns all active timetable slots for a faculty on a given date.
     * The day-of-week is derived from the date automatically.
     *
     * Returns documents sorted by periodNumber asc, each containing:
     *   periodNumber, subjectId, section, semester, startTime, endTime, dayOfWeek
     *
     * Used by FacultyDashboard.showDashboard() to replace hardcoded ClassRow data.
     */
    public List<Document> findForFacultyOnDate(String facultyId, LocalDate date,
                                                String academicYear) {
        String day = date.getDayOfWeek().name(); // e.g. "MONDAY"
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("facultyId",    facultyId),
                        Filters.eq("dayOfWeek",    day),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("active",       true)
                )
        ).sort(Sorts.ascending("periodNumber")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns all active timetable slots for a faculty in a given week,
     * sorted by day-of-week order then periodNumber.
     */
    public List<Document> findWeeklyForFaculty(String facultyId, String academicYear) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("facultyId",    facultyId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("active",       true)
                )
        ).sort(Sorts.ascending("dayOfWeek", "periodNumber")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns the class schedule for a specific section (student-facing view).
     * Used in StudentDashboard to show "Today's Classes".
     */
    public List<Document> findForSectionOnDate(String departmentId, int semester,
                                                String section, LocalDate date,
                                                String academicYear) {
        String day = date.getDayOfWeek().name();
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("departmentId", departmentId),
                        Filters.eq("semester",     semester),
                        Filters.eq("section",      section),
                        Filters.eq("dayOfWeek",    day),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("active",       true)
                )
        ).sort(Sorts.ascending("periodNumber")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns the full timetable for a section (all days), for display in the
     * HOD timetable management screen.
     */
    public List<Document> findForSection(String departmentId, int semester,
                                          String section, String academicYear) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("departmentId", departmentId),
                        Filters.eq("semester",     semester),
                        Filters.eq("section",      section),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("active",       true)
                )
        ).sort(Sorts.ascending("dayOfWeek", "periodNumber")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns the current period number based on the current time.
     * Used to pre-select the period ComboBox when faculty opens "Mark Attendance".
     *
     * Returns 0 if no period is currently active (before 8am or after 4pm).
     */
    public static int currentPeriodNumber() {
        java.time.LocalTime now = java.time.LocalTime.now();
        int hour = now.getHour();
        if (hour == 8)  return 1;
        if (hour == 9)  return 2;
        if (hour == 10) return 3;
        if (hour == 11) return 4;
        if (hour == 12) return 5;
        if (hour == 13) return 6;
        if (hour == 14) return 7;
        if (hour == 15) return 8;
        return 0; // outside teaching hours
    }

    /** Returns "H{n} (HH:MM–HH:MM)" label for a period number, e.g. "H3 (10:00–11:00)". */
    public static String periodLabel(int n) {
        if (n < 1 || n > 8) return "H?";
        return "H" + n + " (" + PERIOD_TIMES[n].replace("-", "–") + ")";
    }
}