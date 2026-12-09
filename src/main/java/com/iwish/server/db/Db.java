package com.iwish.server.db;

import com.iwish.server.util.ServerLog;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Embedded Derby database for the server project. Clients never touch it.
 *
 * Call Db.init() once at start-up, never on the JavaFX thread. It is safe to call more than once.
 */
public final class Db {

    public static final String URL = "jdbc:derby:database/iwishDB;create=true";
    private static final String SCHEMA_RESOURCE = "/sql/schema.sql";
    private static final String SEED_RESOURCE = "/sql/seed.sql";

    private static boolean ready;

    private Db() {
    }

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL);
    }

    /** Creates the tables from schema.sql and loads seed.sql, but only the first time (no USERS table yet). */
    public static synchronized void init() throws SQLException {
        if (ready) {
            return;
        }
        try {
            Files.createDirectories(Path.of("database"));
        } catch (IOException e) {
            throw new SQLException("Cannot create the database folder: " + e.getMessage(), e);
        }
        // Keep derby.log inside the database folder instead of the project root.
        System.setProperty("derby.stream.error.file", "database/derby.log");

        try (Connection con = getConnection()) {
            if (!tableExists(con, "USERS")) {
                ServerLog.info("Database is new: creating tables and loading seed data");
                con.setAutoCommit(false);
                try {
                    runScript(con, SCHEMA_RESOURCE);
                    runScript(con, SEED_RESOURCE);
                    con.commit();
                } catch (SQLException | RuntimeException e) {
                    con.rollback();
                    throw e;
                }
                ServerLog.info("Database ready (schema and seed loaded)");
            } else {
                ServerLog.info("Database ready (existing data)");
            }
        }
        ready = true;
    }

    /** Stops embedded Derby cleanly. Call when the application closes. */
    public static synchronized void shutdown() {
        try {
            DriverManager.getConnection("jdbc:derby:;shutdown=true");
        } catch (SQLException e) {
            // Derby always reports a normal shutdown as an exception (state XJ015 or 08006).
        }
        ready = false;
    }

    /** True when the SQL state means a foreign key blocked a delete or insert. */
    public static boolean isForeignKeyViolation(SQLException e) {
        return "23503".equals(e.getSQLState());
    }

    public static boolean isUniqueViolation(SQLException e) {
        return "23505".equals(e.getSQLState());
    }

    private static boolean tableExists(Connection con, String table) throws SQLException {
        DatabaseMetaData meta = con.getMetaData();
        try (ResultSet rs = meta.getTables(null, "APP", table, new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    private static void runScript(Connection con, String resource) throws SQLException {
        String script = readResource(resource);
        for (String sql : splitStatements(script)) {
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                ps.execute();
            }
        }
    }

    private static String readResource(String resource) throws SQLException {
        try (InputStream in = Db.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new SQLException("Missing resource " + resource
                        + " (put it in src/main/resources/sql/)");
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.joining("\n"));
            }
        } catch (IOException e) {
            throw new SQLException("Cannot read " + resource + ": " + e.getMessage(), e);
        }
    }

    /** Splits a script on ';' outside quotes and drops "-- comment" lines. */
    static List<String> splitStatements(String script) {
        List<String> statements = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuote = false;
        for (int i = 0; i < script.length(); i++) {
            char c = script.charAt(i);
            if (!inQuote && c == '-' && i + 1 < script.length() && script.charAt(i + 1) == '-') {
                while (i < script.length() && script.charAt(i) != '\n') {
                    i++;
                }
                continue;
            }
            if (c == '\'') {
                inQuote = !inQuote;
            }
            if (c == ';' && !inQuote) {
                addIfNotBlank(statements, current);
            } else {
                current.append(c);
            }
        }
        addIfNotBlank(statements, current);
        return statements;
    }

    private static void addIfNotBlank(List<String> statements, StringBuilder current) {
        String sql = current.toString().trim();
        if (!sql.isEmpty()) {
            statements.add(sql);
        }
        current.setLength(0);
    }
}
