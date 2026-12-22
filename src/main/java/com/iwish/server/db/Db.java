package com.iwish.server.db;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Opens the embedded Derby database in data/iwishdb.
 * The first time the server starts it creates the tables and the seed data.
 */
public class Db {

    private static final String URL = "jdbc:derby:data/iwishdb;create=true";

    public static Connection connect() throws SQLException {
        return DriverManager.getConnection(URL);
    }

    // Call once when the server starts
    public static void init() throws SQLException, IOException {   
        try (Connection con = connect()) {
            if (tableExists(con, "USERS")) {
                addSourceColumns(con);
                return;
            }
            con.setAutoCommit(false);
            try {
                moveOldChats();
                runScript(con, "/db/schema.sql");
                runScript(con, "/db/seed.sql");
                con.commit();
            } catch (SQLException | IOException e) {
                con.rollback();
                throw e;
            }
        }
    }

    /**
     * A new database starts from the seed ids again, so chat files left from an old one would show
     * up in the new users' chats. They are moved aside, not deleted.
     */
    private static void moveOldChats() throws IOException {
        java.nio.file.Path chats = java.nio.file.Paths.get("data", "chats");
        if (java.nio.file.Files.isDirectory(chats)) {
            java.nio.file.Files.move(chats, chats.resolveSibling("chats-old-" + System.currentTimeMillis()));
        }
    }

    /** A database made before Import from web does not have these two columns yet. */
    private static void addSourceColumns(Connection con) throws SQLException {
        try (ResultSet rs = con.getMetaData().getColumns(null, "APP", "CATALOG_ITEMS", "SOURCE")) {
            if (rs.next()) {
                return;
            }
        }
        try (Statement st = con.createStatement()) {
            st.executeUpdate("ALTER TABLE catalog_items ADD COLUMN source_id VARCHAR(40)");
            st.executeUpdate("ALTER TABLE catalog_items ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'ADMIN'");
        }
    }

    // Call when the server stops
    public static void shutdown() {
        try {
            DriverManager.getConnection("jdbc:derby:;shutdown=true");
        } catch (SQLException e) {
            // Derby always throws XJ015 when it shuts down normally
        }
    }

    private static boolean tableExists(Connection con, String table) throws SQLException {
        try (ResultSet rs = con.getMetaData().getTables(null, "APP", table, null)) {
            return rs.next();
        }
    }

    // JDBC runs one statement at a time, so the file is split on ";"
    // (none of our SQL has a ";" inside a text value)
    private static void runScript(Connection con, String path) throws SQLException, IOException {
        String sql;
        try (InputStream in = Db.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IOException("Missing " + path);
            }
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        try (Statement st = con.createStatement()) {
            for (String part : sql.split(";")) {
                if (!part.isBlank()) {
                    st.executeUpdate(part);
                }
            }
        }
    }
}