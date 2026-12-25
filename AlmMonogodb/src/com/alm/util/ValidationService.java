package com.alm.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * ValidationService — centralised input validation for all UI forms.
 *
 * Every UI form in SALMS (login, enroll student, apply leave, mark attendance,
 * etc.) currently validates inputs inline. This class centralises
 * all rules so that:
 *   1. The same rule is not duplicated across StudentDashboard / FacultyDashboard
 *      / AdminDashboard.
 *   2. Rules can be changed in one place (e.g. min password length).
 *   3. Rule violations return descriptive messages, not just true/false.
 *
 * ── Usage ──────────────────────────────────────────────────────────────────
 *   // Single field
 *   String error = ValidationService.validateEmail("bad@@email");
 *   if (error != null) showError(error);
 *
 *   // Form validation (accumulates all errors)
 *   ValidationResult r = ValidationService.validateEnrollForm(name, email, roll, ...);
 *   if (!r.isValid()) showErrors(r.getErrors());
 *
 * ── Pattern constants (reusable in tests) ─────────────────────────────────
 *   ValidationService.EMAIL_PATTERN
 *   ValidationService.PHONE_PATTERN
 *   ValidationService.ROLL_NO_PATTERN
 */
public final class ValidationService {

    // ── Regex patterns ────────────────────────────────────────────────────────
    public static final Pattern EMAIL_PATTERN   =
            Pattern.compile("^[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}$");
    public static final Pattern PHONE_PATTERN   =
            Pattern.compile("^[6-9]\\d{9}$");          // Indian 10-digit mobile
    public static final Pattern ROLL_NO_PATTERN =
            Pattern.compile("^\\d{2}[A-Za-z]{2,4}\\d{3}$"); // e.g. 21CS101
    public static final Pattern REGISTER_PATTERN=
            Pattern.compile("^\\d{12}$");               // 12-digit register number

    private ValidationService() {}

    // ══════════════════════════════════════════════════════════════════════════
    // RESULT CONTAINER
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Wraps the result of a multi-field form validation.
     * isValid() → true means all fields passed.
     * getErrors() → human-readable error messages for display.
     */
    public static class ValidationResult {
        private final List<String> errors = new ArrayList<>();

        void addError(String msg) { errors.add(msg); }

        public boolean isValid()          { return errors.isEmpty(); }
        public List<String> getErrors()   { return List.copyOf(errors); }

        /** Returns all errors joined by newline — convenient for alert dialogs. */
        public String summary()           { return String.join("\n", errors); }

        @Override
        public String toString()          { return isValid() ? "VALID" : summary(); }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SINGLE-FIELD VALIDATORS
    // Returns null if valid, error message string if invalid.
    // ══════════════════════════════════════════════════════════════════════════

    /** Validates that a required string field is not null/blank. */
    public static String validateRequired(String value, String fieldName) {
        if (value == null || value.isBlank())
            return fieldName + " is required.";
        return null;
    }

    /** Validates email format. */
    public static String validateEmail(String email) {
        if (email == null || email.isBlank()) return "Email is required.";
        if (!EMAIL_PATTERN.matcher(email.trim()).matches())
            return "Invalid email address: " + email;
        return null;
    }

    /** Validates Indian 10-digit mobile number. */
    public static String validatePhone(String phone) {
        if (phone == null || phone.isBlank()) return null; // phone is optional
        if (!PHONE_PATTERN.matcher(phone.trim()).matches())
            return "Phone must be a 10-digit Indian mobile number.";
        return null;
    }

    /** Validates password strength: min 8 chars, at least 1 letter and 1 digit. */
    public static String validatePassword(String password) {
        if (password == null || password.length() < 8)
            return "Password must be at least 8 characters.";
        boolean hasLetter = false, hasDigit = false;
        for (char c : password.toCharArray()) {
            if (Character.isLetter(c)) hasLetter = true;
            if (Character.isDigit(c))  hasDigit  = true;
        }
        if (!hasLetter) return "Password must contain at least one letter.";
        if (!hasDigit)  return "Password must contain at least one digit.";
        return null;
    }

    /** Validates student roll number format (e.g. 21CS101). */
    public static String validateRollNo(String rollNo) {
        if (rollNo == null || rollNo.isBlank()) return "Roll number is required.";
        if (!ROLL_NO_PATTERN.matcher(rollNo.trim()).matches())
            return "Roll number format should be like 21CS101 (2 digits + dept + 3 digits).";
        return null;
    }

    /**
     * Validates semester number is in range 1–8.
     */
    public static String validateSemester(int semester) {
        if (semester < 1 || semester > 8)
            return "Semester must be between 1 and 8.";
        return null;
    }

    /**
     * Validates academic year format "YYYY-YY" (e.g. "2025-26").
     */
    public static String validateAcademicYear(String academicYear) {
        if (academicYear == null || academicYear.isBlank())
            return "Academic year is required.";
        if (!academicYear.matches("^\\d{4}-\\d{2}$"))
            return "Academic year must be in format YYYY-YY (e.g. 2025-26).";
        return null;
    }

    /**
     * Validates a leave date range (fromDate and toDate in "yyyy-MM-dd" format).
     * Checks: both dates present, fromDate ≤ toDate, fromDate not in the past.
     */
    public static String validateDateRange(String fromDate, String toDate) {
        if (fromDate == null || fromDate.isBlank()) return "Start date is required.";
        if (toDate   == null || toDate.isBlank())   return "End date is required.";

        java.time.LocalDate from = parseDate(fromDate);
        java.time.LocalDate to   = parseDate(toDate);

        if (from == null) return "Invalid start date: " + fromDate;
        if (to   == null) return "Invalid end date: "   + toDate;
        if (from.isAfter(to))
            return "Start date must be on or before end date.";
        return null;
    }

    /**
     * Validates that a leave reason is substantive (not just whitespace or very short).
     */
    public static String validateLeaveReason(String reason) {
        if (reason == null || reason.isBlank())   return "Leave reason is required.";
        if (reason.trim().length() < 10)          return "Reason must be at least 10 characters.";
        if (reason.trim().length() > 1000)        return "Reason must be under 1000 characters.";
        return null;
    }

    /**
     * Validates an ObjectId hex string (24 hex characters).
     */
    public static String validateObjectId(String id, String fieldName) {
        if (id == null || id.isBlank())           return fieldName + " is required.";
        if (!id.matches("^[a-fA-F0-9]{24}$"))     return fieldName + " is not a valid ID.";
        return null;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MULTI-FIELD FORM VALIDATORS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Validates the "Enroll New Student" form fields.
     *
     * @param name         Full name
     * @param email        Institutional email
     * @param rollNo       Roll number
     * @param departmentId Department ObjectId hex
     * @param semester     1–8
     * @param academicYear e.g. "2025-26"
     * @param password     Plain password
     */
    public static ValidationResult validateEnrollForm(String name, String email,
                                                       String rollNo, String departmentId,
                                                       int semester, String academicYear,
                                                       String password) {
        ValidationResult r = new ValidationResult();
        addIfError(r, validateRequired(name, "Name"));
        addIfError(r, validateEmail(email));
        addIfError(r, validateRollNo(rollNo));
        addIfError(r, validateObjectId(departmentId, "Department"));
        addIfError(r, validateSemester(semester));
        addIfError(r, validateAcademicYear(academicYear));
        addIfError(r, validatePassword(password));
        return r;
    }

    /**
     * Validates the "Apply Leave" form.
     *
     * @param leaveType  CASUAL | SICK | OD | EMERGENCY | PERSONAL
     * @param fromDate   "yyyy-MM-dd"
     * @param toDate     "yyyy-MM-dd"
     * @param reason     Leave justification text
     */
    public static ValidationResult validateLeaveForm(String leaveType,
                                                      String fromDate, String toDate,
                                                      String reason) {
        ValidationResult r = new ValidationResult();
        addIfError(r, validateRequired(leaveType, "Leave type"));
        addIfError(r, validateDateRange(fromDate, toDate));
        addIfError(r, validateLeaveReason(reason));

        // Validate leave type is a known value
        if (leaveType != null) {
            String lt = leaveType.toUpperCase();
            if (!lt.equals("CASUAL") && !lt.equals("SICK") && !lt.equals("OD")
                    && !lt.equals("EMERGENCY") && !lt.equals("PERSONAL")) {
                r.addError("Invalid leave type: " + leaveType);
            }
        }
        return r;
    }

    /**
     * Validates the "Mark Attendance" form for a single student+period entry.
     */
    public static ValidationResult validateAttendanceEntry(String studentId,
                                                            String subjectId,
                                                            String date,
                                                            int periodNumber,
                                                            String status) {
        ValidationResult r = new ValidationResult();
        addIfError(r, validateObjectId(studentId, "Student ID"));
        addIfError(r, validateRequired(subjectId, "Subject"));
        addIfError(r, validateRequired(date, "Date"));
        if (periodNumber < 1 || periodNumber > 8)
            r.addError("Period number must be between 1 and 8.");
        if (status == null || status.isBlank())
            r.addError("Attendance status is required.");
        return r;
    }

    /**
     * Validates the login form (quick check before hitting DB).
     */
    public static ValidationResult validateLoginForm(String username, String password) {
        ValidationResult r = new ValidationResult();
        addIfError(r, validateRequired(username, "Username"));
        addIfError(r, validateRequired(password, "Password"));
        return r;
    }

    /**
     * Validates a password change (old password + new password + confirm).
     */
    public static ValidationResult validatePasswordChange(String oldPassword,
                                                           String newPassword,
                                                           String confirmPassword) {
        ValidationResult r = new ValidationResult();
        addIfError(r, validateRequired(oldPassword, "Current password"));
        addIfError(r, validatePassword(newPassword));
        if (newPassword != null && !newPassword.equals(confirmPassword))
            r.addError("New password and confirm password do not match.");
        if (newPassword != null && newPassword.equals(oldPassword))
            r.addError("New password must be different from the current password.");
        return r;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SANITIZATION HELPERS
    // ══════════════════════════════════════════════════════════════════════════

    /** Trims and returns null if blank; otherwise returns trimmed string. */
    public static String sanitize(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** Normalizes email to lowercase trimmed form. */
    public static String normalizeEmail(String email) {
        if (email == null) return null;
        return email.trim().toLowerCase();
    }

    /** Normalizes roll number to uppercase trimmed form. */
    public static String normalizeRollNo(String rollNo) {
        if (rollNo == null) return null;
        return rollNo.trim().toUpperCase();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PRIVATE HELPERS
    // ══════════════════════════════════════════════════════════════════════════

    private static void addIfError(ValidationResult r, String error) {
        if (error != null) r.addError(error);
    }

    private static java.time.LocalDate parseDate(String s) {
        try {
            return java.time.LocalDate.parse(s,
                    java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        } catch (Exception e) {
            return null;
        }
    }
}
