package com.alm;

import com.alm.controller.AuthController;
import com.alm.db.MongoDBConnection;
import com.alm.model.User;

public class LoginTest {
    public static void main(String[] args) {
        try {
            // Force connection
            MongoDBConnection.getInstance();
            
            String username = "21cs002"; // based on DBSeeder
            String password = "21CS002"; // based on DBSeeder
            
            System.out.println("Trying login with Username: " + username + " and Password: " + password);
            User user = AuthController.loginByUsername(username, password);
            
            if (user != null) {
                System.out.println("SUCCESS: Logged in as " + user.getName());
            } else {
                System.out.println("FAILURE: Login failed.");
                // Try to find why
                com.alm.dao.UserDAO dao = new com.alm.dao.UserDAO();
                User found = dao.findByUsername(username);
                if (found == null) {
                    System.out.println("REASON: User not found in DB.");
                    System.out.println("Listing first 5 users in DB:");
                    for (User u : dao.findAllActive()) {
                         System.out.println(" - " + u.getUsername() + " | " + u.getRegisterNumber());
                         if (u.getUsername().equalsIgnoreCase(username)) {
                             System.out.println("   (Potential match found with different case: " + u.getUsername() + ")");
                         }
                    }
                } else {
                    System.out.println("REASON: Password hash mismatch.");
                    System.out.println("Input password hash: " + AuthController.sha256(password));
                    System.out.println("Stored password hash: " + found.getPasswordHash());
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            MongoDBConnection.getInstance().close();
        }
    }
}
