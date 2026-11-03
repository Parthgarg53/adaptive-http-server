package server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.file.Path;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class Main {
    private static final int IDLE_TIMEOUT_MILLIS = 5000;

    public static void main(String[] args) throws IOException {
        Router router = new Router();
        router.add("GET", "/health", request -> HttpResponse.text(200, "OK", "ok\n"));
        router.add("GET", "/hello", request -> HttpResponse.text(200, "OK", "hello\n"));
        router.setFallback(new StaticFileHandler(Path.of("public")));

        ExecutorService pool = Executors.newFixedThreadPool(10);
        try (ServerSocket serverSocket = new ServerSocket(8080)) {
            System.out.println("Listening on 8080");
            while (true) {
                Socket client = serverSocket.accept();
                pool.execute(() -> handle(client, router));
            }
        }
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