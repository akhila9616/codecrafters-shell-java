import java.io.File;
import java.io.IOException;
import java.util.Scanner;

public class Main {

    private static String currentDirectory = System.getProperty("user.dir");

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = scanner.nextLine();

            if (input.isEmpty()) {
                continue;
            }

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

            // pwd builtin
            else if (command.equals("pwd")) {
                System.out.println(currentDirectory);
            }

            // cd builtin
            else if (command.equals("cd")) {
                if (tokens.length > 1) {
                    String path = tokens[1];
                    File dir;

                    if (path.equals("~")) {
                        dir = new File(System.getenv("HOME"));
                    } else if (path.startsWith("/")) {
                        dir = new File(path);
                    } else {
                        dir = new File(currentDirectory, path);
                    }

                    if (dir.exists() && dir.isDirectory()) {
                        try {
                            currentDirectory = dir.getCanonicalPath();
                        } catch (IOException e) {
                            System.out.println("cd: " + path + ": No such file or directory");
                        }
                    } else {
                        System.out.println("cd: " + path + ": No such file or directory");
                    }
                }
            }

            // type builtin
            else if (command.equals("type")) {
                if (tokens.length > 1) {
                    String arg = tokens[1];

                    if (arg.equals("echo")
                            || arg.equals("exit")
                            || arg.equals("type")
                            || arg.equals("pwd")
                            || arg.equals("cd")) {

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

            // external commands
            else {
                String executable = findExecutable(command);

                if (executable == null) {
                    System.out.println(command + ": command not found");
                    continue;
                }

                try {
                    Process process = new ProcessBuilder(tokens)
                            .directory(new File(currentDirectory))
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

