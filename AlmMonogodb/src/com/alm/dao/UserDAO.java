package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.alm.model.User;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;

/**
 * Data Access Object for User collection.
 * Collection name: "users"
 */
public class UserDAO {

    private final MongoCollection<Document> collection;

    public UserDAO() {
        collection = MongoDBConnection.getInstance()
                                      .getDatabase()
                                      .getCollection("users");
    }

    // ── CREATE ─────────────────────────────────────────────────────────────────

    public void insertUser(User user) {
        Document doc = toDocument(user);
        collection.insertOne(doc);
        user.setId(doc.getObjectId("_id"));
    }

    // ── READ ───────────────────────────────────────────────────────────────────

    /** Find by ObjectId string. */
    public User findById(String id) {
        Document doc = collection.find(Filters.eq("_id", new ObjectId(id))).first();
        return doc != null ? fromDocument(doc) : null;
    }

    /** Find by email — used during login. */
    public User findByEmail(String email) {
        Document doc = collection.find(Filters.eq("email", email)).first();
        return doc != null ? fromDocument(doc) : null;
    }

    /**
     * Find by username / roll number — used by login screen.
     * Priority order:
     *  1. "username" field     — short login ID set for every user (all roles)
     *  2. "registerNumber"     — student roll number fallback
     *  3. "email"              — email address fallback (backward compat)
     */
    public User findByUsername(String username) {
        Document doc = collection.find(Filters.eq("username", username)).first();
        if (doc != null) return fromDocument(doc);
        doc = collection.find(Filters.eq("registerNumber", username)).first();
        if (doc != null) return fromDocument(doc);
        doc = collection.find(Filters.eq("email", username)).first();
        return doc != null ? fromDocument(doc) : null;
    }
    /** Find all users with a given role, e.g. "STUDENT", "FACULTY". */
    public List<User> findByRole(String role) {
        List<User> users = new ArrayList<>();
        try (MongoCursor<Document> cursor = collection.find(
                Filters.and(Filters.eq("role", role), Filters.eq("isActive", true))
        ).iterator()) {
            while (cursor.hasNext()) users.add(fromDocument(cursor.next()));
        }
        return users;
    }

    /** Students in a specific department + semester + section. */
    public List<User> findStudents(String departmentId, int semester, String section) {
        List<User> students = new ArrayList<>();
        try (MongoCursor<Document> cursor = collection.find(
                Filters.and(
                        Filters.eq("role", "STUDENT"),
                        Filters.eq("departmentId", departmentId),
                        Filters.eq("semester", semester),
                        Filters.eq("section", section),
                        Filters.eq("isActive", true)
                )
        ).iterator()) {
            while (cursor.hasNext()) students.add(fromDocument(cursor.next()));
        }
        return students;
    }

    /** All users in a department (faculty, hod, students). */
    public List<User> findByDepartment(String departmentId) {
        List<User> list = new ArrayList<>();
        try (MongoCursor<Document> cursor = collection.find(
                Filters.eq("departmentId", departmentId)).iterator()) {
            while (cursor.hasNext()) list.add(fromDocument(cursor.next()));
        }
        return list;
    }

    /** All active users. */
    public List<User> findAllActive() {
        List<User> list = new ArrayList<>();
        try (MongoCursor<Document> cursor = collection.find(
                Filters.eq("isActive", true)).iterator()) {
            while (cursor.hasNext()) list.add(fromDocument(cursor.next()));
        }
        return list;
    }

    // ── UPDATE ─────────────────────────────────────────────────────────────────

    public void updateUser(User user) {
        collection.updateOne(
                Filters.eq("_id", user.getId()),
                Updates.combine(
                        Updates.set("name",           user.getName()),
                        Updates.set("email",          user.getEmail()),
                        Updates.set("phone",          user.getPhone()),
                        Updates.set("departmentId",   user.getDepartmentId()),
                        Updates.set("semester",       user.getSemester()),
                        Updates.set("section",        user.getSection()),
                        Updates.set("batch",          user.getBatch()),
                        Updates.set("isActive",       user.isActive())
                )
        );
    }

    public void updatePassword(String userId, String newHash) {
        collection.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.set("passwordHash", newHash)
        );
    }

    public void deactivateUser(String userId) {
        collection.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.set("isActive", false)
        );
    }

    public void updateProfilePicture(String userId, String base64Image) {
        collection.updateOne(
                Filters.eq("_id", new ObjectId(userId)),
                Updates.set("profilePicture", base64Image)
        );
    }

    // ── DELETE ─────────────────────────────────────────────────────────────────

    /** Hard delete — prefer deactivateUser in production. */
    public void deleteUser(String userId) {
        collection.deleteOne(Filters.eq("_id", new ObjectId(userId)));
    }

    // ── Username Validation & Generation ───────────────────────────────────────────

    /**
     * Validate username format based on role
     */
    public boolean isValidUsernameFormat(String username, String role) {
        if (username == null || username.trim().isEmpty()) return false;
        
        switch (role.toUpperCase()) {
            case "STUDENT":
                return username.matches("^\\d{2}[A-Z]{2,3}\\d{3}$"); // 21CS101
            case "FACULTY":
                return username.matches("^FAC-[A-Z]{2,3}-\\d{2}$"); // FAC-CS-01
            case "HOD":
                return username.matches("^HOD-[A-Z]{2,3}$"); // HOD-CS
            case "ADMIN":
                return username.equals("admin");
            case "PRINCIPAL":
                return username.equals("principal");
            default:
                return false;
        }
    }

    /**
     * Get next available student number for a given year and department
     */
    public int getNextStudentNumber(String admissionYear, String department) {
        String prefix = admissionYear.substring(2) + department.toUpperCase();
        List<User> existing = findByRole("STUDENT");
        
        int maxNumber = 0;
        for (User user : existing) {
            if (user.getUsername() != null && user.getUsername().startsWith(prefix)) {
                try {
                    String numberPart = user.getUsername().substring(prefix.length());
                    int number = Integer.parseInt(numberPart);
                    maxNumber = Math.max(maxNumber, number);
                } catch (NumberFormatException e) {
                    // Skip invalid formats
                }
            }
        }
        return maxNumber + 1;
    }

    /**
     * Get next available faculty number for a department
     */
    public int getNextFacultyNumber(String department) {
        String prefix = "FAC-" + department.toUpperCase() + "-";
        List<User> faculty = findByRole("FACULTY");
        
        int maxNumber = 0;
        for (User user : faculty) {
            if (user.getUsername() != null && user.getUsername().startsWith(prefix)) {
                try {
                    String numberPart = user.getUsername().substring(prefix.length());
                    int number = Integer.parseInt(numberPart);
                    maxNumber = Math.max(maxNumber, number);
                } catch (NumberFormatException e) {
                    // Skip invalid formats
                }
            }
        }
        return maxNumber + 1;
    }

    /**
     * Check if username already exists (case-insensitive)
     */
    public boolean usernameExists(String username) {
        return findByUsername(username) != null;
    }

    // ── Mapping helpers ────────────────────────────────────────────────────────

    private Document toDocument(User u) {
        Document doc = new Document();
        if (u.getId() != null) doc.append("_id", u.getId());
        doc.append("name",           u.getName())
           .append("email",          u.getEmail())
           .append("username",       u.getUsername())
           .append("passwordHash",   u.getPasswordHash())
           .append("role",           u.getRole())
           .append("departmentId",   u.getDepartmentId())
           .append("phone",          u.getPhone())
           .append("isActive",       u.isActive())
           .append("semester",       u.getSemester())
           .append("section",        u.getSection())
           .append("batch",          u.getBatch());
           
        if (u.getRegisterNumber() != null && !u.getRegisterNumber().trim().isEmpty()) {
            doc.append("registerNumber", u.getRegisterNumber());
        }
        if (u.getProfilePicture() != null && !u.getProfilePicture().trim().isEmpty()) {
            doc.append("profilePicture", u.getProfilePicture());
        }
        return doc;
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
        u.setProfilePicture(doc.getString("profilePicture"));
        return u;
    }
    
}