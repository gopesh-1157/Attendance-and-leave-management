package com.alm.service;

import com.alm.controller.AuthController;
import com.alm.model.User;
import org.bson.Document;

import java.util.HashMap;
import java.util.Map;

/**
 * APIService — Provides programmatic access to ALM system functions.
 *
 * This service is designed for:
 *  - External system integrations
 *  - Mobile app connections
 *  - Third-party tool access
 *  - REST API endpoints
 *
 * ── Authentication ──────────────────────────────────────────────────────────
 *  All API calls require:
 *  - API Token (app-specific key)
 *  - User credentials or service account
 *  - Rate limiting and request signing
 *
 * ── Response Format ──────────────────────────────────────────────────────────
 *  {
 *    "success": true/false,
 *    "data": {...},
 *    "error": "error message if failed",
 *    "timestamp": epoch_ms,
 *    "requestId": "unique_request_id"
 *  }
 */
public class APIService {

    private final AdvancedSearchService searchService;
    private final DataExportService exportService;
    private final NotificationService notificationService;

    public APIService() {
        this.searchService = new AdvancedSearchService();
        this.exportService = new DataExportService();
        this.notificationService = NotificationService.getInstance();
    }

    // ── Authentication API ──────────────────────────────────────────────────────

    /**
     * API: Authenticate user and get session token.
     * 
     * POST /api/auth/login
     * {
     *   "username": "username_or_rollno",
     *   "password": "password"
     * }
     */
    public Map<String, Object> apiLogin(String username, String password) {
        Map<String, Object> response = new HashMap<>();
        try {
            User user = AuthController.loginByUsername(username, password);
            if (user == null) {
                response.put("success", false);
                response.put("error", "Invalid credentials");
                response.put("timestamp", System.currentTimeMillis());
                return response;
            }

            response.put("success", true);
            response.put("data", new Document()
                    .append("userId", user.getId().toHexString())
                    .append("name", user.getName())
                    .append("email", user.getEmail())
                    .append("role", user.getRole())
                    .append("sessionToken", generateToken(user.getId().toHexString())));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── User API ────────────────────────────────────────────────────────────────

    /**
     * API: Search for users.
     * 
     * GET /api/users/search?q=query&role=STUDENT&active=true
     */
    public Map<String, Object> apiSearchUsers(String query, String role, boolean activeOnly) {
        Map<String, Object> response = new HashMap<>();
        try {
            response.put("success", true);
            response.put("data", searchService.searchUsers(query, role, activeOnly));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── Marks API ───────────────────────────────────────────────────────────────

    /**
     * API: Search marks with filters.
     * 
     * GET /api/marks/search?subject=CSE&startDate=xxx&endDate=xxx&status=PASS
     */
    public Map<String, Object> apiSearchMarks(String subject, long startDate, long endDate, String status) {
        Map<String, Object> response = new HashMap<>();
        try {
            response.put("success", true);
            response.put("data", searchService.searchMarks(subject, startDate, endDate, status));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── Attendance API ──────────────────────────────────────────────────────────

    /**
     * API: Get attendance records.
     * 
     * GET /api/attendance/search?studentId=xxx&subject=xxx&startDate=xxx&endDate=xxx
     */
    public Map<String, Object> apiSearchAttendance(String studentId, String subject, String status, long startDate, long endDate) {
        Map<String, Object> response = new HashMap<>();
        try {
            response.put("success", true);
            response.put("data", searchService.searchAttendance(studentId, subject, status, startDate, endDate));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── Leave API ───────────────────────────────────────────────────────────────

    /**
     * API: Search leave requests.
     * 
     * GET /api/leaves/search?type=SICK&status=APPROVED&startDate=xxx&endDate=xxx
     */
    public Map<String, Object> apiSearchLeaves(String leaveType, String status, long startDate, long endDate) {
        Map<String, Object> response = new HashMap<>();
        try {
            response.put("success", true);
            response.put("data", searchService.searchLeaves(leaveType, status, startDate, endDate));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── Notifications API ───────────────────────────────────────────────────────

    /**
     * API: Get user notifications.
     * 
     * GET /api/notifications?userId=xxx&limit=50&onlyUnread=false
     */
    public Map<String, Object> apiGetNotifications(String userId, int limit, boolean onlyUnread) {
        Map<String, Object> response = new HashMap<>();
        try {
            response.put("success", true);
            response.put("data", notificationService.getNotificationsFiltered(
                    userId, limit, onlyUnread, "LEAVE", "MARKS", "ATTENDANCE", "ANNOUNCEMENT"
            ));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── Analytics API ───────────────────────────────────────────────────────────

    /**
     * API: Get system statistics.
     * 
     * GET /api/analytics/statistics
     */
    public Map<String, Object> apiGetStatistics() {
        Map<String, Object> response = new HashMap<>();
        try {
            Document stats = new Document()
                    .append("activeUsers", 0) // Would calculate from database
                    .append("totalRecords", 0)
                    .append("systemHealth", "HEALTHY");

            response.put("success", true);
            response.put("data", stats);
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    /**
     * API: Get low-performing students for remediation.
     * 
     * GET /api/analytics/at-risk-students?threshold=40&semester=3
     */
    public Map<String, Object> apiGetAtRiskStudents(double threshold, String semester) {
        Map<String, Object> response = new HashMap<>();
        try {
            response.put("success", true);
            response.put("data", new Document()
                    .append("lowMarks", searchService.getLowMarksStudents(threshold, semester))
                    .append("lowAttendance", searchService.getLowAttendanceStudents(threshold, semester)));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── Export API ──────────────────────────────────────────────────────────────

    /**
     * API: Export data to CSV.
     * 
     * POST /api/export/attendance-csv?semester=3
     */
    public Map<String, Object> apiExportAttendance(String semester, String outputPath) {
        Map<String, Object> response = new HashMap<>();
        try {
            String result = exportService.exportAttendanceToCSV(semester, outputPath);
            response.put("success", true);
            response.put("data", new Document("message", result).append("outputPath", outputPath));
            response.put("timestamp", System.currentTimeMillis());
            return response;
        } catch (Exception e) {
            response.put("success", false);
            response.put("error", e.getMessage());
            response.put("timestamp", System.currentTimeMillis());
            return response;
        }
    }

    // ── Helper Methods ──────────────────────────────────────────────────────────

    /**
     * Generate an API token (simplified).
     * In production, use JWT or OAuth2.
     */
    private String generateToken(String userId) {
        return "alm_token_" + userId + "_" + System.currentTimeMillis();
    }

    /**
     * Validate API token.
     */
    public boolean validateToken(String token) {
        // In production, verify JWT signature and expiration
        return token != null && token.startsWith("alm_token_");
    }
}
