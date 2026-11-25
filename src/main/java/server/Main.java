package server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class Main {
    private static final int IDLE_TIMEOUT_MILLIS = 5000;
    private static final int POOL_SIZE = 10;
    private static final int DEFAULT_SLOW_MILLIS = 200;

    public static void main(String[] args) throws IOException {
        Router router = new Router();
        router.add("GET", "/health", request -> HttpResponse.text(200, "OK", "ok\n"));
        router.add("GET", "/hello", request -> HttpResponse.text(200, "OK", "hello\n"));
        router.add("GET", "/fast", request -> HttpResponse.text(200, "OK", "fast\n"));
        router.add("GET", "/slow", Main::slow);
        router.setFallback(new StaticFileHandler(Path.of("public")));

        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                POOL_SIZE, POOL_SIZE, 0L, TimeUnit.MILLISECONDS, new LinkedBlockingQueue<>());
        try (ServerSocket serverSocket = new ServerSocket(8080)) {
            System.out.println("Listening on 8080");
            while (true) {
                Socket client = serverSocket.accept();
                pool.execute(() -> handle(client, router));
            }
        }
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

    private static void handle(Socket client, Router router) {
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
                keepAlive = request.keepAlive();
                router.route(request).writeTo(out, keepAlive);
            }
        } catch (IOException ignored) {
        }
    }
}