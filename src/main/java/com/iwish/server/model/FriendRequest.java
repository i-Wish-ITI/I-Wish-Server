
package com.iwish.server.model;

import java.time.LocalDateTime;

public class FriendRequest {

    private int requestId;
    private User user;
    private String status;
    private LocalDateTime createdAt;

    public FriendRequest() {
    }

    public FriendRequest(int requestId, User user, String status,
                         LocalDateTime createdAt) {
        this.requestId = requestId;
        this.user = user;
        this.status = status;
        this.createdAt = createdAt;
    }

    public int getRequestId() {
        return requestId;
    }

    public void setRequestId(int requestId) {
        this.requestId = requestId;
    }

    public User getUser() {
        return user;
    }

    public void setUser(User user) {
        this.user = user;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
