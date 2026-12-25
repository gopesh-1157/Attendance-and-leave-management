# ALM Project Class Diagram

This diagram represents the detailed architecture of the Attendance and Leave Management (ALM) system using MongoDB and Java Swing.

```mermaid
classDiagram
    %% Core Model Layer
    class User {
        +ObjectId id
        +String name
        +String email
        +String role
        +String departmentId
        +int semester
        +String section
    }
    class LeaveRequest {
        +ObjectId id
        +String userId
        +String leaveType
        +String fromDate
        +String toDate
        +int durationDays
        +String status
        +String eventInchargeId
    }
    class Attendance {
        +ObjectId id
        +String studentId
        +String date
        +String status
        +String periods
    }
    class Notification {
        +ObjectId id
        +String userId
        +String message
        +boolean isRead
        +long createdAt
    }
    class Marks {
        +ObjectId id
        +String studentId
        +String subjectId
        +String examTypeId
        +double marksObtained
        +String status
    }
    class Subject {
        +ObjectId id
        +String name
        +String code
        +int credits
        +int semester
    }
    class ExamType {
        +String id
        +String name
        +double maxMarks
        +double weightage
        +String category
    }
    class FacultySubjectAssignment {
        +ObjectId id
        +String facultyId
        +String subjectId
        +String departmentId
        +int semester
    }

    %% DAO Layer
    class UserDAO {
        +findUserById(String id)
        +findUserByEmail(String email)
    }
    class LeaveDAO {
        +insertLeave(...)
        +updateStatus(...)
        +calculateFine(...)
    }
    class AttendanceDAO {
        +markAttendance(...)
        +applyApprovedLeave(...)
    }
    class MarksDAO {
        +upsertMark(Marks mark)
        +submitMarks(...)
        +publishMarks(...)
        +getSemesterWiseSummary(...)
    }
    class SubjectDAO {
        +addSubject(Subject s)
        +findSubjectsBySemester(int s)
    }
    class NotificationDAO {
        +createNotification(...)
        +findByUser(String userId)
    }
    class FineDAO {
        +upsertFine(...)
        +getFineHistory(String userId)
    }

    %% Service Layer
    class GpaCalculatorService {
        +calculateGPA(String studentId)
        +calculateCGPA(String studentId)
    }
    class NotificationPoller {
        +pollForNotifications()
        +stop()
    }

    %% UI Layer
    class LoginScreen {
        +actionPerformed(ActionEvent e)
    }
    class StudentDashboard {
        -User currentUser
        -LeaveDAO leaveDAO
        -MarksDAO marksDAO
        +refreshUI()
    }
    class FacultyDashboard {
        -User currentUser
        -AttendanceDAO attendanceDAO
        -MarksDAO marksDAO
    }
    class HodDashboard {
        -User currentUser
        -UserManagementDAO userDAO
        -LeaveDAO leaveDAO
    }
    class AdminDashboard {
        -UserManagementDAO userDAO
        -AuditLogDAO auditLogDAO
    }

    %% Relationships
    User "1" -- "0..*" LeaveRequest : submits/reviews
    User "1" -- "0..*" Attendance : has record
    User "1" -- "0..*" Marks : scores
    User "1" -- "0..*" Notification : receives
    User "1" -- "0..*" FacultySubjectAssignment : assigned to
    
    Subject "1" -- "0..*" Marks : linked to
    Subject "1" -- "0..*" FacultySubjectAssignment : part of
    ExamType "1" -- "0..*" Marks : defines max
    
    LeaveDAO ..> LeaveRequest : manages
    AttendanceDAO ..> Attendance : manages
    MarksDAO ..> Marks : manages
    SubjectDAO ..> Subject : manages
    UserDAO ..> User : manages
    
    StudentDashboard ..> UserDAO : uses
    StudentDashboard ..> LeaveDAO : uses
    StudentDashboard ..> MarksDAO : uses
    StudentDashboard ..> GpaCalculatorService : uses
    
    FacultyDashboard ..> AttendanceDAO : uses
    FacultyDashboard ..> MarksDAO : uses
    
    HodDashboard ..> LeaveDAO : uses
    HodDashboard ..> UserDAO : uses
    
    AdminDashboard ..> UserDAO : uses
    
    NotificationPoller ..> NotificationDAO : polls
```

## Layer Architecture

1.  **Model Layer**: Represents MongoDB documents using POJOs (e.g., `User`, `Marks`, `LeaveRequest`).
2.  **DAO Layer**: Encapsulates all MongoDB CRUD operations using `MongoCollection` and `Filters`.
3.  **Service Layer**: Implements business rules that require multiple DAOs, such as GPA calculations and background tasks like polling.
4.  **UI Layer**: Provides a role-based interface using Java Swing. Dashboards interact with DAOs and Services to display real-time data.

## Key Workflows

- **Leave Approval**: `StudentDashboard` → `LeaveDAO` (submit) → `HodDashboard` → `LeaveDAO` (approve) → `AttendanceDAO` (update status).
- **Marks Management**: `FacultyDashboard` → `MarksDAO` (upsert/submit) → `HodDashboard` → `MarksDAO` (publish) → `StudentDashboard` → `GpaCalculatorService` (display).
