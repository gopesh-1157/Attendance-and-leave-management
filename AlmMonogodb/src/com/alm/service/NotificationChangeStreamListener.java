package com.alm.service;

import com.alm.db.MongoDBConnection;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.changestream.ChangeStreamDocument;
import com.mongodb.client.model.changestream.OperationType;
import org.bson.Document;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * NotificationChangeStreamListener — Real-time notification triggers using MongoDB Change Streams.
 *
 * This listener monitors the notifications collection in real-time and triggers callbacks
 * when notifications are created, updated, or deleted. Uses MongoDB's built-in Change Streams
 * feature for efficient real-time monitoring.
 *
 * ── Trigger types ──────────────────────────────────────────────────────────
 *  INSERT   — New notification created
 *  UPDATE   — Notification marked as read or modified
 *  DELETE   — Notification deleted/archived
 *  REPLACE  — Notification replaced (rare)
 *
 * ── Usage ──────────────────────────────────────────────────────────────────
 *
 *  NotificationChangeStreamListener listener = new NotificationChangeStreamListener();
 *  
 *  listener.onInsert(doc -> {
 *      System.out.println("New notification: " + doc.getString("message"));
 *  });
 *  
 *  listener.onUpdate(doc -> {
 *      if (doc.getBoolean("isRead", false)) {
 *          System.out.println("Notification marked as read");
 *      }
 *  });
 *  
 *  listener.start();
 *  // ... application runs ...
 *  listener.stop();
 */
public class NotificationChangeStreamListener {

    private final MongoCollection<Document> notifCollection;
    private final ExecutorService executor;
    
    private Consumer<Document> onInsertCallback;
    private Consumer<Document> onUpdateCallback;
    private Consumer<Document> onDeleteCallback;
    private Consumer<Exception> onErrorCallback;
    
    private volatile boolean isRunning = false;
    private Thread listenerThread;

    public NotificationChangeStreamListener() {
        this.notifCollection = MongoDBConnection.getInstance()
                .getDatabase()
                .getCollection("notifications");
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "NotificationChangeStreamListener");
            t.setDaemon(true);
            return t;
        });
    }

    // ══════════════════════════════════════════════════════════════════════════
    // TRIGGER EVENT REGISTRATION
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * TRIGGER: Register callback for INSERT events (new notifications).
     *
     * @param callback  Consumer accepting the new notification document.
     */
    public NotificationChangeStreamListener onInsert(Consumer<Document> callback) {
        this.onInsertCallback = callback;
        return this;
    }

    /**
     * TRIGGER: Register callback for UPDATE events (modifications).
     *
     * @param callback  Consumer accepting the updated notification document.
     */
    public NotificationChangeStreamListener onUpdate(Consumer<Document> callback) {
        this.onUpdateCallback = callback;
        return this;
    }

    /**
     * TRIGGER: Register callback for DELETE events (removal).
     *
     * @param callback  Consumer accepting the deleted notification document.
     */
    public NotificationChangeStreamListener onDelete(Consumer<Document> callback) {
        this.onDeleteCallback = callback;
        return this;
    }

    /**
     * TRIGGER: Register callback for errors during stream monitoring.
     *
     * @param callback  Consumer accepting the exception.
     */
    public NotificationChangeStreamListener onError(Consumer<Exception> callback) {
        this.onErrorCallback = callback;
        return this;
    }

    // ══════════════════════════════════════════════════════════════════════════
    // LIFECYCLE
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Start listening to the notifications collection for changes.
     * Runs on a background thread.
     */
    public synchronized void start() {
        if (isRunning) return;
        isRunning = true;
        
        listenerThread = new Thread(() -> {
            try {
                listenToChanges();
            } catch (Exception e) {
                handleError(e);
            }
        }, "NotificationChangeStreamListener");
        listenerThread.setDaemon(true);
        listenerThread.start();
        
        System.out.println("[NotificationChangeStreamListener] Started");
    }

    /**
     * Stop listening to changes.
     */
    public synchronized void stop() {
        if (!isRunning) return;
        isRunning = false;
        
        if (listenerThread != null) {
            listenerThread.interrupt();
        }
        
        executor.shutdown();
        System.out.println("[NotificationChangeStreamListener] Stopped");
    }

    // ══════════════════════════════════════════════════════════════════════════
    // INTERNAL: Change stream monitoring
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Internal method that monitors the collection for changes.
     */
    private void listenToChanges() {
        var changeStream = notifCollection.watch();
        try {
            for (ChangeStreamDocument<Document> change : changeStream) {
                if (!isRunning) break;
                
                OperationType opType = change.getOperationType();
                
                switch (opType) {
                    case INSERT -> {
                        Document fullDocument = change.getFullDocument();
                        if (fullDocument != null && onInsertCallback != null) {
                            executor.execute(() -> {
                                try {
                                    onInsertCallback.accept(fullDocument);
                                } catch (Exception e) {
                                    handleError(e);
                                }
                            });
                        }
                    }
                    case UPDATE -> {
                        Document fullDocument = change.getFullDocument();
                        if (fullDocument != null && onUpdateCallback != null) {
                            executor.execute(() -> {
                                try {
                                    onUpdateCallback.accept(fullDocument);
                                } catch (Exception e) {
                                    handleError(e);
                                }
                            });
                        }
                    }
                    case DELETE -> {
                        var documentKeyBson = change.getDocumentKey();
                        if (documentKeyBson != null && onDeleteCallback != null) {
                            executor.execute(() -> {
                                try {
                                    Document documentKey = new Document(documentKeyBson);
                                    onDeleteCallback.accept(documentKey);
                                } catch (Exception e) {
                                    handleError(e);
                                }
                            });
                        }
                    }
                    case INVALIDATE, REPLACE, DROP, DROP_DATABASE, RENAME, OTHER -> {
                        // Handle other operations if needed
                    }
                }
            }
        } catch (Exception e) {
            if (isRunning) {
                handleError(e);
            }
        }
    }

    private void handleError(Exception e) {
        if (onErrorCallback != null) {
            try {
                onErrorCallback.accept(e);
            } catch (Exception callbackError) {
                System.err.println("[NotificationChangeStreamListener] Callback error: " + 
                    callbackError.getMessage());
            }
        } else {
            System.err.println("[NotificationChangeStreamListener] Error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // ══════════════════════════════════════════════════════════════════════════
    // HELPER: Filter changes by user
    // ══════════════════════════════════════════════════════════════════════════

    /**
     * Listen to changes for a specific user only.
     * Creates a filtered listener.
     *
     * @param userId  Target user's ObjectId hex string.
     * @return  New filtered listener instance.
     */
    public NotificationChangeStreamListener filterByUser(String userId) {
        NotificationChangeStreamListener filtered = new NotificationChangeStreamListener();
        
        this.onInsert(doc -> {
            if (userId.equals(doc.getString("userId")) && filtered.onInsertCallback != null) {
                filtered.onInsertCallback.accept(doc);
            }
        });
        
        this.onUpdate(doc -> {
            if (userId.equals(doc.getString("userId")) && filtered.onUpdateCallback != null) {
                filtered.onUpdateCallback.accept(doc);
            }
        });
        
        return filtered;
    }

    /**
     * Listen to changes for a specific notification type only.
     *
     * @param type  Notification type (LEAVE, MARKS, ATTENDANCE, ANNOUNCEMENT, FINE).
     * @return  New filtered listener instance.
     */
    public NotificationChangeStreamListener filterByType(String type) {
        NotificationChangeStreamListener filtered = new NotificationChangeStreamListener();
        
        this.onInsert(doc -> {
            if (type.equals(doc.getString("type")) && filtered.onInsertCallback != null) {
                filtered.onInsertCallback.accept(doc);
            }
        });
        
        this.onUpdate(doc -> {
            if (type.equals(doc.getString("type")) && filtered.onUpdateCallback != null) {
                filtered.onUpdateCallback.accept(doc);
            }
        });
        
        return filtered;
    }
}
