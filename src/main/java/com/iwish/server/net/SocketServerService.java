package com.iwish.server.net;

import com.iwish.server.util.ServerLog;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The real socket server behind the Start and Stop buttons (Server core card, step 1 of 5).
 *
 * <p>Opens one {@link ServerSocket} on port 5005 and accepts connections on a single daemon thread
 * named {@code iwish-accept}. A client can connect and disconnect; nothing is answered yet, because
 * routing is the next step.</p>
 *
 * <p>start() and stop() are called from a background task by the admin window, so they never touch
 * JavaFX and never block the caller for long. No exception escapes into the UI: a failure is logged
 * as one clear line and reported through the return value or the thrown IllegalStateException.</p>
 */
public final class SocketServerService implements ServerService {

    /** Port the client apps connect to (the card says 5005). Override with -Diwish.port=... */
    public static final int DEFAULT_PORT = 5005;

    /** How many pending connections the operating system may queue. */
    private static final int BACKLOG = 50;

    /** How long stop() waits for the accept thread to finish. */
    private static final long JOIN_TIMEOUT_MS = 2000;

    /** Open sockets, so stop() can close every one of them. Guarded by the set itself. */
    private final Set<Socket> sockets = Collections.synchronizedSet(new LinkedHashSet<>());

    private final int configuredPort;

    private volatile boolean running;
    private volatile int boundPort;
    private volatile ServerSocket serverSocket;
    private volatile Thread acceptThread;
    private volatile LocalDateTime startedAt;

    public SocketServerService() {
        this.configuredPort = readConfiguredPort();
    }

    /** The port from the system property iwish.port, or 5005 when it is missing or unusable. */
    private static int readConfiguredPort() {
        String value = System.getProperty("iwish.port");
        if (value == null || value.trim().isEmpty()) {
            return DEFAULT_PORT;
        }
        try {
            int port = Integer.parseInt(value.trim());
            if (port < 1 || port > 65535) {
                throw new NumberFormatException("out of range");
            }
            return port;
        } catch (NumberFormatException e) {
            ServerLog.warn("Ignoring bad iwish.port value \"" + value + "\", using " + DEFAULT_PORT);
            return DEFAULT_PORT;
        }
    }

    // ---------- start / stop ----------

    @Override
    public synchronized void start() {
        if (running) {
            ServerLog.warn("Server is already running on port " + boundPort + ", second start ignored");
            return;
        }

        ServerSocket socket = null;
        try {
            socket = new ServerSocket();
            socket.setReuseAddress(true);
            socket.bind(new InetSocketAddress(configuredPort), BACKLOG); // all interfaces
        } catch (IOException e) {
            closeQuietly(socket);
            String reason = "Cannot open port " + configuredPort + ": " + e.getMessage();
            ServerLog.error(reason);
            throw new IllegalStateException(reason, e);
        }

        serverSocket = socket;
        boundPort = socket.getLocalPort();
        startedAt = LocalDateTime.now();
        running = true;

        Thread thread = new Thread(this::acceptLoop, "iwish-accept");
        thread.setDaemon(true);
        acceptThread = thread;
        thread.start();

        ServerLog.info("Server listening on " + ServerContext.lanAddress() + ":" + boundPort);
    }

    @Override
    public synchronized void stop() {
        if (!running) {
            ServerLog.info("Server is already stopped, nothing to close");
            return;
        }

        running = false;
        closeQuietly(serverSocket); // this is what makes the accept loop exit
        serverSocket = null;
        closeEveryClient();
        startedAt = null;

        Thread thread = acceptThread;
        acceptThread = null;
        if (thread != null && thread != Thread.currentThread()) {
            try {
                thread.join(JOIN_TIMEOUT_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            if (thread.isAlive()) {
                ServerLog.warn("Accept thread did not stop within " + JOIN_TIMEOUT_MS + " ms");
            }
        }

        ServerLog.info("Server stopped");
    }

    // ---------- the accept loop ----------

    /** Runs on the "iwish-accept" thread: one socket at a time, nothing else. */
    private void acceptLoop() {
        while (running) {
            try {
                Socket client = serverSocket.accept();
                client.setTcpNoDelay(true);
                sockets.add(client);
                ServerLog.info("Client connected from "
                        + client.getInetAddress().getHostAddress() + ":" + client.getPort());
            } catch (SocketException e) {
                if (!running) {
                    return; // stop() closed the server socket, this is the normal way out
                }
                ServerLog.error("Accept failed: " + e.getMessage());
                pauseAfterError();
            } catch (IOException e) {
                if (!running) {
                    return;
                }
                ServerLog.error("Accept failed: " + e.getMessage());
                pauseAfterError();
            } catch (RuntimeException e) {
                ServerLog.error("Accept failed: " + e);
                pauseAfterError();
            }
        }
    }

    /** Keeps a broken accept loop from spinning at full speed and filling the log. */
    private static void pauseAfterError() {
        try {
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void closeEveryClient() {
        List<Socket> copy;
        synchronized (sockets) {
            copy = new ArrayList<>(sockets);
            sockets.clear();
        }
        for (Socket socket : copy) {
            closeQuietly(socket);
        }
    }

    private static void closeQuietly(ServerSocket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // closing is best effort
        }
    }

    private static void closeQuietly(Socket socket) {
        if (socket == null) {
            return;
        }
        try {
            socket.close();
        } catch (IOException ignored) {
            // closing is best effort
        }
    }

    // ---------- state the window reads ----------

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPort() {
        return running ? boundPort : configuredPort;
    }

    @Override
    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    /** Empty for now: a client counts as connected once it has signed in (step 4). */
    @Override
    public List<ClientInfo> getConnectedClients() {
        return List.of();
    }

    @Override
    public void kick(String username) {
        ServerLog.warn("Kick is not available yet (it arrives with the online registry): " + username);
    }
}
