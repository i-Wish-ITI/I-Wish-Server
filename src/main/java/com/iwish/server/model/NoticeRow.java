package com.iwish.server.model;

/** One line of "Recent activity": the message and a relative time such as "12 min ago". */
public record NoticeRow(String type, String message, String ago) {
}
