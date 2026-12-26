package com.deploysync.model.weblogic.service;

import com.deploysync.model.eardeployment.DeploymentResult;
import com.deploysync.model.weblogic.WeblogicConnection;
import com.deploysync.model.weblogic.dto.WeblogicDeploymentInfo;
import com.deploysync.model.weblogic.dto.WeblogicMetadataResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;
import java.net.http.HttpClient;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class WeblogicService {
    private static final int MAX_ERROR_LENGTH = 220;
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration REDEPLOY_TIMEOUT = Duration.ofMinutes(5);
    private static final Pattern HTML_TITLE_PATTERN =
            Pattern.compile("<title>(.*?)</title>", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final String APP_DEPLOYMENTS_PATH =
            "/domainConfig/appDeployments?links=none&fields=name,applicationName,moduleType,absoluteSourcePath,sourcePath,targets";
    private static final String SERVERS_PATH =
            "/domainConfig/servers?links=none&fields=name,listenAddress,listenPort";
    private static final String CLUSTERS_PATH =
            "/domainConfig/clusters?links=none&fields=name";

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(DEFAULT_TIMEOUT)
            .build();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public DeploymentResult stop(WeblogicConnection connection) {
        return summarize(post(connection, "stop", "{}"), connection, "Stop");
    }

    public DeploymentResult start(WeblogicConnection connection) {
        return summarize(post(connection, "start", "{}"), connection, "Start");
    }

    public DeploymentResult redeploy(WeblogicConnection connection) {
        return summarize(post(connection, "redeploy", "{}"), connection, "Redeploy");
    }

    public DeploymentResult checkState(WeblogicConnection connection) {
        DeploymentResult raw = post(connection, "getState", "{\"target\":\"" + connection.target() + "\"}");
        if (!raw.success()) {
            return raw;
        }

        try {
            JsonNode node = objectMapper.readTree(raw.message());
            String state = node.path("return").asText("UNKNOWN");
            return new DeploymentResult(true, connection.appName() + " on " + connection.target() + " is " + state);
        } catch (IOException e) {
            return new DeploymentResult(false, "Unexpected response: " + raw.message());
        }
    }

    /**
     * Fetches deployed {@code .ear} applications and configured server/cluster targets from WebLogic {@code domainConfig}.
     */
    public WeblogicMetadataResult fetchMetadata(String host, int port, String username, String password) {
        String cleanHost = host != null ? host.trim() : "";
        if (cleanHost.isEmpty()) {
            return WeblogicMetadataResult.failure("Application Server Host / IP is required.");
        }
        if (port < 1 || port > 65535) {
            return WeblogicMetadataResult.failure("Application Server port must be between 1 and 65535.");
        }

        String baseUrl = "http://" + cleanHost + ":" + port + "/management/weblogic/latest";

        DeploymentResult deploymentsRaw = sendRequest(
                baseUrl + APP_DEPLOYMENTS_PATH, "GET", null, username, password, DEFAULT_TIMEOUT);
        if (!deploymentsRaw.success()) {
            return WeblogicMetadataResult.failure(deploymentsRaw.message());
        }

        DeploymentResult serversRaw = sendRequest(
                baseUrl + SERVERS_PATH, "GET", null, username, password, DEFAULT_TIMEOUT);
        if (!serversRaw.success()) {
            return WeblogicMetadataResult.failure(serversRaw.message());
        }

        DeploymentResult clustersRaw = sendRequest(
                baseUrl + CLUSTERS_PATH, "GET", null, username, password, DEFAULT_TIMEOUT);

        try {
            List<WeblogicDeploymentInfo> earDeployments = parseEarDeployments(
                    objectMapper.readTree(deploymentsRaw.message()));

            Set<String> targets = new LinkedHashSet<>();
            collectNames(objectMapper.readTree(serversRaw.message()), targets);
            if (clustersRaw.success()) {
                collectNames(objectMapper.readTree(clustersRaw.message()), targets);
            }
            for (WeblogicDeploymentInfo deployment : earDeployments) {
                targets.addAll(deployment.targets());
            }

            String summary = earDeployments.isEmpty()
                    ? "Connected, but no .ear deployments were found."
                    : "Loaded " + earDeployments.size() + " .ear deployment(s), " + targets.size() + " target(s).";

            return new WeblogicMetadataResult(true, summary, earDeployments, new ArrayList<>(targets));
        } catch (IOException e) {
            return WeblogicMetadataResult.failure("Failed to parse WebLogic response: " + e.getMessage());
        }
    }

    private List<WeblogicDeploymentInfo> parseEarDeployments(JsonNode root) {
        List<WeblogicDeploymentInfo> deployments = new ArrayList<>();
        for (JsonNode item : root.path("items")) {
            String moduleType = item.path("moduleType").asText("");
            if (!"ear".equalsIgnoreCase(moduleType)) {
                continue;
            }

            String name = item.path("name").asText("").trim();
            if (name.isEmpty()) {
                continue;
            }

            String appName = item.path("applicationName").asText(name).trim();
            String absPath = item.path("absoluteSourcePath").asText("").trim();
            String relPath = item.path("sourcePath").asText("").trim();
            String masterFilePath = !absPath.isEmpty() ? absPath : relPath;

            List<String> itemTargets = new ArrayList<>();
            for (JsonNode targetNode : item.path("targets")) {
                JsonNode identity = targetNode.path("identity");
                if (identity.isArray() && identity.size() >= 2) {
                    String targetName = identity.get(1).asText("").trim();
                    if (!targetName.isEmpty()) {
                        itemTargets.add(targetName);
                    }
                }
            }

            deployments.add(new WeblogicDeploymentInfo(name, appName, moduleType, masterFilePath, itemTargets));
        }
        return deployments;
    }

    private void collectNames(JsonNode root, Set<String> names) {
        for (JsonNode item : root.path("items")) {
            String name = item.path("name").asText("").trim();
            if (!name.isEmpty()) {
                names.add(name);
            }
        }
    }

    private DeploymentResult summarize(DeploymentResult raw, WeblogicConnection connection, String actionLabel) {
        if (!raw.success()) {
            return raw;
        }
        return new DeploymentResult(true,
                connection.appName() + " " + actionLabel.toLowerCase() + " request accepted on " + connection.target() + ".");
    }

    private DeploymentResult post(WeblogicConnection connection, String action, String bodyJson) {
        String uri = connection.baseUrl()
                + "/domainRuntime/deploymentManager/appDeploymentRuntimes/"
                + connection.appName()
                + "/" + action;
        return sendRequest(uri, "POST", bodyJson, connection.username(), connection.password(), REDEPLOY_TIMEOUT);
    }

    private DeploymentResult sendRequest(String uri, String method, String bodyJson,
                                         String username, String password, Duration timeout) {
        String credentials = username + ":" + password;
        String basicAuth = Base64.getEncoder().encodeToString(credentials.getBytes(StandardCharsets.UTF_8));

        URI parsedUri;
        try {
            parsedUri = URI.create(uri);
        } catch (IllegalArgumentException e) {
            return new DeploymentResult(false, "Invalid server URL. Check Host / IP and Port.");
        }

        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(parsedUri)
                .timeout(timeout)
                .header("Authorization", "Basic " + basicAuth)
                .header("X-Requested-By", "automation")
                .header("Accept", "application/json");

        if ("POST".equalsIgnoreCase(method)) {
            builder.header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson != null ? bodyJson : "{}"));
        } else {
            builder.GET();
        }

        try {
            HttpResponse<String> response = httpClient.send(builder.build(), HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() / 100 != 2) {
                return new DeploymentResult(false, summarizeHttpFailure(response.statusCode(), response.body()));
            }
            return new DeploymentResult(true, response.body());
        } catch (IOException e) {
            return new DeploymentResult(false, summarizeIoFailure(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new DeploymentResult(false, "Request interrupted.");
        }
    }

    private String summarizeHttpFailure(int statusCode, String body) {
        return switch (statusCode) {
            case 401 -> "Authentication failed (HTTP 401). Check Application Server username and password.";
            case 403 -> "Access denied (HTTP 403). Check Application Server user permissions.";
            case 404 -> "WebLogic REST endpoint not found (HTTP 404). Check host and port.";
            default -> "HTTP " + statusCode + ": " + summarizeError(body);
        };
    }

    private String summarizeIoFailure(IOException e) {
        if (e instanceof HttpConnectTimeoutException || e instanceof HttpTimeoutException) {
            return "Connection timed out. Check host, port, or network.";
        }
        if (e instanceof ConnectException) {
            return "Connection refused. Check host and port (is WebLogic running?).";
        }
        if (e instanceof UnknownHostException || e.getCause() instanceof UnresolvedAddressException) {
            return "Host could not be reached. Check Host / IP.";
        }
        String message = e.getMessage();
        if (message == null || message.isBlank()) {
            return "Request failed (" + e.getClass().getSimpleName() + ").";
        }
        return "Request failed: " + truncate(message.replaceAll("\\s+", " "));
    }

    private String summarizeError(String body) {
        if (body == null || body.isBlank()) {
            return "(no response body)";
        }

        try {
            JsonNode node = objectMapper.readTree(body);
            String detail = node.path("detail").asText(null);
            if (detail == null) {
                detail = node.path("message").asText(null);
            }
            if (detail != null && !detail.isBlank()) {
                return truncate(detail.replaceAll("\\s+", " "));
            }
        } catch (IOException e) {
            // not JSON - fall through to HTML / raw formatting below
        }

        String lower = body.stripLeading().toLowerCase(Locale.ROOT);
        if (lower.startsWith("<!doctype") || lower.startsWith("<html")) {
            Matcher titleMatcher = HTML_TITLE_PATTERN.matcher(body);
            if (titleMatcher.find()) {
                String title = titleMatcher.group(1).replaceAll("\\s+", " ").strip();
                if (!title.isEmpty()) {
                    return truncate(title);
                }
            }
            String stripped = body.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").strip();
            if (!stripped.isEmpty()) {
                return truncate(stripped);
            }
        }

        return truncate(body.replaceAll("\\s+", " "));
    }

    private String truncate(String text) {
        String trimmed = text.strip();
        return trimmed.length() > MAX_ERROR_LENGTH
                ? trimmed.substring(0, MAX_ERROR_LENGTH) + "..."
                : trimmed;
    }
}
