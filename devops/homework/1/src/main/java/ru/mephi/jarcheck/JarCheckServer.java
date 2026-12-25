package ru.mephi.jarcheck;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.Executors;

public final class JarCheckServer {
    private static final int MAX_UPLOAD = 1024 * 1024;

    private JarCheckServer() {
    }

    public static void main(String[] args) throws IOException {
        var server = HttpServer.create(new InetSocketAddress(8080), 16);
        server.createContext("/", JarCheckServer::handle);
        server.setExecutor(Executors.newFixedThreadPool(2));
        server.start();
    }

    private static void handle(HttpExchange request) throws IOException {
        try (request) {
            String path = request.getRequestURI().getPath();
            if ("/health".equals(path) && "GET".equals(request.getRequestMethod())) {
                respond(request, 200, "OK");
            } else if ("/check".equals(path) && "POST".equals(request.getRequestMethod())) {
                check(request);
            } else if ("/health".equals(path) || "/check".equals(path)) {
                request.getResponseHeaders().set("Allow", "/health".equals(path) ? "GET" : "POST");
                respond(request, 405, "Method not allowed");
            } else {
                respond(request, 404, "Not found");
            }
        }
    }

    private static void check(HttpExchange request) throws IOException {
        byte[] data = request.getRequestBody().readNBytes(MAX_UPLOAD + 1);
        if (data.length > MAX_UPLOAD) {
            respond(request, 413, "JAR exceeds 1 MiB");
            return;
        }
        var file = Files.createTempFile("jar-check-", ".jar");
        try {
            Files.write(file, data);
            String mainClass;
            try {
                mainClass = JarInspector.readMainClass(file);
            } catch (IOException | IllegalArgumentException | SecurityException exception) {
                respond(request, 422, "Invalid JAR or missing main class");
                return;
            }
            respond(request, 200, "Main-Class: " + mainClass);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static void respond(HttpExchange request, int status, String text) throws IOException {
        byte[] body = (text + "\n").getBytes(StandardCharsets.UTF_8);
        request.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        request.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
        request.sendResponseHeaders(status, body.length);
        request.getResponseBody().write(body);
    }
}
