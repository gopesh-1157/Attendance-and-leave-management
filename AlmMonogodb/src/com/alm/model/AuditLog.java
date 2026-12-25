package com.alm.model;

import org.bson.types.ObjectId;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * AuditLog — Comprehensive system audit trail.
 *
 * Tracks all critical actions in the system for compliance, security, and analytics.
 * Every significant operation (login, data changes, account modifications) is logged.
 *
 * ── Log Categories ──────────────────────────────────────────────────────────
 *  AUTH        — User login/logout
 *  DATA_CREATE — Create new record (marks, attendance, leave, etc.)
 *  DATA_UPDATE — Modify existing record
 *  DATA_DELETE — Delete record
 *  ACCOUNT     — User account changes
 *  REPORT      — Report generation or export
 *  ADMIN       — Administrative actions
 *  ERROR       — System errors
 */
public class AuditLog {

    // ── Categories ─────────────────────────────────────────────────────────────
    public static final String CAT_AUTH       = "AUTH";
    public static final String CAT_DATA_CREATE = "DATA_CREATE";
    public static final String CAT_DATA_UPDATE = "DATA_UPDATE";
    public static final String CAT_DATA_DELETE = "DATA_DELETE";
    public static final String CAT_ACCOUNT    = "ACCOUNT";
    public static final String CAT_REPORT     = "REPORT";
    public static final String CAT_ADMIN      = "ADMIN";
    public static final String CAT_ERROR      = "ERROR";

    // ── Fields ────────────────────────────────────────────────────────────────
    private ObjectId   id;
    private String     userId;           // Who did the action
    private String     action;           // What action (e.g., "LOGIN", "MARK_ATTENDANCE")
    private String     category;         // Category (AUTH, DATA_CREATE, etc.)
    private String     description;      // Human-readable description
    private String     resourceType;     // What was modified (User, Marks, Attendance, etc.)
    private String     resourceId;       // ID of the resource (if applicable)
    private String     oldValue;         // Previous value (for updates)
    private String     newValue;         // New value (for updates)
    private String     ipAddress;        // User's IP address
    private String     userAgent;        // Browser/client info
    private boolean    success;          // Whether action succeeded
    private String     errorMessage;     // Error message (if failed)
    private long       executionTimeMs;  // How long action took
    private long       timestamp;        // When action occurred (epoch ms)

    // ── Constructors ──────────────────────────────────────────────────────────

    public AuditLog() {}

    /**
     * Log an action with full details.
     */
    public AuditLog(String userId, String action, String category, String description,
                    String resourceType, String resourceId) {
        this.userId = userId;
        this.action = action;
        this.category = category;
        this.description = description;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.success = true;
        this.timestamp = System.currentTimeMillis();
        this.executionTimeMs = 0;
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public ObjectId getId() { return id; }
    public void setId(ObjectId id) { this.id = id; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId; }

    public String getAction() { return action; }
    public void setAction(String action) { this.action = action; }

    public String getCategory() { return category; }
    public void setCategory(String category) { this.category = category; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getResourceType() { return resourceType; }
    public void setResourceType(String resourceType) { this.resourceType = resourceType; }

    public String getResourceId() { return resourceId; }
    public void setResourceId(String resourceId) { this.resourceId = resourceId; }

    public String getOldValue() { return oldValue; }
    public void setOldValue(String oldValue) { this.oldValue = oldValue; }

    public String getNewValue() { return newValue; }
    public void setNewValue(String newValue) { this.newValue = newValue; }

    public String getIpAddress() { return ipAddress; }
    public void setIpAddress(String ipAddress) { this.ipAddress = ipAddress; }

    public String getUserAgent() { return userAgent; }
    public void setUserAgent(String userAgent) { this.userAgent = userAgent; }

    public boolean isSuccess() { return success; }
    public void setSuccess(boolean success) { this.success = success; }

    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }

    public long getExecutionTimeMs() { return executionTimeMs; }
    public void setExecutionTimeMs(long executionTimeMs) { this.executionTimeMs = executionTimeMs; }

    public long getTimestamp() { return timestamp; }
    public void setTimestamp(long timestamp) { this.timestamp = timestamp; }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Get formatted timestamp as relative time (e.g., "Today 3:45 PM", "Yesterday 2:10 PM").
     */
    public String getFormattedTime(ZoneId zone) {
        LocalDateTime dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(timestamp), zone);
        LocalDateTime now = LocalDateTime.now(zone);

        if (dt.toLocalDate().equals(now.toLocalDate())) {
            return "Today " + dt.format(DateTimeFormatter.ofPattern("h:mm a"));
        } else if (dt.toLocalDate().equals(now.toLocalDate().minusDays(1))) {
            return "Yesterday " + dt.format(DateTimeFormatter.ofPattern("h:mm a"));
        } else {
            return dt.format(DateTimeFormatter.ofPattern("MMM d, h:mm a"));
        }
    }

    /**
     * Get a summary string for display.
     */
    public String getSummary() {
        if (success) {
            return String.format("[%s] %s: %s", category, action, description);
        } else {
            return String.format("[%s] %s: %s (FAILED: %s)", category, action, description, errorMessage);
        }
    }

    @Override
    public String toString() {
        return "AuditLog{" +
                "userId='" + userId + '\'' +
                ", action='" + action + '\'' +
                ", category='" + category + '\'' +
                ", resourceType='" + resourceType + '\'' +
                ", success=" + success +
                ", timestamp=" + timestamp +
                '}';
    }
}
