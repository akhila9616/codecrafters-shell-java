import java.io.BufferedReader;
import java.io.InputStreamReader;

public class Main {

    public static void main(String[] args) throws Exception {

        Runtime.getRuntime()
                .exec(new String[]{"/bin/sh", "-c",
                        "stty -echo raw </dev/tty"})
                .waitFor();

        BufferedReader reader =
                new BufferedReader(new InputStreamReader(System.in));

        StringBuilder buffer = new StringBuilder();

        System.out.print("$ ");

        while (true) {

            char c = (char) reader.read();

            // TAB autocomplete
            if (c == '\t') {

                String text = buffer.toString();

                if (text.equals("ech")) {
                    buffer.setLength(0);
                    buffer.append("echo ");
                    System.out.print("\r$ echo ");
                }
                else if (text.equals("exi")) {
                    buffer.setLength(0);
                    buffer.append("exit ");
                    System.out.print("\r$ exit ");
                }
            }

            // ENTER
            else if (c == '\n' || c == '\r') {

                String command = buffer.toString();

                System.out.println();

                if (command.trim().equals("exit")
                        || command.trim().equals("exit 0")) {
                    break;
                }

                if (!command.isEmpty()) {
                    System.out.println(command + ": command not found");
                }

                System.out.print("$ ");
                buffer.setLength(0);
            }

            // BACKSPACE
            else if (c == 127 || c == 8) {
                if (buffer.length() > 0) {
                    buffer.deleteCharAt(buffer.length() - 1);
                    System.out.print("\b \b");
                }
            }

            // NORMAL CHARACTER
            else {
                buffer.append(c);
                System.out.print(c);
            }
        }

        Runtime.getRuntime()
                .exec(new String[]{"/bin/sh", "-c",
                        "stty sane </dev/tty"})
                .waitFor();
    }
}