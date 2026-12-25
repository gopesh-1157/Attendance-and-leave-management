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
 * Data Access Object for the notifications collection.
 *
 * ── Collection schema (notifications) ────────────────────────────────────
 *  {
 *    userId    : String,   // recipient's ObjectId hex (matches users._id)
 *    message   : String,   // human-readable notification text
 *    type      : String,   // "LEAVE" | "MARKS" | "ATTENDANCE" | "ANNOUNCEMENT"
 *    isRead    : boolean,  // false = new / unread
 *    createdAt : long      // epoch ms — used for sorting and display ("Today 9:30 AM")
 *  }
 *
 * ── Usage in StudentDashboard ─────────────────────────────────────────────
 *
 *  The student dashboard's "Recent Notifications" table is populated by:
 *
 *    List<Document> notifs = notifDAO.findRecentForUser(student.getId().toHexString(), 20);
 *    for (Document d : notifs) {
 *        String time    = formatEpoch(d.getLong("createdAt"));   // caller formats
 *        String message = d.getString("message");
 *        table.getItems().add(new NotifRow(time, message));
 *    }
 *
 * ── Notification creation (called by other DAOs / service layer) ──────────
 *
 *  After publishing marks:
 *    notifDAO.create(studentId, "CAT-1 marks published for DBMS", "MARKS");
 *
 *  After approving leave:
 *    notifDAO.create(studentId, "Leave request APPROVED by HOD", "LEAVE");
 *
 *  After marking absence:
 *    notifDAO.create(studentId, "Attendance marked — Absent in OS (H3)", "ATTENDANCE");
 */
public class NotificationDAO {

    // ── Type constants ─────────────────────────────────────────────────────────
    public static final String TYPE_LEAVE        = "LEAVE";
    public static final String TYPE_MARKS        = "MARKS";
    public static final String TYPE_ATTENDANCE   = "ATTENDANCE";
    public static final String TYPE_ANNOUNCEMENT = "ANNOUNCEMENT";
    public static final String TYPE_FINE         = "FINE";

    private final MongoCollection<Document> col;

    public NotificationDAO() {
        col = MongoDBConnection.getInstance().getDatabase().getCollection("notifications");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // CREATE
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Creates a notification for a single user.
     *
     * @param userId   Recipient's ObjectId hex string.
     * @param message  Human-readable text shown in the dashboard.
     * @param type     One of the TYPE_* constants.
     */
    public void create(String userId, String message, String type) {
        Document doc = new Document("userId",    userId)
                .append("message",   message)
                .append("type",      type)
                .append("isRead",    false)
                .append("createdAt", System.currentTimeMillis());
        col.insertOne(doc);
    }

    /**
     * Broadcasts a notification to multiple users at once.
     * Useful for announcements or bulk mark-publish events.
     *
     * @param userIds  List of recipient ObjectId hex strings.
     * @param message  Notification text.
     * @param type     One of the TYPE_* constants.
     */
    public void broadcast(List<String> userIds, String message, String type) {
        if (userIds == null || userIds.isEmpty()) return;
        long now = System.currentTimeMillis();
        List<Document> docs = new ArrayList<>();
        for (String uid : userIds) {
            docs.add(new Document("userId",    uid)
                    .append("message",   message)
                    .append("type",      type)
                    .append("isRead",    false)
                    .append("createdAt", now));
        }
        col.insertMany(docs);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // READ
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Returns the most recent notifications for a user, newest first.
     * Used by the student dashboard "Recent Notifications" table.
     *
     * @param userId  Recipient's ObjectId hex string.
     * @param limit   Maximum number of records to return (recommended: 20).
     */
    public List<Document> findRecentForUser(String userId, int limit) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.eq("userId", userId))
                .sort(Sorts.descending("createdAt"))
                .limit(limit > 0 ? limit : 20)
                .iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns only UNREAD notifications for a user.
     * Useful for the notification badge / count in the sidebar.
     *
     * @param userId  Recipient's ObjectId hex string.
     */
    public List<Document> findUnreadForUser(String userId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("userId",  userId),
                        Filters.eq("isRead",  false)
                ))
                .sort(Sorts.descending("createdAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns the count of unread notifications for a user.
     * Used for the notification badge number in the sidebar.
     */
    public long countUnread(String userId) {
        return col.countDocuments(
                Filters.and(
                        Filters.eq("userId", userId),
                        Filters.eq("isRead", false)
                )
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MARK AS READ
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Marks a single notification as read.
     *
     * @param notifId  ObjectId hex string of the notification document.
     */
    public void markRead(String notifId) {
        col.updateOne(
                Filters.eq("_id", new ObjectId(notifId)),
                Updates.set("isRead", true)
        );
    }

    /**
     * Marks ALL notifications for a user as read.
     * Called when the user opens the notification panel.
     *
     * @param userId  Recipient's ObjectId hex string.
     */
    public void markAllRead(String userId) {
        col.updateMany(
                Filters.and(
                        Filters.eq("userId", userId),
                        Filters.eq("isRead", false)
                ),
                Updates.set("isRead", true)
        );
    }

    // ══════════════════════════════════════════════════════════════════════════
    // DELETE
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Hard-deletes notifications older than the given age in milliseconds.
     * Intended for a scheduled cleanup job (e.g., keep last 90 days).
     *
     * @param olderThanMs  Age threshold in epoch ms. Records with
     *                     {@code createdAt < olderThanMs} are deleted.
     */
    public long deleteOlderThan(long olderThanMs) {
        return col.deleteMany(
                Filters.lt("createdAt", olderThanMs)
        ).getDeletedCount();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROCEDURES (Complex multi-step operations)
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * PROCEDURE: Archive old read notifications older than a specified date.
     * Used for data retention and performance optimization.
     *
     * @param daysOld  How many days old the notification should be to archive.
     * @return  Count of archived notifications.
     */
    public long procedureArchiveOldNotifications(int daysOld) {
        long cutoffTime = System.currentTimeMillis() - (daysOld * 24 * 60 * 60 * 1000L);
        return col.deleteMany(
                Filters.and(
                        Filters.lt("createdAt", cutoffTime),
                        Filters.eq("isRead", true)
                )
        ).getDeletedCount();
    }

    /**
     * PROCEDURE: Bulk update notification status by type for a specific user.
     * Mark all notifications of a certain type as read.
     *
     * @param userId      Recipient's ObjectId hex string.
     * @param type        Notification type (LEAVE, MARKS, ATTENDANCE, ANNOUNCEMENT).
     * @param isRead      New read status.
     * @return  Count of updated notifications.
     */
    public long procedureMarkNotificationsByType(String userId, String type, boolean isRead) {
        return col.updateMany(
                Filters.and(
                        Filters.eq("userId", userId),
                        Filters.eq("type", type)
                ),
                Updates.set("isRead", isRead)
        ).getModifiedCount();
    }

    /**
     * PROCEDURE: Migrate all notifications for a user to a new user ID.
     * Useful for account merges or user reassignments.
     *
     * @param oldUserId  Original recipient's ObjectId hex string.
     * @param newUserId  New recipient's ObjectId hex string.
     * @return  Count of migrated notifications.
     */
    public long procedureMigrateNotificationsToUser(String oldUserId, String newUserId) {
        return col.updateMany(
                Filters.eq("userId", oldUserId),
                Updates.set("userId", newUserId)
        ).getModifiedCount();
    }

    /**
     * PROCEDURE: Delete all notifications for a specific user.
     * Called when a user is deactivated or on account deletion request.
     *
     * @param userId  Recipient's ObjectId hex string.
     * @return  Count of deleted notifications.
     */
    public long procedureDeleteAllNotificationsForUser(String userId) {
        return col.deleteMany(
                Filters.eq("userId", userId)
        ).getDeletedCount();
    }

    /**
     * PROCEDURE: Delete all notifications of a specific type for all users.
     * Useful for purging deprecated notification types.
     *
     * @param type  Notification type to purge.
     * @return  Count of deleted notifications.
     */
    public long procedureDeleteNotificationsByType(String type) {
        return col.deleteMany(
                Filters.eq("type", type)
        ).getDeletedCount();
    }

    /**
     * PROCEDURE: Batch create notifications with custom metadata.
     * Extended version of broadcast with additional tracking fields.
     *
     * @param userIds     List of recipient ObjectId hex strings.
     * @param message     Notification text.
     * @param type        Notification type.
     * @param metadata    Additional metadata (source, priority, etc).
     */
    public void procedureBroadcastWithMetadata(List<String> userIds, String message, 
                                               String type, Document metadata) {
        if (userIds == null || userIds.isEmpty()) return;
        long now = System.currentTimeMillis();
        List<Document> docs = new ArrayList<>();
        for (String uid : userIds) {
            Document doc = new Document("userId",    uid)
                    .append("message",   message)
                    .append("type",      type)
                    .append("isRead",    false)
                    .append("createdAt", now);
            if (metadata != null) {
                doc.putAll(metadata);
            }
            docs.add(doc);
        }
        col.insertMany(docs);
    }

    /**
     * PROCEDURE: Get notification statistics for a user.
     * Returns counts grouped by type.
     *
     * @param userId  Recipient's ObjectId hex string.
     * @return  Document with type-based counts.
     */
    public Document procedureGetNotificationStats(String userId) {
        List<String> types = List.of(TYPE_LEAVE, TYPE_MARKS, TYPE_ATTENDANCE, TYPE_ANNOUNCEMENT, TYPE_FINE);
        Document stats = new Document("userId", userId)
                .append("timestamp", System.currentTimeMillis());
        
        for (String type : types) {
            long count = col.countDocuments(
                    Filters.and(
                            Filters.eq("userId", userId),
                            Filters.eq("type", type)
                    )
            );
            long unreadCount = col.countDocuments(
                    Filters.and(
                            Filters.eq("userId", userId),
                            Filters.eq("type", type),
                            Filters.eq("isRead", false)
                    )
            );
            stats.append(type + "_total", count)
                 .append(type + "_unread", unreadCount);
        }
        return stats;
    }

    /**
     * PROCEDURE: Clean up notifications based on policy (keep last N or last X days).
     * Comprehensive cleanup procedure.
     *
     * @param daysToKeep      How many days of notifications to keep.
     * @param maxPerUser      Maximum notifications per user (oldest beyond limit deleted).
     */
    public long procedureCleanupByPolicy(int daysToKeep, int maxPerUser) {
        long cutoffTime = System.currentTimeMillis() - (daysToKeep * 24 * 60 * 60 * 1000L);
        long deletedByDate = col.deleteMany(
                Filters.lt("createdAt", cutoffTime)
        ).getDeletedCount();

        // Also enforce per-user limit
        if (maxPerUser > 0) {
            List<String> userIds = col.distinct("userId", String.class).into(new ArrayList<>());
            long deletedByLimit = 0;
            for (String uid : userIds) {
                long totalCount = col.countDocuments(Filters.eq("userId", uid));
                if (totalCount > maxPerUser) {
                    List<ObjectId> idsToDelete = col.find(Filters.eq("userId", uid))
                            .sort(Sorts.ascending("createdAt"))
                            .limit((int)(totalCount - maxPerUser))
                            .map(doc -> doc.getObjectId("_id"))
                            .into(new ArrayList<>());
                    deletedByLimit += col.deleteMany(
                            Filters.in("_id", idsToDelete)
                    ).getDeletedCount();
                }
            }
            return deletedByDate + deletedByLimit;
        }
        return deletedByDate;
    }
}