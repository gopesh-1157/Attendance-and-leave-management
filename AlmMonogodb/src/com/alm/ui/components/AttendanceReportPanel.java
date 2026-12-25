package com.alm.ui.components;

import com.alm.dao.AttendanceDAO;
import com.alm.ui.UITheme;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.FileWriter;
import java.io.PrintWriter;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/**
 * Shared Attendance Report panel used by all role dashboards.
 *
 * Usage:
 *   VBox panel = new AttendanceReportPanel(attDAO, role, scopeId, stage).build();
 *
 * Role-specific behaviour:
 *  STUDENT  - scopeId = studentId;  shows own subject-wise summary + export
 *  FACULTY  - scopeId = subjectId;  shows class-level roster for a subject
 *  HOD      - scopeId = deptId;     subject selector + dept summary
 *  PRINCIPAL- scopeId = null;       all-dept defaulters view
 *  ADMIN    - scopeId = null;       same as PRINCIPAL (full view)
 */
public class AttendanceReportPanel {

    // ── Palette (light theme) ─────────────────────────────────────────────────
    private static final String CARD     = UITheme.SURFACE;
    private static final String BORDER   = UITheme.BORDER;
    private static final String BG       = UITheme.BG;
    private static final String TXT      = UITheme.TEXT;
    private static final String MUTED    = UITheme.MUTED;
    private static final String ACCENT   = UITheme.ACCENT;
    private static final String GREEN    = UITheme.GREEN;
    private static final String RED      = UITheme.RED;
    private static final String AMBER    = UITheme.AMBER;

    private final AttendanceDAO dao;
    private final String        role;     // STUDENT / FACULTY / HOD / PRINCIPAL / ADMIN
    private final String        scopeId;  // meaning depends on role
    private final Stage         stage;

    public AttendanceReportPanel(AttendanceDAO dao, String role, String scopeId, Stage stage) {
        this.dao     = dao;
        this.role    = role;
        this.scopeId = scopeId;
        this.stage   = stage;
    }

    // ── Entry Point ───────────────────────────────────────────────────────────

    public VBox build() {
        VBox root = new VBox(18);
        root.setPadding(new Insets(10, 0, 20, 0));

        root.getChildren().add(heading("📊 Attendance Report"));

        switch (role.toUpperCase()) {
            case "STUDENT":   buildStudentReport(root);    break;
            case "FACULTY":   buildFacultyReport(root);    break;
            case "HOD":
            case "PRINCIPAL":
            case "ADMIN":     buildAggregateReport(root);  break;
            default:          buildAggregateReport(root);
        }
        return root;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // STUDENT — own subject-wise summary
    // ══════════════════════════════════════════════════════════════════════════

    private void buildStudentReport(VBox root) {
        String studentId = scopeId;

        // ── Overall stats ──────────────────────────────────────────────────────
        int    totalConducted = 0;
        int    totalAttended  = 0;
        double overallPct     = 0.0;
        Map<String, Double> pctMap = new LinkedHashMap<>();

        try {
            pctMap = dao.getAttendancePercent(studentId);
            for (Map.Entry<String, Double> e : pctMap.entrySet()) {
                long held = dao.countClassesHeld(e.getKey());
                totalConducted += held;
                totalAttended  += (int) Math.round(e.getValue() / 100.0 * held);
            }
            overallPct = totalConducted > 0
                         ? (double) totalAttended / totalConducted * 100.0 : 0.0;
        } catch (Exception ignored) {}

        HBox statRow = new HBox(16);
        statRow.getChildren().addAll(
            statCard("Total Periods", String.valueOf(totalConducted), ACCENT),
            statCard("Attended",      String.valueOf(totalAttended),  GREEN),
            statCard("Overall %",     String.format("%.1f%%", overallPct),
                     overallPct >= 75 ? GREEN : RED)
        );
        root.getChildren().add(statRow);

        // ── Subject-wise table ─────────────────────────────────────────────────
        root.getChildren().add(subHeading("Subject-wise Breakdown"));
        TableView<ReportRow> tbl = table();
        tbl.setPrefHeight(230);
        TableColumn<ReportRow, String> statusCol = col("Status", "status", 110);
        statusCol.setCellFactory(tc -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || v == null) { setText(null); return; }
                setText(v);
                String c = v.contains("OK") ? GREEN : v.contains("Low") ? AMBER : RED;
                setStyle("-fx-text-fill:" + c + ";-fx-font-weight:bold;-fx-alignment:CENTER;");
            }
        });
        tbl.getColumns().addAll(
            col("Subject",      "subject",    220),
            col("Periods Held", "total",      110),
            col("Attended",     "present",    110),
            col("Percentage",   "percentage", 110),
            statusCol
        );

        final Map<String, Double> finalPctMap = pctMap;
        finalPctMap.forEach((subj, pct) -> {
            long   held   = dao.countClassesHeld(subj);
            int    att    = (int) Math.round(pct / 100.0 * held);
            String status = pct >= 75 ? "✔ OK" : pct >= 65 ? "⚠ Low" : "✘ Detained";
            tbl.getItems().add(new ReportRow(subj, String.valueOf(held),
                String.valueOf(att), String.format("%.1f%%", pct), status));
        });
        if (tbl.getItems().isEmpty())
            tbl.setPlaceholder(new Label("No attendance records found yet."));

        root.getChildren().add(tbl);

        // ── Export button ──────────────────────────────────────────────────────
        Button exportBtn = exportBtn("Export My Report as CSV");
        exportBtn.setOnAction(e -> exportToCSV(stage, tbl.getItems(),
            new String[]{"Subject","Periods Held","Attended","Percentage","Status"},
            new String[]{"subject","total","present","percentage","status"}));
        root.getChildren().add(exportBtn);
    }

    // ══════════════════════════════════════════════════════════════════════════
    // FACULTY — class roster for their subject over a month
    // ══════════════════════════════════════════════════════════════════════════

    private void buildFacultyReport(VBox root) {
        // Subject selector
        HBox selRow = new HBox(12);
        selRow.setAlignment(Pos.CENTER_LEFT);

        TextField subjectField = new TextField(scopeId != null ? scopeId : "");
        subjectField.setPromptText("Enter subject code / name");
        subjectField.setPrefWidth(220);
        styleField(subjectField);

        DatePicker monthPicker = new DatePicker(LocalDate.now());
        monthPicker.setPromptText("Pick any date in the month");
        styleControl(monthPicker);

        Button loadBtn = primaryBtn("Load Report");
        selRow.getChildren().addAll(
            fieldBox("Subject", subjectField),
            fieldBox("Month",   monthPicker),
            loadBtn
        );
        root.getChildren().add(selRow);

        // Summary cards (filled on load)
        HBox statRow = new HBox(16);
        root.getChildren().add(statRow);

        // Roster table
        root.getChildren().add(subHeading("Student-wise Attendance Roster"));
        TableView<ReportRow> tbl = table();
        tbl.setPrefHeight(320);
        tbl.getColumns().addAll(
            col("Student ID",   "subject",    160),
            col("Periods Held", "total",      120),
            col("Attended",     "present",    110),
            col("Percentage",   "percentage", 110),
            col("Status",       "status",     110)
        );
        tbl.setPlaceholder(new Label("Select a subject and month, then click Load Report."));

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + MUTED + ";-fx-font-size:12;");

        loadBtn.setOnAction(e -> {
            tbl.getItems().clear();
            statRow.getChildren().clear();
            String subj = subjectField.getText().trim();
            if (subj.isEmpty()) { statusLbl.setText("⚠  Enter a subject name."); return; }
            LocalDate picked = monthPicker.getValue();
            String ym = picked != null
                        ? picked.getYear() + "-" + String.format("%02d", picked.getMonthValue())
                        : YearMonth.now().toString();

            try {
                List<org.bson.Document> roster = dao.findMonthlyRoster(subj, ym);
                if (roster.isEmpty()) {
                    tbl.setPlaceholder(new Label("No records for " + subj + " in " + ym));
                    return;
                }

                // Group by studentId
                Map<String, List<org.bson.Document>> byStudent = new LinkedHashMap<>();
                for (org.bson.Document d : roster) {
                    byStudent.computeIfAbsent(d.getString("studentId"), k -> new ArrayList<>()).add(d);
                }

                int totalPresent = 0;
                long classesHeld = dao.countClassesHeld(subj);
                for (Map.Entry<String, List<org.bson.Document>> en : byStudent.entrySet()) {
                    long   held     = dao.countClassesHeld(subj);
                    long   present  = en.getValue().stream().filter(d -> {
                        String st = d.getString("status");
                        return "PRESENT".equals(st) || "OD".equals(st);
                    }).count();
                    double pct      = held > 0 ? present * 100.0 / held : 0;
                    String status   = pct >= 75 ? "✔ OK" : pct >= 65 ? "⚠ Low" : "✘ Detained";
                    tbl.getItems().add(new ReportRow(
                        en.getKey(),
                        String.valueOf(held),
                        String.valueOf(present),
                        String.format("%.1f%%", pct),
                        status
                    ));
                    totalPresent += present;
                }

                double classAvg = byStudent.isEmpty() ? 0
                        : totalPresent * 100.0 / (byStudent.size() * Math.max(classesHeld, 1));
                long detained  = tbl.getItems().stream()
                        .filter(r -> r.getStatus().contains("Detained")).count();

                statRow.getChildren().addAll(
                    statCard("Students",     String.valueOf(byStudent.size()),   ACCENT),
                    statCard("Classes Held", String.valueOf(classesHeld),        MUTED),
                    statCard("Class Avg %",  String.format("%.1f%%", classAvg),
                             classAvg >= 75 ? GREEN : RED),
                    statCard("Detained",     String.valueOf(detained),            detained > 0 ? RED : GREEN)
                );
                statusLbl.setText("");
            } catch (Exception ex) {
                statusLbl.setText("❌  " + ex.getMessage());
            }
        });

        Button exportBtn = exportBtn("Export Roster as CSV");
        exportBtn.setOnAction(e -> exportToCSV(stage, tbl.getItems(),
            new String[]{"Student ID","Periods Held","Attended","Percentage","Status"},
            new String[]{"subject","total","present","percentage","status"}));

        root.getChildren().addAll(tbl, new HBox(10, exportBtn, statusLbl));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HOD / PRINCIPAL / ADMIN — subject defaulters + CSV export
    // ══════════════════════════════════════════════════════════════════════════

    private void buildAggregateReport(VBox root) {
        Label infoLbl = new Label("Select a subject to view defaulters (attendance < 75%) across the institution.");
        infoLbl.setStyle("-fx-text-fill:" + MUTED + ";-fx-font-size:13;");
        infoLbl.setWrapText(true);
        root.getChildren().add(infoLbl);

        HBox selRow = new HBox(12);
        selRow.setAlignment(Pos.CENTER_LEFT);

        TextField subjectField = new TextField();
        subjectField.setPromptText("Subject code, e.g. CS8391");
        subjectField.setPrefWidth(220);
        styleField(subjectField);

        ComboBox<String> thresholdBox = new ComboBox<>();
        thresholdBox.getItems().addAll("< 75% (Warning)", "< 65% (Detained)");
        thresholdBox.setValue("< 75% (Warning)");
        thresholdBox.setStyle("-fx-background-color:#f1f5f9;-fx-text-fill:" + TXT +
                              ";-fx-background-radius:8;-fx-border-color:" + BORDER + ";-fx-border-radius:8;");

        Button loadBtn = primaryBtn("Load Defaulters");
        selRow.getChildren().addAll(
            fieldBox("Subject",   subjectField),
            fieldBox("Threshold", thresholdBox),
            loadBtn
        );
        root.getChildren().add(selRow);

        // Summary row
        HBox statRow = new HBox(16);
        root.getChildren().add(statRow);

        root.getChildren().add(subHeading("Defaulters List"));
        TableView<ReportRow> tbl = table();
        tbl.setPrefHeight(340);
        TableColumn<ReportRow, String> statusCol = col("Risk Level", "status", 130);
        statusCol.setCellFactory(tc -> new TableCell<>() {
            @Override protected void updateItem(String v, boolean empty) {
                super.updateItem(v, empty);
                if (empty || v == null) { setText(null); return; }
                setText(v);
                String c = v.contains("DETAINED") ? RED : AMBER;
                setStyle("-fx-text-fill:" + c + ";-fx-font-weight:bold;");
            }
        });
        tbl.getColumns().addAll(
            col("Student ID",   "subject",    180),
            col("Attendance %", "percentage", 120),
            statusCol
        );
        tbl.setPlaceholder(new Label("Enter a subject and click Load Defaulters."));

        Label statusLbl = new Label();
        statusLbl.setStyle("-fx-text-fill:" + MUTED + ";-fx-font-size:12;");

        loadBtn.setOnAction(e -> {
            tbl.getItems().clear();
            statRow.getChildren().clear();
            String subj      = subjectField.getText().trim();
            if (subj.isEmpty()) { statusLbl.setText("⚠  Enter subject code."); return; }
            double threshold = thresholdBox.getValue().contains("65")
                               ? AttendanceDAO.THRESHOLD_DETAINED
                               : AttendanceDAO.THRESHOLD_WARNING;
            try {
                Map<String, Double> lowMap = dao.getLowAttendanceStudents(subj, threshold);
                if (lowMap.isEmpty()) {
                    tbl.setPlaceholder(new Label("✅  No students below " +
                            (int) threshold + "% for " + subj));
                    statusLbl.setText("");
                    return;
                }

                long detainedCount = 0;
                for (Map.Entry<String, Double> en : lowMap.entrySet()) {
                    String risk     = en.getValue() < AttendanceDAO.THRESHOLD_DETAINED
                                      ? "🔴 DETAINED RISK" : "🟡 WARNING";
                    if (risk.contains("DETAINED")) detainedCount++;
                    tbl.getItems().add(new ReportRow(
                        en.getKey(), "-", "-",
                        String.format("%.1f%%", en.getValue()),
                        risk
                    ));
                }

                long finalDetained = detainedCount;
                statRow.getChildren().addAll(
                    statCard("Defaulters",      String.valueOf(lowMap.size()), AMBER),
                    statCard("Detained Risk",   String.valueOf(finalDetained), finalDetained > 0 ? RED : GREEN),
                    statCard("Warning",         String.valueOf(lowMap.size() - finalDetained), AMBER)
                );
                statusLbl.setText(lowMap.size() + " student(s) below " + (int) threshold + "% in " + subj);
            } catch (Exception ex) {
                statusLbl.setText("❌  " + ex.getMessage());
            }
        });

        Button exportBtn = exportBtn("Export Defaulters as CSV");
        exportBtn.setOnAction(e -> exportToCSV(stage, tbl.getItems(),
            new String[]{"Student ID","Attendance %","Risk Level"},
            new String[]{"subject","percentage","status"}));

        root.getChildren().addAll(tbl, new HBox(10, exportBtn, statusLbl));
    }

    // ══════════════════════════════════════════════════════════════════════════
    // CSV Export
    // ══════════════════════════════════════════════════════════════════════════

    private void exportToCSV(Stage owner, List<ReportRow> rows,
                              String[] headers, String[] fields) {
        if (rows.isEmpty()) {
            new Alert(Alert.AlertType.WARNING, "No data to export.", ButtonType.OK).showAndWait();
            return;
        }
        FileChooser fc = new FileChooser();
        fc.setTitle("Save Attendance Report");
        fc.setInitialFileName("attendance_report_" + LocalDate.now() + ".csv");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV Files", "*.csv"));
        java.io.File file = fc.showSaveDialog(owner);
        if (file == null) return;

        try (PrintWriter pw = new PrintWriter(new FileWriter(file))) {
            pw.println(String.join(",", headers));
            for (ReportRow r : rows) {
                List<String> vals = new ArrayList<>();
                for (String f : fields) {
                    switch (f) {
                        case "subject":    vals.add(q(r.getSubject()));    break;
                        case "total":      vals.add(q(r.getTotal()));      break;
                        case "present":    vals.add(q(r.getPresent()));    break;
                        case "percentage": vals.add(q(r.getPercentage())); break;
                        case "status":     vals.add(q(r.getStatus()));     break;
                        default:           vals.add("");
                    }
                }
                pw.println(String.join(",", vals));
            }
            new Alert(Alert.AlertType.INFORMATION,
                "Report saved to:\n" + file.getAbsolutePath(), ButtonType.OK).showAndWait();
        } catch (Exception ex) {
            new Alert(Alert.AlertType.ERROR, "Export failed: " + ex.getMessage(), ButtonType.OK).showAndWait();
        }
    }

    private String q(String s) { return "\"" + (s != null ? s.replace("\"","\"\"") : "") + "\""; }

    // ══════════════════════════════════════════════════════════════════════════
    // UI Helpers
    // ══════════════════════════════════════════════════════════════════════════

    private Label heading(String t) {
        Label l = new Label(t);
        l.setFont(Font.font("Segoe UI", FontWeight.BOLD, 20));
        l.setTextFill(Color.web(TXT));
        return l;
    }

    private Label subHeading(String t) {
        Label l = new Label(t);
        l.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 15));
        l.setTextFill(Color.web(MUTED));
        VBox.setMargin(l, new Insets(8, 0, 2, 0));
        return l;
    }

    private <T> TableView<T> table() {
        TableView<T> t = new TableView<>();
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
        t.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:" + BORDER +
                   ";-fx-border-radius:10;-fx-background-radius:10;-fx-font-size:13;");
        return t;
    }

    private <R, T> TableColumn<R, T> col(String header, String prop, double w) {
        TableColumn<R, T> c = new TableColumn<>(header);
        c.setCellValueFactory(new PropertyValueFactory<>(prop));
        c.setPrefWidth(w);
        return c;
    }

    private VBox statCard(String label, String value, String color) {
        Label lbl = new Label(label);
        lbl.setFont(Font.font("Segoe UI", 11));
        lbl.setTextFill(Color.web(MUTED));

        Label val = new Label(value);
        val.setFont(Font.font("Segoe UI", FontWeight.BOLD, 22));
        val.setTextFill(Color.web(color));

        VBox card = new VBox(4, lbl, val);
        card.setPadding(new Insets(14, 20, 14, 20));
        card.setStyle("-fx-background-color:" + CARD + ";-fx-border-color:" + BORDER +
                      ";-fx-border-radius:12;-fx-background-radius:12;");
        return card;
    }

    private Button primaryBtn(String t) {
        Button b = new Button(t);
        b.setStyle("-fx-background-color:" + ACCENT + ";-fx-text-fill:white;" +
                   "-fx-font-weight:bold;-fx-padding:10 20;-fx-background-radius:8;-fx-cursor:hand;");
        return b;
    }

    private Button exportBtn(String t) {
        Button b = new Button("📥 " + t);
        b.setStyle("-fx-background-color:#f1f5f9;-fx-text-fill:" + TXT + ";" +
                   "-fx-font-weight:600;-fx-padding:9 18;-fx-background-radius:8;" +
                   "-fx-border-color:" + BORDER + ";-fx-border-radius:8;-fx-cursor:hand;");
        return b;
    }

    private void styleField(TextField tf) {
        tf.setStyle("-fx-background-color:#f1f5f9;-fx-text-fill:" + TXT +
                    ";-fx-background-radius:8;-fx-border-color:" + BORDER +
                    ";-fx-border-radius:8;-fx-padding:8 12;");
    }

    private void styleControl(Control c) {
        c.setStyle("-fx-background-color:#f1f5f9;-fx-text-fill:" + TXT +
                   ";-fx-background-radius:8;-fx-border-color:" + BORDER +
                   ";-fx-border-radius:8;-fx-padding:6 12;");
    }

    private VBox fieldBox(String label, Control ctrl) {
        Label l = new Label(label);
        l.setFont(Font.font("Segoe UI", 11));
        l.setTextFill(Color.web(MUTED));
        return new VBox(4, l, ctrl);
    }

    // ── Row POJO ──────────────────────────────────────────────────────────────

    public static class ReportRow {
        private final String subject, total, present, percentage, status;
        public ReportRow(String sub, String tot, String pre, String pct, String st) {
            subject=sub; total=tot; present=pre; percentage=pct; status=st;
        }
        public String getSubject()    { return subject; }
        public String getTotal()      { return total; }
        public String getPresent()    { return present; }
        public String getPercentage() { return percentage; }
        public String getStatus()     { return status; }
    }
}
