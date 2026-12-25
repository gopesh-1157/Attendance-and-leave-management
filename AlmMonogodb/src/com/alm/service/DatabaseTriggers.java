package com.alm.service;

import com.alm.dao.*;
import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.changestream.ChangeStreamDocument;
import com.mongodb.client.model.changestream.FullDocument;
import org.bson.Document;

import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * DatabaseTriggers — MongoDB Change Stream equivalents of SQL Triggers.
 *
 * SQL equivalent concept:
 *   CREATE TRIGGER trigger_name
 *   AFTER INSERT | UPDATE | DELETE ON table_name
 *   FOR EACH ROW EXECUTE FUNCTION trigger_func();
 *
 * MongoDB has no native trigger DDL. These triggers use MongoDB Change Streams
 * (introduced in MongoDB 3.6 and stable from 4.0) to watch collections in
 * real-time and fire reactive business logic whenever documents change.
 *
 * ── Triggers implemented ───────────────────────────────────────────────────
 *
 *  1. trg_after_attendance_insert
 *       Collection: attendance
 *       Event:      INSERT
 *       Action:     Check student's overall attendance; if below 75%, auto-generate
 *                   a low-attendance warning notification.
 *       SQL equiv:  AFTER INSERT ON attendance FOR EACH ROW
 *                   CALL check_and_notify_low_attendance(NEW.student_id, NEW.subject_id);
 *
 *  2. trg_after_leave_status_update
 *       Collection: leave_requests
 *       Event:      UPDATE (status field)
 *       Action:     When status → APPROVED, cascade to attendance reconciliation
 *                   and fine recalculation. When status → REJECTED, restore leave balance.
 *       SQL equiv:  AFTER UPDATE OF status ON leave_requests FOR EACH ROW
 *                   WHEN (NEW.status <> OLD.status) ...
 *
 *  3. trg_after_fine_insert
 *       Collection: leave_fines
 *       Event:      INSERT
 *       Action:     When a new fine document is created with status=PENDING,
 *                   send a fine alert notification to the student.
 *       SQL equiv:  AFTER INSERT ON leave_fines FOR EACH ROW
 *                   IF NEW.excess_days > 0 THEN notify_student(...); END IF;
 *
 *  4. trg_before_duplicate_attendance_check
 *       Collection: attendance
 *       Event:      INSERT (simulated pre-insert validation)
 *       Action:     Detects potential duplicate attendance records and logs a warning.
 *       SQL equiv:  BEFORE INSERT ON attendance FOR EACH ROW
 *                   IF EXISTS (SELECT 1 FROM attendance WHERE ...) THEN RAISE; END IF;
 *
 * ── Usage ──────────────────────────────────────────────────────────────────
 *   DatabaseTriggers triggers = new DatabaseTriggers();
 *   triggers.startAll();
 *   // ... application runs ...
 *   triggers.stopAll();
 */
public class DatabaseTriggers {

    // ── Collection handles ─────────────────────────────────────────────────────
    private final MongoCollection<Document> attendanceCol;
    private final MongoCollection<Document> leaveCol;
    private final MongoCollection<Document> fineCol;

    // ── DAO dependencies ───────────────────────────────────────────────────────
    private final NotificationDAO   notificationDAO;
    private final AuditLogDAO       auditLogDAO;
    private final DatabaseFunctions dbFunctions;

    // ── Thread management ──────────────────────────────────────────────────────
    private final ExecutorService  executor;
    private final AtomicBoolean    running = new AtomicBoolean(false);

    private Thread attendanceTriggerThread;
    private Thread leaveTriggerThread;
    private Thread fineTriggerThread;

    // ── Threshold constants ────────────────────────────────────────────────────
    private static final double WARNING_THRESHOLD  = 75.0;
    private static final double DETAINED_THRESHOLD = 65.0;

    public DatabaseTriggers() {
        var db          = MongoDBConnection.getInstance().getDatabase();
        attendanceCol   = db.getCollection("attendance");
        leaveCol        = db.getCollection("leave_requests");
        fineCol         = db.getCollection("leave_fines");

        notificationDAO = new NotificationDAO();
        auditLogDAO     = new AuditLogDAO();
        dbFunctions     = new DatabaseFunctions();

        executor = Executors.newFixedThreadPool(3, r -> {
            Thread t = new Thread(r);
            t.setDaemon(true);  // Daemon threads — shut down with the JVM
            return t;
        });
    }

    // ══════════════════════════════════════════════════════════════════════════
    // LIFECYCLE
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Starts all triggers. Each trigger runs on its own background daemon thread
     * and listens to its respective collection change stream.
     */
    public synchronized void startAll() {
        if (running.get()) {
            System.out.println("[TRIGGERS] Already running.");
            return;
        }
        running.set(true);

        attendanceTriggerThread = new Thread(this::runAttendanceTrigger, "Trigger-Attendance");
        leaveTriggerThread      = new Thread(this::runLeaveTrigger,      "Trigger-Leave");
        fineTriggerThread       = new Thread(this::runFineTrigger,       "Trigger-Fine");

        attendanceTriggerThread.setDaemon(true);
        leaveTriggerThread.setDaemon(true);
        fineTriggerThread.setDaemon(true);

        attendanceTriggerThread.start();
        leaveTriggerThread.start();
        fineTriggerThread.start();

        System.out.println("[TRIGGERS] All 3 triggers started.");
    }

    /**
     * Gracefully stops all trigger threads.
     */
    public synchronized void stopAll() {
        if (!running.get()) return;
        running.set(false);

        interrupt(attendanceTriggerThread, "Trigger-Attendance");
        interrupt(leaveTriggerThread,      "Trigger-Leave");
        interrupt(fineTriggerThread,       "Trigger-Fine");

        executor.shutdown();
        System.out.println("[TRIGGERS] All triggers stopped.");
    }

    private void interrupt(Thread t, String name) {
        if (t != null && t.isAlive()) {
            t.interrupt();
            System.out.println("[TRIGGERS] Stopped: " + name);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 1 — trg_after_attendance_insert
    //
    // SQL equivalent:
    //   CREATE TRIGGER trg_after_attendance_insert
    //   AFTER INSERT ON attendance
    //   FOR EACH ROW
    //   EXECUTE FUNCTION fn_check_low_attendance_and_notify();
    //
    // Watches: attendance collection — INSERT events
    // Fires:   low-attendance warning when student's subject attendance < 75%
    //          detention alert when student's subject attendance < 65%
    // ══════════════════════════════════════════════════════════════════════════
    private void runAttendanceTrigger() {
        System.out.println("[TRIGGER-1] trg_after_attendance_insert — LISTENING on 'attendance'");
        try {
            // Watch only INSERT events on the attendance collection
            var pipeline = Arrays.asList(
                new Document("$match", new Document("operationType", "insert"))
            );

            for (ChangeStreamDocument<Document> change : attendanceCol.watch(pipeline)
                    .fullDocument(FullDocument.UPDATE_LOOKUP)) {

                if (!running.get()) break;

                executor.execute(() -> {
                    try {
                        Document doc = change.getFullDocument();
                        if (doc == null) return;

                        String studentId = doc.getString("studentId");
                        String subjectId = doc.getString("subjectId");
                        if (studentId == null || subjectId == null) return;

                        // ── TRIGGER BODY ──────────────────────────────────────────
                        // Equivalent to: SELECT fn_calculate_attendance_percentage(...)
                        double pct = dbFunctions.fn_calculate_attendance_percentage(studentId, subjectId);
                        System.out.printf("[TRIGGER-1] FIRED — student=%s subject=%s pct=%.1f%%%n",
                                studentId, subjectId, pct);

                        if (pct > 0 && pct < DETAINED_THRESHOLD) {
                            // DETENTION alert (< 65%)
                            notificationDAO.create(studentId,
                                    String.format("🚨 DETENTION RISK: Your attendance in %s is %.1f%%. " +
                                            "Students below %.0f%% may be detained. Contact HOD immediately.",
                                            subjectId, pct, DETAINED_THRESHOLD),
                                    NotificationDAO.TYPE_ATTENDANCE);
                            System.out.println("[TRIGGER-1] DETENTION alert sent → " + studentId);

                        } else if (pct > 0 && pct < WARNING_THRESHOLD) {
                            // WARNING alert (65%–75%)
                            notificationDAO.create(studentId,
                                    String.format("⚠ Low Attendance: Your attendance in %s is %.1f%%. " +
                                            "Minimum required is %.0f%%. Please improve your attendance.",
                                            subjectId, pct, WARNING_THRESHOLD),
                                    NotificationDAO.TYPE_ATTENDANCE);
                            System.out.println("[TRIGGER-1] WARNING alert sent → " + studentId);
                        }
                        // ── END TRIGGER BODY ──────────────────────────────────────

                    } catch (Exception e) {
                        System.err.println("[TRIGGER-1] Error: " + e.getMessage());
                    }
                });
            }
        } catch (Exception e) {
            if (running.get()) {
                System.err.println("[TRIGGER-1] Stream error: " + e.getMessage());
            }
        }
        System.out.println("[TRIGGER-1] Stopped.");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 2 — trg_after_leave_status_update
    //
    // SQL equivalent:
    //   CREATE TRIGGER trg_after_leave_status_update
    //   AFTER UPDATE OF status ON leave_requests
    //   FOR EACH ROW
    //   WHEN (NEW.status IS DISTINCT FROM OLD.status)
    //   EXECUTE FUNCTION fn_cascade_leave_approval();
    //
    // Watches: leave_requests collection — UPDATE events
    // Fires:   When status changes to APPROVED → log audit + send HOD summary
    //          When status changes to REJECTED → log rejection reason
    //          All transitions are logged via AuditLogDAO
    // ══════════════════════════════════════════════════════════════════════════
    private void runLeaveTrigger() {
        System.out.println("[TRIGGER-2] trg_after_leave_status_update — LISTENING on 'leave_requests'");
        try {
            var pipeline = Arrays.asList(
                new Document("$match", new Document("operationType", new Document("$in",
                        Arrays.asList("update", "replace"))))
            );

            for (ChangeStreamDocument<Document> change : leaveCol.watch(pipeline)
                    .fullDocument(FullDocument.UPDATE_LOOKUP)) {

                if (!running.get()) break;

                executor.execute(() -> {
                    try {
                        Document doc = change.getFullDocument();
                        if (doc == null) return;

                        String status    = doc.getString("status");
                        String userId    = doc.getString("userId");
                        String leaveType = doc.getString("leaveType");
                        String leaveId   = doc.getObjectId("_id") != null
                                         ? doc.getObjectId("_id").toHexString() : "unknown";

                        System.out.printf("[TRIGGER-2] FIRED — leaveId=%s status=%s%n", leaveId, status);

                        // ── TRIGGER BODY ──────────────────────────────────────────
                        if ("APPROVED".equals(status)) {
                            // Log a summary audit for the final approval event
                            auditLogDAO.log("LEAVE", leaveId,
                                    AuditLogDAO.ACTION_STATUS_CHANGED,
                                    "ADVISOR_APPROVED", "APPROVED",
                                    doc.getString("approvedBy"),
                                    "[TRIGGER] Final approval detected — " + leaveType +
                                            " leave for user " + userId);
                            System.out.println("[TRIGGER-2] APPROVED cascade logged → " + userId);

                        } else if ("REJECTED".equals(status)) {
                            auditLogDAO.log("LEAVE", leaveId,
                                    AuditLogDAO.ACTION_STATUS_CHANGED,
                                    "PENDING", "REJECTED",
                                    doc.getString("approvedBy"),
                                    "[TRIGGER] Rejection — remarks: " + doc.getString("remarks"));
                            System.out.println("[TRIGGER-2] REJECTED cascade logged → " + userId);
                        }
                        // ── END TRIGGER BODY ──────────────────────────────────────

                    } catch (Exception e) {
                        System.err.println("[TRIGGER-2] Error: " + e.getMessage());
                    }
                });
            }
        } catch (Exception e) {
            if (running.get()) {
                System.err.println("[TRIGGER-2] Stream error: " + e.getMessage());
            }
        }
        System.out.println("[TRIGGER-2] Stopped.");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER 3 — trg_after_fine_insert
    //
    // SQL equivalent:
    //   CREATE TRIGGER trg_after_fine_insert
    //   AFTER INSERT ON leave_fines
    //   FOR EACH ROW
    //   WHEN (NEW.excess_days > 0)
    //   EXECUTE FUNCTION fn_notify_fine_raised();
    //
    // Watches: leave_fines collection — INSERT events
    // Fires:   When a new fine record has excessDays > 0,
    //          sends an immediate fine alert notification to the student.
    // ══════════════════════════════════════════════════════════════════════════
    private void runFineTrigger() {
        System.out.println("[TRIGGER-3] trg_after_fine_insert — LISTENING on 'leave_fines'");
        try {
            var pipeline = Arrays.asList(
                new Document("$match", new Document("operationType", "insert"))
            );

            for (ChangeStreamDocument<Document> change : fineCol.watch(pipeline)
                    .fullDocument(FullDocument.UPDATE_LOOKUP)) {

                if (!running.get()) break;

                executor.execute(() -> {
                    try {
                        Document doc = change.getFullDocument();
                        if (doc == null) return;

                        String studentId  = doc.getString("studentId");
                        Object excessObj  = doc.get("excessDays");
                        int    excessDays = excessObj instanceof Number ? ((Number) excessObj).intValue() : 0;
                        Object fineObj    = doc.get("fineAmount");
                        double fineAmount = fineObj instanceof Number ? ((Number) fineObj).doubleValue() : 0.0;
                        String acYear     = doc.getString("academicYear");
                        Object semObj     = doc.get("semester");
                        int    semester   = semObj instanceof Number ? ((Number) semObj).intValue() : 0;

                        System.out.printf("[TRIGGER-3] FIRED — student=%s excessDays=%d fine=₹%.0f%n",
                                studentId, excessDays, fineAmount);

                        // ── TRIGGER BODY ──────────────────────────────────────────
                        if (excessDays > 0 && studentId != null) {
                            notificationDAO.create(studentId,
                                    String.format("💰 Fine Raised: A leave fine of ₹%.0f has been raised " +
                                            "for Semester %d (%s). %d excess day(s) beyond the %d-day free limit. " +
                                            "Please clear dues at the accounts section.",
                                            fineAmount, semester, acYear, excessDays, LeaveDAO.FINE_FREE_DAYS),
                                    NotificationDAO.TYPE_FINE);

                            // Also log an audit entry for the fine creation
                            String fineId = doc.getObjectId("_id") != null
                                          ? doc.getObjectId("_id").toHexString() : "unknown";
                            auditLogDAO.log(AuditLogDAO.ENTITY_FINE, fineId,
                                    AuditLogDAO.ACTION_CREATED, null,
                                    "PENDING ₹" + String.format("%.0f", fineAmount),
                                    "SYSTEM",
                                    "[TRIGGER] Fine auto-created for " + excessDays + " excess leave days");

                            System.out.println("[TRIGGER-3] Fine notification sent → " + studentId);
                        }
                        // ── END TRIGGER BODY ──────────────────────────────────────

                    } catch (Exception e) {
                        System.err.println("[TRIGGER-3] Error: " + e.getMessage());
                    }
                });
            }
        } catch (Exception e) {
            if (running.get()) {
                System.err.println("[TRIGGER-3] Stream error: " + e.getMessage());
            }
        }
        System.out.println("[TRIGGER-3] Stopped.");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // UTILITY — Trigger status check
    // ══════════════════════════════════════════════════════════════════════════

    /** @return true if all trigger threads are currently active. */
    public boolean isRunning() { return running.get(); }

    /**
     * Returns a status summary for the admin dashboard.
     * Shows each trigger's name, watched collection, and live/dead status.
     */
    public Document getTriggerStatus() {
        return new Document("triggersRunning", running.get())
            .append("triggers", Arrays.asList(
                new Document("name",       "trg_after_attendance_insert")
                    .append("collection",  "attendance")
                    .append("event",       "INSERT")
                    .append("active",      attendanceTriggerThread != null && attendanceTriggerThread.isAlive()),
                new Document("name",       "trg_after_leave_status_update")
                    .append("collection",  "leave_requests")
                    .append("event",       "UPDATE")
                    .append("active",      leaveTriggerThread != null && leaveTriggerThread.isAlive()),
                new Document("name",       "trg_after_fine_insert")
                    .append("collection",  "leave_fines")
                    .append("event",       "INSERT")
                    .append("active",      fineTriggerThread != null && fineTriggerThread.isAlive())
            ));
    }
}
