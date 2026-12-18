package com.iwish.server.model;

import java.time.LocalDateTime;

/** One chat line, in the shape GET_CHAT_HISTORY sends it. from is a user id, 0 for a system line. */
public class ChatMessage {

    public final int from;
    public final String text;
    public final LocalDateTime time;

    public ChatMessage(int from, String text, LocalDateTime time) {
        this.from = from;
        this.text = text;
        this.time = time;
    }
}
