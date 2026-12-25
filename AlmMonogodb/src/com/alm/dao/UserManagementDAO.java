package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.alm.model.User;
import com.alm.util.PasswordUtil;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;

/**
 * UserManagementDAO — admin/principal operations for user lifecycle management.
 *
 * Complements UserDAO (which handles auth queries).
 * This class handles: creating new users, bulk-importing students,
 * resetting passwords, deactivating/reactivating users, and
 * updating department/semester/section assignments.
 *
 * All password hashing is done via PasswordUtil.hash() — passwords are
 * NEVER stored in plain text.
 */
public class UserManagementDAO {

    private final MongoCollection<Document> col;
    private final AuditLogDAO auditDAO;

    public UserManagementDAO() {
        col      = MongoDBConnection.getInstance().getDatabase().getCollection("users");
        auditDAO = new AuditLogDAO();
    }

    // ── Create ────────────────────────────────────────────────────────────────

    /**
     * Creates a new user of any role.
     * Validates uniqueness of username, email, and registerNumber before inserting.
     *
     * @param user            Populated User object (id will be set after creation).
     * @param rawPassword     Plain-text initial password — hashed before storage.
     * @param createdByUserId Admin/Principal userId performing the action.
     * @throws IllegalArgumentException if username/email/registerNumber is already taken.
     */
    public void createUser(User user, String rawPassword, String createdByUserId) {
        // Validate password strength
        String pwdErr = PasswordUtil.validateStrength(rawPassword);
        if (pwdErr != null) throw new IllegalArgumentException(pwdErr);

        // Check uniqueness
        if (user.getUsername() != null && !user.getUsername().isBlank()) {
            if (col.find(Filters.eq("username", user.getUsername())).first() != null)
                throw new IllegalArgumentException("Username '" + user.getUsername() + "' is already taken.");
        }
        if (user.getEmail() != null && !user.getEmail().isBlank()) {
            if (col.find(Filters.eq("email", user.getEmail())).first() != null)
                throw new IllegalArgumentException("Email '" + user.getEmail() + "' is already registered.");
        }
        if (user.getRegisterNumber() != null && !user.getRegisterNumber().isBlank()) {
            if (col.find(Filters.eq("registerNumber", user.getRegisterNumber())).first() != null)
                throw new IllegalArgumentException("Register number '" + user.getRegisterNumber() + "' already exists.");
        }

        user.setPasswordHash(com.alm.controller.AuthController.sha256(rawPassword));
        user.setActive(true);

        Document doc = toDocument(user);
        col.insertOne(doc);
        user.setId(doc.getObjectId("_id"));

        auditDAO.log(AuditLogDAO.ENTITY_USER, user.getId().toHexString(),
                AuditLogDAO.ACTION_CREATED,
                null, user.getRole(), createdByUserId,
                "Created user: " + user.getUsername() + " (" + user.getRole() + ")");
    }

    /**
     * Bulk-creates multiple students at once (e.g. from a CSV import).
     * Each student gets a default password equal to their register number.
     * Returns the count of successfully created students.
     *
     * @param students        List of User objects with role=STUDENT.
     * @param createdByUserId Admin userId.
     */
    public int bulkCreateStudents(List<User> students, String createdByUserId) {
        int count = 0;
        for (User u : students) {
            try {
                String defaultPwd = u.getRegisterNumber() != null ? u.getRegisterNumber() : "student@123";
                createUser(u, defaultPwd, createdByUserId);
                count++;
            } catch (Exception e) {
                System.err.println("[UserManagement] Skip " + u.getRegisterNumber() + ": " + e.getMessage());
            }
        }
        return count;
    }

    // ── Update ────────────────────────────────────────────────────────────────

    /**
     * Updates a user's profile fields (not password, not role).
     * Role changes should be done via a dedicated role-change workflow.
     */
    public void updateProfile(String userId, String name, String email,
                               String phone, String departmentId,
                               int semester, String section, String batch,
                               String updatedBy) {
        col.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.combine(
                        Updates.set("name",         name),
                        Updates.set("email",        email),
                        Updates.set("phone",        phone),
                        Updates.set("departmentId", departmentId),
                        Updates.set("semester",     semester),
                        Updates.set("section",      section),
                        Updates.set("batch",        batch)
                )
        );
        auditDAO.log(AuditLogDAO.ENTITY_USER, userId,
                AuditLogDAO.ACTION_STATUS_CHANGED,
                "PROFILE", "UPDATED", updatedBy, "Profile updated by admin");
    }

    /**
     * Admin-forced password reset.
     * The new password is hashed before storage.
     *
     * @param userId        Target user's ObjectId hex.
     * @param newPassword   New plain-text password.
     * @param resetBy       Admin/Principal userId performing the reset.
     */
    public void adminResetPassword(String userId, String newPassword, String resetBy) {
        String pwdErr = PasswordUtil.validateStrength(newPassword);
        if (pwdErr != null) throw new IllegalArgumentException(pwdErr);

        col.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.set("passwordHash", com.alm.controller.AuthController.sha256(newPassword))
        );
        auditDAO.log(AuditLogDAO.ENTITY_USER, userId,
                AuditLogDAO.ACTION_PWD_CHANGED,
                null, "RESET_BY_ADMIN", resetBy, "Password reset by admin");
    }

    /**
     * Promotes a user to the next semester (e.g. end of academic year).
     * Increments semester by 1, capped at 8.
     */
    public void promoteToNextSemester(String userId, String updatedBy) {
        Document user = col.find(Filters.eq("_id", new ObjectId(userId))).first();
        if (user == null) throw new IllegalArgumentException("User not found.");
        int currentSem = user.getInteger("semester", 1);
        if (currentSem >= 8)
            throw new IllegalStateException("Student is already in semester 8.");

        col.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.set("semester", currentSem + 1)
        );
        auditDAO.log(AuditLogDAO.ENTITY_USER, userId,
                AuditLogDAO.ACTION_STATUS_CHANGED,
                "Sem " + currentSem, "Sem " + (currentSem + 1), updatedBy,
                "Promoted to next semester");
    }

    // ── Activate / Deactivate ─────────────────────────────────────────────────

    /**
     * Deactivates a user (soft delete). The user cannot log in after this.
     * Prefer deactivation over hard deletion to preserve historical records.
     */
    public void deactivate(String userId, String deactivatedBy, String reason) {
        col.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.set("isActive", false)
        );
        auditDAO.log(AuditLogDAO.ENTITY_USER, userId,
                AuditLogDAO.ACTION_STATUS_CHANGED,
                "ACTIVE", "INACTIVE", deactivatedBy, reason);
    }

    /** Reactivates a previously deactivated user. */
    public void reactivate(String userId, String reactivatedBy) {
        col.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.set("isActive", true)
        );
        auditDAO.log(AuditLogDAO.ENTITY_USER, userId,
                AuditLogDAO.ACTION_STATUS_CHANGED,
                "INACTIVE", "ACTIVE", reactivatedBy, "Reactivated by admin");
    }

    // ── Query ─────────────────────────────────────────────────────────────────

    /** Search users by partial name, username, or register number. */
    public List<User> search(String query, String roleFilter) {
        List<User> list = new ArrayList<>();
        var regex = new Document("$regex", query).append("$options", "i");
        var textFilter = new Document("$or", List.of(
                new Document("name",           regex),
                new Document("username",       regex),
                new Document("registerNumber", regex),
                new Document("email",          regex)
        ));
        var filter = roleFilter != null && !roleFilter.isBlank()
                ? new Document("$and", List.of(textFilter, new Document("role", roleFilter)))
                : textFilter;

        try (MongoCursor<Document> cur = col.find(filter).limit(50).iterator()) {
            while (cur.hasNext()) list.add(fromDocument(cur.next()));
        }
        return list;
    }

    /** Total count of users by role. */
    public long countByRole(String role) {
        return col.countDocuments(
                Filters.and(Filters.eq("role", role), Filters.eq("isActive", true)));
    }

    // ── Mapping ───────────────────────────────────────────────────────────────

    private Document toDocument(User u) {
        Document doc = new Document();
        if (u.getId() != null) doc.append("_id", u.getId());
        return doc
                .append("name",           u.getName())
                .append("email",          u.getEmail())
                .append("username",       u.getUsername())
                .append("passwordHash",   u.getPasswordHash())
                .append("role",           u.getRole())
                .append("departmentId",   u.getDepartmentId())
                .append("phone",          u.getPhone())
                .append("isActive",       u.isActive())
                .append("registerNumber", u.getRegisterNumber())
                .append("semester",       u.getSemester())
                .append("section",        u.getSection())
                .append("batch",          u.getBatch());
    }

    private User fromDocument(Document doc) {
        User u = new User();
        u.setId(doc.getObjectId("_id"));
        u.setName(doc.getString("name"));
        u.setEmail(doc.getString("email"));
        u.setUsername(doc.getString("username"));
        u.setPasswordHash(doc.getString("passwordHash"));
        u.setRole(doc.getString("role"));
        u.setDepartmentId(doc.getString("departmentId"));
        u.setPhone(doc.getString("phone"));
        u.setActive(doc.getBoolean("isActive", true));
        u.setRegisterNumber(doc.getString("registerNumber"));
        u.setSemester(doc.getInteger("semester", 1));
        u.setSection(doc.getString("section"));
        u.setBatch(doc.getString("batch"));
        return u;
    }
}