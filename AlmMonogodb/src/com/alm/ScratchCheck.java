package com.alm;

import com.alm.dao.AttendanceDAO;
import com.alm.dao.UserDAO;
import com.alm.db.MongoDBConnection;
import com.alm.model.User;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.Filters;
import org.bson.Document;

import java.util.ArrayList;
import java.util.List;

/**
 * Seeds OD attendance records for test students so the pie chart shows the OD slice.
 */
public class ScratchCheck {
    private static final String[] SUBJECTS = {"CS3301","CS3302","CS3303","CS3304","CS3311","CS3312"};
    private static final int[]    PERIODS  = {1, 3, 5, 2, 4, 6};

    public static void main(String[] args) {
        try {
            MongoDBConnection.getInstance();
            UserDAO       userDAO  = new UserDAO();
            AttendanceDAO attDAO   = new AttendanceDAO();

            User raj = userDAO.findByUsername("FAC-CS-01");
            if (raj == null) { System.out.println("FAC-CS-01 not found!"); System.exit(1); }
            String rajId = raj.getId().toHexString();

            MongoCollection<Document> attCol = MongoDBConnection.getInstance()
                    .getDatabase().getCollection("attendance");

            // Students to give OD records
            String[][] targets = {
                {"21CS001", "8"},    // 8 OD periods
                {"21CS002", "6"},
                {"21CS003", "4"},
                {"21CS051", "10"},
                {"21CS052", "5"},
            };

            // OD dates in AY 2025-26 (tech fests / events)
            String[][] odEvents = {
                {"2025-08-14", "1"},  // Independence Day event
                {"2025-08-14", "3"},
                {"2025-09-05", "2"},  // Teachers Day event
                {"2025-09-05", "4"},
                {"2025-10-01", "1"},  // Tech Symposium
                {"2025-10-01", "3"},
                {"2025-10-01", "5"},
                {"2025-11-12", "2"},  // Cultural Fest
                {"2025-11-12", "4"},
                {"2025-11-12", "6"},
            };

            List<Document> batch = new ArrayList<>();
            for (String[] target : targets) {
                User stu = userDAO.findByUsername(target[0]);
                if (stu == null) continue;
                String regNo = stu.getRegisterNumber() != null ? stu.getRegisterNumber() : stu.getUsername();
                int odCount  = Integer.parseInt(target[1]);

                for (int i = 0; i < Math.min(odCount, odEvents.length); i++) {
                    String date   = odEvents[i][0];
                    int    period = Integer.parseInt(odEvents[i][1]);
                    String subjId = SUBJECTS[period % SUBJECTS.length];

                    // Skip if already exists
                    long exists = attCol.countDocuments(Filters.and(
                            Filters.eq("studentId",    regNo),
                            Filters.eq("date",         date),
                            Filters.eq("periodNumber", period),
                            Filters.eq("status",       AttendanceDAO.STATUS_OD)));
                    if (exists > 0) continue;

                    // Remove any existing record for this slot so OD replaces it
                    attCol.deleteOne(Filters.and(
                            Filters.eq("studentId",    regNo),
                            Filters.eq("date",         date),
                            Filters.eq("periodNumber", period)));

                    batch.add(new Document("studentId",    regNo)
                            .append("subjectId",    subjId)
                            .append("date",         date)
                            .append("periodNumber", period)
                            .append("status",       AttendanceDAO.STATUS_OD)
                            .append("markedBy",     rajId)
                            .append("markedAt",     System.currentTimeMillis()));
                }
                System.out.println("Queued " + Math.min(odCount, odEvents.length) + " OD records for " + target[0]);
            }

            if (!batch.isEmpty()) {
                attDAO.bulkInsert(batch);
                System.out.println("✅  " + batch.size() + " OD records inserted.");
            } else {
                System.out.println("No new OD records needed (already seeded).");
            }

            // ── Verify counts ────────────────────────────────────────────────────
            System.out.println("\n=== OD Verification ===");
            for (String[] t : targets) {
                User stu = userDAO.findByUsername(t[0]);
                if (stu == null) continue;
                String regNo = stu.getRegisterNumber() != null ? stu.getRegisterNumber() : stu.getUsername();
                long odTotal = attCol.countDocuments(Filters.and(
                        Filters.eq("studentId", regNo),
                        Filters.eq("status", AttendanceDAO.STATUS_OD)));
                System.out.println(t[0] + " → OD records in DB: " + odTotal);
            }

        } catch (Exception e) {
            System.err.println("ERROR: " + e.getMessage());
            e.printStackTrace();
        }
        System.exit(0);
    }
}
