package com.alm.dao;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoCursor;
import com.mongodb.client.model.Filters;
import com.mongodb.client.model.Sorts;
import org.bson.Document;

import java.util.ArrayList;
import java.util.List;

/**
 * AuditLogDAO — append-only log of every significant state change in the system.
 *
 * Collection: audit_logs
 * Schema:
 * {
 *   entityType  : String,  // "LEAVE" | "MARKS" | "ATTENDANCE" | "USER"
 *   entityId    : String,  // ObjectId hex of the changed document
 *   action      : String,  // e.g. "STATUS_CHANGED", "CREATED", "CORRECTED"
 *   fromValue   : String,  // previous value (status, marks, etc.)
 *   toValue     : String,  // new value
 *   performedBy : String,  // userId hex of the actor
 *   performedAt : long,    // epoch ms
 *   remarks     : String,  // optional extra context
 *   ipAddress   : String   // optional — populate from session if available
 * }
 *
 * This collection should NEVER be updated or deleted — only inserted.
 * Use a MongoDB TTL index of 365 days for automatic archival if needed.
 */
public class AuditLogDAO {

    public static final String ENTITY_LEAVE      = "LEAVE";
    public static final String ENTITY_MARKS      = "MARKS";
    public static final String ENTITY_ATTENDANCE = "ATTENDANCE";
    public static final String ENTITY_USER       = "USER";
    public static final String ENTITY_FINE       = "FINE";

    public static final String ACTION_CREATED        = "CREATED";
    public static final String ACTION_STATUS_CHANGED = "STATUS_CHANGED";
    public static final String ACTION_CORRECTED      = "CORRECTED";
    public static final String ACTION_PUBLISHED      = "PUBLISHED";
    public static final String ACTION_REOPENED       = "REOPENED";
    public static final String ACTION_FINE_PAID      = "FINE_PAID";
    public static final String ACTION_LOGIN          = "LOGIN";
    public static final String ACTION_LOGOUT         = "LOGOUT";
    public static final String ACTION_PWD_CHANGED    = "PASSWORD_CHANGED";

    private final MongoCollection<Document> col;

    public AuditLogDAO() {
        col = MongoDBConnection.getInstance().getDatabase().getCollection("audit_logs");
    }

    // ── Write ─────────────────────────────────────────────────────────────────

    /**
     * Records a state change on any entity.
     *
     * @param entityType  One of the ENTITY_* constants.
     * @param entityId    ObjectId hex of the affected document.
     * @param action      One of the ACTION_* constants.
     * @param fromValue   Previous value (status string, marks value, etc.) — null if N/A.
     * @param toValue     New value.
     * @param performedBy userId of the actor.
     * @param remarks     Optional extra context (rejection reason, correction note, etc.).
     */
    public void log(String entityType, String entityId, String action,
                    String fromValue, String toValue,
                    String performedBy, String remarks) {
        Document doc = new Document()
                .append("entityType",  entityType)
                .append("entityId",    entityId)
                .append("action",      action)
                .append("fromValue",   fromValue != null ? fromValue : "")
                .append("toValue",     toValue   != null ? toValue   : "")
                .append("performedBy", performedBy)
                .append("performedAt", System.currentTimeMillis())
                .append("remarks",     remarks != null ? remarks : "");
        col.insertOne(doc);
    }

    /** Convenience overload without remarks. */
    public void log(String entityType, String entityId, String action,
                    String fromValue, String toValue, String performedBy) {
        log(entityType, entityId, action, fromValue, toValue, performedBy, null);
    }

    // ── Read ──────────────────────────────────────────────────────────────────

    /**
     * Returns the audit trail for a specific entity (e.g. one leave request),
     * newest first.
     */
    public List<Document> findForEntity(String entityType, String entityId) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.and(
                        Filters.eq("entityType", entityType),
                        Filters.eq("entityId",   entityId)
                )
        ).sort(Sorts.descending("performedAt")).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns all actions performed by a specific user, newest first.
     * Useful for the admin's "user activity" view.
     */
    public List<Document> findByUser(String userId, int limit) {
        List<Document> list = new ArrayList<>();
        try (MongoCursor<Document> cur = col.find(
                Filters.eq("performedBy", userId)
        ).sort(Sorts.descending("performedAt")).limit(limit).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns recent audit events across all entities, optionally filtered
     * by entityType. Useful for the HOD/Principal "activity feed" panel.
     *
     * @param entityType  Filter by entity type, or null for all.
     * @param limit       Max records to return.
     */
    public List<Document> findRecent(String entityType, int limit) {
        List<Document> list = new ArrayList<>();
        var filter = entityType != null
                ? Filters.eq("entityType", entityType)
                : new Document();
        try (MongoCursor<Document> cur = col.find(filter)
                .sort(Sorts.descending("performedAt"))
                .limit(limit).iterator()) {
            while (cur.hasNext()) list.add(cur.next());
        }
        return list;
    }

    /**
     * Returns the count of a specific action in the last N milliseconds.
     * Useful for rate-limiting (e.g. detect brute-force logins).
     */
    public long countRecentAction(String action, String performedBy, long withinMs) {
        long since = System.currentTimeMillis() - withinMs;
        return col.countDocuments(
                Filters.and(
                        Filters.eq("action",      action),
                        Filters.eq("performedBy", performedBy),
                        Filters.gte("performedAt", since)
                )
        );
    }
}