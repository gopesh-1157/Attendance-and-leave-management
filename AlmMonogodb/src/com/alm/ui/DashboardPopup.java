package com.alm.ui;

import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;

import java.util.ArrayList;
import java.util.List;

public final class DashboardPopup {
    private static final String TOOLBAR_KEY = "alm.popup.toolbar";
    private static final String BUSY_KEY = "alm.popup.busy";

    private DashboardPopup() {}

    public static void install(VBox content, Stage owner, String titlePrefix) {
        content.getProperties().put("alm.popup.titlePrefix", titlePrefix);
        content.getChildren().addListener((ListChangeListener<Node>) change ->
                Platform.runLater(() -> ensureToolbar(content, owner)));
        Platform.runLater(() -> ensureToolbar(content, owner));
    }

    private static void ensureToolbar(VBox content, Stage owner) {
        if (Boolean.TRUE.equals(content.getProperties().get(BUSY_KEY))) return;

        Node toolbar = (Node) content.getProperties().get(TOOLBAR_KEY);
        if (toolbar == null) {
            toolbar = buildToolbar(content, owner);
            content.getProperties().put(TOOLBAR_KEY, toolbar);
        }
        if (!content.getChildren().contains(toolbar)) {
            content.getProperties().put(BUSY_KEY, true);
            content.getChildren().add(0, toolbar);
            content.getProperties().put(BUSY_KEY, false);
        } else if (content.getChildren().indexOf(toolbar) != 0) {
            content.getProperties().put(BUSY_KEY, true);
            content.getChildren().remove(toolbar);
            content.getChildren().add(0, toolbar);
            content.getProperties().put(BUSY_KEY, false);
        }
    }

    private static HBox buildToolbar(VBox content, Stage owner) {
        Label hint = new Label("Panel tools");
        hint.setStyle("-fx-text-fill:" + UITheme.MUTED + ";-fx-font-size:12;-fx-font-weight:600;");

        Button popupBtn = new Button("Open panel in popup");
        popupBtn.setStyle("-fx-background-color:" + UITheme.ACCENT + ";-fx-text-fill:white;" +
                "-fx-font-weight:700;-fx-padding:8 14;-fx-background-radius:8;-fx-cursor:hand;");
        popupBtn.setOnAction(e -> popOut(content, owner));

        HBox spacer = new HBox();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        HBox bar = new HBox(12, hint, spacer, popupBtn);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(0, 0, 8, 0));
        bar.setStyle("-fx-border-color:transparent transparent " + UITheme.BORDER + " transparent;" +
                "-fx-border-width:0 0 1 0;");
        return bar;
    }

    private static void popOut(VBox content, Stage owner) {
        Node toolbar = (Node) content.getProperties().get(TOOLBAR_KEY);
        List<Node> panelNodes = new ArrayList<>(content.getChildren());
        panelNodes.remove(toolbar);
        if (panelNodes.isEmpty()) return;

        content.getProperties().put(BUSY_KEY, true);
        content.getChildren().removeAll(panelNodes);
        Label placeholder = new Label("This panel is open in a separate popup window.");
        placeholder.setStyle("-fx-text-fill:" + UITheme.MUTED + ";-fx-font-size:14;");
        content.getChildren().add(placeholder);
        content.getProperties().put("alm.popup.placeholder", placeholder);
        content.getProperties().put(BUSY_KEY, false);

        VBox popupRoot = new VBox(16);
        popupRoot.setPadding(new Insets(24));
        popupRoot.setStyle("-fx-background-color:" + UITheme.BG + ";");
        popupRoot.getChildren().addAll(panelNodes);

        Stage popup = new Stage();
        if (owner != null) popup.initOwner(owner);
        popup.initModality(Modality.NONE);
        popup.setTitle(String.valueOf(content.getProperties().getOrDefault("alm.popup.titlePrefix", "Dashboard")) + " Panel");
        popup.setScene(new Scene(popupRoot, 980, 680));
        popup.setOnCloseRequest(e -> restore(content, popupRoot, panelNodes));
        popup.show();
    }

    private static void restore(VBox content, VBox popupRoot, List<Node> panelNodes) {
        popupRoot.getChildren().removeAll(panelNodes);
        Node placeholder = (Node) content.getProperties().remove("alm.popup.placeholder");

        content.getProperties().put(BUSY_KEY, true);
        if (placeholder != null) content.getChildren().remove(placeholder);
        content.getChildren().addAll(panelNodes);
        content.getProperties().put(BUSY_KEY, false);
        Platform.runLater(() -> ensureToolbar(content, null));
    }
}
