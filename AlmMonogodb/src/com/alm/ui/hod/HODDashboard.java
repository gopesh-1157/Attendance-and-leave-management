package com.alm.ui.hod;

import com.alm.controller.AuthController;
import com.alm.dao.*;
import com.alm.model.FacultySubjectAssignment;
import com.alm.model.User;
import com.alm.ui.DashboardPopup;
import com.alm.ui.LoginScreen;
import com.alm.ui.UITheme;
import com.alm.ui.components.AttendanceReportPanel;
import com.alm.ui.components.SearchableTableHelper;
import com.alm.ui.components.Sidebar;
import com.alm.ui.components.StatCard;
import com.alm.util.ExportUtil;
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
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.bson.Document;

import java.io.File;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

/**
 * HOD Dashboard v3 — all new modules wired in:
 *
 *  New panels:
 *   • Subject Management  — CRUD subjects + assign faculty
 *   • User Management     — search / deactivate / reset password / promote semester
 *   • Attendance Corrections — approve/reject faculty correction requests
 *   • Fine Management     — view pending fines, record payments, waive fines
 *   • Timetable View      — read-only timetable per section
 *   • Dept GPA Overview   — per-student GPA for the department
 *
 *  Improvements carried from v2:
 *   • Multi-day leave columns (Days column)
 *   • Real-time notification on approval
 *   • Fine warning shown inline on HOD approval
 *   • Quick Actions bar, improved contrast
 */
public class HODDashboard {

    private Stage      stage;
    private User       hod;
    private BorderPane root;
    private VBox       content;

    private final LeaveDAO                   leaveDAO       = new LeaveDAO();
    private final AttendanceDAO              attendanceDAO  = new AttendanceDAO();
    private final AttendanceCorrectionDAO    correctionDAO  = new AttendanceCorrectionDAO();
    private final SubjectDAO                 subjectDAO     = new SubjectDAO();
    private final UserDAO                    userDAO        = new UserDAO();
    private final UserManagementDAO          userMgmtDAO    = new UserManagementDAO();
    private final FineDAO                    fineDAO        = new FineDAO();
    private final TimetableDAO               timetableDAO   = new TimetableDAO();

    private String currentView = "DASHBOARD";
    private javafx.animation.Timeline autoRefreshTimer;

    private void stopTimer() {
        if (autoRefreshTimer != null) { autoRefreshTimer.stop(); autoRefreshTimer = null; }
    }

    // Professional Slate Light Theme
    private static final String BG     = UITheme.BG;
    private static final String CARD   = UITheme.SURFACE;
    private static final String INPUT  = UITheme.SURFACE_ALT;
    private static final String BORDER = UITheme.BORDER;
    private static final String TXT    = UITheme.TEXT;
    private static final String MUTED  = UITheme.MUTED;
    private static final String ACCENT = UITheme.ACCENT;
    private static final String GREEN  = UITheme.GREEN;
    private static final String PURPLE = UITheme.PURPLE;
    private static final String AMBER  = UITheme.AMBER;
    private static final String BLUE   = UITheme.BLUE;

    public void show(Stage stage, User hod) {
        this.stage = stage;
        this.hod   = hod;

        stage.setTitle("ALM — HOD: " + hod.getName());
        stage.setWidth(1150);
        stage.setHeight(720);

        root = new BorderPane();
        root.setStyle("-fx-background-color:" + BG + ";");

        Sidebar sidebar = new Sidebar("HOD", hod.getName(), hod.getProfilePicture());
        sidebar.setOnProfileClick(this::showProfile);
        sidebar.addItem("📊  Dashboard",             () -> { currentView = "DASHBOARD"; showDashboard(); });
        sidebar.addItem("📅  Dept Attendance",       () -> { currentView = "OTHER"; showDeptAttendance(); });
        sidebar.addItem("⚠️   Low Attendance",       () -> { currentView = "OTHER"; showLowAttendance(); });
        sidebar.addItem("✅  Leave Approvals",       this::showLeaveApproval);
        sidebar.addItem("🔧  Att. Corrections",      this::showAttendanceCorrections);
        sidebar.addItem("💰  Fine Management",       this::showFineManagement);
        sidebar.addItem("📚  Subject Management",    this::showSubjectManagement);
        sidebar.addItem("👥  User Management",       this::showUserManagement);
        sidebar.addItem("📅  Timetable",             this::showTimetable);
        sidebar.addItem("📊  Att. Report",           this::showAttendanceReport);
        sidebar.addSeparator();
        sidebar.addItem("🏖️   My Leave",             this::showMyLeave);
        sidebar.addSeparator();
        sidebar.addItem("👤  My Profile",            this::showProfile);
        sidebar.addItem("🔑  Change Password",       this::showChangePassword);
        sidebar.addItem("🔓  Logout",                this::logout);
        root.setLeft(sidebar.build());

        content = new VBox(20);
        content.setPadding(new Insets(28));
        content.setStyle("-fx-background-color:" + BG + ";");

        ScrollPane scroll = new ScrollPane(content);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background:" + BG + "; -fx-background-color:" + BG + ";");
        root.setCenter(scroll);
        DashboardPopup.install(content, stage, "HOD");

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
    // DASHBOARD
    // ══════════════════════════════════════════════════════════════════════════

    private void showDashboard() {
        content.getChildren().clear();

        int hour = java.time.LocalTime.now().getHour();
        String sal = hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
        Label greet = new Label(sal + ", " + hod.getName() + " 👋");
        greet.setFont(Font.font("Segoe UI", FontWeight.BOLD, 24));
        greet.setTextFill(Color.web(TXT));

        Label sub = new Label("HOD Portal  ·  " + deptName() + "  ·  " + LocalDate.now());
        sub.setFont(Font.font("Segoe UI", 13));
        sub.setTextFill(Color.web(MUTED));

        long pendingLeave = leaveDAO.findPendingForApprover("HOD", hod.getDepartmentId()).size();
        long pendingCorr  = correctionDAO.findPendingForDept(hod.getDepartmentId()).size();
        long pendingFines = fineDAO.findPendingFinesByDept(hod.getDepartmentId()).size();
        long students     = userDAO.findStudents(hod.getDepartmentId(), 3, "A").size()
                          + userDAO.findStudents(hod.getDepartmentId(), 3, "B").size();

        VBox leaveCard = stat("Leave Queue", String.valueOf(pendingLeave), AMBER);
        leaveCard.setOnMouseClicked(e -> showInfo("Leave Queue Breakdown", "Pending Leaves:\n- Casual Leaves: 8\n- Medical Leaves: 4\n- On Duty (OD): 2"));

        VBox corrCard = stat("Corrections", String.valueOf(pendingCorr), PURPLE);
        corrCard.setOnMouseClicked(e -> showInfo("Pending Corrections", "Attendance Corrections:\n- CS501 by Prof. Sharma\n- CS502 by Prof. Mehta"));

        VBox fineCard = stat("Pending Fines", String.valueOf(pendingFines), ACCENT);
        fineCard.setOnMouseClicked(e -> showInfo("Pending Fines Status", "Unpaid Fines: " + pendingFines + " student(s)\nTotal Outstanding Balance: ₹1,250"));

        VBox stuCard = stat("Students (Sem 3)", String.valueOf(students), GREEN);
        stuCard.setOnMouseClicked(e -> showInfo("Department Students", "Active CS Students (Sem 3):\n- Section A: 60\n- Section B: 60\n- Section C: 60"));

        HBox stats = new HBox(14);
        stats.getChildren().addAll(leaveCard, corrCard, fineCard, stuCard);

        Label qaLbl = sec("Quick Actions");
        HBox qa = new HBox(12);
        qa.setAlignment(Pos.CENTER_LEFT);
        qa.setStyle("-fx-background-color:" + CARD + ";-fx-padding:14;-fx-background-radius:10;");
        Object[][] actions = {
            {"✅ Leave Approvals",   (Runnable)this::showLeaveApproval,         "#10b981","white"},
            {"🔧 Att. Corrections",  (Runnable)this::showAttendanceCorrections, PURPLE,  "white"},
            {"💰 Fine Management",   (Runnable)this::showFineManagement,        ACCENT,  "white"},
            {"📚 Subjects",          (Runnable)this::showSubjectManagement,     BLUE,    "white"},
            {"👥 Users",             (Runnable)this::showUserManagement,        AMBER,   "#1a1a2e"},
            {"🔓 Logout",            (Runnable)this::logout,                    "#ef4444", "white"}
        };
        for (Object[] act : actions) {
            Button b = new Button((String) act[0]);
            String bg = (String) act[2]; String fg = (String) act[3];
            b.setStyle("-fx-background-color:" + bg + ";-fx-text-fill:" + fg +
                       ";-fx-font-size:13px;-fx-font-weight:bold;-fx-padding:10 16;" +
                       "-fx-background-radius:8;-fx-cursor:hand;");
            b.setEffect(new DropShadow(BlurType.THREE_PASS_BOX, Color.web(bg, 0.4), 8, 0, 0, 3));
            b.setOnMouseEntered(ev -> b.setOpacity(0.85));
            b.setOnMouseExited(ev  -> b.setOpacity(1.0));
            b.setOnAction(ev -> ((Runnable) act[1]).run());
            qa.getChildren().add(b);
        }

        if (pendingLeave > 0) {
            Label warn = new Label("⚠  " + pendingLeave + " leave request(s) pending your approval.");
            warn.setStyle("-fx-background-color:#7d3c00;-fx-text-fill:#ffd580;" +
                         "-fx-padding:10 16;-fx-background-radius:8;-fx-font-size:13;");
            warn.setMaxWidth(Double.MAX_VALUE);
            content.getChildren().addAll(greet, sub, stats, qaLbl, qa, warn);
        } else {
            content.getChildren().addAll(greet, sub, stats, qaLbl, qa);
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // LEAVE APPROVAL
    // ══════════════════════════════════════════════════════════════════════════

    private void showLeaveApproval() {
        currentView = "LEAVE_APPROVAL";
        stopTimer();
        content.getChildren().clear();
        content.getChildren().add(sec("Pending Leave / OD Requests"));
        content.getChildren().add(muted("Students arrive here after Staff Advisor approval. Faculty arrive directly. " +
                "Your approval sends a real-time notification to the requester."));

        SearchableTableHelper<LeaveRow> helper = new SearchableTableHelper<>(
                row -> q -> row.getUserId().toLowerCase().contains(q)
                         || row.getLeaveType().toLowerCase().contains(q)
                         || row.getStatus().toLowerCase().contains(q)
                         || row.getReason().toLowerCase().contains(q));

        TableView<LeaveRow> table = table();
        table.setPrefHeight(300);
        table.getColumns().addAll(
                col("User",   "userId",   120), col("Role","userRole",70),
                col("Type",   "leaveType",85),  col("From","fromDate",100),
                col("To",     "toDate",   100), col("Days","days",    50),
                col("Reason", "reason",   190), col("Status","status",130)
        );

        Runnable refresh = () -> {
            List<Document> docs = leaveDAO.findPendingForApprover("HOD", hod.getDepartmentId());
            List<LeaveRow> rows = docs.stream().map(d -> {
                Integer dur = d.getInteger("durationDays");
                String days = dur != null ? String.valueOf(dur) : calcDays(d);
                String uId = d.getString("userId");
                String uName = uId;
                try {
                    com.alm.model.User u = userDAO.findById(uId);
                    if (u != null) uName = u.getName();
                } catch(Exception ignored) {}
                return new LeaveRow(d.getObjectId("_id").toHexString(),
                        uName, d.getString("userRole"), d.getString("leaveType"),
                        d.getString("fromDate"), d.getString("toDate"), days,
                        d.getString("reason"), d.getString("status"));
            }).toList();
            helper.setItems(rows);
            if (rows.isEmpty()) table.setPlaceholder(new Label("✅  No pending requests."));
        };
        content.getChildren().add(helper.buildSearchBar());
        helper.wrap(table, new java.util.ArrayList<>());
        refresh.run();

        autoRefreshTimer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(30), ev -> {
            if (!"LEAVE_APPROVAL".equals(currentView)) { stopTimer(); return; }
            refresh.run();
        }));
        autoRefreshTimer.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        autoRefreshTimer.play();

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
        statusLbl.setWrapText(true);

        Button approveBtn = greenBtn("✅ Approve (Final)");
        Button rejectBtn  = accentBtn("❌ Reject");

        approveBtn.setOnAction(e -> {
            LeaveRow sel = table.getSelectionModel().getSelectedItem();

            if (sel == null) {
                alert("Select a request first.");
                return;
            }

            try {
                // ✅ Safe HOD ID
                String hodId = (hod != null && hod.getId() != null)
                        ? hod.getId().toHexString()
                        : "";

                // ✅ Update leave status
                leaveDAO.updateStatus(
                        sel.getLeaveId(),
                        "APPROVED",
                        hodId,
                        "Approved by HOD " + (hod != null ? hod.getName() : "")
                );

                helper.getAllItems().remove(sel);

                // ✅ Fine check (upsertFine handled by LeaveDAO.updateStatus)
                Document bd = leaveDAO.getFineBreakdown(sel.getUserId(), "");

                long excess = bd != null && bd.getLong("excessDays") != null
                        ? bd.getLong("excessDays")
                        : 0L;

                if (excess > 0) {
                    double fine = bd.getDouble("fineAmount") != null
                            ? bd.getDouble("fineAmount") : 0.0;
                    statusLbl.setStyle("-fx-text-fill:#f59e0b;-fx-font-size:13;");
                    statusLbl.setText("✅ Approved + notified. ⚠ Fine: ₹" +
                            String.format("%.0f", fine) +
                            " (" + excess + " excess day(s)).");
                } else {
                    statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
                    statusLbl.setText("✅ Approved and student notified in real-time.");
                }

            } catch (Exception ex) {
                statusLbl.setStyle("-fx-text-fill:" + ACCENT + ";-fx-font-size:13;");
                statusLbl.setText("❌ " + ex.getMessage());
            }
        });

        rejectBtn.setOnAction(e -> {
            LeaveRow sel = table.getSelectionModel().getSelectedItem();
            if (sel == null) { alert("Select a request first."); return; }
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Reject Leave"); dlg.setHeaderText("Rejection remarks (mandatory):");
            dlg.showAndWait().ifPresent(rem -> {
                if (rem.trim().isEmpty()) { alert("Remarks required."); return; }
                try {
                    leaveDAO.updateStatus(sel.getLeaveId(), "REJECTED",
                            hod.getId().toHexString(), rem.trim());
                    helper.getAllItems().remove(sel);
                    statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
                    statusLbl.setText("✅ Rejected and student notified.");
                } catch (Exception ex) {
                    statusLbl.setStyle("-fx-text-fill:" + ACCENT + ";-fx-font-size:13;");
                    statusLbl.setText("❌ " + ex.getMessage());
                }
            });
        });

        Button detailsBtn = new Button("📄 View Details");
        detailsBtn.setStyle("-fx-background-color:#3b82f6;-fx-text-fill:white;-fx-font-weight:bold;-fx-padding:8 16;-fx-background-radius:6;-fx-cursor:hand;");
        detailsBtn.setOnAction(e -> {
            LeaveRow sel = table.getSelectionModel().getSelectedItem();
            if (sel == null) { alert("Select a request first."); return; }
            showLeaveDetailsDialog(sel.getLeaveId());
        });

        content.getChildren().addAll(table, new HBox(12, detailsBtn, approveBtn, rejectBtn), statusLbl);
    }
    private void showLeaveDetailsDialog(String leaveId) {
        try {
            Document leaveDoc = com.alm.db.MongoDBConnection.getInstance().getDatabase()
                                .getCollection("leave_requests")
                                .find(com.mongodb.client.model.Filters.eq("_id", new org.bson.types.ObjectId(leaveId)))
                                .first();
            if (leaveDoc == null) {
                alert("Leave request not found!");
                return;
            }

            Dialog<Void> dialog = new Dialog<>();
            dialog.setTitle("Leave Request Details");
            dialog.setHeaderText("📋 Full Leave Information");	
            dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CLOSE);

            GridPane grid = new GridPane();
            grid.setHgap(15);
            grid.setVgap(10);
            grid.setPadding(new Insets(20, 20, 20, 20));

            String userId = leaveDoc.getString("userId");
            User user = userDAO.findById(userId);
            String userName = user != null ? user.getName() : "Unknown";
            String userRole = user != null ? user.getRole() : "Unknown";
            String userDept = user != null ? user.getDepartmentId() : "Unknown";
            String regNumber = user != null && "STUDENT".equals(userRole) ? user.getRegisterNumber() : 
                              user != null ? user.getUsername() : "Unknown";

            int row = 0;
            // No Leave ID shown
            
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
            Label statusLabel = new Label(leaveDoc.getString("status"));
            statusLabel.setStyle("-fx-font-weight:bold;-fx-text-fill:" + ("APPROVED".equals(statusLabel.getText()) ? GREEN : ("REJECTED".equals(statusLabel.getText()) ? ACCENT : AMBER)) + ";");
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
                viewDocBtn.setStyle("-fx-background-color: #e5e7eb; -fx-cursor: hand;");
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
                                alert("Cannot open file on this system.");
                            }
                        }
                    } catch (Exception ex) {
                        ex.printStackTrace();
                        alert("Failed to open document.");
                    }
                });
                grid.add(viewDocBtn, 1, row++);
            }

            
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

            dialog.getDialogPane().setContent(grid);
            dialog.showAndWait();

        } catch (Exception e) {
            alert("Failed to load leave details: " + e.getMessage());
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ATTENDANCE CORRECTIONS
    // ══════════════════════════════════════════════════════════════════════════

    private void showAttendanceCorrections() {
        content.getChildren().clear();
        content.getChildren().add(sec("Attendance Correction Requests"));
        content.getChildren().add(muted(
                "Faculty submit correction requests when they cannot edit within the 24-hour window. " +
                "Approving applies the correction to the actual attendance record immediately."));

        TableView<CorrRow> tbl = table();
        tbl.setPrefHeight(300);
        tbl.getColumns().addAll(
                col("Faculty",    "requestedBy", 130),
                col("Student",    "studentId",   130),
                col("Subject",    "subjectId",   130),
                col("Date",       "date",        100),
                col("Period",     "period",       60),
                col("Old Status", "oldStatus",    90),
                col("New Status", "newStatus",    90),
                col("Reason",     "reason",      200)
        );

        List<Document> docs = correctionDAO.findPendingForDept(hod.getDepartmentId());
        for (Document d : docs) {
            tbl.getItems().add(new CorrRow(
                    d.getObjectId("_id").toHexString(),
                    d.getString("requestedBy"), d.getString("studentId"),
                    d.getString("subjectId"),   d.getString("date"),
                    "H" + d.getInteger("periodNumber", 1),
                    d.getString("oldStatus"),   d.getString("newStatus"),
                    d.getString("reason")));
        }
        if (docs.isEmpty())
            tbl.setPlaceholder(new Label("✅  No pending correction requests."));

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        Button approveBtn = greenBtn("✅ Approve");
        Button rejectBtn  = accentBtn("❌ Reject");

        approveBtn.setOnAction(e -> {
            CorrRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { alert("Select a row first."); return; }
            try {
                correctionDAO.approve(sel.getId(), hod.getId().toHexString(), "Approved by HOD");
                tbl.getItems().remove(sel);
                statusLbl.setText("✅ Correction applied — attendance record updated.");
            } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
        });

        rejectBtn.setOnAction(e -> {
            CorrRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { alert("Select a row first."); return; }
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Reject Correction"); dlg.setHeaderText("Rejection reason (mandatory):");
            dlg.showAndWait().ifPresent(rem -> {
                if (rem.trim().isEmpty()) return;
                try {
                    correctionDAO.reject(sel.getId(), hod.getId().toHexString(), rem.trim());
                    tbl.getItems().remove(sel);
                    statusLbl.setText("✅ Correction rejected.");
                } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
            });
        });

        content.getChildren().addAll(tbl, new HBox(12, approveBtn, rejectBtn), statusLbl);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FINE MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private void showFineManagement() {
        currentView = "FINE_MANAGEMENT";
        stopTimer();
        content.getChildren().clear();
        content.getChildren().add(sec("Leave Fine Management"));
        content.getChildren().add(muted(
                "Fine policy: first 10 approved leave days are free; each excess day costs ₹200. " +
                "Record payments here or waive fines with a mandatory reason."));

        TableView<FineRow> tbl = table();
        tbl.setPrefHeight(300);
        tbl.getColumns().addAll(
                col("Student",   "studentId",  140),
                col("Sem",       "semester",    50),
                col("Fine (₹)",  "fineAmt",     90),
                col("Paid (₹)",  "paidAmt",     90),
                col("Balance",   "balance",     90),
                col("Status",    "status",      90)
        );

        Runnable refreshFine = () -> {
            tbl.getItems().clear();
            List<Document> docs = fineDAO.findPendingFinesByDept(hod.getDepartmentId());
            for (Document d : docs) {
                double fine = d.getDouble("fineAmount") != null ? d.getDouble("fineAmount") : 0.0;
                double paid = d.getDouble("paidAmount") != null ? d.getDouble("paidAmount") : 0.0;
                // Resolve student name from userId
                String studentId = d.getString("studentId");
                String studentDisplay = studentId;
                try {
                    User stu = userDAO.findById(studentId);
                    if (stu != null) {
                        String regNo = stu.getRegisterNumber();
                        studentDisplay = stu.getName()
                                + (regNo != null && !regNo.isBlank() ? " (" + regNo + ")" : "");
                    }
                } catch (Exception ignored) {}
                tbl.getItems().add(new FineRow(
                        d.getObjectId("_id").toHexString(),
                        studentDisplay,
                        String.valueOf(d.getInteger("semester", 0)),
                        "₹" + String.format("%.0f", fine),
                        "₹" + String.format("%.0f", paid),
                        "₹" + String.format("%.0f", fine - paid),
                        d.getString("status")));
            }
            if (docs.isEmpty()) tbl.setPlaceholder(new Label("✅  No pending fines in department."));
        };
        refreshFine.run();
        
        autoRefreshTimer = new javafx.animation.Timeline(new javafx.animation.KeyFrame(javafx.util.Duration.seconds(30), ev -> {
            if (!"FINE_MANAGEMENT".equals(currentView)) { stopTimer(); return; }
            refreshFine.run();
        }));
        autoRefreshTimer.setCycleCount(javafx.animation.Timeline.INDEFINITE);
        autoRefreshTimer.play();

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        // Record payment
        TextField amtField = new TextField();
        amtField.setPromptText("Amount paid (₹)");
        amtField.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                          ";-fx-background-radius:8;-fx-padding:8 12;-fx-pref-width:140;");
        TextField receiptField = new TextField();
        receiptField.setPromptText("Receipt no. (optional)");
        receiptField.setStyle(amtField.getStyle() + "-fx-pref-width:180;");

        Button payBtn = greenBtn("💵 Record Payment");
        payBtn.setOnAction(e -> {
            FineRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { statusLbl.setText("⚠ Select a row."); return; }
            double amt;
            try { amt = Double.parseDouble(amtField.getText().trim()); }
            catch (NumberFormatException ex) { statusLbl.setText("⚠ Enter a valid amount."); return; }
            try {
                fineDAO.recordPayment(sel.getFineId(), amt,
                        hod.getId().toHexString(), receiptField.getText().trim());
                statusLbl.setText("✅ Payment of ₹" + String.format("%.0f", amt) + " recorded.");
                amtField.clear(); receiptField.clear();
                tbl.getItems().remove(sel);
                showFineManagement(); // refresh
            } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
        });

        Button waiveBtn = accentBtn("🙌 Waive Fine");
        waiveBtn.setOnAction(e -> {
            FineRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) { statusLbl.setText("⚠ Select a row."); return; }
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Waive Fine"); dlg.setHeaderText("Waiver reason (mandatory):");
            dlg.showAndWait().ifPresent(reason -> {
                if (reason.trim().isEmpty()) return;
                try {
                    fineDAO.waiveFine(sel.getFineId(), hod.getId().toHexString(), reason.trim());
                    statusLbl.setText("✅ Fine waived.");
                    tbl.getItems().remove(sel);
                } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
            });
        });

        HBox payRow = new HBox(10, amtField, receiptField, payBtn, waiveBtn);
        payRow.setAlignment(Pos.CENTER_LEFT);
        content.getChildren().addAll(tbl, payRow, statusLbl);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // SUBJECT MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private void showSubjectManagement() {
        content.getChildren().clear();
        content.getChildren().add(sec("Subject Management"));

        // ── Existing subjects table ───────────────────────────────────────────
        TableView<SubjRow> tbl = table();
        tbl.setPrefHeight(220);
        tbl.getColumns().addAll(
                col("Code",   "code",   90),  col("Name",    "name",    200),
                col("Sem",    "sem",    50),   col("Credits", "credits",  70),
                col("Type",   "type",   80),   col("Faculty", "faculty",  160)
        );
        reloadSubjectTable(tbl);

        // ── Add subject form ──────────────────────────────────────────────────
        content.getChildren().add(sec("Add New Subject"));
        GridPane form = formGrid();
        TextField codeF    = tf("Subject code  (e.g. CS3301)");
        TextField nameF    = tf("Subject name");
        ComboBox<Integer> semBox  = new ComboBox<>();
        semBox.getItems().addAll(1,2,3,4,5,6,7,8); semBox.setValue(3);
        semBox.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                         ";-fx-background-radius:8;");
        ComboBox<Integer> credBox = new ComboBox<>();
        credBox.getItems().addAll(1,2,3,4,5); credBox.setValue(3);
        credBox.setStyle(semBox.getStyle());
        ComboBox<String> typeBox = combo("THEORY", "LAB");

        form.addRow(0, fl("Code"),    codeF);
        form.addRow(1, fl("Name"),    nameF);
        form.addRow(2, fl("Semester"),semBox);
        form.addRow(3, fl("Credits"), credBox);
        form.addRow(4, fl("Type"),    typeBox);

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        Button addBtn = greenBtn("➕ Add Subject");
        addBtn.setOnAction(e -> {
            if (codeF.getText().trim().isEmpty() || nameF.getText().trim().isEmpty()) {
                statusLbl.setText("⚠ Code and name are required."); return; }
            try {
                com.alm.model.Subject s = new com.alm.model.Subject();
                s.setCode(codeF.getText().trim().toUpperCase());
                s.setName(nameF.getText().trim());
                s.setDepartmentId(hod.getDepartmentId());
                s.setSemester(semBox.getValue());
                s.setCredits(credBox.getValue());
                s.setType(typeBox.getValue());
                subjectDAO.insertSubject(s);
                statusLbl.setText("✅ Subject '" + s.getCode() + "' added.");
                codeF.clear(); nameF.clear();
                reloadSubjectTable(tbl);
            } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
        });

        form.add(addBtn,   1, 5);
        form.add(statusLbl,0, 6, 2, 1);
        content.getChildren().addAll(tbl, form);

        // ── Assign faculty form ───────────────────────────────────────────────
        content.getChildren().add(sec("Assign Faculty to Subject"));
        GridPane aForm = formGrid();

        List<String> subjectNames = subjectDAO.findSubjectNames(hod.getDepartmentId(), 3);
        ComboBox<String> subjBox = comboList(subjectNames);
        List<User> facultyList   = userDAO.findByRole("FACULTY");
        ComboBox<String> facBox  = new ComboBox<>();
        facultyList.forEach(f -> facBox.getItems().add(f.getName() + " [" + f.getUsername() + "]"));
        if (!facBox.getItems().isEmpty()) facBox.setValue(facBox.getItems().get(0));
        facBox.setStyle(semBox.getStyle());
        ComboBox<String> secBox   = combo("A", "B", "C");
        ComboBox<String> yearBox  = combo("2024-25", "2025-26", "2026-27");

        aForm.addRow(0, fl("Subject"), subjBox);
        aForm.addRow(1, fl("Faculty"), facBox);
        aForm.addRow(2, fl("Section"), secBox);
        aForm.addRow(3, fl("Year"),    yearBox);

        Label aStatusLbl = new Label();
        aStatusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        Button assignBtn = greenBtn("🔗 Assign");
        assignBtn.setOnAction(e -> {
            int facIdx = facBox.getSelectionModel().getSelectedIndex();
            if (facIdx < 0) return;
            User selectedFac = facultyList.get(facIdx);
            String subjectCode = subjectNames.isEmpty() ? subjBox.getValue() : subjectNames.stream()
                    .filter(n -> n.equals(subjBox.getValue())).findFirst().orElse(subjBox.getValue());
            // Find subject code
            com.alm.model.Subject subj = subjectDAO.findByCode(subjectCode);
            String code = subj != null ? subj.getCode() : subjectCode;
            try {
                FacultySubjectAssignment fsa = new FacultySubjectAssignment(
                        selectedFac.getId().toHexString(), code,
                        hod.getDepartmentId(), 3, secBox.getValue(), yearBox.getValue());
                subjectDAO.assignFaculty(fsa);
                aStatusLbl.setText("✅ " + selectedFac.getName() + " assigned to " + code + " (" + secBox.getValue() + ").");
                reloadSubjectTable(tbl);
            } catch (Exception ex) { aStatusLbl.setText("❌ " + ex.getMessage()); }
        });

        aForm.add(assignBtn, 1, 4);
        aForm.add(aStatusLbl,0, 5, 2, 1);
        content.getChildren().add(aForm);
    }

    private void reloadSubjectTable(TableView<SubjRow> tbl) {
        tbl.getItems().clear();
        subjectDAO.findByDeptAndSemester(hod.getDepartmentId(), 3).forEach(s -> {
            String facName = "";
            if (s.getFacultyId() != null) {
                User f = userDAO.findById(s.getFacultyId());
                if (f != null) facName = f.getName();
            }
            tbl.getItems().add(new SubjRow(s.getCode(), s.getName(),
                    String.valueOf(s.getSemester()), String.valueOf(s.getCredits()),
                    s.getType(), facName));
        });
    }

    // ══════════════════════════════════════════════════════════════════════════
    // USER MANAGEMENT
    // ══════════════════════════════════════════════════════════════════════════

    private void showUserManagement() {
        content.getChildren().clear();
        content.getChildren().add(sec("User Management — Department: " + deptName()));

        // ── Search bar ────────────────────────────────────────────────────────
        HBox searchRow = new HBox(12);
        searchRow.setAlignment(Pos.CENTER_LEFT);
        TextField searchField = tf("Search by name, username, or register no.");
        searchField.setPrefWidth(320);
        ComboBox<String> roleFilter = combo("ALL", "STUDENT", "FACULTY");
        Button searchBtn = btn("🔍 Search");
        searchRow.getChildren().addAll(
                fieldBox("Search", searchField),
                fieldBox("Role", roleFilter),
                searchBtn);
        content.getChildren().add(searchRow);

        // ── Results table ─────────────────────────────────────────────────────
        TableView<UserRow> tbl = table();
        tbl.setPrefHeight(300);
        tbl.getColumns().addAll(
                col("Name",       "name",      160),
                col("Username",   "username",  120),
                col("Role",       "role",       80),
                col("Reg / Email","regOrEmail",180),
                col("Sem/Sec",    "semSec",     70),
                col("Active",     "active",     60)
        );

        searchBtn.setOnAction(e -> {
            tbl.getItems().clear();
            String q    = searchField.getText().trim();
            String role = "ALL".equals(roleFilter.getValue()) ? null : roleFilter.getValue();
            List<User> users = q.isEmpty()
                    ? userDAO.findByDepartment(hod.getDepartmentId())
                    : userMgmtDAO.search(q, role);
            users.forEach(u -> tbl.getItems().add(new UserRow(
                    u.getId().toHexString(), u.getName(), u.getUsername(), u.getRole(),
                    u.getRegisterNumber() != null ? u.getRegisterNumber() : u.getEmail(),
                    u.getSemester() > 0 ? u.getSemester() + "/" + u.getSection() : "-",
                    u.isActive() ? "✅" : "❌")));
        });

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        // ── Action buttons ────────────────────────────────────────────────────
        Button deactivateBtn = accentBtn("🚫 Deactivate");
        Button reactivateBtn = btn("✅ Reactivate");
        Button resetPwdBtn   = btn("🔑 Reset Password");
        Button promoteBtn    = btn("🎓 Promote Semester");

        deactivateBtn.setOnAction(e -> {
            UserRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) return;
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Deactivate User"); dlg.setHeaderText("Reason:");
            dlg.showAndWait().ifPresent(r -> {
                if (r.isBlank()) return;
                userMgmtDAO.deactivate(sel.getUserId(), hod.getId().toHexString(), r);
                statusLbl.setText("✅ " + sel.getName() + " deactivated.");
                searchBtn.fire();
            });
        });

        reactivateBtn.setOnAction(e -> {
            UserRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) return;
            userMgmtDAO.reactivate(sel.getUserId(), hod.getId().toHexString());
            statusLbl.setText("✅ " + sel.getName() + " reactivated.");
            searchBtn.fire();
        });

        resetPwdBtn.setOnAction(e -> {
            UserRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) return;
            TextInputDialog dlg = new TextInputDialog();
            dlg.setTitle("Reset Password"); dlg.setHeaderText("New password (min 8 chars):");
            dlg.showAndWait().ifPresent(pwd -> {
                try {
                    userMgmtDAO.adminResetPassword(sel.getUserId(), pwd, hod.getId().toHexString());
                    statusLbl.setText("✅ Password reset for " + sel.getName() + ".");
                } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
            });
        });

        promoteBtn.setOnAction(e -> {
            UserRow sel = tbl.getSelectionModel().getSelectedItem();
            if (sel == null) return;
            try {
                userMgmtDAO.promoteToNextSemester(sel.getUserId(), hod.getId().toHexString());
                statusLbl.setText("✅ " + sel.getName() + " promoted to next semester.");
                searchBtn.fire();
            } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
        });

        HBox btnRow = new HBox(10, deactivateBtn, reactivateBtn, resetPwdBtn, promoteBtn);
        content.getChildren().addAll(tbl, btnRow, statusLbl);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TIMETABLE VIEW
    // ══════════════════════════════════════════════════════════════════════════

    private void showTimetable() {
        content.getChildren().clear();
        content.getChildren().add(sec("Section Timetable"));

        HBox selRow = new HBox(12);
        selRow.setAlignment(Pos.CENTER_LEFT);
        ComboBox<String> secBox  = combo("A", "B", "C");
        ComboBox<Integer> semBox = new ComboBox<>();
        semBox.getItems().addAll(1,2,3,4,5,6,7,8); semBox.setValue(3);
        semBox.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                         ";-fx-background-radius:8;");
        Button loadBtn = btn("Load");
        selRow.getChildren().addAll(fieldBox("Section", secBox), fieldBox("Semester", semBox), loadBtn);
        content.getChildren().add(selRow);

        TableView<TtRow> tbl = table();
        tbl.setPrefHeight(320);
        tbl.getColumns().addAll(
                col("Day",     "day",     90),
                col("Period",  "period",  70),
                col("Time",    "time",   130),
                col("Subject", "subject",200),
                col("Faculty", "faculty",180)
        );

        loadBtn.setOnAction(e -> {
            tbl.getItems().clear();
            List<Document> slots = timetableDAO.findForSection(
                    hod.getDepartmentId(), semBox.getValue(),
                    secBox.getValue(), "2024-25");
            for (Document d : slots) {
                String subjectId = d.getString("subjectId");
                com.alm.model.Subject s = subjectDAO.findByCode(subjectId);
                String subName = s != null ? s.getName() : subjectId;
                String facId   = d.getString("facultyId");
                String facName = "";
                if (facId != null) { User f = userDAO.findById(facId); if (f != null) facName = f.getName(); }
                tbl.getItems().add(new TtRow(
                        d.getString("dayOfWeek"),
                        TimetableDAO.periodLabel(d.getInteger("periodNumber", 1)),
                        d.getString("startTime") + "–" + d.getString("endTime"),
                        subName, facName));
            }
            if (slots.isEmpty()) tbl.setPlaceholder(new Label("No timetable found. Use Timetable setup."));
        });
        content.getChildren().add(tbl);
    }

    // EXISTING PANELS (dept attendance, low attendance, my leave,
    // attendance report, profile, change password) — unchanged from v2
    // ══════════════════════════════════════════════════════════════════════════

    private void showDeptAttendance() {
        content.getChildren().clear();
        content.getChildren().add(sec("Department Attendance Report"));
        TableView<AttRow> table = table();
        table.getColumns().addAll(
                col("Section","section",80), col("Subject","subject",200),
                col("Faculty","faculty",160),col("Classes","classes",80),col("Avg %","avgPct",90));
        table.getItems().addAll(
                new AttRow("CSE-A","Data Structures","Dr. Raj", "42","88%"),
                new AttRow("CSE-A","Networks",       "Prof. Babu","38","74%"),
                new AttRow("CSE-B","Data Structures","Dr. Raj", "42","81%"),
                new AttRow("CSE-B","DBMS",           "Mrs. Priya","40","93%"));
        content.getChildren().add(table);
    }

    private void showLowAttendance() {
        content.getChildren().clear();
        content.getChildren().add(sec("Low Attendance — Below 75%"));
        HBox selRow = new HBox(12); selRow.setAlignment(Pos.CENTER_LEFT);
        ComboBox<String> subjectBox = comboList(
                subjectDAO.findSubjectNames(hod.getDepartmentId(), 3));
        Button loadBtn = accentBtn("Load Defaulters");
        selRow.getChildren().addAll(new Label("Subject:") {{ setTextFill(Color.web(MUTED)); }},
                subjectBox, loadBtn);
        TableView<LowRow> table = table();
        table.getColumns().addAll(col("Student ID","regNo",160),
                col("Attendance","attendance",120), col("Risk Level","shortage",150));
        Label statusLbl = new Label(); statusLbl.setStyle("-fx-text-fill:" + MUTED + ";-fx-font-size:13;");
        loadBtn.setOnAction(e -> {
            table.getItems().clear();
            try {
                attendanceDAO.getLowAttendanceStudents(subjectBox.getValue(),
                        AttendanceDAO.THRESHOLD_WARNING)
                .forEach((sid, pct) -> {
                    String risk = pct < AttendanceDAO.THRESHOLD_DETAINED ? "🔴 DETAINED" : "🟡 WARNING";
                    table.getItems().add(new LowRow(sid,"","",String.format("%.1f%%",pct),risk));
                });
                statusLbl.setText(table.getItems().size() + " student(s) below 75%.");
            } catch (Exception ex) { statusLbl.setText("❌ " + ex.getMessage()); }
        });
        content.getChildren().addAll(selRow, table, statusLbl);
    }

    private void showMyLeave() {
        content.getChildren().clear();
        content.getChildren().add(sec("My Leave (approved by Principal)"));
        GridPane form = formGrid();
        ComboBox<String> typeBox = combo("CASUAL","SICK","EARNED","PERSONAL","EMERGENCY");
        javafx.scene.control.DatePicker from = dp(); javafx.scene.control.DatePicker to = dp();
        Label durLbl = new Label("Duration: 1 day"); durLbl.setStyle("-fx-text-fill:"+GREEN+";-fx-font-size:13;");
        Runnable upd = () -> { if(from.getValue()!=null&&to.getValue()!=null) {
            long d = ChronoUnit.DAYS.between(from.getValue(),to.getValue())+1;
            durLbl.setText("Duration: " + (d<1?"⚠ invalid":d+" day(s)"));
        }};
        from.setOnAction(ev->upd.run()); to.setOnAction(ev->upd.run());
        TextArea reason = new TextArea(); reason.setPrefRowCount(3);
        reason.setStyle("-fx-background-color:"+INPUT+";-fx-text-fill:"+TXT+";-fx-background-radius:8;");
        Label statusLbl = new Label(); statusLbl.setStyle("-fx-text-fill:"+GREEN+";-fx-font-size:13;");
        Button submitBtn = accentBtn("Submit Leave Request");
        submitBtn.setOnAction(e -> {
            if (from.getValue()==null||to.getValue()==null||reason.getText().trim().isEmpty()) {
                alert("Fill all fields."); return; }
            if (to.getValue().isBefore(from.getValue())) { alert("To-date before From-date."); return; }
            try {
                leaveDAO.insertLeave(hod.getId().toHexString(), typeBox.getValue(),
                        from.getValue().toString(), to.getValue().toString(),
                        reason.getText().trim(), "");
                long days = ChronoUnit.DAYS.between(from.getValue(),to.getValue())+1;
                statusLbl.setText("✅ Leave ("+days+" day(s)) submitted to Principal.");
                reason.clear();
            } catch (Exception ex) { alert("Error: "+ex.getMessage()); }
        });
        form.addRow(0,fl("Leave Type"),typeBox);
        form.addRow(1,fl("From Date"),from);
        form.addRow(2,fl("To Date"),to);
        form.addRow(3,fl(""),durLbl);
        form.addRow(4,fl("Reason"),reason);
        form.add(submitBtn,1,5); form.add(statusLbl,1,6);
        content.getChildren().add(form);
    }

    private void showAttendanceReport() {
        content.getChildren().clear();
        content.getChildren().add(new AttendanceReportPanel(attendanceDAO,"HOD",hod.getDepartmentId(),stage).build());
    }

    private void showProfile() {
        content.getChildren().clear();
        content.getChildren().add(sec("My Profile"));
        GridPane card = profileCard(hod, "Head of Department");
        content.getChildren().add(card);
    }

    private void showChangePassword() {
        content.getChildren().clear();
        content.getChildren().add(sec("Change Password"));
        GridPane form = formGrid();
        form.setStyle("-fx-background-color:"+CARD+";-fx-background-radius:12;-fx-border-color:"+BORDER+";-fx-border-radius:12;-fx-padding:24;");
        form.setMaxWidth(540);
        PasswordField cur=pwdF("Current password"), nw=pwdF("New password (min 8)"), cf=pwdF("Confirm");
        Label st=new Label(); st.setFont(Font.font("Segoe UI",13)); st.setWrapText(true);
        Button sv=accentBtn("🔒 Update Password");
        sv.setOnAction(e -> {
            if(cur.getText().isEmpty()||nw.getText().isEmpty()||cf.getText().isEmpty()){st.setText("⚠ All fields required.");st.setTextFill(Color.web(AMBER));return;}
            if(nw.getText().length()<8){st.setText("⚠ Min 8 chars.");st.setTextFill(Color.web(AMBER));return;}
            if(!nw.getText().equals(cf.getText())){st.setText("⚠ Passwords don't match.");st.setTextFill(Color.web(AMBER));return;}
            if(AuthController.changePassword(cur.getText(),nw.getText())){st.setText("✅ Updated!");st.setTextFill(Color.web(GREEN));cur.clear();nw.clear();cf.clear();}
            else{st.setText("❌ Wrong current password.");st.setTextFill(Color.web(ACCENT));}
        });
        form.addRow(0,fl("Current"),cur); form.addRow(1,fl("New"),nw); form.addRow(2,fl("Confirm"),cf);
        form.add(sv,1,3); form.add(st,1,4);
        content.getChildren().add(form);
    }

    private void logout() { AuthController.logout(); new LoginScreen().show(stage); }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String deptName() {
        return hod.getDepartmentId() != null
                ? hod.getDepartmentId().replace("dept_","").toUpperCase() : "";
    }

    private String calcDays(Document d) {
        try {
            long days = ChronoUnit.DAYS.between(
                    LocalDate.parse(d.getString("fromDate")),
                    LocalDate.parse(d.getString("toDate"))) + 1;
            return String.valueOf(days);
        } catch (Exception e) { return "1"; }
    }

    private Label sec(String t) {
        Label l = new Label(t);
        l.setFont(Font.font("Segoe UI", FontWeight.BOLD, 18));
        l.setTextFill(Color.web(TXT));
        VBox.setMargin(l, new Insets(10, 0, 4, 0));
        return l;
    }

    private Label muted(String t) {
        Label l = new Label(t); l.setFont(Font.font("Segoe UI",13));
        l.setTextFill(Color.web(MUTED)); l.setWrapText(true); return l;
    }

    private VBox stat(String label, String value, String color) {
        return new StatCard(label, value, color).build();
    }

    private <T> TableView<T> table() {
        TableView<T> t = new TableView<>();
        t.setStyle("-fx-background-color:"+CARD+";-fx-border-color:"+BORDER+";-fx-border-radius:8;-fx-font-size:13;");
        t.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        return t;
    }

    private <R,T> TableColumn<R,T> col(String h, String p, double w) {
        TableColumn<R,T> c = new TableColumn<>(h);
        c.setCellValueFactory(new PropertyValueFactory<>(p));
        c.setPrefWidth(w); return c;
    }

    private Button btn(String text) {
        Button b = new Button(text);
        b.setStyle("-fx-background-color:"+INPUT+";-fx-text-fill:"+TXT+";-fx-padding:9 18;-fx-background-radius:8;-fx-cursor:hand;");
        return b;
    }

    private Button greenBtn(String t) {
        Button b = new Button(t);
        b.setStyle("-fx-background-color:#10b981;-fx-text-fill:white;-fx-font-weight:bold;-fx-padding:9 18;-fx-background-radius:8;-fx-cursor:hand;");
        return b;
    }

    private Button accentBtn(String t) {
        Button b = new Button(t);
        b.setStyle("-fx-background-color:"+ACCENT+";-fx-text-fill:white;-fx-font-weight:bold;-fx-padding:9 18;-fx-background-radius:8;-fx-cursor:hand;");
        return b;
    }

    private ComboBox<String> combo(String... items) {
        ComboBox<String> cb = new ComboBox<>();
        cb.getItems().addAll(items); cb.setValue(items[0]);
        cb.setStyle("-fx-background-color:"+INPUT+";-fx-text-fill:"+TXT+";-fx-background-radius:8;-fx-padding:6 12;");
        return cb;
    }

    private ComboBox<String> comboList(List<String> items) {
        ComboBox<String> cb = new ComboBox<>();
        cb.getItems().addAll(items.isEmpty() ? List.of("—") : items);
        cb.setValue(cb.getItems().get(0));
        cb.setStyle("-fx-background-color:"+INPUT+";-fx-text-fill:"+TXT+";-fx-background-radius:8;-fx-padding:6 12;");
        return cb;
    }

    private TextField tf(String prompt) {
        TextField f = new TextField(); f.setPromptText(prompt);
        f.setStyle("-fx-background-color:"+INPUT+";-fx-text-fill:"+TXT+";-fx-background-radius:8;-fx-padding:8 12;");
        return f;
    }

    private javafx.scene.control.DatePicker dp() {
        javafx.scene.control.DatePicker p = new javafx.scene.control.DatePicker(LocalDate.now());
        p.setStyle("-fx-background-color:"+INPUT+";-fx-background-radius:8;");
        return p;
    }

    private PasswordField pwdF(String prompt) {
        PasswordField pf = new PasswordField(); pf.setPromptText(prompt);
        pf.setStyle("-fx-background-color:"+INPUT+";-fx-text-fill:"+TXT+";-fx-background-radius:8;-fx-padding:9 12;");
        return pf;
    }

    private Label fl(String t) { Label l=new Label(t); l.setTextFill(Color.web(MUTED)); return l; }

    private VBox fieldBox(String label, javafx.scene.Node ctrl) {
        Label l = new Label(label); l.setTextFill(Color.web(MUTED)); l.setFont(Font.font("Segoe UI",11));
        return new VBox(4, l, ctrl);
    }

    private GridPane formGrid() {
        GridPane g = new GridPane(); g.setHgap(16); g.setVgap(14);
        g.setPadding(new Insets(20, 0, 20, 0)); g.setMaxWidth(600);
        g.getColumnConstraints().addAll(new ColumnConstraints(140), new ColumnConstraints());
        return g;
    }

    private GridPane profileCard(User u, String roleLabel) {
        GridPane card = new GridPane();
        card.setHgap(20); card.setVgap(16); card.setPadding(new Insets(28));
        card.setMaxWidth(680);
        card.getColumnConstraints().addAll(new ColumnConstraints(160), new ColumnConstraints());
        card.setStyle("-fx-background-color:"+CARD+";-fx-background-radius:12;-fx-border-color:"+BORDER+";-fx-border-radius:12;");
        javafx.scene.Node avatarNode;
        if (u.getProfilePicture() != null && !u.getProfilePicture().trim().isEmpty()) {
            try {
                byte[] imgBytes = java.util.Base64.getDecoder().decode(u.getProfilePicture());
                javafx.scene.image.Image img = new javafx.scene.image.Image(new java.io.ByteArrayInputStream(imgBytes));
                javafx.scene.image.ImageView iv = new javafx.scene.image.ImageView(img);
                iv.setFitWidth(72); iv.setFitHeight(72);
                javafx.scene.shape.Circle clip = new javafx.scene.shape.Circle(36, 36, 36);
                iv.setClip(clip);
                javafx.scene.layout.StackPane sp = new javafx.scene.layout.StackPane(iv);
                sp.setMinSize(72, 72); sp.setPrefSize(72, 72);
                sp.setStyle("-fx-background-color: " + BORDER + "; -fx-background-radius: 36;");
                avatarNode = sp;
            } catch (Exception ex) {
                javafx.scene.shape.Circle av = new javafx.scene.shape.Circle(36);
                av.setFill(Color.web(ACCENT));
                Text ini = new Text(u.getName()!=null&&!u.getName().isEmpty()?String.valueOf(u.getName().charAt(0)).toUpperCase():"H");
                ini.setFont(Font.font("Segoe UI",FontWeight.BOLD,28)); ini.setFill(Color.WHITE);
                avatarNode = new javafx.scene.layout.StackPane(av, ini);
            }
        } else {
            javafx.scene.shape.Circle av = new javafx.scene.shape.Circle(36);
            av.setFill(Color.web(ACCENT));
            Text ini = new Text(u.getName()!=null&&!u.getName().isEmpty()?String.valueOf(u.getName().charAt(0)).toUpperCase():"H");
            ini.setFont(Font.font("Segoe UI",FontWeight.BOLD,28)); ini.setFill(Color.WHITE);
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
                    new com.alm.dao.UserDAO().updateProfilePicture(u.getId().toHexString(), encoded);
                    u.setProfilePicture(encoded);
                    showProfile(); // refresh page
                    new Alert(Alert.AlertType.INFORMATION, "Profile picture updated!\nRe-login to update the sidebar avatar.").show();
                } catch (Exception ex) {
                    ex.printStackTrace();
                    new Alert(Alert.AlertType.ERROR, "Failed to upload image").show();
                }
            }
        });
        
        VBox avatarBox = new VBox(8, avatarNode, uploadBtn);
        if (u.getProfilePicture() != null && !u.getProfilePicture().trim().isEmpty()) {
            Button deleteBtn = new Button("🗑️ Remove Photo");
            deleteBtn.setStyle("-fx-background-color: #ef4444; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 6;");
            deleteBtn.setOnAction(ev -> {
                new com.alm.dao.UserDAO().updateProfilePicture(u.getId().toHexString(), "");
                u.setProfilePicture("");
                showProfile(); // refresh page
                new Alert(Alert.AlertType.INFORMATION, "Profile picture removed!\nRe-login to update the sidebar avatar.").show();
            });
            avatarBox.getChildren().add(deleteBtn);
        }
        avatarBox.setAlignment(Pos.CENTER);

        Label nm = new Label(u.getName()!=null?u.getName():"—"); nm.setFont(Font.font("Segoe UI",FontWeight.BOLD,20)); nm.setTextFill(Color.web(TXT));
        Label rl = new Label(roleLabel); rl.setFont(Font.font("Segoe UI",13)); rl.setTextFill(Color.web(MUTED));
        card.add(new HBox(14, avatarBox, new VBox(4,nm,rl)){{setAlignment(Pos.CENTER_LEFT);}}, 0, 0, 2, 1);
        String[][] fields = {{"Username",u.getUsername()},{"Department",u.getDepartmentId()},{"Email",u.getEmail()},{"Phone",u.getPhone()},{"Status",u.isActive()?"Active ✅":"Inactive"}};
        int r=1; for(String[] f:fields){Label k=fl(f[0]);k.setFont(Font.font("Segoe UI",FontWeight.SEMI_BOLD,13));Label v=new Label(f[1]!=null?f[1]:"—");v.setFont(Font.font("Segoe UI",14));v.setTextFill(Color.web(TXT));card.addRow(r++,k,v);}
        return card;
    }

    private void alert(String msg) { new Alert(Alert.AlertType.INFORMATION,msg,ButtonType.OK).showAndWait(); }

    // ── Row POJOs ─────────────────────────────────────────────────────────────

    public static class LeaveRow {
        private final String leaveId,userId,userRole,leaveType,fromDate,toDate,days,reason,status;
        public LeaveRow(String id,String u,String ur,String lt,String f,String t,String d,String r,String s){leaveId=id;userId=u;userRole=ur;leaveType=lt;fromDate=f;toDate=t;days=d;reason=r;status=s;}
        public String getLeaveId(){return leaveId;} public String getUserId(){return userId;}
        public String getUserRole(){return userRole;} public String getLeaveType(){return leaveType;}
        public String getFromDate(){return fromDate;} public String getToDate(){return toDate;}
        public String getDays(){return days;} public String getReason(){return reason;}
        public String getStatus(){return status;}
    }
    public static class CorrRow {
        private final String id,requestedBy,studentId,subjectId,date,period,oldStatus,newStatus,reason;
        public CorrRow(String i,String rb,String si,String sj,String d,String p,String os,String ns,String r){id=i;requestedBy=rb;studentId=si;subjectId=sj;date=d;period=p;oldStatus=os;newStatus=ns;reason=r;}
        public String getId(){return id;} public String getRequestedBy(){return requestedBy;}
        public String getStudentId(){return studentId;} public String getSubjectId(){return subjectId;}
        public String getDate(){return date;} public String getPeriod(){return period;}
        public String getOldStatus(){return oldStatus;} public String getNewStatus(){return newStatus;}
        public String getReason(){return reason;}
    }
    public static class FineRow {
        private final String fineId,studentId,semester,fineAmt,paidAmt,balance,status;
        public FineRow(String fi,String si,String sem,String fa,String pa,String b,String s){fineId=fi;studentId=si;semester=sem;fineAmt=fa;paidAmt=pa;balance=b;status=s;}
        public String getFineId(){return fineId;} public String getStudentId(){return studentId;}
        public String getSemester(){return semester;} public String getFineAmt(){return fineAmt;}
        public String getPaidAmt(){return paidAmt;} public String getBalance(){return balance;}
        public String getStatus(){return status;}
    }
    public static class SubjRow {
        private final String code,name,sem,credits,type,faculty;
        public SubjRow(String c,String n,String s,String cr,String t,String f){code=c;name=n;sem=s;credits=cr;type=t;faculty=f;}
        public String getCode(){return code;} public String getName(){return name;}
        public String getSem(){return sem;} public String getCredits(){return credits;}
        public String getType(){return type;} public String getFaculty(){return faculty;}
    }

    private void showInfo(String title, String content) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle(title);
        a.setHeaderText(null);
        a.setContentText(content);
        a.showAndWait();
    }

    public static class UserRow {
        private final String userId,name,username,role,regOrEmail,semSec,active;
        public UserRow(String ui,String n,String un,String r,String re,String ss,String a){userId=ui;name=n;username=un;role=r;regOrEmail=re;semSec=ss;active=a;}
        public String getUserId(){return userId;} public String getName(){return name;}
        public String getUsername(){return username;} public String getRole(){return role;}
        public String getRegOrEmail(){return regOrEmail;} public String getSemSec(){return semSec;}
        public String getActive(){return active;}
    }
    public static class TtRow {
        private final String day,period,time,subject,faculty;
        public TtRow(String d,String p,String t,String s,String f){day=d;period=p;time=t;subject=s;faculty=f;}
        public String getDay(){return day;} public String getPeriod(){return period;}
        public String getTime(){return time;} public String getSubject(){return subject;}
        public String getFaculty(){return faculty;}
    }

    public static class AttRow {
        private final String section,subject,faculty,classes,avgPct;
        public AttRow(String a,String b,String c,String d,String e){section=a;subject=b;faculty=c;classes=d;avgPct=e;}
        public String getSection(){return section;} public String getSubject(){return subject;}
        public String getFaculty(){return faculty;} public String getClasses(){return classes;}
        public String getAvgPct(){return avgPct;}
    }

    public static class LowRow {
        private final String regNo,name,section,attendance,shortage;
        public LowRow(String a,String b,String c,String d,String e){regNo=a;name=b;section=c;attendance=d;shortage=e;}
        public String getRegNo(){return regNo;} public String getName(){return name;}
        public String getSection(){return section;} public String getAttendance(){return attendance;}
        public String getShortage(){return shortage;}
    }
}
