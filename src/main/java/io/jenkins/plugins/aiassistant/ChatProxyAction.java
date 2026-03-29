package io.jenkins.plugins.aiassistant;

import hudson.Extension;
import hudson.model.RootAction;
import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.logging.Logger;
import org.kohsuke.stapler.StaplerRequest2;
import org.kohsuke.stapler.StaplerResponse2;
import org.kohsuke.stapler.verb.GET;
import org.kohsuke.stapler.verb.POST;

@Extension
public class ChatProxyAction implements RootAction {

    private static final Logger LOGGER = Logger.getLogger(ChatProxyAction.class.getName());

    private final HttpClient httpClient =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    @Override
    public String getIconFileName() {
        return null;
    }

    @Override
    public String getDisplayName() {
        return "AI Assistant";
    }

    @Override
    public String getUrlName() {
        return "ai-assistant";
    }

    public int getPort() {
        return SidecarManager.getInstance().getPort();
    }

    @GET
    public void doHealth(StaplerRequest2 req, StaplerResponse2 rsp) throws IOException {
        proxySidecarGet("/health", rsp);
    }

    @POST
    public void doChat(StaplerRequest2 req, StaplerResponse2 rsp) throws IOException {
        String body;
        try {
            body = new String(req.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IOException e) {
            sendError(rsp, 400, "Failed to read request body");
            return;
        }

        String sidecarUrl = getSidecarBaseUrl() + "/chat";
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(sidecarUrl))
                    .timeout(Duration.ofSeconds(30))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            rsp.setContentType("application/json");
            rsp.setStatus(response.statusCode());
            rsp.getWriter().write(response.body());
        } catch (ConnectException | HttpTimeoutException e) {
            sendError(rsp, 503, "Sidecar unavailable: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            sendError(rsp, 503, "Request interrupted");
        }
    }

    private void proxySidecarGet(String path, StaplerResponse2 rsp) throws IOException {
        String sidecarUrl = getSidecarBaseUrl() + path;
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(sidecarUrl))
                    .timeout(Duration.ofSeconds(30))
                    .GET()
                    .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            rsp.setContentType("application/json");
            rsp.setStatus(response.statusCode());
            rsp.getWriter().write(response.body());
        } catch (ConnectException | HttpTimeoutException e) {
            sendError(rsp, 503, "Sidecar unavailable: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            sendError(rsp, 503, "Request interrupted");
        }
    }

    private String getSidecarBaseUrl() {
        return "http://127.0.0.1:" + getPort();
    }

    private void sendError(StaplerResponse2 rsp, int status, String detail) throws IOException {
        rsp.setContentType("application/json");
        rsp.setStatus(status);
        rsp.getWriter().write("{\"error\":\"Sidecar unavailable\",\"detail\":\"" + escapeJson(detail) + "\"}");
    }

    private static String escapeJson(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
