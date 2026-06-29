package com.eightfold.transformer.server;

import com.eightfold.transformer.pipeline.Pipeline;
import com.eightfold.transformer.project.OutputConfig;
import com.eightfold.transformer.project.ProjectionException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Minimal embedded HTTP server (JDK built-in, no framework) exposing the
 * pipeline as a thin UI surface:
 * <ul>
 *   <li>GET  /                 -> the React (CDN) single-page app</li>
 *   <li>POST /api/transform    -> {inputs:[{name,content}], config?} => profiles</li>
 * </ul>
 */
public final class WebServer {

    private final int port;
    private final ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    public WebServer(int port) { this.port = port; }

    public void start() throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
        server.createContext("/api/transform", this::handleTransform);
        server.createContext("/", this::handleStatic);
        server.setExecutor(null);
        server.start();
        System.out.println("UI running at http://localhost:" + port + "  (Ctrl+C to stop)");
    }

    private void handleTransform(HttpExchange ex) {
        try {
            if (!"POST".equalsIgnoreCase(ex.getRequestMethod())) { send(ex, 405, "{\"error\":\"POST only\"}"); return; }
            JsonNode body = mapper.readTree(ex.getRequestBody());

            List<Pipeline.Input> inputs = new ArrayList<>();
            JsonNode arr = body.get("inputs");
            if (arr != null && arr.isArray()) {
                for (JsonNode in : arr) {
                    String name = in.path("name").asText("input");
                    String content = in.path("content").asText("");
                    inputs.add(new Pipeline.Input(name, content.getBytes(StandardCharsets.UTF_8)));
                }
            }
            String region = body.path("region").asText("US");
            Pipeline pipeline = new Pipeline(region);
            Pipeline.Result result = pipeline.run(inputs);

            List<ObjectNode> profiles;
            JsonNode config = body.get("config");
            if (config != null && !config.isNull()) {
                OutputConfig cfg = mapper.treeToValue(config, OutputConfig.class);
                profiles = pipeline.project(result.profiles(), cfg);
            } else {
                profiles = pipeline.projectDefault(result.profiles());
            }

            ObjectNode resp = mapper.createObjectNode();
            resp.set("profiles", mapper.valueToTree(profiles));
            resp.set("warnings", mapper.valueToTree(result.warnings()));
            send(ex, 200, mapper.writeValueAsString(resp));
        } catch (ProjectionException pe) {
            send(ex, 400, errorJson(pe.getMessage()));
        } catch (Exception e) {
            send(ex, 500, errorJson(e.getMessage()));
        }
    }

    private void handleStatic(HttpExchange ex) {
        String path = ex.getRequestURI().getPath();
        if (path == null || path.equals("/") || path.isEmpty()) path = "/index.html";
        String resource = "web" + path;
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(resource)) {
            if (in == null) { send(ex, 404, "Not found: " + path); return; }
            byte[] bytes = in.readAllBytes();
            ex.getResponseHeaders().add("Content-Type", contentType(path));
            ex.sendResponseHeaders(200, bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        } catch (Exception e) {
            send(ex, 500, "error: " + e.getMessage());
        }
    }

    private static String contentType(String path) {
        if (path.endsWith(".html")) return "text/html; charset=utf-8";
        if (path.endsWith(".js")) return "application/javascript";
        if (path.endsWith(".css")) return "text/css";
        return "text/plain; charset=utf-8";
    }

    private String errorJson(String msg) {
        return "{\"error\":" + quote(msg) + "}";
    }

    private static String quote(String s) {
        return "\"" + (s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"")) + "\"";
    }

    private void send(HttpExchange ex, int code, String body) {
        try {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
            ex.sendResponseHeaders(code, bytes.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(bytes); }
        } catch (Exception ignore) {
            ex.close();
        }
    }
}

