import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws Exception {

        Runtime.getRuntime()
                .exec(new String[]{"/bin/sh", "-c", "stty -echo raw </dev/tty"})
                .waitFor();

        BufferedReader reader =
                new BufferedReader(new InputStreamReader(System.in));

        StringBuilder buffer = new StringBuilder();

        System.out.print("$ ");
        System.out.flush();

        while (true) {

            int ch = reader.read();
            if (ch == -1) {
                break;
            }

            char c = (char) ch;

            if (c == '\t') {

                String line = buffer.toString();

                int lastSpace = line.lastIndexOf(' ');
                String prefix;

                if (lastSpace == -1) {
                    prefix = line;
                } else {
                    prefix = line.substring(lastSpace + 1);
                }

                // Builtin completion
                if (lastSpace == -1) {

                    if ("echo".startsWith(prefix)) {
                        buffer.setLength(0);
                        buffer.append("echo ");

                        System.out.print("\r$ echo ");
                        System.out.flush();
                        continue;
                    }

                    if ("exit".startsWith(prefix)) {
                        buffer.setLength(0);
                        buffer.append("exit ");

                        System.out.print("\r$ exit ");
                        System.out.flush();
                        continue;
                    }
                }

                // Filename completion
                File currentDir = new File(".");
                File[] files = currentDir.listFiles();

                if (files != null) {

                    String match = null;
                    int count = 0;

                    for (File file : files) {

                        if (file.getName().startsWith(prefix)) {
                            match = file.getName();
                            count++;
                        }
                    }

                    if (count == 1) {

                        String completed;

                        if (lastSpace == -1) {
                            completed = match + " ";
                        } else {
                            completed =
                                    line.substring(0, lastSpace + 1)
                                            + match + " ";
                        }

                        buffer.setLength(0);
                        buffer.append(completed);

                        System.out.print("\r$ " + completed);
                        System.out.flush();
                    }
                }
            }

            else if (c == '\n' || c == '\r') {

                String command = buffer.toString().trim();

                System.out.println();

                if (command.equals("exit")) {
                    break;
                }

                buffer.setLength(0);

                System.out.print("$ ");
                System.out.flush();
            }

            else if (c == 127 || c == 8) {

                if (buffer.length() > 0) {
                    buffer.deleteCharAt(buffer.length() - 1);

                    System.out.print("\b \b");
                    System.out.flush();
                }
            }

            else {
                buffer.append(c);

                System.out.print(c);
                System.out.flush();
            }
        }

        Runtime.getRuntime()
                .exec(new String[]{"/bin/sh", "-c", "stty sane </dev/tty"})
                .waitFor();
    }
}