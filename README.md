# Smart Attendance and Leave Management System (ALM / SALMS)

A role-based desktop application built with **Java 23**, **JavaFX 23**, and **MongoDB** for managing student attendance, leave and on-duty (OD) requests, attendance corrections, leave balances and fines, timetables, notifications, audit logs, and analytics across an academic institution.

---

## Table of Contents

- [Features](#features)
- [Role-Based Dashboards](#role-based-dashboards)
- [Tech Stack](#tech-stack)
- [Project Structure](#project-structure)
- [MongoDB Collections & Indexing](#mongodb-collections--indexing)
- [Prerequisites](#prerequisites)
- [Setup & Running](#setup--running)
- [Configuration](#configuration)
- [Database Seeding & Demo Accounts](#database-seeding--demo-accounts)
- [Notification System & Background Jobs](#notification-system--background-jobs)
- [Notes](#notes)

---

## Features

- **Role-Based Access Control (RBAC)** with 5 dedicated JavaFX dashboards (Student, Faculty, HOD, Principal, Admin)
- **Attendance Tracking** — period-wise attendance marking with unique `(studentId, subjectId, date, periodNumber)` constraints, correction requests, and day-wise student views
- **Leave & OD Workflow** — submit, track, approve/reject leaves and on-duty requests with event-incharge queues and leave balance tracking
- **Fine Management** — leave fine tracking and pending fine review via `FineDAO`
- **Timetable & Subject Management** — faculty-to-subject assignments and weekly section schedules
- **Notifications** — unread badges, priority notifications, MongoDB Change Streams listener, polling, scheduled cleanup, and retention procedures (see [NOTIFICATION_SYSTEM_DOCUMENTATION.md](AlmMonogodb/NOTIFICATION_SYSTEM_DOCUMENTATION.md))
- **Analytics, Search & Export** — attendance analytics (`AttendanceAnalyticsService`), advanced filtering (`AdvancedSearchService`), CSV/data export (`DataExportService`, `ExportUtil`), and system health monitoring (`SystemHealthMonitor`)
- **Audit Logging** — entity and user activity audit trails with automatic 365-day TTL archival
- **Dark & Light Themes** — CSS-styled JavaFX interface (`alm-dark.css` / `alm-light.css`) with reusable dashboard components (`Sidebar`, `StatCard`, `SearchableTableHelper`, `AttendanceReportPanel`)
- **Password Hashing & Validation** — salted, key-stretched SHA-256 hashing in `PasswordUtil` (with strength checks) and standardized username generation in `User`

---

## Role-Based Dashboards

| Role | Dashboard Class | Primary Responsibilities |
| :--- | :--- | :--- |
| **Student** | `StudentDashboard` | View attendance, submit leave/OD requests, track balances, fines, and notifications |
| **Faculty** | `FacultyDashboard` | Mark period attendance, handle reopen/correction rows, view class rosters and reports |
| **HOD** | `HODDashboard` | Review department leave queues, manage department users/subjects, oversee attendance reports |
| **Principal** | `PrincipalDashboard` | Institution-wide oversight of attendance, leaves, and reports |
| **Admin** | `AdminDashboard` | Manage users, subjects, system health, audit logs, and data exports |

---

## Tech Stack

| Layer | Technology |
| :--- | :--- |
| Language | Java 23 (`--release 23`) |
| UI Framework | JavaFX 23.0.2 (`javafx.controls`, `javafx.fxml`, `javafx.graphics`, `javafx.base`, `javafx.swing`, `javafx.web`, `javafx.media`) |
| Database | MongoDB (`mongodb-driver-sync` 4.11.5, `mongodb-driver-core` 4.11.5, `bson` 4.11.5) |
| Logging | SLF4J (`slf4j-api` 2.0.7, `slf4j-simple` 2.0.6) |
| Testing | JUnit 5 (configured in Eclipse `.classpath`) |
| IDE Metadata | Eclipse Java Project (`.project`, `.classpath`) |

---

## Project Structure

```text
ALMmonogodb/
├── README.md
├── .gitignore
├── salms_architecture_diagram.png     # Legacy conceptual architecture diagram
└── AlmMonogodb/
    ├── .project
    ├── .classpath
    ├── run.bat                        # Windows build & run script (Launcher)
    ├── run_main.bat                   # Windows run script (Main)
    ├── NOTIFICATION_SYSTEM_DOCUMENTATION.md
    ├── class_diagram.md               # Earlier Swing/Marks design diagram
    └── src/
        └── com/
            └── alm/
                ├── ApplicationStartup.java   # Full JavaFX startup (indexes + jobs + login)
                ├── Launcher.java             # Wrapper invoking ApplicationStartup
                ├── Main.java                 # Lightweight JavaFX entry point
                ├── controller/
                │   └── AuthController.java
                ├── dao/
                │   ├── AttendanceCorrectionDAO.java
                │   ├── AttendanceDAO.java
                │   ├── AuditLogDAO.java
                │   ├── FineDAO.java
                │   ├── LeaveBalanceDAO.java
                │   ├── LeaveDAO.java
                │   ├── NotificationDAO.java
                │   ├── SubjectDAO.java
                │   ├── TimetableDAO.java
                │   ├── UserDAO.java
                │   └── UserManagementDAO.java
                ├── db/
                │   ├── DBSeeder.java
                │   ├── MongoDBConnection.java
                │   └── MongoIndexInitializer.java
                ├── model/
                │   ├── Attendance.java
                │   ├── AuditLog.java
                │   ├── FacultySubjectAssignment.java
                │   ├── LeaveRequest.java
                │   ├── Notification.java
                │   ├── Subject.java
                │   └── User.java
                ├── service/
                │   ├── APIService.java
                │   ├── AdvancedSearchService.java
                │   ├── AttendanceAnalyticsService.java
                │   ├── AuditLogService.java
                │   ├── DataExportService.java
                │   ├── DatabaseFunctions.java
                │   ├── DatabaseProcedures.java
                │   ├── DatabaseTriggers.java
                │   ├── LeaveApprovalReminderJob.java
                │   ├── NotificationChangeStreamListener.java
                │   ├── NotificationCleanupJob.java
                │   ├── NotificationPoller.java
                │   ├── NotificationService.java
                │   ├── NotificationSystemExample.java
                │   └── SystemHealthMonitor.java
                ├── test/
                │   └── UsernameFormatTest.java
                ├── ui/
                │   ├── DashboardPopup.java
                │   ├── LoginScreen.java
                │   ├── UITheme.java
                │   ├── alm-dark.css
                │   ├── alm-light.css
                │   ├── admin/AdminDashboard.java
                │   ├── components/
                │   │   ├── AttendanceReportPanel.java
                │   │   ├── SearchableTableHelper.java
                │   │   ├── Sidebar.java
                │   │   ├── StatCard.java
                │   │   └── student/StudentDashboard.java
                │   ├── faculty/
                │   │   ├── ClassRow.java
                │   │   ├── FacultyDashboard.java
                │   │   ├── LeaveRow.java
                │   │   ├── ReopenRow.java
                │   │   ├── ReportRow.java
                │   │   └── StudentAttRow.java
                │   ├── hod/HODDashboard.java
                │   └── principal/PrincipalDashboard.java
                └── util/
                    ├── DateUtil.java
                    ├── ExportUtil.java
                    ├── LogoUtil.java
                    ├── PasswordUtil.java
                    └── ValidationService.java
```

---

## MongoDB Collections & Indexing

On startup, `ApplicationStartup` invokes `MongoIndexInitializer.createAll()` (idempotent) to ensure indexes and TTL policies across the database:

| Collection | Key Indexes / Policies |
| :--- | :--- |
| `users` | Unique sparse `username`, unique sparse `email`, unique sparse `registerNumber`, `(role, departmentId, isActive)` |
| `attendance` | Unique `(studentId, subjectId, date, periodNumber)`, `(subjectId, date, periodNumber)`, `(studentId, date)`, `(subjectId, studentId)` |
| `leave_requests` | `(userId, status)`, `(departmentId, status, userRole)`, `(eventInchargeId, leaveType, status)`, `(submittedAt)` |
| `leave_balances` | Unique `(studentId, academicYear, semester)` |
| `leave_fines` | Unique `(studentId, academicYear, semester)`, `(status)` |
| `timetable` | Unique sparse `(facultyId, dayOfWeek, periodNumber, academicYear)`, `(departmentId, semester, section, dayOfWeek, academicYear)` |
| `notifications` | `(userId, isRead)`, `(createdAt DESC)`, **TTL 90 days** on `createdAt` |
| `audit_logs` | `(entityType, entityId)`, `(performedAt DESC)`, `(performedBy)`, **TTL 365 days** on `performedAt` |
| `marks` | Index definitions initialized for compatibility (`marks_student_subj_exam_unique`, etc.) |

---

## Prerequisites

1. **JDK 23** (with `javac` and `java` on your `PATH`)
2. **JavaFX SDK 23.0.2** ([OpenJFX](https://openjfx.io/))
3. **MongoDB** running locally on `mongodb://localhost:27017` (or a reachable MongoDB URI)
4. **Required JAR dependencies** (not committed to Git):
   - `mongodb-driver-sync-4.11.5.jar`
   - `mongodb-driver-core-4.11.5.jar`
   - `bson-4.11.5.jar`
   - `slf4j-api-2.0.7.jar`
   - `slf4j-simple-2.0.6.jar`

---

## Setup & Running

### Option 1: Command Line (Windows)

1. Update the local SDK and JAR paths in `AlmMonogodb\.classpath`, `AlmMonogodb\run.bat`, and `AlmMonogodb\run_main.bat` to match your machine.
2. Start MongoDB.
3. Run from `AlmMonogodb\`:
   ```bat
   run.bat
   ```
   Or compile and launch `ApplicationStartup` directly:
   ```bat
   cd AlmMonogodb
   javac --release 23 -d bin -cp "PATH_TO_JAVAFX_LIB\*;PATH_TO_DB_JARS\*;PATH_TO_SLF4J_JARS\*" <source-files>
   java --module-path "PATH_TO_JAVAFX_LIB" --add-modules javafx.controls,javafx.fxml -cp "bin;PATH_TO_DB_JARS\*;PATH_TO_SLF4J_JARS\*" com.alm.ApplicationStartup
   ```

### Option 2: Eclipse IDE

1. Import `AlmMonogodb/` as an existing Java project (**File → Import → General → Existing Projects into Workspace**).
2. Fix the external JAR paths in **Project Properties → Java Build Path → Libraries** to point to your local MongoDB driver, SLF4J, and JavaFX 23 jars.
3. Create a Run Configuration targeting `com.alm.ApplicationStartup` (recommended) or `com.alm.Main`, with VM arguments:
   ```text
   --module-path "C:\path\to\javafx-sdk-23.0.2\lib" --add-modules javafx.controls,javafx.fxml
   ```
4. Run the configuration.

---

## Configuration

`MongoDBConnection` checks settings in the following order:

| Setting | System Property | Environment Variable | Default |
| :--- | :--- | :--- | :--- |
| Connection URI | `-Dalm.mongo.uri=...` | `ALM_MONGO_URI` | `mongodb://localhost:27017` |
| Database Name | `-Dalm.db.name=...` | `ALM_DB_NAME` | `Almdb` |

Example:

```powershell
java -Dalm.mongo.uri="mongodb://localhost:27017" -Dalm.db.name="Almdb" `
  --module-path "C:\path\to\javafx-sdk-23.0.2\lib" `
  --add-modules javafx.controls,javafx.fxml `
  -cp "bin;C:\path\to\db-jars\*;C:\path\to\slf4j\*" `
  com.alm.ApplicationStartup
```

---

## Database Seeding & Demo Accounts

`DBSeeder.seedAll()` is **idempotent** and populates sample data for development:

- 1 Admin, 1 Principal, 1 HOD (CSE), 6 Faculty members, 30 Students (CSE Sem 3, Sections A & B)
- 6 CSE Semester-3 subjects (`CS3301`–`CS3304`, `CS3311`, `CS3312`)
- Faculty–subject assignments, weekly timetable, exam types, and sample leaves/attendance

To seed once, temporarily uncomment `DBSeeder.seedAll();` in `ApplicationStartup.java` (and re-comment it afterward).

### Username Formats

- **Admin**: `admin`
- **Principal**: `principal`
- **HOD**: `HOD-<DEPT>` (e.g., `HOD-CS`)
- **Faculty**: `FAC-<DEPT>-<##>` (e.g., `FAC-CS-01`)
- **Student**: `<YY><DEPT><###>` (e.g., `21CS001`)

### Seeded Credentials (Development Only)

| Role | Username | Password |
| :--- | :--- | :--- |
| Admin | `admin` | `admin123` |
| Principal | `principal` | `principal1` |
| HOD (CSE) | `HOD-CS` | `hod@cse1` |
| Faculty (CSE) | `FAC-CS-01` .. `FAC-CS-06` | `fac@raj1`, `fac@priya1`, `fac@babu1`, `fac@nair1`, `fac@ravi1`, `fac@menon1` |
| Students (CSE-A) | `21CS001` .. `21CS015` | Same as register number (e.g., `21CS001`) |
| Students (CSE-B) | `21CS051` .. `21CS065` | Same as register number (e.g., `21CS051`) |

---

## Notification System & Background Jobs

When launched via `ApplicationStartup`, two background jobs are automatically scheduled (and cleanly shut down on exit):

- `NotificationCleanupJob.scheduleDaily()` — periodic notification retention cleanup
- `LeaveApprovalReminderJob.schedule()` — reminders for pending leave approvals

For full details on notification procedures, business logic functions, service callbacks, and MongoDB Change Stream triggers, see [AlmMonogodb/NOTIFICATION_SYSTEM_DOCUMENTATION.md](AlmMonogodb/NOTIFICATION_SYSTEM_DOCUMENTATION.md).

---

## Notes

- **Entry point**: Prefer `com.alm.ApplicationStartup` over `Launcher.java` (note: `Launcher.java` currently has a stray `/` on line 3 before `public class Launcher` that should be removed before running `run.bat`).
- **Legacy design docs**: `AlmMonogodb/class_diagram.md` and `salms_architecture_diagram.png` reflect an earlier Java Swing prototype (including `MarksDAO` and `GpaCalculatorService`). The current source codebase uses **JavaFX 23** and focuses on attendance, leave/OD management, fines, timetables, notifications, analytics, and audit logs.
- **Hardcoded local paths**: `AlmMonogodb/.classpath`, `AlmMonogodb/run.bat`, and `AlmMonogodb/run_main.bat` contain author-specific Windows paths that you will need to adjust for your local environment.
- **Security**: `PasswordUtil` includes a documented note recommending migration to `jBCrypt` or Spring Security Crypto for production deployments. Seeded passwords in `DBSeeder` are intended strictly for local development and testing.
