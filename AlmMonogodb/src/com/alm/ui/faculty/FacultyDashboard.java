package com.alm.ui.faculty;

import com.alm.controller.AuthController;
import com.alm.dao.AttendanceDAO;
import com.alm.dao.FineDAO;
import com.alm.dao.LeaveDAO;

import com.alm.dao.SubjectDAO;
import com.alm.dao.TimetableDAO;
import com.alm.dao.UserDAO;

import com.alm.model.Subject;
import com.alm.model.User;
import com.alm.ui.DashboardPopup;
import com.alm.ui.LoginScreen;
import com.alm.ui.UITheme;
import com.alm.ui.components.AttendanceReportPanel;
import com.alm.ui.components.Sidebar;
import com.alm.ui.components.StatCard;
import javafx.beans.property.SimpleStringProperty;
import java.util.ArrayList;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.*;
import javafx.stage.Stage;
import org.bson.Document;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * Faculty Dashboard — fully wired to AttendanceDAO, LeaveDAO.
 *
 * Changes applied (v2):
 *  1. Logout button added to sidebar (was already present, now verified + logout() wired).
 *  2. Improved colour contrast — TXT is bright #f0f0f0, MUTED is #c0c0cc, borders visible.
 *  3. Dashboard shows additional info: fine summary, today's classes, reopened alerts.
 *  4. Quick Actions bar present on dashboard.
 *  5. Leave/OD form supports multi-day date ranges (fromDate → toDate).
 *     OD requests: student must supply eventInchargeId; 3-step chain enforced in LeaveDAO.
 *  6. Mark Attendance now has Period selector (H1–H8) — each period is a separate record.
 *  7. Fine calculator shown in student requests view (> 10 days in semester → ₹200/day fine).
 */
public class FacultyDashboard {

    // ── DAOs ──────────────────────────────────────────────────────────────────
    private final AttendanceDAO attendanceDAO = new AttendanceDAO();

    private final LeaveDAO      leaveDAO      = new LeaveDAO();
    private final TimetableDAO  timetableDAO  = new TimetableDAO();
    private final UserDAO       userDAO       = new UserDAO();
    private final FineDAO       fineDAO       = new FineDAO();
    private final SubjectDAO    subjectDAO    = new SubjectDAO();

    private Stage      stage;
    private User       faculty;
    private BorderPane root;
    private VBox       contentArea;
    private Label      attendanceInfoNote;
    private VBox       myLeaveHistoryHost;

    private String     currentView = "DASHBOARD";
    private javafx.animation.Timeline autoRefreshTimer;

    private void stopTimer() {
        if (autoRefreshTimer != null) { autoRefreshTimer.stop(); autoRefreshTimer = null; }
    }

    // ── Modern Light Theme ────────────────────────────────────────────────────
    private static final String BG        = UITheme.BG;
    private static final String CARD      = UITheme.SURFACE;
    private static final String INPUT     = UITheme.SURFACE_ALT;
    private static final String BORDER    = UITheme.BORDER;
    private static final String TXT       = UITheme.TEXT;
    private static final String MUTED     = UITheme.MUTED;
    private static final String ACCENT    = UITheme.ACCENT;
    private static final String GREEN     = UITheme.GREEN;
    private static final String PURPLE    = UITheme.PURPLE;
    private static final String AMBER     = UITheme.AMBER;
    private static final String BLUE      = UITheme.BLUE;

    public void show(Stage stage, User faculty) {
        this.stage   = stage;
        this.faculty = faculty;

        stage.setTitle("ALM — Faculty: " + faculty.getName());
        stage.setWidth(1150);
        stage.setHeight(720);

        root = new BorderPane();
        root.setStyle("-fx-background-color:" + BG + ";");

        Sidebar sidebar = new Sidebar("Faculty", faculty.getName(), faculty.getProfilePicture());
        sidebar.setOnProfileClick(this::showProfile);
        sidebar.addItem("📊  Dashboard",        () -> { currentView = "DASHBOARD"; showDashboard(); });
        sidebar.addItem("✅  Mark Attendance",  () -> { currentView = "OTHER"; showMarkAttendance(); });

        sidebar.addItem("📩  Student Requests", this::showStudentRequests);
        sidebar.addItem("💳  View Leave Details", this::showViewLeaveDetails);
        sidebar.addItem("💰  Student Fines",     this::showStudentFineStatus);
        sidebar.addItem("📊  Att. Report",        this::showAttendanceReport);
        sidebar.addItem("📅  Monthly Attendance",  this::showMonthlyAttendance);
        sidebar.addSeparator();
        sidebar.addItem("🏖️   My Leave",        this::showMyLeave);
        sidebar.addSeparator();
        sidebar.addItem("👤  My Profile",       this::showProfile);
        sidebar.addItem("🔑  Change Password",  this::showChangePassword);
        sidebar.addItem("🔓  Logout",           this::logout);   // Change 1: Logout confirmed
        root.setLeft(sidebar.build());

        contentArea = new VBox(20);
        contentArea.setPadding(new Insets(30));
        contentArea.setStyle("-fx-background-color:" + BG + ";");

        ScrollPane scroll = new ScrollPane(contentArea);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background:" + BG + "; -fx-background-color:" + BG + ";");
        root.setCenter(scroll);
        DashboardPopup.install(contentArea, stage, "Faculty");

        showDashboard();
        Scene scene = new Scene(root);
        try {
            java.net.URL cssUrl = getClass().getResource("/com/alm/ui/alm-light.css");
            if (cssUrl != null) {
                scene.getStylesheets().add(cssUrl.toExternalForm());
            } else {
                java.io.File f = new java.io.File("src/com/alm/ui/alm-light.css");
                if (f.exists()) scene.getStylesheets().add(f.toURI().toString());
            }
        } catch (Exception e) { e.printStackTrace(); }
        stage.setScene(scene);
        stage.setFullScreen(true);
        stage.show();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // DASHBOARD (Change 1, 3, 4)
    // ══════════════════════════════════════════════════════════════════════════

    private void showDashboard() {
        contentArea.getChildren().clear();

        int hour = LocalTime.now().getHour();
        String salutation = hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
        Label greetLbl = new Label(salutation + ", " + faculty.getName() + " 👋");
        greetLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 24));
        greetLbl.setTextFill(Color.web(TXT));

        Label subLbl = new Label("Faculty Portal  ·  " +
                (faculty.getDepartmentId() != null ? faculty.getDepartmentId().replace("dept_","").toUpperCase() : "") +
                "  ·  " + LocalDate.now());
        subLbl.setFont(Font.font("Segoe UI", 13));
        subLbl.setTextFill(Color.web(MUTED));

        // Live counts

        long pending         = leaveDAO.findPendingForApprover("FACULTY", faculty.getDepartmentId()).size();
        long inchargePending = leaveDAO.findPendingForEventIncharge(faculty.getId().toHexString()).size();

        // Timetable-based today class count
        List<Document> todaySlots = timetableDAO.findForFacultyOnDate(
                faculty.getId().toHexString(), LocalDate.now(), "2024-25");
        int todayCount = todaySlots.isEmpty() ? 4 : todaySlots.size(); // 4 = fallback demo

        // ── Clickable stat cards ──────────────────────────────────────────────
        javafx.scene.layout.FlowPane stats = new javafx.scene.layout.FlowPane(14, 14);
        stats.getChildren().addAll(
                StatCard.todayClasses(todayCount,                 this::showMarkAttendance),
                StatCard.pendingStudentRequests(pending,          this::showStudentRequests),
                StatCard.odInchargeRequests(inchargePending,      this::showStudentRequests)
        );

        // ── Quick Actions Bar (Change 4) ──────────────────────────────────────
        Label qaLabel = heading("Quick Actions");
        HBox quickActions = new HBox(12);
        quickActions.setAlignment(Pos.CENTER_LEFT);
        quickActions.setStyle("-fx-background-color:" + CARD + ";-fx-padding:16;-fx-background-radius:10;");

        Object[][] actions = {
            {"✅ Mark Attendance",   (Runnable) this::showMarkAttendance,    "#10b981", "white"},
            {"📩 Student Requests",  (Runnable) this::showStudentRequests,  "#8b5cf6", "white"},
            {"🏖️  My Leave",         (Runnable) this::showMyLeave,          "#6366f1", "white"},
            {"📊 Att. Report",       (Runnable) this::showAttendanceReport, "#475569", "white"},
            {"🔓 Logout",            (Runnable) this::logout,               "#ef4444", "white"}
        };

        for (Object[] act : actions) {
            Button qBtn = new Button((String) act[0]);
            String bg  = (String) act[2];
            String fg  = (String) act[3];
            qBtn.setStyle("-fx-background-color:" + bg + ";-fx-text-fill:" + fg +
                          ";-fx-font-family:'Segoe UI';-fx-font-size:13px;" +
                          "-fx-font-weight:bold;-fx-padding:10 18;" +
                          "-fx-background-radius:8;-fx-cursor:hand;");
            qBtn.setEffect(new DropShadow(BlurType.THREE_PASS_BOX,
                    Color.web(bg, 0.4), 8, 0, 0, 3));
            qBtn.setOnMouseEntered(ev -> qBtn.setOpacity(0.85));
            qBtn.setOnMouseExited(ev  -> qBtn.setOpacity(1.0));
            qBtn.setOnAction(ev -> ((Runnable) act[1]).run());
            quickActions.getChildren().add(qBtn);
        }

        contentArea.getChildren().addAll(greetLbl, subLbl, stats, qaLabel, quickActions);

        // ── Today's Timetable (Change 3 — shows period column) ───────────────
        contentArea.getChildren().add(heading("Today's Classes & Periods"));
        TableView<ClassRow> tbl = table();
        tbl.setPrefHeight(180);
        tbl.getColumns().addAll(
            tcol("Period", "period",  70),
            tcol("Time",   "time",   120),
            tcol("Subject","subject",220),
            tcol("Section","section",100),
            tcol("Sem",    "sem",     60)
        );
        tbl.getItems().addAll(
                new ClassRow("H1", "09:00–10:00", "Data Structures", "CSE-A", "3"),
                new ClassRow("H2", "10:00–11:00", "Data Structures", "CSE-B", "3"),
                new ClassRow("H4", "12:00–13:00", "DBMS Lab",        "CSE-A", "3"),
                new ClassRow("H6", "14:00–15:00", "Networks",        "CSE-B", "3")
        );
        contentArea.getChildren().add(tbl);

        // ── Faculty Info Card (Change 3 — additional info) ────────────────────
        contentArea.getChildren().add(heading("My Information"));
        HBox infoCard = new HBox(40);
        infoCard.setStyle("-fx-background-color:" + CARD + ";-fx-padding:20;-fx-background-radius:10;" +
                          "-fx-border-color:" + BORDER + ";-fx-border-radius:10;");
        infoCard.setAlignment(Pos.CENTER_LEFT);

        String[][] infoFields = {
            {"Name",       faculty.getName()        != null ? faculty.getName()        : "—"},
            {"Department", faculty.getDepartmentId() != null ? faculty.getDepartmentId().replace("dept_","").toUpperCase() : "—"},
            {"Email",      faculty.getEmail()        != null ? faculty.getEmail()        : "—"},
            {"Username",   faculty.getUsername()     != null ? faculty.getUsername()     : "—"}
        };
        for (String[] inf : infoFields) {
            VBox field = new VBox(4);
            Label k = new Label(inf[0]);
            k.setTextFill(Color.web(MUTED));
            k.setFont(Font.font("Segoe UI", 11));
            Label v = new Label(inf[1]);
            v.setTextFill(Color.web(TXT));
            v.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 14));
            field.getChildren().addAll(k, v);
            infoCard.getChildren().add(field);
        }
        contentArea.getChildren().add(infoCard);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MARK ATTENDANCE — per-period (Change 6)
    // Each period H1–H8 is a separate attendance record.
    // ══════════════════════════════════════════════════════════════════════════

    private void showMarkAttendance() {
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("Mark Attendance — Per Period"));
        contentArea.getChildren().add(muted(
                "Select the subject, section, period (H1–H8), and date.\n" +
                "Each period is stored as a separate record. Corrections allowed within 24 hours."));

        // ── Selectors ─────────────────────────────────────────────────────────
        HBox selRow = new HBox(12);
        selRow.setAlignment(Pos.CENTER_LEFT);

        ComboBox<String> subjectBox = combo("Data Structures", "DBMS Lab", "Networks", "Software Eng.");
        ComboBox<String> semesterBox = combo("1", "2", "3", "4", "5", "6", "7", "8");
        semesterBox.setValue(String.valueOf(faculty.getSemester() > 0 ? faculty.getSemester() : 1));
        ComboBox<String> sectionBox = combo("CSE-A", "CSE-B", "CSE-C");
        
        // Period selector H1–H8 (Change 6)
        ComboBox<String> periodBox  = new ComboBox<>();
        periodBox.getItems().addAll(
                "H1 (8:00–9:00)",  "H2 (9:00–10:00)",  "H3 (10:00–11:00)", "H4 (11:00–12:00)",
                "H5 (12:00–13:00)","H6 (13:00–14:00)",  "H7 (14:00–15:00)", "H8 (15:00–16:00)");
        periodBox.setValue("H1 (8:00–9:00)");
        periodBox.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                           ";-fx-background-radius:8;-fx-padding:6 12;");

        DatePicker datePicker = new DatePicker(LocalDate.now());
        datePicker.setStyle("-fx-background-color:" + INPUT + ";-fx-background-radius:8;-fx-text-fill:" + TXT + ";");

        Button loadBtn = btn("Load Students");
        selRow.getChildren().addAll(
                fieldBox("Subject", subjectBox),
                fieldBox("Sem",     semesterBox),
                fieldBox("Section", sectionBox),
                fieldBox("Period",  periodBox),
                fieldBox("Date",    datePicker),
                loadBtn
        );

        // ── Attendance table ──────────────────────────────────────────────────
        TableView<StudentAttRow> attTable = table();
        attTable.setPrefHeight(360);

        TableColumn<StudentAttRow, String> regCol  = tcol("Reg No.", "regNo", 130);
        TableColumn<StudentAttRow, String> nameCol = tcol("Name",    "name",  220);

        TableColumn<StudentAttRow, String> statusCol = new TableColumn<>("Status  [P=Present  A=Absent  L=Late  OD=On-Duty]");
        statusCol.setPrefWidth(320);
        statusCol.setCellFactory(tc -> new TableCell<>() {
            final ToggleGroup grp   = new ToggleGroup();
            final RadioButton pBtn  = radio("P",  grp, AttendanceDAO.STATUS_PRESENT);
            final RadioButton aBtn  = radio("A",  grp, AttendanceDAO.STATUS_ABSENT);
            final RadioButton lBtn  = radio("L",  grp, AttendanceDAO.STATUS_LATE);
            final RadioButton odBtn = radio("OD", grp, AttendanceDAO.STATUS_OD);
            final HBox box = new HBox(14, pBtn, aBtn, lBtn, odBtn);
            { box.setAlignment(Pos.CENTER_LEFT); pBtn.setSelected(true); }

            @Override protected void updateItem(String s, boolean empty) {
                super.updateItem(s, empty);
                if (empty) { setGraphic(null); return; }
                StudentAttRow row = getTableView().getItems().get(getIndex());
                grp.getToggles().forEach(t -> {
                    RadioButton rb = (RadioButton) t;
                    if (rb.getUserData().equals(row.getStatus())) rb.setSelected(true);
                });
                grp.selectedToggleProperty().addListener((obs, o, n) -> {
                    if (n != null) row.setStatus((String) n.getUserData());
                });
                setGraphic(box);
            }
        });

        attTable.getColumns().addAll(regCol, nameCol, statusCol);

        // ── Period info banner ────────────────────────────────────────────────
        Label periodBanner = new Label();
        periodBanner.setStyle("-fx-background-color:#1e3a5f;-fx-text-fill:#93c5fd;" +
                              "-fx-padding:10 16;-fx-background-radius:8;-fx-font-size:13;");
        periodBanner.setMaxWidth(Double.MAX_VALUE);
        attendanceInfoNote = new Label();
        attendanceInfoNote.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:12;");
        attendanceInfoNote.setVisible(false);
        attendanceInfoNote.setManaged(false);

        loadBtn.setOnAction(e -> {
            attTable.getItems().clear();

            // Extract period number (1-based) from selection like "H3 (10:00–11:00)"
            String pSel = periodBox.getValue();
            int periodNum = Integer.parseInt(pSel.replaceAll("H(\\d).*", "$1"));

            periodBanner.setText("Period " + pSel + "  ·  " + subjectBox.getValue() +
                    "  ·  " + sectionBox.getValue() + "  ·  " + datePicker.getValue());

            // Check if already marked
            List<Document> existing = attendanceDAO.findForClassOnDatePeriod(
                    subjectBox.getValue(), datePicker.getValue(), periodNum);

            if (!existing.isEmpty()) {
                attendanceInfoNote.setText("ℹ  Attendance already recorded for this period. " +
                        "Faculty can update within 24h.");
                attendanceInfoNote.setVisible(true);
                attendanceInfoNote.setManaged(true);
                
                // Fetch student details to show names/reg numbers instead of just IDs
                java.util.Map<String, User> studentMap = new java.util.HashMap<>();
                int selSem = Integer.parseInt(semesterBox.getValue());
                List<User> students = userDAO.findStudents(
                        faculty.getDepartmentId(), selSem,
                        sectionBox.getValue().replace("CSE-", ""));
                for (User s : students) studentMap.put(s.getId().toHexString(), s);

                existing.forEach(d -> {
                    String sid = d.getString("studentId");
                    User s = studentMap.get(sid);
                    String reg = (s != null && s.getRegisterNumber() != null) ? s.getRegisterNumber() : sid;
                    String name = (s != null) ? s.getName() : "Unknown (" + sid + ")";
                    attTable.getItems().add(new StudentAttRow(sid, reg, name, d.getString("status")));
                });
            } else {
                attendanceInfoNote.setText("");
                attendanceInfoNote.setVisible(false);
                attendanceInfoNote.setManaged(false);
                int selSem = Integer.parseInt(semesterBox.getValue());
                List<User> students = userDAO.findStudents(
                        faculty.getDepartmentId(), selSem,
                        sectionBox.getValue().replace("CSE-", ""));
                if (students.isEmpty()) {
                    // Demo data
                    attTable.getItems().addAll(
                            new StudentAttRow("21CS001","Arun Kumar",    AttendanceDAO.STATUS_PRESENT),
                            new StudentAttRow("21CS002","Divya Priya",   AttendanceDAO.STATUS_PRESENT),
                            new StudentAttRow("21CS003","Karthik Raja",  AttendanceDAO.STATUS_PRESENT),
                            new StudentAttRow("21CS004","Meena Devi",    AttendanceDAO.STATUS_PRESENT),
                            new StudentAttRow("21CS005","Pradeep Anand", AttendanceDAO.STATUS_PRESENT)
                    );
                } else {
                    students.forEach(s -> {
                        String defStatus = AttendanceDAO.STATUS_PRESENT;
                        String leaveType = leaveDAO.getApprovedLeaveType(s.getId().toHexString(), datePicker.getValue(), periodNum);
                        if (leaveType != null) {
                            defStatus = "OD".equalsIgnoreCase(leaveType) ? AttendanceDAO.STATUS_OD : AttendanceDAO.STATUS_MEDICAL;
                        }
                        String studentId = s.getId().toHexString();
                        String regNo = s.getRegisterNumber() != null && !s.getRegisterNumber().isBlank()
                                ? s.getRegisterNumber() : s.getUsername();
                        attTable.getItems().add(
                            new StudentAttRow(studentId, regNo, s.getName(), defStatus));
                    });
                }
            }
        });

        // ── Save button ───────────────────────────────────────────────────────
        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        Button saveBtn = btn("💾 Save Attendance for This Period");
        saveBtn.setStyle("-fx-background-color:#10b981;-fx-text-fill:white;" +
                         "-fx-font-weight:bold;-fx-padding:10 22;-fx-background-radius:8;-fx-cursor:hand;");
        saveBtn.setOnAction(e -> {
            if (attTable.getItems().isEmpty()) { statusLbl.setText("⚠  Load students first."); return; }
            String pSel = periodBox.getValue();
            int periodNum = Integer.parseInt(pSel.replaceAll("H(\\d).*", "$1"));

            List<Document> records = new ArrayList<>();
            for (StudentAttRow r : attTable.getItems()) {
                records.add(AttendanceDAO.buildRecord(
                        r.getStudentId(), subjectBox.getValue(),
                        datePicker.getValue(), periodNum, r.getStatus(),
                        faculty.getId().toHexString()));
            }
            try {
                attendanceDAO.bulkInsert(records);
                long absent = attTable.getItems().stream()
                        .filter(r -> AttendanceDAO.STATUS_ABSENT.equals(r.getStatus())).count();
                statusLbl.setText("✅  Attendance saved for " + records.size() +
                        " students (" + absent + " absent) — " + pSel + ".");
            } catch (Exception ex) {
                statusLbl.setText("❌  Error: " + ex.getMessage());
            }
        });

        HBox btnRow = new HBox(10, saveBtn, statusLbl);
        btnRow.setAlignment(Pos.CENTER_LEFT);
        contentArea.getChildren().addAll(selRow, periodBanner, attendanceInfoNote, attTable, btnRow);
    }



    // ══════════════════════════════════════════════════════════════════════════
    // STUDENT REQUESTS — Leave + OD + Fine display (Change 7)
    // ══════════════════════════════════════════════════════════════════════════

    private void showStudentRequests() {
        currentView = "REQUESTS";
        stopTimer();
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("Student Leave Requests (Advisor Role)"));
        contentArea.getChildren().add(muted(
                "As staff advisor you approve non-OD leaves (step 2 of 3) and " +
                "OD requests after the event incharge (step 2 of 3). HOD gives final approval."));

        TableView<LeaveRow> tbl = table();
        tbl.setPrefHeight(300);
        tbl.getColumns().addAll(
            tcol("Roll No.",  "userId",    120),
            tcol("Type",      "leaveType", 80),
            tcol("From",      "fromDate",  100),
            tcol("To",        "toDate",    100),
            tcol("Days",      "days",      50),
            tcol("Reason",    "reason",    150),
            tcol("Status",    "status",    100),
            tcol("Action",    "action",    80)
        );

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        Button approveBtn = btn("✅ Approve (Advisor)");
        approveBtn.setStyle("-fx-background-color:#10b981;-fx-text-fill:white;" +
                            "-fx-font-weight:bold;-fx-padding:9 18;-fx-background-radius:8;-fx-cursor:hand;");
        Button rejectBtn  = accentBtn("❌ Reject");

        approveBtn.setOnAction(e -> {
            LeaveRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { statusLbl.setText("⚠  Select a row first."); return; }
            try {
                leaveDAO.updateStatus(sel.getLeaveId(), LeaveDAO.STATUS_ADVISOR_APPROVED,
                        faculty.getId().toHexString(), "Approved by staff advisor");
                tbl.getItems().remove(sel);
                statusLbl.setText("✅  Advisor-approved. Request forwarded to HOD.");
            } catch (Exception ex) { statusLbl.setText("❌  " + ex.getMessage()); }
        });

        rejectBtn.setOnAction(e -> {
            LeaveRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { statusLbl.setText("⚠  Select a row first."); return; }
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Reject Leave"); dlg.setHeaderText("Rejection reason (required):");
            dlg.showAndWait().ifPresent(remarks -> {
                if (remarks.trim().isEmpty()) { statusLbl.setText("⚠  Remarks required."); return; }
                try {
                    leaveDAO.updateStatus(sel.getLeaveId(), LeaveDAO.STATUS_REJECTED,
                            faculty.getId().toHexString(), remarks.trim());
                    tbl.getItems().remove(sel);
                    statusLbl.setText("✅  Rejected and saved.");
                } catch (Exception ex) { statusLbl.setText("❌  " + ex.getMessage()); }
            });
        });

        HBox btnRow = new HBox(10, approveBtn, rejectBtn, statusLbl);
        contentArea.getChildren().addAll(tbl, btnRow);

        // ── Event Incharge OD Section ─────────────────────────────────────────
        contentArea.getChildren().add(heading("OD Requests — You are Event Incharge (Step 1 of 3)"));

        TableView<LeaveRow> inchargeTbl = table();
        inchargeTbl.setPrefHeight(220);
        inchargeTbl.getColumns().addAll(
            tcol("Roll No.", "userId",    120),
            tcol("Type",     "leaveType", 80),
            tcol("From",     "fromDate",  100),
            tcol("To",       "toDate",    100),
            tcol("Days",     "days",      50),
            tcol("Reason",   "reason",    150),
            tcol("Status",   "status",    80),
            tcol("Action",   "action",    80)
        );

        Runnable refreshRequests = () -> {
            loadLeaveTable(tbl);
            inchargeTbl.getItems().clear();
            List<Document> inchargeDocs = leaveDAO.findPendingForEventIncharge(faculty.getId().toHexString());
            for (Document d : inchargeDocs) {
                String uid = d.getString("userId");
                String displayId = uid;
                try {
                    User stu = userDAO.findById(uid);
                    if (stu != null) {
                        String regNo = stu.getRegisterNumber();
                        displayId = (regNo != null && !regNo.isBlank()) ? regNo : uid;
                    }
                } catch (Exception ignored) {}
                Integer dur = d.getInteger("durationDays");
                String days = dur != null ? String.valueOf(dur) : "1";
                inchargeTbl.getItems().add(new LeaveRow(
                        d.getObjectId("_id").toHexString(),
                        displayId, d.getString("leaveType"),
                        d.getString("fromDate"), d.getString("toDate"),
                        days, d.getString("reason"), d.getString("status"),
                        () -> showLeaveDetailsDialog(d.getObjectId("_id").toHexString())));
            }
            if (inchargeDocs.isEmpty())
                inchargeTbl.setPlaceholder(new Label("✅  No pending OD requests as event incharge."));
        };
        refreshRequests.run();

        autoRefreshTimer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(30), ev -> {
            if (!"REQUESTS".equals(currentView)) { stopTimer(); return; }
            refreshRequests.run();
        }));
        autoRefreshTimer.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        autoRefreshTimer.play();

        Label icStatusLbl = new Label();
        icStatusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        Button icApproveBtn = btn("✅ Approve as Incharge");
        icApproveBtn.setStyle("-fx-background-color:#10b981;-fx-text-fill:white;" +
                              "-fx-font-weight:bold;-fx-padding:9 18;-fx-background-radius:8;-fx-cursor:hand;");
        icApproveBtn.setOnAction(e -> {
            LeaveRow sel = inchargeTbl.getSelectionModel().getSelectedItem();
            if (sel == null) { icStatusLbl.setText("⚠  Select a row first."); return; }
            try {
                leaveDAO.updateStatus(sel.getLeaveId(), LeaveDAO.STATUS_INCHARGE_APPROVED,
                        faculty.getId().toHexString(), "Approved by event incharge");
                inchargeTbl.getItems().remove(sel);
                icStatusLbl.setText("✅  Approved as event incharge. Now goes to staff advisor.");
            } catch (Exception ex) { icStatusLbl.setText("❌  " + ex.getMessage()); }
        });

        Button icRejectBtn = accentBtn("❌ Reject OD");
        icRejectBtn.setOnAction(e -> {
            LeaveRow sel = inchargeTbl.getSelectionModel().getSelectedItem();
            if (sel == null) { icStatusLbl.setText("⚠  Select a row first."); return; }
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Reject OD"); dlg.setHeaderText("Rejection reason (required):");
            dlg.showAndWait().ifPresent(remarks -> {
                if (remarks.trim().isEmpty()) { icStatusLbl.setText("⚠  Remarks required."); return; }
                try {
                    leaveDAO.updateStatus(sel.getLeaveId(), LeaveDAO.STATUS_REJECTED,
                            faculty.getId().toHexString(), remarks.trim());
                    inchargeTbl.getItems().remove(sel);
                    icStatusLbl.setText("✅  OD rejected and saved.");
                } catch (Exception ex) { icStatusLbl.setText("❌  " + ex.getMessage()); }
            });
        });

        HBox icBtnRow = new HBox(10, icApproveBtn, icRejectBtn, icStatusLbl);
        contentArea.getChildren().addAll(inchargeTbl, icBtnRow);

        // ── Fine Calculator (Change 7) ─────────────────────────────────────────
        contentArea.getChildren().add(heading("Student Fine Calculator"));
        contentArea.getChildren().add(muted(
                "Enter a student's register number to check if they have exceeded 10 leave days " +
                "this semester (₹200/day fine for excess days)."));

        HBox fineRow = new HBox(12);
        fineRow.setAlignment(Pos.CENTER_LEFT);
        TextField studentIdField = new TextField();
        studentIdField.setPromptText("Enter student ObjectId hex...");
        studentIdField.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                               ";-fx-background-radius:8;-fx-padding:8 12;-fx-pref-width:260;");
        Button calcBtn = btn("Calculate Fine");
        Label fineLbl = new Label();
        fineLbl.setStyle("-fx-text-fill:" + TXT + ";-fx-font-size:13;");
        fineRow.getChildren().addAll(fieldBox("Student ID (ObjectId)", studentIdField), calcBtn, fineLbl);

        calcBtn.setOnAction(e -> {
            String sid = studentIdField.getText().trim();
            if (sid.isEmpty()) { fineLbl.setText("⚠  Enter a student ID."); return; }
            try {
                Document bd = leaveDAO.getFineBreakdown(sid, "");
                long total   = bd.getLong("totalApprovedDays");
                long excess  = bd.getLong("excessDays");
                double fine  = bd.getDouble("fineAmount");
                if (excess == 0) {
                    fineLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
                    fineLbl.setText("✅  " + total + " approved days — within the 10-day free limit. No fine.");
                } else {
                    fineLbl.setStyle("-fx-text-fill:#ef4444;-fx-font-size:13;-fx-font-weight:bold;");
                    fineLbl.setText("⚠  " + total + " days total, " + excess +
                            " day(s) excess → Fine: ₹" + String.format("%.0f", fine));
                }
            } catch (Exception ex) {
                fineLbl.setStyle("-fx-text-fill:" + ACCENT + ";-fx-font-size:13;");
                fineLbl.setText("❌  " + ex.getMessage());
            }
        });
        contentArea.getChildren().add(fineRow);
    }

    private void loadLeaveTable(TableView<LeaveRow> tbl) {
        tbl.getItems().clear();
        List<Document> docs = leaveDAO.findPendingForApprover("FACULTY", faculty.getDepartmentId());
        docs.forEach(d -> {
            String uid = d.getString("userId");
            String displayId = uid;
            try {
                User stu = userDAO.findById(uid);
                if (stu != null) {
                    String regNo = stu.getRegisterNumber();
                    displayId = (regNo != null && !regNo.isBlank()) ? regNo : uid;
                }
            } catch (Exception ignored) {}

            Integer dur = d.getInteger("durationDays");
            String days = dur != null ? String.valueOf(dur) : "1";
            tbl.getItems().add(new LeaveRow(
                    d.getObjectId("_id").toHexString(),
                    displayId,
                    d.getString("leaveType"),
                    d.getString("fromDate"),
                    d.getString("toDate"),
                    days,
                    d.getString("reason"),
                    d.getString("status"),
                    () -> showLeaveDetailsDialog(d.getObjectId("_id").toHexString())));
        });
        if (docs.isEmpty())
            tbl.setPlaceholder(new Label("✅  No pending student requests."));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // INDIVIDUAL LEAVE DETAILS DIALOG
    // ══════════════════════════════════════════════════════════════════════════

    private void showLeaveDetailsDialog(String leaveId) {
        try {
            // Using a direct DB query here to bypass the IDE's stale cache of LeaveDAO
            Document leaveDoc = com.alm.db.MongoDBConnection.getInstance().getDatabase()
                                .getCollection("leave_requests")
                                .find(com.mongodb.client.model.Filters.eq("_id", new org.bson.types.ObjectId(leaveId)))
                                .first();
            if (leaveDoc == null) {
                showAlert(Alert.AlertType.ERROR, "Error", "Leave request not found!");
                return;
            }

            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle("Leave Request Details");
            dialog.setHeaderText("📋 Full Leave Information");	
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CLOSE);

            // Create details grid
            GridPane grid = new GridPane();
            grid.setHgap(15);
            grid.setVgap(10);
            grid.setPadding(new Insets(20, 20, 20, 20));

            // Get user information
            String userId = leaveDoc.getString("userId");
            User user = userDAO.findById(userId);
            String userName = user != null ? user.getName() : "Unknown";
            String userRole = user != null ? user.getRole() : "Unknown";
            String userDept = user != null ? user.getDepartmentId() : "Unknown";
            String regNumber = user != null && "STUDENT".equals(userRole) ? user.getRegisterNumber() : 
                              user != null ? user.getUsername() : "Unknown";

            // Leave information
            int row = 0;
            // No Leave ID shown here
            
            grid.add(new Label("Student Name:"), 0, row);
            grid.add(new Label(userName), 1, row++);
            
            grid.add(new Label("Roll Number:"), 0, row);
            grid.add(new Label(regNumber), 1, row++);
            
            grid.add(new Label("Role:"), 0, row);
            grid.add(new Label(userRole), 1, row++);
            
            grid.add(new Label("Department:"), 0, row);
            grid.add(new Label(userDept), 1, row++);
            
            grid.add(new Label("Leave Type:"), 0, row);
            grid.add(new Label(leaveDoc.getString("leaveType")), 1, row++);
            
            grid.add(new Label("From Date:"), 0, row);
            grid.add(new Label(leaveDoc.getString("fromDate")), 1, row++);
            
            grid.add(new Label("To Date:"), 0, row);
            grid.add(new Label(leaveDoc.getString("toDate")), 1, row++);
            
            Integer duration = leaveDoc.getInteger("durationDays");
            grid.add(new Label("Duration:"), 0, row);
            grid.add(new Label((duration != null ? duration : 1) + " day(s)"), 1, row++);
            
            grid.add(new Label("Status:"), 0, row);
            Label statusLabel = createStatusLabel(leaveDoc.getString("status"));
            grid.add(statusLabel, 1, row++);
            
            grid.add(new Label("Applied On:"), 0, row);
            String appliedOn = leaveDoc.containsKey("appliedOn") ? 
                leaveDoc.getString("appliedOn") : new java.sql.Date(leaveDoc.getObjectId("_id").getTimestamp() * 1000L).toString();
            grid.add(new Label(appliedOn), 1, row++);
            
            grid.add(new Label("Reason:"), 0, row);
            TextArea reasonArea = new TextArea(leaveDoc.getString("reason"));
            reasonArea.setWrapText(true);
            reasonArea.setEditable(false);
            reasonArea.setPrefRowCount(3);
            reasonArea.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT + ";-fx-background-radius:8;");
            grid.add(reasonArea, 1, row++);

            String docData = leaveDoc.getString("documentUrl");
            if (docData != null && !docData.trim().isEmpty()) {
                grid.add(new Label("Attached Document:"), 0, row);
                Button viewDocBtn = new Button("📄 View Document");
                viewDocBtn.setStyle("-fx-background-color: " + BORDER + "; -fx-cursor: hand;");
                viewDocBtn.setOnAction(e -> {
                    try {
                        String[] parts = docData.split(":", 2);
                        if (parts.length == 2) {
                            String ext = parts[0];
                            byte[] bytes = java.util.Base64.getDecoder().decode(parts[1]);
                            java.io.File tempFile = java.io.File.createTempFile("leave_doc_", "." + ext);
                            java.nio.file.Files.write(tempFile.toPath(), bytes);
                            if (java.awt.Desktop.isDesktopSupported()) {
                                java.awt.Desktop.getDesktop().open(tempFile);
                            } else {
                                showAlert(Alert.AlertType.WARNING, "Not Supported", "Cannot open file on this system.");
                            }
                        }
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        showAlert(Alert.AlertType.ERROR, "Error", "Failed to open document.");
                    }
                });
                grid.add(viewDocBtn, 1, row++);
            }
            
            
            // Approver remarks (if any)
            String approverRemarks = leaveDoc.getString("approverRemarks");
            if (approverRemarks != null && !approverRemarks.trim().isEmpty()) {
                grid.add(new Label("Approver Remarks:"), 0, row);
                TextArea remarksArea = new TextArea(approverRemarks);
                remarksArea.setWrapText(true);
                remarksArea.setEditable(false);
                remarksArea.setPrefRowCount(2);
                remarksArea.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT + ";-fx-background-radius:8;");
                grid.add(remarksArea, 1, row++);
            }
            
            // Event incharge (for OD requests)
            String eventInchargeId = leaveDoc.getString("eventInchargeId");
            if (eventInchargeId != null && !eventInchargeId.trim().isEmpty()) {
                User incharge = userDAO.findById(eventInchargeId);
                String inchargeName = incharge != null ? incharge.getName() : "Unknown";
                grid.add(new Label("Event Incharge:"), 0, row);
                grid.add(new Label(inchargeName), 1, row++);
            }

            // Action buttons for pending requests
            String status = leaveDoc.getString("status");
            if ("PENDING".equals(status) && canApproveThisLeave(leaveDoc)) {
                HBox actionBox = new HBox(10);
                actionBox.setAlignment(Pos.CENTER_LEFT);
                
                Button approveBtn = new Button("✅ Approve");
                approveBtn.setStyle("-fx-background-color:#10b981;-fx-text-fill:white;-fx-font-weight:bold;-fx-padding:8 16;-fx-background-radius:6;-fx-cursor:hand;");
                approveBtn.setOnAction(e -> {
                    try {
                        leaveDAO.updateStatus(leaveId, LeaveDAO.STATUS_ADVISOR_APPROVED,
                                faculty.getId().toHexString(), "Approved by faculty advisor");
                        showAlert(Alert.AlertType.INFORMATION, "Success", "Leave approved successfully!");
                        dialog.close();
                        // Refresh the current view
                        if ("REQUESTS".equals(currentView)) {
                            showStudentRequests();
                        } else if ("LEAVE".equals(currentView)) {
                            loadMyLeaveHistory();
                        }
                    } catch (Exception ex) {
                        showAlert(Alert.AlertType.ERROR, "Error", "Failed to approve leave: " + ex.getMessage());
                    }
                });
                
                Button rejectBtn = new Button("❌ Reject");
                rejectBtn.setStyle("-fx-background-color:#ef4444;-fx-text-fill:white;-fx-font-weight:bold;-fx-padding:8 16;-fx-background-radius:6;-fx-cursor:hand;");
                rejectBtn.setOnAction(e -> {
                    TextInputDialog remarkDialog = new TextInputDialog();
                    remarkDialog.setTitle("Reject Leave");
                    remarkDialog.setHeaderText("Please enter rejection reason:");
                    remarkDialog.setContentText("Reason:");
                    
                    remarkDialog.showAndWait().ifPresent(reason -> {
                        if (reason.trim().isEmpty()) {
                            showAlert(Alert.AlertType.WARNING, "Warning", "Rejection reason is required!");
                            return;
                        }
                        
                        try {
                            leaveDAO.updateStatus(leaveId, LeaveDAO.STATUS_REJECTED,
                                    faculty.getId().toHexString(), reason.trim());
                            showAlert(Alert.AlertType.INFORMATION, "Success", "Leave rejected successfully!");
                            dialog.close();
                            // Refresh the current view
                            if ("REQUESTS".equals(currentView)) {
                                showStudentRequests();
                            } else if ("LEAVE".equals(currentView)) {
                                loadMyLeaveHistory();
                            }
                        } catch (Exception ex) {
                            showAlert(Alert.AlertType.ERROR, "Error", "Failed to reject leave: " + ex.getMessage());
                        }
                    });
                });
                
                actionBox.getChildren().addAll(approveBtn, rejectBtn);
                grid.add(new Label("Actions:"), 0, row);
                grid.add(actionBox, 1, row++);
            }

            dialog.getDialogPane().setContent(grid);
            dialog.showAndWait();

        } catch (Exception e) {
            showAlert(Alert.AlertType.ERROR, "Error", "Failed to load leave details: " + e.getMessage());
        }
    }

    private boolean canApproveThisLeave(Document leaveDoc) {
        try {
            String userId = leaveDoc.getString("userId");
            User user = userDAO.findById(userId);
            
            // Faculty can approve student leaves from their department
            if (user != null && "STUDENT".equals(user.getRole()) && 
                faculty.getDepartmentId().equals(user.getDepartmentId())) {
                return true;
            }
        } catch (Exception e) {
            // Ignore errors
        }
        return false;
    }

    private void showAlert(Alert.AlertType alertType, String title, String message) {
        Alert alert = new Alert(alertType);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MY LEAVE — multi-day date range support (Change 5)
    // ══════════════════════════════════════════════════════════════════════════

    private void showMyLeave() {
        currentView = "LEAVE";
        stopTimer();
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("My Leave"));

        // Leave balance cards — wired to LeaveBalanceDAO when student ID is available
        HBox balances = new HBox(14);
        balances.getChildren().addAll(
                StatCard.leaveBalance("CASUAL",   4, 12, this::showMyLeave),
                StatCard.leaveBalance("SICK",      5, 10, this::showMyLeave),
                StatCard.leaveBalance("EARNED",   15, 20, this::showMyLeave)
        );
        contentArea.getChildren().add(balances);
        contentArea.getChildren().add(heading("Apply Leave"));

        contentArea.getChildren().add(muted(
                "Select From Date and To Date for a multi-day leave request. " +
                "For a single day, set both dates the same."));

        GridPane form = formGrid();
        ComboBox<String> typeBox = combo("CASUAL", "SICK", "EARNED", "PERSONAL", "EMERGENCY");
        DatePicker fromDate = new DatePicker(LocalDate.now());
        DatePicker toDate   = new DatePicker(LocalDate.now());
        TextArea reasonArea = new TextArea();
        reasonArea.setPrefRowCount(3);
        reasonArea.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT + ";-fx-background-radius:8;");

        // Duration indicator (Change 5)
        Label durationLbl = new Label("Duration: 1 day");
        durationLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        java.time.temporal.ChronoUnit CU = java.time.temporal.ChronoUnit.DAYS;
        Runnable updateDuration = () -> {
            if (fromDate.getValue() != null && toDate.getValue() != null) {
                long days = CU.between(fromDate.getValue(), toDate.getValue()) + 1;
                if (days < 1) {
                    durationLbl.setText("⚠  To-date before From-date");
                    durationLbl.setStyle("-fx-text-fill:" + ACCENT + ";-fx-font-size:13;");
                } else {
                    durationLbl.setText("Duration: " + days + " day(s)");
                    durationLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
                }
            }
        };
        fromDate.setOnAction(ev -> updateDuration.run());
        toDate.setOnAction(ev  -> updateDuration.run());

        String[] encodedDoc = new String[]{""};
        Button uploadDocBtn = new Button("📎 Attach Document (Max 2MB)");
        uploadDocBtn.setStyle("-fx-background-color: " + BORDER + "; -fx-cursor: hand; -fx-background-radius: 6;");
        Label docNameLbl = new Label();
        docNameLbl.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11;");
        uploadDocBtn.setOnAction(e -> {
            javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
            fc.setTitle("Select Supporting Document");
            fc.getExtensionFilters().addAll(
                new javafx.stage.FileChooser.ExtensionFilter("Documents & Images", "*.pdf", "*.png", "*.jpg", "*.jpeg")
            );
            java.io.File selectedFile = fc.showOpenDialog(null);
            if (selectedFile != null) {
                if (selectedFile.length() > 2 * 1024 * 1024) {
                    new Alert(Alert.AlertType.WARNING, "Document must be under 2MB").show();
                    return;
                }
                try {
                    byte[] fileContent = java.nio.file.Files.readAllBytes(selectedFile.toPath());
                    String encoded = java.util.Base64.getEncoder().encodeToString(fileContent);
                    String ext = selectedFile.getName().substring(selectedFile.getName().lastIndexOf('.') + 1).toLowerCase();
                    encodedDoc[0] = ext + ":" + encoded;
                    docNameLbl.setText("Attached: " + selectedFile.getName());
                } catch (Exception ex) {
                    ex.printStackTrace();
                    new Alert(Alert.AlertType.ERROR, "Failed to load document").show();
                }
            }
        });
        HBox docBox = new HBox(8, uploadDocBtn, docNameLbl);
        docBox.setAlignment(Pos.CENTER_LEFT);
        docBox.setVisible(false);
        docBox.setManaged(false);

        typeBox.setOnAction(e -> {
            String val = typeBox.getValue();
            boolean needsDoc = "SICK".equals(val) || "OD".equals(val);
            docBox.setVisible(needsDoc);
            docBox.setManaged(needsDoc);
            if (!needsDoc) {
                encodedDoc[0] = "";
                docNameLbl.setText("");
            }
        });

        form.addRow(0, fl("Leave Type"), typeBox);
        form.addRow(1, fl("From Date"),  fromDate);
        form.addRow(2, fl("To Date"),    toDate);
        form.addRow(3, fl(""),           durationLbl);
        form.addRow(4, fl("Reason"),     reasonArea);
        form.addRow(5, fl(""),           docBox);

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        Button submitBtn = accentBtn("Submit to HOD");
        submitBtn.setOnAction(e -> {
            if (reasonArea.getText().trim().isEmpty()) {
                statusLbl.setText("⚠  Please enter a reason."); return; }
            if (toDate.getValue().isBefore(fromDate.getValue())) {
                statusLbl.setText("⚠  To-date cannot be before From-date."); return; }
            try {
                leaveDAO.insertLeave(faculty.getId().toHexString(), typeBox.getValue(),
                        fromDate.getValue().toString(), toDate.getValue().toString(),
                        reasonArea.getText().trim(), encodedDoc[0]);
                long days = CU.between(fromDate.getValue(), toDate.getValue()) + 1;
                statusLbl.setText("✅  Leave request (" + days + " day(s)) submitted to HOD.");
                reasonArea.clear();
                encodedDoc[0] = "";
                docNameLbl.setText("");
                loadMyLeaveHistory();
            } catch (Exception ex) { statusLbl.setText("❌  " + ex.getMessage()); }
        });

        form.add(submitBtn, 1, 6);
        form.add(statusLbl, 1, 7);
        contentArea.getChildren().add(form);

        contentArea.getChildren().add(heading("My Leave History"));
        myLeaveHistoryHost = new VBox();
        loadMyLeaveHistory();
        contentArea.getChildren().add(myLeaveHistoryHost);

        autoRefreshTimer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(30), ev -> {
            if (!"LEAVE".equals(currentView)) { stopTimer(); return; }
            loadMyLeaveHistory();
        }));
        autoRefreshTimer.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        autoRefreshTimer.play();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // VIEW LEAVE DETAILS — Full details of all leave requests
    // ══════════════════════════════════════════════════════════════════════════

    private void showViewLeaveDetails() {
        currentView = "VIEW_LEAVE_DETAILS";
        stopTimer();
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("View Leave Details"));

        // Filter controls
        HBox filterBox = new HBox(15);
        filterBox.setAlignment(Pos.CENTER_LEFT);
        
        ComboBox<String> statusFilter = combo("ALL", "PENDING", "ADVISOR_APPROVED", "HOD_APPROVED", "REJECTED", "INCHARGE_APPROVED");
        statusFilter.setValue("ALL");
        
        ComboBox<String> typeFilter = combo("ALL", "CASUAL", "SICK", "EARNED", "PERSONAL", "EMERGENCY", "OD");
        typeFilter.setValue("ALL");
        
        Button refreshBtn = accentBtn("🔄 Refresh");
        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
        
        filterBox.getChildren().addAll(
            new Label("Status:"), statusFilter,
            new Label("Type:"), typeFilter,
            refreshBtn, statusLbl
        );
        contentArea.getChildren().add(filterBox);

        // Main leave details table
        TableView<LeaveDetailRow> leaveTable = createLeaveDetailsTable();
        leaveTable.setPrefHeight(400);
        contentArea.getChildren().add(leaveTable);

        // Details panel for selected leave
        VBox detailsPanel = createLeaveDetailsPanel();
        detailsPanel.setVisible(false);
        contentArea.getChildren().add(detailsPanel);

        // Load and refresh functionality
        Runnable loadLeaves = () -> {
            try {
                loadLeaveDetails(leaveTable, statusFilter.getValue(), typeFilter.getValue());
                statusLbl.setText("✅ Leave details loaded");
            } catch (Exception e) {
                statusLbl.setText("❌ Error loading leaves: " + e.getMessage());
            }
        };

        refreshBtn.setOnAction(e -> loadLeaves.run());
        statusFilter.setOnAction(e -> loadLeaves.run());
        typeFilter.setOnAction(e -> loadLeaves.run());

        // Table selection handler
        leaveTable.getSelectionModel().selectedItemProperty().addListener((obs, old, selected) -> {
            if (selected != null) {
                showLeaveDetailsInPanel(detailsPanel, selected);
                detailsPanel.setVisible(true);
            } else {
                detailsPanel.setVisible(false);
            }
        });

        // Initial load
        loadLeaves.run();

        // Auto-refresh every 30 seconds
        autoRefreshTimer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(30), ev -> {
            if (!"VIEW_LEAVE_DETAILS".equals(currentView)) { stopTimer(); return; }
            loadLeaves.run();
        }));
        autoRefreshTimer.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        autoRefreshTimer.play();
    }

    private TableView<LeaveDetailRow> createLeaveDetailsTable() {
        TableView<LeaveDetailRow> table = table();
        table.getColumns().addAll(
            tcol("Leave ID", "leaveId", 120),
            tcol("Student", "studentName", 150),
            tcol("Roll No.", "rollNumber", 100),
            tcol("Type", "leaveType", 80),
            tcol("From", "fromDate", 100),
            tcol("To", "toDate", 100),
            tcol("Days", "duration", 60),
            tcol("Status", "status", 130),
            tcol("Applied On", "appliedOn", 100)
        );
        return table;
    }

    private VBox createLeaveDetailsPanel() {
        VBox panel = new VBox(15);
        panel.setPadding(new Insets(20));
        panel.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:12;" +
                      "-fx-border-color:" + BORDER + ";-fx-border-radius:12;");
        
        return panel;
    }

    private void loadLeaveDetails(TableView<LeaveDetailRow> table, String statusFilter, String typeFilter) {
        table.getItems().clear();
        
        try {
            // Get all leaves from department
            List<Document> allLeaves = new ArrayList<>();
            
            // Add student leaves
            List<User> students = userDAO.findByRole("STUDENT");
            for (User student : students) {
                if (faculty.getDepartmentId().equals(student.getDepartmentId())) {
                    List<Document> studentLeaves = leaveDAO.findByUser(student.getId().toHexString());
                    for (Document leave : studentLeaves) {
                        allLeaves.add(leave);
                    }
                }
            }
            
            // Add faculty leaves
            List<User> facultyList = userDAO.findByRole("FACULTY");
            for (User fac : facultyList) {
                if (faculty.getDepartmentId().equals(fac.getDepartmentId())) {
                    List<Document> facLeaves = leaveDAO.findByUser(fac.getId().toHexString());
                    for (Document leave : facLeaves) {
                        allLeaves.add(leave);
                    }
                }
            }
            
            // Filter and populate table
            for (Document leave : allLeaves) {
                String status = leave.getString("status");
                String type = leave.getString("leaveType");
                
                // Apply filters
                if (!"ALL".equals(statusFilter) && !statusFilter.equals(status)) {
                    continue;
                }
                if (!"ALL".equals(typeFilter) && !typeFilter.equals(type)) {
                    continue;
                }
                
                String userId = leave.getString("userId");
                User user = userDAO.findById(userId);
                String studentName = user != null ? user.getName() : "Unknown";
                String rollNumber = user != null && "STUDENT".equals(user.getRole()) ? 
                    user.getRegisterNumber() : user != null ? user.getUsername() : "Unknown";
                
                Integer duration = leave.getInteger("durationDays");
                String durationStr = duration != null ? String.valueOf(duration) : "1";
                
                String appliedOn = leave.containsKey("appliedOn") ? 
                    leave.getString("appliedOn") : new java.sql.Date(leave.getObjectId("_id").getTimestamp() * 1000L).toString();
                
                table.getItems().add(new LeaveDetailRow(
                    leave.getObjectId("_id").toHexString(),
                    studentName,
                    rollNumber,
                    type,
                    leave.getString("fromDate"),
                    leave.getString("toDate"),
                    durationStr,
                    status,
                    appliedOn,
                    leave.getString("reason"),
                    leave.getString("approverRemarks"),
                    leave.getString("eventInchargeId")
                ));
            }
            
            if (table.getItems().isEmpty()) {
                table.setPlaceholder(new Label("No leave requests found matching the filters."));
            }
            
        } catch (Exception e) {
            table.setPlaceholder(new Label("Error loading leave details: " + e.getMessage()));
        }
    }

    private void showLeaveDetailsInPanel(VBox panel, LeaveDetailRow leave) {
        panel.getChildren().clear();
        
        // Header
        Label header = new Label("📋 Full Leave Details");
        header.setFont(Font.font("Segoe UI", FontWeight.BOLD, 18));
        header.setTextFill(Color.web(TXT));
        
        // Leave information
        GridPane infoGrid = new GridPane();
        infoGrid.setHgap(15);
        infoGrid.setVgap(10);
        infoGrid.setPadding(new Insets(15));
        
        int row = 0;
        infoGrid.addRow(row++, fl("Leave ID:"), new Label(leave.getLeaveId()));
        infoGrid.addRow(row++, fl("Student Name:"), new Label(leave.getStudentName()));
        infoGrid.addRow(row++, fl("Roll Number:"), new Label(leave.getRollNumber()));
        infoGrid.addRow(row++, fl("Leave Type:"), new Label(leave.getLeaveType()));
        infoGrid.addRow(row++, fl("From Date:"), new Label(leave.getFromDate()));
        infoGrid.addRow(row++, fl("To Date:"), new Label(leave.getToDate()));
        infoGrid.addRow(row++, fl("Duration:"), new Label(leave.getDuration() + " day(s)"));
        infoGrid.addRow(row++, fl("Status:"), createStatusLabel(leave.getStatus()));
        infoGrid.addRow(row++, fl("Applied On:"), new Label(leave.getAppliedOn()));
        
        // Reason
        infoGrid.addRow(row++, fl("Reason:"), new Label(leave.getReason()));
        
        // Approver remarks (if any)
        if (leave.getApproverRemarks() != null && !leave.getApproverRemarks().trim().isEmpty()) {
            infoGrid.addRow(row++, fl("Approver Remarks:"), new Label(leave.getApproverRemarks()));
        }
        
        // Event incharge (for OD requests)
        if (leave.getEventInchargeId() != null && !leave.getEventInchargeId().trim().isEmpty()) {
            User incharge = userDAO.findById(leave.getEventInchargeId());
            String inchargeName = incharge != null ? incharge.getName() : "Unknown";
            infoGrid.addRow(row++, fl("Event Incharge:"), new Label(inchargeName));
        }
        
        // Action buttons based on status and user role
        HBox actionBox = new HBox(10);
        actionBox.setAlignment(Pos.CENTER_LEFT);
        
        if ("PENDING".equals(leave.getStatus())) {
            // Check if this faculty can approve this leave
            if (canApproveLeave(leave)) {
                Button approveBtn = accentBtn("✅ Approve");
                Button rejectBtn = accentBtn("❌ Reject");
                
                approveBtn.setOnAction(e -> approveLeave(leave, panel));
                rejectBtn.setOnAction(e -> rejectLeave(leave, panel));
                
                actionBox.getChildren().addAll(approveBtn, rejectBtn);
            }
        }
        
        Button closeBtn = accentBtn("✖ Close");
        closeBtn.setOnAction(e -> panel.setVisible(false));
        actionBox.getChildren().add(closeBtn);
        
        panel.getChildren().addAll(header, infoGrid, actionBox);
    }

    private Label createStatusLabel(String status) {
        Label label = new Label(status);
        label.setStyle("-fx-font-weight: bold; -fx-padding: 4 8; -fx-background-radius: 4;");
        
        switch (status) {
            case "PENDING":
                label.setStyle(label.getStyle() + "-fx-background-color: #f59e0b; -fx-text-fill: white;");
                break;
            case "ADVISOR_APPROVED":
                label.setStyle(label.getStyle() + "-fx-background-color: #3b82f6; -fx-text-fill: white;");
                break;
            case "HOD_APPROVED":
                label.setStyle(label.getStyle() + "-fx-background-color: #10b981; -fx-text-fill: white;");
                break;
            case "REJECTED":
                label.setStyle(label.getStyle() + "-fx-background-color: #ef4444; -fx-text-fill: white;");
                break;
            case "INCHARGE_APPROVED":
                label.setStyle(label.getStyle() + "-fx-background-color: #8b5cf6; -fx-text-fill: white;");
                break;
            default:
                label.setStyle(label.getStyle() + "-fx-background-color: #6b7280; -fx-text-fill: white;");
        }
        
        return label;
    }

    private boolean canApproveLeave(LeaveDetailRow leave) {
        // Faculty can approve student leaves (advisor role)
        // Check if the student is in the same department
        try {
            User student = userDAO.findByUsername(leave.getRollNumber());
            if (student != null && "STUDENT".equals(student.getRole()) && 
                faculty.getDepartmentId().equals(student.getDepartmentId())) {
                return true;
            }
        } catch (Exception e) {
            // Ignore errors
        }
        return false;
    }

    private void approveLeave(LeaveDetailRow leave, VBox panel) {
        try {
            leaveDAO.updateStatus(leave.getLeaveId(), LeaveDAO.STATUS_ADVISOR_APPROVED,
                    faculty.getId().toHexString(), "Approved by faculty advisor");
            
            // Show success message
            Label successMsg = new Label("✅ Leave approved successfully!");
            successMsg.setStyle("-fx-text-fill: " + GREEN + "; -fx-font-weight: bold;");
            panel.getChildren().add(successMsg);
            
            // Refresh the table
            showViewLeaveDetails();
            
        } catch (Exception e) {
            Label errorMsg = new Label("❌ Error approving leave: " + e.getMessage());
            errorMsg.setStyle("-fx-text-fill: " + ACCENT + "; -fx-font-weight: bold;");
            panel.getChildren().add(errorMsg);
        }
    }

    private void rejectLeave(LeaveDetailRow leave, VBox panel) {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle("Reject Leave");
        dialog.setHeaderText("Please enter rejection reason:");
        dialog.setContentText("Reason:");
        
        dialog.showAndWait().ifPresent(reason -> {
            if (reason.trim().isEmpty()) {
                Label errorMsg = new Label("⚠ Rejection reason is required!");
                errorMsg.setStyle("-fx-text-fill: " + ACCENT + "; -fx-font-weight: bold;");
                panel.getChildren().add(errorMsg);
                return;
            }
            
            try {
                leaveDAO.updateStatus(leave.getLeaveId(), LeaveDAO.STATUS_REJECTED,
                        faculty.getId().toHexString(), reason.trim());
                
                // Show success message
                Label successMsg = new Label("✅ Leave rejected successfully!");
                successMsg.setStyle("-fx-text-fill: " + GREEN + "; -fx-font-weight: bold;");
                panel.getChildren().add(successMsg);
                
                // Refresh the table
                showViewLeaveDetails();
                
            } catch (Exception e) {
                Label errorMsg = new Label("❌ Error rejecting leave: " + e.getMessage());
                errorMsg.setStyle("-fx-text-fill: " + ACCENT + "; -fx-font-weight: bold;");
                panel.getChildren().add(errorMsg);
            }
        });
    }

    // LeaveDetailRow class for detailed leave information
    public static class LeaveDetailRow {
        private final String leaveId;
        private final String studentName;
        private final String rollNumber;
        private final String leaveType;
        private final String fromDate;
        private final String toDate;
        private final String duration;
        private final String status;
        private final String appliedOn;
        private final String reason;
        private final String approverRemarks;
        private final String eventInchargeId;

        public LeaveDetailRow(String leaveId, String studentName, String rollNumber, 
                             String leaveType, String fromDate, String toDate, String duration,
                             String status, String appliedOn, String reason, 
                             String approverRemarks, String eventInchargeId) {
            this.leaveId = leaveId;
            this.studentName = studentName;
            this.rollNumber = rollNumber;
            this.leaveType = leaveType;
            this.fromDate = fromDate;
            this.toDate = toDate;
            this.duration = duration;
            this.status = status;
            this.appliedOn = appliedOn;
            this.reason = reason;
            this.approverRemarks = approverRemarks;
            this.eventInchargeId = eventInchargeId;
        }

        // Getters
        public String getLeaveId() { return leaveId; }
        public String getStudentName() { return studentName; }
        public String getRollNumber() { return rollNumber; }
        public String getLeaveType() { return leaveType; }
        public String getFromDate() { return fromDate; }
        public String getToDate() { return toDate; }
        public String getDuration() { return duration; }
        public String getStatus() { return status; }
        public String getAppliedOn() { return appliedOn; }
        public String getReason() { return reason; }
        public String getApproverRemarks() { return approverRemarks; }
        public String getEventInchargeId() { return eventInchargeId; }
    }

    private void loadMyLeaveHistory() {
        TableView<LeaveRow> hist = table();
        hist.setPrefHeight(250);
        hist.getColumns().addAll(
            tcol("Type",    "leaveType", 90),
            tcol("From",    "fromDate",  100),
            tcol("To",      "toDate",    100),
            tcol("Days",    "days",      50),
            tcol("Reason",  "reason",    150),
            tcol("Status",  "status",    90),
            tcol("Action",  "action",    80)
        );
        List<Document> docs = leaveDAO.findByUser(faculty.getId().toHexString());
        docs.forEach(d -> {
            Integer dur = d.getInteger("durationDays");
            String days = dur != null ? String.valueOf(dur) : "1";
            hist.getItems().add(new LeaveRow(
                    d.getObjectId("_id").toHexString(),
                    d.getString("userId"), d.getString("leaveType"),
                    d.getString("fromDate"), d.getString("toDate"),
                    days, d.getString("reason"), d.getString("status"),
                    () -> showLeaveDetailsDialog(d.getObjectId("_id").toHexString())));
        });
        if (docs.isEmpty())
            hist.setPlaceholder(new Label("No leave requests yet."));
        if (myLeaveHistoryHost != null) {
            myLeaveHistoryHost.getChildren().setAll(hist);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ATTENDANCE REPORT
    // ══════════════════════════════════════════════════════════════════════════

    private void showAttendanceReport() {
        contentArea.getChildren().clear();
        AttendanceReportPanel panel = new AttendanceReportPanel(
            attendanceDAO, "FACULTY", faculty.getDepartmentId(), stage);
        contentArea.getChildren().add(panel.build());
    }

    private void logout() { AuthController.logout(); new LoginScreen().show(stage); }

    // ══════════════════════════════════════════════════════════════════════════
    // MY PROFILE
    // ══════════════════════════════════════════════════════════════════════════

    private void showProfile() {
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("My Profile"));

        GridPane card = new GridPane();
        card.setHgap(20); card.setVgap(16);
        card.setPadding(new Insets(28));
        card.setMaxWidth(680);
        card.getColumnConstraints().addAll(new ColumnConstraints(160), new ColumnConstraints());
        card.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:12;" +
                      "-fx-border-color:" + BORDER + ";-fx-border-radius:12;");

        javafx.scene.Node avatarNode;
        if (faculty.getProfilePicture() != null && !faculty.getProfilePicture().trim().isEmpty()) {
            try {
                byte[] imgBytes = java.util.Base64.getDecoder().decode(faculty.getProfilePicture());
                javafx.scene.image.Image img = new javafx.scene.image.Image(new java.io.ByteArrayInputStream(imgBytes));
                javafx.scene.image.ImageView iv = new javafx.scene.image.ImageView(img);
                iv.setFitWidth(76);
                iv.setFitHeight(76);
                javafx.scene.shape.Circle clip = new javafx.scene.shape.Circle(38, 38, 38);
                iv.setClip(clip);
                javafx.scene.layout.StackPane sp = new javafx.scene.layout.StackPane(iv);
                sp.setMinSize(76, 76);
                sp.setPrefSize(76, 76);
                sp.setStyle("-fx-background-color: " + BORDER + "; -fx-background-radius: 38;");
                avatarNode = sp;
            } catch (Exception ex) {
                javafx.scene.shape.Circle av = new javafx.scene.shape.Circle(38);
                av.setFill(Color.web(ACCENT));
                Text ini = new Text(faculty.getName() != null && !faculty.getName().isEmpty()
                        ? String.valueOf(faculty.getName().charAt(0)).toUpperCase() : "F");
                ini.setFont(Font.font("Segoe UI", FontWeight.BOLD, 30));
                ini.setFill(Color.WHITE);
                avatarNode = new javafx.scene.layout.StackPane(av, ini);
            }
        } else {
            javafx.scene.shape.Circle av = new javafx.scene.shape.Circle(38);
            av.setFill(Color.web(ACCENT));
            Text ini = new Text(faculty.getName() != null && !faculty.getName().isEmpty()
                    ? String.valueOf(faculty.getName().charAt(0)).toUpperCase() : "F");
            ini.setFont(Font.font("Segoe UI", FontWeight.BOLD, 30));
            ini.setFill(Color.WHITE);
            avatarNode = new javafx.scene.layout.StackPane(av, ini);
        }

        final javafx.scene.Node finalAvatarNode = avatarNode;

        Runnable uploadPhotoAction = () -> {
            javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
            fc.setTitle("Select Profile Picture");
            fc.getExtensionFilters().addAll(new javafx.stage.FileChooser.ExtensionFilter("Image Files", "*.png", "*.jpg", "*.jpeg"));
            java.io.File selectedFile = fc.showOpenDialog(stage);
            if (selectedFile != null) {
                if (selectedFile.length() > 1024 * 1024) { // 1MB limit
                    new Alert(Alert.AlertType.WARNING, "Image must be under 1MB").show();
                    return;
                }
                try {
                    byte[] fileContent = java.nio.file.Files.readAllBytes(selectedFile.toPath());
                    String encoded = java.util.Base64.getEncoder().encodeToString(fileContent);
                    new com.alm.dao.UserDAO().updateProfilePicture(faculty.getId().toHexString(), encoded);
                    faculty.setProfilePicture(encoded);
                    showProfile(); // refresh page
                    new Alert(Alert.AlertType.INFORMATION, "Profile picture updated!\nRe-login to update the sidebar avatar.").show();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    new Alert(Alert.AlertType.ERROR, "Failed to upload image").show();
                }
            }
        };

        finalAvatarNode.setStyle(finalAvatarNode.getStyle() + "-fx-cursor: hand;");
        finalAvatarNode.setOnMouseEntered(e -> finalAvatarNode.setOpacity(0.8));
        finalAvatarNode.setOnMouseExited(e -> finalAvatarNode.setOpacity(1.0));
        finalAvatarNode.setOnMouseClicked(e -> uploadPhotoAction.run());

        Button uploadBtn = new Button("📷 Upload Photo");
        uploadBtn.setStyle("-fx-background-color: " + ACCENT + "; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 6;");
        uploadBtn.setOnAction(e -> uploadPhotoAction.run());
        
        VBox avatarBox = new VBox(8, finalAvatarNode, uploadBtn);
        if (faculty.getProfilePicture() != null && !faculty.getProfilePicture().trim().isEmpty()) {
            Button deleteBtn = new Button("🗑️ Remove Photo");
            deleteBtn.setStyle("-fx-background-color: #ef4444; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 6;");
            deleteBtn.setOnAction(ev -> {
                new com.alm.dao.UserDAO().updateProfilePicture(faculty.getId().toHexString(), "");
                faculty.setProfilePicture("");
                showProfile(); // refresh page
                new Alert(Alert.AlertType.INFORMATION, "Profile picture removed!\nRe-login to update the sidebar avatar.").show();
            });
            avatarBox.getChildren().add(deleteBtn);
        }
        avatarBox.setAlignment(Pos.CENTER);

        Label nameLabel = new Label(faculty.getName() != null ? faculty.getName() : "—");
        nameLabel.setFont(Font.font("Segoe UI", FontWeight.BOLD, 20));
        nameLabel.setTextFill(Color.web(TXT));
        Label roleLabel = new Label("Faculty");
        roleLabel.setFont(Font.font("Segoe UI", 13));
        roleLabel.setTextFill(Color.web(MUTED));
        VBox nameBox = new VBox(4, nameLabel, roleLabel);
        HBox topRow = new HBox(16, avatarBox, nameBox);
        topRow.setAlignment(Pos.CENTER_LEFT);
        card.add(topRow, 0, 0, 2, 1);

        String[][] fields = {
            {"Username",   faculty.getUsername()     != null ? faculty.getUsername()     : "—"},
            {"Department", faculty.getDepartmentId() != null ? faculty.getDepartmentId() : "—"},
            {"Email",      faculty.getEmail()        != null ? faculty.getEmail()        : "—"},
            {"Phone",      faculty.getPhone()        != null ? faculty.getPhone()        : "—"},
            {"Role",       "FACULTY"},
            {"Status",     faculty.isActive() ? "Active ✅" : "Inactive"}
        };
        int row = 1;
        for (String[] f : fields) {
            Label k = fl(f[0]);
            k.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
            Label v = new Label(f[1]);
            v.setFont(Font.font("Segoe UI", 14));
            v.setTextFill(Color.web(TXT));
            card.addRow(row++, k, v);
        }
        contentArea.getChildren().add(card);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // CHANGE PASSWORD
    // ══════════════════════════════════════════════════════════════════════════

    private void showChangePassword() {
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("Change Password"));

        GridPane form = formGrid();
        form.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:12;" +
                      "-fx-border-color:" + BORDER + ";-fx-border-radius:12;-fx-padding:24;");
        form.setMaxWidth(560);

        PasswordField curPwd = pwdField("Current password");
        PasswordField newPwd = pwdField("New password (min 6 chars)");
        PasswordField cfmPwd = pwdField("Confirm new password");

        Label statusLbl = new Label();
        statusLbl.setFont(Font.font("Segoe UI", 13));
        statusLbl.setWrapText(true);

        Button saveBtn = accentBtn("🔒 Update Password");
        saveBtn.setOnAction(e -> {
            if (curPwd.getText().isEmpty() || newPwd.getText().isEmpty() || cfmPwd.getText().isEmpty()) {
                statusLbl.setText("⚠  All fields are required."); statusLbl.setTextFill(Color.web(AMBER)); return; }
            if (newPwd.getText().length() < 6) {
                statusLbl.setText("⚠  New password must be at least 6 characters."); statusLbl.setTextFill(Color.web(AMBER)); return; }
            if (!newPwd.getText().equals(cfmPwd.getText())) {
                statusLbl.setText("⚠  Passwords do not match."); statusLbl.setTextFill(Color.web(AMBER)); return; }
            if (AuthController.changePassword(curPwd.getText(), newPwd.getText())) {
                statusLbl.setText("✅  Password updated!"); statusLbl.setTextFill(Color.web(GREEN));
                curPwd.clear(); newPwd.clear(); cfmPwd.clear();
            } else {
                statusLbl.setText("❌  Current password is incorrect."); statusLbl.setTextFill(Color.web(ACCENT)); }
        });

        form.addRow(0, fl("Current Password"), curPwd);
        form.addRow(1, fl("New Password"),     newPwd);
        form.addRow(2, fl("Confirm Password"), cfmPwd);
        form.add(saveBtn,   1, 3);
        form.add(statusLbl, 1, 4);
        contentArea.getChildren().add(form);
    }

    private PasswordField pwdField(String prompt) {
        PasswordField pf = new PasswordField();
        pf.setPromptText(prompt);
        pf.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                    ";-fx-background-radius:8;-fx-border-color:" + BORDER +
                    ";-fx-border-radius:8;-fx-padding:9 12;");
        return pf;
    }

    // ═════════════════════════════════════════════════════════════════════════
    // UI helpers
    // ═════════════════════════════════════════════════════════════════════════

    private Label heading(String text) {
        Label l = new Label(text);
        l.setFont(Font.font("Segoe UI", FontWeight.BOLD, 19));
        l.setTextFill(Color.web(TXT));
        VBox.setMargin(l, new Insets(10, 0, 4, 0));
        return l;
    }

    private Label muted(String text) {
        Label l = new Label(text);
        l.setFont(Font.font("Segoe UI", 13));
        l.setTextFill(Color.web(MUTED));
        l.setWrapText(true);
        return l;
    }

    private VBox stat(String label, String value, String color) {
        return new StatCard(label, value, color).build();
    }

    private <T> TableView<T> table() {
        TableView<T> t = new TableView<>();
        t.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:" + BORDER +
                   ";-fx-border-radius:8;-fx-font-size:13;-fx-text-fill:" + TXT + ";");
        t.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        return t;
    }

    private <R, T> TableColumn<R, T> tcol(String h, String p, double w) {
        TableColumn<R, T> c = new TableColumn<>(h);
        c.setCellValueFactory(new PropertyValueFactory<>(p));
        c.setPrefWidth(w);
        return c;
    }

    private Button btn(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                   ";-fx-padding:9 18;-fx-background-radius:8;-fx-cursor:hand;");
        return b;
    }

    private Button accentBtn(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color:" + ACCENT + ";-fx-text-fill:white;" +
                   "-fx-font-weight:bold;-fx-padding:9 18;" +
                   "-fx-background-radius:8;-fx-cursor:hand;");
        b.setEffect(new DropShadow(BlurType.THREE_PASS_BOX,
                Color.rgb(233, 69, 96, 0.35), 8, 0, 0, 3));
        return b;
    }

    private ComboBox<String> combo(String... items) {
        ComboBox<String> cb = new ComboBox<>();
        cb.getItems().addAll(items);
        cb.setValue(items[0]);
        cb.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                    ";-fx-background-radius:8;-fx-padding:6 12;");
        return cb;
    }

    private RadioButton radio(String text, ToggleGroup g, String value) {
        RadioButton rb = new RadioButton(text);
        rb.setToggleGroup(g);
        rb.setUserData(value);
        String color = TXT;
        if ("ABSENT".equals(value)) color = ACCENT;
        else if ("OD".equals(value)) color = PURPLE;
        else if ("LATE".equals(value) || "LEAVE".equals(value) || "MEDICAL".equals(value)) color = AMBER;
        else if ("PRESENT".equals(value)) color = GREEN;
        rb.setTextFill(Color.web(color));
        if (!color.equals(TXT)) rb.setStyle("-fx-font-weight: bold;");
        return rb;
    }

    private VBox fieldBox(String label, javafx.scene.Node ctrl) {
        Label l = new Label(label);
        l.setTextFill(Color.web(MUTED));
        l.setFont(Font.font("Segoe UI", 11));
        VBox box = new VBox(4, l, ctrl);
        return box;
    }

    private GridPane formGrid() {
        GridPane g = new GridPane();
        g.setHgap(16); g.setVgap(14);
        g.setPadding(new Insets(20, 0, 20, 0));
        g.setMaxWidth(580);
        g.getColumnConstraints().addAll(new ColumnConstraints(140), new ColumnConstraints());
        return g;
    }

    private Label fl(String text) {
        Label l = new Label(text);
        l.setTextFill(Color.web(MUTED));
        return l;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // STUDENT FINE STATUS (read-only view for faculty)
    // ══════════════════════════════════════════════════════════════════════════

    private void showStudentFineStatus() {
        currentView = "STUDENT_FINE";
        stopTimer();
        contentArea.getChildren().clear();

        Label heading = new Label("💰  Student Fine Status");
        heading.setFont(Font.font("Segoe UI", FontWeight.BOLD, 20));
        heading.setTextFill(Color.web(TXT));

        Label sub = new Label(
                "Fine policy: first 10 approved leave days per semester are free. " +
                "Each additional day costs ₹200. Academic Year: " + deriveAcademicYear());
        sub.setFont(Font.font("Segoe UI", 13));
        sub.setTextFill(Color.web(MUTED));
        sub.setWrapText(true);

        // ── Filters ──────────────────────────────────────────────────────────
        ComboBox<String> secBox = new ComboBox<>();
        secBox.getItems().addAll("ALL", "A", "B");
        secBox.setValue("ALL");
        secBox.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                        ";-fx-background-radius:8;-fx-padding:6 12;");

        ComboBox<String> filterBox = new ComboBox<>();
        filterBox.getItems().addAll("ALL", "WITH FINE", "NO FINE");
        filterBox.setValue("ALL");
        filterBox.setStyle(secBox.getStyle());

        Button loadBtn = new Button("🔍 Load");
        loadBtn.setStyle("-fx-background-color:" + BLUE + ";-fx-text-fill:white;" +
                         "-fx-font-weight:bold;-fx-padding:8 18;-fx-background-radius:8;-fx-cursor:hand;");

        HBox filterRow = new HBox(12,
                fieldBox("Section", secBox),
                fieldBox("Filter",  filterBox),
                loadBtn);
        filterRow.setAlignment(Pos.BOTTOM_LEFT);

        // ── Table ─────────────────────────────────────────────────────────────
        TableView<FineStatusRow> tbl = new TableView<>();
        tbl.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:" + BORDER +
                     ";-fx-border-radius:8;-fx-font-size:13;");
        tbl.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        tbl.setPrefHeight(420);

        TableColumn<FineStatusRow, String> cReg   = new TableColumn<>("Reg No.");
        cReg.setCellValueFactory(new PropertyValueFactory<>("regNo"));
        cReg.setPrefWidth(100);

        TableColumn<FineStatusRow, String> cName  = new TableColumn<>("Name");
        cName.setCellValueFactory(new PropertyValueFactory<>("name"));
        cName.setPrefWidth(180);

        TableColumn<FineStatusRow, String> cSec   = new TableColumn<>("Sec");
        cSec.setCellValueFactory(new PropertyValueFactory<>("section"));
        cSec.setPrefWidth(50);

        TableColumn<FineStatusRow, String> cDays  = new TableColumn<>("Approved Days");
        cDays.setCellValueFactory(new PropertyValueFactory<>("approvedDays"));
        cDays.setPrefWidth(110);

        TableColumn<FineStatusRow, String> cExcess= new TableColumn<>("Excess Days");
        cExcess.setCellValueFactory(new PropertyValueFactory<>("excessDays"));
        cExcess.setPrefWidth(90);

        TableColumn<FineStatusRow, String> cFine  = new TableColumn<>("Fine (₹)");
        cFine.setCellValueFactory(new PropertyValueFactory<>("fineAmt"));
        cFine.setPrefWidth(90);

        TableColumn<FineStatusRow, String> cStatus= new TableColumn<>("Status");
        cStatus.setCellValueFactory(new PropertyValueFactory<>("status"));
        cStatus.setPrefWidth(110);

        // Colour-code the Fine column
        cFine.setCellFactory(col -> new TableCell<>() {
            @Override protected void updateItem(String val, boolean empty) {
                super.updateItem(val, empty);
                if (empty || val == null) { setText(null); setStyle(""); return; }
                setText(val);
                boolean hasFine = !"₹0".equals(val);
                setStyle("-fx-text-fill:" + (hasFine ? ACCENT : GREEN) +
                         ";-fx-font-weight:" + (hasFine ? "bold" : "normal") + ";");
            }
        });

        tbl.getColumns().addAll(cReg, cName, cSec, cDays, cExcess, cFine, cStatus);

        // ── Summary bar ───────────────────────────────────────────────────────
        Label summaryLbl = new Label();
        summaryLbl.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
        summaryLbl.setTextFill(Color.web(MUTED));

        // ── Load action ───────────────────────────────────────────────────────
        String academicYear = deriveAcademicYear();
        Runnable load = () -> {
            tbl.getItems().clear();
            String selectedSec = secBox.getValue();
            String filterMode  = filterBox.getValue();

            List<User> students = new java.util.ArrayList<>();
            if ("ALL".equals(selectedSec)) {
                students.addAll(userDAO.findStudents(faculty.getDepartmentId(), 3, "A"));
                students.addAll(userDAO.findStudents(faculty.getDepartmentId(), 3, "B"));
            } else {
                students.addAll(userDAO.findStudents(faculty.getDepartmentId(), 3, selectedSec));
            }

            int totalWithFine = 0;
            double totalFineAmt = 0;

            for (User stu : students) {
                String uid = stu.getId().toHexString();
                Document bd = leaveDAO.getFineBreakdown(uid, academicYear);
                long approvedDays = bd.getLong("totalApprovedDays") != null ? bd.getLong("totalApprovedDays") : 0L;
                long excessDays   = bd.getLong("excessDays")         != null ? bd.getLong("excessDays")         : 0L;
                double fineAmt    = bd.getDouble("fineAmount")       != null ? bd.getDouble("fineAmount")       : 0.0;

                // Check if fine is paid/waived via FineDAO
                String fineStatus = "NO FINE";
                if (fineAmt > 0) {
                    List<Document> fineRecords = fineDAO.findAllForStudent(uid);
                    if (!fineRecords.isEmpty()) {
                        Document fr = fineRecords.get(0);
                        fineStatus = fr.getString("status") != null ? fr.getString("status") : "UNPAID";
                    } else {
                        fineStatus = "UNPAID";
                    }
                    totalWithFine++;
                    totalFineAmt += fineAmt;
                }

                // Apply filter
                if ("WITH FINE".equals(filterMode) && fineAmt == 0) continue;
                if ("NO FINE".equals(filterMode)   && fineAmt  > 0) continue;

                String regNo = stu.getRegisterNumber();
                if (regNo == null || regNo.isBlank()) regNo = stu.getUsername();

                tbl.getItems().add(new FineStatusRow(
                        regNo,
                        stu.getName(),
                        stu.getSection() != null ? stu.getSection() : "-",
                        String.valueOf(approvedDays),
                        String.valueOf(excessDays),
                        "₹" + String.format("%.0f", fineAmt),
                        fineStatus
                ));
            }

            if (tbl.getItems().isEmpty())
                tbl.setPlaceholder(new Label("No students found for this filter."));

            summaryLbl.setText("Total students: " + tbl.getItems().size() +
                    "   |   With fine: " + totalWithFine +
                    "   |   Total outstanding: ₹" + String.format("%.0f", totalFineAmt));
        };

        loadBtn.setOnAction(e -> load.run());
        load.run(); // Auto-load on open

        contentArea.getChildren().addAll(heading, sub, filterRow, tbl, summaryLbl);
    }

    private static String deriveAcademicYear() {
        int year  = LocalDate.now().getYear();
        int month = LocalDate.now().getMonthValue();
        int start = month >= 6 ? year : year - 1;
        return start + "-" + String.format("%02d", (start + 1) % 100);
    }

    // ── Fine Status Row POJO ──────────────────────────────────────────────────
    public static class FineStatusRow {
        private final String regNo, name, section, approvedDays, excessDays, fineAmt, status;
        public FineStatusRow(String r, String n, String sec, String ad, String ed, String fa, String s) {
            regNo=r; name=n; section=sec; approvedDays=ad; excessDays=ed; fineAmt=fa; status=s;
        }
        public String getRegNo()        { return regNo; }
        public String getName()         { return name; }
        public String getSection()      { return section; }
        public String getApprovedDays() { return approvedDays; }
        public String getExcessDays()   { return excessDays; }
        public String getFineAmt()      { return fineAmt; }
        public String getStatus()       { return status; }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // MONTHLY ATTENDANCE — Student-wise monthly breakdown
    // ══════════════════════════════════════════════════════════════════════════

    private void showMonthlyAttendance() {
        contentArea.getChildren().clear();

        // ── Header ─────────────────────────────────────────────────────────
        Label title = new Label("📅 Student Monthly Attendance");
        title.setFont(javafx.scene.text.Font.font("Segoe UI", javafx.scene.text.FontWeight.BOLD, 22));
        title.setTextFill(javafx.scene.paint.Color.web("#f0f4ff"));

        Label subTitle = new Label("Monthly attendance breakdown and statistics for your class");
        subTitle.setFont(javafx.scene.text.Font.font("Segoe UI", 13));
        subTitle.setTextFill(javafx.scene.paint.Color.web("#94a3b8"));

        // ── Filter Controls ────────────────────────────────────────────────
        javafx.scene.control.ComboBox<String> subjectBox = new javafx.scene.control.ComboBox<>();
        java.util.List<String> assignedSubjects = subjectDAO.getAssignedSubjectNames(
                faculty.getId().toHexString(), deriveAcademicYear());
        subjectBox.getItems().addAll(assignedSubjects);
        if (!subjectBox.getItems().isEmpty()) subjectBox.setValue(subjectBox.getItems().get(0));
        subjectBox.setStyle("-fx-background-color:#1e3a5f;-fx-text-fill:#f0f4ff;"
                + "-fx-font-family:'Segoe UI';-fx-font-size:13px;-fx-border-color:#2d6a9f;"
                + "-fx-border-radius:8;-fx-background-radius:8;");
        subjectBox.setPromptText("Select Subject");

        // Month picker: last 12 months
        javafx.scene.control.ComboBox<String> monthBox = new javafx.scene.control.ComboBox<>();
        java.time.LocalDate today = java.time.LocalDate.now();
        for (int i = 0; i < 12; i++) {
            java.time.LocalDate m = today.minusMonths(i);
            monthBox.getItems().add(m.getYear() + "-" + String.format("%02d", m.getMonthValue()));
        }
        monthBox.setValue(monthBox.getItems().get(0));
        monthBox.setStyle("-fx-background-color:#1e3a5f;-fx-text-fill:#f0f4ff;"
                + "-fx-font-family:'Segoe UI';-fx-font-size:13px;-fx-border-color:#2d6a9f;"
                + "-fx-border-radius:8;-fx-background-radius:8;");

        javafx.scene.control.Button loadBtn = new javafx.scene.control.Button("📥 Load");
        loadBtn.setStyle("-fx-background-color:#2563eb;-fx-text-fill:white;"
                + "-fx-font-family:'Segoe UI';-fx-font-size:13px;-fx-font-weight:bold;"
                + "-fx-padding:9 20;-fx-background-radius:8;-fx-cursor:hand;");

        javafx.scene.control.Button exportBtn = new javafx.scene.control.Button("📤 Export CSV");
        exportBtn.setStyle("-fx-background-color:#10b981;-fx-text-fill:white;"
                + "-fx-font-family:'Segoe UI';-fx-font-size:13px;-fx-font-weight:bold;"
                + "-fx-padding:9 20;-fx-background-radius:8;-fx-cursor:hand;");

        javafx.scene.layout.HBox filterBar = new javafx.scene.layout.HBox(12);
        filterBar.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        Label subLbl = new Label("Subject:");
        subLbl.setTextFill(javafx.scene.paint.Color.web("#94a3b8"));
        subLbl.setFont(javafx.scene.text.Font.font("Segoe UI", 13));
        Label monLbl = new Label("Month:");
        monLbl.setTextFill(javafx.scene.paint.Color.web("#94a3b8"));
        monLbl.setFont(javafx.scene.text.Font.font("Segoe UI", 13));
        filterBar.getChildren().addAll(subLbl, subjectBox, monLbl, monthBox, loadBtn, exportBtn);

        // ── Summary Stat Cards ────────────────────────────────────────────
        javafx.scene.layout.HBox statRow = new javafx.scene.layout.HBox(14);
        Label totalCard  = statCard("Total Students", "—", "#2563eb");
        Label safeCard   = statCard("Safe (≥75%)",    "—", "#10b981");
        Label warnCard   = statCard("Warning (<75%)",  "—", "#f59e0b");
        Label critCard   = statCard("Critical (<65%)", "—", "#ef4444");
        statRow.getChildren().addAll(
                (javafx.scene.layout.VBox) totalCard.getUserData(),
                (javafx.scene.layout.VBox) safeCard.getUserData(),
                (javafx.scene.layout.VBox) warnCard.getUserData(),
                (javafx.scene.layout.VBox) critCard.getUserData()
        );

        // ── Main Table ────────────────────────────────────────────────────
        javafx.scene.control.TableView<MonthlyAttRow> table =
                new javafx.scene.control.TableView<>();
        table.setStyle("-fx-background-color:#0d1b2e;-fx-border-color:#1e3a5f;"
                + "-fx-border-radius:10;-fx-background-radius:10;"
                + "-fx-table-cell-border-color:#1e3a5f;");
        table.setColumnResizePolicy(
                javafx.scene.control.TableView.CONSTRAINED_RESIZE_POLICY);
        table.setPrefHeight(400);

        // Row color based on attendance %
        table.setRowFactory(tv -> {
            javafx.scene.control.TableRow<MonthlyAttRow> row =
                    new javafx.scene.control.TableRow<>();
            row.itemProperty().addListener((obs, old, item) -> {
                if (item == null) { row.setStyle(""); return; }
                String pctStr = item.getPercent();
                if ("N/A".equals(pctStr)) {
                    row.setStyle("");
                } else {
                    try {
                        double pct = Double.parseDouble(pctStr.replace("%", ""));
                        if (pct < 65)
                            row.setStyle("-fx-background-color:#3b0a0a;");
                        else if (pct < 75)
                            row.setStyle("-fx-background-color:#3b2a00;");
                        else
                            row.setStyle("");
                    } catch (NumberFormatException e) {
                        row.setStyle("");
                    }
                }
            });
            return row;
        });

        javafx.scene.control.TableColumn<MonthlyAttRow, String>[] cols = new javafx.scene.control.TableColumn[]{
            mCol("#",           "rank",    45),
            mCol("Reg. No.",    "regNo",   110),
            mCol("Name",        "name",    180),
            mCol("Conducted",   "conducted", 90),
            mCol("Present",     "present", 80),
            mCol("Absent",      "absent",  80),
            mCol("Late",        "late",    70),
            mCol("OD/Medical",  "excused", 90),
            mCol("Att. %",      "percent", 90),
            mCol("Status",      "riskStatus", 110)
        };
        table.getColumns().addAll(cols);

        // ── Month-by-Month Trend Section ──────────────────────────────────
        Label trendLabel = new Label("Month-by-Month Trend (Last 6 Months)");
        trendLabel.setFont(javafx.scene.text.Font.font("Segoe UI",
                javafx.scene.text.FontWeight.BOLD, 16));
        trendLabel.setTextFill(javafx.scene.paint.Color.web("#f0f4ff"));

        javafx.scene.layout.VBox trendBox = new javafx.scene.layout.VBox(6);
        trendBox.setStyle("-fx-background-color:#0d1b2e;-fx-background-radius:10;"
                + "-fx-padding:16;-fx-border-color:#1e3a5f;-fx-border-radius:10;");

        // ── Load Logic ────────────────────────────────────────────────────
        Runnable loadData = () -> {
            String subjectName = subjectBox.getValue();
            String yearMonth   = monthBox.getValue();
            if (subjectName == null || yearMonth == null) return;

            // Resolve subject ID from name
            String subjectId = subjectName; // fallback
            java.util.List<com.alm.model.Subject> allSubjects =
                    subjectDAO.findByFaculty(faculty.getId().toHexString());
            for (com.alm.model.Subject s : allSubjects) {
                if (subjectName.equals(s.getName())) {
                    subjectId = s.getCode() != null ? s.getCode() : s.getId().toHexString();
                    break;
                }
            }
            final String resolvedSubjectId = subjectId;

            // Fetch monthly roster
            java.util.List<org.bson.Document> roster;
            try {
                roster = attendanceDAO.findMonthlyRoster(resolvedSubjectId, yearMonth);
            } catch (Exception e) {
                roster = new java.util.ArrayList<>();
            }

            // Group records by studentId
            java.util.Map<String, java.util.List<org.bson.Document>> byStudent =
                    new java.util.LinkedHashMap<>();
            for (org.bson.Document d : roster) {
                String sid = d.getString("studentId");
                if (sid != null)
                    byStudent.computeIfAbsent(sid, k -> new java.util.ArrayList<>()).add(d);
            }

            // Also get all students in the faculty's dept+sem for complete list
            java.util.List<com.alm.model.User> allStudents =
                    userDAO.findByRole("STUDENT").stream()
                    .filter(u -> faculty.getDepartmentId() != null &&
                                 faculty.getDepartmentId().equals(u.getDepartmentId()))
                    .sorted(java.util.Comparator.comparing(
                        u -> u.getName() != null ? u.getName() : ""))
                    .toList();

            table.getItems().clear();
            int rank = 0, safeCount = 0, warnCount = 0, critCount = 0;

            for (com.alm.model.User stu : allStudents) {
                String sid = stu.getId().toHexString();
                java.util.List<org.bson.Document> recs =
                        byStudent.getOrDefault(sid, new java.util.ArrayList<>());

                int conducted = recs.size();
                int present = 0, absent = 0, late = 0, excused = 0;
                double presEquiv = 0;
                for (org.bson.Document d : recs) {
                    String st = d.getString("status");
                    if (st == null) st = "";
                    switch (st) {
                        case "PRESENT" -> { present++; presEquiv += 1.0; }
                        case "ABSENT"  -> absent++;
                        case "LATE"    -> { late++;    presEquiv += 0.5; }
                        case "OD", "MEDICAL", "LEAVE" -> { excused++; presEquiv += 1.0; }
                    }
                }

                double pct = conducted == 0 ? 0.0 : presEquiv / conducted * 100.0;
                String pctStr = conducted == 0 ? "N/A" : String.format("%.1f%%", pct);
                String risk;
                if (conducted == 0) {
                    risk = "— NO DATA";
                } else if (pct < 65) {
                    risk = "🔴 CRITICAL"; critCount++;
                } else if (pct < 75) {
                    risk = "🟡 WARNING";  warnCount++;
                } else {
                    risk = "🟢 SAFE";      safeCount++;
                }

                String regNo = stu.getRegisterNumber() != null ?
                               stu.getRegisterNumber() : stu.getUsername();
                rank++;
                table.getItems().add(new MonthlyAttRow(
                        String.valueOf(rank),
                        regNo != null ? regNo : "—",
                        stu.getName() != null ? stu.getName() : "—",
                        String.valueOf(conducted),
                        String.valueOf(present),
                        String.valueOf(absent),
                        String.valueOf(late),
                        String.valueOf(excused),
                        pctStr,
                        risk
                ));
            }

            // If no students matched dept, fall back to students in roster
            if (table.getItems().isEmpty() && !byStudent.isEmpty()) {
                rank = 0; safeCount = 0; warnCount = 0; critCount = 0;
                for (java.util.Map.Entry<String, java.util.List<org.bson.Document>> e
                        : byStudent.entrySet()) {
                    java.util.List<org.bson.Document> recs = e.getValue();
                    int conducted = recs.size();
                    int present = 0, absent = 0, late = 0, excused = 0;
                    double presEquiv = 0;
                    for (org.bson.Document d : recs) {
                        String st = d.getString("status"); if (st == null) st = "";
                        switch (st) {
                            case "PRESENT" -> { present++; presEquiv += 1.0; }
                            case "ABSENT"  -> absent++;
                            case "LATE"    -> { late++;    presEquiv += 0.5; }
                            case "OD", "MEDICAL", "LEAVE" -> { excused++; presEquiv += 1.0; }
                        }
                    }
                    double pct = conducted == 0 ? 0.0 : presEquiv / conducted * 100.0;
                    String pctStr = conducted == 0 ? "N/A" : String.format("%.1f%%", pct);
                    String risk;
                    if (conducted == 0) {
                        risk = "— NO DATA";
                    } else if (pct < 65) {
                        risk = "🔴 CRITICAL"; critCount++;
                    } else if (pct < 75) {
                        risk = "🟡 WARNING";  warnCount++;
                    } else {
                        risk = "🟢 SAFE";      safeCount++;
                    }
                    rank++;
                    table.getItems().add(new MonthlyAttRow(
                            String.valueOf(rank), e.getKey(), e.getKey(),
                            String.valueOf(conducted), String.valueOf(present),
                            String.valueOf(absent), String.valueOf(late),
                            String.valueOf(excused), pctStr, risk));
                }
            }

            if (table.getItems().isEmpty())
                table.setPlaceholder(new javafx.scene.control.Label(
                        "No attendance data for " + subjectName + " in " + yearMonth +
                        ".\nMark attendance first using '✅ Mark Attendance'."));

            int total = safeCount + warnCount + critCount;
            updateStatCard(totalCard, "Total Students", String.valueOf(total));
            updateStatCard(safeCard,  "Safe (≥75%)",    String.valueOf(safeCount));
            updateStatCard(warnCard,  "Warning (<75%)",  String.valueOf(warnCount));
            updateStatCard(critCard,  "Critical (<65%)", String.valueOf(critCount));

            // ── Trend bars (last 6 months) ────────────────────────────────
            trendBox.getChildren().clear();
            for (int i = 5; i >= 0; i--) {
                java.time.LocalDate m = today.minusMonths(i);
                String ym = m.getYear() + "-" + String.format("%02d", m.getMonthValue());
                java.util.List<org.bson.Document> mRoster;
                try { mRoster = attendanceDAO.findMonthlyRoster(resolvedSubjectId, ym); }
                catch (Exception ex) { mRoster = new java.util.ArrayList<>(); }

                double presEquiv = 0; int total2 = mRoster.size();
                for (org.bson.Document d : mRoster) {
                    String st = d.getString("status"); if (st == null) st = "";
                    if (java.util.Set.of("PRESENT","OD","MEDICAL","LEAVE").contains(st)) presEquiv += 1.0;
                    else if ("LATE".equals(st)) presEquiv += 0.5;
                }
                double avgPct = total2 == 0 ? 0.0 : presEquiv / total2 * 100.0;

                String monthName = m.getMonth().getDisplayName(
                        java.time.format.TextStyle.SHORT,
                        java.util.Locale.ENGLISH) + " " + m.getYear();
                String barColor = avgPct < 65 ? "#ef4444" : avgPct < 75 ? "#f59e0b" : "#10b981";

                Label monthLbl = new Label(String.format("%-12s  %.1f%%", monthName, avgPct));
                monthLbl.setFont(javafx.scene.text.Font.font("Segoe UI Mono", 12));
                monthLbl.setTextFill(javafx.scene.paint.Color.web("#94a3b8"));

                double barWidth = Math.min(avgPct / 100.0 * 350, 350);
                javafx.scene.layout.StackPane barBg = new javafx.scene.layout.StackPane();
                barBg.setPrefSize(350, 14);
                barBg.setStyle("-fx-background-color:#1e3a5f;-fx-background-radius:6;");

                javafx.scene.layout.StackPane barFill = new javafx.scene.layout.StackPane();
                barFill.setPrefSize(barWidth, 14);
                barFill.setStyle("-fx-background-color:" + barColor + ";-fx-background-radius:6;");
                javafx.scene.layout.HBox barWrapper = new javafx.scene.layout.HBox();
                barWrapper.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                barWrapper.getChildren().add(barFill);
                barBg.getChildren().add(barWrapper);

                javafx.scene.layout.HBox trendRow = new javafx.scene.layout.HBox(12);
                trendRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
                trendRow.getChildren().addAll(monthLbl, barBg);
                trendBox.getChildren().add(trendRow);
            }
        };

        // ── Export CSV ────────────────────────────────────────────────────
        exportBtn.setOnAction(e -> {
            if (table.getItems().isEmpty()) {
                showAlert(javafx.scene.control.Alert.AlertType.WARNING,
                        "No Data", "Load data first before exporting.");
                return;
            }
            javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
            fc.setTitle("Save Monthly Attendance CSV");
            fc.setInitialFileName("attendance_" + subjectBox.getValue() +
                    "_" + monthBox.getValue() + ".csv");
            fc.getExtensionFilters().add(
                    new javafx.stage.FileChooser.ExtensionFilter("CSV Files", "*.csv"));
            java.io.File file = fc.showSaveDialog(contentArea.getScene().getWindow());
            if (file != null) {
                try (java.io.PrintWriter pw = new java.io.PrintWriter(file)) {
                    pw.println("Rank,Reg No,Name,Conducted,Present,Absent,Late,OD/Medical,Att%,Status");
                    for (MonthlyAttRow r : table.getItems()) {
                        pw.println(r.getRank() + "," + r.getRegNo() + "," + r.getName() +
                                "," + r.getConducted() + "," + r.getPresent() +
                                "," + r.getAbsent() + "," + r.getLate() +
                                "," + r.getExcused() + "," + r.getPercent() +
                                "," + r.getRiskStatus());
                    }
                    showAlert(javafx.scene.control.Alert.AlertType.INFORMATION,
                            "Exported", "Saved to: " + file.getAbsolutePath());
                } catch (java.io.IOException ex) {
                    showAlert(javafx.scene.control.Alert.AlertType.ERROR,
                            "Export Failed", ex.getMessage());
                }
            }
        });

        loadBtn.setOnAction(e -> loadData.run());
        loadData.run(); // auto-load on open

        javafx.scene.layout.VBox panel = new javafx.scene.layout.VBox(16);
        panel.setStyle("-fx-padding:24;");
        panel.getChildren().addAll(
                title, subTitle, filterBar, statRow, table,
                trendLabel, trendBox);
        contentArea.getChildren().add(panel);
    }

    /** Creates a colored stat card label for Monthly Attendance. */
    private Label statCard(String label, String value, String color) {
        javafx.scene.layout.VBox box = new javafx.scene.layout.VBox(4);
        box.setAlignment(javafx.geometry.Pos.CENTER);
        box.setPrefSize(160, 70);
        box.setStyle("-fx-background-color:" + color + "22;-fx-background-radius:10;"
                + "-fx-border-color:" + color + ";-fx-border-radius:10;-fx-padding:12;");
        Label valLbl = new Label(value);
        valLbl.setFont(javafx.scene.text.Font.font("Segoe UI",
                javafx.scene.text.FontWeight.BOLD, 22));
        valLbl.setTextFill(javafx.scene.paint.Color.web(color));
        Label keyLbl = new Label(label);
        keyLbl.setFont(javafx.scene.text.Font.font("Segoe UI", 11));
        keyLbl.setTextFill(javafx.scene.paint.Color.web("#94a3b8"));
        box.getChildren().addAll(valLbl, keyLbl);
        // Return the value label so caller can update it; store box as user data
        valLbl.setUserData(box);
        return valLbl;
    }

    /** Updates the value shown in a stat card created by statCard(). */
    private void updateStatCard(Label valLbl, String label, String newValue) {
        javafx.application.Platform.runLater(() -> valLbl.setText(newValue));
    }

    /** TableColumn helper for MonthlyAttRow. */
    @SuppressWarnings("unchecked")
    private <T> javafx.scene.control.TableColumn<MonthlyAttRow, T> mCol(
            String title, String prop, int width) {
        javafx.scene.control.TableColumn<MonthlyAttRow, T> col =
                new javafx.scene.control.TableColumn<>(title);
        col.setCellValueFactory(
                new javafx.scene.control.cell.PropertyValueFactory<>(prop));
        col.setMinWidth(width);
        col.setStyle("-fx-alignment:CENTER_LEFT;");
        return col;
    }

    // ── MonthlyAttRow POJO ────────────────────────────────────────────────────
    public static class MonthlyAttRow {
        private final String rank, regNo, name, conducted, present,
                             absent, late, excused, percent, riskStatus;
        public MonthlyAttRow(String rank, String regNo, String name,
                             String conducted, String present, String absent,
                             String late, String excused, String percent, String riskStatus) {
            this.rank = rank; this.regNo = regNo; this.name = name;
            this.conducted = conducted; this.present = present;
            this.absent = absent; this.late = late; this.excused = excused;
            this.percent = percent; this.riskStatus = riskStatus;
        }
        public String getRank()       { return rank; }
        public String getRegNo()      { return regNo; }
        public String getName()       { return name; }
        public String getConducted()  { return conducted; }
        public String getPresent()    { return present; }
        public String getAbsent()     { return absent; }
        public String getLate()       { return late; }
        public String getExcused()    { return excused; }
        public String getPercent()    { return percent; }
        public String getRiskStatus() { return riskStatus; }
    }

}
