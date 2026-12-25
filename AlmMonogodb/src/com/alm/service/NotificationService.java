package com.alm.service;

import com.alm.dao.NotificationDAO;
import com.alm.model.Notification;
import org.bson.Document;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * NotificationService — Business logic and trigger management for notifications.
 *
 * This service provides:
 *  - FUNCTIONS: Utility methods for notification operations
 *  - TRIGGERS: Event-driven notification handlers
 *  - SCHEDULERS: Automatic cleanup and maintenance tasks
 *
 * ── Usage ──────────────────────────────────────────────────────────────────
 *
 *  NotificationService service = NotificationService.getInstance();
 *  service.initialize();
 *  
 *  // Send prioritized notification
 *  service.sendNotificationWithPriority("userId", "Message", 
 *      Notification.TYPE_MARKS, NotificationService.PRIORITY_HIGH);
 *  
 *  // Subscribe to notification events
 *  service.onNotificationCreated(notification -> {
 *      System.out.println("New notification: " + notification);
 *  });
 *
 *  // Get analytics
 *  Map<String, Long> stats = service.getNotificationBreakdown("userId");
 */
public class NotificationService {

    // ── Priority levels ───────────────────────────────────────────────────────
    public static final int PRIORITY_LOW    = 1;
    public static final int PRIORITY_NORMAL = 2;
    public static final int PRIORITY_HIGH   = 3;
    public static final int PRIORITY_URGENT = 4;

    private static NotificationService instance;
    private final NotificationDAO notifDAO;
    private final ScheduledExecutorService scheduler;
    
    // ── Trigger/Event callbacks ───────────────────────────────────────────────
    private final List<Consumer<Notification>> onNotifCreated = new CopyOnWriteArrayList<>();
    private final List<Consumer<String>> onNotifRead = new CopyOnWriteArrayList<>();
    private final List<Consumer<Document>> onNotifDeleted = new CopyOnWriteArrayList<>();
    private final List<Runnable> onCleanupCompleted = new CopyOnWriteArrayList<>();

    private NotificationService() {
        this.notifDAO = new NotificationDAO();
        this.scheduler = Executors.newScheduledThreadPool(2, r -> {
            Thread t = new Thread(r, "NotificationService-Scheduler");
            t.setDaemon(true);
            return t;
        });
    }

    public static synchronized NotificationService getInstance() {
        if (instance == null) {
            instance = new NotificationService();
        }
        return instance;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FUNCTIONS: Utility methods for notification operations
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * FUNCTION: Send a notification with priority level.
     * Allows prioritizing certain notifications over others.
     *
     * @param userId    Recipient's ObjectId hex string.
     * @param message   Notification text.
     * @param type      Notification type.
     * @param priority  Priority level (use PRIORITY_* constants).
     */
    public void sendNotificationWithPriority(String userId, String message, String type, int priority) {
        notifDAO.create(userId, message, type);
        Notification notif = new Notification(userId, message, type);
        
        // Trigger event for high/urgent priority
        if (priority >= PRIORITY_HIGH) {
            onNotifCreated.forEach(callback -> callback.accept(notif));
        }
    }

    /**
     * FUNCTION: Get all notification types and their counts for a user.
     *
     * @param userId  Recipient's ObjectId hex string.
     * @return  Map of type -> count.
     */
    public Map<String, Long> getNotificationBreakdown(String userId) {
        Document stats = notifDAO.procedureGetNotificationStats(userId);
        Map<String, Long> breakdown = new HashMap<>();
        
        for (String type : List.of("LEAVE", "MARKS", "ATTENDANCE", "ANNOUNCEMENT", "FINE")) {
            Long total = (Long) stats.getOrDefault(type + "_total", 0L);
            breakdown.put(type, total);
        }
        return breakdown;
    }

    /**
     * FUNCTION: Get notification summary for dashboard display.
     *
     * @param userId  Recipient's ObjectId hex string.
     * @return  Summary document with key metrics.
     */
    public Document getNotificationSummary(String userId) {
        Document stats = notifDAO.procedureGetNotificationStats(userId);
        long totalUnread = notifDAO.countUnread(userId);
        long totalNotifs = 0;
        
        for (String type : List.of("LEAVE", "MARKS", "ATTENDANCE", "ANNOUNCEMENT", "FINE")) {
            Long total = (Long) stats.getOrDefault(type + "_total", 0L);
            Long unread = (Long) stats.getOrDefault(type + "_unread", 0L);
            totalNotifs += (total != null ? total : 0);
        }
        
        return new Document("userId", userId)
                .append("totalNotifications", totalNotifs)
                .append("unreadCount", totalUnread)
                .append("generatedAt", LocalDateTime.now(ZoneId.systemDefault()).toString())
                .append("stats", stats);
    }

    /**
     * FUNCTION: Check if a user has critical unread notifications.
     *
     * @param userId    Recipient's ObjectId hex string.
     * @param criticalTypes  Types to consider as critical (e.g., MARKS, FINE).
     * @return  true if any unread critical notification exists.
     */
    public boolean hasCriticalUnreadNotifications(String userId, String... criticalTypes) {
        for (String type : criticalTypes) {
            List<Document> unread = notifDAO.findUnreadForUser(userId);
            for (Document doc : unread) {
                if (type.equals(doc.getString("type"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * FUNCTION: Format notification message with timestamp and icon.
     *
     * @param notification  Notification object.
     * @param zone          Time zone for formatting.
     * @return  Formatted display string.
     */
    public String formatNotificationForDisplay(Notification notification, ZoneId zone) {
        String icon = notification.icon();
        String time = notification.formattedTime(zone);
        String message = notification.getMessage();
        return String.format("%s  %s  [%s]", icon, message, time);
    }

    /**
     * FUNCTION: Get recent notifications with filtering options.
     *
     * @param userId    Recipient's ObjectId hex string.
     * @param limit     Maximum results.
     * @param onlyUnread  If true, return only unread notifications.
     * @param types     Filter by types (null = all types).
     * @return  List of notification documents.
     */
    public List<Document> getNotificationsFiltered(String userId, int limit, 
                                                   boolean onlyUnread, String... types) {
        List<Document> results = onlyUnread 
            ? notifDAO.findUnreadForUser(userId)
            : notifDAO.findRecentForUser(userId, limit);
        
        if (types != null && types.length > 0) {
            Set<String> typeSet = new HashSet<>(Arrays.asList(types));
            results.removeIf(doc -> !typeSet.contains(doc.getString("type")));
        }
        
        results = results.subList(0, Math.min(limit, results.size()));
        return results;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGERS: Event callbacks for notification events
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * TRIGGER: Register a callback invoked when a new notification is created.
     *
     * @param callback  Consumer accepting the new Notification object.
     */
    public void onNotificationCreated(Consumer<Notification> callback) {
        onNotifCreated.add(callback);
    }

    /**
     * TRIGGER: Register a callback invoked when a notification is marked as read.
     *
     * @param callback  Consumer accepting the notification ID.
     */
    public void onNotificationRead(Consumer<String> callback) {
        onNotifRead.add(callback);
    }

    /**
     * TRIGGER: Register a callback invoked when notifications are deleted.
     *
     * @param callback  Consumer accepting the deleted notification document.
     */
    public void onNotificationDeleted(Consumer<Document> callback) {
        onNotifDeleted.add(callback);
    }

    /**
     * TRIGGER: Register a callback invoked when automatic cleanup completes.
     *
     * @param callback  Runnable executed after cleanup.
     */
    public void onCleanupCompleted(Runnable callback) {
        onCleanupCompleted.add(callback);
    }

    /**
     * TRIGGER: Fire notification created event.
     * Internal method called by create operations.
     */
    protected void fireNotificationCreatedEvent(Notification notif) {
        onNotifCreated.forEach(callback -> {
            try {
                callback.accept(notif);
            } catch (Exception e) {
                System.err.println("Error in onNotificationCreated callback: " + e.getMessage());
            }
        });
    }

    /**
     * TRIGGER: Fire notification read event.
     * Internal method called by read operations.
     */
    protected void fireNotificationReadEvent(String notifId) {
        onNotifRead.forEach(callback -> {
            try {
                callback.accept(notifId);
            } catch (Exception e) {
                System.err.println("Error in onNotificationRead callback: " + e.getMessage());
            }
        });
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SCHEDULED TASKS / CLEANUP TRIGGERS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Initialize service and start automatic cleanup scheduler.
     * Call this on application startup.
     */
    public void initialize() {
        // Schedule automatic cleanup every 24 hours
        scheduleAutomaticCleanup(24, TimeUnit.HOURS, 90, 1000);
    }

    /**
     * Schedule automatic notification cleanup.
     *
     * @param interval       How often to run cleanup.
     * @param unit          Time unit.
     * @param daysToKeep    How many days of notifications to retain.
     * @param maxPerUser    Max notifications per user.
     */
    public void scheduleAutomaticCleanup(long interval, TimeUnit unit, 
                                        int daysToKeep, int maxPerUser) {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                long deleted = notifDAO.procedureCleanupByPolicy(daysToKeep, maxPerUser);
                System.out.println("[NotificationService] Cleanup completed. Deleted: " + deleted);
                onCleanupCompleted.forEach(Runnable::run);
            } catch (Exception e) {
                System.err.println("[NotificationService] Cleanup failed: " + e.getMessage());
            }
        }, interval, interval, unit);
    }

    /**
     * Schedule immediate one-time cleanup task.
     *
     * @param daysToKeep   How many days of notifications to retain.
     * @param maxPerUser   Max notifications per user.
     * @return  Future for monitoring completion.
     */
    public ScheduledFuture<?> scheduleImmediateCleanup(int daysToKeep, int maxPerUser) {
        return scheduler.schedule(() -> {
            long deleted = notifDAO.procedureCleanupByPolicy(daysToKeep, maxPerUser);
            System.out.println("[NotificationService] Immediate cleanup completed. Deleted: " + deleted);
            onCleanupCompleted.forEach(Runnable::run);
        }, 0, TimeUnit.SECONDS);
    }

    /**
     * Schedule archive task for old read notifications.
     *
     * @param interval    How often to run archival.
     * @param unit        Time unit.
     * @param daysOld     Age threshold for archiving.
     */
    public void scheduleAutomaticArchival(long interval, TimeUnit unit, int daysOld) {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                long archived = notifDAO.procedureArchiveOldNotifications(daysOld);
                System.out.println("[NotificationService] Archival completed. Archived: " + archived);
            } catch (Exception e) {
                System.err.println("[NotificationService] Archival failed: " + e.getMessage());
            }
        }, interval, interval, unit);
    }

    /**
     * Schedule batch notification broadcast with metadata.
     * Useful for recurring announcements.
     *
     * @param interval        How often to broadcast.
     * @param unit            Time unit.
     * @param userIds         Recipient user IDs.
     * @param message         Broadcast message.
     * @param type            Notification type.
     * @param metadata        Optional metadata.
     */
    public void schedulePeriodicBroadcast(long interval, TimeUnit unit, 
                                         List<String> userIds, String message, 
                                         String type, Document metadata) {
        scheduler.scheduleAtFixedRate(() -> {
            try {
                notifDAO.procedureBroadcastWithMetadata(userIds, message, type, metadata);
                System.out.println("[NotificationService] Broadcast sent to " + userIds.size() + " users");
            } catch (Exception e) {
                System.err.println("[NotificationService] Broadcast failed: " + e.getMessage());
            }
        }, interval, interval, unit);
    }

    /**
     * Gracefully shutdown the service.
     * Call this on application shutdown.
     */
    public void shutdown() {
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(10, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // Helper: Direct DAO access for advanced operations
    // ══════════════════════════════════════════════════════════════════════════

    public NotificationDAO getDAO() {
        return notifDAO;
    }
}
