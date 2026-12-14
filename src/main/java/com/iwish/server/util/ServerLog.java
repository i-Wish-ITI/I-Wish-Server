package com.iwish.server.util;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * In-memory log of the last 500 lines. There is no log table in the database.
 *
 * Anyone (the socket server, the handlers, the admin window) can call ServerLog.info(...) or
 * ServerLog.error(...) from any thread. The Logs screen listens and shows the lines.
 * Listeners are called on the thread that wrote the line, so a UI listener must use Platform.runLater.
 */
public final class ServerLog {

    public static final int MAX_LINES = 500;

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final Deque<String> LINES = new ArrayDeque<>(MAX_LINES + 1);
    private static final List<Consumer<String>> LISTENERS = new CopyOnWriteArrayList<>();

    private ServerLog() {
    }

    public static void info(String message) {
        write("INFO ", message);
    }

    public static void warn(String message) {
        write("WARN ", message);
    }

    public static void error(String message) {
        write("ERROR", message);
    }

    private static void write(String level, String message) {
        String line = LocalTime.now().format(TIME) + "  " + level + "  " + message;
        synchronized (LINES) {
            LINES.addLast(line);
            while (LINES.size() > MAX_LINES) {
                LINES.removeFirst();
            }
        }
        for (Consumer<String> listener : LISTENERS) {
            listener.accept(line);
        }
    }

    /** A copy of the current lines, oldest first. */
    public static List<String> snapshot() {
        synchronized (LINES) {
            return new ArrayList<>(LINES);
        }
    }

    public static void clear() {
        synchronized (LINES) {
            LINES.clear();
        }
    }

    public static void addListener(Consumer<String> listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(Consumer<String> listener) {
        LISTENERS.remove(listener);
    }
}
