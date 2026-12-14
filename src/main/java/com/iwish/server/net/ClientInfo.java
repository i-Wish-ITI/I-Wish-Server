package com.iwish.server.net;

import java.time.LocalDateTime;

/** One connected client, as the admin window shows it (Username, IP address, Since). */
public record ClientInfo(String username, String ip, LocalDateTime since) {
}
