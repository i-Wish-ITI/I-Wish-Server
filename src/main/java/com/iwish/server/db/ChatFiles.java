package com.iwish.server.db;

import com.iwish.server.model.ChatMessage;
import com.iwish.server.util.ServerLog;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The chat files (PROTOCOL.md, "Chat files"). Chats are kept in files, not in the database:
 * data/chats/1to1/smallerId_biggerId.txt and data/chats/gift/item_wishId.txt.
 * One line per message: time|userId|text. Lines are only ever added at the end, by this class.
 */
public class ChatFiles {

    private static final Path ROOT = Paths.get("data", "chats");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    // One lock per file, so two messages to the same chat never mix and a read never sees half a line
    private static final ConcurrentHashMap<Path, Object> LOCKS = new ConcurrentHashMap<>();

    /** The file of the 1-to-1 chat between two users (same file whoever asks). */
    public static Path oneToOne(int userA, int userB) {
        return ROOT.resolve("1to1").resolve(Math.min(userA, userB) + "_" + Math.max(userA, userB) + ".txt");
    }

    /** The file of the secret chat of one wish item. */
    public static Path gift(int wishId) {
        return ROOT.resolve("gift").resolve("item_" + wishId + ".txt");
    }

    /** Adds one message at the end of the file and returns it with its time. */
    public ChatMessage append(Path file, int fromUserId, String text) throws IOException {
        ChatMessage message = new ChatMessage(fromUserId, text, LocalDateTime.now().withNano(0));
        String line = TIME.format(message.time) + "|" + fromUserId + "|" + escape(text) + "\n";
        synchronized (lockFor(file)) {
            Files.createDirectories(file.getParent());
            Files.writeString(file, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        return message;
    }

    /** Every message in the file, oldest first. A chat nobody wrote in yet is empty. */
    public List<ChatMessage> read(Path file) throws IOException {
        List<String> lines;
        synchronized (lockFor(file)) {
            if (!Files.exists(file)) {
                return new ArrayList<>();
            }
            lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        }
        List<ChatMessage> messages = new ArrayList<>();
        for (String line : lines) {
            if (line.isEmpty()) {
                continue;
            }
            // The time and the user id never have a |, so the first two | split the line
            String[] parts = line.split("\\|", 3);
            try {
                messages.add(new ChatMessage(Integer.parseInt(parts[1]), unescape(parts[2]),
                        LocalDateTime.parse(parts[0], TIME)));
            } catch (RuntimeException e) {
                ServerLog.warn("Skipped a bad line in " + file.getFileName());
            }
        }
        return messages;
    }

    /** The newest message in the file, or null when nobody wrote in it yet. */
    public ChatMessage last(Path file) throws IOException {
        List<ChatMessage> all = read(file);
        return all.isEmpty() ? null : all.get(all.size() - 1);
    }

    /** When the file was last written, finer than the message times (they are to the second). 0 if none. */
    public long lastWritten(Path file) throws IOException {
        synchronized (lockFor(file)) {
            return Files.exists(file) ? Files.getLastModifiedTime(file).toMillis() : 0;
        }
    }

    private static Object lockFor(Path file) {
        return LOCKS.computeIfAbsent(file.toAbsolutePath().normalize(), key -> new Object());
    }

    /** \ becomes \\, | becomes \| and a new line becomes \n, so one message is always one line. */
    static String escape(String text) {
        StringBuilder out = new StringBuilder();
        for (char c : text.toCharArray()) {
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '|' -> out.append("\\|");
                case '\n' -> out.append("\\n");
                case '\r' -> { }
                default -> out.append(c);
            }
        }
        return out.toString();
    }

    static String unescape(String text) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                char next = text.charAt(++i);
                out.append(next == 'n' ? '\n' : next);
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }
}
