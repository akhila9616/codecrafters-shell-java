import java.io.File;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            String[] tokens = input.split(" ");
            String command = tokens[0];

            // exit builtin
            if (command.equals("exit")) {
                System.exit(0);
            }

            // echo builtin
            else if (command.equals("echo")) {
                if (tokens.length > 1) {
                    System.out.println(input.substring(5));
                } else {
                    System.out.println();
                }
            }

            // type builtin
            else if (command.equals("type")) {
                if (tokens.length > 1) {
                    String arg = tokens[1];

                    if (arg.equals("echo") ||
                        arg.equals("exit") ||
                        arg.equals("type")) {

                        System.out.println(arg + " is a shell builtin");
                    } else {
                        String path = findExecutable(arg);

                        if (path != null) {
                            System.out.println(arg + " is " + path);
                        } else {
                            System.out.println(arg + ": not found");
                        }
                    }
                }
            }

            // external command
            else {
                String executable = findExecutable(command);

                if (executable == null) {
                    System.out.println(command + ": command not found");
                    continue;
                }

                try {
                    String[] cmd = new String[tokens.length];
                    cmd[0] = executable;

                    for (int i = 1; i < tokens.length; i++) {
                        cmd[i] = tokens[i];
                    }

                    Process process = new ProcessBuilder(cmd)
                            .inheritIO()
                            .start();

                    process.waitFor();

                } catch (Exception e) {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");

        if (pathEnv == null) {
            return null;
        }

        String[] dirs = pathEnv.split(File.pathSeparator);

        for (String dir : dirs) {
            File file = new File(dir, command);

            if (file.isFile() && file.canExecute()) {
                return file.getAbsolutePath();
            }
        }

        return null;
    }
}