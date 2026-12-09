package com.iwish.server.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Hand-written JSON helper. No JSON library is allowed, so this is the one place that turns Java
 * values into JSON text and back.
 *
 * <p>Framing rule the whole server follows: <b>one JSON object per line, UTF-8, terminated by a
 * single newline ('\n'), never pretty printed.</b> A reader reads one line, calls
 * {@link #read(String)}, and answers with {@link #write(Object)} followed by '\n'.</p>
 *
 * <p>write: Map becomes a JSON object, List (any Iterable) an array, plus String, Number, Boolean,
 * null. read: one JSON object into a Map that keeps the key order; nested objects are Map, arrays
 * are List, whole numbers are Long, decimals are Double, null stays null.</p>
 */
public final class Json {

    private Json() {
    }

    /** Thrown for anything that is not valid JSON. The message says what went wrong and where. */
    public static class JsonException extends RuntimeException {
        public JsonException(String message) {
            super(message);
        }
    }

    // ---------- writing ----------

    /** Turns a Map, List, String, Number, Boolean or null into compact single-line JSON. */
    public static String write(Object value) {
        StringBuilder out = new StringBuilder(128);
        writeValue(value, out);
        return out.toString();
    }

    private static void writeValue(Object value, StringBuilder out) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String) {
            writeString((String) value, out);
        } else if (value instanceof Boolean) {
            out.append(value);
        } else if (value instanceof Number) {
            double number = ((Number) value).doubleValue();
            boolean decimal = value instanceof Double || value instanceof Float;
            if (decimal && (Double.isNaN(number) || Double.isInfinite(number))) {
                throw new JsonException("Cannot write " + value + " as JSON: not a finite number");
            }
            out.append(value);
        } else if (value instanceof Map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                if (!(entry.getKey() instanceof String)) {
                    throw new JsonException("JSON object keys must be strings, got: " + entry.getKey());
                }
                out.append(first ? "" : ",");
                first = false;
                writeString((String) entry.getKey(), out);
                out.append(':');
                writeValue(entry.getValue(), out);
            }
            out.append('}');
        } else if (value instanceof Iterable) {
            out.append('[');
            boolean first = true;
            for (Object item : (Iterable<?>) value) {
                out.append(first ? "" : ",");
                first = false;
                writeValue(item, out);
            }
            out.append(']');
        } else {
            throw new JsonException("Cannot write a " + value.getClass().getName() + " as JSON");
        }
    }

    /** One string, quoted, with quotes, backslashes and control characters escaped. */
    private static void writeString(String text, StringBuilder out) {
        out.append('"');
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '"': out.append("\\\""); break;
                case '\\': out.append("\\\\"); break;
                case '\b': out.append("\\b"); break;
                case '\f': out.append("\\f"); break;
                case '\n': out.append("\\n"); break;
                case '\r': out.append("\\r"); break;
                case '\t': out.append("\\t"); break;
                default:
                    if (c < 0x20) {
                        out.append(String.format("\\u%04x", (int) c));
                    } else {
                        out.append(c);
                    }
            }
        }
        out.append('"');
    }

    // ---------- reading ----------

    /** Parses one JSON object into a Map. Throws {@link JsonException} on anything invalid. */
    public static Map<String, Object> read(String text) {
        if (text == null) {
            throw new JsonException("Cannot read null: expected one JSON object");
        }
        Object value = new Parser(text).readDocument();
        if (!(value instanceof Map)) {
            throw new JsonException("Expected one JSON object at the top level, got " + describe(value));
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> object = (Map<String, Object>) value;
        return object;
    }

    private static String describe(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Map) {
            return "an object";
        }
        if (value instanceof List) {
            return "an array";
        }
        if (value instanceof String) {
            return "a string";
        }
        if (value instanceof Number) {
            return "a number";
        }
        return "a boolean";
    }

    /** Recursive-descent parser over one JSON text. One instance per read, so it needs no locking. */
    private static final class Parser {

        private final String text;
        private int index;

        Parser(String text) {
            this.text = text;
        }

        Object readDocument() {
            skipWhitespace();
            if (index >= text.length()) {
                throw error("Empty input, expected one JSON object");
            }
            Object value = readValue();
            skipWhitespace();
            if (index < text.length()) {
                throw error("Unexpected text after the JSON value");
            }
            return value;
        }

        private Object readValue() {
            skipWhitespace();
            char c = peek();
            switch (c) {
                case '{': return readObject();
                case '[': return readArray();
                case '"': return readString();
                case 't': expectWord("true"); return Boolean.TRUE;
                case 'f': expectWord("false"); return Boolean.FALSE;
                case 'n': expectWord("null"); return null;
                default:
                    if (c == '-' || isDigit(c)) {
                        return readNumber();
                    }
                    throw error("Unexpected character '" + c + "'");
            }
        }

        private Map<String, Object> readObject() {
            Map<String, Object> object = new LinkedHashMap<>();
            index++; // the '{'
            skipWhitespace();
            if (peek() == '}') {
                index++;
                return object;
            }
            while (true) {
                skipWhitespace();
                if (peek() != '"') {
                    throw error("Expected a key in double quotes");
                }
                String key = readString();
                skipWhitespace();
                if (peek() != ':') {
                    throw error("Expected ':' after the key \"" + key + "\"");
                }
                index++;
                object.put(key, readValue());
                skipWhitespace();
                char c = peek();
                if (c == '}') {
                    index++;
                    return object;
                }
                if (c != ',') {
                    throw error("Expected ',' or '}'");
                }
                index++;
            }
        }

        private List<Object> readArray() {
            List<Object> list = new ArrayList<>();
            index++; // the '['
            skipWhitespace();
            if (peek() == ']') {
                index++;
                return list;
            }
            while (true) {
                list.add(readValue());
                skipWhitespace();
                char c = peek();
                if (c == ']') {
                    index++;
                    return list;
                }
                if (c != ',') {
                    throw error("Expected ',' or ']'");
                }
                index++;
            }
        }

        private String readString() {
            StringBuilder out = new StringBuilder();
            index++; // the opening quote
            while (true) {
                if (index >= text.length()) {
                    throw error("Unterminated string");
                }
                char c = text.charAt(index++);
                if (c == '"') {
                    return out.toString();
                }
                if (c != '\\') {
                    out.append(c);
                    continue;
                }
                if (index >= text.length()) {
                    throw error("Unterminated escape sequence");
                }
                char escape = text.charAt(index++);
                switch (escape) {
                    case '"': out.append('"'); break;
                    case '\\': out.append('\\'); break;
                    case '/': out.append('/'); break;
                    case 'b': out.append('\b'); break;
                    case 'f': out.append('\f'); break;
                    case 'n': out.append('\n'); break;
                    case 'r': out.append('\r'); break;
                    case 't': out.append('\t'); break;
                    case 'u': out.append(readUnicodeEscape()); break;
                    default: throw error("Unknown escape \\" + escape);
                }
            }
        }

        /** The four hex digits of a backslash-u escape (the backslash and the u are already consumed). */
        private char readUnicodeEscape() {
            if (index + 4 > text.length()) {
                throw error("Bad \\u escape: four hex digits expected");
            }
            String hex = text.substring(index, index + 4);
            index += 4;
            try {
                return (char) Integer.parseInt(hex, 16);
            } catch (NumberFormatException e) {
                throw error("Bad \\u escape \"" + hex + "\"");
            }
        }

        private Object readNumber() {
            int start = index;
            if (peek() == '-') {
                index++;
            }
            while (index < text.length() && isDigit(text.charAt(index))) {
                index++;
            }
            boolean decimal = false;
            if (index < text.length() && text.charAt(index) == '.') {
                decimal = true;
                index++;
                while (index < text.length() && isDigit(text.charAt(index))) {
                    index++;
                }
            }
            if (index < text.length() && (text.charAt(index) == 'e' || text.charAt(index) == 'E')) {
                decimal = true;
                index++;
                if (index < text.length() && (text.charAt(index) == '+' || text.charAt(index) == '-')) {
                    index++;
                }
                while (index < text.length() && isDigit(text.charAt(index))) {
                    index++;
                }
            }
            String number = text.substring(start, index);
            try {
                return decimal ? (Object) Double.valueOf(number) : (Object) Long.valueOf(number);
            } catch (NumberFormatException e) {
                throw error("Bad number \"" + number + "\"");
            }
        }

        private void expectWord(String word) {
            if (!text.startsWith(word, index)) {
                throw error("Expected \"" + word + "\"");
            }
            index += word.length();
        }

        private void skipWhitespace() {
            while (index < text.length()) {
                char c = text.charAt(index);
                if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                    return;
                }
                index++;
            }
        }

        private char peek() {
            if (index >= text.length()) {
                throw error("Unexpected end of input");
            }
            return text.charAt(index);
        }

        private static boolean isDigit(char c) {
            return c >= '0' && c <= '9';
        }

        private JsonException error(String message) {
            return new JsonException(message + " (position " + index + ")");
        }
    }
}
