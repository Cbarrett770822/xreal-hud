package com.glasseshud;

import java.io.*;
import java.net.*;

/** Serves the bundled page and camera pictures to this app only: loopback address, behind a random path. */
final class PageServer {
    static final class Picture { byte[] jpeg; int length; int turn; boolean mirror; }
    interface Source {
        InputStream file(String name) throws IOException;
        /** The next new camera picture, or null if none arrived in time. */
        Picture picture() throws Exception;
    }

    final int port;
    final String token;
    private final ServerSocket socket;
    private final Source source;

    PageServer(Source source, int wanted, String token) throws IOException {
        this.source = source;
        this.token = token;
        InetAddress home = InetAddress.getByName("127.0.0.1");
        ServerSocket s;
        try { s = new ServerSocket(wanted, 50, home); } catch (IOException busy) { s = new ServerSocket(0, 50, home); }
        socket = s;
        port = s.getLocalPort();
        Thread t = new Thread(new Runnable() { public void run() { accept(); } }, "page-server");
        t.setDaemon(true);
        t.start();
    }

    String url() { return "http://127.0.0.1:" + port + "/" + token + "/"; }

    void stop() { try { socket.close(); } catch (IOException ignored) { } }

    private void accept() {
        while (!socket.isClosed()) {
            try {
                final Socket c = socket.accept();
                Thread t = new Thread(new Runnable() { public void run() { serve(c); } }, "page-request");
                t.setDaemon(true);
                t.start();
            } catch (IOException e) { if (socket.isClosed()) return; }
        }
    }

    private void serve(Socket c) {
        try {
            c.setSoTimeout(10000);
            c.setTcpNoDelay(true);
            BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), "ISO-8859-1"));
            String first = in.readLine();
            for (String line = in.readLine(); line != null && line.length() > 0; line = in.readLine()) { }
            OutputStream out = new BufferedOutputStream(c.getOutputStream(), 65536);
            String[] parts = first == null ? new String[0] : first.split(" ");
            String start = "/" + token + "/";
            if (parts.length < 2 || !parts[0].equals("GET") || !parts[1].startsWith(start)) { head(out, "404 Not Found", "text/plain", 0, ""); }
            else {
                String name = parts[1].substring(start.length());
                int q = name.indexOf('?');
                if (q >= 0) name = name.substring(0, q);
                if (name.length() == 0) name = "index.html";
                if (name.equals("frame")) frame(out);
                else if (name.contains("..") || name.contains("%")) head(out, "404 Not Found", "text/plain", 0, "");
                else file(out, name);
            }
            out.flush();
        } catch (Exception ignored) {
        } finally { try { c.close(); } catch (IOException ignored) { } }
    }

    private void frame(OutputStream out) throws Exception {
        Picture p = source.picture();
        if (p == null) { head(out, "204 No Content", "text/plain", -1, "Cache-Control: no-store\r\n"); return; }
        head(out, "200 OK", "image/jpeg", p.length, "Cache-Control: no-store\r\nX-Turn: " + p.turn + "\r\nX-Mirror: " + (p.mirror ? 1 : 0) + "\r\n");
        out.write(p.jpeg, 0, p.length);
    }

    private void file(OutputStream out, String name) throws IOException {
        InputStream in;
        try { in = source.file(name); } catch (IOException e) { head(out, "404 Not Found", "text/plain", 0, ""); return; }
        try {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n = in.read(b); n >= 0; n = in.read(b)) all.write(b, 0, n);
            head(out, "200 OK", type(name), all.size(), name.endsWith(".jpg") ? "Cache-Control: no-store\r\n" : "Cache-Control: no-cache\r\n"); // a deleted memory must not live on in the cache
            all.writeTo(out);
        } finally { in.close(); }
    }

    private static void head(OutputStream out, String status, String type, int length, String extra) throws IOException {
        String h = "HTTP/1.1 " + status + "\r\nContent-Type: " + type + "\r\n" + (length >= 0 ? "Content-Length: " + length + "\r\n" : "") + "X-Content-Type-Options: nosniff\r\nConnection: close\r\n" + extra + "\r\n";
        out.write(h.getBytes("ISO-8859-1"));
    }

    private static String type(String n) {
        if (n.endsWith(".html")) return "text/html; charset=utf-8";
        if (n.endsWith(".js")) return "text/javascript; charset=utf-8";
        if (n.endsWith(".png")) return "image/png";
        if (n.endsWith(".jpg")) return "image/jpeg";
        if (n.endsWith(".webmanifest")) return "application/manifest+json";
        return "application/octet-stream";
    }
}
