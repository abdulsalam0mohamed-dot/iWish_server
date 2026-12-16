package com.mycompany.iwish_server;

import java.sql.*;

public class ContributionHandler {

    private static final double MIN_AMOUNT = 10.0;

    private final Connection con;

    public ContributionHandler(Connection con) {
        this.con = con;
    }

 
    public String contribute(String[] parts) {
        int wishItemId = Integer.parseInt(parts[1]);
        int contributorId = Integer.parseInt(parts[2]);
        double amount = Double.parseDouble(parts[3]);

        if (amount < MIN_AMOUNT) {
            return "CONTRIBUTE_ERROR|Minimum contribution is " + MIN_AMOUNT + " EGP";
        }

        try {
            con.setAutoCommit(false);

            double target, collected;
            int ownerId;
            boolean completed;

            String infoSql = "SELECT W.TARGETAMOUNT, W.COLLECTEDAMOUNT, W.ISCOMPLETED, L.OWNER_ID "
                    + "FROM WISH_LIST_ITEMS W JOIN WISH_LISTS L ON W.WISHLIST_ID = L.ID "
                    + "WHERE W.ID = ?";
            try (PreparedStatement ps = con.prepareStatement(infoSql)) {
                ps.setInt(1, wishItemId);
                ResultSet rs = ps.executeQuery();
                if (!rs.next()) {
                    con.rollback();
                    return "CONTRIBUTE_ERROR|Item not found";
                }
                target = rs.getDouble("TARGETAMOUNT");
                collected = rs.getDouble("COLLECTEDAMOUNT");
                completed = rs.getBoolean("ISCOMPLETED");
                ownerId = rs.getInt("OWNER_ID");
            }

            if (ownerId == contributorId) {
                con.rollback();
                return "CONTRIBUTE_ERROR|You cannot contribute to your own gift";
            }
            if (completed) {
                con.rollback();
                return "CONTRIBUTE_ERROR|This gift is already fully funded";
            }
            double remaining = target - collected;
            if (amount > remaining) {
                con.rollback();
                return "CONTRIBUTE_ERROR|Amount exceeds remaining " + remaining + " EGP";
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO CONTRIBUTIONS (WISHITEM_ID, CONTRIBUTOR_ID, AMOUNT) VALUES (?, ?, ?)")) {
                ps.setInt(1, wishItemId);
                ps.setInt(2, contributorId);
                ps.setDouble(3, amount);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "UPDATE WISH_LIST_ITEMS SET COLLECTEDAMOUNT = COLLECTEDAMOUNT + ? WHERE ID = ?")) {
                ps.setDouble(1, amount);
                ps.setInt(2, wishItemId);
                ps.executeUpdate();
            }

            boolean isFunded = (collected + amount) >= target;
            if (isFunded) {
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE WISH_LIST_ITEMS SET ISCOMPLETED = ? WHERE ID = ?")) {
                    ps.setBoolean(1, true);
                    ps.setInt(2, wishItemId);
                    ps.executeUpdate();
                }
            }

            con.commit();
            return isFunded ? "CONTRIBUTE_SUCCESS|FUNDED" : "CONTRIBUTE_SUCCESS|OK";

        } catch (SQLException e) {
            try {
                con.rollback();
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
            e.printStackTrace();
            return "CONTRIBUTE_ERROR|Transaction failed";
        } finally {
            try {
                con.setAutoCommit(true);
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
        }
    }
}
