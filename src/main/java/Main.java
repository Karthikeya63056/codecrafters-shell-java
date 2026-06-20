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
                "pwd",
                "cd"
        );

        File currentDirectory =
                new File(System.getProperty("user.dir")).getCanonicalFile();

        while (true) {
            System.out.print("$ ");

            if (!scanner.hasNextLine()) {
                break;
            }

            String input = scanner.nextLine().trim();

            if (input.isEmpty()) {
                continue;
            }

            // exit
            if (input.equals("exit") || input.equals("exit 0")) {
                break;
            }

            // echo
            if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
                continue;
            }

            // pwd
            if (input.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());
                continue;
            }

            // cd
            if (input.startsWith("cd ")) {
                String path = input.substring(3).trim();

                // Handle cd ~
                if (path.equals("~")) {
                    path = System.getenv("HOME");
                }

                File targetDirectory;

                if (new File(path).isAbsolute()) {
                    targetDirectory = new File(path);
                } else {
                    targetDirectory = new File(currentDirectory, path);
                }

                targetDirectory = targetDirectory.getCanonicalFile();

                if (targetDirectory.exists()
                        && targetDirectory.isDirectory()) {

                    currentDirectory = targetDirectory;

                } else {
                    System.out.println(
                            "cd: " + path + ": No such file or directory"
                    );
                }

                continue;
            }

            // type
            if (input.startsWith("type ")) {
                String command = input.substring(5).trim();

                if (builtins.contains(command)) {
                    System.out.println(command + " is a shell builtin");
                } else {
                    File executable = findExecutable(command);

                    if (executable != null) {
                        System.out.println(
                                command + " is "
                                        + executable.getAbsolutePath()
                        );
                    } else {
                        System.out.println(command + ": not found");
                    }
                }

                continue;
            }

            // external commands
            String[] parts = input.split("\\s+");
            String command = parts[0];

            File executable = findExecutable(command);

            if (executable != null) {
                List<String> commandLine = Arrays.asList(parts);

                ProcessBuilder processBuilder =
                        new ProcessBuilder(commandLine);

                processBuilder.directory(currentDirectory);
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