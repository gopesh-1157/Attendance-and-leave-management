package com.alm.util;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/**
 * DateUtil — centralised date/time helpers for the entire SALMS application.
 *
 * Motivation:
 *   Epoch millisecond timestamps (long) are stored in MongoDB for sortability.
 *   LocalDate strings ("yyyy-MM-dd") are stored for attendance records.
 *   This class provides all conversions in one place so every screen uses
 *   the same format — no more ad-hoc date formatting scattered across UI files.
 *
 * ── Formats used ───────────────────────────────────────────────────────────
 *   DB_DATE    : "yyyy-MM-dd"          — stored in attendance, leave fromDate/toDate
 *   DISPLAY    : "dd-MM-yyyy"          — shown in all UI tables
 *   DISPLAY_DT : "dd-MM-yyyy HH:mm"   — shown for audit/notification timestamps
 *   ACADEMIC   : "yyyy-MM"            — monthly report filter
 *
 * ── Usage examples ─────────────────────────────────────────────────────────
 *   String dbStr = DateUtil.today();                       // "2026-05-10"
 *   String display = DateUtil.toDisplay("2026-05-10");     // "10-05-2026"
 *   long epoch = DateUtil.toEpoch("2026-05-10");           // 1746835200000
 *   LocalDate d = DateUtil.parse("2026-05-10");            // LocalDate
 *   int days = DateUtil.daysBetween("2026-05-01","2026-05-10");  // 9
 *   String rel = DateUtil.relativeTime(System.currentTimeMillis() - 3600_000); // "1 hour ago"
 *   String ay = DateUtil.currentAcademicYear();            // "2025-26"
 *   int sem = DateUtil.guessSemester(1, "2024-25");        // semester (1-8)
 */
public final class DateUtil {

    // ── Formatters (thread-safe: DateTimeFormatter is immutable) ──────────────
    public static final DateTimeFormatter DB_DATE    = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    public static final DateTimeFormatter DISPLAY    = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    public static final DateTimeFormatter DISPLAY_DT = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
    public static final DateTimeFormatter ACADEMIC   = DateTimeFormatter.ofPattern("yyyy-MM");
    public static final DateTimeFormatter TIME_ONLY  = DateTimeFormatter.ofPattern("HH:mm");

    private DateUtil() {}

    // ══════════════════════════════════════════════════════════════════════════
    // TODAY / NOW
    // ══════════════════════════════════════════════════════════════════════════

    /** Returns today's date in DB format: "yyyy-MM-dd". */
    public static String today() {
        return LocalDate.now().format(DB_DATE);
    }

    /** Returns current local date. */
    public static LocalDate todayDate() {
        return LocalDate.now();
    }

    /** Returns current epoch milliseconds. */
    public static long nowEpoch() {
        return System.currentTimeMillis();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PARSING
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Parses a DB date string ("yyyy-MM-dd") to LocalDate.
     * Returns null if the string is null, blank, or unparseable.
     */
    public static LocalDate parse(String dbDate) {
        if (dbDate == null || dbDate.isBlank()) return null;
        try {
            return LocalDate.parse(dbDate, DB_DATE);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /**
     * Parses an epoch millisecond timestamp to LocalDate (system timezone).
     */
    public static LocalDate fromEpoch(long epochMs) {
        return Instant.ofEpochMilli(epochMs)
                      .atZone(ZoneId.systemDefault())
                      .toLocalDate();
    }

    /**
     * Parses an epoch millisecond timestamp to LocalDateTime (system timezone).
     */
    public static LocalDateTime fromEpochDateTime(long epochMs) {
        return Instant.ofEpochMilli(epochMs)
                      .atZone(ZoneId.systemDefault())
                      .toLocalDateTime();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FORMATTING
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Converts a DB date string "yyyy-MM-dd" → display format "dd-MM-yyyy".
     * Returns the original string if parsing fails.
     */
    public static String toDisplay(String dbDate) {
        LocalDate d = parse(dbDate);
        return d != null ? d.format(DISPLAY) : (dbDate != null ? dbDate : "");
    }

    /**
     * Converts an epoch millisecond timestamp to display format "dd-MM-yyyy".
     */
    public static String toDisplay(long epochMs) {
        return fromEpoch(epochMs).format(DISPLAY);
    }

    /**
     * Converts an epoch millisecond timestamp to display format "dd-MM-yyyy HH:mm".
     */
    public static String toDisplayDateTime(long epochMs) {
        return fromEpochDateTime(epochMs).format(DISPLAY_DT);
    }

    /**
     * Converts a LocalDate to the DB storage format "yyyy-MM-dd".
     */
    public static String toDbString(LocalDate date) {
        return date != null ? date.format(DB_DATE) : "";
    }

    // ══════════════════════════════════════════════════════════════════════════
    // EPOCH CONVERSION
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Converts a DB date string ("yyyy-MM-dd") to epoch milliseconds (midnight UTC).
     * Returns 0L if the string is null or unparseable.
     */
    public static long toEpoch(String dbDate) {
        LocalDate d = parse(dbDate);
        return d != null
            ? d.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            : 0L;
    }

    /**
     * Converts a LocalDate to epoch milliseconds (midnight, system timezone).
     */
    public static long toEpoch(LocalDate date) {
        return date != null
            ? date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            : 0L;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // CALCULATIONS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns the number of days between two DB date strings (inclusive of both ends).
     * E.g. daysBetween("2026-05-01", "2026-05-03") = 3
     * Returns 0 if either string is invalid.
     */
    public static int daysBetween(String fromDbDate, String toDbDate) {
        LocalDate from = parse(fromDbDate);
        LocalDate to   = parse(toDbDate);
        if (from == null || to == null) return 0;
        return (int) ChronoUnit.DAYS.between(from, to) + 1; // inclusive
    }

    /**
     * Returns the number of calendar days between two LocalDates, inclusive.
     */
    public static int daysBetween(LocalDate from, LocalDate to) {
        if (from == null || to == null) return 0;
        return (int) ChronoUnit.DAYS.between(from, to) + 1;
    }

    /**
     * Returns all dates between from and to (inclusive) as "yyyy-MM-dd" strings.
     * Useful for bulk attendance marking over a date range.
     */
    public static List<String> dateRange(String fromDbDate, String toDbDate) {
        List<String> dates = new ArrayList<>();
        LocalDate from = parse(fromDbDate);
        LocalDate to   = parse(toDbDate);
        if (from == null || to == null || from.isAfter(to)) return dates;
        LocalDate cur = from;
        while (!cur.isAfter(to)) {
            dates.add(toDbString(cur));
            cur = cur.plusDays(1);
        }
        return dates;
    }

    /**
     * Returns true if the given DB date string falls within [fromDate, toDate].
     */
    public static boolean isBetween(String dbDate, String fromDbDate, String toDbDate) {
        LocalDate d    = parse(dbDate);
        LocalDate from = parse(fromDbDate);
        LocalDate to   = parse(toDbDate);
        if (d == null || from == null || to == null) return false;
        return !d.isBefore(from) && !d.isAfter(to);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ACADEMIC YEAR / SEMESTER HELPERS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns the current academic year in format "YYYY-YY".
     * Academic year runs June → May. E.g. in May 2026 → "2025-26".
     */
    public static String currentAcademicYear() {
        LocalDate today = LocalDate.now();
        int year = today.getMonthValue() >= 6 ? today.getYear() : today.getYear() - 1;
        return year + "-" + String.format("%02d", (year + 1) % 100);
    }

    /**
     * Returns the academic year for a given date.
     */
    public static String academicYearFor(LocalDate date) {
        int year = date.getMonthValue() >= 6 ? date.getYear() : date.getYear() - 1;
        return year + "-" + String.format("%02d", (year + 1) % 100);
    }

    /**
     * Guesses the expected current semester for a student.
     *
     * @param joiningYear  Year of admission (e.g. 2024)
     * @param academicYear Current academic year (e.g. "2025-26")
     * @return             Semester number 1–8 (capped at 8).
     */
    public static int guessSemester(int joiningYear, String academicYear) {
        try {
            int startYear = Integer.parseInt(academicYear.substring(0, 4));
            int yearsElapsed = startYear - joiningYear;
            int month = LocalDate.now().getMonthValue();
            // Jul–Nov = odd semester, Jan–May = even semester
            int semester = yearsElapsed * 2 + (month >= 7 ? 1 : 2);
            return Math.max(1, Math.min(8, semester));
        } catch (Exception e) {
            return 1;
        }
    }

    /**
     * Returns the current month in "yyyy-MM" format — used for monthly reports.
     */
    public static String currentYearMonth() {
        return LocalDate.now().format(ACADEMIC);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // RELATIVE TIME (for notification display)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns a human-readable relative time string.
     *
     * Examples:
     *   < 1 min ago  → "Just now"
     *   5 min ago    → "5 minutes ago"
     *   2 hours ago  → "2 hours ago"
     *   1 day ago    → "Yesterday"
     *   3 days ago   → "3 days ago"
     *   Older        → "10-05-2026"  (falls back to display date)
     *
     * @param epochMs  Timestamp in epoch milliseconds.
     */
    public static String relativeTime(long epochMs) {
        long diffMs = System.currentTimeMillis() - epochMs;
        long seconds = diffMs / 1000;
        long minutes = seconds / 60;
        long hours   = minutes / 60;
        long days    = hours   / 24;

        if (seconds < 60)   return "Just now";
        if (minutes < 60)   return minutes + " minute" + (minutes == 1 ? "" : "s") + " ago";
        if (hours   < 24)   return hours   + " hour"   + (hours   == 1 ? "" : "s") + " ago";
        if (days    == 1)   return "Yesterday";
        if (days    < 7)    return days + " days ago";
        return toDisplay(epochMs);  // fallback to date
    }

    /**
     * Returns "Today", "Yesterday", or "dd-MM-yyyy" for a given DB date string.
     * Used in attendance and leave date columns.
     */
    public static String friendlyDate(String dbDate) {
        LocalDate d = parse(dbDate);
        if (d == null) return dbDate != null ? dbDate : "";
        LocalDate today = LocalDate.now();
        if (d.equals(today))           return "Today";
        if (d.equals(today.minusDays(1))) return "Yesterday";
        return d.format(DISPLAY);
    }
}
