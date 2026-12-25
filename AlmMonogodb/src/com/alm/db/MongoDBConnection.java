package com.alm.db;

import com.mongodb.client.MongoClient;
import com.mongodb.client.MongoClients;
import com.mongodb.client.MongoDatabase;

/**
 * Singleton MongoDB connection manager.
 * Reuse the same MongoClient across the whole app.
 *
 * ── Configuration (checked in order) ─────────────────────────────────────────
 *  Connection URI:
 *    1. System property: -Dalm.mongo.uri=mongodb://...
 *    2. Environment variable: ALM_MONGO_URI
 *    3. Fallback: mongodb://localhost:27017
 *
 *  Database name:
 *    1. System property: -Dalm.db.name=MyDb
 *    2. Environment variable: ALM_DB_NAME
 *    3. Fallback: Almdb
 */
public class MongoDBConnection {

    private static final String DEFAULT_URI     = "mongodb://localhost:27017";
    private static final String DEFAULT_DB_NAME = "Almdb";

    private static MongoDBConnection instance;
    private final MongoClient    client;
    private final MongoDatabase  database;

    private MongoDBConnection() {
        String uri    = resolveConfig("alm.mongo.uri", "ALM_MONGO_URI", DEFAULT_URI);
        String dbName = resolveConfig("alm.db.name",   "ALM_DB_NAME",  DEFAULT_DB_NAME);

        client   = MongoClients.create(uri);
        database = client.getDatabase(dbName);
        System.out.println("[DB] Connected to MongoDB: " + dbName + " @ " + uri);
    }

    public static synchronized MongoDBConnection getInstance() {
        if (instance == null) instance = new MongoDBConnection();
        return instance;
    }

    public MongoDatabase getDatabase() { return database; }

    public void close() {
        if (client != null) {
            client.close();
            System.out.println("[DB] MongoDB connection closed.");
        }
    }

    /**
     * Resolves a configuration value: system property → env var → fallback.
     */
    private static String resolveConfig(String sysProp, String envVar, String fallback) {
        String val = System.getProperty(sysProp);
        if (val != null && !val.isBlank()) return val;
        val = System.getenv(envVar);
        if (val != null && !val.isBlank()) return val;
        return fallback;
    }
}