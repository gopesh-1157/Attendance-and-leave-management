package com.alm.model;

import org.bson.types.ObjectId;

/**
 * Represents a system user across all roles.
 * Role values: STUDENT, FACULTY, HOD, PRINCIPAL, ADMIN
 */
public class User {

    private ObjectId id;
    private String   name;
    private String   email;
    private String   username;    // short login ID for all roles (e.g. "admin", "hod_cse", "21CS001")
    private String   passwordHash;
    private String   role;          // STUDENT | FACULTY | HOD | PRINCIPAL | ADMIN
    private String   departmentId;
    private String   phone;
    private boolean  isActive;
    private String   profilePicture; // Base64 encoded image string

    // For STUDENT only
    private String   registerNumber;
    private int      semester;
    private String   section;
    private String   batch;         // e.g. "2022-2026"

    public User() {}

    // ── Getters & Setters ──────────────────────────────────────────────────────

    public ObjectId getId()                   { return id; }
    public void     setId(ObjectId id)        { this.id = id; }

    public String getName()                   { return name; }
    public void   setName(String name)        { this.name = name; }

    public String getEmail()                  { return email; }
    public void   setEmail(String email)      { this.email = email; }

    public String getUsername()                   { return username; }
    public void   setUsername(String username)     { this.username = username; }

    public String getPasswordHash()                       { return passwordHash; }
    public void   setPasswordHash(String passwordHash)    { this.passwordHash = passwordHash; }

    public String getRole()                   { return role; }
    public void   setRole(String role)        { this.role = role; }

    public String getDepartmentId()                       { return departmentId; }
    public void   setDepartmentId(String departmentId)    { this.departmentId = departmentId; }

    public String getPhone()                  { return phone; }
    public void   setPhone(String phone)      { this.phone = phone; }

    public boolean isActive()                 { return isActive; }
    public void    setActive(boolean active)  { this.isActive = active; }

    public String getProfilePicture()                 { return profilePicture; }
    public void   setProfilePicture(String profilePicture) { this.profilePicture = profilePicture; }

    public String getRegisterNumber()                         { return registerNumber; }
    public void   setRegisterNumber(String registerNumber)    { this.registerNumber = registerNumber; }

    public int  getSemester()                 { return semester; }
    public void setSemester(int semester)     { this.semester = semester; }

    public String getSection()                { return section; }
    public void   setSection(String section)  { this.section = section; }

    public String getBatch()                  { return batch; }
    public void   setBatch(String batch)      { this.batch = batch; }

    // ── Username Generation Methods ────────────────────────────────────────────
    
    /**
     * Generate student username: YYDEPT### format
     * Example: 21CS101, 22IT045, 23EC210
     */
    public static String generateStudentUsername(String admissionYear, String department, int number) {
        String yearSuffix = admissionYear.substring(2); // 2021 -> 21
        return String.format("%s%s%03d", yearSuffix, department.toUpperCase(), number);
    }
    
    /**
     * Generate faculty username: FAC-DEPT-### format
     * Example: FAC-CS-01, FAC-IT-12, FAC-EC-05
     */
    public static String generateFacultyUsername(String department, int employeeNumber) {
        return String.format("FAC-%s-%02d", department.toUpperCase(), employeeNumber);
    }
    
    /**
     * Generate HOD username: HOD-DEPT format
     * Example: HOD-CS, HOD-IT
     */
    public static String generateHodUsername(String department) {
        return String.format("HOD-%s", department.toUpperCase());
    }
    
    /**
     * Generate admin/principal special usernames
     */
    public static String generateAdminUsername() {
        return "admin";
    }
    
    public static String generatePrincipalUsername() {
        return "principal";
    }

    @Override
    public String toString() {
        return "User{name='" + name + "', role='" + role + "', username='" + username + "', email='" + email + "'}";
    }
}