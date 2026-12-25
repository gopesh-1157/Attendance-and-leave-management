package com.alm.ui.components.student;

import com.alm.controller.AuthController;
import com.alm.dao.*;
import com.alm.model.User;
import com.alm.service.NotificationPoller;
import com.alm.ui.DashboardPopup;
import com.alm.ui.LoginScreen;
import com.alm.ui.UITheme;
import com.alm.ui.components.Sidebar;
import com.alm.ui.components.StatCard;
import com.alm.util.ExportUtil;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.chart.*;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import javafx.util.Duration;
import org.bson.Document;

import java.io.File;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.*;

/**
 * StudentDashboard — complete student-facing view.
 *
 * Features:
 *  1. Overview cards: attendance %, leave pending count, fine status, unread notifs
 *  2. Leave / OD application with multi-day range + real-time status tracking
 *  3. Leave history with status badges (real-time updated via NotificationPoller)
 *  4. Leave balance summary (quota remaining per type)
 *  5. Marks view: semester-wise published marks with GPA
 *  6. Attendance view: subject-wise % + day-wise grid
 *  7. Notifications panel (auto-refreshed every 30s)
 *  8. Fine tracker (shows outstanding fine with payment status)
 *  9. Quick Actions bar
 * 10. Profile + Change Password
 * 11. Logout
 */
public class StudentDashboard {

    // ── DAOs ──────────────────────────────────────────────────────────────────
    private final AttendanceDAO    attendanceDAO    = new AttendanceDAO();
    private final LeaveDAO         leaveDAO         = new LeaveDAO();
    private final NotificationDAO  notifDAO         = new NotificationDAO();
    private final LeaveBalanceDAO  balanceDAO       = new LeaveBalanceDAO();
    private final FineDAO          fineDAO          = new FineDAO();

    private final TimetableDAO     timetableDAO     = new TimetableDAO();

    private Stage              stage;
    private User               student;
    private StackPane          root;
    private BorderPane         mainLayout;
    private VBox               contentArea;
    private Label              notifBadge;
    private NotificationPoller poller;
    private VBox               leaveHistoryHost;
    private String             currentView = "DASHBOARD";
    private Timeline           fineRefreshTimer;   // auto-refresh for Fine Status tab
    private Timeline           leaveRefreshTimer;  // auto-refresh for Leave History tab

    // ── Modern Light Theme ────────────────────────────────────────────────────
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

    // ── Current academic year (derive from date or store in config) ─────────────
    private static final String ACADEMIC_YEAR = deriveAcademicYear();

    public void show(Stage stage, User student) {
        this.stage   = stage;
        this.student = student;

        stage.setTitle("ALM — Student: " + student.getName());
        stage.setWidth(1150);
        stage.setHeight(720);

        mainLayout = new BorderPane();
        mainLayout.setStyle("-fx-background-color:" + BG + ";");

        // Notification badge for sidebar
        notifBadge = new Label("0");
        notifBadge.setStyle("-fx-background-color:#e94560;-fx-text-fill:white;" +
                            "-fx-padding:1 5;-fx-background-radius:8;-fx-font-size:11;");
        notifBadge.setVisible(false);

        Sidebar sidebar = new Sidebar("Student", student.getName(), student.getProfilePicture());
        sidebar.setOnProfileClick(this::showProfile);
        sidebar.addItem("📊  Dashboard",       this::showDashboard);
        sidebar.addItem("📅  Attendance",      this::showAttendance);
        sidebar.addItem("🏖️  Apply Leave / OD",     this::showLeaveApplication);
        sidebar.addItem("🔔  Notifications",   this::showNotifications);
        sidebar.addItem("💰  Fine Status",     this::showFineStatus);
        sidebar.addSeparator();
        sidebar.addItem("👤  My Profile",      this::showProfile);
        sidebar.addItem("🔑  Change Password", this::showChangePassword);
        sidebar.addItem("🔓  Logout",          this::logout);
        mainLayout.setLeft(sidebar.build());

        contentArea = new VBox(20);
        contentArea.setPadding(new Insets(30));
        contentArea.setStyle("-fx-background-color:" + BG + ";");

        ScrollPane scroll = new ScrollPane(contentArea);
        scroll.setFitToWidth(true);
        scroll.setStyle("-fx-background:" + BG + "; -fx-background-color:" + BG + ";");
        mainLayout.setCenter(scroll);
        DashboardPopup.install(contentArea, stage, "Student");

        root = new StackPane(mainLayout);
        root.setStyle("-fx-background-color:" + BG + ";");

        // Start real-time notification poller
        poller = new NotificationPoller(student.getId().toHexString());
        poller.bindBadgeLabel(notifBadge);
        poller.onNewNotifications(this::handleLiveNotifications);
        poller.start();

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
        stage.setOnCloseRequest(e -> poller.stop());
        stage.setMaximized(true);
        stage.show();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // DASHBOARD
    // ══════════════════════════════════════════════════════════════════════════

    private void showDashboard() {
        currentView = "DASHBOARD";
        contentArea.getChildren().clear();

        int hour = LocalTime.now().getHour();
        String salutation = hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";

        Label greetLbl = new Label(salutation + ", " + student.getName() + " 👋");
        greetLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 24));
        greetLbl.setTextFill(Color.web(TXT));

        Label subLbl = new Label("Student Portal  ·  Sem " + student.getSemester() +
                "  ·  " + student.getSection() + "  ·  " + LocalDate.now());
        subLbl.setFont(Font.font("Segoe UI", 13));
        subLbl.setTextFill(Color.web(MUTED));

        // ── Live stats ────────────────────────────────────────────────────────
        String studentId = student.getId().toHexString();
        Map<String, Object> attStats = attendanceDAO.getOverallStats(studentId);
        double attPct = attStats.containsKey("percentage") ? (double) attStats.get("percentage") : 0.0;
        long pendingLeaves = leaveDAO.countPendingForUser(student.getId().toHexString());
        long unreadNotifs  = notifDAO.countUnread(student.getId().toHexString());
        double outstanding = fineDAO.totalOutstanding(student.getId().toHexString());

        String attColor = attPct >= 75 ? GREEN : attPct >= 65 ? AMBER : ACCENT;

        HBox stats = new HBox(14);
        stats.getChildren().addAll(
                stat("Overall Attendance", String.format("%.1f%%", attPct), attColor),
                stat("Leave Requests",     String.valueOf(pendingLeaves) + " pending", PURPLE),
                stat("Notifications",      String.valueOf(unreadNotifs) + " unread",   BLUE),
                stat("Fine Outstanding",   outstanding > 0
                        ? "₹" + String.format("%.0f", outstanding) : "None", outstanding > 0 ? ACCENT : GREEN)
        );

        // Low attendance warning
        if (attPct < 75 && attPct > 0) {
            Label warn = new Label(String.format(
                    "⚠  Your overall attendance is %.1f%% — below the 75%% minimum. " +
                    "You may face detention if it drops below 65%%.", attPct));
            warn.setStyle("-fx-background-color:#7d1a00;-fx-text-fill:#ffd580;" +
                         "-fx-padding:12 18;-fx-background-radius:8;-fx-font-size:13;" +
                         "-fx-font-weight:bold;");
            warn.setMaxWidth(Double.MAX_VALUE);
            contentArea.getChildren().addAll(greetLbl, subLbl, stats, warn);
        } else {
            contentArea.getChildren().addAll(greetLbl, subLbl, stats);
        }

        // ── Quick Actions ─────────────────────────────────────────────────────
        contentArea.getChildren().add(heading("Quick Actions"));
        HBox quickActions = new HBox(12);
        quickActions.setAlignment(Pos.CENTER_LEFT);
        quickActions.setStyle("-fx-background-color:" + CARD + ";-fx-padding:14;-fx-background-radius:10;");

        Object[][] actions = {
            {"📅 Attendance",     (Runnable) this::showAttendance,   GREEN,    "#1a1a2e"},
            {"🏖️  Apply Leave / OD", (Runnable) this::showLeaveApplication, PURPLE,   "white"},
            {"🔔 Notifications",  (Runnable) this::showNotifications, ACCENT,  "white"},
            {"💰 Fine Status",    (Runnable) this::showFineStatus,   AMBER,    "#1a1a2e"},
            {"🔓 Logout",          (Runnable) this::logout,           "#ef4444","white"}
        };
        for (Object[] act : actions) {
            Button b = new Button((String) act[0]);
            String bg = act[2].toString(); String fg = act[3].toString();
            b.setStyle("-fx-background-color:" + bg + ";-fx-text-fill:" + fg +
                       ";-fx-font-size:13px;-fx-font-weight:bold;-fx-padding:10 18;" +
                       "-fx-background-radius:8;-fx-cursor:hand;");
            b.setEffect(new DropShadow(BlurType.THREE_PASS_BOX, Color.web(bg, 0.4), 8, 0, 0, 3));
            b.setOnMouseEntered(ev -> b.setOpacity(0.85));
            b.setOnMouseExited(ev  -> b.setOpacity(1.0));
            b.setOnAction(ev -> ((Runnable) act[1]).run());
            quickActions.getChildren().add(b);
        }
        contentArea.getChildren().add(quickActions);

        // ── Today's Classes ───────────────────────────────────────────────────
        contentArea.getChildren().add(heading("Today's Classes"));
        List<Document> todayClasses = timetableDAO.findForSectionOnDate(
                student.getDepartmentId(), student.getSemester(),
                student.getSection(), LocalDate.now(), ACADEMIC_YEAR);

        TableView<ClassRow> classTbl = table();
        classTbl.setPrefHeight(160);
        classTbl.getColumns().addAll(
                tcol("Period", "period", 70), tcol("Time", "time", 130),
                tcol("Subject","subject",200), tcol("Faculty","faculty",180)
        );
        if (todayClasses.isEmpty()) {
            classTbl.setPlaceholder(new Label("No classes scheduled today. (Set up timetable in HOD dashboard.)"));
        } else {
            for (Document d : todayClasses) {
                classTbl.getItems().add(new ClassRow(
                        TimetableDAO.periodLabel(d.getInteger("periodNumber", 1)),
                        d.getString("startTime") + "–" + d.getString("endTime"),
                        d.getString("subjectId"), d.getString("facultyId")));
            }
        }
        contentArea.getChildren().add(classTbl);

        // ── Recent Notifications ──────────────────────────────────────────────
        contentArea.getChildren().add(heading("Recent Notifications"));
        List<Document> recentNotifs = notifDAO.findRecentForUser(
                student.getId().toHexString(), 5);

        TableView<NotifRow> notifTbl = table();
        notifTbl.setPrefHeight(190);
        notifTbl.getColumns().addAll(
                tcol("Time",   "time",   150),
                tcol("Type",   "type",    90),
                tcol("Message","message", 500)
        );
        for (Document d : recentNotifs) {
            notifTbl.getItems().add(new NotifRow(
                    NotificationPoller.formatTime(d),
                    d.getString("type"),
                    d.getString("message")));
        }
        if (recentNotifs.isEmpty())
            notifTbl.setPlaceholder(new Label("No notifications yet."));
        contentArea.getChildren().add(notifTbl);

        // Mark all as read when dashboard opens
        notifDAO.markAllRead(student.getId().toHexString());
        poller.pollNow();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // ATTENDANCE
    // ══════════════════════════════════════════════════════════════════════════

    private void showAttendance() {
        currentView = "ATTENDANCE";
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("My Attendance"));

        // ── Charts ───────────────────────────────────────────────────────────
        Map<String, Double> pctMap = attendanceDAO.getAttendancePercent(
                student.getId().toHexString());

        if (!pctMap.isEmpty()) {
            // ── Bar Chart: Attendance % per subject ──────────────────────────
            CategoryAxis xAxis = new CategoryAxis();
            NumberAxis   yAxis = new NumberAxis(0, 100, 10);
            xAxis.setLabel("Subject");
            yAxis.setLabel("Attendance (%)");
            xAxis.setStyle("-fx-tick-label-fill:" + TXT + ";");
            yAxis.setStyle("-fx-tick-label-fill:" + TXT + ";");

            BarChart<String, Number> barChart = new BarChart<>(xAxis, yAxis);
            barChart.setTitle("Subject-wise Attendance");
            barChart.setLegendVisible(false);
            barChart.setAnimated(false);
            barChart.setPrefHeight(300);
            barChart.setStyle("-fx-background-color:" + CARD + ";" +
                              "-fx-border-color:" + BORDER + ";-fx-border-radius:10;");

            XYChart.Series<String, Number> series = new XYChart.Series<>();
            for (Map.Entry<String, Double> e : pctMap.entrySet())
                series.getData().add(new XYChart.Data<>(e.getKey(), e.getValue()));
            barChart.getData().add(series);

            // ── Pie Chart: Present / Absent / OD / Medical ───────────────────
            List<Document> allRecs = attendanceDAO.findAllForStudent(student.getId().toHexString());
            long cntPresent = 0, cntAbsent = 0, cntOD = 0, cntMed = 0;
            for (Document rec : allRecs) {
                String st = rec.getString("status");
                if (st == null) continue;
                switch (st) {
                    case AttendanceDAO.STATUS_PRESENT -> cntPresent++;
                    case AttendanceDAO.STATUS_ABSENT  -> cntAbsent++;
                    case AttendanceDAO.STATUS_LATE    -> cntPresent++; // late counts as present
                    case AttendanceDAO.STATUS_OD      -> cntOD++;
                    case AttendanceDAO.STATUS_MEDICAL -> cntMed++;
                }
            }

            // Colors per category — must match insertion order exactly
            final String CLR_PRESENT = "#10b981"; // green
            final String CLR_ABSENT  = "#ef4444"; // red
            final String CLR_OD      = "#9ca3af"; // grey
            final String CLR_MEDICAL = "#ec4899"; // pink

            ObservableList<PieChart.Data> pieData = FXCollections.observableArrayList();
            List<String> pieColors = new java.util.ArrayList<>();
            if (cntPresent > 0) { pieData.add(new PieChart.Data("Present (" + cntPresent + ")", cntPresent)); pieColors.add(CLR_PRESENT); }
            if (cntAbsent  > 0) { pieData.add(new PieChart.Data("Absent ("  + cntAbsent  + ")", cntAbsent));  pieColors.add(CLR_ABSENT);  }
            if (cntOD      > 0) { pieData.add(new PieChart.Data("On-Duty (" + cntOD      + ")", cntOD));      pieColors.add(CLR_OD);      }
            if (cntMed     > 0) { pieData.add(new PieChart.Data("Medical (" + cntMed     + ")", cntMed));     pieColors.add(CLR_MEDICAL); }

            PieChart pieChart = new PieChart(pieData);
            pieChart.setTitle("Attendance Breakdown");
            pieChart.setAnimated(false);
            pieChart.setPrefHeight(300);
            pieChart.setStyle("-fx-background-color:" + CARD + ";" +
                              "-fx-border-color:" + BORDER + ";-fx-border-radius:10;");

            // Add charts to content FIRST so the scene is set and nodes exist
            HBox chartsRow = new HBox(16, barChart, pieChart);
            HBox.setHgrow(barChart, Priority.ALWAYS);
            HBox.setHgrow(pieChart, Priority.ALWAYS);
            contentArea.getChildren().add(chartsRow);

            // Double runLater — guarantees two JavaFX pulse passes so bar/pie nodes are created
            javafx.application.Platform.runLater(() ->
                javafx.application.Platform.runLater(() -> {
                    // Bar chart — colour each bar by threshold
                    for (XYChart.Data<String, Number> d : series.getData()) {
                        if (d.getNode() == null) continue;
                        double v = d.getYValue().doubleValue();
                        String c = v >= 75 ? CLR_PRESENT : v >= 65 ? CLR_MEDICAL : CLR_ABSENT;
                        d.getNode().setStyle("-fx-bar-fill:" + c + ";-fx-background-radius:4 4 0 0;");
                    }
                    // Pie slices — indexed to match insertion order
                    for (int i = 0; i < pieChart.getData().size(); i++) {
                        PieChart.Data slice = pieChart.getData().get(i);
                        if (slice.getNode() != null && i < pieColors.size())
                            slice.getNode().setStyle("-fx-pie-color:" + pieColors.get(i) + ";");
                    }
                    // Pie legend dots — matched by label prefix
                    pieChart.lookupAll(".chart-legend-item-symbol").forEach(n -> {
                        javafx.scene.Node par = n.getParent();
                        if (!(par instanceof Label lbl)) return;
                        String t = lbl.getText();
                        String c = t.startsWith("Present") ? CLR_PRESENT
                                 : t.startsWith("Absent")  ? CLR_ABSENT
                                 : t.startsWith("On-Duty") ? CLR_OD
                                 : CLR_MEDICAL;
                        n.setStyle("-fx-background-color:" + c + ";");
                    });
                })
            );
        }


        // ── Attendance colour legend ─────────────────────────────────────────
        HBox legend = new HBox(24);
        legend.setAlignment(Pos.CENTER_LEFT);
        legend.setPadding(new Insets(10, 16, 10, 16));
        legend.setStyle("-fx-background-color:#f8fafc;-fx-border-color:" + BORDER +
                        ";-fx-border-radius:8;-fx-background-radius:8;");

        for (Object[] item : new Object[][]{
                {"#10b981", "≥ 75%  Safe"},
                {"#f59e0b", "65 – 74%  Warning"},
                {"#ef4444", "< 65%  Detained Risk"}}) {
            String clr  = (String) item[0];
            String text = (String) item[1];

            // Coloured dot
            Label dot = new Label("●");
            dot.setFont(Font.font("Segoe UI", 18));
            dot.setTextFill(Color.web(clr));

            Label lbl = new Label(text);
            lbl.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
            lbl.setTextFill(Color.web(TXT));

            HBox entry = new HBox(6, dot, lbl);
            entry.setAlignment(Pos.CENTER_LEFT);
            legend.getChildren().add(entry);
        }

        // Separator
        Label sep = new Label("|");
        sep.setTextFill(Color.web(BORDER));
        sep.setFont(Font.font(14));
        legend.getChildren().add(0, sep); // intentional: add decorative separator after build
        legend.getChildren().remove(sep); // remove immediately — just used to trigger build

        Label legendTitle = new Label("Colour Key:");
        legendTitle.setFont(Font.font("Segoe UI", FontWeight.BOLD, 12));
        legendTitle.setTextFill(Color.web(MUTED));
        legend.getChildren().add(0, legendTitle);

        contentArea.getChildren().add(legend);

        // ── Subject-wise summary cards (clickable) ───────────────────────────
        HBox cards = new HBox(14);

        for (Map.Entry<String, Double> e : pctMap.entrySet()) {
            final String subjectId = e.getKey();
            double pct   = e.getValue();
            String color = pct >= 75 ? GREEN : pct >= 65 ? AMBER : ACCENT;

            // Build clickable stat card
            VBox card = new StatCard(subjectId, String.format("%.1f%%", pct), color).build();
            card.setStyle(card.getStyle() + "-fx-cursor:hand;");
            card.setOnMouseClicked(ev -> showSubjectDetail(subjectId, pct));
            card.setOnMouseEntered(ev -> card.setOpacity(0.82));
            card.setOnMouseExited(ev  -> card.setOpacity(1.0));
            cards.getChildren().add(card);
        }
        if (pctMap.isEmpty()) cards.getChildren().add(muted("No attendance records yet."));
        contentArea.getChildren().add(cards);

        // ── Day-wise grid ─────────────────────────────────────────────────────
        contentArea.getChildren().add(heading("Day-wise Attendance Grid"));

        List<Map<String, String>> grid = attendanceDAO.buildDayWiseGrid(
                student.getId().toHexString());

        TableView<Map<String, String>> gridTbl = new TableView<>();
        gridTbl.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:" + BORDER +
                          ";-fx-border-radius:8;-fx-font-size:12;");
        gridTbl.setColumnResizePolicy(TableView.UNCONSTRAINED_RESIZE_POLICY);
        gridTbl.setPrefHeight(320);

        TableColumn<Map<String, String>, String> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().get("date")));
        dateCol.setPrefWidth(110);
        gridTbl.getColumns().add(dateCol);

        for (int h = 1; h <= 8; h++) {
            final int slot = h;
            TableColumn<Map<String, String>, String> col = new TableColumn<>("H" + h);
            col.setCellValueFactory(cd -> new SimpleStringProperty(cd.getValue().getOrDefault("h" + slot, "-")));
            col.setPrefWidth(90);
            col.setCellFactory(tc -> new javafx.scene.control.TableCell<>() {
                @Override protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) { setText(null); setStyle(""); return; }
                    setText(item);
                    String uItem = item.toUpperCase();
                    if (uItem.contains("(A)")) setStyle("-fx-text-fill:#ef4444;-fx-font-weight:bold;"); // Red
                    else if (uItem.contains("(OD)")) setStyle("-fx-text-fill:#9ca3af;-fx-font-weight:bold;"); // Grey
                    else if (uItem.contains("(M)") || uItem.contains("(LEAVE)") || uItem.contains("LEAVE")) setStyle("-fx-text-fill:#ec4899;-fx-font-weight:bold;"); // Pink
                    else if (uItem.contains("(P)")) setStyle("-fx-text-fill:#10b981;-fx-font-weight:bold;"); // Green
                    else setStyle("-fx-text-fill:" + TXT + ";");
                }
            });
            gridTbl.getColumns().add(col);
        }

        if (grid.isEmpty()) {
            gridTbl.setPlaceholder(new Label("No attendance records found."));
        } else {
            // -- OVERLAY APPROVED LEAVES --
            // If faculty hasn't taken attendance, grid shows "-". We overlay "OD" or "M".
            try {
                List<Document> leaves = leaveDAO.findByUser(student.getId().toHexString());
                for (Document leave : leaves) {
                    if ("APPROVED".equals(leave.getString("status"))) {
                        String lType = leave.getString("leaveType");
                        String symbol = "OD".equalsIgnoreCase(lType) ? "(OD)" : "(M)";
                        LocalDate from = LocalDate.parse(leave.getString("fromDate"));
                        LocalDate to = LocalDate.parse(leave.getString("toDate"));
                        String periods = leave.getString("periods");

                        List<Integer> pNums = new ArrayList<>();
                        if (periods != null && !periods.isBlank()) {
                            for (String p : periods.split(",")) {
                                try {
                                    pNums.add(Integer.parseInt(p.trim().toUpperCase().substring(1)));
                                } catch (Exception ignored) {}
                            }
                        } else {
                            for (int i=1; i<=8; i++) pNums.add(i);
                        }

                        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
                            String dStr = d.toString();
                            Map<String, String> row = null;
                            for (Map<String, String> r : grid) {
                                if (dStr.equals(r.get("date"))) {
                                    row = r; break;
                                }
                            }
                            if (row == null) {
                                row = new LinkedHashMap<>();
                                row.put("date", dStr);
                                for(int h=1; h<=8; h++) row.put("h"+h, "-");
                                grid.add(row);
                            }

                            for (int h : pNums) {
                                String currentVal = row.get("h"+h);
                                if (currentVal == null || "-".equals(currentVal)) {
                                    row.put("h"+h, lType + " " + symbol);
                                } else if (currentVal.endsWith(" (A)")) {
                                    row.put("h"+h, currentVal.replace(" (A)", " " + symbol));
                                }
                            }
                        }
                    }
                }
                // Sort grid so newest dates are at top
                grid.sort((r1, r2) -> r2.get("date").compareTo(r1.get("date")));
            } catch (Exception ex) {
                System.err.println("[StudentDashboard] Error overlaying leaves: " + ex.getMessage());
            }

            gridTbl.getItems().addAll(grid);
        }
        contentArea.getChildren().add(gridTbl);

        // ── Export ────────────────────────────────────────────────────────────
        Button exportBtn = btn("⬇ Export CSV");
        exportBtn.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("Save Attendance CSV");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV", "*.csv"));
            fc.setInitialFileName("attendance_" + student.getRegisterNumber() + ".csv");
            File file = fc.showSaveDialog(stage);
            if (file != null) {
                try {
                    String csv = ExportUtil.dayWiseGridToCsv(grid,
                            student.getName(), student.getRegisterNumber());
                    ExportUtil.saveToFile(csv, file.getAbsolutePath());
                    ExportUtil.openInDefaultApp(file);
                } catch (Exception ex) {
                    alert("Export failed: " + ex.getMessage());
                }
            }
        });
        contentArea.getChildren().add(exportBtn);
    }

    private void showSubjectDetail(String subjectId, double pct) {
        List<Document> records = attendanceDAO.findForStudentSubject(student.getId().toHexString(), subjectId);
        int total = records.size();
        int present = 0, absent = 0, late = 0, od = 0, medical = 0;

        for (Document d : records) {
            String st = d.getString("status");
            if (st == null) continue;
            switch (st) {
                case AttendanceDAO.STATUS_PRESENT: present++; break;
                case AttendanceDAO.STATUS_ABSENT: absent++; break;
                case AttendanceDAO.STATUS_LATE: late++; break;
                case AttendanceDAO.STATUS_OD: od++; break;
                case AttendanceDAO.STATUS_MEDICAL: medical++; break;
            }
        }

        // ── Build modern popup in-window ───────────────────────────────────────
        Region overlay = new Region();
        overlay.setStyle("-fx-background-color: rgba(0,0,0,0.4);");
        
        // ── Header with icon & title ──────────────────────────────────────────
        Label iconLbl = new Label("📊");
        iconLbl.setFont(Font.font(20));
        Label titleLbl = new Label("Attendance Summary");
        titleLbl.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 15));
        titleLbl.setTextFill(Color.web(TXT));
        HBox headerBar = new HBox(8, iconLbl, titleLbl);
        headerBar.setAlignment(Pos.CENTER_LEFT);
        headerBar.setPadding(new Insets(16, 20, 12, 20));
        headerBar.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:transparent transparent " + BORDER + " transparent;-fx-border-width:0 0 1 0;");

        // ── Subject title ─────────────────────────────────────────────────────
        Label subjTitle = new Label("Detailed Statistics: " + subjectId);
        subjTitle.setFont(Font.font("Segoe UI", FontWeight.BOLD, 17));
        subjTitle.setTextFill(Color.web(TXT));
        VBox.setMargin(subjTitle, new Insets(4, 0, 10, 0));

        // ── Stat rows ─────────────────────────────────────────────────────────
        String[][] stats = {
            {"Total Periods Conducted:", String.valueOf(total)},
            {"Periods Present:",         String.valueOf(present)},
            {"Periods Absent:",          String.valueOf(absent)},
            {"Periods Late:",            String.valueOf(late)},
            {"Periods On-Duty (OD):",    String.valueOf(od)},
            {"Periods Medical Leave:",   String.valueOf(medical)}
        };

        VBox statRows = new VBox(0);
        for (String[] row : stats) {
            Label keyLbl = new Label(row[0]);
            keyLbl.setFont(Font.font("Segoe UI", 13));
            keyLbl.setTextFill(Color.web(TXT));
            keyLbl.setMinWidth(200);

            Label valLbl = new Label(row[1]);
            valLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
            valLbl.setTextFill(Color.web(TXT));

            HBox statRow = new HBox(valLbl);
            HBox.setHgrow(keyLbl, Priority.ALWAYS);
            statRow.setAlignment(Pos.CENTER_LEFT);

            HBox fullRow = new HBox(12, keyLbl, statRow);
            fullRow.setAlignment(Pos.CENTER_LEFT);
            fullRow.setPadding(new Insets(7, 0, 7, 0));
            fullRow.setStyle("-fx-border-color:transparent transparent " + BORDER + " transparent;-fx-border-width:0 0 0.5 0;");
            statRows.getChildren().add(fullRow);
        }

        // ── Overall percentage row (bold, coloured) ───────────────────────────
        String pctColor = pct >= 75 ? GREEN : pct >= 65 ? AMBER : "#ef4444";

        Label pctKeyLbl = new Label("Overall Percentage:");
        pctKeyLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 14));
        pctKeyLbl.setTextFill(Color.web(TXT));
        pctKeyLbl.setMinWidth(200);

        Label pctValLbl = new Label(String.format("%.1f%%", pct));
        pctValLbl.setFont(Font.font("Segoe UI", FontWeight.EXTRA_BOLD, 15));
        pctValLbl.setTextFill(Color.web(pctColor));

        HBox pctRow = new HBox(12, pctKeyLbl, pctValLbl);
        pctRow.setAlignment(Pos.CENTER_LEFT);
        pctRow.setPadding(new Insets(10, 0, 6, 0));

        // ── Progress bar ──────────────────────────────────────────────────────
        double barWidth = 310;
        StackPane progressBg = new StackPane();
        progressBg.setMinHeight(8);
        progressBg.setMaxHeight(8);
        progressBg.setPrefWidth(barWidth);
        progressBg.setStyle("-fx-background-color:#e2e8f0;-fx-background-radius:4;");

        Region progressFill = new Region();
        progressFill.setMinHeight(8);
        progressFill.setMaxHeight(8);
        progressFill.setMaxWidth(Math.max(0, Math.min(barWidth, barWidth * pct / 100.0)));
        progressFill.setStyle("-fx-background-color:" + pctColor + ";-fx-background-radius:4;");

        StackPane progressBar = new StackPane(progressBg, progressFill);
        StackPane.setAlignment(progressFill, Pos.CENTER_LEFT);
        progressBar.setPadding(new Insets(0, 0, 6, 0));

        // ── Close button ──────────────────────────────────────────────────────
        Button closeBtn = new Button("Close");
        closeBtn.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
        closeBtn.setStyle("-fx-background-color:" + CARD + ";-fx-text-fill:" + TXT +
                          ";-fx-padding:8 28;-fx-background-radius:6;" +
                          "-fx-border-color:" + BORDER + ";-fx-border-radius:6;-fx-cursor:hand;");
        closeBtn.setOnMouseEntered(ev -> closeBtn.setStyle(
                "-fx-background-color:" + BG + ";-fx-text-fill:" + TXT +
                ";-fx-padding:8 28;-fx-background-radius:6;" +
                "-fx-border-color:" + ACCENT + ";-fx-border-radius:6;-fx-cursor:hand;"));
        closeBtn.setOnMouseExited(ev -> closeBtn.setStyle(
                "-fx-background-color:" + CARD + ";-fx-text-fill:" + TXT +
                ";-fx-padding:8 28;-fx-background-radius:6;" +
                "-fx-border-color:" + BORDER + ";-fx-border-radius:6;-fx-cursor:hand;"));
        closeBtn.setOnAction(ev -> root.getChildren().remove(root.getChildren().size() - 1));

        HBox btnRow = new HBox(closeBtn);
        btnRow.setAlignment(Pos.CENTER_RIGHT);
        btnRow.setPadding(new Insets(10, 0, 0, 0));

        // ── Assemble body ─────────────────────────────────────────────────────
        VBox body = new VBox(0, subjTitle, statRows, pctRow, progressBar, btnRow);
        body.setPadding(new Insets(20, 24, 20, 24));

        VBox popupRoot = new VBox(0, headerBar, body);
        popupRoot.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:12;");
        popupRoot.setMaxSize(400, Region.USE_PREF_SIZE);
        popupRoot.setEffect(new DropShadow(BlurType.THREE_PASS_BOX,
                Color.rgb(15, 23, 42, 0.18), 24, 0, 0, 6));

        StackPane modalContainer = new StackPane(overlay, popupRoot);
        StackPane.setAlignment(popupRoot, Pos.CENTER);
        
        overlay.setOnMouseClicked(ev -> root.getChildren().remove(modalContainer));
        
        root.getChildren().add(modalContainer);
    }



    // ══════════════════════════════════════════════════════════════════════════
    // LEAVE / OD APPLICATION
    // ══════════════════════════════════════════════════════════════════════════
    // ══════════════════════════════════════════════════════════════════════════
    // LEAVE & OD APPLICATION (UNIFIED)
    // ══════════════════════════════════════════════════════════════════════════

    private void showLeaveApplication() {
        currentView = "LEAVE_APP";
        stopLeaveTimer();
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("Apply Leave / OD"));

        String balSummary = balanceDAO.balanceSummary(
                student.getId().toHexString(), ACADEMIC_YEAR, student.getSemester());
        Label balLbl = new Label("Available balance  ·  " + balSummary);
        balLbl.setStyle("-fx-background-color:#0a2a0a;-fx-text-fill:" + GREEN +
                        ";-fx-padding:10 16;-fx-background-radius:8;-fx-font-size:13;");
        balLbl.setMaxWidth(Double.MAX_VALUE);
        contentArea.getChildren().add(balLbl);

        GridPane form = formGrid();

        ComboBox<String> appTypeBox = combo("LEAVE", "OD");
        ComboBox<String> leaveTypeBox = combo("CASUAL", "SICK", "PERSONAL", "EMERGENCY");
        ComboBox<String> odTypeBox = combo(
                "Industrial Visit (IV)", "Paper Presentation", "Hackathon",
                "Internship", "Sports / Games", "Cultural Event",
                "Workshop / Seminar", "Conference", "Other");

        ComboBox<com.alm.model.User> inchargeField = new ComboBox<>();
        inchargeField.setPromptText("Select Event Incharge");
        inchargeField.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT + ";-fx-background-radius:8;");
        inchargeField.setMaxWidth(Double.MAX_VALUE);
        java.util.List<com.alm.model.User> allFaculty = new com.alm.dao.UserDAO()
                .findAllActive().stream()
                .filter(u -> "FACULTY".equals(u.getRole()))
                .collect(java.util.stream.Collectors.toList());
        inchargeField.getItems().addAll(allFaculty);
        inchargeField.setConverter(new javafx.util.StringConverter<>() {
            public String toString(com.alm.model.User u) { return u == null ? "" : u.getName(); }
            public com.alm.model.User fromString(String s) { return null; }
        });

        DatePicker fromDate = new DatePicker(LocalDate.now());
        DatePicker toDate   = new DatePicker(LocalDate.now());
        Label toDateLabel   = fl("To Date");

        Label durationLbl = new Label("Duration: 1 day");
        durationLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");

        javafx.scene.control.ToggleGroup modeGroup = new javafx.scene.control.ToggleGroup();
        RadioButton fullDayRb = new RadioButton("Full Day");
        fullDayRb.setToggleGroup(modeGroup); fullDayRb.setSelected(true);
        fullDayRb.setTextFill(Color.web(TXT)); fullDayRb.setStyle("-fx-font-size:13;");
        RadioButton periodRb = new RadioButton("Specific Periods");
        periodRb.setToggleGroup(modeGroup);
        periodRb.setTextFill(Color.web(TXT)); periodRb.setStyle("-fx-font-size:13;");
        HBox modeRow = new HBox(18, fullDayRb, periodRb);
        modeRow.setAlignment(Pos.CENTER_LEFT);

        CheckBox[] periodCbs = new CheckBox[8];
        HBox periodRow = new HBox(10);
        periodRow.setAlignment(Pos.CENTER_LEFT);
        for (int i = 0; i < 8; i++) {
            periodCbs[i] = new CheckBox("H" + (i + 1));
            periodCbs[i].setTextFill(Color.web(TXT));
            periodCbs[i].setStyle("-fx-font-size:12;");
            periodRow.getChildren().add(periodCbs[i]);
        }
        VBox periodBox = new VBox(4, new Label("Select Periods") {{
            setTextFill(Color.web(MUTED)); setFont(Font.font("Segoe UI", 11));
        }}, periodRow);
        periodBox.setVisible(false);
        periodBox.setManaged(false);

        TextArea reasonArea = new TextArea();
        reasonArea.setPrefRowCount(3);
        reasonArea.setPromptText("Enter reason or event details...");
        reasonArea.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT + ";-fx-background-radius:8;");

        String[] encodedDoc = new String[]{""};
        Button uploadDocBtn = new Button("📎 Attach Document (Max 2MB)");
        uploadDocBtn.setStyle("-fx-background-color: " + BORDER + "; -fx-cursor: hand; -fx-background-radius: 6;");
        Label docNameLbl = new Label();
        docNameLbl.setStyle("-fx-text-fill: " + MUTED + "; -fx-font-size: 11;");
        uploadDocBtn.setOnAction(e -> {
            javafx.stage.FileChooser fc = new javafx.stage.FileChooser();
            fc.setTitle("Select Supporting Document");
            fc.getExtensionFilters().add(new javafx.stage.FileChooser.ExtensionFilter(
                    "Documents & Images", "*.pdf", "*.png", "*.jpg", "*.jpeg"));
            java.io.File selectedFile = fc.showOpenDialog(null);
            if (selectedFile != null) {
                if (selectedFile.length() > 2 * 1024 * 1024) {
                    new Alert(Alert.AlertType.WARNING, "Document must be under 2MB").show(); return;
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

        VBox typeContainer = new VBox(8);

        Runnable updateVisibility = () -> {
            boolean isOD = "OD".equals(appTypeBox.getValue());
            boolean isPeriod = periodRb.isSelected();

            typeContainer.getChildren().clear();
            if (isOD) {
                typeContainer.getChildren().add(fieldBox("OD Type", odTypeBox));
                typeContainer.getChildren().add(fieldBox("Event Incharge", inchargeField));
            } else {
                typeContainer.getChildren().add(fieldBox("Leave Type", leaveTypeBox));
            }

            toDate.setVisible(!isPeriod); toDate.setManaged(!isPeriod);
            toDateLabel.setVisible(!isPeriod); toDateLabel.setManaged(!isPeriod);
            periodBox.setVisible(isPeriod); periodBox.setManaged(isPeriod);

            if (isPeriod) toDate.setValue(fromDate.getValue());

            boolean needsDoc = isOD || ("SICK".equals(leaveTypeBox.getValue()) && !isPeriod);
            docBox.setVisible(needsDoc);
            docBox.setManaged(needsDoc);
            if (!needsDoc) { encodedDoc[0] = ""; docNameLbl.setText(""); }
        };

        appTypeBox.setOnAction(e -> updateVisibility.run());
        leaveTypeBox.setOnAction(e -> updateVisibility.run());
        modeGroup.selectedToggleProperty().addListener((obs, oldT, newT) -> updateVisibility.run());

        Runnable updDur = () -> {
            if (fullDayRb.isSelected()) {
                if (fromDate.getValue() != null && toDate.getValue() != null) {
                    long d = java.time.temporal.ChronoUnit.DAYS.between(
                            fromDate.getValue(), toDate.getValue()) + 1;
                    durationLbl.setText("Duration: " + (d < 1 ? "⚠ invalid range" : d + " day(s)"));
                    durationLbl.setStyle("-fx-text-fill:" + (d < 1 ? ACCENT : GREEN) + ";-fx-font-size:13;");
                }
            } else {
                long count = 0;
                for (CheckBox cb : periodCbs) { if (cb.isSelected()) count++; }
                if (count == 0) {
                    durationLbl.setText("⚠ Select at least one period");
                    durationLbl.setStyle("-fx-text-fill:" + ACCENT + ";-fx-font-size:13;");
                } else {
                    durationLbl.setText(count + " period(s) on " + fromDate.getValue());
                    durationLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
                }
            }
        };
        fromDate.setOnAction(ev -> { updDur.run(); updateVisibility.run(); });
        toDate.setOnAction(ev   -> updDur.run());
        for (CheckBox cb : periodCbs) { cb.setOnAction(ev -> updDur.run()); }

        form.addRow(0, fl("Application Type"), appTypeBox);
        form.addRow(1, fl("Details"),          typeContainer);
        form.addRow(2, fl("Duration Mode"),    modeRow);
        form.addRow(3, fl("From Date"),        fromDate);
        form.addRow(4, toDateLabel,            toDate);
        form.addRow(5, fl(""),                 periodBox);
        form.addRow(6, fl(""),                 durationLbl);
        form.addRow(7, fl("Reason"),           reasonArea);
        form.addRow(8, fl("Document"),         docBox);

        updateVisibility.run();
        updDur.run();

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + GREEN + ";-fx-font-size:13;");
        statusLbl.setWrapText(true);

        Button submitBtn = accentBtn("Submit Request");
        submitBtn.setOnAction(e -> {
            boolean isOD = "OD".equals(appTypeBox.getValue());
            if (isOD && inchargeField.getValue() == null) {
                statusLbl.setText("⚠  Event incharge faculty is required for OD."); return;
            }
            if (reasonArea.getText().trim().isEmpty()) {
                statusLbl.setText("⚠  Please enter a reason."); return;
            }

            boolean isPeriodMode = periodRb.isSelected();
            String periodsStr = null;
            if (isPeriodMode) {
                StringBuilder sb = new StringBuilder();
                for (CheckBox cb : periodCbs) {
                    if (cb.isSelected()) {
                        if (sb.length() > 0) sb.append(",");
                        sb.append(cb.getText());
                    }
                }
                if (sb.length() == 0) { statusLbl.setText("⚠  Select at least one period."); return; }
                periodsStr = sb.toString();
                toDate.setValue(fromDate.getValue());
            }

            if (toDate.getValue().isBefore(fromDate.getValue())) {
                statusLbl.setText("⚠  To-date cannot be before From-date."); return;
            }

            long days = isPeriodMode ? 0 : java.time.temporal.ChronoUnit.DAYS.between(fromDate.getValue(), toDate.getValue()) + 1;

            if (!isOD && !isPeriodMode) {
                String balErr = balanceDAO.checkBalance(
                        student.getId().toHexString(), ACADEMIC_YEAR,
                        student.getSemester(), leaveTypeBox.getValue(), (int) days);
                if (balErr != null) { statusLbl.setText("⚠  " + balErr); return; }
            }

            String inchargeId = isOD ? inchargeField.getValue().getId().toHexString() : null;
            String typeToSave = isOD ? "OD" : leaveTypeBox.getValue();
            String fullReason = isOD ? "[" + odTypeBox.getValue() + "] " + reasonArea.getText().trim() : reasonArea.getText().trim();

            try {
                leaveDAO.insertLeave(
                        student.getId().toHexString(), typeToSave,
                        fromDate.getValue().toString(), toDate.getValue().toString(),
                        fullReason, encodedDoc[0], inchargeId, periodsStr);

                String chain = isOD ? "→ Event Incharge → Staff Advisor → HOD" : "→ Staff Advisor → HOD";
                String durDesc = isPeriodMode ? periodsStr + " on " + fromDate.getValue() : days + " day(s)";
                statusLbl.setText("✅  Request (" + durDesc + ") submitted. Approval chain: " + chain);

                reasonArea.clear();
                encodedDoc[0] = ""; docNameLbl.setText("");
                if (isOD) inchargeField.setValue(null);
                for (CheckBox cb : periodCbs) cb.setSelected(false);
                balLbl.setText("Available balance  ·  " + balanceDAO.balanceSummary(
                        student.getId().toHexString(), ACADEMIC_YEAR, student.getSemester()));
                loadCombinedHistory();
                poller.pollNow();
            } catch (Exception ex) {
                statusLbl.setText("❌  " + ex.getMessage());
            }
        });

        form.add(submitBtn, 1, 9);
        form.add(statusLbl, 0, 10, 2, 1);
        contentArea.getChildren().add(form);

        contentArea.getChildren().add(heading("My Applications History"));
        leaveHistoryHost = new VBox();
        contentArea.getChildren().add(leaveHistoryHost);
        loadCombinedHistory();

        leaveRefreshTimer = new Timeline(new KeyFrame(Duration.seconds(30), ev -> {
            if (!"LEAVE_APP".equals(currentView)) { stopLeaveTimer(); return; }
            loadCombinedHistory();
        }));
        leaveRefreshTimer.setCycleCount(Timeline.INDEFINITE);
        leaveRefreshTimer.play();
    }

    private void loadCombinedHistory() {
        TableView<LeaveRow> hist = table();
        hist.setPrefHeight(260);
        hist.getColumns().addAll(
                tcol("App Type", "leaveType", 80),
                tcol("From",     "fromDate",  100),
                tcol("To",       "toDate",    100),
                tcol("Days",     "days",       55),
                tcol("Periods",  "periods",   100),
                tcol("Reason",   "reason",    180),
                tcol("Status",   "status",    120),
                tcol("Remarks",  "remarks",   160)
        );

        List<Document> docs = leaveDAO.findByUser(student.getId().toHexString());
        for (Document d : docs) {
            Integer dur = d.getInteger("durationDays");
            String days = dur != null ? String.valueOf(dur) : "1";
            String remarks = d.getString("remarks");
            String periods = d.getString("periods");
            if (periods == null || periods.isBlank()) periods = "Full Day";
            if (dur != null && dur == 0) days = "—";

            String lType = d.getString("leaveType");
            String rawReason = d.getString("reason");
            String displayReason = rawReason != null ? rawReason : "";

            if ("OD".equalsIgnoreCase(lType) && rawReason != null && rawReason.startsWith("[")) {
                int end = rawReason.indexOf("]");
                if (end > 0) {
                    lType = "OD (" + rawReason.substring(1, end) + ")";
                    displayReason = rawReason.substring(end + 1).trim();
                }
            }

            hist.getItems().add(new LeaveRow(
                    lType,
                    d.getString("fromDate"),
                    d.getString("toDate"),
                    days,
                    periods,
                    displayReason,
                    d.getString("status"),
                    remarks != null ? remarks : ""));
        }
        if (docs.isEmpty()) hist.setPlaceholder(new Label("No requests found."));

        Button cancelBtn = btn("❌ Cancel Selected");
        cancelBtn.setOnAction(e -> {
            LeaveRow sel = hist.getSelectionModel().getSelectedItem();
            if (sel == null) { alert("Select a row to cancel."); return; }
            if (!"PENDING".equals(sel.getStatus())) { alert("Only PENDING requests can be cancelled."); return; }

            String baseType = sel.getLeaveType().startsWith("OD") ? "OD" : sel.getLeaveType();

            docs.stream()
                .filter(d -> sel.getFromDate().equals(d.getString("fromDate")) &&
                             baseType.equalsIgnoreCase(d.getString("leaveType")))
                .findFirst()
                .ifPresent(d -> {
                    leaveDAO.cancelLeave(d.getObjectId("_id").toHexString());
                    hist.getItems().remove(sel);
                });
        });

        VBox histBox = new VBox(8, hist, cancelBtn);
        if (leaveHistoryHost != null) {
            leaveHistoryHost.getChildren().setAll(histBox);
        }
    }
    // NOTIFICATIONS
    // ══════════════════════════════════════════════════════════════════════════

    private void showNotifications() {
        currentView = "NOTIFICATIONS";
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("All Notifications"));

        List<Document> notifs = notifDAO.findRecentForUser(
                student.getId().toHexString(), 50);

        TableView<NotifRow> tbl = table();
        tbl.setPrefHeight(420);
        tbl.getColumns().addAll(
                tcol("Time",   "time",    160),
                tcol("Type",   "type",     90),
                tcol("Message","message",  550)
        );
        for (Document d : notifs) {
            tbl.getItems().add(new NotifRow(
                    NotificationPoller.formatTime(d),
                    d.getString("type"),
                    d.getString("message")));
        }
        if (notifs.isEmpty())
            tbl.setPlaceholder(new Label("No notifications."));

        Button markAllBtn = btn("✅ Mark All Read");
        markAllBtn.setOnAction(e -> {
            notifDAO.markAllRead(student.getId().toHexString());
            poller.pollNow();
        });

        contentArea.getChildren().addAll(tbl, markAllBtn);
        notifDAO.markAllRead(student.getId().toHexString());
        poller.pollNow();
    }

    private void refreshNotifBadge() {
        long count = notifDAO.countUnread(student.getId().toHexString());
        notifBadge.setText(count > 0 ? String.valueOf(count) : "");
        notifBadge.setVisible(count > 0);
    }

    private void handleLiveNotifications(List<Document> docs) {
        refreshNotifBadge();
        if (docs == null || docs.isEmpty()) return;

        boolean hasAttendance   = false;
        boolean hasLeave        = false;
        boolean hasAnnouncement = false;
        boolean hasFine         = false;

        for (Document d : docs) {
            String type = d.getString("type");
            if (NotificationDAO.TYPE_ATTENDANCE.equals(type))   hasAttendance = true;
            if (NotificationDAO.TYPE_LEAVE.equals(type))        hasLeave = true;
            if (NotificationDAO.TYPE_ANNOUNCEMENT.equals(type)) hasAnnouncement = true;
            if (NotificationDAO.TYPE_FINE.equals(type))         hasFine = true;
        }

        if (hasAttendance) {
            if ("ATTENDANCE".equals(currentView)) showAttendance();
        }
        if (hasLeave || hasFine) {
            if ("LEAVE_APP".equals(currentView)) loadCombinedHistory();
            if ("FINE_STATUS".equals(currentView)) showFineStatus();
        }

        // If on dashboard, any notification should trigger a full refresh
        if ("DASHBOARD".equals(currentView) && (hasAttendance || hasLeave || hasAnnouncement || hasFine)) {
            showDashboard();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FINE STATUS
    // ══════════════════════════════════════════════════════════════════════════

    private void stopFineTimer() {
        if (fineRefreshTimer != null) { fineRefreshTimer.stop(); fineRefreshTimer = null; }
    }

    private void stopLeaveTimer() {
        if (leaveRefreshTimer != null) { leaveRefreshTimer.stop(); leaveRefreshTimer = null; }
    }

    private void showFineStatus() {
        currentView = "FINE_STATUS";
        stopFineTimer();
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("Fine Status"));
        contentArea.getChildren().add(muted(
                "Leave fine policy: first 10 approved leave days per semester are free. " +
                "Each additional day costs ₹200. Payment must be made at the accounts office."));

        // ── Live containers (updated in place by the refresh Runnable) ────────
        HBox summary = new HBox(14);

        TableView<FineRow> tbl = table();
        tbl.setPrefHeight(220);
        tbl.getColumns().addAll(
                tcol("Sem",        "semester",    60),
                tcol("Year",       "year",        90),
                tcol("Fine (₹)",   "fineAmt",     90),
                tcol("Paid (₹)",   "paidAmt",     90),
                tcol("Remaining",  "remaining",   100),
                tcol("Status",     "status",      100)
        );

        Label fineWarn = new Label();
        fineWarn.setStyle("-fx-background-color:#4a1800;-fx-text-fill:#ffd580;" +
                          "-fx-padding:12 18;-fx-background-radius:8;-fx-font-size:13;" +
                          "-fx-font-weight:bold;");
        fineWarn.setMaxWidth(Double.MAX_VALUE);
        fineWarn.setWrapText(true);
        fineWarn.setVisible(false);
        fineWarn.setManaged(false);

        // Timestamp label in bottom-right corner
        Label lastRefreshed = new Label();
        lastRefreshed.setStyle("-fx-text-fill:" + MUTED + ";-fx-font-size:11;");

        // ── Shared refresh logic ────────────────────────────────────────
        Runnable refresh = () -> {
            Document bd = leaveDAO.getFineBreakdown(student.getId().toHexString(), ACADEMIC_YEAR);
            long totalDays  = bd.getLong("totalApprovedDays") != null ? bd.getLong("totalApprovedDays") : 0L;
            long excessDays = bd.getLong("excessDays")         != null ? bd.getLong("excessDays")         : 0L;
            double fineAmt  = bd.getDouble("fineAmount")       != null ? bd.getDouble("fineAmount")       : 0.0;

            summary.getChildren().setAll(
                    stat("Total Approved Days", String.valueOf(totalDays),  PURPLE),
                    stat("Free Limit",           "10 days",                  GREEN),
                    stat("Excess Days",           String.valueOf(excessDays), excessDays > 0 ? ACCENT : GREEN),
                    stat("Fine Amount",           excessDays > 0
                            ? "₹" + String.format("%.0f", fineAmt) : "₹0",  excessDays > 0 ? ACCENT : GREEN)
            );

            // ── Sync the persisted fine record before reading it back ────────
            // This ensures leave_fines is always current (e.g. if a leave was
            // approved since the last HOD action, or the record never existed).
            try {
                fineDAO.upsertFine(
                        student.getId().toHexString(),
                        ACADEMIC_YEAR,
                        student.getSemester(),
                        (int) totalDays,
                        student.getId().toHexString() // self-trigger from student view
                );
            } catch (Exception ex) {
                System.err.println("[StudentDashboard] Fine sync error: " + ex.getMessage());
            }

            tbl.getItems().clear();
            List<Document> records = fineDAO.findAllForStudent(student.getId().toHexString());
            if (records.isEmpty()) {
                tbl.setPlaceholder(new Label("✅  No fines recorded. You’re within the free limit."));
            } else {
                for (Document d : records) {
                    double fine = d.getDouble("fineAmount") != null ? d.getDouble("fineAmount") : 0.0;
                    double paid = d.getDouble("paidAmount") != null ? d.getDouble("paidAmount") : 0.0;
                    tbl.getItems().add(new FineRow(
                            String.valueOf(d.getInteger("semester", 0)),
                            d.getString("academicYear"),
                            "₹" + String.format("%.0f", fine),
                            "₹" + String.format("%.0f", paid),
                            "₹" + String.format("%.0f", fine - paid),
                            d.getString("status")));
                }
            }

            if (excessDays > 0) {
                fineWarn.setText("⚠  You have " + excessDays + " excess leave day(s) this semester. " +
                        "Fine of ₹" + String.format("%.0f", fineAmt) +
                        " is applicable. Contact the accounts office to pay.");
                fineWarn.setVisible(true);
                fineWarn.setManaged(true);
            } else {
                fineWarn.setVisible(false);
                fineWarn.setManaged(false);
            }

            lastRefreshed.setText("Last updated: " + java.time.LocalTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
        };

        refresh.run(); // initial load

        contentArea.getChildren().addAll(
                summary,
                heading("Payment Records"),
                tbl,
                fineWarn,
                lastRefreshed
        );

        // ── Auto-refresh every 30 seconds ───────────────────────────
        fineRefreshTimer = new Timeline(new KeyFrame(Duration.seconds(30), ev -> {
            if (!"FINE_STATUS".equals(currentView)) { stopFineTimer(); return; }
            refresh.run();
        }));
        fineRefreshTimer.setCycleCount(Timeline.INDEFINITE);
        fineRefreshTimer.play();
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PROFILE
    // ══════════════════════════════════════════════════════════════════════════

    private void showProfile() {
        currentView = "PROFILE";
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
        if (student.getProfilePicture() != null && !student.getProfilePicture().trim().isEmpty()) {
            try {
                byte[] imgBytes = java.util.Base64.getDecoder().decode(student.getProfilePicture());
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
                av.setFill(Color.web(BLUE));
                Text ini = new Text(student.getName() != null && !student.getName().isEmpty()
                        ? String.valueOf(student.getName().charAt(0)).toUpperCase() : "S");
                ini.setFont(Font.font("Segoe UI", FontWeight.BOLD, 30));
                ini.setFill(Color.WHITE);
                avatarNode = new javafx.scene.layout.StackPane(av, ini);
            }
        } else {
            javafx.scene.shape.Circle av = new javafx.scene.shape.Circle(38);
            av.setFill(Color.web(BLUE));
            Text ini = new Text(student.getName() != null && !student.getName().isEmpty()
                    ? String.valueOf(student.getName().charAt(0)).toUpperCase() : "S");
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
                    new com.alm.dao.UserDAO().updateProfilePicture(student.getId().toHexString(), encoded);
                    student.setProfilePicture(encoded);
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
        if (student.getProfilePicture() != null && !student.getProfilePicture().trim().isEmpty()) {
            Button deleteBtn = new Button("🗑️ Remove Photo");
            deleteBtn.setStyle("-fx-background-color: #ef4444; -fx-text-fill: white; -fx-cursor: hand; -fx-background-radius: 6;");
            deleteBtn.setOnAction(ev -> {
                new com.alm.dao.UserDAO().updateProfilePicture(student.getId().toHexString(), "");
                student.setProfilePicture("");
                showProfile(); // refresh page
                new Alert(Alert.AlertType.INFORMATION, "Profile picture removed!\nRe-login to update the sidebar avatar.").show();
            });
            avatarBox.getChildren().add(deleteBtn);
        }
        avatarBox.setAlignment(Pos.CENTER);
        Label nameLabel = new Label(student.getName() != null ? student.getName() : "—");
        nameLabel.setFont(Font.font("Segoe UI", FontWeight.BOLD, 20));
        nameLabel.setTextFill(Color.web(TXT));
        Label roleLabel = new Label("Student · " + student.getSection() + " · Sem " + student.getSemester());
        roleLabel.setFont(Font.font("Segoe UI", 13));
        roleLabel.setTextFill(Color.web(MUTED));
        card.add(new HBox(16, avatarBox, new VBox(4, nameLabel, roleLabel)) {{
            setAlignment(Pos.CENTER_LEFT); }}, 0, 0, 2, 1);

        String[][] fields = {
            {"Reg Number",   student.getRegisterNumber() != null ? student.getRegisterNumber() : "—"},
            {"Username",     student.getUsername()       != null ? student.getUsername()       : "—"},
            {"Email",        student.getEmail()          != null ? student.getEmail()          : "—"},
            {"Department",   student.getDepartmentId()   != null ? student.getDepartmentId()   : "—"},
            {"Batch",        student.getBatch()          != null ? student.getBatch()           : "—"},
            {"Phone",        student.getPhone()          != null ? student.getPhone()           : "—"},
            {"Status",       student.isActive() ? "Active ✅" : "Inactive"}
        };
        int row = 1;
        for (String[] f : fields) {
            Label k = fl(f[0]); k.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
            Label v = new Label(f[1]); v.setFont(Font.font("Segoe UI", 14));
            v.setTextFill(Color.web(TXT));
            card.addRow(row++, k, v);
        }
        contentArea.getChildren().add(card);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // CHANGE PASSWORD
    // ══════════════════════════════════════════════════════════════════════════

    private void showChangePassword() {
        currentView = "CHANGE_PASSWORD";
        contentArea.getChildren().clear();
        contentArea.getChildren().add(heading("Change Password"));

        GridPane form = formGrid();
        form.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:12;" +
                      "-fx-border-color:" + BORDER + ";-fx-border-radius:12;-fx-padding:24;");
        form.setMaxWidth(560);

        PasswordField curPwd = pwdField("Current password");
        PasswordField newPwd = pwdField("New password (min 8 chars)");
        PasswordField cfmPwd = pwdField("Confirm new password");

        Label statusLbl = new Label();
        statusLbl.setFont(Font.font("Segoe UI", 13));
        statusLbl.setWrapText(true);

        Button saveBtn = accentBtn("🔒 Update Password");
        saveBtn.setOnAction(e -> {
            if (curPwd.getText().isEmpty() || newPwd.getText().isEmpty() || cfmPwd.getText().isEmpty()) {
                statusLbl.setText("⚠  All fields are required."); statusLbl.setTextFill(Color.web(AMBER)); return; }
            if (newPwd.getText().length() < 8) {
                statusLbl.setText("⚠  New password must be at least 8 characters."); statusLbl.setTextFill(Color.web(AMBER)); return; }
            if (!newPwd.getText().equals(cfmPwd.getText())) {
                statusLbl.setText("⚠  Passwords do not match."); statusLbl.setTextFill(Color.web(AMBER)); return; }
            if (AuthController.changePassword(curPwd.getText(), newPwd.getText())) {
                statusLbl.setText("✅  Password updated successfully!"); statusLbl.setTextFill(Color.web(GREEN));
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

    private void logout() { poller.stop(); AuthController.logout(); new LoginScreen().show(stage); }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static String deriveAcademicYear() {
        int year = LocalDate.now().getYear();
        int month = LocalDate.now().getMonthValue();
        // Academic year starts in June; if before June, we're in prev year's batch
        int start = month >= 6 ? year : year - 1;
        return start + "-" + String.format("%02d", (start + 1) % 100);
    }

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
                   ";-fx-border-radius:8;-fx-font-size:13;");
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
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
                   "-fx-font-weight:bold;-fx-padding:9 18;-fx-background-radius:8;-fx-cursor:hand;");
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

    private VBox fieldBox(String label, javafx.scene.Node ctrl) {
        Label l = new Label(label); l.setTextFill(Color.web(MUTED));
        l.setFont(Font.font("Segoe UI", 11));
        return new VBox(4, l, ctrl);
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
        Label l = new Label(text); l.setTextFill(Color.web(MUTED)); return l;
    }

    private PasswordField pwdField(String prompt) {
        PasswordField pf = new PasswordField();
        pf.setPromptText(prompt);
        pf.setStyle("-fx-background-color:" + INPUT + ";-fx-text-fill:" + TXT +
                    ";-fx-background-radius:8;-fx-border-color:" + BORDER +
                    ";-fx-border-radius:8;-fx-padding:9 12;");
        return pf;
    }

    private void alert(String msg) {
        new Alert(Alert.AlertType.INFORMATION, msg, ButtonType.OK).showAndWait();
    }

    // ── Row POJOs ─────────────────────────────────────────────────────────────

    public static class ClassRow {
        private final String period, time, subject, faculty;
        public ClassRow(String p, String t, String s, String f) { period=p; time=t; subject=s; faculty=f; }
        public String getPeriod()  { return period; }
        public String getTime()    { return time; }
        public String getSubject() { return subject; }
        public String getFaculty() { return faculty; }
    }

    public static class NotifRow {
        private final String time, type, message;
        public NotifRow(String t, String ty, String m) { time=t; type=ty; message=m; }
        public String getTime()    { return time; }
        public String getType()    { return type; }
        public String getMessage() { return message; }
    }



    public static class LeaveRow {
        private final String leaveType, fromDate, toDate, days, periods, reason, status, remarks;
        public LeaveRow(String lt, String f, String t, String d, String p, String r, String s, String rm) {
            leaveType=lt; fromDate=f; toDate=t; days=d; periods=p; reason=r; status=s; remarks=rm; }
        public String getLeaveType() { return leaveType; }
        public String getFromDate()  { return fromDate; }
        public String getToDate()    { return toDate; }
        public String getDays()      { return days; }
        public String getPeriods()   { return periods; }
        public String getReason()    { return reason; }
        public String getStatus()    { return status; }
        public String getRemarks()   { return remarks; }
    }

    public static class FineRow {
        private final String semester, year, fineAmt, paidAmt, remaining, status;
        public FineRow(String s, String y, String f, String p, String r, String st) {
            semester=s; year=y; fineAmt=f; paidAmt=p; remaining=r; status=st; }
        public String getSemester()  { return semester; }
        public String getYear()      { return year; }
        public String getFineAmt()   { return fineAmt; }
        public String getPaidAmt()   { return paidAmt; }
        public String getRemaining() { return remaining; }
        public String getStatus()    { return status; }
    }
}
