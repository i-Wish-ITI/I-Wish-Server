package com.iwish.server.net;

import com.iwish.server.util.Json;
import com.iwish.server.util.ServerLog;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One connected client (Server core card, step 2 of 5).
 *
 * <p>Owns the socket, one reader thread named {@code iwish-client-<n>}, and the only method that
 * writes to that socket ({@link #send(String)}). The accept thread in {@link SocketServerService}
 * never reads or writes itself: it creates one handler per accepted socket and starts it.</p>
 *
 * <p>The protocol is one JSON object per line, UTF-8 (see {@link Json}). Until the router arrives
 * in step 3 this handler answers only PING, so the read loop can be proven end to end.</p>
 */
public final class ClientHandler {

    private final Socket socket;
    private final SocketServerService service;
    private final BufferedReader in;
    private final BufferedWriter out;
    private final Thread thread;
    private final AtomicBoolean closed = new AtomicBoolean();

    ClientHandler(Socket socket, SocketServerService service, int number) throws IOException {
        this.socket = socket;
        this.service = service;
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        this.thread = new Thread(this::readLoop, "iwish-client-" + number);
        this.thread.setDaemon(true);
    }

    /** Called by the accept loop, on the accept thread, only to start the reader. */
    void start() {
        thread.start();
    }

    /** The reader thread, so the service can join it when the server stops. */
    Thread thread() {
        return thread;
    }

    // ---------- reading ----------

    /** Runs on this handler's own thread: one line at a time, until the client leaves. */
    private void readLoop() {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isBlank()) {
                    continue; // an empty line is not a request
                }
                handle(line);
            }
            close("client closed"); // readLine returned null: the client closed the socket
        } catch (SocketTimeoutException e) {
            close("timeout"); // no read timeout is set yet, but the loop is ready for one
        } catch (IOException e) {
            close(isOpen() ? "error" : "stopped");
        } catch (RuntimeException e) {
            ServerLog.error("Client " + remoteIp() + ":" + remotePort() + " failed: " + e);
            close("error");
        }
    }

    /**
     * Answers one line. Step 3 replaces this method with the RequestRouter: it will look up a
     * handler by "type" instead of these two cases.
     */
    private void handle(String line) {
        Map<String, Object> request;
        try {
            request = Json.read(line);
        } catch (Json.JsonException e) {
            send(error(null, "BAD_REQUEST", "bad json"));
            return;
        }

        Object id = request.get("id");
        if ("PING".equals(request.get("type"))) {
            Map<String, Object> reply = new LinkedHashMap<>();
            reply.put("id", id);
            reply.put("status", "OK");
            reply.put("data", new LinkedHashMap<>());
            send(Json.write(reply));
        } else {
            send(error(id, "UNKNOWN_COMMAND", "not routed yet"));
        }
    }

    private static String error(Object id, String code, String message) {
        Map<String, Object> reply = new LinkedHashMap<>();
        if (id != null) {
            reply.put("id", id);
        }
        reply.put("status", "ERROR");
        reply.put("code", code);
        reply.put("message", message);
        return Json.write(reply);
    }

    // ---------- writing ----------

    /**
     * The only way anything is written to this client. Synchronized, because the reader thread and
     * any push from another thread may write at the same moment.
     */
    void send(String line) {
        synchronized (this) {
            if (!isOpen()) {
                return;
            }
            try {
                out.write(line);
                out.write('\n');
                out.flush();
            } catch (IOException e) {
                close("write error");
            }
        }
    }

    // ---------- closing ----------

    /** Idempotent: closes the socket and logs the disconnect exactly once. */
    void close(String reason) {
        if (!closed.compareAndSet(false, true)) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // closing is best effort
        }
        ServerLog.info("Client " + remoteIp() + ":" + remotePort() + " disconnected (" + reason + ")");
        service.forget(this);
    }

    // ---------- what the rest of the server reads ----------

    public String remoteIp() {
        return socket.getInetAddress() == null ? "?" : socket.getInetAddress().getHostAddress();
    }

    public int remotePort() {
        return socket.getPort();
    }

    public boolean isOpen() {
        return !closed.get();
    }
}
