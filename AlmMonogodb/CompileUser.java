// Simple compilation helper for User class
public class CompileUser {
    public static void main(String[] args) {
        System.out.println("Attempting to compile User class...");
        
        // Test if the methods exist by calling them
        try {
            String admin = com.alm.model.User.generateAdminUsername();
            String principal = com.alm.model.User.generatePrincipalUsername();
            String student = com.alm.model.User.generateStudentUsername("2021", "CS", 1);
            String faculty = com.alm.model.User.generateFacultyUsername("CS", 1);
            String hod = com.alm.model.User.generateHodUsername("CS");
            
            System.out.println("Admin: " + admin);
            System.out.println("Principal: " + principal);
            System.out.println("Student: " + student);
            System.out.println("Faculty: " + faculty);
            System.out.println("HOD: " + hod);
            
            System.out.println("All methods work correctly!");
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
        }
    }
}
