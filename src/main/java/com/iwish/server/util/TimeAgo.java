package com.iwish.server.util;

import java.time.Duration;
import java.time.LocalDateTime;

/** Turns a timestamp into short relative text: "just now", "12 min ago", "3 h ago", "2 days ago". */
public final class TimeAgo {

    private TimeAgo() {
    }

    public static String format(LocalDateTime then) {
        return format(then, LocalDateTime.now());
    }

    public static String format(LocalDateTime then, LocalDateTime now) {
        if (then == null) {
            return "";
        }
        long seconds = Duration.between(then, now).getSeconds();
        if (seconds < 60) {
            return "just now";
        }
        long minutes = seconds / 60;
        if (minutes < 60) {
            return minutes + " min ago";
        }
        long hours = minutes / 60;
        if (hours < 24) {
            return hours + " h ago";
        }
        long days = hours / 24;
        return days == 1 ? "1 day ago" : days + " days ago";
    }
}
