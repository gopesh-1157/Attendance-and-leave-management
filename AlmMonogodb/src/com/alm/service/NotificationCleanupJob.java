package com.alm.service;

import com.alm.dao.NotificationDAO;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * NotificationCleanupJob — scheduled background job that prunes notifications
 * older than 90 days from the notifications collection.
 *
 * Runs once at startup, then every 24 hours.
 *
 * Note: MongoDB's TTL index (created by MongoIndexInitializer) handles the
 * same pruning automatically at the DB level. This job is a belt-and-suspenders
 * approach for environments where TTL indexes may not be available (e.g.
 * MongoDB Atlas free tier M0 limits).
 *
 * Usage:
 *   NotificationCleanupJob.scheduleDaily();   // called in ApplicationStartup.start()
 *   NotificationCleanupJob.shutdown();         // called in ApplicationStartup.stop()
 */
public final class NotificationCleanupJob {

    private static final long RETENTION_DAYS = 90;
    private static final long RETENTION_MS   = RETENTION_DAYS * 24 * 60 * 60 * 1000L;

    private static ScheduledExecutorService scheduler;

    private NotificationCleanupJob() {}

    /** Schedules the cleanup job. Safe to call multiple times (no-ops if already scheduled). */
    public static synchronized void scheduleDaily() {
        if (scheduler != null && !scheduler.isShutdown()) return;

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "notif-cleanup");
            t.setDaemon(true); // don't prevent JVM shutdown
            return t;
        });

        // Run immediately, then every 24 hours
        scheduler.scheduleAtFixedRate(
                NotificationCleanupJob::runCleanup,
                0L, 24L, TimeUnit.HOURS
        );
        System.out.println("[NotificationCleanupJob] Scheduled — retains " +
                RETENTION_DAYS + " days of notifications.");
    }

    /** Stops the scheduler. Called on application shutdown. */
    public static synchronized void shutdown() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
        }
    }

    private static void runCleanup() {
        try {
            long cutoff  = System.currentTimeMillis() - RETENTION_MS;
            long deleted = new NotificationDAO().deleteOlderThan(cutoff);
            if (deleted > 0) {
                System.out.println("[NotificationCleanupJob] Deleted " + deleted +
                        " notifications older than " + RETENTION_DAYS + " days.");
            }
        } catch (Exception e) {
            System.err.println("[NotificationCleanupJob] Error: " + e.getMessage());
        }
    }
}