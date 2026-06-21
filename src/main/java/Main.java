import java.io.File;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;

public class Main {
    static class Job {
        int number;
        long pid;
        String command;
        String status;
        Process process;

        Job(int number, long pid, String command, String status, Process process) {
            this.number = number;
            this.pid = pid;
            this.command = command;
            this.status = status;
            this.process = process;
        }
    }

    static List<Job> jobsList = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);
        File currentDirectory = new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            reapJobs();

            // FIX 1: Flush stdout before reading input — on macOS System.out is
            // not always line-buffered when output is a TTY redirected through Java.
            System.out.print("$ ");
            System.out.flush();

            if (!sc.hasNextLine()) break;
            String input = sc.nextLine();
            String originalCommand = input.trim();

            if (originalCommand.isEmpty()) continue;

            boolean isBackground = false;
            String commandToParse = originalCommand;
            if (commandToParse.endsWith("&")) {
                isBackground = true;
                commandToParse = commandToParse.substring(0, commandToParse.length() - 1).trim();
            }

            String stdoutFile = null;
            boolean stdoutAppend = false;
            String stderrFile = null;
            boolean stderrAppend = false;

            if (!commandToParse.contains("|")) {
                if (commandToParse.contains("2>>")) {
                    String[] redir = commandToParse.split("2>>", 2);
                    commandToParse = redir[0].trim();
                    stderrFile = redir[1].trim();
                    stderrAppend = true;
                } else if (commandToParse.contains("1>>")) {
                    String[] redir = commandToParse.split("1>>", 2);
                    commandToParse = redir[0].trim();
                    stdoutFile = redir[1].trim();
                    stdoutAppend = true;
                } else if (commandToParse.contains(">>")) {
                    String[] redir = commandToParse.split(">>", 2);
                    commandToParse = redir[0].trim();
                    stdoutFile = redir[1].trim();
                    stdoutAppend = true;
                } else if (commandToParse.contains("2>")) {
                    String[] redir = commandToParse.split("2>", 2);
                    commandToParse = redir[0].trim();
                    stderrFile = redir[1].trim();
                } else if (commandToParse.contains("1>")) {
                    String[] redir = commandToParse.split("1>", 2);
                    commandToParse = redir[0].trim();
                    stdoutFile = redir[1].trim();
                } else if (commandToParse.contains(">")) {
                    String[] redir = commandToParse.split(">", 2);
                    commandToParse = redir[0].trim();
                    stdoutFile = redir[1].trim();
                }
            }

            if (commandToParse.contains("|")) {
                String[] pipeCmds = commandToParse.split("\\|");
                boolean containsBuiltin = false;

                for (String cmdPart : pipeCmds) {
                    String[] parsedParts = tokenize(cmdPart.trim());
                    if (parsedParts.length > 0 && isBuiltin(parsedParts[0])) {
                        containsBuiltin = true;
                        break;
                    }
                }

                if (containsBuiltin) {
                    String[] lastParts = tokenize(pipeCmds[pipeCmds.length - 1].trim());
                    if (lastParts.length > 0 && isBuiltin(lastParts[0])) {
                        System.out.print(runBuiltinForPipeline(lastParts, currentDirectory));
                        System.out.flush();
                        continue;
                    }
                }

                // FIX 2: Use /bin/sh -c pipeline on macOS/Unix instead of
                // ProcessBuilder.startPipeline(), which can deadlock on macOS
                // when stderr buffers fill up and nobody is consuming them.
                // Delegating to the shell is the portable, deadlock-safe approach.
                runPipelineViaShell(commandToParse, currentDirectory);
                continue;
            }

            String[] parts = tokenize(commandToParse);
            if (parts.length == 0) continue;
            String command = parts[0];

            if (isBuiltin(command)) {
                if (command.equals("exit")) break;

                PrintStream redirectedOut = null;
                PrintStream redirectedErr = null;
                PrintStream out = System.out;
                PrintStream err = System.err;

                try {
                    if (stdoutFile != null) {
                        File outputFile = resolveFile(stdoutFile, currentDirectory);
                        redirectedOut = new PrintStream(new java.io.FileOutputStream(outputFile, stdoutAppend));
                        out = redirectedOut;
                    }
                    if (stderrFile != null) {
                        File errorFile = resolveFile(stderrFile, currentDirectory);
                        redirectedErr = new PrintStream(new java.io.FileOutputStream(errorFile, stderrAppend));
                        err = redirectedErr;
                    }

                    if (command.equals("pwd")) {
                        out.println(currentDirectory.getAbsolutePath());
                    } else if (command.equals("cd")) {
                        // FIX 3: "cd" with no argument should go to HOME (POSIX standard)
                        if (parts.length < 2) {
                            String home = System.getenv("HOME");
                            if (home != null) {
                                File target = new File(home).getCanonicalFile();
                                if (target.exists() && target.isDirectory()) {
                                    currentDirectory = target;
                                }
                            }
                            continue;
                        }
                        String path = parts[1];
                        if (path.equals("~") || path.startsWith("~/")) {
                            String home = System.getenv("HOME");
                            if (home == null) {
                                err.println("cd: " + path + ": No such file or directory");
                                continue;
                            }
                            path = path.equals("~") ? home : home + path.substring(1);
                        }
                        File target = new File(path);
                        if (!target.isAbsolute()) target = new File(currentDirectory, path);

                        if (target.exists() && target.isDirectory()) {
                            currentDirectory = target.getCanonicalFile();
                        } else {
                            err.println("cd: " + parts[1] + ": No such file or directory");
                        }
                    } else if (command.equals("echo")) {
                        for (int i = 1; i < parts.length; i++) {
                            if (i > 1) out.print(" ");
                            out.print(parts[i]);
                        }
                        out.println();
                    } else if (command.equals("type")) {
                        if (parts.length < 2) {
                            out.println("type: missing operand");
                            continue;
                        }
                        String arg = parts[1];
                        if (isBuiltin(arg)) {
                            out.println(arg + " is a shell builtin");
                        } else {
                            File file = findInPath(arg);
                            if (file != null) out.println(arg + " is " + file.getAbsolutePath());
                            else out.println(arg + ": not found");
                        }
                    } else if (command.equals("jobs")) {
                        displayJobsList();
                    }
                } finally {
                    if (redirectedOut != null) redirectedOut.close();
                    if (redirectedErr != null) redirectedErr.close();
                }
                // FIX 4: Flush after every builtin output
                System.out.flush();
                System.err.flush();
                continue;
            }

            // FIX 5: Resolve command via PATH; also try absolute/relative paths
            // (on macOS the Java process may inherit a stripped-down PATH)
            File exeFile = resolveExecutable(command, currentDirectory);
            if (exeFile != null) {
                // Use resolved absolute path to avoid "command not found" on macOS
                // where the inherited PATH may differ from the login shell PATH.
                List<String> cmdList = new ArrayList<>();
                cmdList.add(exeFile.getAbsolutePath());
                cmdList.addAll(Arrays.asList(parts).subList(1, parts.length));

                ProcessBuilder pb = new ProcessBuilder(cmdList);
                pb.directory(currentDirectory);

                // FIX 6: Always inherit stderr for foreground processes so the
                // buffer never fills up causing a deadlock on macOS.
                if (stdoutFile != null) {
                    File outF = resolveFile(stdoutFile, currentDirectory);
                    pb.redirectOutput(stdoutAppend
                            ? ProcessBuilder.Redirect.appendTo(outF)
                            : ProcessBuilder.Redirect.to(outF));
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }

                if (stderrFile != null) {
                    File errF = resolveFile(stderrFile, currentDirectory);
                    pb.redirectError(stderrAppend
                            ? ProcessBuilder.Redirect.appendTo(errF)
                            : ProcessBuilder.Redirect.to(errF));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                Process process = pb.start();

                if (isBackground) {
                    int jobNum = getNextJobNumber();
                    // FIX 7: Added flush so "[n] pid" line appears immediately on macOS.
                    long pid = process.pid();
                    System.out.println("[" + jobNum + "] " + pid);
                    System.out.flush();
                    jobsList.add(new Job(jobNum, pid, commandToParse, "Running", process));
                } else {
                    process.waitFor();
                }
            } else {
                System.out.println(command + ": command not found");
                System.out.flush();
            }
        }
        sc.close();
    }

    // FIX 8: Replaced ProcessBuilder.startPipeline() with /bin/sh -c "pipeline"
    // This is the most reliable cross-platform (Mac/Linux/Unix) approach.
    // startPipeline() can deadlock on macOS when stderr is not consumed.
    private static void runPipelineViaShell(String pipelineCommand, File currentDirectory) {
        try {
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c", pipelineCommand);
            pb.directory(currentDirectory);
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            Process process = pb.start();
            process.waitFor();
        } catch (Exception e) {
            System.out.println("Pipeline execution error: " + e.getMessage());
            System.out.flush();
        }
    }

    private static boolean isBuiltin(String cmd) {
        return cmd.equals("echo") || cmd.equals("type") || cmd.equals("pwd")
                || cmd.equals("cd") || cmd.equals("jobs") || cmd.equals("exit");
    }

    private static File resolveFile(String path, File currentDirectory) {
        File file = new File(path);
        if (!file.isAbsolute()) {
            file = new File(currentDirectory, path);
        }
        if (file.getParentFile() != null && !file.getParentFile().exists()) {
            file.getParentFile().mkdirs();
        }
        return file;
    }

    private static String[] tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;
        boolean escaped = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (escaped) {
                current.append(c);
                escaped = false;
                continue;
            }
            if (c == '\\' && !inSingleQuote && !inDoubleQuote) {
                escaped = true;
                continue;
            }
            if (c == '\\' && inDoubleQuote) {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                        continue;
                    }
                }
                current.append(c);
                continue;
            }
            if (c == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                continue;
            }
            if (c == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                continue;
            }
            if (!inSingleQuote && !inDoubleQuote && Character.isWhitespace(c)) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0) tokens.add(current.toString());
        return tokens.toArray(new String[0]);
    }

    // FIX 9: Expanded to also check if command is an absolute/relative path
    // before falling back to PATH search. On macOS, scripts in the current
    // directory must be run with "./" prefix, but we can support relative paths.
    private static File resolveExecutable(String commandName, File currentDirectory) {
        File direct = new File(commandName);
        // Absolute path given
        if (direct.isAbsolute() && direct.exists() && direct.canExecute()) return direct;
        // Relative path given (e.g. ./script.sh)
        if (commandName.startsWith("./") || commandName.startsWith("../")) {
            File relative = new File(currentDirectory, commandName);
            if (relative.exists() && relative.canExecute()) return relative;
        }
        // Search PATH
        return findInPath(commandName);
    }

    private static File findInPath(String commandName) {
        String pathEnv = System.getenv("PATH");
        // FIX 10: On macOS, Java may inherit a minimal PATH. Fall back to common
        // macOS binary locations if PATH is null or doesn't contain /usr/local/bin etc.
        if (pathEnv == null || pathEnv.isEmpty()) {
            pathEnv = "/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin:/opt/homebrew/bin";
        } else if (!pathEnv.contains("/opt/homebrew/bin")) {
            // Append Homebrew path (Apple Silicon default) if not present
            pathEnv = pathEnv + File.pathSeparator + "/opt/homebrew/bin"
                    + File.pathSeparator + "/usr/local/bin";
        }
        for (String path : pathEnv.split(File.pathSeparator)) {
            File file = new File(path, commandName);
            if (file.exists() && file.canExecute()) return file;
        }
        return null;
    }

    private static int getNextJobNumber() {
        int num = 1;
        while (true) {
            boolean used = false;
            for (Job job : jobsList) {
                if (job.number == num) { used = true; break; }
            }
            if (!used) return num;
            num++;
        }
    }

    private static void reapJobs() {
        // FIX 11: Collect done jobs first, then print markers based on the
        // ORIGINAL list before removal (avoids off-by-one in marker assignment).
        int size = jobsList.size();
        List<Job> toRemove = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            Job job = jobsList.get(i);
            if (!job.process.isAlive() && job.status.equals("Running")) {
                job.status = "Done";
                char marker = (i == size - 1) ? '+' : (i == size - 2 ? '-' : ' ');
                System.out.printf("[%d]%c  %-20s %s%n", job.number, marker, "Done", job.command);
                System.out.flush();
                toRemove.add(job);
            }
        }
        jobsList.removeAll(toRemove);
    }

    private static void displayJobsList() {
        int size = jobsList.size();
        List<Job> toRemove = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            Job job = jobsList.get(i);
            char marker = (i == size - 1) ? '+' : (i == size - 2 ? '-' : ' ');
            if (job.process.isAlive()) {
                System.out.printf("[%d]%c  %-20s %s &%n", job.number, marker, "Running", job.command);
            } else {
                System.out.printf("[%d]%c  %-20s %s%n", job.number, marker, "Done", job.command);
                toRemove.add(job);
            }
        }
        System.out.flush();
        jobsList.removeAll(toRemove);
    }

    private static String runBuiltinForPipeline(String[] parts, File currentDirectory) {
        String cmd = parts[0];
        if (cmd.equals("echo")) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < parts.length; i++) {
                if (i > 1) sb.append(" ");
                sb.append(parts[i]);
            }
            return sb.append(System.lineSeparator()).toString();
        }
        if (cmd.equals("pwd")) return currentDirectory.getAbsolutePath() + System.lineSeparator();
        if (cmd.equals("type")) {
            if (parts.length < 2) {
                return "type: missing operand" + System.lineSeparator();
            }
            String arg = parts[1];
            if (isBuiltin(arg)) {
                return arg + " is a shell builtin" + System.lineSeparator();
            } else {
                File file = findInPath(arg);
                if (file != null) {
                    return arg + " is " + file.getAbsolutePath() + System.lineSeparator();
                } else {
                    return arg + ": not found" + System.lineSeparator();
                }
            }
        }
        return "";
    }
}