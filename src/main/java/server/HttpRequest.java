package server;

import java.util.Map;

public record HttpRequest(String method, String path, String query, String version, Map<String, String> headers) {

    public boolean keepAlive() {
        if (headers.containsKey("content-length") || headers.containsKey("transfer-encoding")) return false;
        String connection = headers.getOrDefault("connection", "").toLowerCase();
        return version.equals("HTTP/1.0") ? connection.equals("keep-alive") : !connection.equals("close");
    }
}