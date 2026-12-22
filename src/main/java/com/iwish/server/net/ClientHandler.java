package com.iwish.server.net;

import com.iwish.server.handler.AuthHandler;
import com.iwish.server.handler.CatalogHandler;
import com.iwish.server.handler.FriendHandler;
import com.iwish.server.handler.GiftChatHandler;
import com.iwish.server.handler.ImageHandler;
import com.iwish.server.handler.ChatHandler;
import com.iwish.server.handler.ContributionHandler;
import com.iwish.server.handler.ProfileHandler;
import com.iwish.server.handler.WishHandler;
import com.iwish.server.util.ServerLog;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * One connected client (Server core card, step 3 of 5).
 *
 * <p>Owns the socket, one reader thread named {@code iwish-client-<n>}, and the only method that
 * writes to that socket ({@link #send(String)}). Every line the client sends goes to the shared
 * {@link RequestRouter}; the router decides what the answer is.</p>
 *
 * <p>The session lives here too: {@link #signIn(Integer, String)} is called by the LOGIN handler and
 * {@link #signOut()} by LOGOUT. A userId inside a request is ignored, always.</p>
 */
public final class ClientHandler {

    /** A connection that sends nothing for this long is dropped; clients keep it alive with PING. */
    private static final int KEEPALIVE_TIMEOUT_MS = Protocol.TIMEOUT_MS;

    /** Every connection shares one router. The types are registered once, when the class loads. */
    private static final RequestRouter ROUTER = createRouter();

    private static RequestRouter createRouter() {
        RequestRouter router = new RequestRouter();
        // PING needs no data and no user: it only keeps an idle connection alive.
        router.register(Protocol.PING, (request, client) -> Message.ok(
                request.getId() == null ? 0 : request.getId(),
                new LinkedHashMap<>()).toLine());
        new AuthHandler().registerAll(router);
        new ProfileHandler().registerAll(router);
        new FriendHandler().registerAll(router);
        new WishHandler().registerAll(router);
        new ImageHandler().registerAll(router);
        new ChatHandler().registerAll(router);
        new GiftChatHandler().registerAll(router);
        new ContributionHandler().registerAll(router);
        new CatalogHandler().registerAll(router);
        return router;
    }

    private final Socket socket;
    private final SocketServerService service;
    private final BufferedReader in;
    private final BufferedWriter out;
    private final Thread thread;
    private final AtomicBoolean closed = new AtomicBoolean();

    /** When the socket was accepted, for the "Since" column in the admin window. */
    private final LocalDateTime connectedAt = LocalDateTime.now();

    /** When the last line arrived (System.nanoTime), so a dead connection can be told from a live one. */
    private volatile long lastHeard = System.nanoTime();

    /** The signed-in user on this connection, or null before LOGIN. */
    private volatile Integer userId;

    /** The signed-in username, or null before LOGIN. Kept here so the admin window can show it. */
    private volatile String username;

    ClientHandler(Socket socket, SocketServerService service, int number) throws IOException {
        this.socket = socket;
        this.service = service;
        this.in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        this.out = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        this.thread = new Thread(this::readLoop, "iwish-client-" + number);
        this.thread.setDaemon(true);
        socket.setSoTimeout(KEEPALIVE_TIMEOUT_MS);
    }

    /** Called by the accept loop, on the accept thread, only to start the reader. */
    void start() {
        thread.start();
    }

    /** The reader thread, so the service can join it when the server stops. */
    Thread thread() {
        return thread;
    }

    // ---------- the session ----------

    /** The signed-in user on this connection, or null. Set by the LOGIN handler only. */
    public Integer userId() {
        return userId;
    }

    /** The signed-in username on this connection, or null. */
    public String username() {
        return username;
    }

    /** When this socket was accepted. */
    public LocalDateTime connectedAt() {
        return connectedAt;
    }

    /**
     * Called by the LOGIN handler once the password checks out. From here on the connection counts
     * as online, so a push can reach it through {@link SocketServerService#push(int, Message)}.
     */
    public boolean signIn(Integer userId, String username) {
        this.userId = userId;
        this.username = username;
        if (!service.register(this)) {
            // That user is already signed in on another connection (ALREADY_ONLINE)
            this.userId = null;
            this.username = null;
            return false;
        }
        ServerLog.info("Client " + remoteIp() + " signed in as " + username + " (id " + userId + ")");
        return true;
    }

    /** True when that user is signed in on some connection right now. */
    public boolean isOnline(int userId) {
        return service.isOnline(userId);
    }

    /** Sends a push to another signed in user. False when that user is not online. */
    public boolean pushTo(int userId, Message message) {
        return service.push(userId, message);
    }

    /** Called by the LOGOUT handler: the connection stays open, the session does not. */
    public void signOut() {
        service.unregister(this);
        this.userId = null;
        this.username = null;
    }

    // ---------- reading ----------

    /** Runs on this handler's own thread: one line at a time, until the client leaves. */
    private void readLoop() {
        try {
            String line;
            while ((line = in.readLine()) != null) {
                lastHeard = System.nanoTime();
                if (line.isBlank()) {
                    continue; // an empty line is not a request
                }
                handle(line);
            }
            close("client closed"); // readLine returned null: the client closed the socket
        } catch (SocketTimeoutException e) {
            close("timeout"); // nothing arrived for KEEPALIVE_TIMEOUT_MS
        } catch (IOException e) {
            close(isOpen() ? "error" : "stopped");
        } catch (RuntimeException e) {
            ServerLog.error("Client " + remoteIp() + ":" + remotePort() + " failed: " + e);
            close("error");
        }
    }

    /** Step 3: the router decides everything. This method only hands the line over. */
    private void handle(String line) {
        String reply = ROUTER.route(line, this);
        if (reply != null) {
            send(reply);
        }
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
        service.forget(this); // also takes it out of the online registry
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

    /** True when even the PINGs stopped, so the client most likely lost its network. */
    boolean isStale() {
        return System.nanoTime() - lastHeard > Protocol.STALE_MS * 1_000_000L;
    }
    
    public SocketServerService service() {
        return service;
    }
}
