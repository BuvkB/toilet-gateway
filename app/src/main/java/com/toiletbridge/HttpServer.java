package com.toiletbridge;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class HttpServer {
    public static final class Response {
        public final int status;
        public final String contentType;
        public final String body;
        public Response(int status, String contentType, String body) { this.status = status; this.contentType = contentType; this.body = body; }
    }
    public interface Handler { Response handle(String method, String path, Map<String, String> query, String body, Map<String, String> headers); }

    private final int port;
    private final Handler handler;
    private volatile ServerSocket ss;
    private volatile boolean running;

    public HttpServer(int port, Handler h) { this.port = port; this.handler = h; }
    public int port() { return port; }

    public void start() throws IOException {
        running = true;
        ss = new ServerSocket();
        ss.setReuseAddress(true);
        ss.bind(new InetSocketAddress("0.0.0.0", port));
        Thread t = new Thread(new Runnable() { public void run() { acceptLoop(); } }, "http-accept");
        t.setDaemon(true);
        t.start();
    }

    private void acceptLoop() {
        try {
            while (running) {
                final Socket s = ss.accept();
                Thread t = new Thread(new Runnable() { public void run() { serve(s); } }, "http-req");
                t.setDaemon(true);
                t.start();
            }
        } catch (Exception ignored) {}
    }

    public void stop() {
        running = false;
        try { if (ss != null) ss.close(); } catch (Exception ignored) {}
        ss = null;
    }

    private static String urlDecode(String s) {
        try { return URLDecoder.decode(s, "UTF-8"); } catch (Exception e) { return s; }
    }

    private void serve(Socket s) {
        try {
            s.setSoTimeout(15000);
            BufferedInputStream in = new BufferedInputStream(s.getInputStream());
            StringBuilder reqLine = new StringBuilder();
            int c;
            while ((c = in.read()) != -1) {
                if (c == '\n') break;
                if (c != '\r') reqLine.append((char) c);
            }
            if (reqLine.length() == 0) { s.close(); return; }
            String[] p = reqLine.toString().split(" ");
            String method = p.length > 0 ? p[0].toUpperCase() : "GET";
            String rawPath = p.length > 1 ? p[1] : "/";
            String query = "";
            int qi = rawPath.indexOf('?');
            if (qi >= 0) { query = rawPath.substring(qi + 1); rawPath = rawPath.substring(0, qi); }
            String path = urlDecode(rawPath);

            Map<String, String> headers = new HashMap<>();
            int contentLength = 0;
            while (true) {
                StringBuilder hl = new StringBuilder();
                int ch;
                while ((ch = in.read()) != -1) {
                    if (ch == '\n') break;
                    if (ch != '\r') hl.append((char) ch);
                }
                if (hl.length() == 0) break;
                int ci = hl.indexOf(":");
                if (ci > 0) {
                    String k = hl.substring(0, ci).trim().toLowerCase();
                    String v = hl.substring(ci + 1).trim();
                    headers.put(k, v);
                    if (k.equals("content-length")) { try { contentLength = Integer.parseInt(v); } catch (Exception ignored) {} }
                }
            }
            if (contentLength > 1048576) contentLength = 1048576;
            byte[] bodyBytes = new byte[contentLength];
            int off = 0;
            while (off < contentLength) {
                int r = in.read(bodyBytes, off, contentLength - off);
                if (r <= 0) break;
                off += r;
            }
            String body = new String(bodyBytes, 0, off, StandardCharsets.UTF_8);

            Map<String, String> qmap = new HashMap<>();
            if (query != null && !query.isEmpty()) {
                for (String kv : query.split("&")) {
                    int eq = kv.indexOf('=');
                    try {
                        String k = eq < 0 ? kv : kv.substring(0, eq);
                        String v = eq < 0 ? "" : kv.substring(eq + 1);
                        qmap.put(urlDecode(k), urlDecode(v));
                    } catch (Exception ignored) {}
                }
            }

            Response res;
            try { res = handler.handle(method, path, qmap, body, headers); }
            catch (Exception e) { res = new Response(500, "application/json; charset=utf-8", "{\"ok\":false,\"err\":" + AppConfig.jsonStr(String.valueOf(e)) + "}"); }
            if (res == null) res = new Response(200, "application/json; charset=utf-8", "{\"ok\":true}");

            byte[] b = res.body.getBytes(StandardCharsets.UTF_8);
            String statusText = res.status == 200 ? "OK" : (res.status == 400 ? "Bad Request" : (res.status == 403 ? "Forbidden" : "OK"));
            OutputStream o = s.getOutputStream();
            o.write(("HTTP/1.1 " + res.status + " " + statusText + "\r\n"
                + "Content-Type: " + res.contentType + "\r\n"
                + "Content-Length: " + b.length + "\r\n"
                + "Access-Control-Allow-Origin: *\r\n"
                + "Cache-Control: no-store\r\n"
                + "Connection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            o.write(b);
            o.flush();
        } catch (Exception ignored) {
        } finally {
            try { s.close(); } catch (Exception ignored) {}
        }
    }
}
