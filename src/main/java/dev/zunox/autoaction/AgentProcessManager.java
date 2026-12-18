package dev.zunox.autoaction;

import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Extracts the bundled Python agent and starts it with the local bridge token.
 * The process is local to this Minecraft client and is stopped with the game.
 */
public final class AgentProcessManager {
    private static final Path AGENT_DIR = FabricLoader.getInstance().getConfigDir().resolve("autoaction").resolve("agent");
    private static final Path TOKEN_FILE = FabricLoader.getInstance().getConfigDir().resolve("autoaction-agent.token");
    private static final Path LOG_FILE = AGENT_DIR.resolve("agent.log");
    private static final List<String> RESOURCES = List.of(
            "agent.py", "pathfinding.py", "progression.py", "recipes.py", "skills.py", "survival_tasks.py", "knowledge.json"
    );

    private static volatile String status = "Agent wird vorbereitet";
    private static volatile Process process;
    private static volatile boolean stopping;
    private static Thread supervisor;

    private AgentProcessManager() {}

    public static String status() {
        Process current = process;
        if (current != null && current.isAlive()) return "Python-Agent läuft";
        return status;
    }

    public static synchronized void start() {
        if (supervisor != null && supervisor.isAlive()) return;
        stopping = false;
        supervisor = new Thread(AgentProcessManager::supervise, "AutoAction-AgentSupervisor");
        supervisor.setDaemon(true);
        supervisor.start();
    }

    public static synchronized void stop() {
        stopping = true;
        Process current = process;
        if (current != null) {
            current.destroy();
            try {
                if (!current.waitFor(2, TimeUnit.SECONDS)) current.destroyForcibly();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                current.destroyForcibly();
            }
        }
        process = null;
        if (supervisor != null) supervisor.interrupt();
        supervisor = null;
        status = "Agent gestoppt";
    }

    private static void supervise() {
        while (!stopping) {
            try {
                extractAgent();
                List<String> python = findPython();
                if (python == null) {
                    status = "Python 3.10+ fehlt – bitte installieren";
                    waitBeforeRetry();
                    continue;
                }
                if (!Files.isRegularFile(TOKEN_FILE)) {
                    status = "Bridge-Token fehlt";
                    waitBeforeRetry();
                    continue;
                }

                var command = new java.util.ArrayList<>(python);
                command.add("-u");
                command.add(AGENT_DIR.resolve("agent.py").toString());
                command.add("--token-file");
                command.add(TOKEN_FILE.toString());
                command.add("--interval");
                command.add("1.0");

                Files.createDirectories(AGENT_DIR);
                ProcessBuilder builder = new ProcessBuilder(command);
                builder.directory(AGENT_DIR.toFile());
                builder.redirectErrorStream(true);
                builder.redirectOutput(ProcessBuilder.Redirect.appendTo(LOG_FILE.toFile()));
                status = "Python-Agent startet";
                Process started = builder.start();
                process = started;
                status = "Python-Agent läuft";
                int exitCode = started.waitFor();
                process = null;
                if (!stopping) {
                    status = "Agent beendet (Code " + exitCode + ") – Neustart in 5 s";
                    Thread.sleep(5000);
                }
            } catch (InterruptedException exception) {
                if (!stopping) Thread.currentThread().interrupt();
                break;
            } catch (Exception exception) {
                process = null;
                status = "Agent-Startfehler: " + safeMessage(exception);
                waitBeforeRetry();
            }
        }
    }

    private static void extractAgent() throws IOException {
        Files.createDirectories(AGENT_DIR);
        for (String name : RESOURCES) {
            Path destination = AGENT_DIR.resolve(name);
            // Preserve a user's local knowledge file; update executable code on each mod update.
            if ("knowledge.json".equals(name) && Files.exists(destination)) continue;
            String resource = "autoaction/agent/" + name;
            try (InputStream input = AgentProcessManager.class.getClassLoader().getResourceAsStream(resource)) {
                if (input == null) throw new IOException("Agent-Ressource fehlt: " + resource);
                Files.copy(input, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static List<String> findPython() {
        List<List<String>> candidates = System.getProperty("os.name", "").toLowerCase().contains("win")
                ? List.of(List.of("py", "-3"), List.of("python"), List.of("python3"))
                : List.of(List.of("python3"), List.of("python"));
        for (List<String> candidate : candidates) {
            Process probe = null;
            try {
                var probeCommand = new java.util.ArrayList<>(candidate);
                probeCommand.add("-c");
                probeCommand.add("import sys; print('%d.%d' % sys.version_info[:2]); sys.exit(0 if sys.version_info >= (3, 10) else 1)");
                probe = new ProcessBuilder(probeCommand).redirectErrorStream(true).start();
                if (probe.waitFor(4, TimeUnit.SECONDS) && probe.exitValue() == 0) return candidate;
            } catch (Exception ignored) {
                // Try the next standard interpreter name.
            } finally {
                if (probe != null && probe.isAlive()) probe.destroyForcibly();
            }
        }
        return null;
    }

    private static void waitBeforeRetry() {
        try {
            Thread.sleep(Duration.ofSeconds(15).toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private static String safeMessage(Exception exception) {
        String message = exception.getMessage();
        return message == null || message.isBlank() ? exception.getClass().getSimpleName()
                : message.replace('\n', ' ').replace('\r', ' ');
    }
}
