import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            String[] parts = input.split(" ", 2);
            String command = parts[0];

            // exit builtin
            if (input.equals("exit 0")) {
                System.exit(0);
            }

            // echo builtin
            else if (command.equals("echo")) {
                if (parts.length > 1) {
                    System.out.println(parts[1]);
                } else {
                    System.out.println();
                }
            }

            // type builtin
            else if (command.equals("type")) {
                if (parts.length > 1) {
                    String arg = parts[1];

                    // Builtins
                    if (arg.equals("echo") ||
                        arg.equals("exit") ||
                        arg.equals("type")) {

                        System.out.println(arg + " is a shell builtin");
                    }
                    else {
                        String path = System.getenv("PATH");
                        String[] dirs = path.split(File.pathSeparator);

                        boolean found = false;

                        for (String dir : dirs) {
                            File file = new File(dir, arg);

                            if (file.isFile() && file.canExecute()) {
                                System.out.println(arg + " is " + file.getAbsolutePath());
                                found = true;
                                break;
                            }
                        }

                        if (!found) {
                            System.out.println(arg + ": not found");
                        }
                    }
                }
            }

            // Unknown command
            else {
                System.out.println(input + ": command not found");
            }
        }
    }
}