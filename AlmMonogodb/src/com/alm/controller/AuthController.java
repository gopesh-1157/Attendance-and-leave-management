package com.alm.controller;

import com.alm.dao.UserDAO;
import com.alm.service.AuditLogService;
import com.alm.model.User;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Handles authentication: login and password hashing.
 * Uses simple SHA-256 for password hashing.
 * No JWT library is used — we keep a simple in-memory session object.
 */
public class AuthController {

    private static final UserDAO userDAO = new UserDAO();
    private static final AuditLogService audit = new AuditLogService();

    /** Holds the currently logged-in user for the session. */
    private static User currentUser;

    // ── Login ──────────────────────────────────────────────────────────────────

    /**
     * Attempt login by email. Returns the User on success, null on failure.
     */
    public static User login(String email, String password) {
        User user = userDAO.findByEmail(email);
        return authenticate(user, password);
    }

    /**
     * Login using roll number (for students) OR username (for faculty/admin).
     */
    public static User loginByUsername(String username, String password) {
        User user = userDAO.findByUsername(username);
        return authenticate(user, password);
    }

    /**
     * Core authentication logic shared by all login methods.
     * Compares SHA-256 hash of entered password with stored hash.
     */
    private static User authenticate(User user, String password) {
        if (user == null) return null;
        if (!user.isActive()) return null;

        String hash = sha256(password);
        if (!hash.equals(user.getPasswordHash())) return null;

        currentUser = user;
        System.out.println("[Auth] Logged in: " + user.getName() + " (" + user.getRole() + ")");
        try { audit.logUserLoginSuccess(user); } catch (Exception ignored) {}
        return user;
    }

    public static void logout() {
        System.out.println("[Auth] Logged out: " + (currentUser != null ? currentUser.getName() : "?"));
        currentUser = null;
    }

    public static User getCurrentUser() { return currentUser; }

    public static boolean isLoggedIn() { return currentUser != null; }

    // ── User Management ────────────────────────────────────────────────────────

    /** Create a new user with a hashed password. */
    public static void createUser(User user, String plainPassword) {
        user.setPasswordHash(sha256(plainPassword));
        user.setActive(true);
        new UserDAO().insertUser(user);
        try { audit.logUserCreated(user, getCurrentUser() != null && getCurrentUser().getId() != null ? getCurrentUser().getId().toHexString() : user.getId() != null ? user.getId().toHexString() : "SYSTEM"); } catch (Exception ignored) {}
    }

    /** Change password for the current user. */
    public static boolean changePassword(String oldPlain, String newPlain) {
        if (currentUser == null) return false;
        if (!sha256(oldPlain).equals(currentUser.getPasswordHash())) return false;

        String newHash = sha256(newPlain);
        new UserDAO().updatePassword(currentUser.getId().toHexString(), newHash);
        currentUser.setPasswordHash(newHash);
        try { audit.logPasswordChanged(currentUser, currentUser.getId() != null ? currentUser.getId().toHexString() : ""); } catch (Exception ignored) {}
        return true;
    }

    // ── Hashing ──────────────────────────────────────────────────────────────

    /** Simple SHA-256 hex hash. */
    public static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] hash = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}