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
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * The real socket server behind the Start and Stop buttons (Server core card, step 2 of 5).
 *
 * <p>Opens one {@link ServerSocket} on port 5005 and accepts connections on a single daemon thread
 * named {@code iwish-accept}. Every accepted socket becomes a {@link ClientHandler} with its own
 * reader thread; the accept thread itself never reads or writes.</p>
 *
 * <p>start() and stop() are called from a background task by the admin window, so they never touch
 * JavaFX and never block the caller for long. No exception escapes into the UI.</p>
 *
 * <p>It also holds the online registry (step 4): a map from userId to the handler of the connection
 * that signed in with it, which is what {@link #push(int, Message)} uses to reach one user.</p>
 */
public final class SocketServerService implements ServerService {

    /** Port the client apps connect to (the card says 5005). Override with -Diwish.port=... */
    public static final int DEFAULT_PORT = 5005;

    /** How many pending connections the operating system may queue. */
    private static final int BACKLOG = 50;

    /** How long stop() waits for one thread to finish. */
    private static final long JOIN_TIMEOUT_MS = 2000;

    /** The live handlers, so stop() can close every one of them. Guarded by the set itself. */
    private final Set<ClientHandler> clients = Collections.synchronizedSet(new LinkedHashSet<>());

    /** Who is signed in right now: userId to the handler of that user's connection. */
    private final Map<Integer, ClientHandler> online = new ConcurrentHashMap<>();

    /** Only used to name the reader threads iwish-client-1, iwish-client-2, ... */
    private final AtomicInteger clientNumber = new AtomicInteger();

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
        closeQuietly(serverSocket); // first the port, which makes the accept loop exit
        serverSocket = null;
        startedAt = null;
        joinThread(acceptThread, "accept"); // so no client can connect while the others are closed
        acceptThread = null;

        List<ClientHandler> closing = closeEveryClient();
        for (ClientHandler handler : closing) {
            joinThread(handler.thread(), "client");
        }

        online.clear(); // nobody is signed in to a stopped server
        ServerLog.info("Server stopped");
    }

    // ---------- the accept loop ----------

    /** Runs on the "iwish-accept" thread: accepts a socket, hands it to a handler, repeats. */
    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                socket.setTcpNoDelay(true);
                ClientHandler handler = new ClientHandler(socket, this, clientNumber.incrementAndGet());
                clients.add(handler);
                ServerLog.info("Client connected from " + handler.remoteIp() + ":" + handler.remotePort());
                handler.start();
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

    /** Called by a handler that closed itself, so the set and the registry do not grow forever. */
    void forget(ClientHandler handler) {
        clients.remove(handler);
        unregister(handler);
    }

    /** Closes every live handler and returns them, so stop() can join their threads afterwards. */
    private List<ClientHandler> closeEveryClient() {
        List<ClientHandler> copy;
        synchronized (clients) {
            copy = new ArrayList<>(clients);
            clients.clear();
        }
        String stopping = Message.push(Protocol.SERVER_STOPPING, null).toLine();
        for (ClientHandler handler : copy) {
            handler.send(stopping); // tell the client why, before closing (PROTOCOL.md)
            handler.close("stopped");
        }
        return copy;
    }

    private static void joinThread(Thread thread, String name) {
        if (thread == null || thread == Thread.currentThread()) {
            return;
        }
        try {
            thread.join(JOIN_TIMEOUT_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (thread.isAlive()) {
            ServerLog.warn("The " + name + " thread did not stop within " + JOIN_TIMEOUT_MS + " ms");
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

    // ---------- the online registry (step 4) ----------

    /**
     * Called by ClientHandler.signIn, so this connection can receive pushes for that userId.
     * Returns false when that user is already signed in on another connection: the second
     * session is refused (ALREADY_ONLINE in PROTOCOL.md), the first one keeps going. Only when the
     * first one went silent (its network dropped) does the new session take its place.
     */
    boolean register(ClientHandler handler) {
        Integer userId = handler.userId();
        if (userId == null) {
            return false;
        }
        ClientHandler previous = online.putIfAbsent(userId, handler);
        if (previous == null || previous == handler) {
            return true;
        }
        if (previous.isStale() && online.replace(userId, previous, handler)) {
            previous.close("replaced by a new sign in");
            return true;
        }
        return false;
    }

    /** Called by ClientHandler.signOut and by forget, when the connection leaves the registry. */
    void unregister(ClientHandler handler) {
        Integer userId = handler.userId();
        if (userId != null) {
            online.remove(userId, handler);
        }
    }

    /** True when that user has a live connection right now. */
    public boolean isOnline(int userId) {
        return online.containsKey(userId);
    }

    /**
     * Sends one push to the connection of that user, from any thread. Returns false when the user is
     * not signed in, so the caller can save the notification for later instead of losing it.
     */
    public boolean push(int userId, Message message) {
        ClientHandler handler = online.get(userId);
        if (handler == null || !handler.isOpen()) {
            return false;
        }
        handler.send(message.toLine());
        return true;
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

    /** Snapshot of the signed-in clients, for the Clients screen of the admin window. */
    @Override
    public List<ClientInfo> getConnectedClients() {
        List<ClientInfo> snapshot = new ArrayList<>();
        for (ClientHandler handler : online.values()) {
            if (handler.isOpen()) {
                snapshot.add(new ClientInfo(handler.username(), handler.remoteIp(), handler.connectedAt()));
            }
        }
        return snapshot;
    }

    /** Disconnects one client by username (the Kick button). */
    @Override
    public void kick(String username) {
        if (username == null) {
            return;
        }
        for (ClientHandler handler : online.values()) {
            if (username.equals(handler.username())) {
                ServerLog.info("Kicking " + username + " from " + handler.remoteIp());
                handler.send(Message.push(Protocol.KICKED, null).toLine());
                handler.close("kicked");
                return;
            }
        }
        ServerLog.warn("Kick: " + username + " is not signed in");
    }
}
