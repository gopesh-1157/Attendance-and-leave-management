package com.alm.ui.components;

import com.alm.ui.UITheme;
import javafx.animation.ScaleTransition;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Polygon;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;

/**
 * StatCard — a rich, clickable summary card for all ALM dashboards.
 *
 * Each card shows:
 *   • A coloured accent bar on the left edge
 *   • An emoji icon (top-right)
 *   • A bold value (large)
 *   • A label underneath
 *   • An optional subtitle / detail line (smaller, muted)
 *   • An optional trend indicator  (▲ up / ▼ down / — flat)
 *   • A tooltip with extended detail text
 *   • A click handler that navigates to a related screen
 *
 * ── Usage ─────────────────────────────────────────────────────────────────────
 *
 *  // Minimal — same API as the old StatCard
 *  VBox card = new StatCard("Pending Requests", "12", "#f7c59f").build();
 *
 *  // Full — clickable with subtitle, trend, tooltip
 *  VBox card = new StatCard("Overall Attendance", "84.2%", "#4ecca3")
 *      .icon("📅")
 *      .subtitle("3 subjects below 75%")
 *      .trend(StatCard.Trend.DOWN, "↓ from 87% last month")
 *      .tooltip("Click to view subject-wise attendance breakdown")
 *      .onClick(this::showAttendance)
 *      .build();
 *
 * ── Preset factory methods ─────────────────────────────────────────────────────
 *  Use the static factory methods for the standard ALM cards:
 *
 *  StatCard.attendance(pct, belowCount, onClick)
 *  StatCard.leaveRequests(pending, onClick)
 *  StatCard.notifications(unread, onClick)
 *  StatCard.fineOutstanding(amount, onClick)
 *  StatCard.reopenedMarks(count, onClick)
 *  StatCard.todayClasses(count, onClick)
 *  StatCard.leaveBalance(type, used, total, onClick)
 *  StatCard.marksAverage(avg, max, onClick)
 *  StatCard.marksHighest(val, onClick)
 *  StatCard.marksLowest(val, onClick)
 *  StatCard.marksPassPct(pct, onClick)
 *  StatCard.deptAvgAttendance(pct, onClick)
 *  StatCard.studentsAtRisk(count, onClick)
 *  StatCard.pendingFines(count, onClick)
 *  StatCard.hodLeaveQueue(count, onClick)
 *  StatCard.totalStudents(count, onClick)
 *  StatCard.totalFaculty(count, onClick)
 *  StatCard.semGpa(gpa, sem, onClick)
 *  StatCard.cgpa(cgpa, onClick)
 */
public class StatCard {

    public enum Trend { UP, DOWN, FLAT, NONE }

    // ── Modern Light Palette ────────────────────────────────────────────────────────────
    private static final String CARD   = UITheme.SURFACE;
    private static final String CARD_H = UITheme.BG;
    private static final String BORDER = UITheme.BORDER;
    private static final String TXT    = UITheme.TEXT;
    private static final String MUTED  = UITheme.MUTED;
    private static final int    W      = 190;
    private static final int    H      = 108;

    // ── Required ──────────────────────────────────────────────────────────────
    private final String label;
    private final String value;
    private final String accentColor;

    // ── Optional ──────────────────────────────────────────────────────────────
    private String   icon        = "";
    private String   subtitle    = "";
    private Trend    trend       = Trend.NONE;
    private String   trendLabel  = "";
    private String   tooltipText = "";
    private Runnable onClick     = null;

    // ── Constructor ───────────────────────────────────────────────────────────

    public StatCard(String label, String value, String accentColor) {
        this.label       = label;
        this.value       = value;
        this.accentColor = accentColor;
    }

    // ── Builder setters ───────────────────────────────────────────────────────

    public StatCard icon(String emoji)              { this.icon = emoji;              return this; }
    public StatCard subtitle(String text)           { this.subtitle = text;           return this; }
    public StatCard trend(Trend t, String label)    { this.trend = t; this.trendLabel = label; return this; }
    public StatCard tooltip(String text)            { this.tooltipText = text;        return this; }
    public StatCard onClick(Runnable handler)       { this.onClick = handler;         return this; }

    // ── Build ─────────────────────────────────────────────────────────────────

    /**
     * Builds and returns the stat card as a VBox ready to add to any layout.
     */
    public VBox build() {
        VBox card = new VBox(6);
        card.setPrefSize(W, H);
        card.setMinSize(W, H);
        card.setMaxSize(W + 40, H + 30);
        card.setPadding(new Insets(14, 14, 12, 18));
        card.setStyle(cardStyle(CARD));
        card.setCursor(onClick != null ? Cursor.HAND : Cursor.DEFAULT);

        // ── Left accent bar ───────────────────────────────────────────────────
        Region accentBar = new Region();
        accentBar.setPrefWidth(4);
        accentBar.setMinWidth(4);
        accentBar.setMaxWidth(4);
        accentBar.setStyle("-fx-background-color:" + accentColor +
                           ";-fx-background-radius:2 0 0 2;");

        // ── Icon (top-right) ──────────────────────────────────────────────────
        Label iconLbl = new Label(icon.isEmpty() ? "" : icon);
        iconLbl.setStyle("-fx-font-size:18px;");

        HBox topRow = new HBox();
        topRow.setAlignment(Pos.TOP_RIGHT);
        topRow.getChildren().add(iconLbl);

        // ── Value ──────────────────────────────────────────────────────────────
        Label valueLbl = new Label(value);
        valueLbl.setFont(Font.font("Segoe UI", FontWeight.BOLD, 24));
        valueLbl.setTextFill(Color.web(accentColor));
        valueLbl.setWrapText(false);

        // ── Label ──────────────────────────────────────────────────────────────
        Label nameLbl = new Label(label);
        nameLbl.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
        nameLbl.setTextFill(Color.web(MUTED));
        nameLbl.setWrapText(true);

        card.getChildren().addAll(topRow, valueLbl, nameLbl);

        // ── Subtitle ──────────────────────────────────────────────────────────
        if (subtitle != null && !subtitle.isBlank()) {
            Label subLbl = new Label(subtitle);
            subLbl.setFont(Font.font("Segoe UI", 11));
            subLbl.setTextFill(Color.web(MUTED));
            subLbl.setWrapText(true);
            subLbl.setOpacity(0.85);
            card.getChildren().add(subLbl);
        }

        // ── Trend indicator ───────────────────────────────────────────────────
        if (trend != Trend.NONE) {
            HBox trendRow = new HBox(4);
            trendRow.setAlignment(Pos.CENTER_LEFT);

            String trendColor;
            String trendSymbol;
            switch (trend) {
                case UP:   trendColor = "#4ecca3"; trendSymbol = "▲"; break;
                case DOWN: trendColor = "#e94560"; trendSymbol = "▼"; break;
                default:   trendColor = "#c0c0cc"; trendSymbol = "—"; break;
            }

            Label trendIcon = new Label(trendSymbol);
            trendIcon.setStyle("-fx-font-size:10px;-fx-text-fill:" + trendColor + ";");

            Label trendTxt = new Label(trendLabel);
            trendTxt.setFont(Font.font("Segoe UI", 10));
            trendTxt.setTextFill(Color.web(trendColor));
            trendTxt.setOpacity(0.9);

            trendRow.getChildren().addAll(trendIcon, trendTxt);
            card.getChildren().add(trendRow);
        }

        // ── Click arrow indicator (shows when clickable) ──────────────────────
        HBox finalArrowRow = null;
        if (onClick != null) {
            Label arrow = new Label("→");
            arrow.setStyle("-fx-font-size:11px;-fx-text-fill:" + accentColor + ";-fx-opacity:0.6;");
            HBox arrowRow = new HBox(arrow);
            arrowRow.setAlignment(Pos.BOTTOM_RIGHT);
            VBox.setVgrow(arrowRow, Priority.ALWAYS);
            arrowRow.setOpacity(0);
            card.getChildren().add(arrowRow);
            finalArrowRow = arrowRow;
        }

        // ── Tooltip ───────────────────────────────────────────────────────────
        String tip = tooltipText.isBlank()
                ? (onClick != null ? "Click to view " + label.toLowerCase() : label)
                : tooltipText;
        Tooltip tt = new Tooltip(tip);
        tt.setStyle("-fx-background-color:#0f3460;-fx-text-fill:#f0f0f0;" +
                    "-fx-font-size:12px;-fx-background-radius:6;-fx-padding:8 12;");
        Tooltip.install(card, tt);

        // ── Wrap in HBox with accent bar ──────────────────────────────────────
        HBox wrapper = new HBox(0, accentBar, card);
        wrapper.setStyle("-fx-background-color:transparent;");
        VBox outer = new VBox(wrapper);
        outer.setStyle("-fx-background-color:" + CARD + ";-fx-background-radius:8;" +
                       "-fx-border-color:" + BORDER + ";-fx-border-radius:8;" +
                       "-fx-border-width:1;");
        outer.setEffect(new DropShadow(BlurType.THREE_PASS_BOX,
                Color.rgb(15, 23, 42, 0.08), 10, 0, 0, 2));

        // Forward mouse events from wrapper/outer to card
        if (onClick != null) {
            HBox arrowRow = finalArrowRow;
            outer.setCursor(Cursor.HAND);
            outer.setOnMouseEntered(e -> {
                card.setStyle(cardStyle(CARD_H));
                card.setEffect(shadow(accentColor));
                if (arrowRow != null) arrowRow.setOpacity(1);
                pulse(card);
            });
            outer.setOnMouseExited(e -> {
                card.setStyle(cardStyle(CARD));
                card.setEffect(null);
                if (arrowRow != null) arrowRow.setOpacity(0);
            });
            outer.setOnMouseClicked(e -> onClick.run());
        } else {
            outer.setOnMouseEntered(e -> card.setEffect(shadow(accentColor)));
            outer.setOnMouseExited(e  -> card.setEffect(null));
        }

        return outer;
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private String cardStyle(String bg) {
        return "-fx-background-color:" + bg + ";-fx-background-radius:0 8 8 0;";
    }

    private DropShadow shadow(String color) {
        try {
            return new DropShadow(BlurType.THREE_PASS_BOX,
                    Color.web(color, 0.5), 14, 0, 0, 4);
        } catch (Exception e) {
            return new DropShadow();
        }
    }

    private void pulse(VBox card) {
        ScaleTransition st = (ScaleTransition) card.getProperties().get("pulseTransition");
        if (st == null) {
            st = new ScaleTransition(Duration.millis(120), card);
            st.setToX(1.02);  st.setToY(1.02);
            st.setAutoReverse(true); 
            st.setCycleCount(2);
            st.setOnFinished(e -> {
                card.setScaleX(1.0);
                card.setScaleY(1.0);
            });
            card.getProperties().put("pulseTransition", st);
        }
        if (st.getStatus() != javafx.animation.Animation.Status.RUNNING) {
            card.setScaleX(1.0);
            card.setScaleY(1.0);
            st.playFromStart();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // PRESET FACTORY METHODS
    // Each method returns a fully configured StatCard for a specific ALM context.
    // Pass onClick=null for non-clickable variants.
    // ══════════════════════════════════════════════════════════════════════════

    // ── Student Dashboard ─────────────────────────────────────────────────────

    /**
     * Overall attendance percentage card.
     * Color shifts green → amber → red based on the value.
     *
     * @param pct        Attendance percentage (0–100).
     * @param belowCount Number of subjects below 75% (shown in subtitle).
     * @param onClick    Navigate to full attendance screen.
     */
    public static VBox attendance(double pct, int belowCount, Runnable onClick) {
        String color = pct >= 75 ? "#4ecca3" : pct >= 65 ? "#f7c59f" : "#e94560";
        String sub   = belowCount > 0
                ? belowCount + " subject" + (belowCount > 1 ? "s" : "") + " below 75%"
                : "All subjects above 75% ✅";
        Trend trend  = pct >= 75 ? Trend.UP : Trend.DOWN;
        return new StatCard("Overall Attendance", String.format("%.1f%%", pct), color)
                .icon("📅")
                .subtitle(sub)
                .trend(trend, pct >= 75 ? "Above minimum threshold" : "Below 75% minimum!")
                .tooltip("Click to view subject-wise breakdown and day-wise grid")
                .onClick(onClick)
                .build();
    }

    /**
     * Pending leave requests card.
     *
     * @param pending  Number of pending requests.
     * @param onClick  Navigate to leave history screen.
     */
    public static VBox leaveRequests(long pending, Runnable onClick) {
        String sub = pending == 0 ? "No pending requests" : "Awaiting approval";
        return new StatCard("Leave Requests", pending + " pending", "#a29bfe")
                .icon("🏖️")
                .subtitle(sub)
                .tooltip("Click to view all leave requests and apply new leave")
                .onClick(onClick)
                .build();
    }

    /**
     * Unread notifications card.
     */
    public static VBox notifications(long unread, Runnable onClick) {
        String sub = unread == 0 ? "All caught up ✅" : "New activity since last visit";
        return new StatCard("Notifications", unread + " unread", "#3b82f6")
                .icon("🔔")
                .subtitle(sub)
                .tooltip("Click to view all notifications")
                .onClick(onClick)
                .build();
    }

    /**
     * Outstanding fine card.
     */
    public static VBox fineOutstanding(double amount, Runnable onClick) {
        String color = amount > 0 ? "#e94560" : "#4ecca3";
        String val   = amount > 0 ? "₹" + String.format("%.0f", amount) : "None";
        String sub   = amount > 0 ? "Pay at accounts office" : "No fines this semester";
        return new StatCard("Fine Outstanding", val, color)
                .icon("💰")
                .subtitle(sub)
                .tooltip("Click to view fine details and payment history")
                .onClick(onClick)
                .build();
    }

    /**
     * Semester GPA card.
     */
    public static VBox semGpa(double gpa, int semester, Runnable onClick) {
        String color = gpa >= 8 ? "#4ecca3" : gpa >= 6 ? "#f7c59f" : "#e94560";
        String grade = gpa >= 9 ? "O" : gpa >= 8 ? "A+" : gpa >= 7 ? "A" :
                       gpa >= 6 ? "B+" : gpa >= 5 ? "B" : gpa > 0 ? "Arrear" : "—";
        return new StatCard("Sem " + semester + " GPA",
                gpa > 0 ? String.format("%.2f", gpa) : "—", color)
                .icon("🎓")
                .subtitle("Grade: " + grade)
                .tooltip("Click to view detailed marks and subject breakdown")
                .onClick(onClick)
                .build();
    }

    /**
     * CGPA card.
     */
    public static VBox cgpa(double cgpa, Runnable onClick) {
        String color = cgpa >= 8 ? "#4ecca3" : cgpa >= 6 ? "#f7c59f" : "#e94560";
        return new StatCard("CGPA", cgpa > 0 ? String.format("%.2f", cgpa) : "—", color)
                .icon("📊")
                .subtitle("Cumulative across all semesters")
                .tooltip("Click to view semester-wise GPA breakdown")
                .onClick(onClick)
                .build();
    }

    // ── Leave balance cards ────────────────────────────────────────────────────

    public static VBox leaveBalance(String type, int used, int total, Runnable onClick) {
        int remaining = total - used;
        String color  = remaining > 2 ? "#4ecca3" : remaining > 0 ? "#f7c59f" : "#e94560";
        String icon   = "SICK".equals(type) ? "🤒" : "OD".equals(type) ? "🏫" : "🏖️";
        return new StatCard(type.charAt(0) + type.substring(1).toLowerCase() + " Leave",
                remaining + " / " + total, color)
                .icon(icon)
                .subtitle(used + " day" + (used == 1 ? "" : "s") + " used")
                .tooltip("Click to apply " + type.toLowerCase() + " leave")
                .onClick(onClick)
                .build();
    }

    // ── Marks cards ──────────────────────────────────────────────────────────

    public static VBox marksAverage(double avg, double maxMarks, Runnable onClick) {
        double pct   = maxMarks > 0 ? avg / maxMarks * 100 : 0;
        String color = pct >= 75 ? "#4ecca3" : pct >= 50 ? "#f7c59f" : "#e94560";
        return new StatCard("Average", String.format("%.1f", avg), color)
                .icon("📈")
                .subtitle(String.format("%.0f%% of max %.0f", pct, maxMarks))
                .tooltip("Class average marks for this exam")
                .onClick(onClick)
                .build();
    }

    public static VBox marksHighest(double val, Runnable onClick) {
        return new StatCard("Highest", String.format("%.1f", val), "#a29bfe")
                .icon("🏆")
                .subtitle("Top score in class")
                .tooltip("Click to view class performance report")
                .onClick(onClick)
                .build();
    }

    public static VBox marksLowest(double val, Runnable onClick) {
        return new StatCard("Lowest", String.format("%.1f", val), "#e94560")
                .icon("⚠️")
                .subtitle("Lowest score in class")
                .tooltip("May indicate students needing extra attention")
                .onClick(onClick)
                .build();
    }

    public static VBox marksPassPct(double pct, Runnable onClick) {
        String color = pct >= 90 ? "#4ecca3" : pct >= 75 ? "#f7c59f" : "#e94560";
        return new StatCard("Pass %", String.format("%.0f%%", pct), color)
                .icon("✅")
                .subtitle(pct >= 90 ? "Excellent result" : pct >= 75 ? "Good result" : "Needs attention")
                .tooltip("Click to view full marks report with individual student details")
                .onClick(onClick)
                .build();
    }

    // ── Faculty Dashboard ─────────────────────────────────────────────────────

    public static VBox todayClasses(int count, Runnable onClick) {
        return new StatCard("Today's Periods", String.valueOf(count), "#e94560")
                .icon("📋")
                .subtitle(count > 0 ? "Check timetable for schedule" : "No classes today")
                .tooltip("Click to view today's timetable")
                .onClick(onClick)
                .build();
    }

    public static VBox reopenedMarks(long count, Runnable onClick) {
        String color = count > 0 ? "#e94560" : "#4ecca3";
        String val   = count > 0 ? String.valueOf(count) : "None";
        String sub   = count > 0 ? "Action required — correct and resubmit" : "All marks approved ✅";
        return new StatCard("Reopened Marks", val, color)
                .icon("⚠️")
                .subtitle(sub)
                .trend(count > 0 ? Trend.DOWN : Trend.FLAT, count > 0 ? "Needs correction" : "")
                .tooltip("Click to view reopened mark batches and correct them")
                .onClick(onClick)
                .build();
    }

    public static VBox pendingStudentRequests(long count, Runnable onClick) {
        String color = count > 0 ? "#f7c59f" : "#4ecca3";
        return new StatCard("Student Requests", count + " pending", color)
                .icon("📩")
                .subtitle(count > 0 ? "Leave/OD requests awaiting your approval" : "No pending requests")
                .tooltip("Click to approve or reject student leave requests")
                .onClick(onClick)
                .build();
    }

    public static VBox odInchargeRequests(long count, Runnable onClick) {
        String color = count > 0 ? "#a29bfe" : "#4ecca3";
        return new StatCard("OD Incharge Req.", count + " pending", color)
                .icon("🎪")
                .subtitle(count > 0 ? "Students listed you as event incharge" : "No OD requests")
                .tooltip("Click to approve or reject OD requests where you are event incharge")
                .onClick(onClick)
                .build();
    }

    // ── HOD Dashboard ─────────────────────────────────────────────────────────

    public static VBox hodLeaveQueue(long count, Runnable onClick) {
        String color = count > 0 ? "#f7c59f" : "#4ecca3";
        return new StatCard("Leave Queue", count + " pending", color)
                .icon("✅")
                .subtitle(count > 0 ? "Faculty & student requests awaiting final approval" : "All clear ✅")
                .tooltip("Click to view and approve/reject pending leave requests")
                .onClick(onClick)
                .build();
    }

    public static VBox attCorrectionQueue(long count, Runnable onClick) {
        String color = count > 0 ? "#a29bfe" : "#4ecca3";
        return new StatCard("Att. Corrections", count + " pending", color)
                .icon("🔧")
                .subtitle(count > 0 ? "Faculty correction requests awaiting HOD review" : "No corrections pending")
                .tooltip("Click to approve or reject attendance correction requests")
                .onClick(onClick)
                .build();
    }

    public static VBox pendingFines(long count, Runnable onClick) {
        String color = count > 0 ? "#e94560" : "#4ecca3";
        return new StatCard("Pending Fines", count + " student" + (count == 1 ? "" : "s"),
                color)
                .icon("💸")
                .subtitle(count > 0 ? "Outstanding leave fines to collect" : "No outstanding fines")
                .tooltip("Click to manage leave fine payments and waivers")
                .onClick(onClick)
                .build();
    }

    public static VBox deptAvgAttendance(double pct, Runnable onClick) {
        String color = pct >= 75 ? "#4ecca3" : pct >= 65 ? "#f7c59f" : "#e94560";
        return new StatCard("Dept Avg Attendance", String.format("%.1f%%", pct), color)
                .icon("📊")
                .subtitle(pct >= 75 ? "Department within target" : "⚠ Below 75% threshold")
                .tooltip("Click to view department attendance report")
                .onClick(onClick)
                .build();
    }

    public static VBox studentsAtRisk(int count, Runnable onClick) {
        String color = count == 0 ? "#4ecca3" : count < 5 ? "#f7c59f" : "#e94560";
        return new StatCard("Students at Risk", String.valueOf(count), color)
                .icon("⚠️")
                .subtitle(count == 0 ? "No defaulters" : "Below 75% attendance")
                .tooltip("Click to view low-attendance defaulters list")
                .onClick(onClick)
                .build();
    }

    public static VBox deptGpaAvg(double gpa, Runnable onClick) {
        String color = gpa >= 8 ? "#4ecca3" : gpa >= 6.5 ? "#f7c59f" : "#e94560";
        return new StatCard("Dept Avg GPA", gpa > 0 ? String.format("%.2f", gpa) : "—", color)
                .icon("🎓")
                .subtitle("Computed from published marks")
                .tooltip("Click to view department GPA overview")
                .onClick(onClick)
                .build();
    }

    // ── Principal Dashboard ───────────────────────────────────────────────────

    public static VBox totalStudents(int count, Runnable onClick) {
        return new StatCard("Total Students", String.valueOf(count), "#4ecca3")
                .icon("👨‍🎓")
                .subtitle("Active enrolled students")
                .tooltip("Click to view institution-wide student report")
                .onClick(onClick)
                .build();
    }

    public static VBox totalFaculty(int count, Runnable onClick) {
        return new StatCard("Total Faculty", String.valueOf(count), "#a29bfe")
                .icon("👨‍🏫")
                .subtitle("Active teaching staff")
                .tooltip("Click to view faculty details")
                .onClick(onClick)
                .build();
    }

    public static VBox institutionAvgAtt(double pct, Runnable onClick) {
        String color = pct >= 75 ? "#4ecca3" : "#f7c59f";
        return new StatCard("Inst. Avg Att.", String.format("%.1f%%", pct), color)
                .icon("🏫")
                .subtitle("Across all departments")
                .tooltip("Click to view institution-wide attendance report")
                .onClick(onClick)
                .build();
    }

    public static VBox hodLeavePending(long count, Runnable onClick) {
        String color = count > 0 ? "#f7c59f" : "#4ecca3";
        return new StatCard("HOD Leave Pending", String.valueOf(count), color)
                .icon("📋")
                .subtitle(count > 0 ? "HOD requests need your approval" : "No pending approvals")
                .tooltip("Click to approve or reject HOD leave requests")
                .onClick(onClick)
                .build();
    }

    public static VBox institutionPassPct(double pct, Runnable onClick) {
        String color = pct >= 90 ? "#4ecca3" : pct >= 75 ? "#f7c59f" : "#e94560";
        return new StatCard("Inst. Pass %", String.format("%.0f%%", pct), color)
                .icon("📈")
                .subtitle("Across all published exams")
                .tooltip("Click to view academic overview")
                .onClick(onClick)
                .build();
    }

    public static VBox avgGpa(double gpa, Runnable onClick) {
        String color = gpa >= 8 ? "#4ecca3" : gpa >= 6 ? "#f7c59f" : "#e94560";
        return new StatCard("Avg GPA", String.format("%.1f", gpa), color)
                .icon("🎓")
                .subtitle("Institution-wide average")
                .tooltip("Click to view academic overview by department")
                .onClick(onClick)
                .build();
    }
}
