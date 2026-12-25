package com.alm.model;

import org.bson.types.ObjectId;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * Represents a single in-app notification delivered to a user.
 *
 * ── Type values ────────────────────────────────────────────────────────────
 *  LEAVE        — leave request approved, rejected, or received
 *  MARKS        — marks published or reopened
 *  ATTENDANCE   — absent alert or OD granted
 *  ANNOUNCEMENT — general broadcast from HOD / Admin
 *
 * ── Display on the Student Dashboard ─────────────────────────────────────
 *
 *  The "Recent Notifications" table shows two columns:
 *    Time    → formatted via {@link #formattedTime(ZoneId)} e.g. "Today 9:30 AM"
 *    Message → {@link #getMessage()}
 *
 * ── Usage example ─────────────────────────────────────────────────────────
 *
 *  Notification n = new Notification(studentId, "CAT-1 marks published for DBMS", TYPE_MARKS);
 *  // persist via NotificationDAO.create(...)
 */
public class Notification {

    // ── Type constants ─────────────────────────────────────────────────────────
    public static final String TYPE_LEAVE        = "LEAVE";
    public static final String TYPE_MARKS        = "MARKS";
    public static final String TYPE_ATTENDANCE   = "ATTENDANCE";
    public static final String TYPE_ANNOUNCEMENT = "ANNOUNCEMENT";
    public static final String TYPE_FINE         = "FINE";

    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("h:mm a");        // e.g. "9:30 AM"
    private static final DateTimeFormatter FULL_FMT =
            DateTimeFormatter.ofPattern("MMM d, h:mm a"); // e.g. "Mar 25, 9:30 AM"

    // ── Fields ────────────────────────────────────────────────────────────────
    private ObjectId id;
    private String   userId;       // recipient's ObjectId hex
    private String   message;      // human-readable text
    private String   type;         // one of the TYPE_* constants
    private boolean  isRead;       // false = new / unread
    private long     createdAt;    // epoch ms

    // ── Constructors ──────────────────────────────────────────────────────────

    public Notification() {}

    /**
     * Convenience constructor for creating a new unread notification.
     *
     * @param userId   Recipient's ObjectId hex string.
     * @param message  Human-readable text shown in the dashboard.
     * @param type     One of the TYPE_* constants.
     */
    public Notification(String userId, String message, String type) {
        this.userId    = userId;
        this.message   = message;
        this.type      = type;
        this.isRead    = false;
        this.createdAt = System.currentTimeMillis();
    }

    // ── Business helpers ──────────────────────────────────────────────────────

    /**
     * Returns a human-readable relative timestamp suitable for the
     * "Time" column in the student dashboard notifications table.
     *
     * Format rules:
     *   - Same calendar day as now  → "Today 9:30 AM"
     *   - Yesterday                 → "Yesterday 2:15 PM"
     *   - Otherwise                 → "Mar 25, 9:30 AM"
     *
     * @param zone  The user's time zone (use ZoneId.systemDefault() if unknown).
     */
    public String formattedTime(ZoneId zone) {
        LocalDateTime ts  = LocalDateTime.ofInstant(Instant.ofEpochMilli(createdAt), zone);
        LocalDateTime now = LocalDateTime.now(zone);

        if (ts.toLocalDate().equals(now.toLocalDate())) {
            return "Today " + ts.format(TIME_FMT);
        }
        if (ts.toLocalDate().equals(now.toLocalDate().minusDays(1))) {
            return "Yesterday " + ts.format(TIME_FMT);
        }
        return ts.format(FULL_FMT);
    }

    /**
     * Overload using the system default time zone.
     */
    public String formattedTime() {
        return formattedTime(ZoneId.systemDefault());
    }

    /**
     * Returns a CSS-friendly colour hex for the notification type badge.
     * Matches the design tokens used in StudentDashboard.
     *
     *   LEAVE        → #f59e0b  (amber)
     *   MARKS        → #3b82f6  (blue)
     *   ATTENDANCE   → #ef4444  (red)
     *   ANNOUNCEMENT → #10b981  (green)
     */
    public String badgeColor() {
        switch (type == null ? "" : type) {
            case TYPE_LEAVE:        return "#f59e0b";
            case TYPE_MARKS:        return "#3b82f6";
            case TYPE_ATTENDANCE:   return "#ef4444";
            case TYPE_ANNOUNCEMENT: return "#10b981";
            default:                return "#64748b";
        }
    }

    /**
     * Returns a single emoji icon for the notification type, used as a
     * prefix in the message column.
     */
    public String icon() {
        switch (type == null ? "" : type) {
            case TYPE_LEAVE:        return "📋";
            case TYPE_MARKS:        return "📝";
            case TYPE_ATTENDANCE:   return "📅";
            case TYPE_ANNOUNCEMENT: return "📢";
            default:                return "🔔";
        }
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public ObjectId getId()                       { return id; }
    public void     setId(ObjectId id)            { this.id = id; }

    public String   getUserId()                   { return userId; }
    public void     setUserId(String s)           { this.userId = s; }

    public String   getMessage()                  { return message; }
    public void     setMessage(String s)          { this.message = s; }

    public String   getType()                     { return type; }
    public void     setType(String s)             { this.type = s; }

    public boolean  isRead()                      { return isRead; }
    public void     setRead(boolean b)            { this.isRead = b; }

    public long     getCreatedAt()                { return createdAt; }
    public void     setCreatedAt(long t)          { this.createdAt = t; }

    @Override
    public String toString() {
        return String.format("Notification{user='%s', type='%s', read=%s, msg='%.40s'}",
                             userId, type, isRead, message);
    }
}