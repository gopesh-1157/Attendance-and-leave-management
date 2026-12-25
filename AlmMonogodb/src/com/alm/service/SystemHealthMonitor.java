package com.alm.service;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoDatabase;
import org.bson.Document;

import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.OperatingSystemMXBean;
import java.lang.management.RuntimeMXBean;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * SystemHealthMonitor — real-time system health and statistics for the Admin dashboard.
 *
 * ── What it provides ──────────────────────────────────────────────────────
 *  1. DB connectivity check      — is MongoDB reachable?
 *  2. Collection document counts — how many records in each collection?
 *  3. JVM memory usage           — heap used vs max
 *  4. Application uptime         — how long has the app been running?
 *  5. System load                — CPU load average
 *  6. Collection growth rates    — documents added today vs yesterday
 *
 * ── Usage ─────────────────────────────────────────────────────────────────
 *   SystemHealthMonitor monitor = new SystemHealthMonitor();
 *
 *   // Full health report (for admin dashboard panel)
 *   Document health = monitor.getFullReport();
 *
 *   // Quick DB connectivity check (for status bar icon)
 *   boolean ok = monitor.isDatabaseHealthy();
 *
 *   // Collection stats only (for the DB statistics table)
 *   Document stats = monitor.getCollectionStats();
 *
 *   // JVM and system metrics
 *   Document jvm = monitor.getJvmMetrics();
 */
public class SystemHealthMonitor {

    private static final String[] TRACKED_COLLECTIONS = {
        "users", "attendance", "leave_requests", "leave_balances",
        "leave_fines", "marks", "subjects", "notifications",
        "audit_logs", "timetable", "semester_gpa"
    };

    private static final DateTimeFormatter DT_FMT =
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss").withZone(ZoneId.systemDefault());

    // ── DB health ─────────────────────────────────────────────────────────────

    /**
     * Performs a lightweight ping to verify MongoDB is reachable.
     *
     * @return true if the database responds within 3 seconds.
     */
    public boolean isDatabaseHealthy() {
        try {
            MongoDatabase db = MongoDBConnection.getInstance().getDatabase();
            db.runCommand(new Document("ping", 1));
            return true;
        } catch (Exception e) {
            System.err.println("[SystemHealthMonitor] DB ping failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Returns database connection info and ping latency.
     *
     * Result: {
     *   status     : "HEALTHY" | "UNREACHABLE",
     *   latencyMs  : long,
     *   dbName     : String,
     *   checkedAt  : String   // "10-05-2026 07:15:00"
     * }
     */
    public Document getDatabaseStatus() {
        long start = System.currentTimeMillis();
        boolean ok = isDatabaseHealthy();
        long latency = System.currentTimeMillis() - start;

        String dbName = "unknown";
        try { dbName = MongoDBConnection.getInstance().getDatabase().getName(); }
        catch (Exception ignored) {}

        return new Document("status",    ok ? "HEALTHY" : "UNREACHABLE")
                .append("latencyMs",     latency)
                .append("dbName",        dbName)
                .append("checkedAt",     DT_FMT.format(Instant.now()));
    }

    // ── Collection statistics ─────────────────────────────────────────────────

    /**
     * Returns document counts for all tracked collections.
     *
     * Result: {
     *   users              : 350,
     *   attendance         : 45200,
     *   leave_requests     : 1280,
     *   ...
     *   totalDocuments     : 47150,
     *   collectionCount    : 11,
     *   generatedAt        : "10-05-2026 07:15:00"
     * }
     */
    public Document getCollectionStats() {
        MongoDatabase db = MongoDBConnection.getInstance().getDatabase();
        Document stats = new Document();
        long total = 0;

        for (String colName : TRACKED_COLLECTIONS) {
            try {
                long count = db.getCollection(colName).countDocuments();
                stats.append(colName, count);
                total += count;
            } catch (Exception e) {
                stats.append(colName, -1L); // -1 signals error
            }
        }

        stats.append("totalDocuments",  total);
        stats.append("collectionCount", TRACKED_COLLECTIONS.length);
        stats.append("generatedAt",     DT_FMT.format(Instant.now()));
        return stats;
    }

    /**
     * Returns today's new document counts vs yesterday's (growth indicators).
     *
     * Compares documents with createdAt / submittedAt in the last 24h vs prior 24h.
     *
     * Result: {
     *   users           : { today:3,   yesterday:1 },
     *   leave_requests  : { today:12,  yesterday:8 },
     *   attendance      : { today:480, yesterday:0 },
     *   notifications   : { today:52,  yesterday:30 }
     * }
     */
    public Document getGrowthStats() {
        MongoDatabase db = MongoDBConnection.getInstance().getDatabase();
        long now          = System.currentTimeMillis();
        long todayStart   = now - 24 * 3600_000L;
        long yesterdayStart = now - 48 * 3600_000L;

        // Collection → timestamp field mapping
        Map<String, String> colTimestampField = new LinkedHashMap<>();
        colTimestampField.put("users",         "createdAt");
        colTimestampField.put("leave_requests","submittedAt");
        colTimestampField.put("notifications", "createdAt");
        colTimestampField.put("audit_logs",    "performedAt");

        Document growth = new Document();

        for (Map.Entry<String, String> entry : colTimestampField.entrySet()) {
            String col   = entry.getKey();
            String field = entry.getValue();
            try {
                long todayCount = db.getCollection(col).countDocuments(
                        new Document(field, new Document("$gte", todayStart)));
                long yesterdayCount = db.getCollection(col).countDocuments(
                        new Document(field, new Document("$gte", yesterdayStart)
                                                              .append("$lt", todayStart)));
                growth.append(col, new Document("today", todayCount)
                        .append("yesterday", yesterdayCount)
                        .append("change", todayCount - yesterdayCount));
            } catch (Exception e) {
                growth.append(col, new Document("error", e.getMessage()));
            }
        }

        growth.append("generatedAt", DT_FMT.format(Instant.now()));
        return growth;
    }

    // ── JVM metrics ───────────────────────────────────────────────────────────

    /**
     * Returns JVM memory, uptime, and CPU metrics.
     *
     * Result: {
     *   heapUsedMB   : 128,
     *   heapMaxMB    : 512,
     *   heapUsedPct  : 25.0,
     *   uptimeSeconds: 3600,
     *   uptimeHuman  : "1h 0m",
     *   javaVersion  : "23.0.1",
     *   cpuLoad      : 0.18,       // 0.0–1.0  (-1.0 if unavailable)
     *   availableProcessors: 8,
     *   startedAt    : "10-05-2026 06:15:00"
     * }
     */
    public Document getJvmMetrics() {
        MemoryMXBean        mem     = ManagementFactory.getMemoryMXBean();
        RuntimeMXBean       runtime = ManagementFactory.getRuntimeMXBean();
        OperatingSystemMXBean os    = ManagementFactory.getOperatingSystemMXBean();

        long heapUsed = mem.getHeapMemoryUsage().getUsed()    / (1024 * 1024);
        long heapMax  = mem.getHeapMemoryUsage().getMax()     / (1024 * 1024);
        double heapPct = heapMax > 0 ? Math.round((heapUsed * 100.0 / heapMax) * 10.0) / 10.0 : 0;

        long uptimeSec = runtime.getUptime() / 1000;
        long hours  = uptimeSec / 3600;
        long minutes = (uptimeSec % 3600) / 60;
        String uptimeHuman = (hours > 0 ? hours + "h " : "") + minutes + "m";

        double cpuLoad = -1.0;
        try {
            // Available on HotSpot JVM
            cpuLoad = ((com.sun.management.OperatingSystemMXBean) os).getProcessCpuLoad();
            cpuLoad = Math.round(cpuLoad * 1000.0) / 1000.0;
        } catch (Exception ignored) {}

        long startEpoch = System.currentTimeMillis() - runtime.getUptime();

        return new Document("heapUsedMB",           heapUsed)
                .append("heapMaxMB",                heapMax)
                .append("heapUsedPct",              heapPct)
                .append("uptimeSeconds",            uptimeSec)
                .append("uptimeHuman",              uptimeHuman)
                .append("javaVersion",              System.getProperty("java.version", "unknown"))
                .append("cpuLoad",                  cpuLoad)
                .append("availableProcessors",      os.getAvailableProcessors())
                .append("startedAt",                DT_FMT.format(Instant.ofEpochMilli(startEpoch)))
                .append("generatedAt",              DT_FMT.format(Instant.now()));
    }

    // ── Full health report ────────────────────────────────────────────────────

    /**
     * Returns a complete health report — combines DB status, collection stats,
     * growth stats, and JVM metrics in one Document.
     *
     * Designed to populate the Admin Dashboard's "System Health" panel.
     *
     * Result: {
     *   database        : { status:"HEALTHY", latencyMs:3, ... },
     *   collections     : { users:350, attendance:45200, ... },
     *   growth          : { users:{today:3, yesterday:1}, ... },
     *   jvm             : { heapUsedMB:128, uptimeHuman:"2h 5m", ... },
     *   overallStatus   : "HEALTHY" | "DEGRADED" | "CRITICAL",
     *   generatedAt     : "10-05-2026 07:15:00"
     * }
     */
    public Document getFullReport() {
        Document dbStatus     = getDatabaseStatus();
        Document collections  = getCollectionStats();
        Document growth       = getGrowthStats();
        Document jvm          = getJvmMetrics();

        // Determine overall status
        boolean dbOk    = "HEALTHY".equals(dbStatus.getString("status"));
        double  heap    = jvm.getDouble("heapUsedPct") != null
                        ? jvm.getDouble("heapUsedPct") : 0;
        String overall  = !dbOk          ? "CRITICAL"
                        : heap > 90      ? "CRITICAL"
                        : heap > 75      ? "DEGRADED"
                        : "HEALTHY";

        return new Document("database",      dbStatus)
                .append("collections",       collections)
                .append("growth",            growth)
                .append("jvm",               jvm)
                .append("overallStatus",     overall)
                .append("generatedAt",       DT_FMT.format(Instant.now()));
    }

    /**
     * Returns a compact one-line status string for the status bar.
     * E.g.: "✅ DB: 3ms | Heap: 128/512 MB (25%) | Uptime: 2h 5m"
     */
    public String getStatusBarText() {
        Document db  = getDatabaseStatus();
        Document jvm = getJvmMetrics();

        boolean dbOk = "HEALTHY".equals(db.getString("status"));
        String icon  = dbOk ? "✅" : "❌";

        return String.format("%s DB: %dms  |  Heap: %d/%d MB (%.0f%%)  |  Uptime: %s",
                icon,
                db.getLong("latencyMs") != null ? db.getLong("latencyMs") : 0,
                jvm.getLong("heapUsedMB") != null ? jvm.getLong("heapUsedMB") : 0,
                jvm.getLong("heapMaxMB")  != null ? jvm.getLong("heapMaxMB")  : 0,
                jvm.getDouble("heapUsedPct") != null ? jvm.getDouble("heapUsedPct") : 0.0,
                jvm.getString("uptimeHuman") != null ? jvm.getString("uptimeHuman") : "?");
    }
}
