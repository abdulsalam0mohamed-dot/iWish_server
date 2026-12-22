package com.mycompany.iwish_server;

import com.mycompany.iwish_server.models.*;
import java.io.IOException;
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
    private WishListHandler wishListHandler;
    private ContributionHandler contributionHandler;
    private FriendService friendService;
    private ChatHandler chatHandler;

    public static ConcurrentHashMap<Integer, ClientHandler> activeClients = new ConcurrentHashMap<>();
    public static ConcurrentHashMap<Integer, List<Integer>> activeGroups = new ConcurrentHashMap<>();
    private static int nextGroupId = 1;

    public static HomePageController controller;

    private volatile boolean running = false;
    private ServerSocket serverSocket;

    public Server() {
        try {
            DriverManager.registerDriver(new ClientDriver());
            con = DriverManager.getConnection(DB_URL, USER, PASS);
            System.out.println("Database Connected Successfully!");
            wishListHandler = new WishListHandler(con);
            contributionHandler = new ContributionHandler(con);
            chatHandler = new ChatHandler(con);
        } catch (SQLException ex) {
            Logger.getLogger(Server.class.getName()).log(Level.SEVERE, null, ex);
        }

        friendService = new FriendService(con, controller, activeClients);
    }

    public void startServer() {
        if (running) return;

        try {
            serverSocket = new ServerSocket(PORT);
            running = true;
            System.out.println("Server started on port " + PORT);

            if (controller != null) {
                controller.addLog("Server started on port " + PORT);
            }

            while (running) {
                Socket clientSocket = serverSocket.accept();
                if (controller != null) {
                    controller.addLog("New connection from: " + clientSocket.getInetAddress().getHostAddress());
                }

                ClientHandler clientHandler = new ClientHandler(clientSocket, this);
                clientHandler.setDaemon(true);
                clientHandler.start();
            }
        } catch (IOException e) {
            if (running) {
                System.out.println("Server error: " + e.getMessage());
                e.printStackTrace();
            }
        } finally {
            running = false;
            try {
                if (serverSocket != null && !serverSocket.isClosed()) {
                    serverSocket.close();
                }
            } catch (IOException ex) {
                ex.printStackTrace();
            }
        }
    }

    public void stopServer() {
        if (!running && serverSocket == null) return;

        running = false;

        new Thread(() -> {
            try {
                if (serverSocket != null && !serverSocket.isClosed()) {
                    serverSocket.close();
                }
            } catch (IOException e) {
                e.printStackTrace();
            }

            for (ClientHandler handler : activeClients.values()) {
                handler.closeConnection();
            }
            activeClients.clear();
            activeGroups.clear();

            if (controller != null) {
                controller.addLog("Server stopped. All clients disconnected.");
            }
        }, "ServerStopThread").start();
    }

    public boolean isRunning() {
        return running;
    }

    public String handleClientMessage(String message, ClientHandler handler) {
        if (message == null || message.trim().isEmpty()) {
            return "ERROR|Empty message";
        }

        String[] parts = message.split("\\|");
        String command = parts[0].toUpperCase();

        if (controller != null) {
            controller.addLog("Received command: " + command);
        }

        friendService.setController(controller);

        switch (command) {
            case "SIGNUP":
                return handleSignup(parts);
            case "LOGIN":
                return handleLogin(parts);
            case "LOGOUT":
                return handleLogout(parts, handler);
            case "GET_USER_DATA":
                return handleGetUserData(parts);

            case "ADD_WISH_ITEM":
                return wishListHandler.addItem(parts);
            case "ADD_NEW_ITEM":
                return wishListHandler.addNewItem(parts);
            case "EDIT_WISH_ITEM":
                return wishListHandler.editItem(parts);
            case "REMOVE_WISH_ITEM":
                return wishListHandler.removeItem(parts);
            case "GET_WISH_LIST":
            case "GET_USER_WISHLIST":
                return wishListHandler.getWishlist(parts);
            case "CONTRIBUTE": {
                String r = contributionHandler.contribute(parts);
                if (r.equals("CONTRIBUTE_SUCCESS|FUNDED")) {
                    triggerGiftCompletionNotifications(Integer.parseInt(parts[1]));
                }
                return r;
            }

            case "SEND_REQUEST":
                return friendService.handleSendRequest(parts);
            case "ACCEPT_REQUEST":
                return friendService.handleAcceptRequest(parts);
            case "GET_FRIENDS":
                return friendService.handleGetFriends(parts);
            case "GET_REQUESTS":
                return friendService.handleGetRequests(parts);
            case "SEARCH_USERS":
                return friendService.handleSearchUsers(parts);
            case "DECLINE_REQUEST":
                return friendService.handleDeclineRequest(parts);
            case "CANCEL_REQUEST":
                return friendService.handleCancelRequest(parts);
            case "GET_SENT_REQUESTS":
                return friendService.handleGetSentRequests(parts);
            case "REMOVE_FRIEND":
                return friendService.handleRemoveFriend(parts);

            case "SEND_CHAT":
                return chatHandler.sendChat(message.split("\\|", 4));
            case "CREATE_GROUP":
                return handleCreateGroup(parts);
            case "SEND_GROUP_CHAT":
                return chatHandler.sendGroupChat(message.split("\\|", 4));
            case "CREATE_GIFT_GROUP":
                return chatHandler.createGiftGroup(parts);
            case "GET_MY_GROUPS":
                return chatHandler.getMyGroups(parts);
            case "GET_NOTIFICATIONS":
                return chatHandler.getNotifications(parts);
            case "MARK_NOTIFICATIONS_READ":
                return chatHandler.markNotificationsRead(parts);
            default:
                return "ERROR|Unknown command";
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
                return "USER_DATA_SUCCESS|"
                        + rs.getInt("ID") + "|"
                        + rs.getString("USERNAME") + "|"
                        + rs.getString("EMAIL") + "|"
                        + rs.getString("NAME") + "|"
                        + rs.getString("BIRTHDAY") + "|"
                        + rs.getString("AVATARPATH");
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

        if (controller != null) {
            controller.addLog("Group created with ID: " + groupId);
        }
        return "GROUP_CREATED|" + groupId;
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
                if (controller != null) {
                    controller.addLog("New user registered: " + parts[1]);
                }
                return "SIGNUP_SUCCESS";
            }
        } catch (SQLException e) {
            if (e.getSQLState().equals("23505")) {
                return "SIGNUP_ERROR|Username or Email exists";
            }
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
                if (controller != null) {
                    controller.addLog("User logged in: " + user.getName());
                }
                return "LOGIN_SUCCESS|" + user.getId() + "|" + user.getName();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return "LOGIN_FAILED|Invalid credentials";
    }

    private void triggerGiftCompletionNotifications(int wishItemId) {
        try {
            String infoSql = "SELECT I.NAME AS ITEM_NAME, I.PRICE, U.ID AS OWNER_ID, U.NAME AS OWNER_NAME "
                    + "FROM WISH_LIST_ITEMS W "
                    + "JOIN WISH_LISTS WL ON W.WISHLIST_ID = WL.ID "
                    + "JOIN USERS U ON WL.OWNER_ID = U.ID "
                    + "JOIN ITEMS I ON W.ITEM_ID = I.ID "
                    + "WHERE W.ID = ?";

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

            if (ownerId == -1) {
                return;
            }

            String contributorsSql = "SELECT DISTINCT U.ID, U.NAME FROM CONTRIBUTIONS C "
                    + "JOIN USERS U ON C.CONTRIBUTOR_ID = U.ID "
                    + "WHERE C.WISHITEM_ID = ?";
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

            String ownerMessage = "GIFT_RECEIVED|" + itemName + "|" + formattedContributors + "|"
                    + itemPrice + "|" + totalContributors + "|video_path_here.mp4";

            chatHandler.saveNotification(ownerId, ownerMessage);
            ClientHandler ownerHandler = activeClients.get(ownerId);
            if (ownerHandler != null) {
                ownerHandler.sendMessage(ownerMessage);
            }

            for (int contributorId : contributorIds) {
                String contributorMessage = "GIFT_BOUGHT|You have successfully bought " + itemName
                        + " for your friend " + ownerName + "!";
                chatHandler.saveNotification(contributorId, contributorMessage);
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
}