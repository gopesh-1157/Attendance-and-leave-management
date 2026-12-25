package com.alm.ui.components;

import com.alm.ui.UITheme;
import com.alm.util.LogoUtil;
import javafx.scene.image.ImageView;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.*;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Collapsible sidebar for all dashboards.
 *
 * ── Behaviour ──────────────────────────────────────────────────────────────
 *  • Default state : collapsed — shows only the ☰ toggle button.
 *  • Click ☰       : expands to full 240 px panel with nav items.
 *  • Click ✕       : collapses back to icon-only strip.
 *  • All dashboards share this component, so everyone gets the feature.
 */
public class Sidebar {

    // ── Modern Light Palette ─────────────────────────────────────────────────────
    private static final String SIDEBAR_BG     = UITheme.SURFACE;
    private static final String SIDEBAR_BORDER = UITheme.BORDER;
    private static final String TEXT_PRIMARY   = UITheme.TEXT;
    private static final String TEXT_MUTED     = UITheme.MUTED;
    private static final String TEXT_FAINT     = UITheme.FAINT;
    private static final String ACCENT         = UITheme.ACCENT;
    private static final String ACCENT_SOFT    = UITheme.ACCENT_SOFT; 
    private static final String HOVER_BG       = UITheme.BG;
    private static final String AVATAR_BG      = "#dbeafe";

    private static final double EXPANDED_WIDTH  = 240;
    private static final double COLLAPSED_WIDTH = 56;

    // ── State ─────────────────────────────────────────────────────────────────
    private final String roleName;
    private final String userName;
    private final String profilePictureBase64;
    private final Map<String, Runnable> items = new LinkedHashMap<>();
    private Button activeButton;
    private boolean expanded = false;  // starts COLLAPSED
    private Runnable onProfileClick;   // Action when user card/avatar is clicked

    // ── Nodes we need to show/hide ────────────────────────────────────────────
    private VBox fullPanel;         // the expanded content (brand + user card + nav)
    private VBox root;

    public Sidebar(String roleName, String userName, String profilePictureBase64) {
        this.roleName = roleName;
        this.userName = userName;
        this.profilePictureBase64 = profilePictureBase64;
    }

    /** Sets the action to perform when the profile card is clicked. */
    public void setOnProfileClick(Runnable action) {
        this.onProfileClick = action;
    }

    public void addItem(String label, Runnable action) {
        items.put(label, action);
    }

    public void addSeparator() {
        items.put("---SEP---", null);
    }

    // ── Build ─────────────────────────────────────────────────────────────────

    public VBox build() {
        root = new VBox();
        root.setPrefWidth(COLLAPSED_WIDTH);
        root.setMinWidth(COLLAPSED_WIDTH);
        root.setMaxWidth(COLLAPSED_WIDTH);
        root.setStyle(
            "-fx-background-color: " + SIDEBAR_BG + ";" +
            "-fx-border-color: transparent " + SIDEBAR_BORDER + " transparent transparent;" +
            "-fx-border-width: 0 1 0 0;"
        );

        // ── Toggle button (☰ / ✕) ─────────────────────────────────────────────
        Button toggleBtn = new Button("☰");
        toggleBtn.setPrefSize(40, 40);
        toggleBtn.setFont(Font.font("Segoe UI", FontWeight.BOLD, 18));
        toggleBtn.setTooltip(new Tooltip("Toggle menu"));
        styleToggleBtn(toggleBtn);
        VBox.setMargin(toggleBtn, new Insets(10, 8, 6, 8));

        // ── Full panel (hidden until expanded) ───────────────────────────────
        fullPanel = buildFullPanel();
        fullPanel.setVisible(false);
        fullPanel.setManaged(false);

        root.getChildren().addAll(toggleBtn, fullPanel);

        // ── Toggle action ─────────────────────────────────────────────────────
        toggleBtn.setOnAction(e -> {
            expanded = !expanded;
            toggleBtn.setText(expanded ? "✕" : "☰");
            animateWidth(expanded);
        });

        return root;
    }

    // ── Animation ─────────────────────────────────────────────────────────────

    private void animateWidth(boolean opening) {
        double targetWidth = opening ? EXPANDED_WIDTH : COLLAPSED_WIDTH;

        if (opening) {
            fullPanel.setVisible(true);
            fullPanel.setManaged(true);
        }

        Timeline tl = new Timeline(
            new KeyFrame(Duration.millis(200),
                new KeyValue(root.prefWidthProperty(), targetWidth),
                new KeyValue(root.minWidthProperty(), targetWidth),
                new KeyValue(root.maxWidthProperty(), targetWidth)
            )
        );
        tl.setOnFinished(ev -> {
            if (!opening) {
                fullPanel.setVisible(false);
                fullPanel.setManaged(false);
            }
        });
        tl.play();
    }

    // ── Full-panel content ────────────────────────────────────────────────────

    private VBox buildFullPanel() {
        VBox panel = new VBox(14);
        panel.setPadding(new Insets(0, 14, 18, 14));

        // ── Brand ──────────────────────────────────────────────────────────────
        VBox brandBox = new VBox(4);
        brandBox.setPadding(new Insets(0, 8, 12, 8));
        brandBox.setStyle("-fx-border-color: transparent transparent " + SIDEBAR_BORDER + " transparent;" +
                          "-fx-border-width: 0 0 1 0;");

        ImageView sidebarLogo = LogoUtil.loadLogo(24);

        Label appName = new Label("ALM System");
        appName.setFont(Font.font("Segoe UI", FontWeight.BOLD, 18));
        appName.setTextFill(Color.web(TEXT_PRIMARY));

        HBox brandTitle = new HBox(8, sidebarLogo, appName);
        brandTitle.setAlignment(Pos.CENTER_LEFT);

        Label roleLabel = new Label(roleName.toUpperCase() + " PORTAL");
        roleLabel.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 11));
        roleLabel.setTextFill(Color.web(TEXT_FAINT));

        brandBox.getChildren().addAll(brandTitle, roleLabel);

        // ── User card ──────────────────────────────────────────────────────────
        HBox userCard = new HBox(12);
        userCard.setAlignment(Pos.CENTER_LEFT);
        userCard.setPadding(new Insets(14));
        userCard.setStyle(
            "-fx-background-color: " + UITheme.BG + ";" +
            "-fx-background-radius: 10;" +
            "-fx-border-color: " + SIDEBAR_BORDER + ";" +
            "-fx-border-radius: 10;" +
            "-fx-cursor: hand;"
        );

        userCard.setOnMouseEntered(e -> userCard.setStyle(
            "-fx-background-color: " + HOVER_BG + ";" +
            "-fx-background-radius: 10;" +
            "-fx-border-color: " + ACCENT + ";" +
            "-fx-border-radius: 10;" +
            "-fx-cursor: hand;"
        ));
        userCard.setOnMouseExited(e -> userCard.setStyle(
            "-fx-background-color: " + UITheme.BG + ";" +
            "-fx-background-radius: 10;" +
            "-fx-border-color: " + SIDEBAR_BORDER + ";" +
            "-fx-border-radius: 10;" +
            "-fx-cursor: hand;"
        ));
        userCard.setOnMouseClicked(e -> {
            if (onProfileClick != null) onProfileClick.run();
        });

        javafx.scene.Node avatarNode;
        if (profilePictureBase64 != null && !profilePictureBase64.trim().isEmpty()) {
            try {
                byte[] imgBytes = java.util.Base64.getDecoder().decode(profilePictureBase64);
                javafx.scene.image.Image img = new javafx.scene.image.Image(new java.io.ByteArrayInputStream(imgBytes));
                javafx.scene.image.ImageView iv = new javafx.scene.image.ImageView(img);
                iv.setFitWidth(40);
                iv.setFitHeight(40);
                javafx.scene.shape.Circle clip = new javafx.scene.shape.Circle(20, 20, 20);
                iv.setClip(clip);
                
                StackPane sp = new StackPane(iv);
                sp.setMinSize(40, 40);
                sp.setPrefSize(40, 40);
                sp.setStyle("-fx-background-color: " + AVATAR_BG + "; -fx-background-radius: 20;");
                avatarNode = sp;
            } catch (Exception e) {
                // Fallback to initial
                Label avatar = new Label(getSafeInitial(userName));
                avatar.setMinSize(40, 40);
                avatar.setPrefSize(40, 40);
                avatar.setAlignment(Pos.CENTER);
                avatar.setFont(Font.font("Segoe UI", FontWeight.BOLD, 15));
                avatar.setTextFill(Color.web(ACCENT));
                avatar.setStyle("-fx-background-color: " + AVATAR_BG + "; -fx-background-radius: 20;");
                avatarNode = avatar;
            }
        } else {
            Label avatar = new Label(getSafeInitial(userName));
            avatar.setMinSize(40, 40);
            avatar.setPrefSize(40, 40);
            avatar.setAlignment(Pos.CENTER);
            avatar.setFont(Font.font("Segoe UI", FontWeight.BOLD, 15));
            avatar.setTextFill(Color.web(ACCENT));
            avatar.setStyle("-fx-background-color: " + AVATAR_BG + "; -fx-background-radius: 20;");
            avatarNode = avatar;
        }

        VBox userText = new VBox(2);
        Label nameLabel = new Label(userName == null || userName.isBlank() ? "User" : userName);
        nameLabel.setFont(Font.font("Segoe UI", FontWeight.BOLD, 13));
        nameLabel.setTextFill(Color.web(TEXT_PRIMARY));
        nameLabel.setWrapText(true);

        Label subLabel = new Label(roleName + " access");
        subLabel.setFont(Font.font("Segoe UI", 11));
        subLabel.setTextFill(Color.web(TEXT_MUTED));

        userText.getChildren().addAll(nameLabel, subLabel);
        userCard.getChildren().addAll(avatarNode, userText);

        // ── Nav items ──────────────────────────────────────────────────────────
        VBox nav = new VBox(6);
        VBox.setVgrow(nav, Priority.ALWAYS);

        List<Button> navButtons = new ArrayList<>();
        boolean firstSet = false;

        for (Map.Entry<String, Runnable> entry : items.entrySet()) {
            String label  = entry.getKey();
            Runnable action = entry.getValue();

            if ("---SEP---".equals(label)) {
                Region sep = new Region();
                sep.setPrefHeight(1);
                sep.setStyle("-fx-background-color: " + SIDEBAR_BORDER + ";");
                VBox wrapper = new VBox(sep);
                wrapper.setPadding(new Insets(8, 6, 8, 6));
                nav.getChildren().add(wrapper);
                continue;
            }

            Button btn = new Button(label);
            btn.setMaxWidth(Double.MAX_VALUE);
            btn.setMinHeight(42);
            btn.setAlignment(Pos.CENTER_LEFT);
            btn.setFont(Font.font("Segoe UI", FontWeight.SEMI_BOLD, 13));
            btn.setPadding(new Insets(10, 14, 10, 14));
            styleNavButton(btn, false);
            navButtons.add(btn);

            btn.setOnAction(e -> {
                if (activeButton != null) styleNavButton(activeButton, false);
                activeButton = btn;
                styleNavButton(btn, true);
                if (action != null) action.run();
            });

            btn.setOnMouseEntered(e -> {
                if (btn != activeButton) {
                    btn.setStyle(
                        "-fx-background-color: " + HOVER_BG + ";" +
                        "-fx-background-radius: 12;" +
                        "-fx-text-fill: " + TEXT_PRIMARY + ";" +
                        "-fx-font-weight: 700;" +
                        "-fx-cursor: hand;" +
                        "-fx-border-color: transparent;" +
                        "-fx-border-radius: 12;"
                    );
                }
            });

            btn.setOnMouseExited(e -> {
                if (btn != activeButton) styleNavButton(btn, false);
            });

            nav.getChildren().add(btn);

            if (!firstSet) {
                activeButton = btn;
                styleNavButton(btn, true);
                firstSet = true;
            }
        }

        // ── Footer version ────────────────────────────────────────────────────
        Label versionLabel = new Label("v2.1");
        versionLabel.setFont(Font.font("Segoe UI", 10));
        versionLabel.setTextFill(Color.web(TEXT_FAINT));
        versionLabel.setPadding(new Insets(6, 0, 0, 0));

        panel.getChildren().addAll(brandBox, userCard, nav, versionLabel);
        return panel;
    }

    // ── Style helpers ─────────────────────────────────────────────────────────

    private void styleNavButton(Button btn, boolean active) {
        if (active) {
            btn.setStyle(
                "-fx-background-color: " + ACCENT_SOFT + ";" +
                "-fx-background-radius: 12;" +
                "-fx-text-fill: " + ACCENT + ";" +
                "-fx-font-weight: 700;" +
                "-fx-cursor: hand;" +
                "-fx-border-color: transparent;" +
                "-fx-border-radius: 12;"
            );
        } else {
            btn.setStyle(
                "-fx-background-color: transparent;" +
                "-fx-background-radius: 12;" +
                "-fx-text-fill: " + TEXT_MUTED + ";" +
                "-fx-font-weight: 600;" +
                "-fx-cursor: hand;" +
                "-fx-border-color: transparent;" +
                "-fx-border-radius: 12;"
            );
        }
    }

    private void styleToggleBtn(Button btn) {
        btn.setStyle(
            "-fx-background-color: " + ACCENT_SOFT + ";" +
            "-fx-text-fill: " + ACCENT + ";" +
            "-fx-background-radius: 12;" +
            "-fx-cursor: hand;" +
            "-fx-border-color: transparent;" +
            "-fx-border-radius: 12;"
        );
        btn.setOnMouseEntered(e -> btn.setStyle(
            "-fx-background-color: " + ACCENT + ";" +
            "-fx-text-fill: white;" +
            "-fx-background-radius: 12;" +
            "-fx-cursor: hand;" +
            "-fx-border-color: transparent;" +
            "-fx-border-radius: 12;"
        ));
        btn.setOnMouseExited(e -> styleToggleBtn(btn));
    }

    private String getSafeInitial(String name) {
        if (name == null || name.isBlank()) return "U";
        return name.substring(0, 1).toUpperCase();
    }
}
