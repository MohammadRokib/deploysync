package com.deploysync.model.reportserver.service;

import com.deploysync.model.reportserver.dto.ReportCatalogFolder;
import com.deploysync.model.reportserver.dto.ReportServerMetadataResult;
import org.springframework.stereotype.Service;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import java.io.IOException;
import java.io.StringReader;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Discovers BI Publisher data sources and catalog folders using {@code bi-security-login} session auth.
 */
@Service
public class ReportServerService {
    private static final Duration TIMEOUT = Duration.ofSeconds(30);
    private static final String DS_ENDPOINT = "/xmlpserver/servlet/res?cmd=ds";
    private static final String CATALOG_TREE_ENDPOINT = "/xmlpserver/servlet/action?action=catalog&t=FOLDER&f=";
    private static final String LOGIN_ENDPOINT = "/bi-security-login/login";

    private final Map<SessionKey, HttpClient> sessions = new ConcurrentHashMap<>();

    /**
     * Authenticates with the report server and retrieves configured data sources and root catalog folders.
     */
    public ReportServerMetadataResult fetchMetadata(String host, int port, String username, String password) {
        String rootUrl = buildRootUrl(host, port);
        SessionKey key = new SessionKey(rootUrl, username, password);

        try {
            LoginOutcome outcome = authenticate(rootUrl, username, password);
            if (!outcome.success()) {
                sessions.remove(key);
                return ReportServerMetadataResult.failure(outcome.errorMessage());
            }

            sessions.put(key, outcome.client());
            List<String> dataSources = parseDataSources(outcome.dataSourcesXml());
            List<ReportCatalogFolder> rootFolders = fetchFoldersWithClient(outcome.client(), rootUrl, "");

            String summary = "Loaded " + dataSources.size() + " data source(s), "
                    + rootFolders.size() + " root folder(s).";
            return new ReportServerMetadataResult(true, summary, dataSources, rootFolders);
        } catch (IOException e) {
            return ReportServerMetadataResult.failure("Request failed: " + e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ReportServerMetadataResult.failure("Request interrupted.");
        } catch (IllegalStateException e) {
            return ReportServerMetadataResult.failure(e.getMessage());
        }
    }

    /**
     * Fetches child folders under {@code folderPath} for lazy catalog tree expansion.
     */
    public List<ReportCatalogFolder> fetchChildFolders(String host, int port, String username,
                                                       String password, String folderPath) {
        String rootUrl = buildRootUrl(host, port);
        SessionKey key = new SessionKey(rootUrl, username, password);

        try {
            HttpClient client = sessions.get(key);
            if (client == null) {
                LoginOutcome outcome = authenticate(rootUrl, username, password);
                if (!outcome.success()) {
                    throw new IllegalStateException(outcome.errorMessage());
                }
                client = outcome.client();
                sessions.put(key, client);
            }

            try {
                return fetchFoldersWithClient(client, rootUrl, folderPath);
            } catch (SessionExpiredException expired) {
                LoginOutcome refreshed = authenticate(rootUrl, username, password);
                if (!refreshed.success()) {
                    sessions.remove(key);
                    throw new IllegalStateException(refreshed.errorMessage());
                }
                sessions.put(key, refreshed.client());
                return fetchFoldersWithClient(refreshed.client(), rootUrl, folderPath);
            }
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load folder contents: " + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Folder request interrupted.", e);
        }
    }

    private LoginOutcome authenticate(String rootUrl, String username, String password)
            throws IOException, InterruptedException {
        CookieManager cookieManager = new CookieManager(null, CookiePolicy.ACCEPT_ALL);

        HttpClient noRedirectClient = HttpClient.newBuilder()
                .cookieHandler(cookieManager)
                .followRedirects(HttpClient.Redirect.NEVER)
                .connectTimeout(TIMEOUT)
                .build();

        HttpClient client = HttpClient.newBuilder()
                .cookieHandler(cookieManager)
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(TIMEOUT)
                .build();

        HttpResponse<String> dsChallenge = noRedirectClient.send(
                HttpRequest.newBuilder()
                        .uri(URI.create(rootUrl + DS_ENDPOINT))
                        .timeout(TIMEOUT)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        if (dsChallenge.statusCode() == 200 && dsChallenge.body().trim().startsWith("<datasources")) {
            return LoginOutcome.ok(client, dsChallenge.body());
        }

        String location = dsChallenge.headers().firstValue("Location").orElse(null);
        if (location == null || location.isBlank()) {
            return LoginOutcome.fail("Unexpected response from Report Server (HTTP " + dsChallenge.statusCode() + ").");
        }

        URI loginPageUri = URI.create(rootUrl).resolve(location);
        String redirectToken = extractQueryParam(loginPageUri.getRawQuery(), "redirect");
        if (redirectToken == null || redirectToken.isBlank()) {
            return LoginOutcome.fail("Report Server login redirect token not found.");
        }

        client.send(
                HttpRequest.newBuilder()
                        .uri(loginPageUri)
                        .timeout(TIMEOUT)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.discarding()
        );

        String formBody = "j_username=" + urlEncode(username)
                + "&j_password=" + urlEncode(password)
                + "&j_redirect=" + urlEncode(redirectToken)
                + "&j_language=en";

        HttpResponse<String> loginResponse = client.send(
                HttpRequest.newBuilder()
                        .uri(URI.create(rootUrl + LOGIN_ENDPOINT))
                        .timeout(TIMEOUT)
                        .header("Content-Type", "application/x-www-form-urlencoded")
                        .POST(HttpRequest.BodyPublishers.ofString(formBody))
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        if (loginResponse.statusCode() / 100 != 2) {
            return LoginOutcome.fail("Authentication failed (HTTP " + loginResponse.statusCode()
                    + "). Check Report Server username and password.");
        }

        String body = loginResponse.body() != null ? loginResponse.body().trim() : "";
        if (!body.startsWith("<datasources")) {
            return LoginOutcome.fail("Authentication failed or unexpected Report Server response.");
        }

        return LoginOutcome.ok(client, body);
    }

    private List<ReportCatalogFolder> fetchFoldersWithClient(HttpClient client, String rootUrl, String folderPath)
            throws IOException, InterruptedException {
        String encodedPath = folderPath != null && !folderPath.isBlank()
                ? encodeCatalogPath(folderPath)
                : "";

        HttpResponse<String> response = client.send(
                HttpRequest.newBuilder()
                        .uri(URI.create(rootUrl + CATALOG_TREE_ENDPOINT + encodedPath))
                        .timeout(TIMEOUT)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofString()
        );

        String body = response.body() != null ? response.body().trim() : "";
        if (response.statusCode() == 302 || body.startsWith("<!DOCTYPE") || body.startsWith("<html")) {
            throw new SessionExpiredException();
        }
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("Catalog request failed (HTTP " + response.statusCode() + ").");
        }

        return parseFolders(body);
    }

    private List<String> parseDataSources(String xml) {
        Document doc = parseXml(xml);
        NodeList nodes = doc.getElementsByTagName("datasource");
        List<String> result = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            String name = nodes.item(i).getTextContent().trim();
            if (!name.isEmpty()) {
                result.add(name);
            }
        }
        return result;
    }

    private List<ReportCatalogFolder> parseFolders(String xml) {
        Document doc = parseXml(xml);
        NodeList nodes = doc.getElementsByTagName("folder");
        List<ReportCatalogFolder> folders = new ArrayList<>();
        for (int i = 0; i < nodes.getLength(); i++) {
            Element el = (Element) nodes.item(i);
            String rawPath = el.getAttribute("path");
            String decodedPath = URLDecoder.decode(rawPath.replace("+", "%2B"), StandardCharsets.UTF_8);
            String displayName = el.getTextContent().trim();
            if (!decodedPath.isEmpty()) {
                folders.add(new ReportCatalogFolder(decodedPath, displayName));
            }
        }
        return folders;
    }

    private Document parseXml(String xml) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
        } catch (ParserConfigurationException | SAXException | IOException e) {
            throw new IllegalStateException("Invalid XML response from Report Server: " + e.getMessage(), e);
        }
    }

    private static String buildRootUrl(String host, int port) {
        String cleanHost = host != null ? host.trim() : "";
        if (cleanHost.startsWith("http://")) {
            cleanHost = cleanHost.substring("http://".length());
        } else if (cleanHost.startsWith("https://")) {
            cleanHost = cleanHost.substring("https://".length());
        }
        int slash = cleanHost.indexOf('/');
        if (slash >= 0) {
            cleanHost = cleanHost.substring(0, slash);
        }
        return "http://" + cleanHost + ":" + port;
    }

    private static String extractQueryParam(String rawQuery, String paramName) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return null;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            if (eq > 0 && pair.substring(0, eq).equals(paramName)) {
                return URLDecoder.decode(pair.substring(eq + 1).replace("+", "%2B"), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static String encodeCatalogPath(String path) {
        return URLEncoder.encode(path, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value != null ? value : "", StandardCharsets.UTF_8);
    }

    private record SessionKey(String rootUrl, String username, String password) {}

    private record LoginOutcome(boolean success, HttpClient client, String dataSourcesXml, String errorMessage) {
        static LoginOutcome ok(HttpClient client, String xml) {
            return new LoginOutcome(true, client, xml, "");
        }

        static LoginOutcome fail(String errorMessage) {
            return new LoginOutcome(false, null, "", errorMessage);
        }
    }

    private static final class SessionExpiredException extends RuntimeException {}
}
