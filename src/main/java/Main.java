import java.io.*;
import java.nio.file.*;
import java.util.*;

import org.jline.terminal.Attributes;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

public class Main {

    // Added "complete" to the set of builtins
    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type", "pwd", "cd", "complete");
    
    // Maintain the current directory state
    private static Path currentDir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();

    public static void main(String[] args) throws Exception {
        Terminal terminal = TerminalBuilder.builder().system(true).build();
        
        // Put terminal in raw mode to handle TAB and backslashes manually without JLine interfering
        Attributes attr = terminal.getAttributes();
        attr.setLocalFlag(Attributes.LocalFlag.ECHO, false);
        attr.setLocalFlag(Attributes.LocalFlag.ICANON, false);
        attr.setControlChar(Attributes.ControlChar.VMIN, 1);
        attr.setControlChar(Attributes.ControlChar.VTIME, 0);
        terminal.setAttributes(attr);

        Reader in = terminal.reader();
        PrintWriter out = terminal.writer();

        while (true) {
            out.print("$ ");
            out.flush();

            StringBuilder line = new StringBuilder();
            int c;
            boolean eof = false;
            int consecutiveTabs = 0; // Track consecutive TAB presses

            while ((c = in.read()) != -1) {
                if (c == '\r' || c == '\n') {
                    out.println();
                    out.flush();
                    break;
                } else if (c == 4) { // Ctrl+D
                    if (line.length() == 0) {
                        eof = true;
                        break;
                    }
                } else if (c == 3) { // Ctrl+C
                    out.println("^C");
                    out.flush();
                    line.setLength(0);
                    consecutiveTabs = 0;
                    break;
                } else if (c == 127 || c == 8) { // Backspace
                    if (line.length() > 0) {
                        line.deleteCharAt(line.length() - 1);
                        out.print("\b \b");
                        out.flush();
                    }
                    consecutiveTabs = 0;
                } else if (c == '\t') { // TAB Autocompletion
                    consecutiveTabs++;
                    String current = line.toString();
                    
                    // Extract the text after the last space. 
                    // This naturally isolates the current argument being typed, regardless of its position.
                    int lastSpaceIndex = current.lastIndexOf(' ');
                    boolean isArgument = (lastSpaceIndex != -1);
                    String prefix = isArgument ? current.substring(lastSpaceIndex + 1) : current;
                    
                    List<String> matches = new ArrayList<>();
                    
                    if (isArgument) {
                        // Filename/Directory completion
                        String dirPath = "";
                        String filePrefix = prefix;
                        int lastSlash = prefix.lastIndexOf('/');
                        
                        if (lastSlash != -1) {
                            dirPath = prefix.substring(0, lastSlash + 1);
                            filePrefix = prefix.substring(lastSlash + 1);
                        }
                        
                        File searchDir = currentDir.resolve(dirPath).toFile();
                        File[] files = searchDir.listFiles();
                        List<File> matchedFiles = new ArrayList<>();
                        
                        if (files != null) {
                            for (File f : files) {
                                if (f.getName().startsWith(filePrefix)) {
                                    matchedFiles.add(f);
                                }
                            }
                        }
                        matchedFiles.sort(Comparator.comparing(File::getName));
                        
                        if (matchedFiles.size() == 1) {
                            File matchedFile = matchedFiles.get(0);
                            String completionText = matchedFile.getName().substring(filePrefix.length());
                            
                            // Append '/' for directories, ' ' for files
                            if (matchedFile.isDirectory()) {
                                completionText += "/";
                            } else {
                                completionText += " ";
                            }
                            
                            out.print(completionText);
                            out.flush();
                            line.append(completionText);
                            consecutiveTabs = 0;
                        } else if (matchedFiles.size() > 1) {
                            // Calculate Longest Common Prefix (LCP)
                            String lcp = matchedFiles.get(0).getName();
                            for (int i = 1; i < matchedFiles.size(); i++) {
                                String name = matchedFiles.get(i).getName();
                                while (!name.startsWith(lcp)) {
                                    lcp = lcp.substring(0, lcp.length() - 1);
                                    if (lcp.isEmpty()) break;
                                }
                            }
                            
                            if (lcp.length() > filePrefix.length()) {
                                // Complete to LCP (no trailing space or slash)
                                String completionText = lcp.substring(filePrefix.length());
                                out.print(completionText);
                                out.flush();
                                line.append(completionText);
                                consecutiveTabs = 0;
                            } else {
                                // LCP doesn't extend the current prefix
                                if (consecutiveTabs == 1) {
                                    out.print('\u0007');
                                    out.flush();
                                } else if (consecutiveTabs >= 2) {
                                    out.println();
                                    List<String> displayMatches = new ArrayList<>();
                                    for (File f : matchedFiles) {
                                        if (f.isDirectory()) {
                                            displayMatches.add(f.getName() + "/");
                                        } else {
                                            displayMatches.add(f.getName());
                                        }
                                    }
                                    out.print(String.join("  ", displayMatches));
                                    out.println();
                                    out.print("$ ");
                                    out.print(line.toString());
                                    out.flush();
                                    consecutiveTabs = 0;
                                }
                            }
                        } else {
                            // 0 matches: leave input unchanged and ring bell
                            out.print('\u0007');
                            out.flush();
                            consecutiveTabs = 0;
                        }
                    } else {
                        // Command completion
                        Set<String> candidates = new HashSet<>(BUILTINS);
                        String pathEnv = System.getenv("PATH");
                        if (pathEnv != null) {
                            for (String dir : pathEnv.split(File.pathSeparator)) {
                                File pathDir = new File(dir);
                                if (pathDir.isDirectory()) {
                                    File[] files = pathDir.listFiles();
                                    if (files != null) {
                                        for (File f : files) {
                                            if (f.canExecute() && !f.isDirectory()) {
                                                candidates.add(f.getName());
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        for (String cand : candidates) {
                            if (cand.startsWith(prefix)) {
                                matches.add(cand);
                            }
                        }
                        Collections.sort(matches);

                        if (matches.size() == 1) {
                            String match = matches.get(0);
                            String completion = match.substring(prefix.length()) + " ";
                            out.print(completion);
                            out.flush();
                            line.append(completion);
                            consecutiveTabs = 0;
                        } else if (matches.size() > 1) {
                            String commonPrefix = matches.get(0);
                            for (int i = 1; i < matches.size(); i++) {
                                while (!matches.get(i).startsWith(commonPrefix)) {
                                    commonPrefix = commonPrefix.substring(0, commonPrefix.length() - 1);
                                    if (commonPrefix.isEmpty()) break;
                                }
                            }
                            
                            if (commonPrefix.length() > prefix.length()) {
                                String completion = commonPrefix.substring(prefix.length());
                                out.print(completion);
                                out.flush();
                                line.append(completion);
                                consecutiveTabs = 0;
                            } else {
                                if (consecutiveTabs == 1) {
                                    out.print('\u0007');
                                    out.flush();
                                } else if (consecutiveTabs >= 2) {
                                    out.println();
                                    out.print(String.join("  ", matches));
                                    out.println();
                                    out.print("$ ");
                                    out.print(line.toString());
                                    out.flush();
                                    consecutiveTabs = 0;
                                }
                            }
                        } else {
                            out.print('\u0007');
                            out.flush();
                            consecutiveTabs = 0;
                        }
                    }
                } else if (c == 27) { // ESC (Ignore Arrow keys etc)
                    int next1 = in.read();
                    if (next1 == '[') {
                        in.read(); // consume direction char
                    }
                    consecutiveTabs = 0;
                } else {
                    // Append and echo the character literally
                    line.append((char) c);
                    out.print((char) c);
                    out.flush();
                    consecutiveTabs = 0;
                }
            }

            if (eof || c == -1) {
                break;
            }

            String lineStr = line.toString().trim();
            if (lineStr.isEmpty()) {
                continue;
            }

            List<String> tokens = tokenize(lineStr);

            String stdoutRedirectFile = null;
            String stderrRedirectFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;
            List<String> commandTokens = new ArrayList<>();

            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);

                if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < tokens.size()) {
                        stdoutRedirectFile = tokens.get(i + 1);
                        appendStdout = false;
                        i++; // Skip the filename token
                    } else {
                        commandTokens.add(token);
                    }
                } else if (token.equals(">>") || token.equals("1>>")) {
                    if (i + 1 < tokens.size()) {
                        stdoutRedirectFile = tokens.get(i + 1);
                        appendStdout = true;
                        i++; // Skip the filename token
                    } else {
                        commandTokens.add(token);
                    }
                } else if (token.equals("2>")) {
                    if (i + 1 < tokens.size()) {
                        stderrRedirectFile = tokens.get(i + 1);
                        appendStderr = false;
                        i++; // Skip the filename token
                    } else {
                        commandTokens.add(token);
                    }
                } else if (token.equals("2>>")) {
                    if (i + 1 < tokens.size()) {
                        stderrRedirectFile = tokens.get(i + 1);
                        appendStderr = true;
                        i++; // Skip the filename token
                    } else {
                        commandTokens.add(token);
                    }
                } else {
                    commandTokens.add(token);
                }
            }

            if (commandTokens.isEmpty()) {
                continue;
            }

            String[] output = executeCommand(commandTokens);
            String stdout = output[0];
            String stderr = output[1];

            // Handle Standard Output
            if (stdoutRedirectFile != null) {
                if (appendStdout) {
                    Files.writeString(
                            currentDir.resolve(stdoutRedirectFile),
                            stdout,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.APPEND);
                } else {
                    Files.writeString(
                            currentDir.resolve(stdoutRedirectFile),
                            stdout,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING);
                }
            } else {
                System.out.print(stdout);
            }

            // Handle Standard Error
            if (stderrRedirectFile != null) {
                if (appendStderr) {
                    Files.writeString(
                            currentDir.resolve(stderrRedirectFile),
                            stderr,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.APPEND);
                } else {
                    Files.writeString(
                            currentDir.resolve(stderrRedirectFile),
                            stderr,
                            StandardOpenOption.CREATE,
                            StandardOpenOption.TRUNCATE_EXISTING);
                }
            } else {
                System.err.print(stderr);
            }
        }
    }

    private static String[] executeCommand(List<String> tokens) throws Exception {
        String command = tokens.get(0);

        switch (command) {
            case "exit":
                if (tokens.size() > 1) {
                    try {
                        System.exit(Integer.parseInt(tokens.get(1)));
                    } catch (NumberFormatException e) {
                        System.exit(1);
                    }
                } else {
                    System.exit(0);
                }
                return new String[]{"", ""};

            case "echo":
                return new String[]{String.join(" ", tokens.subList(1, tokens.size())) + "\n", ""};

            case "pwd":
                return new String[]{currentDir.toString() + "\n", ""};

            case "cd":
                if (tokens.size() < 2) {
                    return new String[]{"", ""};
                }
                String targetDir = tokens.get(1);
                
                // Handle home directory navigation
                if (targetDir.equals("~")) {
                    targetDir = System.getenv("HOME");
                    if (targetDir == null) {
                        targetDir = System.getProperty("user.home");
                    }
                }
                
                // Resolve against current directory to handle absolute and relative paths natively
                Path newPath = currentDir.resolve(targetDir).toAbsolutePath().normalize();
                if (Files.isDirectory(newPath)) {
                    currentDir = newPath;
                    return new String[]{"", ""};
                } else {
                    // CD errors are typically routed to standard error
                    return new String[]{"", "cd: " + tokens.get(1) + ": No such file or directory\n"};
                }

            case "type":
                if (tokens.size() < 2) {
                    return new String[]{"", ""};
                }

                String target = tokens.get(1);

                if (BUILTINS.contains(target)) {
                    return new String[]{target + " is a shell builtin\n", ""};
                }

                String path = findExecutable(target);

                if (path != null) {
                    return new String[]{target + " is " + path + "\n", ""};
                }

                return new String[]{target + ": not found\n", ""};

            case "complete":
                // Handle the -p flag: print error message for unregistered commands
                if (tokens.size() >= 2 && tokens.get(1).equals("-p")) {
                    if (tokens.size() >= 3) {
                        String cmdName = tokens.get(2);
                        return new String[]{"", "complete: " + cmdName + ": no completion specification\n"};
                    }
                }
                // No other behavior implemented yet
                return new String[]{"", ""};

            default:
                return runExternal(tokens);
        }
    }

    private static String[] runExternal(List<String> tokens) throws InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(tokens);
        
        // Ensure external processes execute in our managed directory state
        pb.directory(currentDir.toFile());

        try {
            Process process = pb.start();

            String stdout;
            try (InputStream is = process.getInputStream()) {
                stdout = new String(is.readAllBytes());
            }

            String stderr;
            try (InputStream es = process.getErrorStream()) {
                stderr = new String(es.readAllBytes());
            }

            process.waitFor();

            return new String[]{stdout, stderr};
            
        } catch (IOException e) {
            // Gracefully catch exceptions when the user attempts to run a non-existent binary
            return new String[]{"", tokens.get(0) + ": command not found\n"};
        }
    }

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");

        if (pathEnv == null) {
            return null;
        }

        for (String dir : pathEnv.split(File.pathSeparator)) {
            Path path = Path.of(dir, command);

            if (Files.isRegularFile(path) && Files.isExecutable(path)) {
                return path.toString();
            }
        }

        return null;
    }

    private static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();

        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            // Inside single quotes: everything is literal
            if (inSingleQuotes) {
                if (c == '\'') {
                    inSingleQuotes = false;
                } else {
                    current.append(c);
                }
                continue;
            }

            // Inside double quotes
            if (inDoubleQuotes) {
                if (c == '"') {
                    inDoubleQuotes = false;
                } else if (c == '\\') {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);

                        if (next == '\\' ||
                                next == '"' ||
                                next == '$' ||
                                next == '`' ||
                                next == '\n') {
                            current.append(next);
                            i++;
                        } else {
                            current.append('\\');
                        }
                    } else {
                        current.append('\\');
                    }
                } else {
                    current.append(c);
                }
                continue;
            }

            // Outside quotes
            switch (c) {
                case '\'':
                    inSingleQuotes = true;
                    break;

                case '"':
                    inDoubleQuotes = true;
                    break;

                case '\\':
                    if (i + 1 < input.length()) {
                        current.append(input.charAt(++i));
                    }
                    break;

                default:
                    if (Character.isWhitespace(c)) {
                        if (current.length() > 0) {
                            tokens.add(current.toString());
                            current.setLength(0);
                        }
                    } else {
                        current.append(c);
                    }
            }
        }

        if (current.length() > 0) {
            tokens.add(current.toString());
        }

        return tokens;
    }
}