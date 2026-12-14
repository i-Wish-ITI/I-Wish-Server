package com.iwish.server.tools;

import com.iwish.server.db.ContributionDAO;
import com.iwish.server.db.Db;
import com.iwish.server.db.NotificationDAO;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

/** Demo aid: exercise ContributionDAO and NotificationDAO against the local database. */
public class TestContribution {

    public static void main(String[] args) throws Exception {
        Db.init();

        int wishId = 0;
        int ownerId = 0;
        BigDecimal price = BigDecimal.ZERO;

        try (Connection con = Db.connect();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id, owner_id, price FROM wish_items WHERE status <> 'FUNDED' FETCH FIRST 1 ROWS ONLY")) {
            if (rs.next()) {
                wishId = rs.getInt("id");
                ownerId = rs.getInt("owner_id");
                price = rs.getBigDecimal("price");
            }
        }
        if (wishId == 0) {
            System.out.println("No open wish to test with");
            return;
        }

        int contributorId = 0;
        try (Connection con = Db.connect();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT id FROM users WHERE id <> " + ownerId + " FETCH FIRST 1 ROWS ONLY")) {
            if (rs.next()) {
                contributorId = rs.getInt("id");
            }
        }

        BigDecimal amount = price.multiply(new BigDecimal("0.05")).max(new BigDecimal("10"));
        System.out.println("wish=" + wishId + " owner=" + ownerId
                + " contributor=" + contributorId + " amount=" + amount);

        ContributionDAO contributions = new ContributionDAO();
        ContributionDAO.ContributionResult r =
                contributions.add(wishId, contributorId, amount);
        System.out.println("add -> collected=" + r.collected
                + " percent=" + r.percent + " status=" + r.status);

        NotificationDAO notifications = new NotificationDAO();
        int notificationId = notifications.create(ownerId, "PROGRESS", wishId, contributorId,
                "Test contribution", amount, r.percent, null);
        System.out.println("notification id = " + notificationId);
        System.out.println("list for owner = " + notifications.listForUser(ownerId).size());
        System.out.println("markRead = " + notifications.markRead(notificationId, ownerId));
        System.out.println("markAllRead = " + notifications.markAllRead(ownerId));
    }
}