package com.iwish.server.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** One registered user plus the number of wishes they own (read-only row for the admin tables). */
public record UserSummary(int id, String fullName, String email, LocalDate birthday,
                          LocalDateTime createdAt, int wishCount) {
}
