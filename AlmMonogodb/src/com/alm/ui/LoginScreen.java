package com.alm.ui;

import com.alm.controller.AuthController;
import com.alm.model.User;
import com.alm.ui.admin.AdminDashboard;
import com.alm.ui.faculty.FacultyDashboard;
import com.alm.ui.hod.HODDashboard;
import com.alm.ui.principal.PrincipalDashboard;
import com.alm.ui.components.student.StudentDashboard;
import javafx.animation.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;
import javafx.stage.Stage;
import javafx.util.Duration;
import javafx.animation.Interpolator;
import javafx.scene.image.ImageView;
import com.alm.util.LogoUtil;

/**
 * Single login screen for all roles.
 * After login, routes the user to their role-specific dashboard.
 */
public class LoginScreen {

    // ── Palette (Light/White Theme) ───────────────────────────────────────────
    private static final String BG      = "#ffffff";
    private static final String CARD    = "#ffffff";
    private static final String INPUT   = "#f1f5f9";
    private static final String BORDER  = "#e2e8f0";
    private static final String TXT     = "#0f172a";
    private static final String MUTED   = "#64748b";
    private static final String ACCENT  = "#4f46e5";
    private static final String ACC_LT  = "#6366f1";  // lighter accent for hover
    private static final String ERROR   = "#ef4444";

    public void show(Stage stage) {
        stage.setTitle("SALMS — Login");
        stage.setWidth(1100);
        stage.setHeight(650);
        stage.setMinWidth(900);
        stage.setMinHeight(550);
        stage.setResizable(true);
        stage.centerOnScreen();

        // ── Root Layout (Split Screen) ───────────────────────────────────────
        HBox root = new HBox();
        root.setStyle("-fx-background-color:" + BG + ";");

        // ── Left Side (Branding & Info) ──────────────────────────────────────
        StackPane leftSide = new StackPane();
        leftSide.setStyle("-fx-background-color: linear-gradient(to bottom right, #1e1b4b, #312e81, #4338ca);");
        HBox.setHgrow(leftSide, Priority.ALWAYS);

        // Abstract decorative circles
        javafx.scene.shape.Circle c1 = new javafx.scene.shape.Circle(150, Color.web("#ffffff", 0.04));
        c1.setTranslateX(-80);
        c1.setTranslateY(-120);

        javafx.scene.shape.Circle c2 = new javafx.scene.shape.Circle(250, Color.web("#ffffff", 0.02));
        c2.setTranslateX(150);
        c2.setTranslateY(200);
        
        javafx.scene.shape.Circle c3 = new javafx.scene.shape.Circle(80, Color.web("#ffffff", 0.06));
        c3.setTranslateX(180);
        c3.setTranslateY(-180);

        VBox leftContent = new VBox(25);
        leftContent.setAlignment(Pos.CENTER_LEFT);
        leftContent.setPadding(new Insets(60, 60, 60, 80));

        Text welcomeText = new Text("Welcome to SALMS");
        welcomeText.setFont(Font.font("Segoe UI", FontWeight.BOLD, 46));
        welcomeText.setFill(Color.WHITE);
        welcomeText.setEffect(new DropShadow(BlurType.GAUSSIAN, Color.rgb(0,0,0,0.4), 10, 0, 0, 4));

        Text subWelcome = new Text("The all-in-one institutional portal for\nAttendance, Leave, and Marks Management.");
        subWelcome.setFont(Font.font("Segoe UI", FontWeight.NORMAL, 18));
        subWelcome.setFill(Color.web("#e0e7ff")); // light indigo
        subWelcome.setLineSpacing(6);

        // Feature bullet points
        VBox features = new VBox(15);
        features.setPadding(new Insets(30, 0, 0, 0));
        String[] bulletPoints = {
                "📊   Attendance Analytics",
                "📝  Automated Leave Approvals & Fine Tracking",
                "🔔  Instant  Notifications"
        };
        for (String bp : bulletPoints) {
            Label lbl = new Label(bp);
            lbl.setFont(Font.font("Segoe UI", FontWeight.MEDIUM, 15));
            lbl.setTextFill(Color.web("#c7d2fe"));
            
            // Add a subtle translation animation
            javafx.animation.TranslateTransition tt = new javafx.animation.TranslateTransition(javafx.util.Duration.millis(300), lbl);
            lbl.setOnMouseEntered(e -> { tt.setToX(5); tt.playFromStart(); lbl.setTextFill(Color.WHITE); });
            lbl.setOnMouseExited(e -> { tt.setToX(0); tt.playFromStart(); lbl.setTextFill(Color.web("#c7d2fe")); });
            
            features.getChildren().add(lbl);
        }

        Region lSpacer = new Region();
        VBox.setVgrow(lSpacer, Priority.ALWAYS);

        Label footer = new Label("© 2026 ALM Systems. All rights reserved.");
        footer.setFont(Font.font("Segoe UI", 12));
        footer.setTextFill(Color.web("#6366f1"));

        leftContent.getChildren().addAll(welcomeText, subWelcome, features, lSpacer, footer);
        leftSide.getChildren().addAll(c1, c2, c3, leftContent);

        // ── Right Side (Login Form) ──────────────────────────────────────────
        VBox rightSide = new VBox(22);
        rightSide.setAlignment(Pos.CENTER);
        rightSide.setPadding(new Insets(40, 60, 40, 60));
        rightSide.setPrefWidth(480);
        rightSide.setMinWidth(480);
        rightSide.setMaxWidth(480);
        rightSide.setStyle("-fx-background-color:" + BG + ";");

        // ── Logo + Title ──────────────────────────────────────────────────
        ImageView rightLogoView = LogoUtil.loadLogo(80);
        rightLogoView.setEffect(new DropShadow(BlurType.GAUSSIAN,
                Color.web(ACCENT, 0.30), 20, 0, 0, 4));

        Label titleLabel = new Label("SALMS System");
        titleLabel.setFont(Font.font("Segoe UI", FontWeight.BOLD, 28));
        titleLabel.setTextFill(Color.web(ACCENT));

        VBox logoTitleBox = new VBox(8, rightLogoView, titleLabel);
        logoTitleBox.setAlignment(Pos.CENTER);

        Text subtitle = new Text("Sign in to your account");
        subtitle.setFont(Font.font("Segoe UI", 14));
        subtitle.setFill(Color.web(MUTED));

        // ── Card ─────────────────────────────────────────────────────────────
        VBox card = new VBox(18);
        card.setPadding(new Insets(35, 30, 35, 30));
        card.setStyle(
                "-fx-background-color:" + CARD + ";" +
                "-fx-background-radius:18;" +
                "-fx-border-color:" + BORDER + ";" +
                "-fx-border-radius:18;" +
                "-fx-border-width:1;"
        );
        card.setEffect(new DropShadow(BlurType.GAUSSIAN, Color.rgb(0, 0, 0, 0.12), 30, 0, 0, 15));

        // Username / Roll Number
        Label emailLabel = styledLabel("Username / Roll Number");
        TextField emailField = styledTextField("Roll no. (students) or email (staff)");

        // Password
        Label passLabel = styledLabel("Password");
        PasswordField passField = new PasswordField();
        passField.setPromptText("••••••••");
        styleInput(passField);

        // Error message
        Label errorLabel = new Label();
        errorLabel.setTextFill(Color.web(ERROR));
        errorLabel.setFont(Font.font("Segoe UI", 12));
        errorLabel.setVisible(false);
        errorLabel.setWrapText(true);

        // Login button with hover effect
        Button loginBtn = new Button("Sign In  →");
        loginBtn.setMaxWidth(Double.MAX_VALUE);
        loginBtn.setMinHeight(46);
        String loginBtnBase =
                "-fx-background-color: linear-gradient(to right, #4f46e5, #6366f1);" +
                "-fx-text-fill:white;" +
                "-fx-font-weight:bold;" +
                "-fx-font-size:15;" +
                "-fx-padding:10 0;" +
                "-fx-background-radius:12;" +
                "-fx-cursor:hand;";
        loginBtn.setStyle(loginBtnBase);
        loginBtn.setEffect(new DropShadow(BlurType.GAUSSIAN, Color.web(ACCENT, 0.4), 10, 0, 0, 3));

        loginBtn.setOnMouseEntered(e -> {
            loginBtn.setStyle(loginBtnBase.replace("#4f46e5", "#4338ca").replace("#6366f1", "#4f46e5"));
            loginBtn.setEffect(new DropShadow(BlurType.GAUSSIAN, Color.web(ACCENT, 0.6), 14, 0, 0, 4));
        });
        loginBtn.setOnMouseExited(e -> {
            loginBtn.setStyle(loginBtnBase);
            loginBtn.setEffect(new DropShadow(BlurType.GAUSSIAN, Color.web(ACCENT, 0.4), 10, 0, 0, 3));
        });

        // ── Login action ─────────────────────────────────────────────────────
        loginBtn.setOnAction(e -> {
            String email    = emailField.getText().trim();
            String password = passField.getText();

            if (email.isEmpty() || password.isEmpty()) {
                showError(errorLabel, "Please enter your username / roll number and password.");
                return;
            }

            loginBtn.setDisable(true);
            loginBtn.setText("Signing in…");

            User user = AuthController.loginByUsername(email, password);
            if (user == null) {
                showError(errorLabel, "Invalid credentials or account inactive.");
                loginBtn.setDisable(false);
                loginBtn.setText("Sign In  →");
                return;
            }

            routeToDashboard(user, stage);
        });

        passField.setOnAction(loginBtn.getOnAction());
        emailField.setOnAction(loginBtn.getOnAction());

        card.getChildren().addAll(emailLabel, emailField, passLabel, passField, errorLabel, loginBtn);

        // ── Hint below card ──────────────────────────────────────────────────
        Label hint = new Label("Students: enter your Roll Number\nStaff: enter your Email");
        hint.setTextFill(Color.web(MUTED));
        hint.setFont(Font.font("Segoe UI", 12));
        hint.setTextAlignment(javafx.scene.text.TextAlignment.CENTER);
        hint.setLineSpacing(4);

        rightSide.getChildren().addAll(logoTitleBox, subtitle, card, hint);

        root.getChildren().addAll(leftSide, rightSide);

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
        stage.setMaximized(true); // Default to maximized for the split-screen effect
        stage.show();
        
        // Play entrance animations
        playEntranceAnimations(leftSide, rightSide, features, card, rightLogoView);
    }

    // ── Routing ───────────────────────────────────────────────────────────────

    private void routeToDashboard(User user, Stage stage) {
        switch (user.getRole()) {
            case "STUDENT"   -> new StudentDashboard().show(stage, user);
            case "FACULTY"   -> new FacultyDashboard().show(stage, user);
            case "HOD"       -> new HODDashboard().show(stage, user);
            case "PRINCIPAL" -> new PrincipalDashboard().show(stage, user);
            case "ADMIN"     -> new AdminDashboard().show(stage, user);
            default          -> showError(new Label(), "Unknown role: " + user.getRole());
        }
    }

    // ── Style helpers ─────────────────────────────────────────────────────────

    private Label styledLabel(String text) {
        Label l = new Label(text);
        l.setTextFill(Color.web(MUTED));
        l.setFont(Font.font("Segoe UI", FontWeight.MEDIUM, 12));
        return l;
    }

    private TextField styledTextField(String prompt) {
        TextField tf = new TextField();
        tf.setPromptText(prompt);
        styleInput(tf);
        return tf;
    }

    private void styleInput(Control ctrl) {
        ctrl.setStyle(
                "-fx-background-color:" + INPUT + ";" +
                "-fx-text-fill:" + TXT + ";" +
                "-fx-prompt-text-fill:#64748b;" +
                "-fx-padding:10 14;" +
                "-fx-background-radius:10;" +
                "-fx-border-color:" + BORDER + ";" +
                "-fx-border-radius:10;" +
                "-fx-font-size:13;"
        );
        ctrl.setMaxWidth(Double.MAX_VALUE);

        // Focus glow
        ctrl.focusedProperty().addListener((obs, wasFocused, isFocused) -> {
            if (isFocused) {
                ctrl.setStyle(ctrl.getStyle() + "-fx-border-color:" + ACCENT + ";");
                ctrl.setEffect(new DropShadow(BlurType.GAUSSIAN,
                        Color.web(ACCENT, 0.35), 8, 0, 0, 0));
            } else {
                ctrl.setStyle(
                    "-fx-background-color:" + INPUT + ";" +
                    "-fx-text-fill:" + TXT + ";" +
                    "-fx-prompt-text-fill:#64748b;" +
                    "-fx-padding:10 14;" +
                    "-fx-background-radius:10;" +
                    "-fx-border-color:" + BORDER + ";" +
                    "-fx-border-radius:10;" +
                    "-fx-font-size:13;"
                );
                ctrl.setEffect(null);
            }
        });
    }

    private void showError(Label label, String msg) {
        label.setText(msg);
        label.setVisible(true);
    }

    // ── Entrance Animations ──────────────────────────────────────────────────────
    
    private void playEntranceAnimations(StackPane leftSide, VBox rightSide,
                                         VBox features, VBox card,
                                         ImageView logoView) {
        // A very smooth, modern spline interpolator for fluid motion
        Interpolator fluidEase = Interpolator.SPLINE(0.25, 0.1, 0.25, 1.0);

        // ── Logo: pop up from below with fade ─────────────────────────────────
        logoView.setTranslateY(40); logoView.setOpacity(0);
        TranslateTransition logoSlide = new TranslateTransition(Duration.millis(1200), logoView);
        logoSlide.setToY(0); logoSlide.setInterpolator(fluidEase);
        FadeTransition logoFade = new FadeTransition(Duration.millis(1200), logoView);
        logoFade.setToValue(1); logoFade.setInterpolator(fluidEase);
        ParallelTransition logoAnim = new ParallelTransition(logoSlide, logoFade);
        logoAnim.setDelay(Duration.millis(200));

        // ── Left side: elegant slide up and fade in ───────────────────────────
        leftSide.setOpacity(0); leftSide.setTranslateY(50);
        FadeTransition fadeLeft = new FadeTransition(Duration.millis(1200), leftSide);
        fadeLeft.setToValue(1); fadeLeft.setInterpolator(fluidEase);
        TranslateTransition slideLeft = new TranslateTransition(Duration.millis(1200), leftSide);
        slideLeft.setToY(0); slideLeft.setInterpolator(fluidEase);
        ParallelTransition leftAnim = new ParallelTransition(fadeLeft, slideLeft);

        // ── Right side: elegant slide up and fade in ──────────────────────────
        rightSide.setOpacity(0); rightSide.setTranslateY(50);
        FadeTransition fadeRight = new FadeTransition(Duration.millis(1200), rightSide);
        fadeRight.setToValue(1); fadeRight.setInterpolator(fluidEase);
        TranslateTransition slideRight = new TranslateTransition(Duration.millis(1200), rightSide);
        slideRight.setToY(0); slideRight.setInterpolator(fluidEase);
        ParallelTransition rightAnim = new ParallelTransition(fadeRight, slideRight);
        rightAnim.setDelay(Duration.millis(150)); // stagger slightly after left

        // ── Card: pop up inside the right side ────────────────────────────────
        card.setOpacity(0); card.setTranslateY(30);
        FadeTransition fadeCard = new FadeTransition(Duration.millis(1000), card);
        fadeCard.setToValue(1); fadeCard.setInterpolator(fluidEase);
        TranslateTransition slideCard = new TranslateTransition(Duration.millis(1000), card);
        slideCard.setToY(0); slideCard.setInterpolator(fluidEase);
        ParallelTransition cardAnim = new ParallelTransition(fadeCard, slideCard);
        cardAnim.setDelay(Duration.millis(350));

        // ── Staggered feature bullets: slide up with fade ─────────────────────
        java.util.List<javafx.scene.Node> bulletNodes = features.getChildren();
        ParallelTransition bulletSequence = new ParallelTransition();
        for (int i = 0; i < bulletNodes.size(); i++) {
            javafx.scene.Node bullet = bulletNodes.get(i);
            bullet.setOpacity(0); bullet.setTranslateY(25);
            FadeTransition fadeBullet = new FadeTransition(Duration.millis(800), bullet);
            fadeBullet.setToValue(1); fadeBullet.setInterpolator(fluidEase);
            TranslateTransition slideBullet = new TranslateTransition(Duration.millis(800), bullet);
            slideBullet.setToY(0); slideBullet.setInterpolator(fluidEase);
            ParallelTransition bulletAnim = new ParallelTransition(fadeBullet, slideBullet);
            bulletAnim.setDelay(Duration.millis(400 + i * 120)); // staggered delay
            bulletSequence.getChildren().add(bulletAnim);
        }

        // ── Play all entrance animations ──────────────────────────────────────
        ParallelTransition allAnimations = new ParallelTransition(
                leftAnim, rightAnim, logoAnim, cardAnim, bulletSequence);

        // ── After entrance: logo floats + pulses indefinitely ─────────────────
        allAnimations.setOnFinished(ev -> {
            TranslateTransition floatAnim = new TranslateTransition(
                    Duration.millis(2800), logoView);
            floatAnim.setFromY(0); floatAnim.setToY(-7);
            floatAnim.setAutoReverse(true);
            floatAnim.setCycleCount(javafx.animation.Animation.INDEFINITE);

            ScaleTransition glowPulse = new ScaleTransition(
                    Duration.millis(2200), logoView);
            glowPulse.setFromX(1.0); glowPulse.setFromY(1.0);
            glowPulse.setToX(1.05); glowPulse.setToY(1.05);
            glowPulse.setAutoReverse(true);
            glowPulse.setCycleCount(javafx.animation.Animation.INDEFINITE);

            new ParallelTransition(floatAnim, glowPulse).play();
        });

        allAnimations.play();
    }
}

