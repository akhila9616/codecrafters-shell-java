import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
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

            String[] tokens = parseCommand(input);

            if (tokens.length == 0) {
                continue;
            }

            String command = tokens[0];

            // exit
            if (command.equals("exit")) {
                System.exit(0);
            }

            // echo
            else if (command.equals("echo")) {
                for (int i = 1; i < tokens.length; i++) {
                    if (i > 1) {
                        System.out.print(" ");
                    }
                    System.out.print(tokens[i]);
                }
                System.out.println();
            }

            // pwd
            else if (command.equals("pwd")) {
                System.out.println(currentDirectory);
            }

            // cd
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

            // type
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

    private static String[] parseCommand(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            // Backslash handling inside double quotes
            if (ch == '\\' && inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);

                    if (next == '\\' || next == '"' || next == '$') {
                        current.append(next);
                        i++;
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append('\\');
                }
            }

            // Backslash handling outside quotes
            else if (ch == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }
            }

            else if (ch == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
            }

            else if (ch == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
            }

            else if (Character.isWhitespace(ch)
                    && !inSingleQuotes
                    && !inDoubleQuotes) {

                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            }

            else {
                current.append(ch);
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens.toArray(new String[0]);
    }
}