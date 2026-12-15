package com.mycompany.iwish_server;

import com.mycompany.iwish_server.models.*;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.apache.derby.jdbc.ClientDriver;

public class Server {
    
    private static final String DB_URL = "jdbc:derby://localhost:1527/iWish";
    private static final String USER = "root";
    private static final String PASS = "root";
    private static final int PORT = 5000;
    
    private Connection con;
    public static ConcurrentHashMap<Integer, ClientHandler> activeClients = new ConcurrentHashMap<>();
    public static ConcurrentHashMap<Integer, List<Integer>> activeGroups = new ConcurrentHashMap<>();
    private static int nextGroupId = 1;
    
    public static HomePageController controller;

    public Server() {
        try {
            DriverManager.registerDriver(new ClientDriver());
            con = DriverManager.getConnection(DB_URL, USER, PASS);
            System.out.println("Database Connected Successfully!");
        } catch (SQLException ex) {
            Logger.getLogger(Server.class.getName()).log(Level.SEVERE, null, ex);
        }
    }

    public void startServer() {
        try (ServerSocket serverSocket = new ServerSocket(PORT, 50, InetAddress.getByName("192.168.1.22"))) {
            System.out.println("Server started on port " + PORT);

            while (true) {
                Socket clientSocket = serverSocket.accept();
                if (controller != null) {
                    controller.addLog("New connection from: " + clientSocket.getInetAddress().getHostAddress());
                }
                
                ClientHandler clientHandler = new ClientHandler(clientSocket, this);
                clientHandler.start();
            }
        } catch (IOException e) {
            System.out.println("Server error: " + e.getMessage());
            e.printStackTrace();
        }
    }

    public String handleClientMessage(String message, ClientHandler handler) {
        if (message == null || message.trim().isEmpty()) return "ERROR|Empty message";
        
        String[] parts = message.split("\\|");
        String command = parts[0].toUpperCase();
        
        if (controller != null) {
            controller.addLog("Received command: " + command);
        }

        switch (command) {
            case "SIGNUP": return handleSignup(parts);
            case "LOGIN": return handleLogin(parts);
            case "LOGOUT": return handleLogout(parts, handler);
            case "GET_USER_DATA": return handleGetUserData(parts);
            case "ADD_WISH_ITEM": return handleAddWishItem(parts);
            case "REMOVE_WISH_ITEM": return handleRemoveWishItem(parts);
            case "SEND_REQUEST": return handleSendRequest(parts);
            case "ACCEPT_REQUEST": return handleAcceptRequest(parts);
            case "GET_WISH_LIST": return handleGetUserWishlist(parts);
            case "GET_USER_WISHLIST": return handleGetUserWishlist(parts);
            case "CONTRIBUTE": return handleContribute(parts);
            case "GET_FRIENDS": return handleGetFriends(parts);
            case "GET_REQUESTS": return handleGetRequests(parts);
            case "SEND_CHAT": return handleSendChat(parts);
            case "CREATE_GROUP": return handleCreateGroup(parts);
            case "SEND_GROUP_CHAT": return handleSendGroupChat(parts);
            case "CREATE_GIFT_GROUP": return handleCreateGiftGroup(parts);
            case "GET_MY_GROUPS": return handleGetMyGroups(parts);
            default: return "ERROR|Unknown command";
        }
    }

    private String handleLogout(String[] parts, ClientHandler handler) {
        try {
            int userId = Integer.parseInt(parts[1]);
            if (activeClients.containsKey(userId)) {
                activeClients.remove(userId);
                if (controller != null) {
                    controller.addLog("User " + userId + " logged out.");
                }
                return "LOGOUT_SUCCESS";
            } else {
                return "LOGOUT_FAILED|User not found in active clients";
            }
        } catch (Exception e) {
            e.printStackTrace();
            return "LOGOUT_FAILED|Error processing logout";
        }
    }

    private String handleGetUserData(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        String sql = "SELECT ID, USERNAME, EMAIL, NAME, BIRTHDAY, AVATARPATH FROM USERS WHERE ID = ?";
        
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            
            if (rs.next()) {
                return "USER_DATA_SUCCESS|" +
                       rs.getInt("ID") + "|" +
                       rs.getString("USERNAME") + "|" +
                       rs.getString("EMAIL") + "|" +
                       rs.getString("NAME") + "|" +
                       rs.getString("BIRTHDAY") + "|" +
                       rs.getString("AVATARPATH");
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return "USER_DATA_ERROR|Database error";
        }
        return "USER_DATA_ERROR|User not found";
    }

    private String handleCreateGroup(String[] parts) {
        int creatorId = Integer.parseInt(parts[1]);
        String[] userIdsStr = parts[2].split(",");
        
        List<Integer> members = new ArrayList<>();
        members.add(creatorId);
        for (String id : userIdsStr) {
            members.add(Integer.parseInt(id));
        }

        int groupId = nextGroupId++;
        activeGroups.put(groupId, members);
        
        if (controller != null) controller.addLog("Group created with ID: " + groupId);
        return "GROUP_CREATED|" + groupId;
    }

    private String handleSendGroupChat(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int groupId = Integer.parseInt(parts[2]);
        String message = parts[3];

        List<Integer> members = activeGroups.get(groupId);
        if (members == null) return "ERROR|Group not found";
        if (!members.contains(senderId)) return "ERROR|You are not in this group";

        String chatMessage = "NEW_GROUP_CHAT|" + groupId + "|" + senderId + "|" + message;
        
        for (int memberId : members) {
            if (memberId != senderId) {
                ClientHandler memberHandler = activeClients.get(memberId);
                if (memberHandler != null) {
                    memberHandler.sendMessage(chatMessage);
                }
            }
        }
        return "GROUP_CHAT_SENT_SUCCESS";
    }

    private String handleAddWishItem(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        int itemId = Integer.parseInt(parts[2]);
        double targetAmount = Double.parseDouble(parts[3]);

        try {
            int wishListId = -1;
            String checkListSql = "SELECT ID FROM WISH_LISTS WHERE OWNER_ID = ?";
            try (PreparedStatement ps = con.prepareStatement(checkListSql)) {
                ps.setInt(1, userId);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    wishListId = rs.getInt("ID");
                }
            }

            if (wishListId == -1) {
                String createListSql = "INSERT INTO WISH_LISTS (OWNER_ID, TITLE) VALUES (?, 'My Wish List')";
                try (PreparedStatement ps = con.prepareStatement(createListSql, Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, userId);
                    ps.executeUpdate();
                    ResultSet keys = ps.getGeneratedKeys();
                    if (keys.next()) {
                        wishListId = keys.getInt(1);
                    }
                }
            }

            String insertItemSql = "INSERT INTO WISH_LIST_ITEMS (WISHLIST_ID, ITEM_ID, TARGETAMOUNT, COLLECTEDAMOUNT, ISCOMPLETED) VALUES (?, ?, ?, 0, FALSE)";
            try (PreparedStatement ps2 = con.prepareStatement(insertItemSql)) {
                ps2.setInt(1, wishListId);
                ps2.setInt(2, itemId);
                ps2.setDouble(3, targetAmount);
                
                if (ps2.executeUpdate() > 0) {
                    if (controller != null) controller.addLog("User " + userId + " added item " + itemId + " to wishlist.");
                    return "ADD_WISH_ITEM_SUCCESS";
                }
            }

        } catch (SQLException e) {
            if (e.getSQLState().equals("23505")) {
                return "ADD_WISH_ITEM_ERROR|Item is already on your wish list";
            }
            e.printStackTrace();
        }
        return "ADD_WISH_ITEM_FAILED";
    }

    private String handleRemoveWishItem(String[] parts) {
        int wishItemId = Integer.parseInt(parts[1]);
        int userId = Integer.parseInt(parts[2]);

        try {
            con.setAutoCommit(false);

            String verifySql = "SELECT W.ID FROM WISH_LIST_ITEMS W " +
                               "JOIN WISH_LISTS L ON W.WISHLIST_ID = L.ID " +
                               "WHERE W.ID = ? AND L.OWNER_ID = ?";
                               
            try (PreparedStatement ps1 = con.prepareStatement(verifySql)) {
                ps1.setInt(1, wishItemId);
                ps1.setInt(2, userId);
                ResultSet rs = ps1.executeQuery();
                if (!rs.next()) {
                    return "REMOVE_WISH_ITEM_ERROR|Unauthorized or item not found";
                }
            }

            String deleteContributionsSql = "DELETE FROM CONTRIBUTIONS WHERE WISHITEM_ID = ?";
            try (PreparedStatement ps2 = con.prepareStatement(deleteContributionsSql)) {
                ps2.setInt(1, wishItemId);
                ps2.executeUpdate();
            }

            String deleteItemSql = "DELETE FROM WISH_LIST_ITEMS WHERE ID = ?";
            try (PreparedStatement ps3 = con.prepareStatement(deleteItemSql)) {
                ps3.setInt(1, wishItemId);
                int rows = ps3.executeUpdate();
                if (rows > 0) {
                    con.commit();
                    if (controller != null) controller.addLog("User " + userId + " removed wish item " + wishItemId);
                    return "REMOVE_WISH_ITEM_SUCCESS";
                }
            }

        } catch (SQLException e) {
            try { con.rollback(); } catch (SQLException ex) { ex.printStackTrace(); }
            e.printStackTrace();
        } finally {
            try { con.setAutoCommit(true); } catch (SQLException ex) { ex.printStackTrace(); }
        }

        return "REMOVE_WISH_ITEM_FAILED";
    }
    
    private String handleSendChat(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int receiverId = Integer.parseInt(parts[2]);
        String message = parts[3];

        String chatMessage = "NEW_CHAT|" + senderId + "|" + message;
        ClientHandler receiverHandler = activeClients.get(receiverId);
        
        if (receiverHandler != null) {
            receiverHandler.sendMessage(chatMessage);
        }
        return "CHAT_SENT_SUCCESS";
    }

    private String handleSignup(String[] parts) {
        String sql = "INSERT INTO USERS (USERNAME, EMAIL, PASSWORDHASH, NAME, BIRTHDAY) VALUES (?, ?, ?, ?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, parts[1]);
            ps.setString(2, parts[2]);
            ps.setString(3, parts[3]);
            ps.setString(4, parts[4]);
            ps.setDate(5, java.sql.Date.valueOf(parts[5]));
            
            if (ps.executeUpdate() > 0) {
                if (controller != null) controller.addLog("New user registered: " + parts[1]);
                return "SIGNUP_SUCCESS";
            }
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
                if (controller != null) controller.addLog("User logged in: " + user.getName());
                return "LOGIN_SUCCESS|" + user.getId() + "|" + user.getName();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return "LOGIN_FAILED|Invalid credentials";
    }

    private String handleSendRequest(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int receiverId = Integer.parseInt(parts[2]);
        if (senderId == receiverId) return "REQUEST_ERROR|You cannot add yourself";

        String sql = "INSERT INTO FRIEND_REQUESTS (SENDER_ID, RECEIVER_ID, STATUS) VALUES (?, ?, 'PENDING')";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, senderId);
            ps.setInt(2, receiverId);
            
            if (ps.executeUpdate() > 0) {
                if (controller != null) controller.addLog("Friend request sent from " + senderId + " to " + receiverId);
                
                String senderName = getSenderName(senderId);
                String notification = "FRIEND_REQUEST_NOTIFICATION|" + senderName + " wants to be your friend!";
                
                ClientHandler receiverHandler = activeClients.get(receiverId);
                if (receiverHandler != null) {
                    receiverHandler.sendMessage(notification);
                }
                
                return "REQUEST_SUCCESS";
            }
        } catch (SQLException e) {
            return "REQUEST_ERROR|Request already sent";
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
            try { con.setAutoCommit(true); } catch (SQLException ex) { ex.printStackTrace(); }
        }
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
            boolean isFunded = false;
            try (PreparedStatement ps3 = con.prepareStatement(checkSql)) {
                ps3.setInt(1, wishItemId);
                ResultSet rs = ps3.executeQuery();
                
                if (rs.next() && rs.getDouble("COLLECTEDAMOUNT") >= rs.getDouble("TARGETAMOUNT")) {
                    isFunded = true;
                    String completeSql = "UPDATE WISH_LIST_ITEMS SET ISCOMPLETED = TRUE WHERE ID = ?";
                    try (PreparedStatement ps4 = con.prepareStatement(completeSql)) {
                        ps4.setInt(1, wishItemId);
                        ps4.executeUpdate();
                    }
                }
            }

            if (isFunded) {
                triggerGiftCompletionNotifications(wishItemId);
            }

            con.commit(); 
            if (controller != null) {
                controller.addLog("User " + contributorId + " contributed " + amount + " EGP to item " + wishItemId);
            }
            return "CONTRIBUTE_SUCCESS";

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

    private void triggerGiftCompletionNotifications(int wishItemId) {
        try {
            String infoSql = "SELECT I.NAME AS ITEM_NAME, I.PRICE, U.ID AS OWNER_ID, U.NAME AS OWNER_NAME " +
                             "FROM WISH_LIST_ITEMS W " +
                             "JOIN WISH_LISTS WL ON W.WISHLIST_ID = WL.ID " +
                             "JOIN USERS U ON WL.OWNER_ID = U.ID " +
                             "JOIN ITEMS I ON W.ITEM_ID = I.ID " +
                             "WHERE W.ID = ?";
                             
            String itemName = "";
            double itemPrice = 0.0;
            int ownerId = -1;
            String ownerName = "";
            
            try (PreparedStatement ps = con.prepareStatement(infoSql)) {
                ps.setInt(1, wishItemId);
                ResultSet rs = ps.executeQuery();
                if (rs.next()) {
                    itemName = rs.getString("ITEM_NAME");
                    itemPrice = rs.getDouble("PRICE");
                    ownerId = rs.getInt("OWNER_ID");
                    ownerName = rs.getString("OWNER_NAME");
                }
            }
            
            if (ownerId == -1) return;

            String contributorsSql = "SELECT DISTINCT U.ID, U.NAME FROM CONTRIBUTIONS C " +
                                     "JOIN USERS U ON C.CONTRIBUTOR_ID = U.ID " +
                                     "WHERE C.WISHITEM_ID = ?";
            List<Integer> contributorIds = new ArrayList<>();
            List<String> contributorNamesList = new ArrayList<>();

            try (PreparedStatement ps = con.prepareStatement(contributorsSql)) {
                ps.setInt(1, wishItemId);
                ResultSet rs = ps.executeQuery();
                while (rs.next()) {
                    contributorIds.add(rs.getInt("ID"));
                    contributorNamesList.add(rs.getString("NAME").toUpperCase());
                }
            }

            String formattedContributors = String.join(" - ", contributorNamesList);
            int totalContributors = contributorNamesList.size();

            String ownerMessage = "GIFT_RECEIVED|" + itemName + "|" + formattedContributors + "|" + itemPrice + "|" + totalContributors + "|video_path_here.mp4";
            
            ClientHandler ownerHandler = activeClients.get(ownerId);
            if (ownerHandler != null) {
                ownerHandler.sendMessage(ownerMessage);
            }

            for (int contributorId : contributorIds) {
                String contributorMessage = "GIFT_BOUGHT|You have successfully bought " + itemName + " for your friend " + ownerName + "!";
                ClientHandler contributorHandler = activeClients.get(contributorId);
                if (contributorHandler != null) {
                    contributorHandler.sendMessage(contributorMessage);
                }
            }
            
            if (controller != null) {
                controller.addLog("ALERT: Item " + itemName + " funded! Notifications sent.");
            }

        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    private String handleGetFriends(String[] parts) {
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

    private String handleGetRequests(String[] parts) {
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

    private String handleGetUserWishlist(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        StringBuilder result = new StringBuilder("USER_WISHLIST_SUCCESS|");

        String sql = "SELECT I.ID AS ITEM_ID, I.NAME AS ITEM_NAME, I.PRICE, " +
                     "W.ID AS WISH_ITEM_ID, W.TARGETAMOUNT, W.COLLECTEDAMOUNT, W.ISCOMPLETED " +
                     "FROM WISH_LISTS L " +
                     "JOIN WISH_LIST_ITEMS W ON L.ID = W.WISHLIST_ID " +
                     "JOIN ITEMS I ON W.ITEM_ID = I.ID " +
                     "WHERE L.OWNER_ID = ?";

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

    // ------------------------------------------------------------------
    // Secret gift groups (group chat per gift, the gift owner can't enter)
    // ------------------------------------------------------------------

    /** Extra info about a gift group. Its members are also kept in activeGroups for SEND_GROUP_CHAT. */
    private static class GiftGroup {
        int id, ownerId, creatorId;
        String ownerName, giftName, groupName;
        List<Integer> members = new ArrayList<>();
        List<String> memberNames = new ArrayList<>();

        /** id~ownerId~ownerName~giftName~groupName~creatorId~memberId:name,memberId:name */
        String encode() {
            StringBuilder m = new StringBuilder();
            for (int i = 0; i < members.size(); i++) {
                if (i > 0) m.append(",");
                m.append(members.get(i)).append(":").append(memberNames.get(i));
            }
            return id + "~" + ownerId + "~" + ownerName + "~" + giftName + "~" + groupName + "~" + creatorId + "~" + m;
        }
    }

    public static ConcurrentHashMap<Integer, GiftGroup> giftGroups = new ConcurrentHashMap<>();

    private static synchronized int newGroupId() {
        return nextGroupId++;
    }

    /** Names go inside lists, so remove the list separators from them. */
    private static String safeName(String s) {
        return s == null ? "" : s.replace(";", ",").replace("~", "-").replace(":", " ").replace(",", " ");
    }

    /** CREATE_GIFT_GROUP|creatorId|ownerId|giftName|groupName|id1,id2,... */
    private String handleCreateGiftGroup(String[] parts) {
        if (parts.length < 6) return "GROUP_ERROR|Choose at least one friend";
        try {
            int creatorId = Integer.parseInt(parts[1]);
            int ownerId = Integer.parseInt(parts[2]);
            String giftName = parts[3];
            String groupName = parts[4];

            if (creatorId == ownerId) return "GROUP_ERROR|You can't make a secret group for your own gift";

            GiftGroup g = new GiftGroup();
            g.ownerId = ownerId;
            g.creatorId = creatorId;
            g.ownerName = safeName(getSenderName(ownerId));
            g.giftName = safeName(giftName);
            g.groupName = safeName(groupName);
            g.members.add(creatorId);
            for (String id : parts[5].split(",")) {
                if (id.trim().isEmpty()) continue;
                int memberId = Integer.parseInt(id.trim());
                if (memberId == ownerId) return "GROUP_ERROR|The gift owner can't join this group";
                if (!g.members.contains(memberId)) g.members.add(memberId);
            }
            if (g.members.size() < 2) return "GROUP_ERROR|Choose at least one friend";
            for (int memberId : g.members) {
                g.memberNames.add(safeName(getSenderName(memberId)));
            }

            g.id = newGroupId();
            giftGroups.put(g.id, g);
            activeGroups.put(g.id, g.members);

            // tell the other members (who are online) that they were added
            String invite = "GROUP_INVITE|" + g.encode();
            for (int memberId : g.members) {
                if (memberId == creatorId) continue;
                ClientHandler h = activeClients.get(memberId);
                if (h != null) h.sendMessage(invite);
            }

            if (controller != null) controller.addLog("Gift group " + g.id + " created for " + g.ownerName + "'s " + g.giftName);
            return "GROUP_CREATED|" + g.id;
        } catch (Exception e) {
            e.printStackTrace();
            return "GROUP_ERROR|Bad request";
        }
    }

    /** GET_MY_GROUPS|userId -> MY_GROUPS_SUCCESS|group;group;... (see GiftGroup.encode) */
    private String handleGetMyGroups(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        StringBuilder result = new StringBuilder("MY_GROUPS_SUCCESS|");
        for (GiftGroup g : giftGroups.values()) {
            if (g.members.contains(userId)) {
                result.append(g.encode()).append(";");
            }
        }
        return result.toString();
    }
}