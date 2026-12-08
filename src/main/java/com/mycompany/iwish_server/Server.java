package com.mycompany.iwish_server;

import com.mycompany.iwish_server.models.*;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.apache.derby.jdbc.ClientDriver;

public class Server {
    
    private static final String DB_URL = "jdbc:derby://localhost:1527/iWish";
    private static final String USER = "root";
    private static final String PASS = "root";
    private Connection con;

    public Server() {
        try {
            DriverManager.registerDriver(new ClientDriver());
            con = DriverManager.getConnection(DB_URL, USER, PASS);
            System.out.println("✅ Database Connected Successfully!");
        } catch (SQLException ex) {
            Logger.getLogger(Server.class.getName()).log(Level.SEVERE, null, ex);
        }
    }

    public String handleClientMessage(String message) {
        if (message == null || message.trim().isEmpty()) return "ERROR|Empty message";
        
        String[] parts = message.split("\\|");
        String command = parts[0].toUpperCase();

        switch (command) {
            case "SIGNUP": return handleSignup(parts);
            case "LOGIN": return handleLogin(parts);
            case "SEND_REQUEST": return handleSendRequest(parts);
            case "ACCEPT_REQUEST": return handleAcceptRequest(parts);
            case "GET_WISH_LIST": return handleGetWishList(parts);
            case "CONTRIBUTE": return handleContribute(parts);
            default: return "ERROR|Unknown command";
        }
    }

    private String handleSignup(String[] parts) {
        String sql = "INSERT INTO USERS (USERNAME, EMAIL, PASSWORDHASH, NAME, BIRTHDAY) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, parts[1]);
            ps.setString(2, parts[2]);
            ps.setString(3, parts[3]);
            ps.setString(4, parts[4]);
            ps.setDate(5, java.sql.Date.valueOf(parts[5]));
            
            if (ps.executeUpdate() > 0) return "SIGNUP_SUCCESS";
        } catch (SQLException e) {
            if (e.getSQLState().equals("23505")) return "SIGNUP_ERROR|Username or Email exists";
        }
        return "SIGNUP_FAILED";
    }

    private String handleLogin(String[] parts) {
        String sql = "SELECT * FROM USERS WHERE USERNAME = ? AND PASSWORDHASH = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, parts[1]);
            ps.setString(2, parts[2]);
            ResultSet rs = ps.executeQuery();
            
            if (rs.next()) {
                User user = new User(
                    rs.getInt("ID"), rs.getString("USERNAME"), rs.getString("EMAIL"),
                    rs.getString("PASSWORDHASH"), rs.getString("NAME"), 
                    rs.getString("BIRTHDAY"), rs.getString("AVATARPATH")
                );
                return "LOGIN_SUCCESS|" + user.getId() + "|" + user.getName();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return "LOGIN_ERROR|Invalid credentials";
    }

    private String handleSendRequest(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int receiverId = Integer.parseInt(parts[2]);
        if (senderId == receiverId) return "REQUEST_ERROR|You cannot add yourself";

        String sql = "INSERT INTO FRIEND_REQUESTS (SENDER_ID, RECEIVER_ID, STATUS) VALUES (?, ?, 'PENDING')";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, senderId);
            ps.setInt(2, receiverId);
            if (ps.executeUpdate() > 0) return "REQUEST_SUCCESS";
        } catch (SQLException e) {
            return "REQUEST_ERROR|Request already sent";
        }
        return "REQUEST_FAILED";
    }

    private String handleAcceptRequest(String[] parts) {
        int requestId = Integer.parseInt(parts[1]);
        try {
            con.setAutoCommit(false); 
            
            int senderId = 0, receiverId = 0;
            String selectSql = "SELECT SENDER_ID, RECEIVER_ID FROM FRIEND_REQUESTS WHERE ID = ? AND STATUS = 'PENDING'";
            try (PreparedStatement ps1 = con.prepareStatement(selectSql)) {
                ps1.setInt(1, requestId);
                ResultSet rs = ps1.executeQuery();
                if (rs.next()) {
                    senderId = rs.getInt("SENDER_ID");
                    receiverId = rs.getInt("RECEIVER_ID");
                } else {
                    return "ACCEPT_ERROR|Request not found";
                }
            }

            String updateSql = "UPDATE FRIEND_REQUESTS SET STATUS = 'ACCEPTED' WHERE ID = ?";
            try (PreparedStatement ps2 = con.prepareStatement(updateSql)) {
                ps2.setInt(1, requestId);
                ps2.executeUpdate();
            }

            int userA = Math.min(senderId, receiverId);
            int userB = Math.max(senderId, receiverId);
            
            String insertSql = "INSERT INTO FRIENDSHIPS (USER_A_ID, USER_B_ID) VALUES (?, ?)";
            try (PreparedStatement ps3 = con.prepareStatement(insertSql)) {
                ps3.setInt(1, userA);
                ps3.setInt(2, userB);
                ps3.executeUpdate();
            }

            con.commit(); 
            return "ACCEPT_SUCCESS";
            
        } catch (SQLException e) {
            try { con.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            return "ACCEPT_FAILED";
        } finally {
            try { con.setAutoCommit(true); } catch (SQLException ex) { ex.printStackTrace(); }
        }
    }

    private String handleGetWishList(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        List<WishItem> list = new ArrayList<>();
        
        String sql = "SELECT I.ID, I.NAME, I.PRICE, W.TARGETAMOUNT, W.COLLECTEDAMOUNT, W.ISCOMPLETED " +
                     "FROM WISH_LISTS L " +
                     "JOIN WISH_LIST_ITEMS W ON L.ID = W.WISHLIST_ID " +
                     "JOIN ITEMS I ON W.ITEM_ID = I.ID " +
                     "WHERE L.OWNER_ID = ?";
                     
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                list.add(new WishItem(
                    rs.getInt("ID"), rs.getString("NAME"), rs.getDouble("PRICE"),
                    rs.getDouble("TARGETAMOUNT"), rs.getDouble("COLLECTEDAMOUNT"), rs.getBoolean("ISCOMPLETED")
                ));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        StringBuilder sb = new StringBuilder("WISH_LIST_SUCCESS|");
        for (WishItem item : list) {
            sb.append(item.getId()).append(",")
              .append(item.getName()).append(",")
              .append(item.getPrice()).append(",")
              .append(item.getCollectedAmount()).append(",")
              .append(item.isCompleted()).append(";");
        }
        return sb.toString();
    }

    private String handleContribute(String[] parts) {
        int wishItemId = Integer.parseInt(parts[1]);
        int contributorId = Integer.parseInt(parts[2]);
        double amount = Double.parseDouble(parts[3]);

        try {
            con.setAutoCommit(false); 

            String insertSql = "INSERT INTO CONTRIBUTIONS (WISHITEM_ID, CONTRIBUTOR_ID, AMOUNT) VALUES (?, ?, ?)";
            try (PreparedStatement ps1 = con.prepareStatement(insertSql)) {
                ps1.setInt(1, wishItemId);
                ps1.setInt(2, contributorId);
                ps1.setDouble(3, amount);
                ps1.executeUpdate();
            }

            String updateSql = "UPDATE WISH_LIST_ITEMS SET COLLECTEDAMOUNT = COLLECTEDAMOUNT + ? WHERE ID = ?";
            try (PreparedStatement ps2 = con.prepareStatement(updateSql)) {
                ps2.setDouble(1, amount);
                ps2.setInt(2, wishItemId);
                ps2.executeUpdate();
            }

            String checkSql = "SELECT TARGETAMOUNT, COLLECTEDAMOUNT FROM WISH_LIST_ITEMS WHERE ID = ?";
            try (PreparedStatement ps3 = con.prepareStatement(checkSql)) {
                ps3.setInt(1, wishItemId);
                ResultSet rs = ps3.executeQuery();
                if (rs.next() && rs.getDouble("COLLECTEDAMOUNT") >= rs.getDouble("TARGETAMOUNT")) {
                    String completeSql = "UPDATE WISH_LIST_ITEMS SET ISCOMPLETED = TRUE WHERE ID = ?";
                    try (PreparedStatement ps4 = con.prepareStatement(completeSql)) {
                        ps4.setInt(1, wishItemId);
                        ps4.executeUpdate();
                    }
                }
            }

            con.commit(); 
            return "CONTRIBUTE_SUCCESS";

        } catch (SQLException e) {
            try { con.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            return "CONTRIBUTE_ERROR|Transaction failed";
        } finally {
            try { con.setAutoCommit(true); } catch (SQLException ex) { ex.printStackTrace(); }
        }
    }
}