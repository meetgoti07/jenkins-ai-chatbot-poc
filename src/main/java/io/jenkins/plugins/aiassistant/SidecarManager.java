package io.jenkins.plugins.aiassistant;

import hudson.Extension;
import hudson.ExtensionList;
import hudson.Launcher;
import hudson.init.InitMilestone;
import hudson.init.Initializer;
import hudson.init.Terminator;
import hudson.model.TaskListener;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.logging.Level;
import java.util.logging.Logger;
import jenkins.model.Jenkins;

@Extension
public class SidecarManager implements hudson.ExtensionPoint {

    private static final Logger LOGGER = Logger.getLogger(SidecarManager.class.getName());
    private static final String[] SIDECAR_FILES = {"app.py", "requirements.txt"};
    private static final int MAX_HEALTH_ATTEMPTS = 30;
    private static final int MAX_PORT_RETRIES = 3;

    private volatile int port;
    private volatile boolean healthy;
    private volatile Process process;

    public static SidecarManager getInstance() {
        return ExtensionList.lookupSingleton(SidecarManager.class);
    }

    @Initializer(after = InitMilestone.EXTENSIONS_AUGMENTED)
    public static void init() {
        getInstance().start();
    }

    @Terminator
    public static void tearDown() {
        getInstance().stop();
    }

    public int getPort() {
        return port;
    }

    public boolean isHealthy() {
        return healthy;
    }

    private void start() {
        if (!isPythonAvailable()) {
            LOGGER.log(Level.SEVERE, "Python 3 is not found on PATH. AI Assistant sidecar cannot start.");
            PythonNotFoundMonitor.get().activate();
            return;
        }

        File rootDir = Jenkins.get().getRootDir();
        File sidecarDir = new File(rootDir, "ai-sidecar");
        File depsDir = new File(sidecarDir, "deps");

        try {
            extractSidecarFiles(sidecarDir);
        } catch (IOException e) {
            LOGGER.log(Level.SEVERE, "Failed to extract sidecar files", e);
            return;
        }

        if (!depsDir.exists()) {
            if (!installDependencies(sidecarDir, depsDir)) {
                return;
            }
        }

        for (int retry = 0; retry < MAX_PORT_RETRIES; retry++) {
            try {
                port = findFreePort();
                spawnSidecar(sidecarDir, depsDir);
                if (waitForHealthy()) {
                    LOGGER.log(Level.INFO, "AI Assistant sidecar started on port {0}, PID {1}", new Object[] {
                        port, process.pid()
                    });
                    PythonNotFoundMonitor.get().deactivate();
                    return;
                }
                LOGGER.log(Level.WARNING, "Sidecar health check failed on port {0}, retrying...", port);
                killProcess();
            } catch (IOException e) {
                LOGGER.log(Level.WARNING, "Failed to start sidecar on attempt " + (retry + 1), e);
            }
        }

        LOGGER.log(Level.SEVERE, "AI Assistant sidecar failed to start after {0} attempts", MAX_PORT_RETRIES);
        healthy = false;
    }

    private void stop() {
        if (process == null || !process.isAlive()) {
            return;
        }
        LOGGER.log(Level.INFO, "Stopping AI Assistant sidecar (PID {0})", process.pid());
        killProcess();
        LOGGER.log(Level.INFO, "AI Assistant sidecar stopped");
    }

    private void killProcess() {
        if (process == null) {
            return;
        }
        process.destroy();
        try {
            boolean exited = process.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
            if (!exited) {
                LOGGER.log(Level.WARNING, "Sidecar did not exit gracefully, forcing termination");
                process.destroyForcibly();
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
        healthy = false;
    }

    private boolean isPythonAvailable() {
        try {
            ProcessBuilder pb = new ProcessBuilder("python3", "--version");
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean finished = p.waitFor(10, java.util.concurrent.TimeUnit.SECONDS);
            if (finished && p.exitValue() == 0) {
                return true;
            }
        } catch (IOException | InterruptedException e) {
            // python3 not found
        }
        return false;
    }

    private void extractSidecarFiles(File sidecarDir) throws IOException {
        if (!sidecarDir.exists() && !sidecarDir.mkdirs()) {
            throw new IOException("Failed to create sidecar directory: " + sidecarDir);
        }
        for (String filename : SIDECAR_FILES) {
            try (InputStream is = getClass().getResourceAsStream("/sidecar/" + filename)) {
                if (is == null) {
                    throw new IOException("Sidecar resource not found: /sidecar/" + filename);
                }
                Files.copy(is, new File(sidecarDir, filename).toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private boolean installDependencies(File sidecarDir, File depsDir) {
        LOGGER.log(Level.INFO, "Installing sidecar dependencies (first run only)...");
        try {
            ProcessBuilder pb = new ProcessBuilder(
                    "pip3", "install", "-r", "requirements.txt", "--target", depsDir.getAbsolutePath());
            pb.directory(sidecarDir);
            pb.redirectErrorStream(true);
            Process p = pb.start();
            boolean finished = p.waitFor(120, java.util.concurrent.TimeUnit.SECONDS);
            if (!finished || p.exitValue() != 0) {
                LOGGER.log(Level.SEVERE, "pip install failed. Ensure pip3 is installed and network is available.");
                PythonNotFoundMonitor.get().activate();
                return false;
            }
            LOGGER.log(Level.INFO, "Sidecar dependencies installed successfully");
            return true;
        } catch (IOException | InterruptedException e) {
            LOGGER.log(Level.SEVERE, "Failed to install sidecar dependencies", e);
            PythonNotFoundMonitor.get().activate();
            return false;
        }
    }

    private int findFreePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private void spawnSidecar(File sidecarDir, File depsDir) throws IOException {
        TaskListener listener = TaskListener.NULL;
        Launcher.LocalLauncher launcher = new Launcher.LocalLauncher(listener);

        hudson.EnvVars envVars = new hudson.EnvVars();
        envVars.put("PYTHONPATH", depsDir.getAbsolutePath());
        envVars.put("PORT", String.valueOf(port));

        hudson.Proc proc = launcher.launch()
                .cmds("python3", "-m", "uvicorn", "app:app", "--host", "127.0.0.1", "--port", String.valueOf(port))
                .envs(envVars)
                .pwd(sidecarDir)
                .start();

        // Get the underlying Process from the Proc wrapper
        // Proc.kill() is available but we need Process for waitFor with timeout
        this.process = getUnderlyingProcess(proc);
    }

    private Process getUnderlyingProcess(hudson.Proc proc) {
        // hudson.Proc wraps a Process; we need the Process for waitFor(timeout).
        // Proc doesn't expose the underlying Process directly, so use reflection.
        try {
            java.lang.reflect.Field f = proc.getClass().getDeclaredField("proc");
            f.setAccessible(true);
            return (Process) f.get(proc);
        } catch (Exception e) {
            LOGGER.log(Level.WARNING, "Could not access underlying Process from Proc wrapper", e);
            return null;
        }
    }

    private boolean waitForHealthy() {
        HttpClient client =
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

        for (int i = 1; i <= MAX_HEALTH_ATTEMPTS; i++) {
            try {
                Thread.sleep(1000);
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create("http://127.0.0.1:" + port + "/health"))
                        .timeout(Duration.ofSeconds(5))
                        .GET()
                        .build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                if (response.statusCode() == 200) {
                    healthy = true;
                    return true;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            } catch (Exception e) {
                if (i >= 10) {
                    LOGGER.log(Level.WARNING, "Sidecar health check attempt {0}/{1} failed: {2}", new Object[] {
                        i, MAX_HEALTH_ATTEMPTS, e.getMessage()
                    });
                }
            }
        }

        LOGGER.log(Level.SEVERE, "Sidecar failed all {0} health check attempts", MAX_HEALTH_ATTEMPTS);
        return false;
    }
}
