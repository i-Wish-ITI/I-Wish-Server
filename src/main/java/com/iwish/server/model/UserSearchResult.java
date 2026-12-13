package com.iwish.server.model;

public class UserSearchResult {

    private User user;
    private String relation;

    public UserSearchResult() {
    }

    public UserSearchResult(User user, String relation) {
        this.user = user;
        this.relation = relation;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getRelation() {
        return relation;
    }

    public void setRelation(String relation) {
        this.relation = relation;
    }
}