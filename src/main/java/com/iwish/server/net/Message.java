package com.iwish.server.net;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * One line on the socket. The same class is used for all three kinds:
 *   request  {"type":"LOGIN","id":1,"data":{...}}
 *   reply    {"id":1,"status":"OK","data":{...}}  or  {"id":1,"status":"ERROR","code":"BAD_CREDENTIALS"}
 *   push     {"type":"NOTIFY","data":{...}}
 * Fields that are null are not written. Same file in the client and the server.
 */
public class Message {

    private String type;
    private Integer id;
    private String status;
    private String code;
    private JsonElement data;

    public Message() {
    }

    // ---------- making messages ----------

    public static Message request(String type, int id, Object data) {
        Message m = new Message();
        m.type = type;
        m.id = id;
        m.data = toTree(data);
        return m;
    }

    public static Message ok(int id, Object data) {
        Message m = new Message();
        m.id = id;
        m.status = Protocol.OK;
        m.data = toTree(data);
        return m;
    }

    // data is optional, for example {"min":60} with AMOUNT_TOO_SMALL
    public static Message error(int id, String code, Object data) {
        Message m = new Message();
        m.id = id;
        m.status = Protocol.ERROR;
        m.code = code;
        m.data = toTree(data);
        return m;
    }

    public static Message error(int id, String code) {
        return error(id, code, null);
    }

    public static Message push(String type, Object data) {
        Message m = new Message();
        m.type = type;
        m.data = toTree(data);
        return m;
    }

    // ---------- the wire ----------

    // One line of JSON, without the "\n" (println adds it)
    public String toLine() {
        return Protocol.GSON.toJson(this);
    }

    // Throws com.google.gson.JsonSyntaxException if the line is not valid JSON
    public static Message fromLine(String line) {
        Message m = Protocol.GSON.fromJson(line, Message.class);
        if (m == null) {
            throw new com.google.gson.JsonSyntaxException("empty line");
        }
        return m;
    }

    // ---------- reading ----------

    public String getType() { return type; }
    public Integer getId() { return id; }
    public String getStatus() { return status; }
    public String getCode() { return code; }

    public boolean isOk() { return Protocol.OK.equals(status); }
    public boolean isError() { return Protocol.ERROR.equals(status); }
    public boolean isPush() { return id == null && type != null; }

    // data as a class, for example message.getData(LoginData.class)
    public <T> T getData(Class<T> type) {
        return data == null ? null : Protocol.GSON.fromJson(data, type);
    }

    // data as a JSON object, never null, for quick reads like getData().get("email")
    public JsonObject getData() {
        return data != null && data.isJsonObject() ? data.getAsJsonObject() : new JsonObject();
    }

    private static JsonElement toTree(Object data) {
        return data == null ? null : Protocol.GSON.toJsonTree(data);
    }

    @Override
    public String toString() {
        return toLine();
    }
}
