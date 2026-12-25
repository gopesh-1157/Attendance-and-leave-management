package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.alm.model.FacultySubjectAssignment;
import com.alm.model.Subject;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;
import org.bson.types.ObjectId;

import java.util.ArrayList;
import java.util.List;

/**
 * SubjectDAO — CRUD for the subjects collection and faculty_subject_assignments.
 *
 * This replaces the hardcoded subject dropdowns ("Data Structures", "DBMS Lab", …)
 * across FacultyDashboard, HODDashboard, etc.
 *
 * Collection: subjects
 * Schema: { see Subject model }
 *
 * Collection: faculty_subject_assignments
 * Schema: { see FacultySubjectAssignment model }
 */
public class SubjectDAO {

    private final MongoCollection<Document> subjectCol;
    private final MongoCollection<Document> assignmentCol;

    public SubjectDAO() {
        var db       = MongoDBConnection.getInstance().getDatabase();
        subjectCol   = db.getCollection("subjects");
        assignmentCol= db.getCollection("faculty_subject_assignments");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SUBJECTS — CRUD
    // ══════════════════════════════════════════════════════════════════════════

    /** Insert a new subject. Sets _id on the Subject object after insertion. */
    public void insertSubject(Subject s) {
        Document doc = toDoc(s);
        subjectCol.insertOne(doc);
        s.setId(doc.getObjectId("_id"));
    }

    /**
     * Update an existing subject by its ObjectId.
     * Does NOT change the subject code — code changes break historical marks/attendance.
     */
    public void updateSubject(Subject s) {
        if (s.getId() == null) throw new IllegalArgumentException("Subject id is required for update.");
        subjectCol.updateOne(
                Filters.eq("_id", s.getId()),
                Updates.combine(
                        Updates.set("name",         s.getName()),
                        Updates.set("departmentId", s.getDepartmentId()),
                        Updates.set("semester",     s.getSemester()),
                        Updates.set("credits",      s.getCredits()),
                        Updates.set("type",         s.getType()),
                        Updates.set("facultyId",    s.getFacultyId())
                )
        );
    }

    /** Soft-delete: mark a subject inactive rather than physically deleting it. */
    public void deactivateSubject(String subjectId) {
        try {
            subjectCol.updateOne(
                    Filters.eq("_id", new ObjectId(subjectId)),
                    Updates.set("active", false)
            );
        } catch (IllegalArgumentException e) {
            // subjectId is a code string, not an ObjectId
            subjectCol.updateOne(
                    Filters.eq("code", subjectId),
                    Updates.set("active", false)
            );
        }
    }

    // ── Queries ───────────────────────────────────────────────────────────────

    /** All active subjects for a department + semester. */
    public List<Subject> findByDeptAndSemester(String departmentId, int semester) {
        List<Subject> list = new ArrayList<>();
        try (MongoCursor<Document> cur = subjectCol.find(
                Filters.and(
                        Filters.eq("departmentId", departmentId),
                        Filters.eq("semester",     semester),
                        Filters.ne("active",       false)
                )
        ).iterator()) {
            while (cur.hasNext()) list.add(fromDoc(cur.next()));
        }
        return list;
    }

    /** Returns subject names (just the name strings) for dropdown population. */
    public List<String> findSubjectNames(String departmentId, int semester) {
        List<String> names = new ArrayList<>();
        findByDeptAndSemester(departmentId, semester)
                .forEach(s -> names.add(s.getName() != null ? s.getName() : s.getCode()));
        return names;
    }

    /** Find by code (most common lookup). */
    public Subject findByCode(String code) {
        Document doc = subjectCol.find(Filters.eq("code", code)).first();
        return doc != null ? fromDoc(doc) : null;
    }

    /** Find by ObjectId string. */
    public Subject findById(String id) {
        try {
            Document doc = subjectCol.find(Filters.eq("_id", new ObjectId(id))).first();
            return doc != null ? fromDoc(doc) : null;
        } catch (IllegalArgumentException e) {
            return findByCode(id);
        }
    }

    /** All subjects assigned to a specific faculty. */
    public List<Subject> findByFaculty(String facultyId) {
        List<Subject> list = new ArrayList<>();
        try (MongoCursor<Document> cur = subjectCol.find(
                Filters.and(
                        Filters.eq("facultyId", facultyId),
                        Filters.ne("active",    false)
                )
        ).iterator()) {
            while (cur.hasNext()) list.add(fromDoc(cur.next()));
        }
        return list;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FACULTY–SUBJECT ASSIGNMENTS
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Assigns a faculty to a subject for a class in a given academic year.
     * Deactivates any existing active assignment for the same subject+class
     * before creating the new one (so historical records are preserved).
     */
    public void assignFaculty(FacultySubjectAssignment fsa) {
        fsa.validate();

        // Deactivate previous assignment for this slot
        assignmentCol.updateMany(
                Filters.and(
                        Filters.eq("subjectId",    fsa.getSubjectId()),
                        Filters.eq("departmentId", fsa.getDepartmentId()),
                        Filters.eq("semester",     fsa.getSemester()),
                        Filters.eq("section",      fsa.getSection()),
                        Filters.eq("academicYear", fsa.getAcademicYear()),
                        Filters.eq("active",       true)
                ),
                Updates.set("active", false)
        );

        // Insert new assignment
        Document doc = new Document()
                .append("facultyId",    fsa.getFacultyId())
                .append("subjectId",    fsa.getSubjectId())
                .append("departmentId", fsa.getDepartmentId())
                .append("semester",     fsa.getSemester())
                .append("section",      fsa.getSection())
                .append("academicYear", fsa.getAcademicYear())
                .append("active",       true)
                .append("createdAt",    System.currentTimeMillis());
        assignmentCol.insertOne(doc);

        // Also update the facultyId on the subject document for convenience
        subjectCol.updateOne(
                Filters.eq("code", fsa.getSubjectId()),
                Updates.set("facultyId", fsa.getFacultyId())
        );
    }

    /**
     * Returns all active assignments for a faculty in a given academic year.
     * Used to populate the subject dropdown in FacultyDashboard (replaces hardcoded list).
     */
    public List<Document> findAssignmentsForFaculty(String facultyId, String academicYear) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = assignmentCol.find(
                Filters.and(
                        Filters.eq("facultyId",    facultyId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("active",       true)
                )
        ).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns subject names for a faculty's active assignments — ready for use as
     * ComboBox items in FacultyDashboard.
     */
    public List<String> getAssignedSubjectNames(String facultyId, String academicYear) {
        List<String> names = new ArrayList<>();
        for (Document a : findAssignmentsForFaculty(facultyId, academicYear)) {
            String subjectId = a.getString("subjectId");
            Subject s = findById(subjectId);
            names.add(s != null && s.getName() != null ? s.getName() : subjectId);
        }
        if (names.isEmpty()) {
            // Fallback demo subjects when DB has no assignments yet
            names.add("Data Structures");
            names.add("DBMS Lab");
            names.add("Networks");
        }
        return names;
    }

    /**
     * Returns all active assignments for a department + academic year (HOD overview).
     */
    public List<Document> findAssignmentsByDept(String departmentId, String academicYear) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = assignmentCol.find(
                Filters.and(
                        Filters.eq("departmentId", departmentId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("active",       true)
                )
        ).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    // ── Mapping helpers ────────────────────────────────────────────────────────

    private Document toDoc(Subject s) {
        Document doc = new Document();
        if (s.getId() != null) doc.append("_id", s.getId());
        doc.append("name",         s.getName())
           .append("code",         s.getCode())
           .append("departmentId", s.getDepartmentId())
           .append("semester",     s.getSemester())
           .append("credits",      s.getCredits())
           .append("type",         s.getType())
           .append("facultyId",    s.getFacultyId())
           .append("active",       true);
        return doc;
    }

    private Subject fromDoc(Document d) {
        Subject s = new Subject();
        s.setId(d.getObjectId("_id"));
        s.setName(d.getString("name"));
        s.setCode(d.getString("code"));
        s.setDepartmentId(d.getString("departmentId"));
        s.setSemester(d.getInteger("semester", 1));
        s.setCredits(d.getInteger("credits", 3));
        s.setType(d.getString("type"));
        s.setFacultyId(d.getString("facultyId"));
        return s;
    }
}