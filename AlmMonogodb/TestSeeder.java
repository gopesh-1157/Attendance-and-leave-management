import com.alm.db.DBSeeder;
import com.alm.model.User;

public class TestSeeder {
    public static void main(String[] args) {
        System.out.println("Testing username generation...");
        
        // Test the new username methods
        System.out.println("Student: " + User.generateStudentUsername("2021", "CS", 1));
        System.out.println("Faculty: " + User.generateFacultyUsername("CS", 1));
        System.out.println("HOD: " + User.generateHodUsername("CS"));
        System.out.println("Admin: " + User.generateAdminUsername());
        System.out.println("Principal: " + User.generatePrincipalUsername());
        
        System.out.println("Username generation test complete!");
    }
}
