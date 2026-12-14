package com.iwish.server.handler;

import com.iwish.server.db.PasswordHasher;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.User;
import com.iwish.server.net.ClientHandler;
import com.iwish.server.net.Message;
import com.iwish.server.net.Protocol;
import com.iwish.server.net.RequestRouter;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * GET_PROFILE, UPDATE_PROFILE and CHANGE_PASSWORD (PROTOCOL.md, account, screen C16).
 * The router only lets signed in connections through, so client.userId() is never null here.
 */
public class ProfileHandler {

    private final UserDAO users = new UserDAO();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.GET_PROFILE, this::getProfile);
        router.register(Protocol.UPDATE_PROFILE, this::updateProfile);
        router.register(Protocol.CHANGE_PASSWORD, this::changePassword);
    }

    static class ProfileData {
        String fullName;
        LocalDate birthday;
        String avatar;
        Boolean showOnline;
    }

    static class PasswordData {
        String oldPassword;
        String newPassword;
    }

    // ---------- GET_PROFILE ----------

    String getProfile(Message request, ClientHandler client) throws SQLException {
        User user = users.findById(client.userId());
        return Message.ok(idOf(request), profile(user)).toLine();
    }

    // ---------- UPDATE_PROFILE ----------

    String updateProfile(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        ProfileData data;
        try {
            data = request.getData(ProfileData.class);
        } catch (RuntimeException e) {
            return invalid(id, "birthday"); // the date is the only field Gson can fail on
        }
        String bad = check(data);
        if (bad != null) {
            return invalid(id, bad);
        }
        users.updateProfile(client.userId(), data.fullName, data.birthday, data.avatar.trim(),
                data.showOnline ? 1 : 0);
        return Message.ok(id, profile(users.findById(client.userId()))).toLine();
    }

    private static String check(ProfileData d) {
        if (d == null || !AuthHandler.validName(d.fullName)) {
            return "full_name";
        }
        if (!AuthHandler.validBirthday(d.birthday)) {
            return "birthday";
        }
        if (!AuthHandler.validAvatar(d.avatar)) {
            return "avatar";
        }
        if (d.showOnline == null) {
            return "show_online";
        }
        return null;
    }

    // ---------- CHANGE_PASSWORD ----------

    String changePassword(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        PasswordData data = request.getData(PasswordData.class);
        if (data == null || !AuthHandler.validPassword(data.newPassword)) {
            return invalid(id, "new_password");
        }
        User user = users.findById(client.userId());
        if (data.oldPassword == null || !PasswordHasher.matches(data.oldPassword, user.getPasswordHash())) {
            return Message.error(id, Protocol.WRONG_PASSWORD).toLine();
        }
        users.changePassword(user.getId(), data.newPassword);
        return Message.ok(id, null).toLine();
    }

    // ---------- helpers ----------

    // The profile object of PROTOCOL.md. birthday is left out when the user has none.
    private static Map<String, Object> profile(User user) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("user_id", user.getId());
        p.put("full_name", user.getFullName());
        p.put("email", user.getEmail());
        p.put("birthday", user.getBirthday());
        p.put("avatar", user.getAvatar());
        p.put("show_online", user.getShowOnline() == 1);
        return p;
    }

    private static int idOf(Message request) {
        return request.getId() == null ? 0 : request.getId();
    }

    private static String invalid(int id, String field) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("field", field);
        return Message.error(id, Protocol.INVALID_DATA, data).toLine();
    }
}
