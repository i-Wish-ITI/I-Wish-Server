package com.iwish.server.net;

import com.iwish.server.util.ServerLog;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Stand-in used until the Server core card is merged. It only remembers "running or not":
 * it opens NO socket and never has clients. Replace it with ServerContext.install(...).
 */
public class PlaceholderServerService implements ServerService {

    private volatile LocalDateTime startedAt;

    @Override
    public void start() {
        startedAt = LocalDateTime.now();
        ServerLog.warn("Placeholder server started: no socket is open (Server core not installed yet)");
    }

    @Override
    public void stop() {
        startedAt = null;
        ServerLog.warn("Placeholder server stopped");
    }

    @Override
    public boolean isRunning() {
        return startedAt != null;
    }

    @Override
    public int getPort() {
        return 5005;
    }

    @Override
    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    @Override
    public List<ClientInfo> getConnectedClients() {
        return List.of();
    }

    @Override
    public void kick(String username) {
        ServerLog.warn("Placeholder server cannot kick " + username);
    }

    @Override
    public boolean push(int userId, Message message) {
        return false; // the placeholder never has clients
    }
}
