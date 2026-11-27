package server;

import com.sun.net.httpserver.HttpServer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class Main {
    private static final int IDLE_TIMEOUT_MILLIS = 5000;
    private static final int POOL_SIZE = 10;
    private static final int DEFAULT_SLOW_MILLIS = 200;

    public static void main(String[] args) throws IOException {
        Metrics metrics = new Metrics();
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                POOL_SIZE, POOL_SIZE, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());
        startMetricsServer(metrics, pool);

        Router router = new Router();
        router.add("GET", "/health", request -> HttpResponse.text(200, "OK", "ok\n"));
        router.add("GET", "/hello", request -> HttpResponse.text(200, "OK", "hello\n"));
        router.add("GET", "/fast", request -> HttpResponse.text(200, "OK", "fast\n"));
        router.add("GET", "/slow", Main::slow);
        router.setFallback(new StaticFileHandler(Path.of("public")));

        try (ServerSocket serverSocket = new ServerSocket(8080)) {
            System.out.println("Listening on 8080, metrics on 8081");
            while (true) {
                Socket client = serverSocket.accept();
                long acceptedAt = System.nanoTime();
                pool.execute(() -> handle(client, router, metrics, acceptedAt));
            }
        }
    }

    private static void startMetricsServer(Metrics metrics, ThreadPoolExecutor pool) throws IOException {
        HttpServer admin = HttpServer.create(new InetSocketAddress(8081), 0);
        admin.createContext("/metrics", exchange -> {
            byte[] body = metrics.report(pool).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "text/plain; charset=utf-8");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        admin.start();
    }

    private static HttpResponse slow(HttpRequest request) {
        try {
            Thread.sleep(sleepMillis(request));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return HttpResponse.text(200, "OK", "slow\n");
    }

    private static int sleepMillis(HttpRequest request) {
        for (String pair : request.query().split("&")) {
            if (pair.startsWith("ms=")) return Integer.parseInt(pair.substring(3));
        }
        return DEFAULT_SLOW_MILLIS;
    }

    private static void handle(Socket client, Router router, Metrics metrics, long acceptedAt) {
        metrics.connectionStarted(acceptedAt);
        try (client) {
            client.setSoTimeout(IDLE_TIMEOUT_MILLIS);
            BufferedReader reader = new BufferedReader(new InputStreamReader(client.getInputStream()));
            OutputStream out = client.getOutputStream();
            boolean keepAlive = true;
            while (keepAlive) {
                HttpRequest request;
                try {
                    request = RequestParser.parse(reader);
                } catch (IllegalArgumentException e) {
                    HttpResponse.text(400, "Bad Request", "bad request\n").writeTo(out, false);
                    return;
                }
                if (request == null) return;
                long startedAt = System.nanoTime();
                metrics.requestStarted();
                try {
                    keepAlive = request.keepAlive();
                    router.route(request).writeTo(out, keepAlive);
                } finally {
                    metrics.requestFinished(startedAt);
                }
            }
        } catch (IOException ignored) {
        }
    }
}