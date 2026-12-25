package com.alm.service;

import com.alm.dao.AuditLogDAO;
import com.alm.model.User;

/**
 * AuditLogService — convenience wrapper around AuditLogDAO.
 *
 * Provides strongly-typed methods for every significant state-change in the
 * system so that callers (AuthController, LeaveDAO, etc.) don't have
 * to construct raw AuditLogDAO.log() calls with string literals.
 *
 * Every method is a thin delegate — the real persistence happens in AuditLogDAO.
 *
 * ── Events covered ─────────────────────────────────────────────────────────
 *  Authentication : login success, login failure, logout, password change
 *  User           : created, deactivated
 *  Leave          : submitted, approved (each stage), rejected
 *  Attendance     : corrected
 *  Fine           : raised, paid
 */
public class AuditLogService {

    private final AuditLogDAO dao = new AuditLogDAO();

    // ── Authentication events ─────────────────────────────────────────────────

    public void logUserLoginSuccess(User user) {
        String id = userId(user);
        dao.log(AuditLogDAO.ENTITY_USER, id, AuditLogDAO.ACTION_LOGIN,
                null, "LOGIN_SUCCESS", id, "Login successful");
    }

    public void logUserLoginFailure(String attemptedUsername, String ipAddress) {
        dao.log(AuditLogDAO.ENTITY_USER, "", AuditLogDAO.ACTION_LOGIN,
                null, "LOGIN_FAILED",
                ipAddress != null ? ipAddress : "unknown",
                "Failed login attempt for username: " + attemptedUsername);
    }

    public void logUserLogout(User user) {
        String id = userId(user);
        dao.log(AuditLogDAO.ENTITY_USER, id, AuditLogDAO.ACTION_LOGOUT,
                null, "LOGOUT", id, "User logged out");
    }

    public void logPasswordChanged(User user, String performedBy) {
        dao.log(AuditLogDAO.ENTITY_USER, userId(user),
                AuditLogDAO.ACTION_PWD_CHANGED,
                null, "PASSWORD_CHANGED", performedBy,
                "Password changed for " + displayName(user));
    }

    // ── User management events ────────────────────────────────────────────────

    public void logUserCreated(User user, String performedBy) {
        dao.log(AuditLogDAO.ENTITY_USER, userId(user), AuditLogDAO.ACTION_CREATED,
                null, user.getRole(),
                performedBy,
                "Created " + user.getRole() + ": " + displayName(user));
    }

    public void logUserDeactivated(User user, String performedBy, String reason) {
        dao.log(AuditLogDAO.ENTITY_USER, userId(user),
                AuditLogDAO.ACTION_STATUS_CHANGED,
                "ACTIVE", "DEACTIVATED", performedBy,
                "Deactivated " + displayName(user) +
                (reason != null ? " | Reason: " + reason : ""));
    }

    // ── Leave events ──────────────────────────────────────────────────────────

    public void logLeaveSubmitted(String leaveId, String studentId,
                                   String leaveType, String fromDate, String toDate) {
        dao.log(AuditLogDAO.ENTITY_LEAVE, leaveId, AuditLogDAO.ACTION_CREATED,
                null, "PENDING", studentId,
                leaveType + " leave submitted: " + fromDate + " → " + toDate);
    }

    public void logLeaveStatusChanged(String leaveId, String fromStatus,
                                       String toStatus, String performedBy,
                                       String remarks) {
        dao.log(AuditLogDAO.ENTITY_LEAVE, leaveId,
                AuditLogDAO.ACTION_STATUS_CHANGED,
                fromStatus, toStatus, performedBy,
                remarks != null && !remarks.isBlank() ? "Remarks: " + remarks : null);
    }

    // ── Attendance events ─────────────────────────────────────────────────────

    public void logAttendanceCorrected(String attendanceId, String oldStatus,
                                        String newStatus, String reason,
                                        String performedBy) {
        dao.log(AuditLogDAO.ENTITY_ATTENDANCE, attendanceId,
                AuditLogDAO.ACTION_CORRECTED,
                oldStatus, newStatus, performedBy,
                "Attendance correction" + (reason != null ? ": " + reason : ""));
    }

    // ── Fine events ───────────────────────────────────────────────────────────

    public void logFineRaised(String fineId, String studentId,
                               double fineAmount, String academicYear) {
        dao.log(AuditLogDAO.ENTITY_FINE, fineId, AuditLogDAO.ACTION_CREATED,
                null,
                String.format("₹%.0f PENDING", fineAmount),
                "SYSTEM",
                "Leave fine of ₹" + String.format("%.0f", fineAmount) +
                " raised for " + studentId + " [" + academicYear + "]");
    }

    public void logFinePaid(String fineId, String studentId,
                             double fineAmount, String performedBy) {
        dao.log(AuditLogDAO.ENTITY_FINE, fineId, AuditLogDAO.ACTION_FINE_PAID,
                "PENDING",
                String.format("PAID ₹%.0f", fineAmount),
                performedBy,
                "Fine of ₹" + String.format("%.0f", fineAmount) +
                " paid by " + studentId);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private static String userId(User user) {
        return (user != null && user.getId() != null)
               ? user.getId().toHexString() : "";
    }

    private static String displayName(User user) {
        if (user == null) return "unknown";
        String name = user.getName() != null ? user.getName() : "";
        String uname = user.getUsername() != null ? " (" + user.getUsername() + ")" : "";
        return name + uname;
    }
}
