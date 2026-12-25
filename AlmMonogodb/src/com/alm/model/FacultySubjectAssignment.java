package com.alm.model;

/**
 * Records which faculty member is responsible for teaching a specific subject
 * to a particular class (department + semester + section) in a given academic year.
 *
 * Real-world rules encoded here:
 *  - One faculty can teach multiple subjects / multiple classes.
 *  - A subject-class combination should not have more than one ACTIVE assignment
 *    (enforced at the DAO level using this model's identity key).
 *  - Assignments are soft-deactivated, never hard-deleted, so historical records survive.
 *
 * Example: Faculty "F001" teaches "CS301 – Data Structures" to
 *          CS dept, Semester 3, Section A in academic year "2024-25".
 */
public class FacultySubjectAssignment {

    private String  facultyId;       // references users._id where role = FACULTY
    private String  subjectId;       // references subjects collection
    private String  departmentId;    // e.g. "CSE", "ECE"
    private int     semester;        // 1 – 8
    private String  section;         // "A", "B", "C" …
    private String  academicYear;    // format "2024-25"
    private boolean active;          // false = historical / reassigned

    // ── Constructors ──────────────────────────────────────────────────────────

    public FacultySubjectAssignment() {}

    public FacultySubjectAssignment(String facultyId, String subjectId,
                                    String departmentId, int semester,
                                    String section, String academicYear) {
        this.facultyId    = facultyId;
        this.subjectId    = subjectId;
        this.departmentId = departmentId;
        this.semester     = semester;
        this.section      = section;
        this.academicYear = academicYear;
        this.active       = true;
    }

    // ── Business helpers ──────────────────────────────────────────────────────

    /**
     * Validates all fields before persisting.
     * Call this inside the DAO before insert/update.
     */
    public void validate() {
        if (facultyId    == null || facultyId.isBlank())    throw new IllegalArgumentException("facultyId is required");
        if (subjectId    == null || subjectId.isBlank())    throw new IllegalArgumentException("subjectId is required");
        if (departmentId == null || departmentId.isBlank()) throw new IllegalArgumentException("departmentId is required");
        if (semester < 1 || semester > 8)                   throw new IllegalArgumentException("semester must be 1–8");
        if (section      == null || section.isBlank())      throw new IllegalArgumentException("section is required");
        if (academicYear == null || !academicYear.matches("\\d{4}-\\d{2}"))
            throw new IllegalArgumentException("academicYear must be in format YYYY-YY, e.g. 2024-25");
    }

    /**
     * Returns a human-readable identity key useful for logging and deduplication checks.
     * Example: "F001|CS301|CSE|3|A|2024-25"
     */
    public String identityKey() {
        return String.join("|", facultyId, subjectId, departmentId,
                           String.valueOf(semester), section, academicYear);
    }

    /**
     * Deactivate this assignment (e.g., faculty transferred to another class).
     */
    public void deactivate() {
        this.active = false;
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public String  getFacultyId()                        { return facultyId; }
    public void    setFacultyId(String facultyId)        { this.facultyId = facultyId; }

    public String  getSubjectId()                        { return subjectId; }
    public void    setSubjectId(String subjectId)        { this.subjectId = subjectId; }

    public String  getDepartmentId()                     { return departmentId; }
    public void    setDepartmentId(String departmentId)  { this.departmentId = departmentId; }

    public int     getSemester()                         { return semester; }
    public void    setSemester(int semester)             { this.semester = semester; }

    public String  getSection()                          { return section; }
    public void    setSection(String section)            { this.section = section; }

    public String  getAcademicYear()                     { return academicYear; }
    public void    setAcademicYear(String academicYear)  { this.academicYear = academicYear; }

    public boolean isActive()                            { return active; }
    public void    setActive(boolean active)             { this.active = active; }

    @Override
    public String toString() {
        return "FacultySubjectAssignment{" + identityKey() + ", active=" + active + "}";
    }
}