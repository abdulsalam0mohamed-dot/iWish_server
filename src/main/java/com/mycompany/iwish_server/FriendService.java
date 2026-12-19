package com.mycompany.iwish_server;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class FriendService {

    private Connection con;
    private HomePageController controller;
    private Map<Integer, ClientHandler> activeClients;

    public FriendService(
            Connection con,
            HomePageController controller,
            Map<Integer, ClientHandler> activeClients) {

        this.con = con;
        this.controller = controller;
        this.activeClients = activeClients;
    }

    // Update the UI controller reference if it becomes available later.
    public void setController(HomePageController controller) {
        this.controller = controller;
    }

    // Returns: id,name,email,status;  (status = PENDING if I already sent a request, otherwise NONE)
    public String handleSearchUsers(String[] parts) {
      
        int myId = Integer.parseInt(parts[1]);
        String raw = parts.length < 3 ? "" : parts[2].trim().toLowerCase();
        
        String text = "%" + raw + "%";

        String sql = "SELECT U.ID, U.NAME, U.EMAIL, "
                + "CASE WHEN FR.ID IS NULL THEN 'NONE' ELSE 'PENDING' END AS REQ_STATUS "
                + "FROM USERS U "
                + "LEFT JOIN FRIEND_REQUESTS FR "
                + "  ON FR.SENDER_ID = ? "
                + " AND FR.RECEIVER_ID = U.ID "
                + " AND UPPER(TRIM(FR.STATUS)) = 'PENDING' "
                + "WHERE U.ID <> ? "
                + "AND (LOWER(U.NAME) LIKE ? OR LOWER(U.EMAIL) LIKE ? OR LOWER(U.USERNAME) LIKE ?) "
                + "AND U.ID NOT IN (SELECT USER_A_ID FROM FRIENDSHIPS WHERE USER_B_ID = ?) "
                + "AND U.ID NOT IN (SELECT USER_B_ID FROM FRIENDSHIPS WHERE USER_A_ID = ?) "
                + "AND U.ID NOT IN (SELECT SENDER_ID FROM FRIEND_REQUESTS "
                + "                 WHERE RECEIVER_ID = ? AND UPPER(TRIM(STATUS)) = 'PENDING') "
                + "ORDER BY REQ_STATUS DESC "
                + "FETCH FIRST 8 ROWS ONLY";

        StringBuilder result = new StringBuilder("SEARCH_SUCCESS|");
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, myId);
            ps.setInt(2, myId);
            ps.setString(3, text);
            ps.setString(4, text);
            ps.setString(5, text);
            ps.setInt(6, myId);
            ps.setInt(7, myId);
            ps.setInt(8, myId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                result.append(rs.getInt("ID")).append(",")
                        .append(rs.getString("NAME")).append(",")
                        .append(rs.getString("EMAIL")).append(",")
                        .append(rs.getString("REQ_STATUS")).append(";");
            }
            System.out.println(result.toString());
            return result.toString();
        } catch (SQLException e) {
            e.printStackTrace();
            return "SEARCH_ERROR|Database error";
        }
    }

    // The sender takes back a request that is still pending
    public String handleCancelRequest(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int receiverId = Integer.parseInt(parts[2]);
        String sql = "DELETE FROM FRIEND_REQUESTS WHERE SENDER_ID = ? AND RECEIVER_ID = ? AND STATUS = 'PENDING'";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, senderId);
            ps.setInt(2, receiverId);
            if (ps.executeUpdate() > 0) {
                if (controller != null) {
                    controller.addLog("Friend request from " + senderId + " to " + receiverId + " cancelled.");
                }
                return "CANCEL_SUCCESS";
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return "CANCEL_FAILED";
    }

    public String handleDeclineRequest(String[] parts) {
        int requestId = Integer.parseInt(parts[1]);
        String sql = "DELETE FROM FRIEND_REQUESTS WHERE ID = ? AND STATUS = 'PENDING'";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, requestId);
            if (ps.executeUpdate() > 0) {
                if (controller != null) {
                    controller.addLog("Friend request " + requestId + " declined.");
                }
                return "DECLINE_SUCCESS";
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return "DECLINE_FAILED";
    }

    public String handleSendRequest(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int receiverId = Integer.parseInt(parts[2]);
        if (senderId == receiverId) {
            return "REQUEST_ERROR|You cannot add yourself";
        }

        String pair = "((SENDER_ID = ? AND RECEIVER_ID = ?) OR (SENDER_ID = ? AND RECEIVER_ID = ?))";

        try {
         
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT 1 FROM FRIENDSHIPS WHERE USER_A_ID = ? AND USER_B_ID = ?")) {
                ps.setInt(1, Math.min(senderId, receiverId));
                ps.setInt(2, Math.max(senderId, receiverId));
                if (ps.executeQuery().next()) {
                    return "REQUEST_ERROR|You are already friends";
                }
            }

           
            try (PreparedStatement ps = con.prepareStatement(
                    "SELECT SENDER_ID FROM FRIEND_REQUESTS WHERE UPPER(TRIM(STATUS)) = 'PENDING' AND " + pair)) {
                ps.setInt(1, senderId);
                ps.setInt(2, receiverId);
                ps.setInt(3, receiverId);
                ps.setInt(4, senderId);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    return rs.getInt("SENDER_ID") == senderId
                            ? "REQUEST_ERROR|Request already sent"
                            : "REQUEST_ERROR|This person already sent you a request";
                }
            }

         
            try (PreparedStatement ps = con.prepareStatement(
                    "DELETE FROM FRIEND_REQUESTS WHERE UPPER(TRIM(STATUS)) <> 'PENDING' AND " + pair)) {
                ps.setInt(1, senderId);
                ps.setInt(2, receiverId);
                ps.setInt(3, receiverId);
                ps.setInt(4, senderId);
                ps.executeUpdate();
            }

          
            try (PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO FRIEND_REQUESTS (SENDER_ID, RECEIVER_ID, STATUS) VALUES (?, ?, 'PENDING')")) {
                ps.setInt(1, senderId);
                ps.setInt(2, receiverId);

                if (ps.executeUpdate() > 0) {
                    if (controller != null) {
                        controller.addLog("Friend request sent from " + senderId + " to " + receiverId);
                    }

                    String senderName = getSenderName(senderId);
                    String notification = "FRIEND_REQUEST_NOTIFICATION|" + senderName + " wants to be your friend!";

                    ClientHandler receiverHandler = activeClients.get(receiverId);
                    if (receiverHandler != null) {
                        receiverHandler.sendMessage(notification);
                    }

                    return "REQUEST_SUCCESS";
                }
            }
        } catch (SQLException e) {
            System.out.println("SEND_REQUEST SQL error: " + e.getMessage());
            e.printStackTrace();
            return "REQUEST_ERROR|Database error";
        }
        return "REQUEST_FAILED";
    }

    private String getSenderName(int userId) {
        String name = "Someone";
        String sql = "SELECT NAME FROM USERS WHERE ID = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                name = rs.getString("NAME");
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return name;
    }

    public String handleAcceptRequest(String[] parts) {
        int requestId = Integer.parseInt(parts[1]);
        try {
            con.setAutoCommit(false);

            int senderId = 0, receiverId = 0;
            String selectSql = "SELECT SENDER_ID, RECEIVER_ID FROM FRIEND_REQUESTS WHERE ID = ? AND STATUS = 'PENDING'";
            try (PreparedStatement ps1 = con.prepareStatement(selectSql)) {
                ps1.setInt(1, requestId);
                ResultSet rs = ps1.executeQuery();
                System.out.println(rs.toString());
                if (rs.next()) {
                    senderId = rs.getInt("SENDER_ID");
                    receiverId = rs.getInt("RECEIVER_ID");
                } else {
                    con.rollback();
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
            if (controller != null) controller.addLog("Friend request " + requestId + " accepted.");

            String notification = "FRIEND_REQUEST_ACCEPTED|Your friend request was accepted!";
            ClientHandler senderHandler = activeClients.get(senderId);
            if (senderHandler != null) {
                senderHandler.sendMessage(notification);
            }

            return "ACCEPT_SUCCESS";

        } catch (SQLException e) {
            try { con.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            return "ACCEPT_FAILED";
        } finally {
            try {
                con.setAutoCommit(true);
            } catch (SQLException ex) {
                ex.printStackTrace();
            }
        }
    }

    public String handleGetFriends(String[] parts) {
        int myUserId = Integer.parseInt(parts[1]);
        StringBuilder result = new StringBuilder("FRIENDS_SUCCESS|");

        String sql = "SELECT U.ID AS FRIEND_ID, U.NAME AS FRIEND_NAME, U.BIRTHDAY AS FRIEND_BDAY, " +
                     "I.NAME AS ITEM_NAME, W.COLLECTEDAMOUNT, W.TARGETAMOUNT " +
                     "FROM FRIENDSHIPS F " +
                     "JOIN USERS U ON (U.ID = F.USER_A_ID OR U.ID = F.USER_B_ID) " +
                     "LEFT JOIN WISH_LISTS WL ON WL.OWNER_ID = U.ID " +
                     "LEFT JOIN WISH_LIST_ITEMS W ON W.WISHLIST_ID = WL.ID " +
                     "LEFT JOIN ITEMS I ON W.ITEM_ID = I.ID " +
                     "WHERE (F.USER_A_ID = ? OR F.USER_B_ID = ?) AND U.ID != ?";

        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, myUserId);
            ps.setInt(2, myUserId);
            ps.setInt(3, myUserId);

            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                result.append(rs.getInt("FRIEND_ID")).append(",")
                        .append(rs.getString("FRIEND_NAME")).append(",")
                        .append(rs.getString("FRIEND_BDAY")).append(",")
                        .append(rs.getString("ITEM_NAME") != null ? rs.getString("ITEM_NAME") : "NONE").append(",")
                        .append(rs.getDouble("COLLECTEDAMOUNT")).append(",")
                        .append(rs.getDouble("TARGETAMOUNT")).append(";");
            }
            return result.toString();

        } catch (SQLException e) {
            e.printStackTrace();
            return "FRIENDS_ERROR|Database error";
        }
    }

    public String handleGetRequests(String[] parts) {
        int myUserId = Integer.parseInt(parts[1]);
        StringBuilder result = new StringBuilder("REQUESTS_SUCCESS|");

        String sql = "SELECT FR.ID AS REQUEST_ID, U.ID AS SENDER_ID, U.NAME AS SENDER_NAME " +
                     "FROM FRIEND_REQUESTS FR " +
                     "JOIN USERS U ON FR.SENDER_ID = U.ID " +
                     "WHERE FR.RECEIVER_ID = ? AND FR.STATUS = 'PENDING'";

        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, myUserId);
            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                result.append(rs.getInt("REQUEST_ID")).append(",")
                        .append(rs.getInt("SENDER_ID")).append(",")
                        .append(rs.getString("SENDER_NAME")).append(";");
            }
            return result.toString();

        } catch (SQLException e) {
            e.printStackTrace();
            return "REQUESTS_ERROR|Database error";
        }
    }

    public String handleGetSentRequests(String[] parts) {
        int myUserId = Integer.parseInt(parts[1]);
        StringBuilder result = new StringBuilder("SENT_REQUESTS_SUCCESS|");

        String sql = "SELECT FR.ID AS REQUEST_ID, U.ID AS RECEIVER_ID, U.NAME AS RECEIVER_NAME " +
                     "FROM FRIEND_REQUESTS FR " +
                     "JOIN USERS U ON FR.RECEIVER_ID = U.ID " +
                     "WHERE FR.SENDER_ID = ? AND FR.STATUS = 'PENDING'";

        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, myUserId);
            ResultSet rs = ps.executeQuery();

            while (rs.next()) {
                result.append(rs.getInt("REQUEST_ID")).append(",")
                        .append(rs.getInt("RECEIVER_ID")).append(",")
                        .append(rs.getString("RECEIVER_NAME")).append(";");
            }
            return result.toString();

        } catch (SQLException e) {
            e.printStackTrace();
            return "SENT_REQUESTS_ERROR|Database error";
        }
    }

    public String handleRemoveFriend(String[] parts) {
        int myId = Integer.parseInt(parts[1]);
        int friendId = Integer.parseInt(parts[2]);

        int userA = Math.min(myId, friendId);
        int userB = Math.max(myId, friendId);

        String sql = "DELETE FROM FRIENDSHIPS WHERE USER_A_ID = ? AND USER_B_ID = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userA);
            ps.setInt(2, userB);

            if (ps.executeUpdate() > 0) {
                if (controller != null) {
                    controller.addLog("User " + myId + " removed friend " + friendId);
                }
                return "REMOVE_FRIEND_SUCCESS";
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return "REMOVE_FRIEND_FAILED";
    }

}