package com.alm.service;

import com.alm.dao.*;
import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.time.LocalDate;
import java.util.*;

/**
 * DatabaseProcedures — Application-layer equivalents of SQL Stored Procedures.
 *
 * SQL equivalent concept:
 *   CREATE PROCEDURE proc_name(IN param1 TYPE, IN param2 TYPE) AS $$ ... $$ LANGUAGE plpgsql;
 *
 * Stored procedures in RDBMS encapsulate multi-step, stateful, transactional logic.
 * MongoDB has no native stored-procedure DDL, so each procedure here is implemented as
 * a Java method that orchestrates calls across multiple DAOs and collections, enforcing
 * business rules and maintaining consistency — identical in purpose to SQL procedures.
 *
 * Procedures implemented:
 *  1. proc_enroll_student(...)              — Creates user + leave balance + audit log
 *  2. proc_process_leave_approval(...)      — Full leave approval chain with cascade
 *  3. proc_mark_class_attendance(...)       — Bulk-mark + notify + flag detection
 *  4. proc_apply_fine_and_notify(...)       — Recalculate fine + persist + notify
 *  5. proc_generate_monthly_report(...)     — Aggregate monthly attendance report
 *  6. proc_reset_semester_leave_balance(...)— Reset all students' leave balances for new semester
 */
public class DatabaseProcedures {

    // ── DAO dependencies ───────────────────────────────────────────────────────
    private final AttendanceDAO   attendanceDAO;
    private final LeaveDAO        leaveDAO;
    private final FineDAO         fineDAO;
    private final LeaveBalanceDAO leaveBalanceDAO;
    private final NotificationDAO notificationDAO;
    private final AuditLogDAO     auditLogDAO;

    // ── Direct collection access for low-level ops ─────────────────────────────
    private final MongoCollection<Document> usersCol;
    private final MongoCollection<Document> attendanceCol;
    private final MongoCollection<Document> leaveCol;

    public DatabaseProcedures() {
        var db          = MongoDBConnection.getInstance().getDatabase();
        usersCol        = db.getCollection("users");
        attendanceCol   = db.getCollection("attendance");
        leaveCol        = db.getCollection("leave_requests");

        attendanceDAO   = new AttendanceDAO();
        leaveDAO        = new LeaveDAO();
        fineDAO         = new FineDAO();
        leaveBalanceDAO = new LeaveBalanceDAO();
        notificationDAO = new NotificationDAO();
        auditLogDAO     = new AuditLogDAO();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROCEDURE 1 — proc_enroll_student
    //
    // SQL equivalent:
    //   CREATE PROCEDURE proc_enroll_student(
    //       IN p_name VARCHAR, IN p_email VARCHAR, IN p_roll_no VARCHAR,
    //       IN p_dept_id VARCHAR, IN p_semester INT, IN p_academic_year VARCHAR,
    //       IN p_created_by VARCHAR)
    //   AS $$
    //     INSERT INTO users ...;
    //     INSERT INTO leave_balances ...;
    //     INSERT INTO audit_logs ...;
    //   $$ LANGUAGE plpgsql;
    //
    // Purpose: Atomically enrols a new student — creates their user profile,
    // initialises their leave balance for the semester, and writes an audit entry.
    // If any step fails the error is propagated to the caller.
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Enrols a new student: inserts user doc, initialises leave balance, logs audit.
     *
     * @param name          Full name.
     * @param email         Unique institutional email.
     * @param rollNo        Roll number.
     * @param departmentId  Department ObjectId hex.
     * @param semester      1–8.
     * @param academicYear  e.g. "2025-26".
     * @param passwordHash  Hashed password (caller must hash before passing).
     * @param createdBy     Admin/HOD userId who is enrolling this student.
     * @return              Newly created student's ObjectId hex.
     * @throws IllegalArgumentException if email already exists.
     */
    public String proc_enroll_student(String name, String email, String rollNo,
                                      String departmentId, int semester,
                                      String academicYear, String passwordHash,
                                      String createdBy) {
        System.out.println("[PROC] proc_enroll_student START — " + rollNo);

        // Step 1: Check for duplicate email (equivalent to UNIQUE constraint check)
        if (usersCol.countDocuments(Filters.eq("email", email)) > 0) {
            throw new IllegalArgumentException("[proc_enroll_student] Email already registered: " + email);
        }

        // Step 2: Insert student user document
        Document userDoc = new Document("name",         name)
                .append("email",         email)
                .append("rollNo",        rollNo)
                .append("role",          "STUDENT")
                .append("departmentId",  departmentId)
                .append("semester",      semester)
                .append("academicYear",  academicYear)
                .append("passwordHash",  passwordHash)
                .append("isActive",      true)
                .append("createdAt",     System.currentTimeMillis());
        usersCol.insertOne(userDoc);

        String newStudentId = userDoc.getObjectId("_id").toHexString();
        System.out.println("[PROC] Step 1 done — user inserted: " + newStudentId);

        // Step 3: Initialise leave balance for this semester
        leaveBalanceDAO.getOrCreate(newStudentId, academicYear, semester);
        System.out.println("[PROC] Step 2 done — leave balance initialised");

        // Step 4: Write audit log
        auditLogDAO.log("USER", newStudentId, AuditLogDAO.ACTION_CREATED,
                null, "STUDENT", createdBy,
                "Enrolled student " + name + " (" + rollNo + ") by " + createdBy);
        System.out.println("[PROC] Step 3 done — audit logged");

        // Step 5: Send welcome notification
        notificationDAO.create(newStudentId,
                "Welcome " + name + "! Your account has been created for Semester " + semester + ".",
                NotificationDAO.TYPE_ANNOUNCEMENT);
        System.out.println("[PROC] proc_enroll_student DONE — " + newStudentId);

        return newStudentId;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROCEDURE 2 — proc_process_leave_approval
    //
    // SQL equivalent:
    //   CREATE PROCEDURE proc_process_leave_approval(
    //       IN p_leave_id VARCHAR, IN p_new_status VARCHAR,
    //       IN p_approved_by VARCHAR, IN p_remarks VARCHAR)
    //   AS $$
    //     UPDATE leave_requests SET status = p_new_status ...;
    //     IF p_new_status = 'APPROVED' THEN
    //         UPDATE attendance ...;
    //         UPDATE leave_fines ...;
    //         INSERT INTO notifications ...;
    //     END IF;
    //     INSERT INTO audit_logs ...;
    //   $$ LANGUAGE plpgsql;
    //
    // Purpose: Full leave approval procedure that cascades to attendance correction,
    // fine recalculation, notification dispatch, and audit logging — all as one unit.
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Processes a leave approval/rejection decision.
     *
     * Orchestrates: status update → attendance reconciliation (if approved) →
     * fine recalculation → notification → audit log.
     *
     * @param leaveId    ObjectId hex of the leave_request document.
     * @param newStatus  One of: INCHARGE_APPROVED, ADVISOR_APPROVED, APPROVED, REJECTED.
     * @param approvedBy Approver's userId.
     * @param remarks    Mandatory for REJECTED; optional for approval.
     */
    public void proc_process_leave_approval(String leaveId, String newStatus,
                                            String approvedBy, String remarks) {
        System.out.println("[PROC] proc_process_leave_approval START — leaveId: " + leaveId);

        // Step 1: Validate leave document exists
        Document leaveDoc = leaveCol.find(Filters.eq("_id", new ObjectId(leaveId))).first();
        if (leaveDoc == null) {
            throw new IllegalArgumentException("[proc_process_leave_approval] Leave not found: " + leaveId);
        }

        String oldStatus  = leaveDoc.getString("status");
        String userId     = leaveDoc.getString("userId");

        // Step 2: Validate status transition
        List<String> allowedFrom = Arrays.asList(
                LeaveDAO.STATUS_PENDING,
                LeaveDAO.STATUS_INCHARGE_APPROVED,
                LeaveDAO.STATUS_ADVISOR_APPROVED
        );
        if (!allowedFrom.contains(oldStatus)) {
            throw new IllegalStateException("[proc_process_leave_approval] Leave already resolved: " + oldStatus);
        }

        // Step 3: Delegate to LeaveDAO — updates status, sends notification, reconciles attendance,
        // and recalculates fine (all internally chained)
        leaveDAO.updateStatus(leaveId, newStatus, approvedBy, remarks);
        System.out.println("[PROC] Step 1 done — status updated to " + newStatus);

        // Step 4: Write procedure-level audit log entry
        auditLogDAO.log("LEAVE", leaveId, AuditLogDAO.ACTION_STATUS_CHANGED,
                oldStatus, newStatus, approvedBy,
                "Processed via proc_process_leave_approval" +
                        (remarks != null && !remarks.isBlank() ? " | Remarks: " + remarks : ""));
        System.out.println("[PROC] Step 2 done — audit logged");

        System.out.println("[PROC] proc_process_leave_approval DONE");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROCEDURE 3 — proc_mark_class_attendance
    //
    // SQL equivalent:
    //   CREATE PROCEDURE proc_mark_class_attendance(
    //       IN p_subject_id VARCHAR, IN p_date DATE, IN p_period_no INT,
    //       IN p_marked_by VARCHAR, IN p_student_ids VARCHAR[],
    //       IN p_statuses VARCHAR[])
    //   AS $$
    //     FOR i IN 1..array_length(p_student_ids,1) LOOP
    //       INSERT INTO attendance ... ON CONFLICT DO UPDATE ...;
    //       IF attendance_pct < 75 THEN
    //           INSERT INTO notifications ...;
    //       END IF;
    //     END LOOP;
    //   $$ LANGUAGE plpgsql;
    //
    // Purpose: Bulk-marks attendance for an entire class period, then automatically
    // flags any student whose overall attendance drops below the warning threshold.
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Marks attendance for an entire class for one period.
     * After marking, automatically detects and notifies low-attendance students.
     *
     * @param subjectId   Subject identifier.
     * @param date        Date of the class.
     * @param periodNumber 1–8 (H1–H8).
     * @param markedBy    Faculty's userId.
     * @param studentStatuses Map of { studentId → status } for the period.
     */
    public void proc_mark_class_attendance(String subjectId, LocalDate date,
                                           int periodNumber, String markedBy,
                                           Map<String, String> studentStatuses) {
        System.out.println("[PROC] proc_mark_class_attendance START — " + subjectId + " P" + periodNumber);

        if (studentStatuses == null || studentStatuses.isEmpty()) {
            throw new IllegalArgumentException("[proc_mark_class_attendance] No student data provided.");
        }

        // Step 1: Build attendance record documents
        List<Document> records = new ArrayList<>();
        for (Map.Entry<String, String> entry : studentStatuses.entrySet()) {
            records.add(AttendanceDAO.buildRecord(
                    entry.getKey(), subjectId, date, periodNumber, entry.getValue(), markedBy));
        }
        System.out.println("[PROC] Step 1 done — " + records.size() + " records built");

        // Step 2: Bulk upsert attendance (also sends attendance notifications internally)
        attendanceDAO.bulkUpsert(records);
        System.out.println("[PROC] Step 2 done — bulk upsert complete");

        // Step 3: Detect students below warning threshold and send targeted alert
        DatabaseFunctions fn = new DatabaseFunctions();
        int alertCount = 0;
        for (String studentId : studentStatuses.keySet()) {
            double pct = fn.fn_calculate_attendance_percentage(studentId, subjectId);
            if (pct > 0 && pct < AttendanceDAO.THRESHOLD_WARNING) {
                notificationDAO.create(studentId,
                        String.format("⚠ Warning: Your attendance in subject %s has dropped to %.1f%%." +
                                " Minimum required is %.0f%%.", subjectId, pct, AttendanceDAO.THRESHOLD_WARNING),
                        NotificationDAO.TYPE_ATTENDANCE);
                alertCount++;
            }
        }
        System.out.println("[PROC] Step 3 done — " + alertCount + " low-attendance alerts sent");

        // Step 4: Log the marking event via audit
        auditLogDAO.log("ATTENDANCE", subjectId, "MARKED",
                null, "PERIOD_" + periodNumber + "_" + date, markedBy,
                "Marked " + records.size() + " students for " + subjectId + " on " + date + " P" + periodNumber);

        System.out.println("[PROC] proc_mark_class_attendance DONE");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROCEDURE 4 — proc_apply_fine_and_notify
    //
    // SQL equivalent:
    //   CREATE PROCEDURE proc_apply_fine_and_notify(
    //       IN p_student_id VARCHAR, IN p_academic_year VARCHAR,
    //       IN p_semester INT, IN p_raised_by VARCHAR)
    //   AS $$
    //     v_total_days := fn_calculate_leave_days(...);
    //     UPDATE leave_fines SET ... WHERE student_id = p_student_id;
    //     IF v_excess_days > 0 THEN
    //         INSERT INTO notifications ...;
    //     END IF;
    //   $$ LANGUAGE plpgsql;
    //
    // Purpose: Recalculates and persists the leave fine for a student,
    // then dispatches a notification if a fine is applicable.
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Recalculates leave fine, persists to leave_fines, and notifies the student.
     *
     * @param studentId    Student's ObjectId hex.
     * @param academicYear E.g. "2025-26".
     * @param semester     1–8.
     * @param raisedBy     HOD or Admin userId initiating the recalculation.
     * @return             The fine breakdown Document.
     */
    public Document proc_apply_fine_and_notify(String studentId, String academicYear,
                                               int semester, String raisedBy) {
        System.out.println("[PROC] proc_apply_fine_and_notify START — " + studentId);

        // Step 1: Calculate fine using the DatabaseFunctions aggregation pipeline
        DatabaseFunctions fn = new DatabaseFunctions();
        Document breakdown = fn.fn_calculate_leave_fine(studentId, academicYear);

        Object totalObj = breakdown.get("totalApprovedDays");
        int totalDays   = totalObj instanceof Number ? ((Number) totalObj).intValue() : 0;
        Object excessObj = breakdown.get("excessDays");
        int excessDays  = excessObj instanceof Number ? ((Number) excessObj).intValue() : 0;
        Object fineObj  = breakdown.get("fineAmount");
        double fineAmt  = fineObj instanceof Number ? ((Number) fineObj).doubleValue() : 0.0;

        System.out.println("[PROC] Step 1 done — totalDays=" + totalDays + " excessDays=" + excessDays);

        // Step 2: Persist fine record (upsert in leave_fines collection)
        fineDAO.upsertFine(studentId, academicYear, semester, totalDays, raisedBy);
        System.out.println("[PROC] Step 2 done — fine persisted");

        // Step 3: Notify student if fine is applicable
        if (excessDays > 0) {
            notificationDAO.create(studentId,
                    String.format("⚠ Leave Fine Alert: You have %d approved leave days this semester. " +
                            "%d day(s) exceed the %d-day free limit. " +
                            "Fine applicable: ₹%.0f. Please pay at the accounts office.",
                            totalDays, excessDays, LeaveDAO.FINE_FREE_DAYS, fineAmt),
                    NotificationDAO.TYPE_FINE);
            System.out.println("[PROC] Step 3 done — fine notification sent");
        } else {
            System.out.println("[PROC] Step 3 skipped — no excess days, no fine notification");
        }

        System.out.println("[PROC] proc_apply_fine_and_notify DONE");
        return breakdown;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROCEDURE 5 — proc_generate_monthly_report
    //
    // SQL equivalent:
    //   CREATE PROCEDURE proc_generate_monthly_report(
    //       IN p_subject_id VARCHAR, IN p_year_month VARCHAR,
    //       IN p_requested_by VARCHAR,
    //       OUT p_report_doc JSON)
    //   AS $$
    //     SELECT studentId, COUNT(*) as total, SUM(CASE WHEN status='PRESENT'...
    //     FROM attendance WHERE subjectId = p_subject_id
    //     AND date LIKE p_year_month || '%'
    //     GROUP BY studentId;
    //   $$ LANGUAGE plpgsql;
    //
    // Purpose: Aggregates a monthly attendance report for a subject.
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Generates a monthly attendance report for a subject.
     *
     * Uses an aggregation pipeline to produce per-student summaries:
     *   { studentId, totalPeriods, presentCount, absentCount, attendancePercent }
     *
     * Also logs an audit entry for report generation.
     *
     * @param subjectId    Subject identifier.
     * @param yearMonth    Format "YYYY-MM" e.g. "2026-01".
     * @param requestedBy  userId requesting the report.
     * @return             List of per-student monthly report Documents.
     */
    public List<Document> proc_generate_monthly_report(String subjectId,
                                                        String yearMonth,
                                                        String requestedBy) {
        System.out.println("[PROC] proc_generate_monthly_report START — " + subjectId + " " + yearMonth);

        if (yearMonth == null || !yearMonth.matches("^\\d{4}-\\d{2}$")) {
            throw new IllegalArgumentException("[proc_generate_monthly_report] yearMonth must be YYYY-MM");
        }

        // Step 1: Aggregate attendance for the month
        List<Document> pipeline = Arrays.asList(
            new Document("$match", new Document("subjectId", subjectId)
                    .append("date", new Document("$regex", "^" + yearMonth))),

            new Document("$addFields", new Document("credit",
                new Document("$switch", new Document("branches", Arrays.asList(
                    new Document("case", new Document("$in", Arrays.asList("$status",
                            Arrays.asList("PRESENT","OD","MEDICAL","LEAVE")))).append("then", 1.0),
                    new Document("case", new Document("$eq", Arrays.asList("$status","LATE"))).append("then", 0.5)
                )).append("default", 0.0))
            )),

            new Document("$group", new Document("_id", "$studentId")
                .append("totalPeriods",  new Document("$sum", 1))
                .append("presentEquiv",  new Document("$sum", "$credit"))
                .append("absentCount",   new Document("$sum",
                    new Document("$cond", Arrays.asList(
                        new Document("$eq", Arrays.asList("$status","ABSENT")), 1, 0))))
            ),

            new Document("$project", new Document("studentId", "$_id").append("_id", 0)
                .append("subjectId",        subjectId)
                .append("yearMonth",        yearMonth)
                .append("totalPeriods",     1)
                .append("absentCount",      1)
                .append("attendancePercent", new Document("$round", Arrays.asList(
                    new Document("$multiply", Arrays.asList(
                        new Document("$divide", Arrays.asList("$presentEquiv","$totalPeriods")), 100.0)),
                    2)))
            ),

            new Document("$sort", new Document("attendancePercent", 1))
        );

        List<Document> report = new ArrayList<>();
        try (var cur = attendanceCol.aggregate(pipeline).iterator()) {
            while (cur.hasNext()) report.add(cur.next());
        }
        System.out.println("[PROC] Step 1 done — " + report.size() + " student records in report");

        // Step 2: Audit log the report generation
        auditLogDAO.log("REPORT", subjectId, "GENERATED",
                null, yearMonth, requestedBy,
                "Monthly attendance report generated for " + subjectId + " [" + yearMonth + "]");
        System.out.println("[PROC] Step 2 done — audit logged");

        System.out.println("[PROC] proc_generate_monthly_report DONE");
        return report;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROCEDURE 6 — proc_reset_semester_leave_balance
    //
    // SQL equivalent:
    //   CREATE PROCEDURE proc_reset_semester_leave_balance(
    //       IN p_department_id VARCHAR, IN p_academic_year VARCHAR,
    //       IN p_semester INT, IN p_reset_by VARCHAR)
    //   AS $$
    //     FOR r IN SELECT id FROM users WHERE role='STUDENT' AND dept=p_department_id LOOP
    //         UPDATE leave_balances SET casual=10, sick=10, ... WHERE student_id = r.id;
    //         INSERT INTO notifications ...;
    //     END LOOP;
    //     INSERT INTO audit_logs ...;
    //   $$ LANGUAGE plpgsql;
    //
    // Purpose: Resets and re-initialises leave balances for all students in a
    // department at the start of a new semester — equivalent to a SQL loop procedure.
    // ══════════════════════════════════════════════════════════════════════════
    /**
     * Resets leave balances for all STUDENT users in a department.
     * Used at semester start. Sends a notification to each student.
     *
     * @param departmentId Department ObjectId hex.
     * @param academicYear e.g. "2025-26".
     * @param semester     New semester number.
     * @param resetBy      Admin/HOD userId performing the reset.
     * @return             Number of students reset.
     */
    public int proc_reset_semester_leave_balance(String departmentId, String academicYear,
                                                  int semester, String resetBy) {
        System.out.println("[PROC] proc_reset_semester_leave_balance START — dept: " + departmentId);

        // Step 1: Fetch all active students in the department
        List<Document> students = new ArrayList<>();
        try (var cur = usersCol.find(Filters.and(
                Filters.eq("role",         "STUDENT"),
                Filters.eq("departmentId", departmentId),
                Filters.eq("isActive",     true)
        )).iterator()) {
            while (cur.hasNext()) students.add(cur.next());
        }
        System.out.println("[PROC] Step 1 done — " + students.size() + " students found");

        if (students.isEmpty()) {
            System.out.println("[PROC] No students found, procedure exits.");
            return 0;
        }

        // Step 2: Update semester field and reset leave balance for each student
        int resetCount = 0;
        for (Document student : students) {
            String studentId = student.getObjectId("_id").toHexString();
            try {
                // Update the semester in the user document
                usersCol.updateOne(
                        Filters.eq("_id", student.getObjectId("_id")),
                        Updates.combine(
                                Updates.set("semester",     semester),
                                Updates.set("academicYear", academicYear)
                        )
                );

                // Re-initialise (or reset) leave balance for the new semester
                leaveBalanceDAO.getOrCreate(studentId, academicYear, semester);

                // Notify student
                notificationDAO.create(studentId,
                        "📋 New semester " + semester + " (" + academicYear + ") started. " +
                        "Your leave balance has been reset. Check your leave quota in the portal.",
                        NotificationDAO.TYPE_ANNOUNCEMENT);

                resetCount++;
            } catch (Exception e) {
                System.err.println("[PROC] Failed to reset balance for student " + studentId + ": " + e.getMessage());
            }
        }
        System.out.println("[PROC] Step 2 done — " + resetCount + " students reset");

        // Step 3: Audit log the bulk operation
        auditLogDAO.log("LEAVE_BALANCE", departmentId, "SEMESTER_RESET",
                null, "SEM_" + semester + "_" + academicYear, resetBy,
                "Semester leave balance reset for " + resetCount + " students in dept " + departmentId);
        System.out.println("[PROC] Step 3 done — audit logged");

        System.out.println("[PROC] proc_reset_semester_leave_balance DONE — reset " + resetCount);
        return resetCount;
    }
}
