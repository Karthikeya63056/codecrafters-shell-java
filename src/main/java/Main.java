import java.io.File;
import java.util.Arrays;
import java.util.List;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static File findExecutable(String command) {
        String pathEnv = System.getenv("PATH");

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

        Set<String> builtins = Set.of("echo", "exit", "type");

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            if (input.equals("exit")) {
                break;
            }

            if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
                continue;
            }

            if (input.startsWith("type ")) {
                String command = input.substring(5);

                if (builtins.contains(command)) {
                    System.out.println(command + " is a shell builtin");
                } else {
                    File executable = findExecutable(command);

                    if (executable != null) {
                        System.out.println(command + " is " + executable.getAbsolutePath());
                    } else {
                        System.out.println(command + ": not found");
                    }
                }

                continue;
            }

            // External command execution
            String[] parts = input.split(" ");

            File executable = findExecutable(parts[0]);

            if (executable != null) {
                List<String> commandLine = Arrays.asList(parts);

                ProcessBuilder pb = new ProcessBuilder(commandLine);
                pb.inheritIO();

                Process process = pb.start();
                process.waitFor();
            } else {
                System.out.println(parts[0] + ": command not found");
            }
        }
    }
}