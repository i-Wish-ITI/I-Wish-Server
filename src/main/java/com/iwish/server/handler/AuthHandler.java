package com.iwish.server.handler;

import com.iwish.server.db.NotificationDAO;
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
import java.util.regex.Pattern;

/**
 * REGISTER, LOGIN and LOGOUT (PROTOCOL.md, account).
 * The user is bound to the connection here; every other handler reads it from the connection.
 */
public class AuthHandler {

    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");
    private static final int MIN_PASSWORD = 8;

    private final UserDAO users = new UserDAO();
    private final NotificationDAO notifications = new NotificationDAO();

    public void registerAll(RequestRouter router) {
        router.register(Protocol.REGISTER, this::register);
        router.register(Protocol.LOGIN, this::login);
        router.register(Protocol.LOGOUT, this::logout);
    }

    // What the client sends (PROTOCOL.md). Gson fills them, full_name goes to fullName.
    static class RegisterData {
        String fullName;
        String email;
        String password;
        LocalDate birthday;
        String avatar;
    }

    static class LoginData {
        String email;
        String password;
    }

    // ---------- REGISTER ----------

    String register(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        RegisterData data;
        try {
            data = request.getData(RegisterData.class);
        } catch (RuntimeException e) {
            return invalid(id, "birthday"); // the only field Gson can fail on is the date
        }
        String bad = check(data);
        if (bad != null) {
            return invalid(id, bad);
        }
        if (users.emailExists(data.email)) {
            return Message.error(id, Protocol.EMAIL_EXISTS).toLine();
        }
        int userId;
        try {
            userId = users.create(data.fullName, data.email, data.password, data.birthday, data.avatar);
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                // someone took the same email between the check and the insert
                return Message.error(id, Protocol.EMAIL_EXISTS).toLine();
            }
            throw e;
        }
        // A new account is signed in right away (PROTOCOL.md: REGISTER starts the session)
        signOutIfNeeded(client);
        client.signIn(userId, data.email.trim().toLowerCase());
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("user_id", userId);
        return Message.ok(id, reply).toLine();
    }

    // Returns the name of the first bad field, or null when everything is fine
    private static String check(RegisterData d) {
        if (d == null || !validName(d.fullName)) {
            return "full_name";
        }
        if (d.email == null || d.email.trim().length() > 120 || !EMAIL.matcher(d.email.trim()).matches()) {
            return "email";
        }
        if (!validPassword(d.password)) {
            return "password";
        }
        if (!validBirthday(d.birthday)) {
            return "birthday";
        }
        if (!validAvatar(d.avatar)) {
            return "avatar";
        }
        return null;
    }

    // Same rules for REGISTER and the profile requests (ProfileHandler)
    static boolean validName(String name) {
        return name != null && name.trim().length() >= 2 && name.trim().length() <= 40;
    }

    static boolean validPassword(String password) {
        return password != null && password.length() >= MIN_PASSWORD && password.length() <= 100;
    }

    static boolean validBirthday(LocalDate birthday) {
        return birthday == null || !birthday.isAfter(LocalDate.now());
    }

    static boolean validAvatar(String avatar) {
        return avatar != null && !avatar.isBlank() && avatar.length() <= 3;
    }

    // ---------- LOGIN ----------

    String login(Message request, ClientHandler client) throws SQLException {
        int id = idOf(request);
        LoginData data = request.getData(LoginData.class);
        if (data == null || data.email == null || data.password == null) {
            return Message.error(id, Protocol.BAD_CREDENTIALS).toLine();
        }
        User user = users.checkLogin(data.email, data.password);
        if (user == null) {
            return Message.error(id, Protocol.BAD_CREDENTIALS).toLine();
        }
        // Before signing in: if the count fails, the user is not left half signed in
        String reply = loginReply(id, user);
        if (Integer.valueOf(user.getId()).equals(client.userId())) {
            return reply; // already signed in as this user on this connection
        }
        signOutIfNeeded(client);
        if (!client.signIn(user.getId(), user.getEmail())) {
            return Message.error(id, Protocol.ALREADY_ONLINE).toLine();
        }
        return reply;
    }

    private String loginReply(int id, User user) throws SQLException {
        Map<String, Object> reply = new LinkedHashMap<>();
        reply.put("user_id", user.getId());
        reply.put("full_name", user.getFullName());
        reply.put("avatar", user.getAvatar());
        reply.put("unread", notifications.countUnread(user.getId()));
        return Message.ok(id, reply).toLine();
    }

    // ---------- LOGOUT ----------

    String logout(Message request, ClientHandler client) {
        client.signOut(); // the connection stays open, the session ends
        return Message.ok(idOf(request), null).toLine();
    }

    // ---------- helpers ----------

    private static void signOutIfNeeded(ClientHandler client) {
        if (client.userId() != null) {
            client.signOut();
        }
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
