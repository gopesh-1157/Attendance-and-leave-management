package com.alm;

import com.alm.db.MongoDBConnection;
import com.alm.ui.LoginScreen;
import javafx.application.Application;
import javafx.stage.Stage;

/**
 * Entry point for the ALM System desktop application.
 *
 * VM args required (Run Configurations → Arguments → VM Arguments):
 *   --module-path "C:\javafx-sdk-21\lib" --add-modules javafx.controls,javafx.fxml
 *
 * Replace path with your actual JavaFX SDK location.
 */
public class Main extends Application {

    @Override
    public void start(Stage primaryStage) {
        // Warm up DB connection on startup
        MongoDBConnection.getInstance();

        // Show login screen
        new LoginScreen().show(primaryStage);
    }

    @Override
    public void stop() {
        // Close DB connection on app exit
        MongoDBConnection.getInstance().close();
    }

    public static void main(String[] args) {
        launch(args);
    }
}