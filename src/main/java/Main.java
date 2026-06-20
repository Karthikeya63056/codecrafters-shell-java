import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static Path currentDirectory =
            Paths.get(System.getProperty("user.dir"));

    public static void main(String[] args) throws Exception {

        Scanner scanner = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            System.out.flush();

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine();

            List<String> tokens = parseCommand(input);

            if (tokens.isEmpty()) {
                continue;
            }

            String command = tokens.get(0);

            switch (command) {

                case "exit":
                    if (tokens.size() > 1 && tokens.get(1).equals("0")) {
                        return;
                    }
                    break;

                case "echo":
                    for (int i = 1; i < tokens.size(); i++) {
                        if (i > 1) {
                            System.out.print(" ");
                        }
                        System.out.print(tokens.get(i));
                    }
                    System.out.println();
                    break;

                case "pwd":
                    System.out.println(currentDirectory.toAbsolutePath());
                    break;

                case "cd":
                    handleCd(tokens);
                    break;

                case "type":
                    handleType(tokens);
                    break;

                default:
                    runExternalCommand(tokens);
                    break;
            }
        }
    }

    private static void handleCd(List<String> tokens) {
        if (tokens.size() < 2) {
            return;
        }

        String target = tokens.get(1);

        if (target.equals("~")) {
            target = System.getenv("HOME");
        }

        Path newPath;

        if (Paths.get(target).isAbsolute()) {
            newPath = Paths.get(target);
        } else {
            newPath = currentDirectory.resolve(target).normalize();
        }

        if (Files.exists(newPath) && Files.isDirectory(newPath)) {
            currentDirectory = newPath;
        } else {
            System.out.println("cd: " + target + ": No such file or directory");
        }
    }

    private static void handleType(List<String> tokens) {
        if (tokens.size() < 2) {
            return;
        }

        String cmd = tokens.get(1);

        Set<String> builtins = Set.of(
                "echo",
                "exit",
                "type",
                "pwd",
                "cd"
        );

        if (builtins.contains(cmd)) {
            System.out.println(cmd + " is a shell builtin");
            return;
        }

        String pathEnv = System.getenv("PATH");

        if (pathEnv != null) {
            for (String dir : pathEnv.split(":")) {
                Path executable = Paths.get(dir, cmd);

                if (Files.exists(executable)
                        && Files.isRegularFile(executable)
                        && Files.isExecutable(executable)) {
                    System.out.println(cmd + " is " + executable);
                    return;
                }
            }
        }

        System.out.println(cmd + ": not found");
    }

    private static void runExternalCommand(List<String> tokens) {
        try {
            ProcessBuilder pb = new ProcessBuilder(tokens);
            pb.directory(currentDirectory.toFile());

            Process process = pb.start();

            try (BufferedReader reader =
                         new BufferedReader(
                                 new InputStreamReader(
                                         process.getInputStream()))) {

                String line;

                while ((line = reader.readLine()) != null) {
                    System.out.println(line);
                }
            }

            process.waitFor();

        } catch (Exception e) {
            System.out.println(tokens.get(0) + ": not found");
        }
    }

    /**
     * Supports:
     * - single quotes
     * - double quotes
     * - quoted/unquoted concatenation
     * - whitespace preservation inside quotes
     */
    private static List<String> parseCommand(String input) {

        List<String> result = new ArrayList<>();

        StringBuilder current = new StringBuilder();

        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {

            char c = input.charAt(i);

            if (inSingleQuote) {
                if (c == '\'') {
                    inSingleQuote = false;
                } else {
                    current.append(c);
                }
                continue;
            }

            if (inDoubleQuote) {
                if (c == '"') {
                    inDoubleQuote = false;
                } else {
                    current.append(c);
                }
                continue;
            }

            if (c == '\'') {
                inSingleQuote = true;
            } else if (c == '"') {
                inDoubleQuote = true;
            } else if (Character.isWhitespace(c)) {

                if (current.length() > 0) {
                    result.add(current.toString());
                    current.setLength(0);
                }

            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            result.add(current.toString());
        }

        return result;
    }
}