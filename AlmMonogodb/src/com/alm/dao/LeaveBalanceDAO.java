package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Updates;
import org.bson.Document;

/**
 * LeaveBalanceDAO — tracks per-student, per-semester leave quotas.
 *
 * Collection: leave_balances
 * Schema:
 * {
 *   studentId        : String,   // ObjectId hex
 *   academicYear     : String,   // "2024-25"
 *   semester         : int,
 *   casualTotal      : int,      // total casual days allowed (default 6)
 *   casualUsed       : int,      // approved casual days consumed
 *   sickTotal        : int,      // total sick days allowed (default 8)
 *   sickUsed         : int,
 *   odTotal          : int,      // total OD days allowed (default 6)
 *   odUsed           : int,
 *   emergencyTotal   : int,      // total emergency days allowed (default 3)
 *   emergencyUsed    : int,
 *   lastUpdatedAt    : long
 * }
 *
 * Quotas are institution-configurable. Defaults are set when a new student
 * semester record is first accessed (lazy initialisation).
 */
public class LeaveBalanceDAO {

    // ── Default quotas per semester ────────────────────────────────────────────
    public static final int DEFAULT_CASUAL_DAYS   = 6;
    public static final int DEFAULT_SICK_DAYS     = 8;
    public static final int DEFAULT_OD_DAYS       = 6;
    public static final int DEFAULT_EMERGENCY_DAYS= 3;

    private final MongoCollection<Document> col;

    public LeaveBalanceDAO() {
        col = MongoDBConnection.getInstance().getDatabase().getCollection("leave_balances");
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /**
     * Returns the balance record for a student + semester, creating a default
     * record if one doesn't exist yet (lazy initialisation).
     */
    public Document getOrCreate(String studentId, String academicYear, int semester) {
        Document doc = col.find(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("semester",     semester)
                )
        ).first();

        if (doc == null) {
            doc = new Document()
                    .append("studentId",       studentId)
                    .append("academicYear",    academicYear)
                    .append("semester",        semester)
                    .append("casualTotal",     DEFAULT_CASUAL_DAYS)
                    .append("casualUsed",      0)
                    .append("sickTotal",       DEFAULT_SICK_DAYS)
                    .append("sickUsed",        0)
                    .append("odTotal",         DEFAULT_OD_DAYS)
                    .append("odUsed",          0)
                    .append("emergencyTotal",  DEFAULT_EMERGENCY_DAYS)
                    .append("emergencyUsed",   0)
                    .append("lastUpdatedAt",   System.currentTimeMillis());
            col.insertOne(doc);
        }
        return doc;
    }

    /**
     * Checks whether a student has sufficient balance for a leave request.
     *
     * @param studentId    ObjectId hex.
     * @param academicYear e.g. "2024-25".
     * @param semester     1–8.
     * @param leaveType    "CASUAL" | "SICK" | "OD" | "EMERGENCY".
     * @param days         Number of days requested.
     * @return             null if balance is sufficient; human-readable error message otherwise.
     */
    public String checkBalance(String studentId, String academicYear,
                                int semester, String leaveType, int days) {
        Document bal = getOrCreate(studentId, academicYear, semester);

        switch (leaveType.toUpperCase()) {
            case "CASUAL": {
                int remaining = bal.getInteger("casualTotal", DEFAULT_CASUAL_DAYS)
                              - bal.getInteger("casualUsed",  0);
                if (days > remaining)
                    return String.format("Insufficient casual leave balance. Remaining: %d day(s), requested: %d.", remaining, days);
                break;
            }
            case "SICK": {
                int remaining = bal.getInteger("sickTotal", DEFAULT_SICK_DAYS)
                              - bal.getInteger("sickUsed",  0);
                if (days > remaining)
                    return String.format("Insufficient sick leave balance. Remaining: %d day(s), requested: %d.", remaining, days);
                break;
            }
            case "OD": {
                int remaining = bal.getInteger("odTotal", DEFAULT_OD_DAYS)
                              - bal.getInteger("odUsed",   0);
                if (days > remaining)
                    return String.format("Insufficient OD balance. Remaining: %d day(s), requested: %d.", remaining, days);
                break;
            }
            case "EMERGENCY": {
                int remaining = bal.getInteger("emergencyTotal", DEFAULT_EMERGENCY_DAYS)
                              - bal.getInteger("emergencyUsed",  0);
                if (days > remaining)
                    return String.format("Insufficient emergency leave balance. Remaining: %d day(s), requested: %d.", remaining, days);
                break;
            }
            // PERSONAL and EARNED have no hard quota — always allow
        }
        return null; // OK
    }

    // ── Write ─────────────────────────────────────────────────────────────────

    /**
     * Deducts approved leave days from the balance.
     * Call this when a leave request is finally APPROVED by HOD.
     *
     * @param studentId    ObjectId hex.
     * @param academicYear e.g. "2024-25".
     * @param semester     1–8.
     * @param leaveType    "CASUAL" | "SICK" | "OD" | "EMERGENCY".
     * @param days         Number of approved days to deduct.
     */
    public void deductBalance(String studentId, String academicYear,
                               int semester, String leaveType, int days) {
        getOrCreate(studentId, academicYear, semester); // ensure record exists

        String field;
        switch (leaveType.toUpperCase()) {
            case "CASUAL":    field = "casualUsed";    break;
            case "SICK":      field = "sickUsed";      break;
            case "OD":        field = "odUsed";        break;
            case "EMERGENCY": field = "emergencyUsed"; break;
            default: return; // PERSONAL/EARNED — no quota to deduct
        }

        col.updateOne(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("semester",     semester)
                ),
                Updates.combine(
                        Updates.inc(field,            days),
                        Updates.set("lastUpdatedAt", System.currentTimeMillis())
                )
        );
    }

    /**
     * Restores balance when a leave is rejected or cancelled after approval.
     * Mirrors deductBalance but in reverse.
     */
    public void restoreBalance(String studentId, String academicYear,
                                int semester, String leaveType, int days) {
        String field;
        switch (leaveType.toUpperCase()) {
            case "CASUAL":    field = "casualUsed";    break;
            case "SICK":      field = "sickUsed";      break;
            case "OD":        field = "odUsed";        break;
            case "EMERGENCY": field = "emergencyUsed"; break;
            default: return;
        }

        col.updateOne(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("semester",     semester)
                ),
                Updates.combine(
                        Updates.inc(field,            -days),
                        Updates.set("lastUpdatedAt", System.currentTimeMillis())
                )
        );
    }

    /**
     * Returns a human-readable balance summary for display in the student dashboard.
     * Format: "Casual: 4/6  ·  Sick: 6/8  ·  OD: 5/6  ·  Emergency: 2/3"
     */
    public String balanceSummary(String studentId, String academicYear, int semester) {
        Document bal = getOrCreate(studentId, academicYear, semester);
        return String.format(
                "Casual: %d/%d  ·  Sick: %d/%d  ·  OD: %d/%d  ·  Emergency: %d/%d",
                bal.getInteger("casualTotal",    DEFAULT_CASUAL_DAYS)    - bal.getInteger("casualUsed",    0),
                bal.getInteger("casualTotal",    DEFAULT_CASUAL_DAYS),
                bal.getInteger("sickTotal",      DEFAULT_SICK_DAYS)      - bal.getInteger("sickUsed",      0),
                bal.getInteger("sickTotal",      DEFAULT_SICK_DAYS),
                bal.getInteger("odTotal",        DEFAULT_OD_DAYS)        - bal.getInteger("odUsed",        0),
                bal.getInteger("odTotal",        DEFAULT_OD_DAYS),
                bal.getInteger("emergencyTotal", DEFAULT_EMERGENCY_DAYS) - bal.getInteger("emergencyUsed", 0),
                bal.getInteger("emergencyTotal", DEFAULT_EMERGENCY_DAYS)
        );
    }

    /**
     * Updates total quota (admin setting change).
     * E.g. when institution decides to grant extra sick days.
     */
    public void setQuota(String studentId, String academicYear, int semester,
                          String leaveType, int newTotal) {
        String field;
        switch (leaveType.toUpperCase()) {
            case "CASUAL":    field = "casualTotal";    break;
            case "SICK":      field = "sickTotal";      break;
            case "OD":        field = "odTotal";        break;
            case "EMERGENCY": field = "emergencyTotal"; break;
            default: throw new IllegalArgumentException("Unknown leave type: " + leaveType);
        }
        getOrCreate(studentId, academicYear, semester);
        col.updateOne(
                Filters.and(
                        Filters.eq("studentId",    studentId),
                        Filters.eq("academicYear", academicYear),
                        Filters.eq("semester",     semester)
                ),
                Updates.combine(
                        Updates.set(field, newTotal),
                        Updates.set("lastUpdatedAt", System.currentTimeMillis())
                )
        );
    }
}