import org.jline.reader.Candidate;
import org.jline.reader.Completer;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.ParsedLine;
import org.jline.reader.impl.DefaultParser;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

import java.util.List;

public class Main {

    public static void main(String[] args) throws Exception {

        Terminal terminal = TerminalBuilder.builder()
                .system(true)
                .build();

        Completer completer = (reader, line, candidates) -> {
            String word = line.word();

            if ("echo".startsWith(word)) {
                candidates.add(new Candidate("echo"));
            }

            if ("exit".startsWith(word)) {
                candidates.add(new Candidate("exit"));
            }
        };

        LineReader reader = LineReaderBuilder.builder()
                .terminal(terminal)
                .parser(new DefaultParser())
                .completer(completer)
                .build();

        while (true) {
            String input = reader.readLine("$ ");

            if (input.equals("exit")) {
                System.exit(0);
            }

            System.out.println(input + ": command not found");
        }
    }
}