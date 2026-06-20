import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Main {

    private static Path currentDirectory = Paths.get(System.getProperty("user.dir"));

    private static final Set<String> BUILTINS = Set.of(
            "echo",
            "exit",
            "type",
            "pwd",
            "cd");

    public static void main(String[] args) {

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
                    return;

                case "echo":
                    handleEcho(tokens);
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

    private static void handleEcho(List<String> tokens) {

        for (int i = 1; i < tokens.size(); i++) {

            if (i > 1) {
                System.out.print(" ");
            }

            System.out.print(tokens.get(i));
        }

        System.out.println();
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
            System.out.println(
                    "cd: " + target + ": No such file or directory");
        }
    }

    private static void handleType(List<String> tokens) {

        if (tokens.size() < 2) {
            return;
        }

        String cmd = tokens.get(1);

        if (BUILTINS.contains(cmd)) {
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
            pb.redirectErrorStream(true);

            Process process = pb.start();

            try (InputStream in = process.getInputStream()) {
                in.transferTo(System.out);
            }

            process.waitFor();

        } catch (Exception e) {
            System.out.println(tokens.get(0) + ": not found");
        }
    }

    private static List<String> parseCommand(String input) {

        List<String> tokens = new ArrayList<>();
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

                if (c == '\\') {

                    if (i + 1 < input.length()) {

                        char next = input.charAt(i + 1);

                        if (next == '"' || next == '\\') {
                            current.append(next);
                            i++;
                        } else {
                            current.append('\\');
                        }

                    } else {
                        current.append('\\');
                    }

                    continue;
                }

                if (c == '"') {
                    inDoubleQuote = false;
                    continue;
                }

                current.append(c);
                continue;
            }

            if (c == '\\') {

                if (i + 1 < input.length()) {
                    current.append(input.charAt(i + 1));
                    i++;
                }

                continue;
            }

            if (c == '\'') {
                inSingleQuote = true;
                continue;
            }

            if (c == '"') {
                inDoubleQuote = true;
                continue;
            }

            if (Character.isWhitespace(c)) {

                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }

                continue;
            }

            current.append(c);
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }
}