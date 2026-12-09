package com.iwish.server.db;

import com.iwish.server.model.NoticeRow;
import com.iwish.server.util.TimeAgo;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Newest notifications for "Recent activity". */
public class NoticeDao {

    /**
     * The newest notifications, newest first. The same event is stored once per recipient
     * (for example "The desk lamp is complete" for three friends), so identical messages are shown once.
     */
    public List<NoticeRow> latest(int limit) throws SQLException {
        String sql = "SELECT type, message, MAX(created_at) AS last_at, MAX(id) AS last_id "
                + "FROM notifications GROUP BY type, message ORDER BY last_at DESC, last_id DESC";
        List<NoticeRow> rows = new ArrayList<>();
        try (Connection con = Db.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setMaxRows(limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new NoticeRow(
                            rs.getString("type"),
                            rs.getString("message"),
                            TimeAgo.format(rs.getTimestamp("last_at").toLocalDateTime())));
                }
            }
        }
        return rows;
    }
}
