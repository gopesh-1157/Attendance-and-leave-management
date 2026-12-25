package com.alm.service;

import com.alm.dao.NotificationDAO;
import com.alm.model.Notification;
import org.bson.Document;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * NotificationSystemExample — Comprehensive example demonstrating functions, procedures, and triggers.
 *
 * This class shows how to:
 *  1. Initialize the notification service with triggers
 *  2. Use notification functions
 *  3. Execute notification procedures
 *  4. Set up real-time change stream listeners
 *  5. Schedule automated cleanup and archival tasks
 *
 * ── Integration Points ──────────────────────────────────────────────────────
 *
 *  NotificationDAO        — Database operations (procedures, queries)
 *  NotificationService    — Business logic (functions, event triggers, scheduler)
 *  NotificationPoller     — Real-time UI updates (polls every 10 seconds)
 *  ChangeStreamListener   — Real-time database monitoring (instant callbacks)
 *
 * ── Example Flow ────────────────────────────────────────────────────────────
 *
 *  1. User publishes marks for a class
 *  2. Procedure broadcasts notifications to all students (procedureBroadcastWithMetadata)
 *  3. Function sends notification with priority (sendNotificationWithPriority)
 *  4. Trigger fires onNotificationCreated event
 *  5. Change stream detects INSERT and calls onInsert callback
 *  6. NotificationPoller updates UI badge in real-time
 *  7. Scheduler auto-cleans old notifications every 24 hours
 */
public class NotificationSystemExample {

    private final NotificationService service;
    private final NotificationDAO dao;
    private final NotificationChangeStreamListener changeListener;

    public NotificationSystemExample() {
        this.service = NotificationService.getInstance();
        this.dao = service.getDAO();
        this.changeListener = new NotificationChangeStreamListener();
    }

    /**
     * EXAMPLE 1: Initialize the entire notification system.
     * Call this on application startup.
     */
    public void initializeNotificationSystem() {
        System.out.println("=== Initializing Notification System ===\n");

        // Initialize service (starts scheduler for cleanup)
        service.initialize();

        // Register event triggers
        registerAllTriggers();

        // Start real-time change stream listener
        changeListener.start();

        // Schedule cleanup every 24 hours (keep 90 days, max 1000 per user)
        service.scheduleAutomaticCleanup(24, TimeUnit.HOURS, 90, 1000);

        // Schedule archival of old read notifications every week
        service.scheduleAutomaticArchival(7, TimeUnit.DAYS, 30);

        System.out.println("✓ Notification system initialized with triggers and schedulers\n");
    }

    /**
     * EXAMPLE 2: Register all notification event triggers.
     */
    private void registerAllTriggers() {
        // TRIGGER 1: When a new notification is created
        service.onNotificationCreated(notification -> {
            System.out.println("[TRIGGER] New notification created: " + 
                notification.getMessage());
        });

        // TRIGGER 2: When a notification is marked as read
        service.onNotificationRead(notifId -> {
            System.out.println("[TRIGGER] Notification marked as read: " + notifId);
        });

        // TRIGGER 3: When cleanup completes
        service.onCleanupCompleted(() -> {
            System.out.println("[TRIGGER] Notification cleanup completed");
        });

        // TRIGGER 4: Change stream - when notification is inserted
        changeListener.onInsert(doc -> {
            String userId = doc.getString("userId");
            String type = doc.getString("type");
            System.out.println("[CHANGE STREAM INSERT] New " + type + 
                " notification for user " + userId.substring(0, 8));
        });

        // TRIGGER 5: Change stream - when notification is updated
        changeListener.onUpdate(doc -> {
            boolean isRead = doc.getBoolean("isRead", false);
            if (isRead) {
                System.out.println("[CHANGE STREAM UPDATE] Notification marked read");
            }
        });

        // TRIGGER 6: Change stream - when notification is deleted
        changeListener.onDelete(doc -> {
            System.out.println("[CHANGE STREAM DELETE] Notification deleted");
        });

        // TRIGGER 7: Error handling
        changeListener.onError(exception -> {
            System.err.println("[CHANGE STREAM ERROR] " + exception.getMessage());
        });
    }

    /**
     * EXAMPLE 3: Publish marks to a class (demonstrate broadcast procedure + function).
     */
    public void publishMarksNotification(String examName, String subject, 
                                        List<String> studentIds) {
        System.out.println("\n=== Publishing Marks Notification ===\n");

        String message = examName + " marks published for " + subject;

        // PROCEDURE: Broadcast to multiple students with metadata
        Document metadata = new Document()
                .append("source", "MarkPublish")
                .append("examName", examName)
                .append("subject", subject)
                .append("publishedAt", System.currentTimeMillis());

        dao.procedureBroadcastWithMetadata(studentIds, message, 
            Notification.TYPE_MARKS, metadata);

        // FUNCTION: Send high priority notification (triggers callback for high priority)
        for (String studentId : studentIds.subList(0, 1)) {  // Just first one for example
            service.sendNotificationWithPriority(studentId, message, 
                Notification.TYPE_MARKS, NotificationService.PRIORITY_HIGH);
        }

        System.out.println("✓ Marks published to " + studentIds.size() + " students\n");
    }

    /**
     * EXAMPLE 4: Get student's notification dashboard (functions).
     */
    public void displayStudentNotificationDashboard(String userId) {
        System.out.println("\n=== Student Notification Dashboard ===\n");

        // FUNCTION: Get notification summary
        Document summary = service.getNotificationSummary(userId);
        System.out.println("Total notifications: " + 
            summary.getLong("totalNotifications"));
        System.out.println("Unread count: " + summary.getLong("unreadCount"));

        // FUNCTION: Get breakdown by type
        System.out.println("\nNotification breakdown:");
        service.getNotificationBreakdown(userId).forEach((type, count) -> {
            System.out.println("  " + type + ": " + count);
        });

        // FUNCTION: Get recent notifications with filter
        System.out.println("\nRecent marks & leave notifications:");
        List<Document> filtered = service.getNotificationsFiltered(userId, 10, 
            false, Notification.TYPE_MARKS, Notification.TYPE_LEAVE);
        for (Document doc : filtered) {
            System.out.println("  [" + doc.getString("type") + "] " + 
                doc.getString("message"));
        }

        // FUNCTION: Check for critical unread
        boolean hasCritical = service.hasCriticalUnreadNotifications(userId, 
            Notification.TYPE_MARKS, Notification.TYPE_FINE);
        System.out.println("\nHas critical unread: " + hasCritical);

        System.out.println();
    }

    /**
     * EXAMPLE 5: Archive old notifications (procedure).
     */
    public void archiveOldNotifications(int daysOld) {
        System.out.println("\n=== Archiving Old Notifications ===\n");

        long archived = dao.procedureArchiveOldNotifications(daysOld);
        System.out.println("✓ Archived " + archived + " read notifications older than " + 
            daysOld + " days\n");
    }

    /**
     * EXAMPLE 6: Bulk operations (procedures).
     */
    public void performBulkOperations(String userId) {
        System.out.println("\n=== Bulk Operations ===\n");

        // PROCEDURE: Mark all MARKS notifications as read
        long marksUpdated = dao.procedureMarkNotificationsByType(userId, 
            Notification.TYPE_MARKS, true);
        System.out.println("✓ Marked " + marksUpdated + " MARKS notifications as read");

        // PROCEDURE: Get notification statistics
        Document stats = dao.procedureGetNotificationStats(userId);
        System.out.println("✓ Statistics: " + stats.toJson());

        // PROCEDURE: Cleanup with policy
        long cleaned = dao.procedureCleanupByPolicy(90, 1000);
        System.out.println("✓ Cleaned up " + cleaned + " notifications by policy\n");
    }

    /**
     * EXAMPLE 7: Migrate user notifications (procedure).
     */
    public void migrateUserNotifications(String oldUserId, String newUserId) {
        System.out.println("\n=== Migrating User Notifications ===\n");

        long migrated = dao.procedureMigrateNotificationsToUser(oldUserId, newUserId);
        System.out.println("✓ Migrated " + migrated + " notifications from " + 
            oldUserId.substring(0, 8) + " to " + newUserId.substring(0, 8) + "\n");
    }

    /**
     * EXAMPLE 8: Delete all notifications (procedure - dangerous!).
     */
    public void deleteAllUserNotifications(String userId) {
        System.out.println("\n=== Deleting All User Notifications ===\n");

        long deleted = dao.procedureDeleteAllNotificationsForUser(userId);
        System.out.println("✓ Deleted " + deleted + " notifications for user " + 
            userId.substring(0, 8) + "\n");
    }

    /**
     * EXAMPLE 9: Schedule periodic announcement (trigger).
     */
    public void schedulePeriodicAnnouncement(String message, List<String> studentIds) {
        System.out.println("\n=== Scheduling Periodic Announcement ===\n");

        Document metadata = new Document()
                .append("source", "ScheduledAnnouncement")
                .append("priority", "normal");

        // Schedule to run every 7 days
        service.schedulePeriodicBroadcast(7, TimeUnit.DAYS, studentIds, 
            message, Notification.TYPE_ANNOUNCEMENT, metadata);

        System.out.println("✓ Scheduled periodic announcement every 7 days\n");
    }

    /**
     * EXAMPLE 10: Graceful shutdown.
     */
    public void shutdownNotificationSystem() {
        System.out.println("\n=== Shutting Down Notification System ===\n");

        changeListener.stop();
        service.shutdown();

        System.out.println("✓ Notification system shutdown complete\n");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MAIN: Run all examples
    // ══════════════════════════════════════════════════════════════════════════

    public static void main(String[] args) throws InterruptedException {
        NotificationSystemExample example = new NotificationSystemExample();

        // Initialize system
        example.initializeNotificationSystem();

        // Simulate example operations
        String testUserId = "507f1f77bcf86cd799439011";  // Sample ObjectId hex
        List<String> testStudentIds = Arrays.asList(
            "507f1f77bcf86cd799439011",
            "507f1f77bcf86cd799439012",
            "507f1f77bcf86cd799439013"
        );

        // Example workflows
        example.publishMarksNotification("CAT-1", "Database Systems", testStudentIds);
        example.displayStudentNotificationDashboard(testUserId);
        example.performBulkOperations(testUserId);
        example.schedulePeriodicAnnouncement("System Maintenance Tonight", testStudentIds);

        // Wait a bit to see trigger outputs
        Thread.sleep(2000);

        // Cleanup
        example.shutdownNotificationSystem();

        System.out.println("\n=== Example Completed ===\n");
    }
}
