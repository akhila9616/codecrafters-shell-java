import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        // TODO: Uncomment the code below to pass the first stage
       System.out.print("$ ");
       Scanner scanner = new Scanner(System.in);
        String input = scanner.nextLine();
        System.out.println(input + ": command not found");
        while (true) {
            System.out.print("$ ");
            String output = scanner.nextLine();
            if (input.equals("exit")) {
                break; // terminate shell
            }

            System.out.println(output+ ": command not found");
        }
        
    
        
           
        
    }
}
