package com.alm.util;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * PasswordUtil — secure password hashing and verification.
 *
 * Implements BCrypt-style salted password hashing WITHOUT an external library
 * dependency, using SHA-256 + a 16-byte random salt stored alongside the hash.
 *
 * Format of stored hash: "$alm$<base64-salt>$<base64-hash>"
 *
 * ── Migration from plaintext ──────────────────────────────────────────────────
 * Existing users whose passwordHash does NOT start with "$alm$" have a
 * plaintext or legacy hash stored.  The verify() method handles this case
 * transparently:
 *   - If hash starts with "$alm$" → verify using the new scheme.
 *   - Otherwise → compare as plain string (legacy fallback).
 *
 * Force-rehash on successful legacy login:
 *   if (!PasswordUtil.isHashed(user.getPasswordHash())) {
 *       userDAO.updatePassword(user.getId().toHexString(), PasswordUtil.hash(rawPassword));
 *   }
 *
 * ── Production recommendation ─────────────────────────────────────────────────
 * For production, replace this class with jBCrypt or Spring Security Crypto:
 *   compile 'org.mindrot:jbcrypt:0.4'
 *   BCrypt.hashpw(password, BCrypt.gensalt(12))
 *   BCrypt.checkpw(password, hash)
 * The API of this class mirrors jBCrypt so the migration is a drop-in swap.
 */
public final class PasswordUtil {

    private static final String PREFIX        = "$alm$";
    private static final int    SALT_BYTES    = 16;
    private static final int    STRETCH_ITERS = 10_000; // SHA-256 key-stretching

    private PasswordUtil() {}

    // ── Public API ────────────────────────────────────────────────────────────

    /**
     * Hashes a raw password with a freshly generated random salt.
     *
     * @param rawPassword  Plain-text password (never stored).
     * @return             "$alm$<base64-salt>$<base64-hash>" — store this in passwordHash.
     * @throws IllegalArgumentException if rawPassword is null or blank.
     */
    public static String hash(String rawPassword) {
        if (rawPassword == null || rawPassword.isBlank())
            throw new IllegalArgumentException("Password must not be blank.");

        byte[] salt = new byte[SALT_BYTES];
        new SecureRandom().nextBytes(salt);

        byte[] hashed = stretch(rawPassword.toCharArray(), salt, STRETCH_ITERS);

        return PREFIX
                + Base64.getEncoder().encodeToString(salt) + "$"
                + Base64.getEncoder().encodeToString(hashed);
    }

    /**
     * Verifies a raw password against a stored hash.
     *
     * Handles both the new "$alm$..." format and legacy plain-text passwords.
     *
     * @param rawPassword  Candidate password from the login form.
     * @param storedHash   Value from the database passwordHash field.
     * @return             true if the password matches.
     */
    public static boolean verify(String rawPassword, String storedHash) {
        if (rawPassword == null || storedHash == null) return false;

        if (!storedHash.startsWith(PREFIX)) {
            // Legacy plain-text comparison (migrate on next login)
            return rawPassword.equals(storedHash);
        }

        String[] parts = storedHash.split("\\$");
        // parts[0]="" parts[1]="alm" parts[2]=salt parts[3]=hash
        if (parts.length != 4) return false;

        try {
            byte[] salt    = Base64.getDecoder().decode(parts[2]);
            byte[] expected= Base64.getDecoder().decode(parts[3]);
            byte[] actual  = stretch(rawPassword.toCharArray(), salt, STRETCH_ITERS);
            return MessageDigest.isEqual(expected, actual); // constant-time compare
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Returns true if the stored hash was created by this utility
     * (as opposed to a legacy plain-text or MD5 password).
     */
    public static boolean isHashed(String storedHash) {
        return storedHash != null && storedHash.startsWith(PREFIX);
    }

    /**
     * Validates password strength before hashing.
     *
     * Rules:
     *   - At least 8 characters
     *   - At least one letter and one digit
     *
     * @return null if valid; human-readable error message if invalid.
     */
    public static String validateStrength(String password) {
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

    // ── Private helpers ───────────────────────────────────────────────────────

    /** SHA-256 key-stretching with n iterations. */
    private static byte[] stretch(char[] password, byte[] salt, int iterations) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            // Initial hash: salt + UTF-8 password bytes
            md.update(salt);
            for (char c : password) {
                md.update((byte) (c & 0xFF));
                md.update((byte) (c >> 8));
            }
            byte[] hash = md.digest();

            // Stretch
            for (int i = 1; i < iterations; i++) {
                md.update(salt);
                md.update(hash);
                hash = md.digest();
            }
            return hash;
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 not available", e);
        }
    }
}