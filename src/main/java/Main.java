import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

import org.jline.terminal.Attributes;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

public class Main {

    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type", "pwd", "cd", "complete", "jobs");
    
    private static final Map<String, String> registeredCompletions = new HashMap<>();
    private static Path currentDir = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
    
    private static class Job {
        int jobNumber;
        long pid;
        String command;
        Process process;

        Job(int jobNumber, long pid, String command, Process process) {
            this.jobNumber = jobNumber;
            this.pid = pid;
            this.command = command;
            this.process = process;
        }
    }
    
    private static final List<Job> jobs = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Terminal terminal = TerminalBuilder.builder().system(true).build();
        
        Attributes attr = terminal.getAttributes();
        attr.setLocalFlag(Attributes.LocalFlag.ECHO, false);
        attr.setLocalFlag(Attributes.LocalFlag.ICANON, false);
        attr.setControlChar(Attributes.ControlChar.VMIN, 1);
        attr.setControlChar(Attributes.ControlChar.VTIME, 0);
        terminal.setAttributes(attr);

        Reader in = terminal.reader();
        PrintWriter out = terminal.writer();

        while (true) {
            String reapedOutput = reapJobs();
            if (!reapedOutput.isEmpty()) {
                System.out.print(reapedOutput);
                System.out.flush();
            }

            out.print("$ ");
            out.flush();

            StringBuilder line = new StringBuilder();
            int c;
            boolean eof = false;
            int consecutiveTabs = 0;

            while ((c = in.read()) != -1) {
                if (c == '\r' || c == '\n') {
                    out.println();
                    out.flush();
                    break;
                } else if (c == 4) { 
                    if (line.length() == 0) {
                        eof = true;
                        break;
                    }
                } else if (c == 3) { 
                    out.println("^C");
                    out.flush();
                    line.setLength(0);
                    consecutiveTabs = 0;
                    break;
                } else if (c == 127 || c == 8) { 
                    if (line.length() > 0) {
                        line.deleteCharAt(line.length() - 1);
                        out.print("\b \b");
                        out.flush();
                    }
                    consecutiveTabs = 0;
                } else if (c == '\t') { 
                    consecutiveTabs++;
                    String current = line.toString();
                    
                    int lastSpaceIndex = current.lastIndexOf(' ');
                    boolean isArgument = (lastSpaceIndex != -1);
                    String prefix = isArgument ? current.substring(lastSpaceIndex + 1) : current;
                    
                    if (isArgument) {
                        int firstSpace = current.indexOf(' ');
                        String commandName = current.substring(0, firstSpace);
                        
                        if (registeredCompletions.containsKey(commandName)) {
                            String scriptPath = registeredCompletions.get(commandName);
                            String currentWord = prefix;
                            String previousWord = "";
                            String textBeforeCurrent = current.substring(0, lastSpaceIndex);
                            int prevSpace = textBeforeCurrent.lastIndexOf(' ');
                            if (prevSpace != -1) {
                                previousWord = textBeforeCurrent.substring(prevSpace + 1);
                            } else {
                                previousWord = textBeforeCurrent;
                            }
                            
                            try {
                                ProcessBuilder pb = new ProcessBuilder(scriptPath, commandName, currentWord, previousWord);
                                Map<String, String> env = pb.environment();
                                env.put("COMP_LINE", current);
                                env.put("COMP_POINT", String.valueOf(current.getBytes(StandardCharsets.UTF_8).length));
                                Process process = pb.start();
                                String stdout = new String(process.getInputStream().readAllBytes()).trim();
                                process.waitFor();
                                
                                if (!stdout.isEmpty()) {
                                    String[] rawCandidates = stdout.split("\n");
                                    List<String> validCandidates = new ArrayList<>();
                                    for (String cand : rawCandidates) {
                                        String trimmed = cand.trim();
                                        if (!trimmed.isEmpty()) validCandidates.add(trimmed);
                                    }
                                    
                                    if (validCandidates.size() == 1) {
                                        String candidate = validCandidates.get(0);
                                        String completionText = candidate.startsWith(prefix) ? candidate.substring(prefix.length()) + " " : candidate + " ";
                                        out.print(completionText);
                                        out.flush();
                                        line.append(completionText);
                                        consecutiveTabs = 0;
                                    } else if (validCandidates.size() > 1) {
                                        Collections.sort(validCandidates);
                                        String lcp = validCandidates.get(0);
                                        for (int i = 1; i < validCandidates.size(); i++) {
                                            String cand = validCandidates.get(i);
                                            while (!cand.startsWith(lcp)) {
                                                lcp = lcp.substring(0, lcp.length() - 1);
                                                if (lcp.isEmpty()) break;
                                            }
                                        }
                                        
                                        if (lcp.startsWith(prefix) && lcp.length() > prefix.length()) {
                                            String completionText = lcp.substring(prefix.length());
                                            out.print(completionText);
                                            out.flush();
                                            line.append(completionText);
                                            consecutiveTabs = 0;
                                        } else {
                                            if (consecutiveTabs == 1) {
                                                out.print('\u0007');
                                                out.flush();
                                            } else if (consecutiveTabs >= 2) {
                                                out.println();
                                                out.print(String.join("  ", validCandidates));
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
                                } else {
                                    out.print('\u0007');
                                    out.flush();
                                    consecutiveTabs = 0;
                                }
                                continue; 
                            } catch (Exception e) {
                                out.print('\u0007');
                                out.flush();
                                consecutiveTabs = 0;
                                continue;
                            }
                        }
                    }
                    
                    List<String> matches = new ArrayList<>();
                    if (isArgument) {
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
                            for (File f : files) if (f.getName().startsWith(filePrefix)) matchedFiles.add(f);
                        }
                        matchedFiles.sort(Comparator.comparing(File::getName));
                        
                        if (matchedFiles.size() == 1) {
                            File matchedFile = matchedFiles.get(0);
                            String completionText = matchedFile.getName().substring(filePrefix.length());
                            completionText += matchedFile.isDirectory() ? "/" : " ";
                            out.print(completionText);
                            out.flush();
                            line.append(completionText);
                            consecutiveTabs = 0;
                        } else if (matchedFiles.size() > 1) {
                            String lcp = matchedFiles.get(0).getName();
                            for (int i = 1; i < matchedFiles.size(); i++) {
                                String name = matchedFiles.get(i).getName();
                                while (!name.startsWith(lcp)) {
                                    lcp = lcp.substring(0, lcp.length() - 1);
                                    if (lcp.isEmpty()) break;
                                }
                            }
                            if (lcp.length() > filePrefix.length()) {
                                String completionText = lcp.substring(filePrefix.length());
                                out.print(completionText);
                                out.flush();
                                line.append(completionText);
                                consecutiveTabs = 0;
                            } else {
                                if (consecutiveTabs == 1) {
                                    out.print('\u0007');
                                    out.flush();
                                } else if (consecutiveTabs >= 2) {
                                    out.println();
                                    List<String> displayMatches = new ArrayList<>();
                                    for (File f : matchedFiles) displayMatches.add(f.getName() + (f.isDirectory() ? "/" : ""));
                                    out.print(String.join("  ", displayMatches));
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
                    } else {
                        Set<String> candidates = new HashSet<>(BUILTINS);
                        String pathEnv = System.getenv("PATH");
                        if (pathEnv != null) {
                            for (String dir : pathEnv.split(File.pathSeparator)) {
                                File pathDir = new File(dir);
                                if (pathDir.isDirectory()) {
                                    File[] files = pathDir.listFiles();
                                    if (files != null) {
                                        for (File f : files) if (f.canExecute() && !f.isDirectory()) candidates.add(f.getName());
                                    }
                                }
                            }
                        }
                        for (String cand : candidates) if (cand.startsWith(prefix)) matches.add(cand);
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
                } else if (c == 27) { 
                    int next1 = in.read();
                    if (next1 == '[') in.read(); 
                    consecutiveTabs = 0;
                } else {
                    line.append((char) c);
                    out.print((char) c);
                    out.flush();
                    consecutiveTabs = 0;
                }
            }

            if (eof || c == -1) break;

            String lineStr = line.toString().trim();
            if (lineStr.isEmpty()) continue;

            List<String> tokens = tokenize(lineStr);

            String stdoutRedirectFile = null;
            String stderrRedirectFile = null;
            boolean appendStdout = false;
            boolean appendStderr = false;
            List<String> commandTokens = new ArrayList<>();

            for (int i = 0; i < tokens.size(); i++) {
                String token = tokens.get(i);
                if (token.equals(">") || token.equals("1>")) {
                    if (i + 1 < tokens.size()) { stdoutRedirectFile = tokens.get(i + 1); appendStdout = false; i++; } else commandTokens.add(token);
                } else if (token.equals(">>") || token.equals("1>>")) {
                    if (i + 1 < tokens.size()) { stdoutRedirectFile = tokens.get(i + 1); appendStdout = true; i++; } else commandTokens.add(token);
                } else if (token.equals("2>")) {
                    if (i + 1 < tokens.size()) { stderrRedirectFile = tokens.get(i + 1); appendStderr = false; i++; } else commandTokens.add(token);
                } else if (token.equals("2>>")) {
                    if (i + 1 < tokens.size()) { stderrRedirectFile = tokens.get(i + 1); appendStderr = true; i++; } else commandTokens.add(token);
                } else commandTokens.add(token);
            }

            boolean isBackground = false;
            if (!commandTokens.isEmpty() && commandTokens.get(commandTokens.size() - 1).equals("&")) {
                isBackground = true;
                commandTokens.remove(commandTokens.size() - 1);
            }

            if (commandTokens.isEmpty()) continue;

            List<List<String>> pipelineCommands = new ArrayList<>();
            List<String> currentCmd = new ArrayList<>();
            boolean hasPipe = false;
            for (String token : commandTokens) {
                if (token.equals("|")) {
                    if (!currentCmd.isEmpty()) {
                        pipelineCommands.add(currentCmd);
                        currentCmd = new ArrayList<>();
                    }
                    hasPipe = true;
                } else {
                    currentCmd.add(token);
                }
            }
            if (!currentCmd.isEmpty()) {
                pipelineCommands.add(currentCmd);
            }

            String[] output;
            if (hasPipe) {
                output = runPipeline(pipelineCommands, isBackground, stdoutRedirectFile, appendStdout, stderrRedirectFile, appendStderr);
            } else {
                output = executeCommand(pipelineCommands.get(0), isBackground, stdoutRedirectFile, appendStdout, stderrRedirectFile, appendStderr);
            }
            
            if (isBackground) {
                stdoutRedirectFile = null;
                stderrRedirectFile = null;
            }

            String stdout = output[0];
            String stderr = output[1];

            if (stdoutRedirectFile != null) {
                if (appendStdout) Files.writeString(currentDir.resolve(stdoutRedirectFile), stdout, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                else Files.writeString(currentDir.resolve(stdoutRedirectFile), stdout, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            } else {
                System.out.print(stdout);
            }

            if (stderrRedirectFile != null) {
                if (appendStderr) Files.writeString(currentDir.resolve(stderrRedirectFile), stderr, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                else Files.writeString(currentDir.resolve(stderrRedirectFile), stderr, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
            } else {
                System.err.print(stderr);
            }
        }
    }

    private static String reapJobs() {
        List<Job> currentJobs = new ArrayList<>(jobs);
        currentJobs.sort(Comparator.comparingInt(j -> j.jobNumber));
        int size = currentJobs.size();
        StringBuilder sb = new StringBuilder();
        List<Job> toRemove = new ArrayList<>();
        
        for (int i = 0; i < size; i++) {
            Job job = currentJobs.get(i);
            char marker = ' ';
            if (i == size - 1) marker = '+';
            else if (i == size - 2) marker = '-';
            
            boolean isAlive = job.process.isAlive();
            if (!isAlive) {
                String cmdStr = job.command;
                if (cmdStr.endsWith(" &")) cmdStr = cmdStr.substring(0, cmdStr.length() - 2);
                sb.append(String.format("[%d]%c  %-24s%s\n", job.jobNumber, marker, "Done", cmdStr));
                toRemove.add(job);
            }
        }
        jobs.removeAll(toRemove);
        return sb.toString();
    }

    private static String[] executeCommand(List<String> tokens, boolean isBackground,
                                           String stdoutRedirectFile, boolean appendStdout,
                                           String stderrRedirectFile, boolean appendStderr) throws Exception {
        String command = tokens.get(0);

        if (BUILTINS.contains(command)) {
            return executeBuiltin(tokens);
        }

        return runExternal(tokens, isBackground, stdoutRedirectFile, appendStdout, stderrRedirectFile, appendStderr);
    }

    private static String[] executeBuiltin(List<String> tokens) throws Exception {
        String command = tokens.get(0);
        switch (command) {
            case "exit":
                if (tokens.size() > 1) {
                    try { System.exit(Integer.parseInt(tokens.get(1))); } catch (NumberFormatException e) { System.exit(1); }
                } else System.exit(0);
                return new String[]{"", ""};
            case "echo": return new String[]{String.join(" ", tokens.subList(1, tokens.size())) + "\n", ""};
            case "pwd": return new String[]{currentDir.toString() + "\n", ""};
            case "cd":
                if (tokens.size() < 2) return new String[]{"", ""};
                String targetDir = tokens.get(1);
                if (targetDir.equals("~")) {
                    targetDir = System.getenv("HOME");
                    if (targetDir == null) targetDir = System.getProperty("user.home");
                }
                Path newPath = currentDir.resolve(targetDir).toAbsolutePath().normalize();
                if (Files.isDirectory(newPath)) { currentDir = newPath; return new String[]{"", ""}; }
                else return new String[]{"", "cd: " + tokens.get(1) + ": No such file or directory\n"};
            case "type":
                if (tokens.size() < 2) return new String[]{"", ""};
                String target = tokens.get(1);
                if (BUILTINS.contains(target)) return new String[]{target + " is a shell builtin\n", ""};
                String path = findExecutable(target);
                if (path != null) return new String[]{target + " is " + path + "\n", ""};
                return new String[]{target + ": not found\n", ""};
            case "complete":
                if (tokens.size() >= 2) {
                    String flag = tokens.get(1);
                    if (flag.equals("-C") && tokens.size() >= 4) { registeredCompletions.put(tokens.get(3), tokens.get(2)); return new String[]{"", ""}; } 
                    else if (flag.equals("-p") && tokens.size() >= 3) {
                        String cmdName = tokens.get(2);
                        if (registeredCompletions.containsKey(cmdName)) return new String[]{"complete -C '" + registeredCompletions.get(cmdName) + "' " + cmdName + "\n", ""};
                        else return new String[]{"", "complete: " + cmdName + ": no completion specification\n"};
                    } 
                    else if (flag.equals("-r") && tokens.size() >= 3) { registeredCompletions.remove(tokens.get(2)); return new String[]{"", ""}; }
                }
                return new String[]{"", ""};
            case "jobs":
                List<Job> currentJobs = new ArrayList<>(jobs);
                currentJobs.sort(Comparator.comparingInt(j -> j.jobNumber));
                int size = currentJobs.size();
                StringBuilder sb = new StringBuilder();
                List<Job> toRemove = new ArrayList<>();
                for (int i = 0; i < size; i++) {
                    Job job = currentJobs.get(i);
                    char marker = ' ';
                    if (i == size - 1) marker = '+';
                    else if (i == size - 2) marker = '-';
                    boolean isAlive = job.process.isAlive();
                    String status = isAlive ? "Running" : "Done";
                    String cmdStr = job.command;
                    if (!isAlive) {
                        if (cmdStr.endsWith(" &")) cmdStr = cmdStr.substring(0, cmdStr.length() - 2);
                        toRemove.add(job);
                    }
                    sb.append(String.format("[%d]%c  %-24s%s\n", job.jobNumber, marker, status, cmdStr));
                }
                jobs.removeAll(toRemove);
                return new String[]{sb.toString(), ""};
            default:
                return new String[]{"", ""};
        }
    }

    private static String[] runPipeline(List<List<String>> commands, boolean isBackground,
                                        String stdoutRedirectFile, boolean appendStdout,
                                        String stderrRedirectFile, boolean appendStderr) throws Exception {
        if (isBackground) {
            Thread t = new Thread(() -> {
                try { runPipelineInternal(commands, stdoutRedirectFile, appendStdout, stderrRedirectFile, appendStderr); } 
                catch (Exception e) { e.printStackTrace(); }
            });
            t.start();
            
            int nextJobNumber = 1;
            for (Job j : jobs) if (j.jobNumber >= nextJobNumber) nextJobNumber = j.jobNumber + 1;
            long pid = t.getId();
            System.out.println("[" + nextJobNumber + "] " + pid);
            System.out.flush();
            
            StringBuilder cmdSb = new StringBuilder();
            for (int i = 0; i < commands.size(); i++) {
                cmdSb.append(String.join(" ", commands.get(i)));
                if (i < commands.size() - 1) cmdSb.append(" | ");
            }
            String cmdStr = cmdSb.toString() + " &";
            
            jobs.add(new Job(nextJobNumber, pid, cmdStr, new Process() {
                public OutputStream getOutputStream() { return null; }
                public InputStream getInputStream() { return null; }
                public InputStream getErrorStream() { return null; }
                public int waitFor() throws InterruptedException { t.join(); return 0; }
                public int exitValue() { return 0; }
                public void destroy() { t.interrupt(); }
                public boolean isAlive() { return t.isAlive(); }
                public long pid() { return pid; }
            }));
            return new String[]{"", ""};
        }

        return runPipelineInternal(commands, stdoutRedirectFile, appendStdout, stderrRedirectFile, appendStderr);
    }

    private static String[] runPipelineInternal(List<List<String>> commands, 
                                                String stdoutRedirectFile, boolean appendStdout,
                                                String stderrRedirectFile, boolean appendStderr) throws Exception {
        int n = commands.size();
        boolean allExternal = true;
        for (List<String> cmd : commands) {
            if (BUILTINS.contains(cmd.get(0))) {
                allExternal = false;
                break;
            }
        }

        ProcessBuilder.Redirect outRedirect = ProcessBuilder.Redirect.INHERIT;
        if (stdoutRedirectFile != null) {
            File outFile = currentDir.resolve(stdoutRedirectFile).toFile();
            outRedirect = appendStdout ? ProcessBuilder.Redirect.appendTo(outFile) : ProcessBuilder.Redirect.to(outFile);
        }

        ProcessBuilder.Redirect errRedirect = ProcessBuilder.Redirect.INHERIT;
        if (stderrRedirectFile != null) {
            File errFile = currentDir.resolve(stderrRedirectFile).toFile();
            errRedirect = appendStderr ? ProcessBuilder.Redirect.appendTo(errFile) : ProcessBuilder.Redirect.to(errFile);
        }

        if (allExternal) {
            List<ProcessBuilder> pbs = new ArrayList<>();
            for (List<String> cmd : commands) {
                pbs.add(new ProcessBuilder(cmd).directory(currentDir.toFile()));
            }
            for (int i = 0; i < n; i++) {
                pbs.get(i).redirectError(errRedirect);
            }
            pbs.get(n - 1).redirectOutput(outRedirect);
            
            List<Process> procs = ProcessBuilder.startPipeline(pbs);
            for (Process p : procs) p.waitFor();
            return new String[]{"", ""};
        }

        // Mixed pipeline execution using Threads and Piped Streams
        Thread[] threads = new Thread[n];
        PipedInputStream[] pipedIns = new PipedInputStream[n];
        PipedOutputStream[] pipedOuts = new PipedOutputStream[n];
        
        for (int i = 0; i < n - 1; i++) {
            pipedIns[i] = new PipedInputStream();
            pipedOuts[i] = new PipedOutputStream(pipedIns[i]);
        }

        OutputStream finalOut;
        boolean finalOutIsSystemOut = false;
        if (stdoutRedirectFile == null) {
            finalOut = System.out;
            finalOutIsSystemOut = true;
        } else {
            File f = currentDir.resolve(stdoutRedirectFile).toFile();
            finalOut = new FileOutputStream(f, appendStdout);
        }

        OutputStream finalErr;
        boolean finalErrIsSystemErr = false;
        if (stderrRedirectFile == null) {
            finalErr = System.err;
            finalErrIsSystemErr = true;
        } else {
            File f = currentDir.resolve(stderrRedirectFile).toFile();
            finalErr = new FileOutputStream(f, appendStderr);
        }

        for (int i = 0; i < n; i++) {
            final int idx = i;
            final List<String> cmd = commands.get(i);
            final InputStream inStream = (i == 0) ? new ByteArrayInputStream(new byte[0]) : pipedIns[i - 1];
            final OutputStream outStream = (i == n - 1) ? finalOut : pipedOuts[i];
            
            threads[i] = new Thread(() -> {
                try {
                    if (BUILTINS.contains(cmd.get(0))) {
                        String[] res = executeBuiltin(cmd);
                        outStream.write(res[0].getBytes());
                        outStream.flush();
                        finalErr.write(res[1].getBytes());
                        finalErr.flush();
                    } else {
                        ProcessBuilder pb = new ProcessBuilder(cmd).directory(currentDir.toFile());
                        if (stderrRedirectFile != null) {
                            File errFile = currentDir.resolve(stderrRedirectFile).toFile();
                            pb.redirectError(ProcessBuilder.Redirect.appendTo(errFile));
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }
                        
                        Process p = pb.start();
                        
                        Thread pumpIn = new Thread(() -> {
                            try {
                                byte[] buf = new byte[4096];
                                int len;
                                while ((len = inStream.read(buf)) != -1) {
                                    p.getOutputStream().write(buf, 0, len);
                                    p.getOutputStream().flush();
                                }
                                p.getOutputStream().close();
                            } catch (IOException e) {}
                        });
                        pumpIn.start();
                        
                        Thread pumpOut = new Thread(() -> {
                            try {
                                byte[] buf = new byte[4096];
                                int len;
                                while ((len = p.getInputStream().read(buf)) != -1) {
                                    outStream.write(buf, 0, len);
                                    outStream.flush();
                                }
                            } catch (IOException e) {}
                        });
                        pumpOut.start();
                        
                        p.waitFor();
                        pumpIn.join();
                        pumpOut.join();
                    }
                    if (idx == n - 1 && !finalOutIsSystemOut) outStream.close();
                    if (idx < n - 1) pipedOuts[idx].close();
                } catch (Exception e) {
                    e.printStackTrace();
                }
            });
            threads[i].start();
        }
        
        for (Thread t : threads) t.join();
        
        if (!finalOutIsSystemOut) finalOut.close();
        if (!finalErrIsSystemErr) finalErr.close();
        
        return new String[]{"", ""};
    }

    private static String[] runExternal(List<String> tokens, boolean isBackground,
                                        String stdoutRedirectFile, boolean appendStdout,
                                        String stderrRedirectFile, boolean appendStderr) throws InterruptedException {
        ProcessBuilder pb = new ProcessBuilder(tokens);
        pb.directory(currentDir.toFile());

        if (isBackground) {
            if (stdoutRedirectFile != null) {
                File outFile = currentDir.resolve(stdoutRedirectFile).toFile();
                pb.redirectOutput(appendStdout ? ProcessBuilder.Redirect.appendTo(outFile) : ProcessBuilder.Redirect.to(outFile));
            } else pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);

            if (stderrRedirectFile != null) {
                File errFile = currentDir.resolve(stderrRedirectFile).toFile();
                pb.redirectError(appendStderr ? ProcessBuilder.Redirect.appendTo(errFile) : ProcessBuilder.Redirect.to(errFile));
            } else pb.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        try {
            Process process = pb.start();
            if (isBackground) {
                long pid = process.pid();
                int nextJobNumber = 1;
                for (Job j : jobs) if (j.jobNumber >= nextJobNumber) nextJobNumber = j.jobNumber + 1;
                System.out.println("[" + nextJobNumber + "] " + pid);
                System.out.flush();
                String cmdStr = String.join(" ", tokens) + " &";
                jobs.add(new Job(nextJobNumber, pid, cmdStr, process));
                return new String[]{"", ""};
            }

            String stdout;
            try (InputStream is = process.getInputStream()) { stdout = new String(is.readAllBytes()); }
            String stderr;
            try (InputStream es = process.getErrorStream()) { stderr = new String(es.readAllBytes()); }
            process.waitFor();
            return new String[]{stdout, stderr};
        } catch (IOException e) {
            return new String[]{"", tokens.get(0) + ": command not found\n"};
        }
    }

    private static String findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(File.pathSeparator)) {
            Path path = Path.of(dir, command);
            if (Files.isRegularFile(path) && Files.isExecutable(path)) return path.toString();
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
            if (inSingleQuotes) {
                if (c == '\'') inSingleQuotes = false;
                else current.append(c);
                continue;
            }
            if (inDoubleQuotes) {
                if (c == '"') inDoubleQuotes = false;
                else if (c == '\\') {
                    if (i + 1 < input.length()) {
                        char next = input.charAt(i + 1);
                        if (next == '\\' || next == '"' || next == '$' || next == '`' || next == '\n') { current.append(next); i++; } 
                        else current.append('\\');
                    } else current.append('\\');
                } else current.append(c);
                continue;
            }
            switch (c) {
                case '\'': inSingleQuotes = true; break;
                case '"': inDoubleQuotes = true; break;
                case '\\': if (i + 1 < input.length()) current.append(input.charAt(++i)); break;
                default:
                    if (Character.isWhitespace(c)) {
                        if (current.length() > 0) { tokens.add(current.toString()); current.setLength(0); }
                    } else current.append(c);
            }
        }
        if (current.length() > 0) tokens.add(current.toString());
        return tokens;
    }
}