package com.iwish.server.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

public class User {

    private int id;
    private String fullName;
    private String email;
    // transient: Gson skips it, so the hash is never sent to a client
    private transient String passwordHash;
    private LocalDate birthday;
    private String avatar;
    private int showOnline; // 1 = show when online, 0 = hide (same as the column)
    private LocalDateTime createdAt;

    public User() {
    }

    public User(int id, String fullName, String email, String passwordHash,
                LocalDate birthday, String avatar, int showOnline) {
        this.id = id;
        this.fullName = fullName;
        this.email = email;
        this.passwordHash = passwordHash;
        this.birthday = birthday;
        this.avatar = avatar;
        this.showOnline = showOnline;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }

    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    public LocalDate getBirthday() { return birthday; }
    public void setBirthday(LocalDate birthday) { this.birthday = birthday; }

    public String getAvatar() { return avatar; }
    public void setAvatar(String avatar) { this.avatar = avatar; }

    public int getShowOnline() { return showOnline; }
    public void setShowOnline(int showOnline) { this.showOnline = showOnline; }

    public LocalDateTime getCreatedAt() { return createdAt; }
    public void setCreatedAt(LocalDateTime createdAt) { this.createdAt = createdAt; }

    @Override
    public String toString() {
        return "User{" + id + ", " + fullName + ", " + email + "}";
    }
}
