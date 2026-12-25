package com.alm.service;

import com.alm.dao.*;
import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import org.bson.Document;

import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

/**
 * DataExportService — Export system data to various formats.
 *
 * Supports:
 *  - CSV export (universal compatibility)
 *  - JSON export (structured data)
 *  - Filtered exports (by date range, user, status, etc.)
 *
 * Usage:
 *  DataExportService exporter = new DataExportService();
 *  exporter.exportAttendanceToCSV(semester, outputPath);
 *  exporter.exportLeavesAsJSON(userId, outputPath);
 */
public class DataExportService {

    private final AttendanceDAO attendanceDAO;
    private final LeaveDAO leaveDAO;
    private final UserDAO userDAO;
    private final NotificationDAO notificationDAO;

    private static final SimpleDateFormat dateFormat = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

    public DataExportService() {
        this.attendanceDAO = new AttendanceDAO();
        this.leaveDAO = new LeaveDAO();
        this.userDAO = new UserDAO();
        this.notificationDAO = new NotificationDAO();
    }

    // ── Attendance Export ───────────────────────────────────────────────────────

    /**
     * Export attendance records to CSV.
     *
     * @param semester Semester to export
     * @param outputPath File path for CSV
     * @return Success message with row count
     */
    public String exportAttendanceToCSV(String semester, String outputPath) throws IOException {
        try (FileWriter writer = new FileWriter(outputPath)) {
            // Write header
            writer.append("Date,Student ID,Student Name,Roll Number,Subject,Status,Teacher,Remarks\n");

            MongoCollection<Document> collection = MongoDBConnection.getInstance()
                    .getDatabase().getCollection("attendance");
            List<Document> records = collection.find(
                    new org.bson.Document("semester", semester)
            ).into(new java.util.ArrayList<>());

            int count = 0;
            for (Document doc : records) {
                writer.append(doc.getOrDefault("date", "").toString()).append(",");
                writer.append(doc.getOrDefault("studentId", "").toString()).append(",");
                writer.append(doc.getOrDefault("studentName", "").toString()).append(",");
                writer.append(doc.getOrDefault("rollNumber", "").toString()).append(",");
                writer.append(doc.getOrDefault("subject", "").toString()).append(",");
                writer.append(doc.getOrDefault("status", "").toString()).append(",");
                writer.append(doc.getOrDefault("teacher", "").toString()).append(",");
                writer.append("\"").append(doc.getOrDefault("remarks", "").toString()).append("\"\n");
                count++;
            }

            return "Exported " + count + " attendance records to " + outputPath;
        }
    }

    // ── Leaves Export ───────────────────────────────────────────────────────────

    /**
     * Export leave requests to CSV.
     */
    public String exportLeavesToCSV(String userId, String outputPath) throws IOException {
        try (FileWriter writer = new FileWriter(outputPath)) {
            writer.append("Leave ID,From Date,To Date,Type,Reason,Status,Submitted,Approved By\n");

            MongoCollection<Document> collection = MongoDBConnection.getInstance()
                    .getDatabase().getCollection("leaves");
            List<Document> records = collection.find(
                    new org.bson.Document("studentId", userId)
            ).into(new java.util.ArrayList<>());

            int count = 0;
            for (Document doc : records) {
                writer.append(doc.getOrDefault("_id", "").toString()).append(",");
                writer.append(doc.getOrDefault("fromDate", "").toString()).append(",");
                writer.append(doc.getOrDefault("toDate", "").toString()).append(",");
                writer.append(doc.getOrDefault("leaveType", "").toString()).append(",");
                writer.append("\"").append(doc.getOrDefault("reason", "").toString()).append("\",");
                writer.append(doc.getOrDefault("status", "").toString()).append(",");
                writer.append(doc.getOrDefault("submittedAt", "").toString()).append(",");
                writer.append(doc.getOrDefault("approvedBy", "").toString()).append("\n");
                count++;
            }

            return "Exported " + count + " leave records for user " + userId;
        }
    }

    // ── Backup Export ───────────────────────────────────────────────────────────

    /**
     * Export entire collection as JSON for backup.
     */
    public String exportCollectionAsJSON(String collectionName, String outputPath) throws IOException {
        MongoCollection<Document> collection = MongoDBConnection.getInstance()
                .getDatabase().getCollection(collectionName);
        List<Document> documents = collection.find().into(new java.util.ArrayList<>());

        Files.write(Paths.get(outputPath), documents.toString().getBytes());
        return "Exported " + documents.size() + " documents from " + collectionName;
    }

    /**
     * Export all collections for full system backup.
     */
    public String exportFullBackup(String backupDir) throws IOException {
        Path dir = Paths.get(backupDir);
        if (!Files.exists(dir)) {
            Files.createDirectories(dir);
        }

        String timestamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
        String backupPath = backupDir + "/" + timestamp;
        Files.createDirectory(Paths.get(backupPath));

        StringBuilder result = new StringBuilder("Full System Backup Created:\n");
        String[] collections = {"users", "attendance", "leaves", "subjects", "notifications", "audit_logs"};

        for (String colName : collections) {
            try {
                String filePath = backupPath + "/" + colName + ".json";
                MongoCollection<Document> collection = MongoDBConnection.getInstance()
                        .getDatabase().getCollection(colName);
                List<Document> docs = collection.find().into(new java.util.ArrayList<>());
                
                Files.write(Paths.get(filePath), docs.toString().getBytes());
                result.append("  ✓ ").append(colName).append(" (").append(docs.size()).append(" records)\n");
            } catch (Exception e) {
                result.append("  ✗ ").append(colName).append(" (error: ").append(e.getMessage()).append(")\n");
            }
        }

        result.append("\nBackup location: ").append(backupPath);
        return result.toString();
    }

    /**
     * Generate a statistics report (JSON).
     */
    public String generateStatisticsReport(String outputPath) throws IOException {
        MongoDBConnection conn = MongoDBConnection.getInstance();
        
        Document stats = new Document()
                .append("timestamp", System.currentTimeMillis())
                .append("totalUsers", conn.getDatabase().getCollection("users").countDocuments())
                .append("totalStudents", conn.getDatabase().getCollection("users")
                        .countDocuments(new org.bson.Document("role", "STUDENT")))
                .append("totalFaculty", conn.getDatabase().getCollection("users")
                        .countDocuments(new org.bson.Document("role", "FACULTY")))
                .append("totalAttendanceRecords", conn.getDatabase().getCollection("attendance").countDocuments())
                .append("totalLeaveRequests", conn.getDatabase().getCollection("leaves").countDocuments())
                .append("totalNotifications", conn.getDatabase().getCollection("notifications").countDocuments());

        Files.write(Paths.get(outputPath), stats.toJson().getBytes());
        return "Statistics report exported to " + outputPath;
    }
}
