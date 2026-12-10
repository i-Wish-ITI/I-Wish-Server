package com.iwish.server.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Sum of contributions made on one calendar day. */
public record DayTotal(LocalDate day, BigDecimal total) {
}
