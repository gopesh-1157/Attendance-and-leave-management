package com.alm.service;

import com.alm.dao.NotificationDAO;
import javafx.application.Platform;
import javafx.scene.control.Label;
import org.bson.Document;

import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * NotificationPoller — drives the real-time sidebar badge and dashboard refresh.
 *
 * Uses a {@link ScheduledExecutorService} to poll MongoDB every 30 seconds on a
 * background thread. UI updates are dispatched via {@link Platform#runLater}.
 * This avoids blocking the JavaFX application thread during DB queries.
 *
 * ── Usage in StudentDashboard ─────────────────────────────────────────────────
 *
 *   // 1. Create on login
 *   NotificationPoller poller = new NotificationPoller(student.getId().toHexString());
 *
 *   // 2. Bind the sidebar badge label
 *   poller.bindBadgeLabel(unreadBadgeLabel);
 *
 *   // 3. Register a callback to refresh the notifications table
 *   poller.onNewNotifications(notifications -> {
 *       refreshNotifTable(notifications); // runs on FX thread automatically
 *   });
 *
 *   // 4. Start polling
 *   poller.start();
 *
 *   // 5. Stop on logout / window close
 *   poller.stop();
 */
public class NotificationPoller {

    private static final int POLL_INTERVAL_SEC = 10; // Reduced for more dynamic feel

    private final NotificationDAO notifDAO;
    private final String          userId;

    private ScheduledExecutorService      executor;
    private Label                         badgeLabel;
    private Consumer<List<Document>>      onNewNotif;
    private Runnable                      onBadgeUpdate;
    private volatile long                 lastKnownCount = -1;
    private volatile long                 lastProcessedTimestamp = 0;

    public NotificationPoller(String userId) {
        this.userId   = userId;
        this.notifDAO = new NotificationDAO();
    }

    // ── Configuration ─────────────────────────────────────────────────────────

    /**
     * Binds a Label that shows the unread notification count.
     * The label is updated on every poll cycle (via Platform.runLater).
     */
    public NotificationPoller bindBadgeLabel(Label label) {
        this.badgeLabel = label;
        return this;
    }

    /**
     * Registers a callback invoked when new (unread) notifications are detected.
     * The callback receives the full list of unread documents.
     * Always called on the JavaFX application thread.
     */
    public NotificationPoller onNewNotifications(Consumer<List<Document>> callback) {
        this.onNewNotif = callback;
        return this;
    }

    /**
     * Optional: callback invoked on every badge update (regardless of whether count changed).
     * Useful for refreshing summary cards. Called on the JavaFX thread.
     */
    public NotificationPoller onEveryPoll(Runnable callback) {
        this.onBadgeUpdate = callback;
        return this;
    }

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    /**
     * Starts polling. Performs an immediate first poll, then every 30 seconds.
     * DB queries run on a background daemon thread.
     */
    public void start() {
        if (executor != null) stop();

        executor = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "NotifPoller-" + userId.substring(0, Math.min(8, userId.length())));
            t.setDaemon(true);
            return t;
        });
        executor.scheduleAtFixedRate(this::poll, 0, POLL_INTERVAL_SEC, TimeUnit.SECONDS);
    }

    /** Stops polling and releases the background thread. */
    public void stop() {
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
    }

    /** Returns true if the poller is currently active. */
    public boolean isRunning() {
        return executor != null && !executor.isShutdown();
    }

    // ── Trigger an immediate refresh ──────────────────────────────────────────

    /**
     * Forces an immediate poll outside of the scheduled cycle.
     * Useful after the user manually dismisses notifications.
     */
    public void pollNow() {
        if (executor != null && !executor.isShutdown()) {
            executor.submit(this::poll);
        } else {
            // Fallback: run inline if executor not available
            poll();
        }
    }

    // ── Core poll logic (runs on background thread) ───────────────────────────

    private void poll() {
        try {
            long unread = notifDAO.countUnread(userId);
            List<Document> unreadDocs = notifDAO.findUnreadForUser(userId);
            
            final List<Document> newDocs;
            long latestTs = 0;
            if (!unreadDocs.isEmpty()) {
                latestTs = unreadDocs.get(0).getLong("createdAt");
            }

            // Trigger if count changed OR if we see a newer notification than before
            if (onNewNotif != null && (unread != lastKnownCount || latestTs > lastProcessedTimestamp) && unread > 0) {
                newDocs = unreadDocs;
            } else {
                newDocs = null;
            }
            
            lastKnownCount = unread;
            if (latestTs > 0) lastProcessedTimestamp = latestTs;

            // Dispatch all UI updates to the JavaFX thread
            Platform.runLater(() -> {
                if (badgeLabel != null) {
                    badgeLabel.setText(unread > 0 ? String.valueOf(unread) : "");
                    badgeLabel.setVisible(unread > 0);
                }
                if (newDocs != null && onNewNotif != null) {
                    onNewNotif.accept(newDocs);
                }
                if (onBadgeUpdate != null) {
                    onBadgeUpdate.run();
                }
            });

        } catch (Exception e) {
            System.err.println("[NotificationPoller] Poll error: " + e.getMessage());
        }
    }

    // ── Formatting helper for dashboard tables ────────────────────────────────

    /**
     * Formats a notification document's createdAt into a readable string.
     * Output examples: "Today 9:30 AM", "Yesterday 2:15 PM", "Apr 5, 9:30 AM"
     */
    public static String formatTime(Document notif) {
        if (notif == null) return "";
        Long ts = notif.getLong("createdAt");
        if (ts == null) return "";
        try {
            java.time.Instant instant = java.time.Instant.ofEpochMilli(ts);
            java.time.LocalDateTime ldt  = java.time.LocalDateTime.ofInstant(instant, ZoneId.systemDefault());
            java.time.LocalDateTime now  = java.time.LocalDateTime.now();
            java.time.format.DateTimeFormatter timeFmt = java.time.format.DateTimeFormatter.ofPattern("h:mm a");
            java.time.format.DateTimeFormatter fullFmt = java.time.format.DateTimeFormatter.ofPattern("MMM d, h:mm a");

            if (ldt.toLocalDate().equals(now.toLocalDate())) {
                return "Today " + ldt.format(timeFmt);
            }
            if (ldt.toLocalDate().equals(now.toLocalDate().minusDays(1))) {
                return "Yesterday " + ldt.format(timeFmt);
            }
            return ldt.format(fullFmt);
        } catch (Exception e) {
            return "";
        }
    }
}