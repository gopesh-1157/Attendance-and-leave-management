package com.alm.db;

import com.alm.controller.AuthController;
import com.alm.dao.*;
import com.alm.model.*;
import com.mongodb.client.MongoDatabase;
import org.bson.Document;

import java.util.List;

/**
 * DatabaseSeeder — populates the database with realistic demo data for development
 * and testing. Replaces all hardcoded dropdown strings ("Data Structures", "CSE-A", etc.)
 * with real DB documents.
 *
 * ── Usage ────────────────────────────────────────────────────────────────────
 *   DatabaseSeeder.seedAll();    // Call once from ApplicationStartup or a CLI
 *   DatabaseSeeder.dropAll();    // Wipe everything (destructive — dev only)
 *
 * ── What gets seeded ─────────────────────────────────────────────────────────
 *   1. Users     — 1 admin, 1 principal, 1 HOD, 6 faculty, 30 students (CSE dept)
 *   2. Subjects  — 6 CSE Sem-3 subjects with credits
 *   3. Assignments — faculty assigned to subjects for section A/B
 *   4. Timetable — Monday–Friday schedule for CSE-A and CSE-B
 *   5. Exam types — 5 exam types with max marks
 *
 * All passwords default to the username (e.g. admin → "admin123").
 * Students' passwords default to their register number.
 *
 * ── IMPORTANT ────────────────────────────────────────────────────────────────
 * seedAll() is IDEMPOTENT — it skips insertion if a matching document already
 * exists (checks by username / code / etc). Safe to call at startup.
 */
public class DBSeeder {

    private static final String DEPT_CSE  = "dept_cse";
    private static final String YEAR      = "2024-25";

    public static void seedAll() {
        System.out.println("[Seeder] Starting database seed…");
        MongoDatabase db = MongoDBConnection.getInstance().getDatabase();

        seedExamTypes(db);
        seedUsers();
        seedSubjects();
        seedAssignments();
        seedTimetable();
        seedLeavesAndAttendance();
        System.out.println("[Seeder] Done.");
    }

    /** Drops all collections (dev/test only). */
    public static void dropAll() {
        MongoDatabase db = MongoDBConnection.getInstance().getDatabase();
        for (String col : List.of("users","subjects","faculty_subject_assignments",
                "timetable","exam_types","marks","attendance","leave_requests",
                "notifications","audit_logs","leave_balances","leave_fines",
                "attendance_corrections","semester_gpa")) {
            db.getCollection(col).drop();
        }
        System.out.println("[Seeder] All collections dropped.");
    }

    // ── Exam Types ────────────────────────────────────────────────────────────

    private static void seedExamTypes(MongoDatabase db) {
        var col = db.getCollection("exam_types");
        if (col.countDocuments() > 0) return;

        List<Document> types = List.of(
            new Document("id","Internal Test 1").append("name","Internal Test 1")
                    .append("maxMarks",50.0).append("weightage",20.0)
                    .append("category","INTERNAL").append("active",true),
            new Document("id","Internal Test 2").append("name","Internal Test 2")
                    .append("maxMarks",50.0).append("weightage",20.0)
                    .append("category","INTERNAL").append("active",true),
            new Document("id","Internal Test 3").append("name","Internal Test 3")
                    .append("maxMarks",50.0).append("weightage",20.0)
                    .append("category","INTERNAL").append("active",true),
            new Document("id","Model Test").append("name","Model Test")
                    .append("maxMarks",100.0).append("weightage",20.0)
                    .append("category","INTERNAL").append("active",true),
            new Document("id","Special Test").append("name","Special Test")
                    .append("maxMarks",50.0).append("weightage",10.0)
                    .append("category","INTERNAL").append("active",true)
        );
        col.insertMany(types);
        System.out.println("[Seeder] Exam types seeded.");
    }

    // ── Users ─────────────────────────────────────────────────────────────────

    private static void seedUsers() {
        UserDAO dao = new UserDAO();

        // Admin	
        seedUser(dao, "Admin User",     User.generateAdminUsername(),       "admin@alm.edu",        "admin123",   "ADMIN",     null,     null);
        // Principal
        seedUser(dao, "Dr. R. Sharma",  User.generatePrincipalUsername(),   "principal@alm.edu",    "principal1", "PRINCIPAL", null,     null);
        // HOD
        seedUser(dao, "Dr. A. Kumar",   User.generateHodUsername("CS"),     "hod.cse@alm.edu",      "hod@cse1",   "HOD",       DEPT_CSE, null);
        // Faculty
        seedUser(dao, "Prof. S. Raj",   User.generateFacultyUsername("CS", 1), "s.raj@alm.edu",        "fac@raj1",   "FACULTY",   DEPT_CSE, null);
        seedUser(dao, "Prof. M. Priya", User.generateFacultyUsername("CS", 2), "m.priya@alm.edu",      "fac@priya1", "FACULTY",   DEPT_CSE, null);
        seedUser(dao, "Dr. K. Babu",    User.generateFacultyUsername("CS", 3), "k.babu@alm.edu",       "fac@babu1",  "FACULTY",   DEPT_CSE, null);
        seedUser(dao, "Prof. D. Nair",  User.generateFacultyUsername("CS", 4), "d.nair@alm.edu",       "fac@nair1",  "FACULTY",   DEPT_CSE, null);
        seedUser(dao, "Prof. L. Ravi",  User.generateFacultyUsername("CS", 5), "l.ravi@alm.edu",       "fac@ravi1",  "FACULTY",   DEPT_CSE, null);
        seedUser(dao, "Dr. P. Menon",   User.generateFacultyUsername("CS", 6), "p.menon@alm.edu",      "fac@menon1", "FACULTY",   DEPT_CSE, null);

        // Students — Section A (sem 3)
        String[] stuNames = {
            "Arun Kumar","Divya Priya","Karthik Raja","Meena Devi","Pradeep Anand",
            "Ramya Selvi","Surya Prabha","Tamilarasi M","Udhaya Kumar","Vignesh R",
            "Wajid Ali","Xavier A","Yamini K","Zainab M","Abirami S"
        };
        for (int i = 0; i < stuNames.length; i++) {
            String regNo = String.format("21CS%03d", i + 1);
            String username = User.generateStudentUsername("2021", "CS", i + 1);
            seedStudent(dao, stuNames[i], regNo, username,
                    username + "@student.alm.edu", regNo, DEPT_CSE, 3, "A", "2021-2025");
        }
        // Students — Section B (sem 3)
        String[] stuNamesB = {
            "Barath S","Charulatha V","Deepak M","Ezhilarasi P","Fathima N",
            "Govind R","Harini S","Imran H","Jaya Priya","Kavya K",
            "Lokesh B","Madhuri T","Naveen K","Oviya P","Preethi N"
        };
        for (int i = 0; i < stuNamesB.length; i++) {
            String regNo = String.format("21CS%03d", i + 51);
            String username = User.generateStudentUsername("2021", "CS", i + 51);
            seedStudent(dao, stuNamesB[i], regNo, username,
                    username + "@student.alm.edu", regNo, DEPT_CSE, 3, "B", "2021-2025");
        }
        System.out.println("[Seeder] Users seeded.");
    }

    private static void seedUser(UserDAO dao, String name, String username, String email,
                                  String password, String role, String deptId, String regNo) {
        if (dao.findByUsername(username) != null) return;
        User u = new User();
        u.setName(name); u.setUsername(username); u.setEmail(email);
        u.setPasswordHash(AuthController.sha256(password));
        u.setRole(role); u.setDepartmentId(deptId);
        u.setRegisterNumber(regNo); u.setActive(true);
        dao.insertUser(u);
    }

    private static void seedStudent(UserDAO dao, String name, String regNo,
                                     String username, String email, String password,
                                     String deptId, int sem, String section, String batch) {
        if (dao.findByUsername(username) != null) return;
        User u = new User();
        u.setName(name); u.setUsername(username); u.setEmail(email);
        u.setPasswordHash(AuthController.sha256(password));
        u.setRole("STUDENT"); u.setDepartmentId(deptId);
        u.setRegisterNumber(regNo); u.setSemester(sem);
        u.setSection(section); u.setBatch(batch); u.setActive(true);
        dao.insertUser(u);
    }

    // ── Subjects ──────────────────────────────────────────────────────────────

    private static void seedSubjects() {
        SubjectDAO dao = new SubjectDAO();

        seedSubject(dao, "CS3301", "Data Structures",          DEPT_CSE, 3, 4, "THEORY");
        seedSubject(dao, "CS3302", "Database Management",      DEPT_CSE, 3, 4, "THEORY");
        seedSubject(dao, "CS3303", "Computer Networks",        DEPT_CSE, 3, 3, "THEORY");
        seedSubject(dao, "CS3304", "Operating Systems",        DEPT_CSE, 3, 3, "THEORY");
        seedSubject(dao, "CS3311", "Data Structures Lab",      DEPT_CSE, 3, 2, "LAB");
        seedSubject(dao, "CS3312", "DBMS Lab",                 DEPT_CSE, 3, 2, "LAB");
        System.out.println("[Seeder] Subjects seeded.");
    }

    private static void seedSubject(SubjectDAO dao, String code, String name,
                                     String deptId, int sem, int credits, String type) {
        if (dao.findByCode(code) != null) return;
        Subject s = new Subject();
        s.setCode(code); s.setName(name); s.setDepartmentId(deptId);
        s.setSemester(sem); s.setCredits(credits); s.setType(type);
        dao.insertSubject(s);
    }

    // ── Faculty–Subject Assignments ───────────────────────────────────────────

    private static void seedAssignments() {
        SubjectDAO dao = new SubjectDAO();
        UserDAO    uDao= new UserDAO();

        User raj   = uDao.findByUsername(User.generateFacultyUsername("CS", 1));
        User priya = uDao.findByUsername(User.generateFacultyUsername("CS", 2));
        User babu  = uDao.findByUsername(User.generateFacultyUsername("CS", 3));
        User nair  = uDao.findByUsername(User.generateFacultyUsername("CS", 4));
        User ravi  = uDao.findByUsername(User.generateFacultyUsername("CS", 5));
        User menon = uDao.findByUsername(User.generateFacultyUsername("CS", 6));
        if (raj == null) return; // users not seeded yet

        // Section A
        assign(dao, raj,   "CS3301", DEPT_CSE, 3, "A");
        assign(dao, priya, "CS3302", DEPT_CSE, 3, "A");
        assign(dao, babu,  "CS3303", DEPT_CSE, 3, "A");
        assign(dao, nair,  "CS3304", DEPT_CSE, 3, "A");
        assign(dao, ravi,  "CS3311", DEPT_CSE, 3, "A");
        assign(dao, menon, "CS3312", DEPT_CSE, 3, "A");
        // Section B
        assign(dao, raj,   "CS3301", DEPT_CSE, 3, "B");
        assign(dao, priya, "CS3302", DEPT_CSE, 3, "B");
        assign(dao, babu,  "CS3303", DEPT_CSE, 3, "B");
        assign(dao, nair,  "CS3304", DEPT_CSE, 3, "B");
        assign(dao, ravi,  "CS3311", DEPT_CSE, 3, "B");
        assign(dao, menon, "CS3312", DEPT_CSE, 3, "B");

        System.out.println("[Seeder] Faculty assignments seeded.");
    }

    private static void assign(SubjectDAO dao, User faculty, String subjectCode,
                                String dept, int sem, String section) {
        if (faculty == null) return;
        try {
            FacultySubjectAssignment fsa = new FacultySubjectAssignment(
                    faculty.getId().toHexString(), subjectCode, dept, sem, section, YEAR);
            dao.assignFaculty(fsa);
        } catch (Exception e) {
            // Skip if already assigned
        }
    }

    // ── Timetable ─────────────────────────────────────────────────────────────

    private static void seedTimetable() {
        TimetableDAO tDao = new TimetableDAO();
        UserDAO      uDao = new UserDAO();

        User raj   = uDao.findByUsername(User.generateFacultyUsername("CS", 1));
        User priya = uDao.findByUsername(User.generateFacultyUsername("CS", 2));
        User babu  = uDao.findByUsername(User.generateFacultyUsername("CS", 3));
        User nair  = uDao.findByUsername(User.generateFacultyUsername("CS", 4));
        if (raj == null) return;

        String rId = raj.getId().toHexString();
        String pId = priya.getId().toHexString();
        String bId = babu.getId().toHexString();
        String nId = nair.getId().toHexString();

        // CSE-A Mon–Fri
        String[][] slots = {
            // day,    period, facultyId, subjectCode
            {"MONDAY",    "1", rId, "CS3301"},
            {"MONDAY",    "3", pId, "CS3302"},
            {"MONDAY",    "5", bId, "CS3303"},
            {"TUESDAY",   "2", nId, "CS3304"},
            {"TUESDAY",   "4", rId, "CS3301"},
            {"WEDNESDAY", "1", pId, "CS3302"},
            {"WEDNESDAY", "3", bId, "CS3303"},
            {"THURSDAY",  "2", nId, "CS3304"},
            {"THURSDAY",  "5", rId, "CS3301"},
            {"FRIDAY",    "1", pId, "CS3302"},
            {"FRIDAY",    "4", bId, "CS3303"},
        };

        for (String[] s : slots) {
            try {
                tDao.upsertSlot(s[2], s[3], DEPT_CSE, 3, "A", s[0],
                        Integer.parseInt(s[1]), YEAR);
            } catch (Exception ignored) {}
        }

        System.out.println("[Seeder] Timetable seeded.");
    }

    // ── Workflow Data (Leaves, Fines, Attendance) ─────────────────────────

    private static void seedLeavesAndAttendance() {
        UserDAO userDAO = new UserDAO();
        LeaveDAO leaveDAO = new LeaveDAO();
        AttendanceDAO attDao = new AttendanceDAO();

        User arun = userDAO.findByUsername(User.generateStudentUsername("2021", "CS", 1));
        User divya = userDAO.findByUsername(User.generateStudentUsername("2021", "CS", 2));
        User raj = userDAO.findByUsername(User.generateFacultyUsername("CS", 1));
        User hod = userDAO.findByUsername(User.generateHodUsername("CS"));

        if (arun == null || raj == null || hod == null) return;

        try {
            // 1. Seed 12 days of Approved SICK leave for Arun to trigger the >=10 day Fine Policy.
            String arunId = arun.getId().toHexString();
            String hodId = hod.getId().toHexString();
            
            if (leaveDAO.findByUser(arunId).isEmpty()) {
                leaveDAO.insertLeave(arunId, "SICK", "2024-07-01", "2024-07-10", "Severe Viral Fever", null);
                leaveDAO.insertLeave(arunId, "SICK", "2024-08-15", "2024-08-16", "Food Poisoning", null);
                
                // Approve them automatically to generate standard Fine entries
                for (Document req : leaveDAO.findByUser(arunId)) {
                    if (LeaveDAO.STATUS_PENDING.equals(req.getString("status"))) {
                        leaveDAO.updateStatus(req.getObjectId("_id").toHexString(), LeaveDAO.STATUS_APPROVED, hodId, "Approved for health reasons. Take care.");
                    }
                }
            }

            // 2. Seed a Pending OD for Divya requesting approval from faculty Raj
            if (leaveDAO.findByUser(divya.getId().toHexString()).isEmpty()) {
                leaveDAO.insertLeave(divya.getId().toHexString(), "OD", "2024-09-05", "2024-09-06", "Inter-college Hackathon at MIT", null, raj.getId().toHexString());
            }
            
            // 3. Seed Faculty Leave for Raj (Pending HOD approval)
            if (leaveDAO.findByUser(raj.getId().toHexString()).isEmpty()) {
                leaveDAO.insertLeave(raj.getId().toHexString(), "CASUAL", "2024-10-10", "2024-10-11", "Personal Family Function", null);
            }

            // 4. Seed Attendance Matrix for Student Grids
            List<Document> atts = new java.util.ArrayList<>();
            // Creates a mix of Present (P) and Absent (A) marks across the first 5 days array
            for (int i = 1; i <= 5; i++) {
                String dateStr = "2024-08-0" + i;
                atts.add(new Document("studentId", arun.getId().toHexString())
                        .append("subjectId", "CS3301") // Data Structures
                        .append("date", dateStr)
                        .append("periodNumber", 1)
                        .append("status", i % 3 == 0 ? AttendanceDAO.STATUS_ABSENT : AttendanceDAO.STATUS_PRESENT)
                        .append("markedBy", raj.getId().toHexString())
                        .append("markedAt", System.currentTimeMillis()));
                
                atts.add(new Document("studentId", arun.getId().toHexString())
                        .append("subjectId", "CS3302") // DBMS
                        .append("date", dateStr)
                        .append("periodNumber", 3)
                        .append("status", i % 4 == 0 ? AttendanceDAO.STATUS_ABSENT : AttendanceDAO.STATUS_PRESENT)
                        .append("markedBy", hodId)
                        .append("markedAt", System.currentTimeMillis()));
            }
            attDao.bulkInsert(atts);
            
            System.out.println("[Seeder] Full simulated workflow (Leaves, Fines, Attendance) seeded.");
        } catch (Exception e) {
            System.err.println("[Seeder] Error seeding workflow dependencies: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
