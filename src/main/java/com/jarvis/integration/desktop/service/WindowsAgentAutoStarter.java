package com.jarvis.integration.desktop.service;

import jakarta.annotation.PreDestroy;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Automatically starts the local loopback {@code windows-agent} process on Windows when the
 * backend boots (unless already running or explicitly disabled), and terminates only the process
 * it started on shutdown.
 */
@Component
public class WindowsAgentAutoStarter {

    private static final Logger log = LoggerFactory.getLogger(WindowsAgentAutoStarter.class);

    private final WindowsAgentClient windowsAgentClient;
    private final boolean enabled;
    private final boolean autoStart;
    private final String workingDir;
    private final String agentUrl;
    private final String token;
    private final AtomicReference<Process> managedProcess = new AtomicReference<>();

    public WindowsAgentAutoStarter(
            WindowsAgentClient windowsAgentClient,
            @Value("${app.windows-agent.enabled:true}") boolean enabled,
            @Value("${app.windows-agent.auto-start:true}") boolean autoStart,
            @Value("${app.windows-agent.working-dir:}") String workingDir,
            @Value("${app.windows-agent.url:ws://127.0.0.1:8765}") String agentUrl,
            @Value("${app.windows-agent.token:}") String token
    ) {
        this.windowsAgentClient = windowsAgentClient;
        this.enabled = enabled;
        this.autoStart = autoStart;
        this.workingDir = workingDir != null ? workingDir.trim() : "";
        this.agentUrl = agentUrl != null ? agentUrl.trim() : "ws://127.0.0.1:8765";
        this.token = token != null ? token.trim() : "";
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        ensureAgentRunning();
    }

    public boolean ensureAgentRunning() {
        if (!shouldAttemptAutoStart(System.getProperty("os.name", ""))) {
            return false;
        }
        if (windowsAgentClient.isReachable()) {
            log.info("windows-agent is already reachable at {}; skipping duplicate auto-start.", agentUrl);
            return true;
        }
        Process existing = managedProcess.get();
        if (existing != null && existing.isAlive()) {
            return true;
        }

        Optional<Path> agentDirOpt = resolveAgentDirectory(workingDir);
        if (agentDirOpt.isEmpty()) {
            log.warn("Could not locate windows-agent/src/index.js; auto-start skipped.");
            return false;
        }

        Path agentDir = agentDirOpt.get();
        String nodeExe = resolveNodeExecutable();
        int port = parsePort(agentUrl);

        try {
            ProcessBuilder pb = new ProcessBuilder(nodeExe, "src/index.js");
            pb.directory(agentDir.toFile());
            pb.redirectErrorStream(true);
            pb.environment().put("AGENT_PORT", String.valueOf(port));
            pb.environment().put("TEJAS_AGENT_TOKEN", token);
            pb.environment().put("TEJAS_AGENT_LOCAL_SERVER", "true");

            Process process = pb.start();
            managedProcess.set(process);
            drainOutputAsync(process);

            for (int i = 0; i < 12; i++) {
                if (!process.isAlive()) {
                    log.warn("windows-agent exited prematurely with code {}", process.exitValue());
                    managedProcess.compareAndSet(process, null);
                    return false;
                }
                if (windowsAgentClient.isReachable()) {
                    log.info("Auto-started windows-agent (pid={}) on 127.0.0.1:{}", process.pid(), port);
                    return true;
                }
                Thread.sleep(250);
            }
            log.warn("Auto-started windows-agent (pid={}), still waiting on /health.", process.pid());
            return process.isAlive();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        } catch (IOException ex) {
            log.warn("Failed to auto-start windows-agent from {}: {}", agentDir, ex.getMessage());
            return false;
        }
    }

    boolean shouldAttemptAutoStart(String osName) {
        if (!enabled || !autoStart) {
            return false;
        }
        if (token.isBlank()) {
            log.warn("windows-agent auto-start skipped because TEJAS_AGENT_TOKEN is blank.");
            return false;
        }
        if (osName == null || !osName.toLowerCase(Locale.ROOT).contains("win")) {
            return false;
        }
        URI uri = URI.create(agentUrl);
        String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
        return "127.0.0.1".equals(host) || "localhost".equals(host);
    }

    Optional<Path> resolveAgentDirectory(String configuredDir) {
        List<Path> candidates = configuredDir != null && !configuredDir.isBlank()
                ? List.of(Path.of(configuredDir))
                : List.of(Path.of("windows-agent"), Path.of("..", "windows-agent"));
        for (Path raw : candidates) {
            Path normalized = raw.toAbsolutePath().normalize();
            if (Files.isRegularFile(normalized.resolve("src").resolve("index.js"))) {
                return Optional.of(normalized);
            }
        }
        return Optional.empty();
    }

    private String resolveNodeExecutable() {
        List<Path> candidates = List.of(
                Path.of("C:\\Program Files\\nodejs\\node.exe"),
                Path.of("C:\\Program Files (x86)\\nodejs\\node.exe")
        );
        for (Path candidate : candidates) {
            if (Files.isExecutable(candidate)) {
                return candidate.toString();
            }
        }
        return "node";
    }

    private int parsePort(String url) {
        URI uri = URI.create(url);
        return uri.getPort() > 0 ? uri.getPort() : 8765;
    }

    private void drainOutputAsync(Process process) {
        Thread reader = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    log.info("[windows-agent] {}", line);
                }
            } catch (IOException ignored) {
                // Stream closed on process exit
            }
        }, "windows-agent-log-reader");
        reader.setDaemon(true);
        reader.start();
    }

    @PreDestroy
    public void stopManagedAgent() {
        Process process = managedProcess.getAndSet(null);
        if (process == null || !process.isAlive()) {
            return;
        }
        log.info("Stopping managed windows-agent (pid={}) on backend shutdown.", process.pid());
        process.destroy();
        try {
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                process.destroyForcibly();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
        }
    }
}
