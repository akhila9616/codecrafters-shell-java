import java.io.File;
import java.io.FileWriter;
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

            String[] parsedTokens = parseCommand(input);

            String stdoutFile = null;
            String stderrFile = null;

            boolean appendStdout = false;
            boolean appendStderr = false;

            List<String> commandTokens = new ArrayList<>();

            for (int i = 0; i < parsedTokens.length; i++) {

                if (parsedTokens[i].equals(">") || parsedTokens[i].equals("1>")) {
                    if (i + 1 < parsedTokens.length) {
                        stdoutFile = parsedTokens[i + 1];
                        appendStdout = false;
                    }
                    i++;
                }

                else if (parsedTokens[i].equals(">>")
                        || parsedTokens[i].equals("1>>")) {

                    if (i + 1 < parsedTokens.length) {
                        stdoutFile = parsedTokens[i + 1];
                        appendStdout = true;
                    }
                    i++;
                }

                else if (parsedTokens[i].equals("2>")) {
                    if (i + 1 < parsedTokens.length) {
                        stderrFile = parsedTokens[i + 1];
                        appendStderr = false;
                    }
                    i++;
                }

                else if (parsedTokens[i].equals("2>>")) {
                    if (i + 1 < parsedTokens.length) {
                        stderrFile = parsedTokens[i + 1];
                        appendStderr = true;
                    }
                    i++;
                }

                else {
                    commandTokens.add(parsedTokens[i]);
                }
            }

            if (commandTokens.isEmpty()) {
                continue;
            }

            String[] tokens = commandTokens.toArray(new String[0]);
            String command = tokens[0];

            try {

                if (stdoutFile != null && !appendStdout) {
                    new FileWriter(stdoutFile, false).close();
                }

                if (stderrFile != null && !appendStderr) {
                    new FileWriter(stderrFile, false).close();
                }

            } catch (IOException ignored) {
            }

            try {

                if (command.equals("exit")) {
                    System.exit(0);
                }

                else if (command.equals("echo")) {
                    StringBuilder output = new StringBuilder();

                    for (int i = 1; i < tokens.length; i++) {
                        if (i > 1) output.append(" ");
                        output.append(tokens[i]);
                    }

                    writeStdout(output.toString(), stdoutFile, appendStdout);
                }

                else if (command.equals("pwd")) {
                    writeStdout(currentDirectory, stdoutFile, appendStdout);
                }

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
                            currentDirectory = dir.getCanonicalPath();
                        } else {
                            writeStderr(
                                    "cd: " + path + ": No such file or directory",
                                    stderrFile,
                                    appendStderr
                            );
                        }
                    }
                }

                else if (command.equals("type")) {
                    if (tokens.length > 1) {
                        String arg = tokens[1];
                        String result;

                        if (arg.equals("echo")
                                || arg.equals("exit")
                                || arg.equals("type")
                                || arg.equals("pwd")
                                || arg.equals("cd")) {

                            result = arg + " is a shell builtin";
                        } else {
                            String path = findExecutable(arg);

                            if (path != null) {
                                result = arg + " is " + path;
                            } else {
                                result = arg + ": not found";
                            }
                        }

                        writeStdout(result, stdoutFile, appendStdout);
                    }
                }

                else {
                    String executable = findExecutable(command);

                    if (executable == null) {
                        writeStderr(
                                command + ": command not found",
                                stderrFile,
                                appendStderr
                        );
                        continue;
                    }

                    ProcessBuilder pb = new ProcessBuilder(tokens);
                    pb.directory(new File(currentDirectory));

                    if (stdoutFile != null) {
                        if (appendStdout) {
                            pb.redirectOutput(ProcessBuilder.Redirect.appendTo(
                                    new File(stdoutFile)));
                        } else {
                            pb.redirectOutput(new File(stdoutFile));
                        }
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }

                    if (stderrFile != null) {
                        if (appendStderr) {
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(
                                    new File(stderrFile)));
                        } else {
                            pb.redirectError(new File(stderrFile));
                        }
                    } else {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    }

                    Process process = pb.start();
                    process.waitFor();
                }

            } catch (Exception e) {
                try {
                    writeStderr(
                            command + ": command not found",
                            stderrFile,
                            appendStderr
                    );
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void writeStdout(String text,
                                    String file,
                                    boolean append)
            throws IOException {

        if (file == null) {
            System.out.println(text);
        } else {
            FileWriter writer = new FileWriter(file, append);
            writer.write(text);
            writer.write(System.lineSeparator());
            writer.close();
        }
    }

    private static void writeStderr(String text,
                                    String file,
                                    boolean append)
            throws IOException {

        if (file == null) {
            System.err.println(text);
        } else {
            FileWriter writer = new FileWriter(file, append);
            writer.write(text);
            writer.write(System.lineSeparator());
            writer.close();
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