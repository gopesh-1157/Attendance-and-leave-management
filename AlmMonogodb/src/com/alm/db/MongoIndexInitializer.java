package com.alm.db;

import com.mongodb.client.MongoDatabase;
import com.mongodb.client.model.IndexOptions;
import com.mongodb.client.model.Indexes;

/**
 * MongoIndexInitializer — creates all compound indexes for query performance
 * and data integrity.
 *
 * Call MongoIndexInitializer.createAll() ONCE at application startup
 * (e.g. inside your main() method, after MongoDBConnection.getInstance()).
 *
 * MongoDB is idempotent for index creation — calling createAll() on an already-
 * indexed database is safe and fast (no-ops if the index already exists).
 *
 * ── Why each index exists ────────────────────────────────────────────────────
 *
 *  attendance:
 *    - (studentId, subjectId, date, periodNumber) UNIQUE
 *      Prevents duplicate period records. AttendanceDAO.bulkInsert() checks
 *      for existing docs — this index makes that check O(log n) instead of O(n).
 *    - (subjectId, date, periodNumber) — fast faculty load for a single period.
 *    - (studentId, date) — fast student dashboard day-wise grid.
 *
 *  marks:
 *    - (studentId, subjectId, examTypeId) UNIQUE
 *      Enforces one-mark-per-student-per-exam at the DB level (upsert key).
 *    - (facultyId, subjectId, examTypeId, departmentId, semester, section)
 *      Fast faculty report queries and bulk submit.
 *    - (departmentId, semester, section, status) — fast HOD pending submissions.
 *
 *  leave_requests:
 *    - (userId, status) — fast student dashboard "pending count" badge.
 *    - (departmentId, status, userRole) — fast HOD leave queue.
 *    - (eventInchargeId, leaveType, status) — fast incharge OD queue.
 *
 *  notifications:
 *    - (userId, isRead, createdAt DESC) — fast unread badge count + recent list.
 *    - TTL on createdAt (90 days) — automatic cleanup.
 *
 *  users:
 *    - (username) UNIQUE — login lookup.
 *    - (email)    UNIQUE — email-based login.
 *    - (registerNumber) UNIQUE sparse — student roll number lookup.
 *    - (role, departmentId, isActive) — fast role+dept filter.
 *
 *  audit_logs:
 *    - (entityType, entityId) — fast entity audit trail.
 *    - (performedBy, performedAt DESC) — fast user activity view.
 *    - TTL on performedAt (365 days) — automatic archival.
 *
 *  leave_balances:
 *    - (studentId, academicYear, semester) UNIQUE — getOrCreate upsert key.
 *
 *  leave_fines:
 *    - (studentId, academicYear, semester) UNIQUE — upsert key.
 *    - (status) — fast HOD pending fines list.
 *
 *  timetable:
 *    - (facultyId, dayOfWeek, periodNumber, academicYear) UNIQUE active
 *    - (departmentId, semester, section, dayOfWeek, academicYear) — section view.
 */
public class MongoIndexInitializer {

    /** Call once at application startup. Safe to call multiple times. */
    public static void createAll() {
        MongoDatabase db = MongoDBConnection.getInstance().getDatabase();
        createAttendanceIndexes(db);
        createMarksIndexes(db);
        createLeaveIndexes(db);
        createNotificationIndexes(db);
        createUserIndexes(db);
        createAuditLogIndexes(db);
        createLeaveBalanceIndexes(db);
        createFineIndexes(db);
        createTimetableIndexes(db);
        System.out.println("[ALM] MongoDB indexes verified/created.");
    }

    // ── attendance ─────────────────────────────────────────────────────────────

    private static void createAttendanceIndexes(MongoDatabase db) {
        var col = db.getCollection("attendance");

        // Unique: one record per student per subject per date per period
        col.createIndex(
                Indexes.ascending("studentId", "subjectId", "date", "periodNumber"),
                new IndexOptions().unique(true).name("att_student_subj_date_period_unique")
        );

        // Faculty lookup: load all students for a period
        col.createIndex(
                Indexes.ascending("subjectId", "date", "periodNumber"),
                new IndexOptions().name("att_subj_date_period")
        );

        // Student dashboard: day-wise grid
        col.createIndex(
                Indexes.ascending("studentId", "date"),
                new IndexOptions().name("att_student_date")
        );

        // HOD/Admin: all attendance for a subject (for percentage calc)
        col.createIndex(
                Indexes.ascending("subjectId", "studentId"),
                new IndexOptions().name("att_subj_student")
        );
    }

    // ── marks ──────────────────────────────────────────────────────────────────

    private static void createMarksIndexes(MongoDatabase db) {
        var col = db.getCollection("marks");

        // Unique: one marks entry per student per subject per exam type
        col.createIndex(
                Indexes.ascending("studentId", "subjectId", "examTypeId"),
                new IndexOptions().unique(true).name("marks_student_subj_exam_unique")
        );

        // Faculty: load + submit marks for a class
        col.createIndex(
                Indexes.ascending("facultyId", "subjectId", "examTypeId",
                                  "departmentId", "semester", "section"),
                new IndexOptions().name("marks_faculty_class_exam")
        );

        // HOD: pending submissions queue
        col.createIndex(
                Indexes.ascending("departmentId", "semester", "section", "status"),
                new IndexOptions().name("marks_dept_sem_sec_status")
        );

        // Student: own marks view
        col.createIndex(
                Indexes.ascending("studentId", "status", "semester"),
                new IndexOptions().name("marks_student_status_sem")
        );
    }

    // ── leave_requests ─────────────────────────────────────────────────────────

    private static void createLeaveIndexes(MongoDatabase db) {
        var col = db.getCollection("leave_requests");

        // Student badge: count pending
        col.createIndex(
                Indexes.ascending("userId", "status"),
                new IndexOptions().name("leave_user_status")
        );

        // HOD queue
        col.createIndex(
                Indexes.ascending("departmentId", "status", "userRole"),
                new IndexOptions().name("leave_dept_status_role")
        );

        // Event incharge OD queue
        col.createIndex(
                Indexes.ascending("eventInchargeId", "leaveType", "status"),
                new IndexOptions().name("leave_incharge_type_status")
        );

        // Submission time sort
        col.createIndex(
                Indexes.ascending("submittedAt"),
                new IndexOptions().name("leave_submitted_at")
        );
    }

    // ── notifications ──────────────────────────────────────────────────────────

    private static void createNotificationIndexes(MongoDatabase db) {
        var col = db.getCollection("notifications");

        // Fast unread count + recent list (descending on createdAt)
        col.createIndex(
                Indexes.ascending("userId", "isRead"),
                new IndexOptions().name("notif_user_read")
        );
        col.createIndex(
                Indexes.descending("createdAt"),
                new IndexOptions().name("notif_created_desc")
        );

        // TTL: auto-delete notifications older than 90 days
        col.createIndex(
                Indexes.ascending("createdAt"),
                new IndexOptions()
                        .name("notif_ttl_90d")
                        .expireAfter(90L * 24 * 60 * 60, java.util.concurrent.TimeUnit.SECONDS)
        );
    }

    // ── users ──────────────────────────────────────────────────────────────────

    private static void createUserIndexes(MongoDatabase db) {
        var col = db.getCollection("users");

        col.createIndex(
                Indexes.ascending("username"),
                new IndexOptions().unique(true).sparse(true).name("user_username_unique")
        );
        col.createIndex(
                Indexes.ascending("email"),
                new IndexOptions().unique(true).sparse(true).name("user_email_unique")
        );
        col.createIndex(
                Indexes.ascending("registerNumber"),
                new IndexOptions().unique(true).sparse(true).name("user_register_unique")
        );
        col.createIndex(
                Indexes.ascending("role", "departmentId", "isActive"),
                new IndexOptions().name("user_role_dept_active")
        );
    }

    // ── audit_logs ─────────────────────────────────────────────────────────────

    private static void createAuditLogIndexes(MongoDatabase db) {
        var col = db.getCollection("audit_logs");

        col.createIndex(
                Indexes.ascending("entityType", "entityId"),
                new IndexOptions().name("audit_entity")
        );
        col.createIndex(
                Indexes.descending("performedAt"),
                new IndexOptions().name("audit_performed_desc")
        );
        col.createIndex(
                Indexes.ascending("performedBy"),
                new IndexOptions().name("audit_performer")
        );

        // TTL: auto-archive audit logs older than 365 days
        col.createIndex(
                Indexes.ascending("performedAt"),
                new IndexOptions()
                        .name("audit_ttl_365d")
                        .expireAfter(365L * 24 * 60 * 60, java.util.concurrent.TimeUnit.SECONDS)
        );
    }

    // ── leave_balances ─────────────────────────────────────────────────────────

    private static void createLeaveBalanceIndexes(MongoDatabase db) {
        var col = db.getCollection("leave_balances");

        col.createIndex(
                Indexes.ascending("studentId", "academicYear", "semester"),
                new IndexOptions().unique(true).name("bal_student_year_sem_unique")
        );
    }

    // ── leave_fines ────────────────────────────────────────────────────────────

    private static void createFineIndexes(MongoDatabase db) {
        var col = db.getCollection("leave_fines");

        col.createIndex(
                Indexes.ascending("studentId", "academicYear", "semester"),
                new IndexOptions().unique(true).name("fine_student_year_sem_unique")
        );
        col.createIndex(
                Indexes.ascending("status"),
                new IndexOptions().name("fine_status")
        );
    }

    // ── timetable ──────────────────────────────────────────────────────────────

    private static void createTimetableIndexes(MongoDatabase db) {
        var col = db.getCollection("timetable");

        col.createIndex(
                Indexes.ascending("facultyId", "dayOfWeek", "periodNumber", "academicYear"),
                new IndexOptions().unique(true).sparse(true).name("tt_faculty_day_period_unique")
        );
        col.createIndex(
                Indexes.ascending("departmentId", "semester", "section", "dayOfWeek", "academicYear"),
                new IndexOptions().name("tt_section_day_year")
        );
    }
}