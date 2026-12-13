package com.iwish.server.model;

import java.time.LocalDateTime;

/** One notification, in the shape GET_NOTIFICATIONS and NOTIFY send it. */
public class Notification {

    public final int id;
    public final String type;
    public final String message;
    public final Integer wishId;
    public final String from;
    public final boolean read;
    public final LocalDateTime time;

    public Notification(int id, String type, String message, Integer wishId,
                        String from, boolean read, LocalDateTime time) {
        this.id = id;
        this.type = type;
        this.message = message;
        this.wishId = wishId;
        this.from = from;
        this.read = read;
        this.time = time;
    }
}
