package com.alm;

import com.alm.db.DBSeeder;
import com.alm.db.MongoDBConnection;
import com.alm.db.MongoIndexInitializer;
import com.alm.service.NotificationCleanupJob;
import com.alm.service.LeaveApprovalReminderJob;
import javafx.application.Application;
import javafx.stage.Stage;
import com.alm.ui.LoginScreen;

/**
 * ApplicationStartup — JavaFX application entry point.
 *
 * Startup sequence:
 *  1. Connect to MongoDB (MongoDBConnection singleton)
 *  2. Create all compound indexes (idempotent, fast if already exist)
 *  3. Schedule the notification cleanup job (runs once at startup + every 24h)
 *  4. Show the login screen
 *
 * ── How to run ────────────────────────────────────────────────────────────────
 *   mvn javafx:run
 *   — or —
 *   java -cp alm.jar com.alm.ApplicationStartup
 *
 * ── Environment / configuration ───────────────────────────────────────────────
 * MongoDB connection string is read from:
 *   1. System property: -Dalm.mongo.uri=mongodb://...
 *   2. Environment variable: ALM_MONGO_URI
 *   3. Fallback: mongodb://localhost:27017/alm
 *
 * ── Development seed data ─────────────────────────────────────────────────────
 * Run DatabaseSeeder.seedAll() here (commented out) to populate demo data:
 *   DatabaseSeeder.seedAll();
 */
public class ApplicationStartup extends Application {

    @Override
    public void start(Stage primaryStage) {
        try {
            // 1. Connect to MongoDB
            MongoDBConnection.getInstance();
            System.out.println("[ALM] Connected to MongoDB.");

            // Clean up null registerNumber fields to allow sparse index creation
            com.mongodb.client.MongoDatabase db = MongoDBConnection.getInstance().getDatabase();
            db.getCollection("users").updateMany(
                com.mongodb.client.model.Filters.eq("registerNumber", null),
                com.mongodb.client.model.Updates.unset("registerNumber")
            );
            migrateAttendanceStudentIds(db);

            // 2. Create indexes (idempotent)
            MongoIndexInitializer.createAll();

            // 3. Seed demo data
            //    ⚠ dropAll() resets DB — REMOVE after first successful login:
            // DBSeeder.dropAll();
            // DBSeeder.seedAll();

            // 4. Schedule background jobs
            NotificationCleanupJob.scheduleDaily();
            LeaveApprovalReminderJob.schedule();

            // 5. Show login screen
            new LoginScreen().show(primaryStage);

        } catch (Exception e) {
            System.err.println("[ALM] Startup failed: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }

    @Override
    public void stop() {
        // Graceful shutdown
        NotificationCleanupJob.shutdown();
        LeaveApprovalReminderJob.shutdown();
        MongoDBConnection.getInstance().close();
        System.out.println("[ALM] Application stopped.");
    }

    public static void main(String[] args) {
        launch(args);
    }

    private void migrateAttendanceStudentIds(com.mongodb.client.MongoDatabase db) {
        var users = db.getCollection("users");
        var attendance = db.getCollection("attendance");
        for (org.bson.Document user : users.find(com.mongodb.client.model.Filters.eq("role", "STUDENT"))) {
            String regNo = user.getString("registerNumber");
            if (regNo == null || regNo.isBlank()) continue;
            org.bson.types.ObjectId id = user.getObjectId("_id");
            if (id == null) continue;
            attendance.updateMany(
                    com.mongodb.client.model.Filters.eq("studentId", regNo),
                    com.mongodb.client.model.Updates.set("studentId", id.toHexString())
            );
        }
    }
}
