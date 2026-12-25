// Simple test to check if the DBSeeder compiles
public class SimpleTest {
    public static void main(String[] args) {
        System.out.println("Testing basic compilation...");
        
        // Test the username generation methods directly
        String student = com.alm.model.User.generateStudentUsername("2021", "CS", 1);
        String faculty = com.alm.model.User.generateFacultyUsername("CS", 1);
        String hod = com.alm.model.User.generateHodUsername("CS");
        String admin = com.alm.model.User.generateAdminUsername();
        String principal = com.alm.model.User.generatePrincipalUsername();
        
        System.out.println("Student: " + student);
        System.out.println("Faculty: " + faculty);
        System.out.println("HOD: " + hod);
        System.out.println("Admin: " + admin);
        System.out.println("Principal: " + principal);
        
        System.out.println("Test completed successfully!");
    }
}
