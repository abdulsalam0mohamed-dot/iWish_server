package com.mycompany.iwish_server;

import java.sql.*;

public class WishListHandler {

    private final Connection con;

    public WishListHandler(Connection con) {
        this.con = con;
    }
    
    
        // ADD_NEW_ITEM|userId|name|price|target|category|note|visible
    public String addNewItem(String[] parts) {
        if (parts.length < 5) return "ADD_NEW_ITEM_ERROR|Missing data";

        int userId;
        double price, target;
        try {
            userId = Integer.parseInt(parts[1]);
            price = Double.parseDouble(parts[3]);
            target = Double.parseDouble(parts[4]);
        } catch (NumberFormatException e) {
            return "ADD_NEW_ITEM_ERROR|Invalid number";
        }

        String name = parts[2].trim();
        String category = parts.length > 5 ? parts[5].trim() : "";
        String note = parts.length > 6 ? parts[6].trim() : "";
        int visible = (parts.length > 7 && parts[7].trim().equals("0")) ? 0 : 1;

        if (name.isEmpty()) return "ADD_NEW_ITEM_ERROR|Item name is required";
        if (price <= 0 || target <= 0) return "ADD_NEW_ITEM_ERROR|Price must be positive";

        try {
            int itemId = -1;
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO ITEMS (NAME, PRICE, CATEGORY, NOTE, IS_VISIBLE) VALUES (?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, name);
                ps.setDouble(2, price);
                ps.setString(3, category.isEmpty() ? null : category);
                ps.setString(4, note.isEmpty() ? null : note);
                ps.setInt(5, visible);
                ps.executeUpdate();
                ResultSet keys = ps.getGeneratedKeys();
                if (keys.next()) itemId = keys.getInt(1);
            }
            if (itemId == -1) return "ADD_NEW_ITEM_FAILED";

            String r = addItem(new String[]{"ADD_WISH_ITEM",
                    String.valueOf(userId), String.valueOf(itemId), String.valueOf(target)});
            return r.equals("ADD_WISH_ITEM_SUCCESS") ? "ADD_NEW_ITEM_SUCCESS" : "ADD_NEW_ITEM_FAILED";
        } catch (SQLException e) {
            e.printStackTrace();
            return "ADD_NEW_ITEM_FAILED";
        }
    }
    

    // ADD_WISH_ITEM|userId|itemId|targetAmount
    public String addItem(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        int itemId = Integer.parseInt(parts[2]);
        double targetAmount = Double.parseDouble(parts[3]);

        try {
            int wishListId = -1;
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT ID FROM WISH_LISTS WHERE OWNER_ID = ?")) {
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    wishListId = rs.getInt("ID");
                }
            }

            if (wishListId == -1) {
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO WISH_LISTS (OWNER_ID, TITLE) VALUES (?, 'My Wish List')",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, userId);
                    ps.executeUpdate();
                    ResultSet keys = ps.getGeneratedKeys();
                    if (keys.next()) {
                        wishListId = keys.getInt(1);
                    }
                }
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO WISH_LIST_ITEMS (WISHLIST_ID, ITEM_ID, TARGETAMOUNT, COLLECTEDAMOUNT, ISCOMPLETED) "
                    + "VALUES (?, ?, ?, 0, ?)")) {
                ps.setInt(1, wishListId);
                ps.setInt(2, itemId);
                ps.setDouble(3, targetAmount);
                ps.setBoolean(4, false);
                if (ps.executeUpdate() > 0) {
                    return "ADD_WISH_ITEM_SUCCESS";
                }
            }
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                return "ADD_WISH_ITEM_ERROR|Item is already on your wish list";
            }
            e.printStackTrace();
        }
        return "ADD_WISH_ITEM_FAILED";
    }

    // EDIT_WISH_ITEM|wishItemId|userId|newTargetAmount
    public String editItem(String[] parts) {
        int wishItemId = Integer.parseInt(parts[1]);
        int userId = Integer.parseInt(parts[2]);
        double newTarget = Double.parseDouble(parts[3]);

        if (newTarget <= 0) {
            return "EDIT_WISH_ITEM_ERROR|Amount must be positive";
        }

        String sql = "UPDATE WISH_LIST_ITEMS SET TARGETAMOUNT = ? "
                + "WHERE ID = ? AND ISCOMPLETED = ? AND COLLECTEDAMOUNT <= ? "
                + "AND WISHLIST_ID IN (SELECT ID FROM WISH_LISTS WHERE OWNER_ID = ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setDouble(1, newTarget);
            ps.setInt(2, wishItemId);
            ps.setBoolean(3, false);
            ps.setDouble(4, newTarget);
            ps.setInt(5, userId);
            if (ps.executeUpdate() > 0) {
                return "EDIT_WISH_ITEM_SUCCESS";
            }
            return "EDIT_WISH_ITEM_ERROR|Not allowed or item not found";
        } catch (SQLException e) {
            e.printStackTrace();
            return "EDIT_WISH_ITEM_FAILED";
        }
    }

    // REMOVE_WISH_ITEM|wishItemId|userId
    public String removeItem(String[] parts) {
        int wishItemId = Integer.parseInt(parts[1]);
        int userId = Integer.parseInt(parts[2]);

        try {
            con.setAutoCommit(false);

            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT W.ID FROM WISH_LIST_ITEMS W JOIN WISH_LISTS L ON W.WISHLIST_ID = L.ID "
                    + "WHERE W.ID = ? AND L.OWNER_ID = ?")) {
                ps.setInt(1, wishItemId);
                ps.setInt(2, userId);
                if (!ps.executeQuery().next()) {
                    con.rollback();
                    return "REMOVE_WISH_ITEM_ERROR|Unauthorized or item not found";
                }
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "DELETE FROM CONTRIBUTIONS WHERE WISHITEM_ID = ?")) {
                ps.setInt(1, wishItemId);
                ps.executeUpdate();
            }

            try (PreparedStatement ps = con.prepareStatement(
                    "DELETE FROM WISH_LIST_ITEMS WHERE ID = ?")) {
                ps.setInt(1, wishItemId);
                if (ps.executeUpdate() > 0) {
                    con.commit();
                    return "REMOVE_WISH_ITEM_SUCCESS";
                }
            }
            con.rollback();
        } catch (SQLException e) {
            try {
                con.rollback();
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
            e.printStackTrace();
        } finally {
            try {
                con.setAutoCommit(true);
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
        }
        return "REMOVE_WISH_ITEM_FAILED";
    }

    // GET_USER_WISHLIST|userId
    public String getWishlist(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        StringBuilder result = new StringBuilder("USER_WISHLIST_SUCCESS|");

        String sql = "SELECT I.ID AS ITEM_ID, I.NAME AS ITEM_NAME, I.PRICE, "
                + "W.ID AS WISH_ITEM_ID, W.TARGETAMOUNT, W.COLLECTEDAMOUNT, W.ISCOMPLETED "
                + "FROM WISH_LISTS L "
                + "JOIN WISH_LIST_ITEMS W ON L.ID = W.WISHLIST_ID "
                + "JOIN ITEMS I ON W.ITEM_ID = I.ID "
                + "WHERE L.OWNER_ID = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                result.append(rs.getInt("WISH_ITEM_ID")).append(",")
                        .append(rs.getInt("ITEM_ID")).append(",")
                        .append(rs.getString("ITEM_NAME")).append(",")
                        .append(rs.getDouble("PRICE")).append(",")
                        .append(rs.getDouble("TARGETAMOUNT")).append(",")
                        .append(rs.getDouble("COLLECTEDAMOUNT")).append(",")
                        .append(rs.getBoolean("ISCOMPLETED")).append(";");
            }
            return result.toString();
        } catch (SQLException e) {
            e.printStackTrace();
            return "USER_WISHLIST_ERROR|Database error";
        }
    }
}
