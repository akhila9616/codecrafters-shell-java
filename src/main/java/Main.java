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

            if (c == '\t') {

                String text = buffer.toString();

                if (text.equals("ech")) {
                    buffer.setLength(0);
                    buffer.append("echo ");
                    System.out.print("\recho ");
                }
                else if (text.equals("exi")) {
                    buffer.setLength(0);
                    buffer.append("exit ");
                    System.out.print("\rexit ");
                }
            }

            else if (c == '\n' || c == '\r') {

                String command = buffer.toString();

                System.out.println();

                if (command.trim().equals("exit")) {
                    break;
                }

                System.out.print("$ ");

                buffer.setLength(0);
            }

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