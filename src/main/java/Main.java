import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static File findExecutable(String command) {
        String pathEnv = System.getenv("PATH");

        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(File.pathSeparator)) {
            File file = new File(dir, command);

            if (file.exists() && file.isFile() && file.canExecute()) {
                return file;
            }
        }

        return null;
    }

    private static List<String> parseCommand(String input) {
        List<String> args = new ArrayList<>();

        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (ch == '\'') {
                inSingleQuotes = !inSingleQuotes;
                continue;
            }

            if (Character.isWhitespace(ch) && !inSingleQuotes) {
                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(ch);
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        Set<String> builtins = Set.of(
                "echo",
                "exit",
                "type",
                "pwd",
                "cd"
        );

        File currentDirectory =
                new File(System.getProperty("user.dir"))
                        .getCanonicalFile();

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine();

            if (input.trim().isEmpty()) {
                continue;
            }

            List<String> tokens = parseCommand(input);

            if (tokens.isEmpty()) {
                continue;
            }

            String command = tokens.get(0);

            // exit
            if (command.equals("exit")) {
                if (tokens.size() == 1 ||
                        (tokens.size() == 2 &&
                                tokens.get(1).equals("0"))) {
                    break;
                }
            }

            // echo
            if (command.equals("echo")) {
                for (int i = 1; i < tokens.size(); i++) {
                    if (i > 1) {
                        System.out.print(" ");
                    }
                    System.out.print(tokens.get(i));
                }
                System.out.println();
                continue;
            }

            // pwd
            if (command.equals("pwd")) {
                System.out.println(
                        currentDirectory.getAbsolutePath()
                );
                continue;
            }

            // cd
            if (command.equals("cd")) {

                if (tokens.size() < 2) {
                    continue;
                }

                String path = tokens.get(1);

                if (path.equals("~")) {
                    path = System.getenv("HOME");
                }

                File targetDirectory;

                if (new File(path).isAbsolute()) {
                    targetDirectory = new File(path);
                } else {
                    targetDirectory =
                            new File(currentDirectory, path);
                }

                targetDirectory =
                        targetDirectory.getCanonicalFile();

                if (targetDirectory.exists()
                        && targetDirectory.isDirectory()) {

                    currentDirectory = targetDirectory;

                } else {
                    System.out.println(
                            "cd: " + path
                                    + ": No such file or directory"
                    );
                }

                continue;
            }

            // type
            if (command.equals("type")) {

                if (tokens.size() < 2) {
                    continue;
                }

                String target = tokens.get(1);

                if (builtins.contains(target)) {
                    System.out.println(
                            target + " is a shell builtin"
                    );
                } else {
                    File executable =
                            findExecutable(target);

                    if (executable != null) {
                        System.out.println(
                                target + " is "
                                        + executable.getAbsolutePath()
                        );
                    } else {
                        System.out.println(
                                target + ": not found"
                        );
                    }
                }

                continue;
            }

            // external commands
            File executable = findExecutable(command);

            if (executable != null) {

                ProcessBuilder processBuilder =
                        new ProcessBuilder(tokens);

                processBuilder.directory(currentDirectory);
                processBuilder.inheritIO();

                Process process = processBuilder.start();
                process.waitFor();

            } else {
                System.out.println(
                        command + ": command not found"
                );
            }
        }

        scanner.close();
    }
}