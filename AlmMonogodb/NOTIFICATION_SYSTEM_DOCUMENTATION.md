# Notification System: Functions, Procedures, and Triggers

## Overview

This document summarizes the comprehensive notification system enhancements added to your ALM MongoDB project. The system provides **functions**, **procedures**, **triggers**, and **scheduled tasks** for managing student notifications.

---

## 1. PROCEDURES (Database Operations) - NotificationDAO

Procedures are complex, multi-step database operations that execute atomic transactions.

### Added Procedures:

#### 1.1 `procedureArchiveOldNotifications(int daysOld)`
- **Purpose**: Archive (delete) old read notifications based on age
- **Parameters**: Number of days old to archive
- **Returns**: Count of archived notifications
- **Use Case**: Regular data retention cleanup

#### 1.2 `procedureMarkNotificationsByType(String userId, String type, boolean isRead)`
- **Purpose**: Bulk update notification status by type for a user
- **Parameters**: User ID, notification type, new read status
- **Returns**: Count of updated notifications
- **Use Case**: Mark all MARKS notifications as read at once

#### 1.3 `procedureMigrateNotificationsToUser(String oldUserId, String newUserId)`
- **Purpose**: Migrate all notifications from one user to another
- **Parameters**: Source and destination user IDs
- **Returns**: Count of migrated notifications
- **Use Case**: Account merge or user reassignment

#### 1.4 `procedureDeleteAllNotificationsForUser(String userId)`
- **Purpose**: Delete all notifications for a user (account deletion)
- **Parameters**: User ID
- **Returns**: Count of deleted notifications
- **Use Case**: User account deactivation

#### 1.5 `procedureDeleteNotificationsByType(String type)`
- **Purpose**: Purge all notifications of a specific type
- **Parameters**: Notification type (LEAVE, MARKS, etc.)
- **Returns**: Count of deleted notifications
- **Use Case**: Removing deprecated notification types

#### 1.6 `procedureBroadcastWithMetadata(List<String> userIds, String message, String type, Document metadata)`
- **Purpose**: Batch create notifications with custom metadata
- **Parameters**: Recipient list, message, type, and metadata document
- **Returns**: None
- **Use Case**: Broadcasting marks publish with exam details

#### 1.7 `procedureGetNotificationStats(String userId)`
- **Purpose**: Get notification statistics grouped by type
- **Parameters**: User ID
- **Returns**: Document with type-based counts (total and unread)
- **Use Case**: Dashboard analytics

#### 1.8 `procedureCleanupByPolicy(int daysToKeep, int maxPerUser)`
- **Purpose**: Comprehensive cleanup by retention policy
- **Parameters**: Days to keep, max notifications per user
- **Returns**: Total count deleted
- **Use Case**: Scheduled data maintenance

---

## 2. FUNCTIONS (Business Logic) - NotificationService

Functions are utility methods that implement business logic and business rules.

### Added Functions:

#### 2.1 `sendNotificationWithPriority(String userId, String message, String type, int priority)`
- **Purpose**: Send notification with priority level (LOW, NORMAL, HIGH, URGENT)
- **High/Urgent**: Triggers callback immediately
- **Use Case**: Prioritizing critical notifications

#### 2.2 `getNotificationBreakdown(String userId)`
- **Returns**: Map of notification type → count
- **Use Case**: Dashboard summary display

#### 2.3 `getNotificationSummary(String userId)`
- **Returns**: Comprehensive summary document with metrics
- **Use Case**: Dashboard metrics and analytics

#### 2.4 `hasCriticalUnreadNotifications(String userId, String... criticalTypes)`
- **Returns**: Boolean if critical unread exists
- **Use Case**: UI badge indicators

#### 2.5 `formatNotificationForDisplay(Notification notification, ZoneId zone)`
- **Returns**: Formatted string with icon, message, and time
- **Use Case**: Display formatting

#### 2.6 `getNotificationsFiltered(String userId, int limit, boolean onlyUnread, String... types)`
- **Returns**: Filtered notification list
- **Use Case**: Dashboard table filtering

---

## 3. TRIGGERS (Event Callbacks) - NotificationService

Triggers are event handlers that fire when specific operations occur.

### Service-Level Triggers:

#### 3.1 `onNotificationCreated(Consumer<Notification> callback)`
- **Fires**: When notification is created
- **Receives**: Notification object
- **Use Case**: Alert administrators of high-priority notifications

#### 3.2 `onNotificationRead(Consumer<String> callback)`
- **Fires**: When notification is marked as read
- **Receives**: Notification ID
- **Use Case**: Update dashboard counters

#### 3.3 `onNotificationDeleted(Consumer<Document> callback)`
- **Fires**: When notification is deleted
- **Receives**: Deleted document
- **Use Case**: Audit logging

#### 3.4 `onCleanupCompleted(Runnable callback)`
- **Fires**: When automatic cleanup finishes
- **Use Case**: Logging, metrics collection

---

## 4. CHANGE STREAM TRIGGERS - NotificationChangeStreamListener

Real-time database monitoring using MongoDB Change Streams for instant notifications.

### Change Stream Events:

#### 4.1 `onInsert(Consumer<Document> callback)`
- **Fires**: Immediately when a new notification is created
- **Real-time**: Yes (sub-second latency)
- **Use Case**: Live dashboard updates, real-time alerts

#### 4.2 `onUpdate(Consumer<Document> callback)`
- **Fires**: When a notification is modified (e.g., marked as read)
- **Real-time**: Yes
- **Use Case**: Sync UI state across instances

#### 4.3 `onDelete(Consumer<Document> callback)`
- **Fires**: When a notification is deleted
- **Real-time**: Yes
- **Use Case**: Cleanup handlers, audit logs

#### 4.4 `onError(Consumer<Exception> callback)`
- **Fires**: On stream errors
- **Use Case**: Error logging and recovery

### Filtering Options:

#### 4.5 `filterByUser(String userId)`
- **Returns**: Filtered listener for specific user
- **Use Case**: Per-user real-time updates

#### 4.6 `filterByType(String type)`
- **Returns**: Filtered listener for notification type
- **Use Case**: Type-specific handlers (e.g., only MARKS)

---

## 5. SCHEDULED TASKS / TIMERS

Automatic background tasks that run on schedule:

#### 5.1 `scheduleAutomaticCleanup(long interval, TimeUnit unit, int daysToKeep, int maxPerUser)`
- **Purpose**: Periodically cleanup old notifications
- **Default**: Every 24 hours, keep 90 days, max 1000 per user
- **Started By**: `service.initialize()`

#### 5.2 `scheduleAutomaticArchival(long interval, TimeUnit unit, int daysOld)`
- **Purpose**: Archive old read notifications
- **Default**: Every 7 days
- **Use Case**: Performance optimization

#### 5.3 `schedulePeriodicBroadcast(long interval, TimeUnit unit, List<String> userIds, String message, String type, Document metadata)`
- **Purpose**: Send recurring announcements
- **Use Case**: Weekly maintenance notices, recurring alerts

#### 5.4 `scheduleImmediateCleanup(int daysToKeep, int maxPerUser)`
- **Returns**: ScheduledFuture for monitoring
- **Use Case**: One-time cleanup on admin command

---

## 6. Integration Architecture

```
┌─────────────────────────────────────────────────────────────────┐
│                     Application Layer                             │
│  (StudentDashboard, AdminDashboard, NotificationPoller)          │
└─────────────────────────────────────────────────────────────────┘
                            ↓
┌─────────────────────────────────────────────────────────────────┐
│              NotificationService (BUSINESS LOGIC)                │
│  - FUNCTIONS: sendNotificationWithPriority, getNotificationX...  │
│  - TRIGGERS: onNotificationCreated, onNotificationRead, ...      │
│  - SCHEDULERS: scheduleAutomaticCleanup, scheduleArchival, ...   │
└─────────────────────────────────────────────────────────────────┘
                            ↓
┌──────────────────────┐   ┌──────────────────────────────────────┐
│  NotificationDAO     │   │ NotificationChangeStreamListener     │
│  (PROCEDURES)        │   │ (REAL-TIME TRIGGERS)                 │
│                      │   │                                      │
│ - Archive            │   │ - onInsert (sub-second)             │
│ - Bulk Update        │   │ - onUpdate (real-time)              │
│ - Migrate            │   │ - onDelete (immediate)              │
│ - Cleanup            │   │ - filterByUser, filterByType        │
│ - GetStats           │   │ - Error handling                    │
└──────────────────────┘   └──────────────────────────────────────┘
                            ↓
┌─────────────────────────────────────────────────────────────────┐
│                  MongoDB Collection                               │
│              (notifications)                                      │
│  {userId, message, type, isRead, createdAt, metadata, ...}       │
└─────────────────────────────────────────────────────────────────┘
```

---

## 7. Usage Examples

### Example 1: Publishing Marks to Students
```java
// Send notification with metadata
List<String> studentIds = Arrays.asList("id1", "id2", "id3");
Document metadata = new Document()
    .append("examName", "CAT-1")
    .append("subject", "Database Systems");

notificationDAO.procedureBroadcastWithMetadata(
    studentIds, 
    "CAT-1 marks published for DBMS", 
    Notification.TYPE_MARKS, 
    metadata
);

// Also send high-priority notification
notificationService.sendNotificationWithPriority(
    studentIds.get(0),
    "Your CAT-1 marks are ready!",
    Notification.TYPE_MARKS,
    NotificationService.PRIORITY_HIGH
);
```

### Example 2: Real-Time Dashboard Updates
```java
// Setup change stream listener
NotificationChangeStreamListener listener = new NotificationChangeStreamListener();

listener.onInsert(doc -> {
    System.out.println("New notification: " + doc.getString("message"));
    // Update dashboard in real-time
    updateDashboardTable(doc);
});

listener.onUpdate(doc -> {
    if (doc.getBoolean("isRead")) {
        // Sync read status
        syncReadStatus(doc);
    }
});

listener.start();
```

### Example 3: Scheduled Cleanup
```java
NotificationService service = NotificationService.getInstance();
service.initialize();  // Starts 24-hour cleanup schedule

// Or schedule manual cleanup
service.scheduleImmediateCleanup(90, 1000);  // Keep 90 days, max 1000 per user
```

### Example 4: Dashboard Summary
```java
Document summary = notificationService.getNotificationSummary(userId);
System.out.println("Total: " + summary.getLong("totalNotifications"));
System.out.println("Unread: " + summary.getLong("unreadCount"));

Map<String, Long> breakdown = notificationService.getNotificationBreakdown(userId);
breakdown.forEach((type, count) -> 
    System.out.println(type + ": " + count)
);
```

### Example 5: Event Handlers
```java
NotificationService service = NotificationService.getInstance();

// Alert on high-priority notifications
service.onNotificationCreated(notif -> {
    if (notif.getType().equals(Notification.TYPE_MARKS)) {
        sendAlert("Marks published: " + notif.getMessage());
    }
});

// Cleanup callback
service.onCleanupCompleted(() -> {
    System.out.println("Database cleanup completed");
});
```

---

## 8. File Structure

New files added:
```
src/com/alm/
├── dao/
│   └── NotificationDAO.java           (Added procedures)
├── service/
│   ├── NotificationService.java       (New - Functions & Triggers)
│   ├── NotificationChangeStreamListener.java (New - Change Stream Triggers)
│   └── NotificationSystemExample.java (New - Usage examples)
└── model/
    └── Notification.java              (Existing - No changes)
```

---

## 9. Key Features Summary

| Feature | Type | Count | Purpose |
|---------|------|-------|---------|
| **Procedures** | Database Ops | 8 | Bulk operations, cleanup, migration |
| **Functions** | Business Logic | 6 | Utility, filtering, formatting |
| **Service Triggers** | Event Handlers | 4 | Notification events, cleanup events |
| **Change Stream Triggers** | Real-time | 4 | INSERT, UPDATE, DELETE, ERROR |
| **Scheduled Tasks** | Automation | 4 | Cleanup, archival, broadcast, manual |
| **Filtering** | Real-time | 2 | By user, by type |

---

## 10. Best Practices

1. **Initialize on Startup**: Call `NotificationService.getInstance().initialize()` in your application startup
2. **Register Triggers**: Register event handlers before starting change streams
3. **Graceful Shutdown**: Call `service.shutdown()` on application exit
4. **Error Handling**: Always register `onError` callbacks for change streams
5. **Cleanup Policies**: Adjust retention periods based on your data volume
6. **Metadata**: Use metadata in broadcasts for richer notification context

---

## 11. Configuration

Edit cleanup policies in `ApplicationStartup.java`:
```java
NotificationService service = NotificationService.getInstance();

// Keep 90 days of notifications, max 1000 per user
service.scheduleAutomaticCleanup(24, TimeUnit.HOURS, 90, 1000);

// Archive read notifications older than 30 days
service.scheduleAutomaticArchival(7, TimeUnit.DAYS, 30);
```

---

## Complete Implementation Status

✅ **8 Procedures** - Database-level operations  
✅ **6 Functions** - Business logic utilities  
✅ **4 Service Triggers** - Event callbacks  
✅ **4 Change Stream Triggers** - Real-time monitoring  
✅ **4 Scheduled Tasks** - Automation  
✅ **2 Filtering Options** - Query customization  
✅ **Full Example Implementation** - Runnable demonstration  

All code compiles successfully with zero errors in new files.
