import java.io.File;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class Main {

    // ─── Job bookkeeping ────────────────────────────────────────────────────────

    static class Job {
        int number;
        long pid;
        String command;
        String status;
        Process process;

        Job(int number, long pid, String command, String status, Process process) {
            this.number  = number;
            this.pid     = pid;
            this.command = command;
            this.status  = status;
            this.process = process;
        }
    }

    static List<Job> jobsList = new ArrayList<>();

    // ─── Terminal raw-mode state ─────────────────────────────────────────────────

    static String  savedStty = null;
    static boolean rawMode   = false;

    // ─── Entry point ─────────────────────────────────────────────────────────────

    public static void main(String[] args) throws Exception {

        enableRawMode();
        Runtime.getRuntime().addShutdownHook(new Thread(Main::disableRawMode));

        File currentDirectory =
                new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            reapJobs();

            System.out.print("$ ");
            System.out.flush();

            String line = readLineWithCompletion(currentDirectory);
            if (line == null) break;

            String originalCommand = line.trim();
            if (originalCommand.isEmpty()) continue;

            // ── Background (&) ───────────────────────────────────────────────
            boolean isBackground = false;
            String commandToParse = originalCommand;
            if (commandToParse.endsWith("&")) {
                isBackground = true;
                commandToParse = commandToParse.substring(0, commandToParse.length() - 1).trim();
            }

            // ── Redirections ─────────────────────────────────────────────────
            String  stdoutFile   = null;
            boolean stdoutAppend = false;
            String  stderrFile   = null;
            boolean stderrAppend = false;

            if (!commandToParse.contains("|")) {
                if (commandToParse.contains("2>>")) {
                    String[] r = commandToParse.split("2>>", 2);
                    commandToParse = r[0].trim(); stderrFile = r[1].trim(); stderrAppend = true;
                } else if (commandToParse.contains("1>>")) {
                    String[] r = commandToParse.split("1>>", 2);
                    commandToParse = r[0].trim(); stdoutFile = r[1].trim(); stdoutAppend = true;
                } else if (commandToParse.contains(">>")) {
                    String[] r = commandToParse.split(">>", 2);
                    commandToParse = r[0].trim(); stdoutFile = r[1].trim(); stdoutAppend = true;
                } else if (commandToParse.contains("2>")) {
                    String[] r = commandToParse.split("2>", 2);
                    commandToParse = r[0].trim(); stderrFile = r[1].trim();
                } else if (commandToParse.contains("1>")) {
                    String[] r = commandToParse.split("1>", 2);
                    commandToParse = r[0].trim(); stdoutFile = r[1].trim();
                } else if (commandToParse.contains(">")) {
                    String[] r = commandToParse.split(">", 2);
                    commandToParse = r[0].trim(); stdoutFile = r[1].trim();
                }
            }

            // ── Pipeline ─────────────────────────────────────────────────────
            if (commandToParse.contains("|")) {
                String[] pipeCmds = commandToParse.split("\\|");
                boolean containsBuiltin = false;
                for (String part : pipeCmds) {
                    String[] pp = tokenize(part.trim());
                    if (pp.length > 0 && isBuiltin(pp[0])) { containsBuiltin = true; break; }
                }
                if (containsBuiltin) {
                    String[] lastParts = tokenize(pipeCmds[pipeCmds.length - 1].trim());
                    if (lastParts.length > 0 && isBuiltin(lastParts[0])) {
                        System.out.print(runBuiltinForPipeline(lastParts, currentDirectory));
                        System.out.flush();
                        continue;
                    }
                }
                runPipelineViaShell(commandToParse, currentDirectory);
                continue;
            }

            // ── Parse command + args ──────────────────────────────────────────
            String[] parts = tokenize(commandToParse);
            if (parts.length == 0) continue;
            String command = parts[0];

            // ── Builtins ──────────────────────────────────────────────────────
            if (isBuiltin(command)) {
                if (command.equals("exit")) break;

                PrintStream redirectedOut = null;
                PrintStream redirectedErr = null;
                PrintStream out = System.out;
                PrintStream err = System.err;

                try {
                    if (stdoutFile != null) {
                        File f = resolveFile(stdoutFile, currentDirectory);
                        redirectedOut = new PrintStream(new java.io.FileOutputStream(f, stdoutAppend));
                        out = redirectedOut;
                    }
                    if (stderrFile != null) {
                        File f = resolveFile(stderrFile, currentDirectory);
                        redirectedErr = new PrintStream(new java.io.FileOutputStream(f, stderrAppend));
                        err = redirectedErr;
                    }

                    switch (command) {
                        case "pwd":
                            out.println(currentDirectory.getAbsolutePath());
                            break;

                        case "cd":
                            if (parts.length < 2) {
                                String home = System.getenv("HOME");
                                if (home != null) {
                                    File t = new File(home).getCanonicalFile();
                                    if (t.exists() && t.isDirectory()) currentDirectory = t;
                                }
                            } else {
                                String path = parts[1];
                                if (path.equals("~") || path.startsWith("~/")) {
                                    String home = System.getenv("HOME");
                                    if (home == null) {
                                        err.println("cd: " + path + ": No such file or directory");
                                        break;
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
                            }
                            break;

                        case "echo":
                            for (int i = 1; i < parts.length; i++) {
                                if (i > 1) out.print(" ");
                                out.print(parts[i]);
                            }
                            out.println();
                            break;

                        case "type":
                            if (parts.length < 2) { out.println("type: missing operand"); break; }
                            String arg = parts[1];
                            if (isBuiltin(arg)) {
                                out.println(arg + " is a shell builtin");
                            } else {
                                File f = findInPath(arg);
                                if (f != null) out.println(arg + " is " + f.getAbsolutePath());
                                else           out.println(arg + ": not found");
                            }
                            break;

                        case "jobs":
                            displayJobsList();
                            break;
                    }
                } finally {
                    if (redirectedOut != null) redirectedOut.close();
                    if (redirectedErr != null) redirectedErr.close();
                }
                System.out.flush();
                System.err.flush();
                continue;
            }

            // ── External command ──────────────────────────────────────────────
            File exeFile = resolveExecutable(command, currentDirectory);
            if (exeFile != null) {
                List<String> cmdList = new ArrayList<>();
                cmdList.add(exeFile.getAbsolutePath());
                cmdList.addAll(Arrays.asList(parts).subList(1, parts.length));

                ProcessBuilder pb = new ProcessBuilder(cmdList);
                pb.directory(currentDirectory);

                if (stdoutFile != null) {
                    File f = resolveFile(stdoutFile, currentDirectory);
                    pb.redirectOutput(stdoutAppend
                            ? ProcessBuilder.Redirect.appendTo(f)
                            : ProcessBuilder.Redirect.to(f));
                } else {
                    pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                }
                if (stderrFile != null) {
                    File f = resolveFile(stderrFile, currentDirectory);
                    pb.redirectError(stderrAppend
                            ? ProcessBuilder.Redirect.appendTo(f)
                            : ProcessBuilder.Redirect.to(f));
                } else {
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                }

                Process process = pb.start();
                if (isBackground) {
                    int jobNum = getNextJobNumber();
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
    }

    // ─── Raw-mode helpers ─────────────────────────────────────────────────────

    private static void enableRawMode() {
        try {
            Process p = new ProcessBuilder("/bin/sh", "-c", "stty -g </dev/tty")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            savedStty = new String(p.getInputStream().readAllBytes()).trim();
            p.waitFor();

            new ProcessBuilder("/bin/sh", "-c", "stty raw -echo </dev/tty")
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start()
                    .waitFor();
            rawMode = true;
        } catch (Exception e) {
            rawMode = false;
        }
    }

    private static void disableRawMode() {
        try {
            if (rawMode && savedStty != null && !savedStty.isEmpty()) {
                new ProcessBuilder("/bin/sh", "-c", "stty " + savedStty + " </dev/tty")
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start()
                        .waitFor();
                rawMode = false;
            }
        } catch (Exception ignored) {}
    }

    // ─── Line reader with TAB completion ─────────────────────────────────────

    private static String readLineWithCompletion(File currentDirectory) throws Exception {
        StringBuilder sb = new StringBuilder();

        while (true) {
            int b = System.in.read();

            if (b == -1 || b == 4) {           // EOF or Ctrl-D
                if (sb.length() == 0) {
                    System.out.print("\r\n");
                    System.out.flush();
                    return null;
                }
                System.out.print("\r\n");
                System.out.flush();
                return sb.toString();

            } else if (b == '\r' || b == '\n') {
                System.out.print("\r\n");
                System.out.flush();
                return sb.toString();

            } else if (b == '\t') {             // TAB → autocomplete
                String completed = tabComplete(sb.toString(), currentDirectory);
                if (!completed.equals(sb.toString())) {
                    int currentLen = sb.length();
                    for (int i = 0; i < currentLen; i++) System.out.print("\b");
                    System.out.print(completed);
                    int diff = currentLen - completed.length();
                    for (int i = 0; i < diff; i++) System.out.print(" ");
                    for (int i = 0; i < diff; i++) System.out.print("\b");
                    System.out.flush();
                    sb = new StringBuilder(completed);
                }

            } else if (b == 127 || b == 8) {   // DEL or Backspace
                if (sb.length() > 0) {
                    sb.deleteCharAt(sb.length() - 1);
                    System.out.print("\b \b");
                    System.out.flush();
                }

            } else if (b == 3) {                // Ctrl-C
                System.out.print("^C\r\n");
                System.out.flush();
                return "";

            } else if (b == 27) {               // ESC sequence (arrow keys etc.)
                int b2 = System.in.read();
                if (b2 == '[') System.in.read();

            } else if (b >= 32 && b < 127) {    // printable ASCII
                char c = (char) b;
                sb.append(c);
                System.out.print(c);
                System.out.flush();
            }
        }
    }

    // ─── TAB-completion logic ─────────────────────────────────────────────────

    private static String tabComplete(String currentLine, File currentDirectory) {
        int lastSpace = -1;
        boolean inSQ = false, inDQ = false;
        for (int i = 0; i < currentLine.length(); i++) {
            char c = currentLine.charAt(i);
            if      (c == '\'' && !inDQ) inSQ = !inSQ;
            else if (c == '"'  && !inSQ) inDQ = !inDQ;
            else if (c == ' '  && !inSQ && !inDQ) lastSpace = i;
        }

        String prefix  = lastSpace >= 0 ? currentLine.substring(0, lastSpace + 1) : "";
        String partial = lastSpace >= 0 ? currentLine.substring(lastSpace + 1)    : currentLine;
        boolean isCommandPosition = lastSpace < 0;

        List<String> matches = new ArrayList<>();

        if (isCommandPosition) {
            // Complete builtin or executable on PATH
            for (String b : new String[]{"echo", "type", "pwd", "cd", "jobs", "exit"}) {
                if (b.startsWith(partial)) matches.add(b);
            }
            for (String dir : getExpandedPath().split(File.pathSeparator)) {
                File d = new File(dir);
                if (!d.isDirectory()) continue;
                File[] files = d.listFiles();
                if (files == null) continue;
                for (File f : files) {
                    if (f.getName().startsWith(partial) && f.canExecute()
                            && !matches.contains(f.getName())) {
                        matches.add(f.getName());
                    }
                }
            }
        } else {
            // Complete filename
            int lastSlash = partial.lastIndexOf('/');
            String dirPart  = lastSlash >= 0 ? partial.substring(0, lastSlash + 1) : "";
            String filePart = lastSlash >= 0 ? partial.substring(lastSlash + 1)    : partial;

            File searchDir;
            if      (dirPart.isEmpty())       searchDir = currentDirectory;
            else if (dirPart.startsWith("/")) searchDir = new File(dirPart);
            else                              searchDir = new File(currentDirectory, dirPart);

            File[] files = searchDir.listFiles();
            if (files != null) {
                for (File f : files) {
                    if (f.getName().startsWith(filePart)) {
                        matches.add(dirPart + f.getName() + (f.isDirectory() ? "/" : ""));
                    }
                }
            }
        }

        if (matches.isEmpty()) {
            return currentLine;                  // no change

        } else if (matches.size() == 1) {
            return prefix + matches.get(0) + " "; // complete + trailing space

        } else {
            Collections.sort(matches);
            String common = longestCommonPrefix(matches);
            if (common.length() > partial.length()) {
                return prefix + common;           // extend to common prefix
            }
            // Already at common prefix → ring bell and show options
            System.out.print("\u0007");
            System.out.print("\r\n" + String.join("  ", matches) + "\r\n");
            System.out.print("$ " + currentLine);
            System.out.flush();
            return currentLine;
        }
    }

    private static String longestCommonPrefix(List<String> list) {
        if (list.isEmpty()) return "";
        String prefix = list.get(0);
        for (String s : list) {
            while (!s.startsWith(prefix))
                prefix = prefix.substring(0, prefix.length() - 1);
            if (prefix.isEmpty()) return "";
        }
        return prefix;
    }

    // ─── Pipeline via /bin/sh (avoids deadlock on macOS) ─────────────────────

    private static void runPipelineViaShell(String pipelineCommand, File currentDirectory) {
        try {
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c", pipelineCommand);
            pb.directory(currentDirectory);
            pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
            pb.start().waitFor();
        } catch (Exception e) {
            System.out.println("Pipeline execution error: " + e.getMessage());
            System.out.flush();
        }
    }

    // ─── Builtins ─────────────────────────────────────────────────────────────

    private static boolean isBuiltin(String cmd) {
        return cmd.equals("echo") || cmd.equals("type") || cmd.equals("pwd")
                || cmd.equals("cd") || cmd.equals("jobs") || cmd.equals("exit");
    }

    private static String runBuiltinForPipeline(String[] parts, File currentDirectory) {
        String cmd = parts[0];
        if (cmd.equals("echo")) {
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < parts.length; i++) { if (i > 1) sb.append(' '); sb.append(parts[i]); }
            return sb.append(System.lineSeparator()).toString();
        }
        if (cmd.equals("pwd"))  return currentDirectory.getAbsolutePath() + System.lineSeparator();
        if (cmd.equals("type")) {
            if (parts.length < 2) return "type: missing operand" + System.lineSeparator();
            String arg = parts[1];
            if (isBuiltin(arg)) return arg + " is a shell builtin" + System.lineSeparator();
            File f = findInPath(arg);
            return f != null ? arg + " is " + f.getAbsolutePath() + System.lineSeparator()
                             : arg + ": not found" + System.lineSeparator();
        }
        return "";
    }

    // ─── Tokenizer ────────────────────────────────────────────────────────────

    private static String[] tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false, inDoubleQuote = false, escaped = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (escaped) { current.append(c); escaped = false; continue; }
            if (c == '\\' && !inSingleQuote && !inDoubleQuote) { escaped = true; continue; }
            if (c == '\\' && inDoubleQuote) {
                if (i + 1 < input.length()) {
                    char next = input.charAt(i + 1);
                    if (next == '"' || next == '\\') { current.append(next); i++; continue; }
                }
                current.append(c); continue;
            }
            if (c == '\'' && !inDoubleQuote) { inSingleQuote = !inSingleQuote; continue; }
            if (c == '"'  && !inSingleQuote) { inDoubleQuote = !inDoubleQuote; continue; }
            if (!inSingleQuote && !inDoubleQuote && Character.isWhitespace(c)) {
                if (current.length() > 0) { tokens.add(current.toString()); current.setLength(0); }
            } else {
                current.append(c);
            }
        }
        if (current.length() > 0) tokens.add(current.toString());
        return tokens.toArray(new String[0]);
    }

    // ─── Path / executable resolution ────────────────────────────────────────

    private static File resolveExecutable(String commandName, File currentDirectory) {
        File direct = new File(commandName);
        if (direct.isAbsolute() && direct.exists() && direct.canExecute()) return direct;
        if (commandName.startsWith("./") || commandName.startsWith("../")) {
            File rel = new File(currentDirectory, commandName);
            if (rel.exists() && rel.canExecute()) return rel;
        }
        return findInPath(commandName);
    }

    private static String getExpandedPath() {
        String p = System.getenv("PATH");
        if (p == null || p.isEmpty())
            return "/usr/local/bin:/usr/bin:/bin:/usr/sbin:/sbin:/opt/homebrew/bin";
        if (!p.contains("/opt/homebrew/bin"))
            p = p + File.pathSeparator + "/opt/homebrew/bin" + File.pathSeparator + "/usr/local/bin";
        return p;
    }

    private static File findInPath(String commandName) {
        for (String dir : getExpandedPath().split(File.pathSeparator)) {
            File f = new File(dir, commandName);
            if (f.exists() && f.canExecute()) return f;
        }
        return null;
    }

    private static File resolveFile(String path, File currentDirectory) {
        File file = new File(path);
        if (!file.isAbsolute()) file = new File(currentDirectory, path);
        if (file.getParentFile() != null && !file.getParentFile().exists())
            file.getParentFile().mkdirs();
        return file;
    }

    // ─── Job control ─────────────────────────────────────────────────────────

    private static int getNextJobNumber() {
        int num = 1;
        outer:
        while (true) {
            for (Job j : jobsList) if (j.number == num) { num++; continue outer; }
            return num;
        }
    }

    private static void reapJobs() {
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
}