import java.io.File;
import java.util.Scanner;
import java.util.Set;

public class Main {
    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        Set<String> builtins = Set.of("echo", "exit", "type");

        while (true) {
            System.out.print("$ ");

            String input = scanner.nextLine();

            if (input.equals("exit")) {
                break;
            } else if (input.startsWith("echo ")) {
                System.out.println(input.substring(5));
            } else if (input.startsWith("type ")) {

                String command = input.substring(5);

                // Check builtins first
                if (builtins.contains(command)) {
                    System.out.println(command + " is a shell builtin");
                    continue;
                }

                // Search PATH
                String pathEnv = System.getenv("PATH");
                String[] directories = pathEnv.split(File.pathSeparator);

                boolean found = false;

                for (String dir : directories) {
                    File file = new File(dir, command);

                    if (file.exists() && file.isFile() && file.canExecute()) {
                        System.out.println(command + " is " + file.getAbsolutePath());
                        found = true;
                        break;
                    }
                }

                if (!found) {
                    System.out.println(command + ": not found");
                }

            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}