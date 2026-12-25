package com.alm.service;

import com.alm.dao.NotificationDAO;
import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * LeaveApprovalReminderJob — scheduled background job that detects stale
 * pending leave requests and sends reminder notifications to approvers.
 *
 * ── Problem it solves ──────────────────────────────────────────────────────
 * In many institutions, leave requests sit in PENDING status for days because
 * faculty or HOD forgot to check the portal. A student's leave is then
 * retroactively rejected (or approved) long after the actual dates have passed.
 *
 * This job runs every 6 hours, finds leave requests that have been PENDING
 * for longer than the configured threshold, and sends a reminder notification
 * to the next-in-chain approver AND the student.
 *
 * ── Approval reminder chain ───────────────────────────────────────────────
 *
 *   Leave Status              → Remind
 *   ─────────────────────────────────────────
 *   PENDING (> WARN_HOURS h)  → notify eventInchargeId (for OD) or advisorId
 *   INCHARGE_APPROVED (>24h)  → notify advisorId
 *   ADVISOR_APPROVED  (>24h)  → notify HOD of departmentId
 *
 * ── Usage ─────────────────────────────────────────────────────────────────
 *   // In ApplicationStartup.start():
 *   LeaveApprovalReminderJob.schedule();
 *
 *   // In ApplicationStartup.stop():
 *   LeaveApprovalReminderJob.shutdown();
 */
public final class LeaveApprovalReminderJob {

    /** Warn after leave has been pending for this many hours without action. */
    private static final long WARN_AFTER_HOURS = 24L;

    /** Run the check every N hours. */
    private static final long CHECK_INTERVAL_HOURS = 6L;

    private static ScheduledExecutorService scheduler;

    private LeaveApprovalReminderJob() {}

    // ── Lifecycle ─────────────────────────────────────────────────────────────

    /** Schedules the reminder job. Safe to call multiple times. */
    public static synchronized void schedule() {
        if (scheduler != null && !scheduler.isShutdown()) return;

        scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "leave-reminder");
            t.setDaemon(true);
            return t;
        });

        // First run after 5 minutes (let app fully start), then every 6 hours
        scheduler.scheduleAtFixedRate(
                LeaveApprovalReminderJob::runCheck,
                5L, CHECK_INTERVAL_HOURS, TimeUnit.HOURS
        );
        System.out.println("[LeaveApprovalReminderJob] Scheduled — checks every " +
                CHECK_INTERVAL_HOURS + "h, warns after " + WARN_AFTER_HOURS + "h.");
    }

    /** Stops the scheduler gracefully. */
    public static synchronized void shutdown() {
        if (scheduler != null && !scheduler.isShutdown()) {
            scheduler.shutdownNow();
            System.out.println("[LeaveApprovalReminderJob] Stopped.");
        }
    }

    // ── Core logic ────────────────────────────────────────────────────────────

    static void runCheck() {
        try {
            long cutoffMs = System.currentTimeMillis() - WARN_AFTER_HOURS * 3600_000L;

            MongoCollection<Document> leaveCol =
                    MongoDBConnection.getInstance().getDatabase().getCollection("leave_requests");
            MongoCollection<Document> usersCol =
                    MongoDBConnection.getInstance().getDatabase().getCollection("users");
            NotificationDAO notifDAO = new NotificationDAO();

            // Find all leave requests still in a non-terminal pending state,
            // submitted/updated more than WARN_AFTER_HOURS ago
            try (MongoCursor<Document> cur = leaveCol.find(
                    Filters.and(
                        Filters.in("status",
                                "PENDING", "INCHARGE_APPROVED", "ADVISOR_APPROVED"),
                        Filters.lt("submittedAt", cutoffMs)
                    )
            ).sort(Sorts.ascending("submittedAt")).iterator()) {

                int reminded = 0;

                while (cur.hasNext()) {
                    Document leave = cur.next();
                    try {
                        reminded += processStaleLeave(leave, usersCol, notifDAO);
                    } catch (Exception e) {
                        System.err.println("[LeaveApprovalReminderJob] Error processing leave "
                                + leave.getObjectId("_id") + ": " + e.getMessage());
                    }
                }

                if (reminded > 0) {
                    System.out.println("[LeaveApprovalReminderJob] Sent " + reminded +
                            " reminder(s) for stale leave requests.");
                }
            }

        } catch (Exception e) {
            System.err.println("[LeaveApprovalReminderJob] Run failed: " + e.getMessage());
        }
    }

    /**
     * Processes one stale leave request and notifies the appropriate approver.
     * Returns 1 if a notification was sent, 0 otherwise.
     */
    private static int processStaleLeave(Document leave,
                                          MongoCollection<Document> usersCol,
                                          NotificationDAO notifDAO) {
        String leaveId     = leave.getObjectId("_id").toHexString();
        String userId      = leave.getString("userId");
        String status      = leave.getString("status");
        String leaveType   = leave.getString("leaveType");
        String fromDate    = leave.getString("fromDate");
        String toDate      = leave.getString("toDate");
        String deptId      = leave.getString("departmentId");

        long submittedAt   = leave.getLong("submittedAt") != null
                           ? leave.getLong("submittedAt") : 0L;
        long hoursWaiting  = (System.currentTimeMillis() - submittedAt) / 3600_000L;

        String approverUserId = null;
        String reminderContext;

        switch (status) {
            case "PENDING":
                // Route to event incharge (OD) or staff advisor (other types)
                approverUserId   = leave.getString("OD".equals(leaveType)
                                   ? "eventInchargeId" : "advisorId");
                reminderContext  = "requires your initial approval";
                break;

            case "INCHARGE_APPROVED":
                // Route to staff advisor
                approverUserId   = leave.getString("advisorId");
                reminderContext  = "has been approved by the event incharge and requires Staff Advisor approval";
                break;

            case "ADVISOR_APPROVED":
                // Route to HOD of the department
                approverUserId   = findHodForDepartment(usersCol, deptId);
                reminderContext  = "has been approved by the advisor and requires HOD final approval";
                break;

            default:
                return 0;
        }

        if (approverUserId == null || approverUserId.isBlank()) {
            // Fallback: notify the student that their request is stuck
            notifDAO.create(userId,
                    "⏳ Your " + leaveType + " leave request (" + fromDate + " → " + toDate + ") " +
                    "has been waiting for approval for " + hoursWaiting + " hours. " +
                    "Please follow up with your approver if urgent.",
                    NotificationDAO.TYPE_LEAVE);
            return 1;
        }

        // Notify the approver
        notifDAO.create(approverUserId,
                "🔔 Reminder: A " + leaveType + " leave request (" + fromDate + " → " + toDate + ") " +
                "from student " + userId + " " + reminderContext + ". " +
                "It has been waiting for " + hoursWaiting + " hours. " +
                "Please review it in the Leave Management portal.",
                NotificationDAO.TYPE_LEAVE);

        // Also remind the student so they know the system is tracking it
        notifDAO.create(userId,
                "📋 Status Update: Your " + leaveType + " leave (" + fromDate + " → " + toDate + ") " +
                "is still awaiting approval (status: " + status + "). " +
                "A reminder has been sent to your approver.",
                NotificationDAO.TYPE_LEAVE);

        System.out.println("[LeaveApprovalReminderJob] Reminded approver " + approverUserId +
                " for leave " + leaveId + " (waiting " + hoursWaiting + "h)");
        return 1;
    }

    /**
     * Finds the HOD userId for a department.
     * Returns null if no HOD found.
     */
    private static String findHodForDepartment(MongoCollection<Document> usersCol,
                                                String departmentId) {
        if (departmentId == null || departmentId.isBlank()) return null;
        Document hod = usersCol.find(
                Filters.and(
                        Filters.eq("role",         "HOD"),
                        Filters.eq("departmentId", departmentId),
                        Filters.eq("isActive",     true)
                )
        ).first();
        return hod != null && hod.getObjectId("_id") != null
               ? hod.getObjectId("_id").toHexString()
               : null;
    }
}
