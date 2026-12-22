
package com.iwish.server.model;

import java.math.BigDecimal;

public class Contribution {

    private int id;
    private String full_name;
    private BigDecimal amount;

    public Contribution() {}

    public Contribution(int id, String full_name, BigDecimal amount) {
        this.id = id;
        this.full_name = full_name;
        this.amount = amount;
    }

    public int getId() {
        return id;
    }

    public void setId(int id) {
        this.id = id;
    }

    public String getFull_name() {
        return full_name;
    }

    public void setFull_name(String full_name) {
        this.full_name = full_name;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public void setAmount(BigDecimal amount) {
        this.amount = amount;
    }
}
