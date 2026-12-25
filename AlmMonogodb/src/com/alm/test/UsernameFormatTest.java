package com.alm.test;

import com.alm.dao.UserDAO;
import com.alm.model.User;

/**
 * Simple test to verify new username format generation and validation
 */
public class UsernameFormatTest {
    
    public static void main(String[] args) {
        System.out.println("=== Username Format Test ===");
        
        // Test student username generation
        String student1 = User.generateStudentUsername("2021", "CS", 1);
        String student2 = User.generateStudentUsername("2022", "IT", 45);
        String student3 = User.generateStudentUsername("2023", "EC", 210);
        
        System.out.println("Student Usernames:");
        System.out.println("  " + student1 + " (expected: 21CS001)");
        System.out.println("  " + student2 + " (expected: 22IT045)");
        System.out.println("  " + student3 + " (expected: 23EC210)");
        
        // Test faculty username generation
        String faculty1 = User.generateFacultyUsername("CS", 1);
        String faculty2 = User.generateFacultyUsername("IT", 12);
        String faculty3 = User.generateFacultyUsername("EC", 5);
        
        System.out.println("\nFaculty Usernames:");
        System.out.println("  " + faculty1 + " (expected: FAC-CS-01)");
        System.out.println("  " + faculty2 + " (expected: FAC-IT-12)");
        System.out.println("  " + faculty3 + " (expected: FAC-EC-05)");
        
        // Test HOD username generation
        String hod1 = User.generateHodUsername("CS");
        String hod2 = User.generateHodUsername("IT");
        
        System.out.println("\nHOD Usernames:");
        System.out.println("  " + hod1 + " (expected: HOD-CS)");
        System.out.println("  " + hod2 + " (expected: HOD-IT)");
        
        // Test admin/principal usernames
        System.out.println("\nSpecial Usernames:");
        System.out.println("  Admin: " + User.generateAdminUsername() + " (expected: admin)");
        System.out.println("  Principal: " + User.generatePrincipalUsername() + " (expected: principal)");
        
        // Test validation (without DB connection)
        System.out.println("\n=== Format Validation ===");
        UserDAO dao = new UserDAO();
        
        System.out.println("Student format validation:");
        System.out.println("  21CS001: " + dao.isValidUsernameFormat("21CS001", "STUDENT"));
        System.out.println("  22IT045: " + dao.isValidUsernameFormat("22IT045", "STUDENT"));
        System.out.println("  invalid: " + dao.isValidUsernameFormat("invalid", "STUDENT"));
        
        System.out.println("\nFaculty format validation:");
        System.out.println("  FAC-CS-01: " + dao.isValidUsernameFormat("FAC-CS-01", "FACULTY"));
        System.out.println("  FAC-IT-12: " + dao.isValidUsernameFormat("FAC-IT-12", "FACULTY"));
        System.out.println("  invalid: " + dao.isValidUsernameFormat("invalid", "FACULTY"));
        
        System.out.println("\nHOD format validation:");
        System.out.println("  HOD-CS: " + dao.isValidUsernameFormat("HOD-CS", "HOD"));
        System.out.println("  HOD-IT: " + dao.isValidUsernameFormat("HOD-IT", "HOD"));
        System.out.println("  invalid: " + dao.isValidUsernameFormat("invalid", "HOD"));
        
        System.out.println("\n=== Test Complete ===");
    }
}
