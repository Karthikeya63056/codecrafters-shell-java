import java.io.File;
import java.util.Arrays;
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

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);

        Set<String> builtins = Set.of(
                "echo",
                "exit",
                "type",
                "pwd"
        );

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            // exit builtin
            if (input.equals("exit")) {
                break;
            }

            // echo builtin
            if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
                continue;
            }

            // pwd builtin
            if (input.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
                continue;
            }

            // type builtin
            if (input.startsWith("type ")) {
                String command = input.substring(5);

                if (builtins.contains(command)) {
                    System.out.println(command + " is a shell builtin");
                } else {
                    File executable = findExecutable(command);

                    if (executable != null) {
                        System.out.println(
                                command + " is " + executable.getAbsolutePath()
                        );
                    } else {
                        System.out.println(command + ": not found");
                    }
                }

                continue;
            }

            // External command execution
            String[] parts = input.split("\\s+");
            String command = parts[0];

            File executable = findExecutable(command);

            if (executable != null) {
                List<String> commandLine = Arrays.asList(parts);

                ProcessBuilder processBuilder =
                        new ProcessBuilder(commandLine);

                processBuilder.inheritIO();

                Process process = processBuilder.start();
                process.waitFor();
            } else {
                System.out.println(command + ": command not found");
            }
        }

        scanner.close();
    }
}