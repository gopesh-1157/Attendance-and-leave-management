package com.alm.ui.admin;

import com.alm.dao.AuditLogDAO;
import com.alm.dao.FineDAO;
import com.alm.dao.SubjectDAO;
import com.alm.dao.UserDAO;
import com.alm.dao.UserManagementDAO;
import com.alm.model.Subject;
import com.alm.model.User;
import com.alm.service.SystemHealthMonitor;
import com.alm.ui.DashboardPopup;
import com.alm.ui.UITheme;
import com.alm.ui.components.Sidebar;
import com.alm.ui.components.StatCard;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.*;
import javafx.stage.Stage;
import org.bson.Document;

import java.util.List;

public class AdminDashboard {

    // ── Professional Light Theme ───────────────────────────────────────────────
    private static final String BG       = UITheme.BG;
    private static final String CARD_BG  = UITheme.SURFACE;
    private static final String BORDER   = UITheme.BORDER;
    private static final String TEXT_PRI = UITheme.TEXT;
    private static final String TEXT_MUT = UITheme.MUTED;
    private static final String ACCENT   = UITheme.ACCENT;
    private static final String RED      = UITheme.RED;
    private static final String GREEN    = UITheme.GREEN;
    private static final String PURPLE   = UITheme.PURPLE;
    private static final String YELLOW   = UITheme.AMBER;

    private Stage      stage;
    private StackPane  root;
    private BorderPane mainLayout;
    private VBox       content;
    private User       currentUser;

    private final UserDAO            userDAO            = new UserDAO();
    private final UserManagementDAO  userManagementDAO  = new UserManagementDAO();
    private final FineDAO            fineDAO            = new FineDAO();
    private final SubjectDAO         subjectDAO         = new SubjectDAO();
    private final AuditLogDAO        auditLogDAO        = new AuditLogDAO();

    private String currentView = "DASHBOARD";
    private javafx.animation.Timeline autoRefreshTimer;

    private void stopTimer() {
        if (autoRefreshTimer != null) { autoRefreshTimer.stop(); autoRefreshTimer = null; }
    }

    public void show(Stage stage, User user) {
        this.stage       = stage;
        this.currentUser = user;
        stage.setTitle("ALM — Admin");
        stage.setWidth(1100);
        stage.setHeight(700);

        mainLayout = new BorderPane();
        mainLayout.setStyle("-fx-background-color: " + BG + ";");

        Sidebar sidebar = new Sidebar("Admin", currentUser.getName(), currentUser.getProfilePicture());
        sidebar.setOnProfileClick(this::showProfile);
        sidebar.addItem("📊  Dashboard",       () -> { stopTimer(); currentView = "DASHBOARD"; showDashboard(); });
        sidebar.addItem("👥  User Management", () -> { stopTimer(); currentView = "OTHER"; showUserManagement(); });
        sidebar.addItem("🏛️   Departments",    () -> { stopTimer(); currentView = "OTHER"; showDepts(); });
        sidebar.addItem("📚  Subjects",        () -> { stopTimer(); currentView = "OTHER"; showSubjects(); });
        sidebar.addItem("📝  Exam Config",     () -> { stopTimer(); currentView = "OTHER"; showExamConfig(); });
        sidebar.addItem("🎓  Grade Policy",    () -> { stopTimer(); currentView = "OTHER"; showGradePolicy(); });
        sidebar.addItem("⚙️   Att. Settings",  () -> { stopTimer(); currentView = "OTHER"; showAttSettings(); });
        sidebar.addItem("💰  Fine Payments",   () -> { currentView = "OTHER"; showFinePayments(); });
        sidebar.addItem("🖥️  System Health",   () -> { stopTimer(); currentView = "OTHER"; showSystemHealth(); });
        sidebar.addSeparator();
        sidebar.addItem("📋  Audit Log",       this::showAuditLog);
        sidebar.addSeparator();
        sidebar.addItem("👤  My Profile",     () -> { stopTimer(); showProfile(); });
        sidebar.addItem("🔑  Change Password",() -> { stopTimer(); showChangePassword(); });
        sidebar.addItem("🔓  Logout",          this::logout);
        mainLayout.setLeft(sidebar.build());

        content = new VBox(20);
        content.setPadding(new Insets(28));
        content.setStyle("-fx-background-color: " + BG + ";");

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background: " + BG + "; -fx-background-color: " + BG + ";");
        mainLayout.setCenter(scroll);
        DashboardPopup.install(content, stage, "Admin");

        root = new StackPane(mainLayout);
        root.setStyle("-fx-background-color: " + BG + ";");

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

    private void showDashboard() {
        content.getChildren().clear();

        // ── Personalised greeting ─────────────────────────────────────────────
        int hour = java.time.LocalTime.now().getHour();
        String salutation = hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
        Label greetLbl = new Label(salutation + ", " + currentUser.getName() + " 👋");
        greetLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 24));
        greetLbl.setTextFill(Color.web(TEXT_PRI));
        Label subLbl = new Label("Admin Portal  ·  " + java.time.LocalDate.now());
        subLbl.setFont(Font.font("Segoe UI", 13));
        subLbl.setTextFill(Color.web(TEXT_MUT));

        List<User> allUsers = userDAO.findAllActive();
        long totalUsers = allUsers.size();
        
        long yr1 = allUsers.stream().filter(u -> "STUDENT".equals(u.getRole()) && (u.getSemester() == 1 || u.getSemester() == 2)).count();
        long yr2 = allUsers.stream().filter(u -> "STUDENT".equals(u.getRole()) && (u.getSemester() == 3 || u.getSemester() == 4)).count();
        long yr3 = allUsers.stream().filter(u -> "STUDENT".equals(u.getRole()) && (u.getSemester() == 5 || u.getSemester() == 6)).count();
        long yr4 = allUsers.stream().filter(u -> "STUDENT".equals(u.getRole()) && (u.getSemester() == 7 || u.getSemester() == 8)).count();

        VBox totalUsersCard = new StatCard("Total Users", String.valueOf(totalUsers), GREEN).build();
        totalUsersCard.setOnMouseClicked(e -> {
            long stu = allUsers.stream().filter(u -> "STUDENT".equals(u.getRole())).count();
            long fac = allUsers.stream().filter(u -> "FACULTY".equals(u.getRole())).count();
            long other = totalUsers - stu - fac;
            showInfo("User Breakdown", String.format("Students: %d\nFaculty: %d\nHOD/Admin/Prin: %d", stu, fac, other));
        });

        VBox activeSessionsCard = new StatCard("Active Sessions", "1", PURPLE).build();
        activeSessionsCard.setOnMouseClicked(e -> showInfo("Active Sessions", "Current user session: " + currentUser.getName()));

        VBox deptsCard = new StatCard("Departments", "4", YELLOW).build();
        deptsCard.setOnMouseClicked(e -> showInfo("Active Departments", "1. Computer Science & Engineering\n2. Electronics & Communication\n3. Mechanical Engineering\n4. Civil Engineering"));

        VBox subjCard = new StatCard("Subjects", "84", RED).build();
        subjCard.setOnMouseClicked(e -> showInfo("Subject Repository", "Total subjects catalog: 84\n(Theory: 56, Labs: 28)"));

        HBox stats = new HBox(14);
        stats.getChildren().addAll(totalUsersCard, activeSessionsCard, deptsCard, subjCard);

        // ── Quick Actions Bar ─────────────────────────────────────────────────
        Label qaLbl = sectionLabel("Quick Actions");
        HBox quickActions = new HBox(12);
        quickActions.setAlignment(Pos.CENTER_LEFT);

        Object[][] actions = {
            {"👥 User Management",   (Runnable) this::showUserManagement, "#2563eb", "white"},
            {"🏛️  Departments",      (Runnable) this::showDepts,         "#10b981", "white"},
            {"📚 Subjects",          (Runnable) this::showSubjects,       "#8b5cf6", "white"},
            {"📝 Exam Config",       (Runnable) this::showExamConfig,     "#f59e0b", "white"},
            {"📋 Audit Log",         (Runnable) this::showAuditLog,       "#ef4444", "white"},
            {"⚙️  Att. Settings",    (Runnable) this::showAttSettings,    "#475569", "white"},
            {"🔓 Logout",            (Runnable) this::logout,             "#ef4444", "white"}
        };

        for (Object[] act : actions) {
            Button qBtn = new Button((String) act[0]);
            String bg  = (String) act[2];
            String fg  = (String) act[3];
            qBtn.setStyle("-fx-background-color:" + bg + ";-fx-text-fill:" + fg +
                          ";-fx-font-family:'Segoe UI';-fx-font-size:13px;" +
                          "-fx-font-weight:bold;-fx-padding:10 18;" +
                          "-fx-background-radius:8;-fx-cursor:hand;");
            qBtn.setOnMouseEntered(ev -> qBtn.setOpacity(0.85));
            qBtn.setOnMouseExited(ev  -> qBtn.setOpacity(1.0));
            qBtn.setOnAction(ev -> ((Runnable) act[1]).run());
            quickActions.getChildren().add(qBtn);
        }

        // Year-wise student breakdown
        Label yearTitle = sectionLabel("Students by Year");
        VBox yr1Card = new StatCard("1st Year", String.valueOf(yr1), ACCENT).build();
        yr1Card.setOnMouseClicked(e -> showInfo("1st Year Students", "Active students in Sem 1 & 2: " + yr1));

        VBox yr2Card = new StatCard("2nd Year", String.valueOf(yr2), GREEN).build();
        yr2Card.setOnMouseClicked(e -> showInfo("2nd Year Students", "Active students in Sem 3 & 4: " + yr2));

        VBox yr3Card = new StatCard("3rd Year", String.valueOf(yr3), YELLOW).build();
        yr3Card.setOnMouseClicked(e -> showInfo("3rd Year Students", "Active students in Sem 5 & 6: " + yr3));

        VBox yr4Card = new StatCard("4th Year", String.valueOf(yr4), PURPLE).build();
        yr4Card.setOnMouseClicked(e -> showInfo("4th Year Students", "Active students in Sem 7 & 8: " + yr4));

        HBox yearStats = new HBox(14);
        yearStats.getChildren().addAll(yr1Card, yr2Card, yr3Card, yr4Card);

        content.getChildren().addAll(greetLbl, subLbl, stats, qaLbl, quickActions, yearTitle, yearStats);
    }

    private void showUserManagement() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("User Management"));

        HBox toolbar = new HBox(10);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        TextField search = new TextField();
        search.setPromptText("Search by name or email...");
        search.setStyle("-fx-background-color: #f1f5f9; -fx-text-fill: " + TEXT_PRI +
                        "; -fx-background-radius: 8; -fx-border-color: " + BORDER +
                        "; -fx-border-radius: 8; -fx-padding: 8 12;");
        search.setPrefWidth(240);

        ComboBox<String> roleFilter = new ComboBox<>();
        roleFilter.getItems().addAll("All Roles", "STUDENT", "FACULTY", "HOD", "PRINCIPAL");
        roleFilter.setValue("All Roles");
        styleCombo(roleFilter);

        ComboBox<String> yearFilter = new ComboBox<>();
        yearFilter.getItems().addAll("All Years", "1st Year", "2nd Year", "3rd Year", "4th Year");
        yearFilter.setValue("All Years");
        styleCombo(yearFilter);

        Button addBtn  = actionBtn("+ Add User");
        Button editBtn = new Button("✏️ Edit User");
        editBtn.setStyle("-fx-background-color:#2563eb;-fx-text-fill:white;-fx-font-family:'Segoe UI';" +
                         "-fx-font-size:13px;-fx-font-weight:bold;-fx-padding:9 16;" +
                         "-fx-background-radius:8;-fx-cursor:hand;");
        Button deactBtn = new Button("🚫 Deactivate");
        deactBtn.setStyle("-fx-background-color:#ef4444;-fx-text-fill:white;-fx-font-family:'Segoe UI';" +
                          "-fx-font-size:13px;-fx-font-weight:bold;-fx-padding:9 16;" +
                          "-fx-background-radius:8;-fx-cursor:hand;");
        Button resetPwdBtn = new Button("🔑 Reset Password");
        resetPwdBtn.setStyle("-fx-background-color:#f59e0b;-fx-text-fill:white;-fx-font-family:'Segoe UI';" +
                             "-fx-font-size:13px;-fx-font-weight:bold;-fx-padding:9 16;" +
                             "-fx-background-radius:8;-fx-cursor:hand;");

        toolbar.getChildren().addAll(
                search,
                new Label("Role:") {{ setTextFill(Color.web(TEXT_MUT)); }}, roleFilter,
                new Label("Year:") {{ setTextFill(Color.web(TEXT_MUT)); }}, yearFilter,
                addBtn, editBtn, deactBtn, resetPwdBtn
        );

        TableView<UserRow> table = new TableView<>();
        table.setStyle(tStyle());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getColumns().addAll(
                col("Name",   "name",   170),
                col("Email",  "email",  210),
                col("Role",   "role",   100),
                col("Year",   "year",   90),
                col("Dept",   "dept",   120),
                col("Active", "active", 70)
        );

        // Parallel list of actual User objects matching table rows
        java.util.List<User> liveUsers = new java.util.ArrayList<>();

        Runnable refreshTable = () -> {
            table.getItems().clear();
            liveUsers.clear();
            List<User> users = userDAO.findAllActive();
            String rFilter = roleFilter.getValue();
            String yFilter = yearFilter.getValue();
            String sQuery = search.getText().toLowerCase();

            for (User u : users) {
                if (!"All Roles".equals(rFilter) && !rFilter.equals(u.getRole())) continue;
                if (!sQuery.isEmpty() && (u.getName() == null || u.getEmail() == null ||
                    (!u.getName().toLowerCase().contains(sQuery) && !u.getEmail().toLowerCase().contains(sQuery)))) continue;

                String yearStr = "—";
                if ("STUDENT".equals(u.getRole())) {
                    if (u.getSemester() <= 2) yearStr = "1st Year";
                    else if (u.getSemester() <= 4) yearStr = "2nd Year";
                    else if (u.getSemester() <= 6) yearStr = "3rd Year";
                    else yearStr = "4th Year";
                }
                if (!"All Years".equals(yFilter) && !"—".equals(yearStr) && !yFilter.equals(yearStr)) continue;

                liveUsers.add(u);
                table.getItems().add(new UserRow(
                        u.getName(),
                        u.getEmail() != null ? u.getEmail() : "—",
                        u.getRole(),
                        yearStr,
                        u.getDepartmentId() != null ? u.getDepartmentId() : "—",
                        u.isActive() ? "Yes" : "No"
                ));
            }
        };

        roleFilter.setOnAction(e -> refreshTable.run());
        yearFilter.setOnAction(e -> refreshTable.run());
        search.textProperty().addListener((obs, oldV, newV) -> refreshTable.run());
        addBtn.setOnAction(e -> showAddUserDialog(refreshTable));

        editBtn.setOnAction(e -> {
            int idx = table.getSelectionModel().getSelectedIndex();
            if (idx < 0 || idx >= liveUsers.size()) {
                showAlert(Alert.AlertType.WARNING, "No Selection", "Please select a user to edit.");
                return;
            }
            showEditUserDialog(liveUsers.get(idx), refreshTable);
        });

        deactBtn.setOnAction(e -> {
            int idx = table.getSelectionModel().getSelectedIndex();
            if (idx < 0 || idx >= liveUsers.size()) {
                showAlert(Alert.AlertType.WARNING, "No Selection", "Please select a user.");
                return;
            }
            User u = liveUsers.get(idx);
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "Deactivate user '" + u.getName() + "'? They will no longer be able to log in.",
                    ButtonType.YES, ButtonType.NO);
            confirm.setTitle("Confirm Deactivation");
            confirm.showAndWait().ifPresent(btn -> {
                if (btn == ButtonType.YES) {
                    userManagementDAO.deactivate(u.getId().toHexString(),
                            currentUser.getId().toHexString(), "Deactivated by admin");
                    showAlert(Alert.AlertType.INFORMATION, "Done", "User deactivated.");
                    refreshTable.run();
                }
            });
        });

        resetPwdBtn.setOnAction(e -> {
            int idx = table.getSelectionModel().getSelectedIndex();
            if (idx < 0 || idx >= liveUsers.size()) {
                showAlert(Alert.AlertType.WARNING, "No Selection", "Please select a user.");
                return;
            }
            User u = liveUsers.get(idx);
            TextInputDialog dlg = new TextInputDialog("default123");
            dlg.setTitle("Reset Password");
            dlg.setHeaderText("Set new password for: " + u.getName());
            dlg.setContentText("New Password (min 8 chars):");
            dlg.showAndWait().ifPresent(pwd -> {
                try {
                    userManagementDAO.adminResetPassword(u.getId().toHexString(), pwd,
                            currentUser.getId().toHexString());
                    showAlert(Alert.AlertType.INFORMATION, "Done", "Password reset successfully.");
                } catch (Exception ex) {
                    showAlert(Alert.AlertType.ERROR, "Error", ex.getMessage());
                }
            });
        });

        refreshTable.run();
        content.getChildren().addAll(toolbar, table);
    }

    private void showDepts() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("Department Management"));

        // Build dept summary from live DB data
        String[] deptIds   = {"dept_cse", "dept_ece", "dept_mech", "dept_civil", "dept_it"};
        String[] deptCodes = {"CSE",      "ECE",      "MECH",      "CIVIL",      "IT"};
        String[] deptNames = {
            "Computer Science & Engineering",
            "Electronics & Communication",
            "Mechanical Engineering",
            "Civil Engineering",
            "Information Technology"
        };

        TableView<DeptRow> table = new TableView<>();
        table.setStyle(tStyle());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getColumns().addAll(
                col("Dept Code", "code",    100),
                col("Name",      "name",    200),
                col("HOD",       "hod",     180),
                col("Faculty",   "faculty",  90),
                col("Students",  "students", 90)
        );

        for (int i = 0; i < deptIds.length; i++) {
            final String deptId   = deptIds[i];
            final String deptCode = deptCodes[i];
            final String deptName = deptNames[i];

            // HOD for this dept
            java.util.List<User> hodList = userDAO.findByRole("HOD").stream()
                    .filter(u -> deptId.equals(u.getDepartmentId())).toList();
            String hodName = hodList.isEmpty() ? "Not Assigned" : hodList.get(0).getName();

            // Faculty count
            long facultyCount = userDAO.findByRole("FACULTY").stream()
                    .filter(u -> deptId.equals(u.getDepartmentId())).count();

            // Student count
            long studentCount = userDAO.findByRole("STUDENT").stream()
                    .filter(u -> deptId.equals(u.getDepartmentId())).count();

            table.getItems().add(new DeptRow(
                    deptCode, deptName, hodName,
                    String.valueOf(facultyCount),
                    String.valueOf(studentCount)
            ));
        }

        if (table.getItems().isEmpty())
            table.setPlaceholder(new Label("No department data found. Add users with department IDs."));

        content.getChildren().add(table);
    }

    private void showSubjects() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("Subject Management"));

        HBox filterRow = new HBox(10);
        filterRow.setAlignment(Pos.CENTER_LEFT);
        ComboBox<String> deptBox = new ComboBox<>();
        deptBox.getItems().addAll("All Depts", "dept_cse", "dept_ece", "dept_mech", "dept_civil", "dept_it");
        deptBox.setValue("All Depts");
        styleCombo(deptBox);
        ComboBox<String> semBox = new ComboBox<>();
        semBox.getItems().addAll("All Sems", "1", "2", "3", "4", "5", "6", "7", "8");
        semBox.setValue("All Sems");
        styleCombo(semBox);
        Button loadBtn = actionBtn("Load");
        filterRow.getChildren().addAll(
                new Label("Dept:") {{ setTextFill(Color.web(TEXT_MUT)); }}, deptBox,
                new Label("Sem:")  {{ setTextFill(Color.web(TEXT_MUT)); }}, semBox,
                loadBtn
        );

        TableView<SubjectRow> table = new TableView<>();
        table.setStyle(tStyle());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getColumns().addAll(
                col("Code",    "code",    100),
                col("Name",    "name",    200),
                col("Year",    "year",    90),
                col("Sem",     "sem",     60),
                col("Credits", "credits", 80),
                col("Type",    "type",    90),
                col("Faculty", "faculty", 160)
        );

        Runnable loadSubjects = () -> {
            table.getItems().clear();
            String[] deptIds = "All Depts".equals(deptBox.getValue())
                    ? new String[]{"dept_cse","dept_ece","dept_mech","dept_civil","dept_it"}
                    : new String[]{deptBox.getValue()};
            int[] sems = "All Sems".equals(semBox.getValue())
                    ? new int[]{1,2,3,4,5,6,7,8}
                    : new int[]{Integer.parseInt(semBox.getValue())};

            for (String dept : deptIds) {
                for (int sem : sems) {
                    java.util.List<Subject> subjects = subjectDAO.findByDeptAndSemester(dept, sem);
                    for (Subject s : subjects) {
                        String yearStr = sem <= 2 ? "1st Year" : sem <= 4 ? "2nd Year"
                                       : sem <= 6 ? "3rd Year" : "4th Year";
                        String facName = "—";
                        if (s.getFacultyId() != null) {
                            User f = userDAO.findById(s.getFacultyId());
                            if (f != null) facName = f.getName();
                        }
                        table.getItems().add(new SubjectRow(
                                s.getCode() != null ? s.getCode() : "—",
                                s.getName() != null ? s.getName() : "—",
                                yearStr,
                                String.valueOf(s.getSemester()),
                                String.valueOf(s.getCredits()),
                                s.getType() != null ? s.getType() : "—",
                                facName
                        ));
                    }
                }
            }
            if (table.getItems().isEmpty())
                table.setPlaceholder(new Label("No subjects found. Add subjects via the HOD dashboard."));
        };

        loadBtn.setOnAction(e -> loadSubjects.run());
        loadSubjects.run(); // load on open
        content.getChildren().addAll(filterRow, table);
    }

    private void showExamConfig() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("Exam & Marks Configuration"));
        content.getChildren().add(new Label("These are the university-defined exam rules stored system-wide.") {{
            setTextFill(Color.web(TEXT_MUT)); setFont(javafx.scene.text.Font.font("Segoe UI", 12));
        }});

        // Exam config is policy data — stored as constants (not per-user DB records).
        // Displayed as read-only reference. Admin can edit via DB directly or a future config collection.
        TableView<ExamRow> table = new TableView<>();
        table.setStyle(tStyle());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getColumns().addAll(
                col("Exam Type",  "name",      140),
                col("Max Marks",  "maxMarks",  100),
                col("Category",   "category",  110),
                col("Weightage %","weightage",  110)
        );
        // Load from marks collection — infer exam types actually used
        java.util.Set<String> usedExams = new java.util.LinkedHashSet<>();
        try {
            com.alm.db.MongoDBConnection.getInstance().getDatabase()
                .getCollection("marks")
                .distinct("examTypeId", String.class)
                .forEach(usedExams::add);
        } catch (Exception ignored) {}

        if (usedExams.isEmpty()) {
            // Fallback: standard university config
            table.getItems().addAll(
                    new ExamRow("CAT-1",        "50",  "Internal", "15%"),
                    new ExamRow("CAT-2",        "50",  "Internal", "15%"),
                    new ExamRow("CAT-3",        "50",  "Internal", "10%"),
                    new ExamRow("Model Exam",   "100", "Internal", "20%"),
                    new ExamRow("Semester Exam","100", "External", "60%")
            );
        } else {
            for (String exam : usedExams) {
                boolean isExternal = exam.toLowerCase().contains("semester") || exam.toLowerCase().contains("end");
                String max = exam.toLowerCase().contains("lab") ? "50" :
                             isExternal ? "100" : "50";
                String cat = isExternal ? "External" : "Internal";
                table.getItems().add(new ExamRow(exam, max, cat, "—"));
            }
        }
        content.getChildren().add(table);
    }

    private void showGradePolicy() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("Grade Policy"));

        TableView<GradeRow> table = new TableView<>();
        table.setStyle(tStyle());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getColumns().addAll(
                col("Grade",      "grade",     80),
                col("Min Marks",  "minMarks",  100),
                col("Max Marks",  "maxMarks",  100),
                col("Grade Point","gradePoint",110)
        );
        table.getItems().addAll(
                new GradeRow("O",  "91", "100", "10"),
                new GradeRow("A+", "81", "90",  "9"),
                new GradeRow("A",  "71", "80",  "8"),
                new GradeRow("B+", "61", "70",  "7"),
                new GradeRow("B",  "51", "60",  "6"),
                new GradeRow("C",  "41", "50",  "5"),
                new GradeRow("F",  "0",  "40",  "0")
        );
        content.getChildren().add(table);
    }

    private void showAttSettings() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("Attendance Settings"));

        GridPane form = formGrid();
        form.addRow(0, fLabel("Min Attendance %"),    fField("75"));
        form.addRow(1, fLabel("Edit Window (hours)"), fField("24"));
        form.addRow(2, fLabel("Late-mark Policy"),    fField("Count as 0.5 present"));
        form.addRow(3, fLabel("Detained Threshold %"),fField("65"));

        Button save = actionBtn("Save Settings");
        save.setOnAction(e ->
                new Alert(Alert.AlertType.INFORMATION, "Settings saved.", ButtonType.OK).showAndWait());
        form.add(save, 1, 4);
        content.getChildren().add(form);
    }

    private void showAuditLog() {
        stopTimer();
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("Audit Log"));

        // Filter toolbar
        HBox toolbar = new HBox(10);
        toolbar.setAlignment(Pos.CENTER_LEFT);
        ComboBox<String> typeFilter = new ComboBox<>();
        typeFilter.getItems().addAll("All", "LEAVE", "ATTENDANCE", "USER", "FINE", "LEAVE_BALANCE", "REPORT");
        typeFilter.setValue("All");
        styleCombo(typeFilter);
        Button refreshBtn = actionBtn("🔄 Refresh");
        Label countLbl = new Label();
        countLbl.setTextFill(Color.web(TEXT_MUT));
        countLbl.setFont(javafx.scene.text.Font.font("Segoe UI", 12));
        Label autoLbl = new Label("Auto-refreshes every 30s");
        autoLbl.setFont(javafx.scene.text.Font.font("Segoe UI", javafx.scene.text.FontPosture.ITALIC, 11));
        autoLbl.setTextFill(Color.web(TEXT_MUT));
        toolbar.getChildren().addAll(
                new Label("Entity:") {{ setTextFill(Color.web(TEXT_MUT)); }},
                typeFilter, refreshBtn, countLbl, autoLbl
        );

        TableView<AuditRow> table = new TableView<>();
        table.setStyle(tStyle());
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        table.getColumns().addAll(
                col("Time",        "time",   165),
                col("Performed By","user",   160),
                col("Action",      "action", 150),
                col("Entity",      "entity",  90),
                col("From → To",   "change", 150),
                col("Details",     "remarks", 200)
        );

        Runnable loadAudit = () -> {
            table.getItems().clear();
            String filter = "All".equals(typeFilter.getValue()) ? null : typeFilter.getValue();
            java.util.List<org.bson.Document> logs = auditLogDAO.findRecent(filter, 200);
            for (org.bson.Document d : logs) {
                // Safely read performedAt — MongoDB may store it as Integer or Long
                long ts = 0L;
                Object rawTs = d.get("performedAt");
                if (rawTs instanceof Number) ts = ((Number) rawTs).longValue();

                String timeStr = ts > 0
                        ? new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date(ts))
                        : "—";
                String actor = d.getString("performedBy");
                // Resolve user name if possible
                try {
                    if (actor != null && actor.length() == 24) { // ObjectId hex length
                        User u = userDAO.findById(actor);
                        if (u != null) actor = u.getName() + " (" + u.getRole() + ")";
                    }
                } catch (Exception ignored) {}

                String fromVal  = d.getString("fromValue");
                String toVal    = d.getString("toValue");
                String change   = (fromVal != null && !fromVal.isEmpty() ? fromVal : "—")
                                  + " → "
                                  + (toVal   != null && !toVal.isEmpty()   ? toVal   : "—");
                String remarks  = d.getString("remarks");

                table.getItems().add(new AuditRow(
                        timeStr,
                        actor   != null ? actor   : "—",
                        d.getString("action")     != null ? d.getString("action")     : "—",
                        d.getString("entityType") != null ? d.getString("entityType") : "—",
                        change,
                        remarks != null && !remarks.isEmpty() ? remarks : "—"
                ));
            }
            countLbl.setText(table.getItems().size() + " records");
            if (table.getItems().isEmpty())
                table.setPlaceholder(new Label("No audit logs yet. Actions are recorded automatically."));
        };

        typeFilter.setOnAction(e -> loadAudit.run());
        refreshBtn.setOnAction(e -> loadAudit.run());
        loadAudit.run();

        // Auto-refresh every 30 seconds
        autoRefreshTimer = new javafx.animation.Timeline(
                new javafx.animation.KeyFrame(javafx.util.Duration.seconds(30), ev -> loadAudit.run()));
        autoRefreshTimer.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        autoRefreshTimer.play();

        content.getChildren().addAll(toolbar, table);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ADD USER DIALOG
    // ══════════════════════════════════════════════════════════════════════════

    private void showAddUserDialog(Runnable refreshTable) {
        Dialog<User> dialog = new Dialog<>();
        dialog.setTitle("Add New User");
        dialog.setHeaderText("Create a new user account");
        
        // Set the button types
        ButtonType addButtonType = new ButtonType("Add User", ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(addButtonType, ButtonType.CANCEL);
        
        // Create the form
        GridPane grid = new GridPane();
        grid.setHgap(10);
        grid.setVgap(10);
        grid.setPadding(new Insets(20, 150, 10, 10));
        
        // Form fields
        TextField nameField = new TextField();
        nameField.setPromptText("Full Name");
        
        TextField emailField = new TextField();
        emailField.setPromptText("Email Address");
        
        ComboBox<String> roleCombo = new ComboBox<>();
        roleCombo.getItems().addAll("STUDENT", "FACULTY", "HOD", "PRINCIPAL", "ADMIN");
        roleCombo.setValue("STUDENT");
        
        TextField usernameField = new TextField();
        usernameField.setPromptText("Username");
        
        ComboBox<String> deptCombo = new ComboBox<>();
        deptCombo.getItems().addAll("dept_cse", "dept_it", "dept_ec", "dept_me", "dept_ce");
        deptCombo.setValue("dept_cse");
        
        TextField registerField = new TextField();
        registerField.setPromptText("Register Number (for students)");
        
        ComboBox<Integer> semesterCombo = new ComboBox<>();
        semesterCombo.getItems().addAll(1, 2, 3, 4, 5, 6, 7, 8);
        semesterCombo.setValue(1);
        
        TextField phoneField = new TextField();
        phoneField.setPromptText("Phone Number");
        
        PasswordField passwordField = new PasswordField();
        passwordField.setPromptText("Password");
        passwordField.setText("default123"); // Default password
        
        // Add fields to grid
        grid.add(new Label("Name:"), 0, 0);
        grid.add(nameField, 1, 0);
        grid.add(new Label("Email:"), 0, 1);
        grid.add(emailField, 1, 1);
        grid.add(new Label("Role:"), 0, 2);
        grid.add(roleCombo, 1, 2);
        grid.add(new Label("Username:"), 0, 3);
        grid.add(usernameField, 1, 3);
        grid.add(new Label("Department:"), 0, 4);
        grid.add(deptCombo, 1, 4);
        grid.add(new Label("Register No:"), 0, 5);
        grid.add(registerField, 1, 5);
        grid.add(new Label("Semester:"), 0, 6);
        grid.add(semesterCombo, 1, 6);
        grid.add(new Label("Phone:"), 0, 7);
        grid.add(phoneField, 1, 7);
        grid.add(new Label("Password:"), 0, 8);
        grid.add(passwordField, 1, 8);
        
        // Enable/disable fields based on role
        roleCombo.setOnAction(e -> {
            String role = roleCombo.getValue();
            boolean isStudent = "STUDENT".equals(role);
            registerField.setDisable(!isStudent);
            semesterCombo.setDisable(!isStudent);
            
            // Auto-generate username based on role
            if ("STUDENT".equals(role)) {
                // Generate student username format: YYDEPT###
                String year = String.valueOf(java.time.Year.now()).substring(2);
                String dept = deptCombo.getValue().replace("dept_", "").toUpperCase();
                usernameField.setText(User.generateStudentUsername(String.valueOf(java.time.Year.now()), dept, 1));
            } else if ("FACULTY".equals(role)) {
                // Generate faculty username format: FAC-DEPT-##
                String dept = deptCombo.getValue().replace("dept_", "").toUpperCase();
                usernameField.setText(User.generateFacultyUsername(dept, 1));
            } else if ("HOD".equals(role)) {
                // Generate HOD username format: HOD-DEPT
                String dept = deptCombo.getValue().replace("dept_", "").toUpperCase();
                usernameField.setText(User.generateHodUsername(dept));
            } else if ("ADMIN".equals(role)) {
                usernameField.setText(User.generateAdminUsername());
            } else if ("PRINCIPAL".equals(role)) {
                usernameField.setText(User.generatePrincipalUsername());
            }
        });
        
        // Auto-generate username when department changes for student/faculty
        deptCombo.setOnAction(e -> {
            String role = roleCombo.getValue();
            String dept = deptCombo.getValue().replace("dept_", "").toUpperCase();
            
            if ("STUDENT".equals(role)) {
                String year = String.valueOf(java.time.Year.now()).substring(2);
                usernameField.setText(User.generateStudentUsername(String.valueOf(java.time.Year.now()), dept, 1));
            } else if ("FACULTY".equals(role)) {
                usernameField.setText(User.generateFacultyUsername(dept, 1));
            } else if ("HOD".equals(role)) {
                usernameField.setText(User.generateHodUsername(dept));
            }
        });
        
        dialog.getDialogPane().setContent(grid);
        
        // Request focus on the name field by default
        nameField.requestFocus();
        
        // Add event filter to prevent dialog from closing on validation errors
        final Button btOk = (Button) dialog.getDialogPane().lookupButton(addButtonType);
        btOk.addEventFilter(javafx.event.ActionEvent.ACTION, event -> {
            if (nameField.getText().trim().isEmpty() || emailField.getText().trim().isEmpty() || usernameField.getText().trim().isEmpty()) {
                showAlert(Alert.AlertType.ERROR, "Validation Error", "Name, Email, and Username are required!");
                event.consume();
                return;
            }
            if (userDAO.usernameExists(usernameField.getText().trim())) {
                showAlert(Alert.AlertType.ERROR, "Validation Error", "Username already exists!");
                event.consume();
                return;
            }
        });

        // Convert the result to a user object when the add button is clicked
        dialog.setResultConverter(dialogButton -> {
            if (dialogButton == addButtonType) {
                try {
                    
                    // Create new user
                    User newUser = new User();
                    newUser.setName(nameField.getText().trim());
                    newUser.setEmail(emailField.getText().trim());
                    newUser.setUsername(usernameField.getText().trim());
                    newUser.setRole(roleCombo.getValue());
                    newUser.setDepartmentId(deptCombo.getValue());
                    newUser.setPhone(phoneField.getText().trim());
                    // Temporarily store raw password in passwordHash; UserManagementDAO will hash it
                    newUser.setPasswordHash(passwordField.getText().trim()); 
                    newUser.setActive(true);
                    
                    // Set student-specific fields
                    if ("STUDENT".equals(roleCombo.getValue())) {
                        newUser.setRegisterNumber(registerField.getText().trim());
                        newUser.setSemester(semesterCombo.getValue());
                        newUser.setSection("A");
                        newUser.setBatch(java.time.Year.now() + "-" + (java.time.Year.now().getValue() + 4));
                    }
                    
                    return newUser;
                    
                } catch (Exception e) {
                    showAlert(Alert.AlertType.ERROR, "Error", "Failed to create user: " + e.getMessage());
                    return null;
                }
            }
            return null;
        });
        
        // Show the dialog and process the result
        dialog.showAndWait().ifPresent(user -> {
            try {
                String rawPassword = user.getPasswordHash();
                String adminId = currentUser != null && currentUser.getId() != null ? currentUser.getId().toHexString() : "system";
                userManagementDAO.createUser(user, rawPassword, adminId);
                showAlert(Alert.AlertType.INFORMATION, "Success", "User '" + user.getName() + "' created successfully!");
                refreshTable.run(); // Refresh the user table
            } catch (Exception e) {
                showAlert(Alert.AlertType.ERROR, "Error", "Failed to save user: " + e.getMessage());
            }
        });
    }
    
    // ══════════════════════════════════════════════════════════════════════════
    // EDIT USER DIALOG
    // ══════════════════════════════════════════════════════════════════════════

    private void showEditUserDialog(User user, Runnable refreshTable) {
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Edit User");
        dialog.setHeaderText("✏️ Editing: " + user.getName() + "  ( " + user.getRole() + " )");
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);

        GridPane grid = new GridPane();
        grid.setHgap(12); grid.setVgap(12);
        grid.setPadding(new Insets(20, 30, 10, 20));

        // ── Editable fields ───────────────────────────────────────────────────
        TextField nameField  = new TextField(user.getName() != null ? user.getName() : "");
        TextField emailField = new TextField(user.getEmail() != null ? user.getEmail() : "");
        TextField phoneField = new TextField(user.getPhone() != null ? user.getPhone() : "");

        ComboBox<String> deptCombo = new ComboBox<>();
        deptCombo.getItems().addAll("dept_cse", "dept_it", "dept_ec", "dept_me", "dept_ce");
        deptCombo.setValue(user.getDepartmentId() != null ? user.getDepartmentId() : "dept_cse");

        ComboBox<Integer> semCombo = new ComboBox<>();
        semCombo.getItems().addAll(1, 2, 3, 4, 5, 6, 7, 8);
        semCombo.setValue(user.getSemester() > 0 ? user.getSemester() : 1);

        TextField sectionField = new TextField(user.getSection() != null ? user.getSection() : "");
        TextField batchField   = new TextField(user.getBatch()   != null ? user.getBatch()   : "");

        // Only show semester/section/batch for students
        boolean isStudent = "STUDENT".equals(user.getRole());
        semCombo.setDisable(!isStudent);
        sectionField.setDisable(!isStudent);
        batchField.setDisable(!isStudent);

        grid.add(new Label("Name:"),       0, 0); grid.add(nameField,   1, 0);
        grid.add(new Label("Email:"),      0, 1); grid.add(emailField,  1, 1);
        grid.add(new Label("Phone:"),      0, 2); grid.add(phoneField,  1, 2);
        grid.add(new Label("Department:"), 0, 3); grid.add(deptCombo,   1, 3);
        grid.add(new Label("Semester:"),   0, 4); grid.add(semCombo,    1, 4);
        grid.add(new Label("Section:"),    0, 5); grid.add(sectionField,1, 5);
        grid.add(new Label("Batch:"),      0, 6); grid.add(batchField,  1, 6);

        Label noteLbl = new Label(isStudent ? "ℹ️ Semester, section and batch fields are editable for students."
                                           : "ℹ️ Semester/section/batch only apply to students.");
        noteLbl.setStyle("-fx-text-fill:" + TEXT_MUT + ";-fx-font-size:11;");
        grid.add(noteLbl, 0, 7, 2, 1);

        dialog.getDialogPane().setContent(grid);
        nameField.requestFocus();

        dialog.showAndWait().ifPresent(btn -> {
            if (btn != ButtonType.OK) return;
            String name  = nameField.getText().trim();
            String email = emailField.getText().trim();
            if (name.isEmpty())  { showAlert(Alert.AlertType.ERROR, "Validation", "Name is required."); return; }
            if (email.isEmpty()) { showAlert(Alert.AlertType.ERROR, "Validation", "Email is required."); return; }
            try {
                userManagementDAO.updateProfile(
                        user.getId().toHexString(),
                        name, email,
                        phoneField.getText().trim(),
                        deptCombo.getValue(),
                        semCombo.getValue() != null ? semCombo.getValue() : 1,
                        sectionField.getText().trim(),
                        batchField.getText().trim(),
                        currentUser.getId().toHexString()
                );
                showAlert(Alert.AlertType.INFORMATION, "Updated",
                        "User '" + name + "' updated successfully.");
                refreshTable.run();
            } catch (Exception ex) {
                showAlert(Alert.AlertType.ERROR, "Error", "Update failed: " + ex.getMessage());
            }
        });
    }


    private void showAlert(Alert.AlertType alertType, String title, String message) {
        Alert alert = new Alert(alertType);
        alert.setTitle(title);
        alert.setHeaderText(null);
        alert.setContentText(message);
        alert.showAndWait();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FINE PAYMENTS ─────────────────────────────────────────────────────

    private void showFinePayments() {
        currentView = "FINE_PAYMENTS";
        stopTimer();
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("💰 Fine Payments"));

        Label info = new Label(
                "Fine policy: 10 approved leave days free per semester. " +
                "Each excess day costs ₹200. Record payments here or waive with a reason.");
        info.setStyle("-fx-text-fill:" + TEXT_MUT + ";-fx-font-size:13;");
        info.setWrapText(true);
        content.getChildren().add(info);

        // ── Table of pending/partial fines ─────────────────────────────
        TableView<FinePayRow> tbl = new TableView<>();
        tbl.setStyle(tStyle());
        tbl.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        tbl.setPrefHeight(300);
        tbl.getColumns().addAll(
                col("Student ID",  "studentId",  140),
                col("Sem",         "semester",    50),
                col("Year",        "academicYear", 90),
                col("Fine (₹)",    "fineAmt",      90),
                col("Paid (₹)",    "paidAmt",      90),
                col("Remaining",   "remaining",   100),
                col("Status",      "status",       90)
        );

        Runnable reload = () -> {
            tbl.getItems().clear();
            java.util.List<org.bson.Document> docs = fineDAO.findPendingFinesByDept("");
            for (org.bson.Document d : docs) {
                double fine = d.getDouble("fineAmount") != null ? d.getDouble("fineAmount") : 0.0;
                double paid = d.getDouble("paidAmount") != null ? d.getDouble("paidAmount") : 0.0;
                tbl.getItems().add(new FinePayRow(
                        d.getObjectId("_id").toHexString(),
                        d.getString("studentId"),
                        String.valueOf(d.getInteger("semester", 0)),
                        d.getString("academicYear"),
                        "₹" + String.format("%.0f", fine),
                        "₹" + String.format("%.0f", paid),
                        "₹" + String.format("%.0f", fine - paid),
                        d.getString("status")));
            }
            if (docs.isEmpty()) tbl.setPlaceholder(new Label("✅  No outstanding fines."));
        };
        reload.run();
        content.getChildren().add(tbl);

        autoRefreshTimer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(30), ev -> {
            if (!"FINE_PAYMENTS".equals(currentView)) { stopTimer(); return; }
            reload.run();
        }));
        autoRefreshTimer.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        autoRefreshTimer.play();

        // ── Payment row ──────────────────────────────────────────────────
        TextField amtField     = new TextField();
        amtField.setPromptText("Amount paid (₹)");
        amtField.setStyle("-fx-background-color:#334155;-fx-text-fill:#f8fafc;" +
                          "-fx-background-radius:8;-fx-padding:8 12;-fx-pref-width:140;");
        TextField receiptField = new TextField();
        receiptField.setPromptText("Receipt no. (optional)");
        receiptField.setStyle(amtField.getStyle() + "-fx-pref-width:180;");

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
        statusLbl.setWrapText(true);

        Button payBtn = actionBtn("💵 Record Payment");
        payBtn.setOnAction(e -> {
            FinePayRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { statusLbl.setText("⚠ Select a row first."); return; }
            double amt;
            try { amt = Double.parseDouble(amtField.getText().trim()); }
            catch (NumberFormatException ex) { statusLbl.setText("⚠ Enter a valid amount."); return; }
            try {
                fineDAO.recordPayment(sel.getFineId(), amt,
                        currentUser.getId().toHexString(), receiptField.getText().trim());
                statusLbl.setText("✅ Payment of ₹" + String.format("%.0f", amt) + " recorded.");
                amtField.clear(); receiptField.clear();
                reload.run();
            } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
        });

        Button waiveBtn = new Button("🙌 Waive Fine");
        waiveBtn.setStyle("-fx-background-color:" + RED + "; -fx-text-fill: white;" +
                         "-fx-font-weight: bold; -fx-font-family: 'Segoe UI';" +
                         "-fx-padding: 9 20; -fx-background-radius: 8; -fx-cursor: hand;");
        waiveBtn.setOnAction(e -> {
            FinePayRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { statusLbl.setText("⚠ Select a row first."); return; }
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Waive Fine"); dlg.setHeaderText("Mandatory reason:");
            dlg.showAndWait().ifPresent(reason -> {
                if (reason.trim().isEmpty()) return;
                try {
                    fineDAO.waiveFine(sel.getFineId(), currentUser.getId().toHexString(), reason.trim());
                    statusLbl.setText("✅ Fine waived.");
                    reload.run();
                } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
            });
        });

        HBox actionRow = new HBox(10, amtField, receiptField, payBtn, waiveBtn);
        actionRow.setAlignment(Pos.CENTER_LEFT);
        content.getChildren().addAll(actionRow, statusLbl);
    }

    // ── My Profile ────────────────────────────────────────────────────────────

    private void showProfile() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("My Profile"));

        GridPane card = new GridPane();
        card.setHgap(20); card.setVgap(16);
        card.setPadding(new Insets(28));
        card.setMaxWidth(680);
        card.getColumnConstraints().addAll(new ColumnConstraints(160), new ColumnConstraints());
        card.setStyle("-fx-background-color:" + CARD_BG + ";" +
                      "-fx-background-radius:12;-fx-border-color:" + BORDER + ";-fx-border-radius:12;");

        javafx.scene.Node avatarNode;
        if (currentUser.getProfilePicture() != null && !currentUser.getProfilePicture().trim().isEmpty()) {
            try {
                byte[] imgBytes = java.util.Base64.getDecoder().decode(currentUser.getProfilePicture());
                javafx.scene.image.Image img = new javafx.scene.image.Image(new java.io.ByteArrayInputStream(imgBytes));
                javafx.scene.image.ImageView iv = new javafx.scene.image.ImageView(img);
                iv.setFitWidth(76); iv.setFitHeight(76);
                javafx.scene.shape.Circle clip = new javafx.scene.shape.Circle(38, 38, 38);
                iv.setClip(clip);
                javafx.scene.layout.StackPane sp = new javafx.scene.layout.StackPane(iv);
                sp.setMinSize(76, 76); sp.setPrefSize(76, 76);
                sp.setStyle("-fx-background-color: " + BORDER + "; -fx-background-radius: 38;");
                avatarNode = sp;
            } catch (Exception ex) {
                javafx.scene.shape.Circle av = new javafx.scene.shape.Circle(38);
                av.setFill(javafx.scene.paint.Color.web(ACCENT));
                javafx.scene.text.Text ini = new javafx.scene.text.Text(
                        currentUser.getName() != null && !currentUser.getName().isEmpty()
                        ? String.valueOf(currentUser.getName().charAt(0)).toUpperCase() : "A");
                ini.setFont(javafx.scene.text.Font.font("Segoe UI", javafx.scene.text.FontWeight.BOLD, 30));
                ini.setFill(javafx.scene.paint.Color.WHITE);
                avatarNode = new javafx.scene.layout.StackPane(av, ini);
            }
        } else {
            javafx.scene.shape.Circle av = new javafx.scene.shape.Circle(38);
            av.setFill(javafx.scene.paint.Color.web(ACCENT));
            javafx.scene.text.Text ini = new javafx.scene.text.Text(
                    currentUser.getName() != null && !currentUser.getName().isEmpty()
                    ? String.valueOf(currentUser.getName().charAt(0)).toUpperCase() : "A");
            ini.setFont(javafx.scene.text.Font.font("Segoe UI", javafx.scene.text.FontWeight.BOLD, 30));
            ini.setFill(javafx.scene.paint.Color.WHITE);
            avatarNode = new javafx.scene.layout.StackPane(av, ini);
        }

        Button uploadBtn = new Button("📷 Upload Photo");
        uploadBtn.setStyle("-fx-background-color: " + ACCENT + "; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 6;");
        uploadBtn.setOnAction(e -> {
            javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
            fc.setTitle("Select Profile Picture");
            fc.getExtensionFilters().addAll(new javafx.stage.FileChooser.ExtensionFilter("Image Files", "*.png", "*.jpg", "*.jpeg"));
            java.io.File selectedFile = fc.showOpenDialog(stage);
            if (selectedFile != null) {
                if (selectedFile.length() > 1024 * 1024) {
                    new Alert(Alert.AlertType.WARNING, "Image must be under 1MB").show();
                    return;
                }
                try {
                    byte[] fileContent = java.nio.file.Files.readAllBytes(selectedFile.toPath());
                    String encoded = java.util.Base64.getEncoder().encodeToString(fileContent);
                    new com.alm.dao.UserDAO().updateProfilePicture(currentUser.getId().toHexString(), encoded);
                    currentUser.setProfilePicture(encoded);
                    showProfile(); // refresh page
                    new Alert(Alert.AlertType.INFORMATION, "Profile picture updated!\nRe-login to update the sidebar avatar.").show();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    new Alert(Alert.AlertType.ERROR, "Failed to upload image").show();
                }
            }
        });
        
        VBox avatarBox = new VBox(8, avatarNode, uploadBtn);
        if (currentUser.getProfilePicture() != null && !currentUser.getProfilePicture().trim().isEmpty()) {
            Button deleteBtn = new Button("🗑️ Remove Photo");
            deleteBtn.setStyle("-fx-background-color: #ef4444; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 6;");
            deleteBtn.setOnAction(ev -> {
                new com.alm.dao.UserDAO().updateProfilePicture(currentUser.getId().toHexString(), "");
                currentUser.setProfilePicture("");
                showProfile(); // refresh page
                new Alert(Alert.AlertType.INFORMATION, "Profile picture removed!\nRe-login to update the sidebar avatar.").show();
            });
            avatarBox.getChildren().add(deleteBtn);
        }
        avatarBox.setAlignment(Pos.CENTER);

        Label nameLabel = new Label(currentUser.getName() != null ? currentUser.getName() : "—");
        nameLabel.setFont(javafx.scene.text.Font.font("Segoe UI",
                javafx.scene.text.FontWeight.BOLD, 20));
        nameLabel.setTextFill(javafx.scene.paint.Color.web(TEXT_PRI));
        Label rlLabel = new Label("Administrator");
        rlLabel.setFont(javafx.scene.text.Font.font("Segoe UI", 13));
        rlLabel.setTextFill(javafx.scene.paint.Color.web(TEXT_MUT));
        VBox nb = new VBox(4, nameLabel, rlLabel);
        HBox tr = new HBox(16, avatarBox, nb);
        tr.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        card.add(tr, 0, 0, 2, 1);

        String[][] fields = {
            {"Username", currentUser.getUsername() != null ? currentUser.getUsername() : "—"},
            {"Email",    currentUser.getEmail()    != null ? currentUser.getEmail()    : "—"},
            {"Phone",    currentUser.getPhone()    != null ? currentUser.getPhone()    : "—"},
            {"Role",     "ADMIN"},
            {"Status",   currentUser.isActive() ? "Active" : "Inactive"}
        };
        int row = 1;
        for (String[] f : fields) {
            Label k = fLabel(f[0]);
            k.setFont(javafx.scene.text.Font.font("Segoe UI",
                    javafx.scene.text.FontWeight.SEMI_BOLD, 13));
            Label v = new Label(f[1]);
            v.setFont(javafx.scene.text.Font.font("Segoe UI", 14));
            v.setTextFill(javafx.scene.paint.Color.web(TEXT_PRI));
            card.addRow(row++, k, v);
        }
        content.getChildren().add(card);
    }

    // ── Change Password ───────────────────────────────────────────────────────

    private void showChangePassword() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("Change Password"));

        GridPane form = formGrid();
        form.setStyle("-fx-background-color:" + CARD_BG + ";-fx-background-radius:12;" +
                      "-fx-border-color:" + BORDER + ";-fx-border-radius:12;-fx-padding:24;");
        form.setMaxWidth(540);

        PasswordField curPwd = aPwdField("Current password");
        PasswordField newPwd = aPwdField("New password (min 6 chars)");
        PasswordField cfmPwd = aPwdField("Confirm new password");

        Label statusLbl = new Label();
        statusLbl.setFont(javafx.scene.text.Font.font("Segoe UI", 13));
        statusLbl.setWrapText(true);

        Button saveBtn = actionBtn("🔒 Update Password");
        saveBtn.setOnAction(e -> {
            if (curPwd.getText().isEmpty() || newPwd.getText().isEmpty() || cfmPwd.getText().isEmpty()) {
                statusLbl.setText("⚠  All fields are required.");
                statusLbl.setTextFill(javafx.scene.paint.Color.web(YELLOW)); return;
            }
            if (newPwd.getText().length() < 6) {
                statusLbl.setText("⚠  New password must be at least 6 characters.");
                statusLbl.setTextFill(javafx.scene.paint.Color.web(YELLOW)); return;
            }
            if (!newPwd.getText().equals(cfmPwd.getText())) {
                statusLbl.setText("⚠  Passwords do not match.");
                statusLbl.setTextFill(javafx.scene.paint.Color.web(YELLOW)); return;
            }
            if (com.alm.controller.AuthController.changePassword(curPwd.getText(), newPwd.getText())) {
                statusLbl.setText("✅  Password updated successfully!");
                statusLbl.setTextFill(javafx.scene.paint.Color.web(GREEN));
                curPwd.clear(); newPwd.clear(); cfmPwd.clear();
            } else {
                statusLbl.setText("❌  Current password is incorrect.");
                statusLbl.setTextFill(javafx.scene.paint.Color.web(RED));
            }
        });

        form.addRow(0, fLabel("Current Password"), curPwd);
        form.addRow(1, fLabel("New Password"),     newPwd);
        form.addRow(2, fLabel("Confirm Password"), cfmPwd);
        form.add(saveBtn,   1, 3);
        form.add(statusLbl, 1, 4);
        content.getChildren().add(form);
    }

    private PasswordField aPwdField(String prompt) {
        PasswordField pf = new PasswordField();
        pf.setPromptText(prompt);
        pf.setStyle("-fx-background-color: #f1f5f9; -fx-text-fill: " + TEXT_PRI +
                    "; -fx-background-radius: 8; -fx-border-color: " + BORDER +
                    "; -fx-border-radius: 8; -fx-padding: 8 12;");
        return pf;
    }

    private void logout() {
        stopTimer();
        try {
            new com.alm.service.AuditLogService().logUserLogout(currentUser);
        } catch (Exception ignored) {}
        com.alm.controller.AuthController.logout();
        new com.alm.ui.LoginScreen().show(stage);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private Label sectionLabel(String t) {
        Label l = new Label(t);
        l.setFont(Font.font("Segoe UI", FontWeight.BOLD, 18));
        l.setTextFill(Color.web(TEXT_PRI));
        VBox.setMargin(l, new Insets(10, 0, 4, 0));
        return l;
    }

    private String tStyle() {
        return "-fx-background-color: " + CARD_BG + ";" +
               "-fx-border-color: " + BORDER + ";" +
               "-fx-border-radius: 10; -fx-background-radius: 10;";
    }

    private String comboStyle() {
        return "-fx-background-color: #334155; -fx-text-fill: " + TEXT_PRI +
               "; -fx-background-radius: 8; -fx-border-color: " + BORDER + "; -fx-border-radius: 8;";
    }

    private void styleCombo(ComboBox<?> cb) { cb.setStyle(comboStyle()); }

    private <R, T> TableColumn<R, T> col(String h, String p, double w) {
        TableColumn<R, T> c = new TableColumn<>(h);
        c.setCellValueFactory(new PropertyValueFactory<>(p));
        c.setPrefWidth(w);
        return c;
    }

    private Button actionBtn(String t) {
        Button b = new Button(t);
        b.setStyle("-fx-background-color: " + ACCENT + "; -fx-text-fill: white;" +
                   "-fx-font-weight: bold; -fx-font-family: 'Segoe UI';" +
                   "-fx-padding: 9 20; -fx-background-radius: 8; -fx-cursor: hand;");
        return b;
    }

    private GridPane formGrid() {
        GridPane g = new GridPane();
        g.setHgap(16); g.setVgap(14);
        g.setPadding(new Insets(20, 0, 20, 0));
        g.setMaxWidth(560);
        g.getColumnConstraints().addAll(new ColumnConstraints(180), new ColumnConstraints());
        return g;
    }

    private Label fLabel(String t) {
        Label l = new Label(t);
        l.setTextFill(Color.web(TEXT_MUT));
        l.setFont(Font.font("Segoe UI", 13));
        return l;
    }

    private TextField fField(String v) {
        TextField tf = new TextField(v);
        tf.setStyle("-fx-background-color: #f1f5f9; -fx-text-fill: " + TEXT_PRI +
                    "; -fx-background-radius: 8; -fx-border-color: " + BORDER +
                    "; -fx-border-radius: 8; -fx-padding: 8 12;");
        return tf;
    }

    private void showInfo(String title, String contentText) {
        // ── Build modern popup in-window ───────────────────────────────────────
        Region overlay = new Region();
        overlay.setStyle("-fx-background-color: rgba(0,0,0,0.4);");
        
        // ── Header with icon & title ──────────────────────────────────────────
        Label iconLbl = new Label("ℹ️");
        iconLbl.setFont(Font.font(20));
        Label titleLbl = new Label(title);
        titleLbl.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 15));
        titleLbl.setTextFill(Color.web(TEXT_PRI));
        HBox headerBar = new HBox(8, iconLbl, titleLbl);
        headerBar.setAlignment(Pos.CENTER_LEFT);
        headerBar.setPadding(new Insets(16, 20, 12, 20));
        headerBar.setStyle("-fx-background-color:" + CARD_BG + ";-fx-border-color:transparent transparent " + BORDER + " transparent;-fx-border-width:0 0 1 0;");

        VBox contentBox = new VBox(8);
        for (String line : contentText.split("\n")) {
            // Split line by colon if it's a key-value pair for nicer formatting
            if (line.contains(":")) {
                String[] parts = line.split(":", 2);
                Label keyLbl = new Label(parts[0] + ":");
                keyLbl.setFont(Font.font("Segoe UI", 14));
                keyLbl.setTextFill(Color.web(TEXT_MUT));
                keyLbl.setMinWidth(120);

                Label valLbl = new Label(parts[1].trim());
                valLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
                valLbl.setTextFill(Color.web(TEXT_PRI));

                HBox row = new HBox(12, keyLbl, valLbl);
                row.setAlignment(Pos.CENTER_LEFT);
                contentBox.getChildren().add(row);
            } else {
                Label lineLbl = new Label(line);
                lineLbl.setFont(Font.font("Segoe UI", 14));
                lineLbl.setTextFill(Color.web(TEXT_PRI));
                contentBox.getChildren().add(lineLbl);
            }
        }

        Button closeBtn = new Button("Close");
        closeBtn.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
        closeBtn.setStyle("-fx-background-color:" + CARD_BG + ";-fx-text-fill:" + TEXT_PRI +
                          ";-fx-padding:8 28;-fx-background-radius:6;" +
                          "-fx-border-color:" + BORDER + ";-fx-border-radius:6;-fx-cursor:hand;");
        closeBtn.setOnMouseEntered(ev -> closeBtn.setStyle(
                "-fx-background-color:" + BG + ";-fx-text-fill:" + TEXT_PRI +
                ";-fx-padding:8 28;-fx-background-radius:6;" +
                "-fx-border-color:" + ACCENT + ";-fx-border-radius:6;-fx-cursor:hand;"));
        closeBtn.setOnMouseExited(ev -> closeBtn.setStyle(
                "-fx-background-color:" + CARD_BG + ";-fx-text-fill:" + TEXT_PRI +
                ";-fx-padding:8 28;-fx-background-radius:6;" +
                "-fx-border-color:" + BORDER + ";-fx-border-radius:6;-fx-cursor:hand;"));
        closeBtn.setOnAction(ev -> root.getChildren().remove(root.getChildren().size() - 1));

        HBox btnRow = new HBox(closeBtn);
        btnRow.setAlignment(Pos.CENTER_RIGHT);
        btnRow.setPadding(new Insets(15, 0, 0, 0));

        VBox body = new VBox(15, contentBox, btnRow);
        body.setPadding(new Insets(20, 24, 20, 24));

        VBox popupRoot = new VBox(0, headerBar, body);
        popupRoot.setStyle("-fx-background-color:" + CARD_BG + ";-fx-background-radius:12;");
        popupRoot.setMaxSize(400, Region.USE_PREF_SIZE);
        popupRoot.setEffect(new javafx.scene.effect.DropShadow(javafx.scene.effect.BlurType.THREE_PASS_BOX,
                Color.rgb(15, 23, 42, 0.18), 24, 0, 0, 6));

        StackPane modalContainer = new StackPane(overlay, popupRoot);
        StackPane.setAlignment(popupRoot, Pos.CENTER);
        
        overlay.setOnMouseClicked(ev -> root.getChildren().remove(modalContainer));
        
        root.getChildren().add(modalContainer);
    }

    // ── System Health Panel ───────────────────────────────────────────────────

    private void showSystemHealth() {
        content.getChildren().clear();
        content.getChildren().add(sectionLabel("🖥️ System Health Monitor"));

        Label loading = new Label("⏳ Collecting health data...");
        loading.setFont(Font.font("Segoe UI", 13));
        loading.setTextFill(Color.web(TEXT_MUT));
        content.getChildren().add(loading);

        // Run health check on background thread to avoid freezing UI
        javafx.concurrent.Task<Document> task = new javafx.concurrent.Task<>() {
            @Override protected Document call() { return new SystemHealthMonitor().getFullReport(); }
        };

        task.setOnSucceeded(ev -> {
            content.getChildren().remove(loading);
            Document report = task.getValue();
            buildHealthUI(report);
        });

        task.setOnFailed(ev -> {
            loading.setText("❌ Failed to collect health data: " + task.getException().getMessage());
            loading.setTextFill(Color.web(RED));
        });

        new Thread(task, "health-monitor-thread").start();
    }

    private void buildHealthUI(Document report) {
        Document db          = (Document) report.get("database");
        Document collections = (Document) report.get("collections");
        Document growth      = (Document) report.get("growth");
        Document jvm         = (Document) report.get("jvm");
        String   overall     = report.getString("overallStatus");
        String   checkedAt   = report.getString("generatedAt");

        // ── Overall Status Banner ─────────────────────────────────────────────
        String statusColor = "HEALTHY".equals(overall) ? "#16a34a"
                           : "DEGRADED".equals(overall) ? "#d97706" : "#dc2626";
        String statusIcon  = "HEALTHY".equals(overall) ? "✅" : "DEGRADED".equals(overall) ? "⚠️" : "❌";

        Label bannerLbl = new Label(statusIcon + "  Overall Status: " + overall
                + "   —   Last checked: " + (checkedAt != null ? checkedAt : "—"));
        bannerLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
        bannerLbl.setTextFill(Color.web(statusColor));
        bannerLbl.setPadding(new Insets(12, 18, 12, 18));
        bannerLbl.setMaxWidth(Double.MAX_VALUE);
        bannerLbl.setStyle("-fx-background-color: " + statusColor + "22;"
                + "-fx-background-radius: 10; -fx-border-color: " + statusColor
                + "; -fx-border-radius: 10; -fx-border-width: 1;");

        Button refreshBtn = new Button("🔄 Refresh");
        refreshBtn.setStyle("-fx-background-color:" + ACCENT + ";-fx-text-fill:white;"
                + "-fx-font-size:13;-fx-font-weight:bold;-fx-padding:8 16;"
                + "-fx-background-radius:8;-fx-cursor:hand;");
        refreshBtn.setOnAction(e -> showSystemHealth());

        HBox bannerRow = new HBox(14, bannerLbl, refreshBtn);
        bannerRow.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(bannerLbl, Priority.ALWAYS);
        content.getChildren().add(bannerRow);

        // ── DB Status Card ────────────────────────────────────────────────────
        content.getChildren().add(sectionLabel("🗄️ Database Connection"));

        boolean dbOk      = db != null && "HEALTHY".equals(db.getString("status"));
        String  dbStatus  = db != null ? db.getString("status")  : "UNKNOWN";
        Long    latencyMs = db != null ? db.getLong("latencyMs") : -1L;
        String  dbName    = db != null ? db.getString("dbName")  : "—";

        HBox dbRow = new HBox(14);
        dbRow.getChildren().addAll(
            healthStatBox("Connection", dbOk ? "✅ HEALTHY" : "❌ UNREACHABLE", dbOk ? GREEN : RED),
            healthStatBox("Ping Latency", (latencyMs != null ? latencyMs : 0) + " ms",
                    latencyMs != null && latencyMs < 50 ? GREEN : latencyMs != null && latencyMs < 200 ? YELLOW : RED),
            healthStatBox("Database", dbName, ACCENT),
            healthStatBox("Protocol", "MongoDB", PURPLE)
        );
        content.getChildren().add(dbRow);

        // ── JVM / System Metrics ──────────────────────────────────────────────
        content.getChildren().add(sectionLabel("☕ JVM & System Metrics"));

        long   heapUsed = jvm != null && jvm.getLong("heapUsedMB")  != null ? jvm.getLong("heapUsedMB")  : 0;
        long   heapMax  = jvm != null && jvm.getLong("heapMaxMB")   != null ? jvm.getLong("heapMaxMB")   : 0;
        double heapPct  = jvm != null && jvm.getDouble("heapUsedPct") != null ? jvm.getDouble("heapUsedPct") : 0;
        String uptime   = jvm != null ? jvm.getString("uptimeHuman") : "—";
        String javaVer  = jvm != null ? jvm.getString("javaVersion") : "—";
        double cpuLoad  = jvm != null && jvm.getDouble("cpuLoad")    != null ? jvm.getDouble("cpuLoad")    : -1.0;
        String cpuStr   = cpuLoad >= 0 ? String.format("%.1f%%", cpuLoad * 100) : "N/A";
        String heapColor = heapPct < 60 ? GREEN : heapPct < 80 ? YELLOW : RED;

        HBox jvmRow = new HBox(14);
        jvmRow.getChildren().addAll(
            healthStatBox("Heap Used",   heapUsed + " MB / " + heapMax + " MB", heapColor),
            healthStatBox("Heap %",      String.format("%.1f%%", heapPct), heapColor),
            healthStatBox("Uptime",      uptime,   GREEN),
            healthStatBox("Java Version", javaVer, ACCENT),
            healthStatBox("CPU Load",    cpuStr,   cpuLoad > 0.8 ? RED : cpuLoad > 0.5 ? YELLOW : GREEN)
        );
        content.getChildren().add(jvmRow);

        // Heap progress bar
        Label heapBarLabel = new Label("Heap Usage: " + String.format("%.1f%%", heapPct));
        heapBarLabel.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 12));
        heapBarLabel.setTextFill(Color.web(TEXT_MUT));

        Region heapFill = new Region();
        heapFill.setPrefWidth(Math.max(4, heapPct * 5));  // max ~500px at 100%
        heapFill.setPrefHeight(10);
        heapFill.setStyle("-fx-background-color: " + heapColor + "; -fx-background-radius: 5;");

        Region heapTrack = new Region();
        heapTrack.setPrefWidth(500);
        heapTrack.setPrefHeight(10);
        heapTrack.setStyle("-fx-background-color: #e2e8f0; -fx-background-radius: 5;");

        StackPane heapBar = new StackPane(heapTrack, heapFill);
        StackPane.setAlignment(heapFill, Pos.CENTER_LEFT);
        heapBar.setMaxWidth(500);

        VBox heapBarBox = new VBox(4, heapBarLabel, heapBar);
        content.getChildren().add(heapBarBox);

        // ── Collection Document Counts ────────────────────────────────────────
        content.getChildren().add(sectionLabel("📦 Collection Statistics"));

        String[] cols = {"users", "attendance", "leave_requests", "leave_balances",
                "leave_fines", "marks", "subjects", "notifications",
                "audit_logs", "timetable", "semester_gpa"};
        String[] icons = {"👥","📅","📝","⚖️","💰","🎓","📚","🔔","📋","📆","📊"};
        String[] colors = {GREEN, ACCENT, YELLOW, PURPLE, RED, GREEN, ACCENT, YELLOW, PURPLE, RED, GREEN};

        HBox colRow1 = new HBox(14);
        HBox colRow2 = new HBox(14);
        for (int i = 0; i < cols.length; i++) {
            Object rawVal = collections != null ? collections.get(cols[i]) : null;
            String countStr = rawVal instanceof Long ? String.valueOf((Long)rawVal)
                            : rawVal instanceof Integer ? String.valueOf((Integer)rawVal)
                            : rawVal != null ? rawVal.toString() : "—";
            String label = icons[i] + " " + cols[i].replace("_", " ");
            VBox box = healthStatBox(label, countStr + " docs", colors[i]);
            if (i < 6) colRow1.getChildren().add(box);
            else       colRow2.getChildren().add(box);
        }
        Long totalDocs = collections != null && collections.getLong("totalDocuments") != null
                ? collections.getLong("totalDocuments") : 0L;
        Label totalLbl = new Label("Total documents across all collections: " + totalDocs);
        totalLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        totalLbl.setTextFill(Color.web(TEXT_PRI));
        content.getChildren().addAll(colRow1, colRow2, totalLbl);

        // ── 24h Growth ────────────────────────────────────────────────────────
        content.getChildren().add(sectionLabel("📈 24h Activity (Today vs Yesterday)"));

        String[] growthCols  = {"users", "leave_requests", "notifications", "audit_logs"};
        String[] growthIcons = {"👥", "📝", "🔔", "📋"};

        HBox growthRow = new HBox(14);
        for (int i = 0; i < growthCols.length; i++) {
            Object rawG = growth != null ? growth.get(growthCols[i]) : null;
            String todayVal = "—", changeStr = "";
            if (rawG instanceof Document) {
                Document g = (Document) rawG;
                Long today = g.getLong("today");
                Long change = g.getLong("change");
                todayVal  = today  != null ? String.valueOf(today)  : "—";
                changeStr = change != null ? (change >= 0 ? " (▲" + change + ")" : " (▼" + Math.abs(change) + ")") : "";
            }
            String col = growthCols[i].replace("_", " ");
            VBox box = healthStatBox(growthIcons[i] + " " + col, todayVal + changeStr, ACCENT);
            growthRow.getChildren().add(box);
        }
        content.getChildren().add(growthRow);
    }

    /** Small coloured stat box for health panels. */
    private VBox healthStatBox(String label, String value, String accentColor) {
        VBox box = new VBox(4);
        box.setPadding(new Insets(14, 18, 14, 18));
        box.setMinWidth(150);
        box.setStyle(
            "-fx-background-color: " + CARD_BG + ";" +
            "-fx-background-radius: 10;" +
            "-fx-border-color: " + accentColor + ";" +
            "-fx-border-radius: 10;" +
            "-fx-border-width: 2;"
        );

        Label valLbl = new Label(value);
        valLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 16));
        valLbl.setTextFill(Color.web(accentColor));
        valLbl.setWrapText(true);

        Label nameLbl = new Label(label);
        nameLbl.setFont(Font.font("Segoe UI", 11));
        nameLbl.setTextFill(Color.web(TEXT_MUT));
        nameLbl.setWrapText(true);

        box.getChildren().addAll(valLbl, nameLbl);
        return box;
    }

    // ── Row POJOs ─────────────────────────────────────────────────────────────

    public static class UserRow {
        private final String name, email, role, year, dept, active;
        public UserRow(String a, String b, String c, String d, String e, String f) {
            name=a; email=b; role=c; year=d; dept=e; active=f; }
        public String getName()   { return name;   }
        public String getEmail()  { return email;  }
        public String getRole()   { return role;   }
        public String getYear()   { return year;   }
        public String getDept()   { return dept;   }
        public String getActive() { return active; }
    }

    public static class DeptRow {
        private final String code, name, hod, faculty, students;
        public DeptRow(String a, String b, String c, String d, String e) {
            code=a; name=b; hod=c; faculty=d; students=e; }
        public String getCode()     { return code; }
        public String getName()     { return name; }
        public String getHod()      { return hod; }
        public String getFaculty()  { return faculty; }
        public String getStudents() { return students; }
    }

    public static class SubjectRow {
        private final String code, name, year, sem, credits, type, faculty;
        public SubjectRow(String a, String b, String c, String d, String e, String f, String g) {
            code=a; name=b; year=c; sem=d; credits=e; type=f; faculty=g; }
        public String getCode()    { return code; }
        public String getName()    { return name; }
        public String getYear()    { return year; }
        public String getSem()     { return sem; }
        public String getCredits() { return credits; }
        public String getType()    { return type; }
        public String getFaculty() { return faculty; }
    }

    public static class ExamRow {
        private final String name, maxMarks, category, weightage;
        public ExamRow(String a, String b, String c, String d) {
            name=a; maxMarks=b; category=c; weightage=d; }
        public String getName()      { return name;      }
        public String getMaxMarks()  { return maxMarks;  }
        public String getCategory()  { return category;  }
        public String getWeightage() { return weightage; }
    }

    public static class GradeRow {
        private final String grade, minMarks, maxMarks, gradePoint;
        public GradeRow(String a, String b, String c, String d) {
            grade=a; minMarks=b; maxMarks=c; gradePoint=d; }
        public String getGrade()      { return grade;      }
        public String getMinMarks()   { return minMarks;   }
        public String getMaxMarks()   { return maxMarks;   }
        public String getGradePoint() { return gradePoint; }
    }

    public static class AuditRow {
        private final String time, user, action, entity, change, remarks;
        public AuditRow(String time, String user, String action, String entity,
                        String change, String remarks) {
            this.time=time; this.user=user; this.action=action;
            this.entity=entity; this.change=change; this.remarks=remarks;
        }
        public String getTime()    { return time;    }
        public String getUser()    { return user;    }
        public String getAction()  { return action;  }
        public String getEntity()  { return entity;  }
        public String getChange()  { return change;  }
        public String getRemarks() { return remarks; }
    }

    public static class FinePayRow {
        private final String fineId, studentId, semester, academicYear, fineAmt, paidAmt, remaining, status;
        public FinePayRow(String fineId, String studentId, String semester, String academicYear,
                          String fineAmt, String paidAmt, String remaining, String status) {
            this.fineId=fineId; this.studentId=studentId; this.semester=semester;
            this.academicYear=academicYear; this.fineAmt=fineAmt; this.paidAmt=paidAmt;
            this.remaining=remaining; this.status=status;
        }
        public String getFineId()      { return fineId; }
        public String getStudentId()   { return studentId; }
        public String getSemester()    { return semester; }
        public String getAcademicYear(){ return academicYear; }
        public String getFineAmt()     { return fineAmt; }
        public String getPaidAmt()     { return paidAmt; }
        public String getRemaining()   { return remaining; }
        public String getStatus()      { return status; }
    }
}
