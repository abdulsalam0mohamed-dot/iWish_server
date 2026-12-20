package com.mycompany.iwish_server;

import java.sql.*;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.List;

// chats, secret gift groups and notifications
// gift groups and notifications are saved in the database, chat messages are only sent to people who are online
public class ChatHandler {

    private final Connection con;

    public ChatHandler(Connection con) {
        this.con = con;
    }

    // makes the chat tables the first time the server runs (skips them if they are already there)
    public void createTables() {
        String[] tables = {
            "CREATE TABLE GIFT_GROUPS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, "
                + "OWNER_ID INT NOT NULL, CREATOR_ID INT NOT NULL, GIFT_NAME VARCHAR(200), GROUP_NAME VARCHAR(200))",
            "CREATE TABLE GIFT_GROUP_MEMBERS (GROUP_ID INT NOT NULL, USER_ID INT NOT NULL, "
                + "PRIMARY KEY (GROUP_ID, USER_ID))",
            "CREATE TABLE NOTIFICATIONS (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, "
                + "USER_ID INT NOT NULL, LINE VARCHAR(1000) NOT NULL, IS_READ BOOLEAN DEFAULT FALSE, "
                + "CREATED_AT TIMESTAMP DEFAULT CURRENT_TIMESTAMP)"
        };
        for (String sql : tables) {
            try (Statement st = con.createStatement()) {
                st.executeUpdate(sql);
            } catch (SQLException e) {
                if (!"X0Y32".equals(e.getSQLState())) { // X0Y32 = table already exists
                    e.printStackTrace();
                }
            }
        }
    }

    // SEND_CHAT|senderId|receiverId|message
    public String sendChat(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int receiverId = Integer.parseInt(parts[2]);
        String message = parts[3];

        // only reaches the friend if they are online
        ClientHandler receiver = Server.activeClients.get(receiverId);
        if (receiver != null) {
            receiver.sendMessage("NEW_CHAT|" + senderId + "|" + message);
        }
        return "CHAT_SENT_SUCCESS";
    }

    // CREATE_GIFT_GROUP|creatorId|ownerId|giftName|groupName|memberId,memberId,...
    // the owner of the gift can never be in the group
    public String createGiftGroup(String[] parts) {
        if (parts.length < 6) {
            return "GROUP_ERROR|Choose at least one friend";
        }
        int creatorId = Integer.parseInt(parts[1]);
        int ownerId = Integer.parseInt(parts[2]);
        String giftName = parts[3];
        String groupName = parts[4];

        if (creatorId == ownerId) {
            return "GROUP_ERROR|You can't make a secret group for your own gift";
        }

        List<Integer> members = new ArrayList<>();
        members.add(creatorId);
        for (String id : parts[5].split(",")) {
            if (id.trim().isEmpty()) {
                continue;
            }
            int memberId = Integer.parseInt(id.trim());
            if (memberId == ownerId) {
                return "GROUP_ERROR|The gift owner can't join this group";
            }
            if (!members.contains(memberId)) {
                members.add(memberId);
            }
        }
        if (members.size() < 2) {
            return "GROUP_ERROR|Choose at least one friend";
        }

        int groupId = -1;
        String groupSql = "INSERT INTO GIFT_GROUPS (OWNER_ID, CREATOR_ID, GIFT_NAME, GROUP_NAME) VALUES (?, ?, ?, ?)";
        String memberSql = "INSERT INTO GIFT_GROUP_MEMBERS (GROUP_ID, USER_ID) VALUES (?, ?)";
        try (PreparedStatement ps = con.prepareStatement(groupSql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, ownerId);
            ps.setInt(2, creatorId);
            ps.setString(3, giftName);
            ps.setString(4, groupName);
            ps.executeUpdate();
            ResultSet keys = ps.getGeneratedKeys();
            if (keys.next()) {
                groupId = keys.getInt(1);
            }
            try (PreparedStatement ps2 = con.prepareStatement(memberSql)) {
                for (int memberId : members) {
                    ps2.setInt(1, groupId);
                    ps2.setInt(2, memberId);
                    ps2.executeUpdate();
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return "GROUP_ERROR|Could not create the group";
        }

        // tell the members who are online, the others see it in GET_MY_GROUPS when they log in
        String invite = "GROUP_INVITE|" + groupInfo(groupId);
        for (int memberId : members) {
            if (memberId != creatorId) {
                saveNotification(memberId, invite);
            }
            ClientHandler h = Server.activeClients.get(memberId);
            if (memberId != creatorId && h != null) {
                h.sendMessage(invite);
            }
        }

        if (Server.controller != null) {
            Server.controller.addLog("Gift group " + groupId + " created by user " + creatorId);
        }
        return "GROUP_CREATED|" + groupId;
    }

    // GET_MY_GROUPS|userId  ->  MY_GROUPS_SUCCESS|group;group;...
    public String getMyGroups(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        StringBuilder result = new StringBuilder("MY_GROUPS_SUCCESS|");

        String sql = "SELECT GROUP_ID FROM GIFT_GROUP_MEMBERS WHERE USER_ID = ? ORDER BY GROUP_ID";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            List<Integer> ids = new ArrayList<>();
            while (rs.next()) {
                ids.add(rs.getInt("GROUP_ID"));
            }
            for (int id : ids) {
                result.append(groupInfo(id)).append(";");
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return "MY_GROUPS_ERROR|Database error";
        }
        return result.toString();
    }

    // SEND_GROUP_CHAT|senderId|groupId|message
    public String sendGroupChat(String[] parts) {
        int senderId = Integer.parseInt(parts[1]);
        int groupId = Integer.parseInt(parts[2]);
        String message = parts[3];

        List<Integer> members = getMembers(groupId);
        if (members.isEmpty()) {
            // not a saved gift group, maybe an old group made with CREATE_GROUP
            List<Integer> old = Server.activeGroups.get(groupId);
            if (old == null) {
                return "ERROR|Group not found";
            }
            members = old;
        } else if (!members.contains(senderId)) {
            return "ERROR|You are not in this group";
        }

        for (int memberId : members) {
            ClientHandler h = Server.activeClients.get(memberId);
            if (memberId != senderId && h != null) {
                h.sendMessage("NEW_GROUP_CHAT|" + groupId + "|" + senderId + "|" + message);
            }
        }
        return "GROUP_CHAT_SENT_SUCCESS";
    }

    // ---------- notifications ----------

    // keeps a notification so the user still sees it if they were offline
    public void saveNotification(int userId, String line) {
        String sql = "INSERT INTO NOTIFICATIONS (USER_ID, LINE) VALUES (?, ?)";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.setString(2, line);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
        }
    }

    // GET_NOTIFICATIONS|userId  ->  NOTIFICATIONS|time~read~line;time~read~line;...  (oldest first)
    public String getNotifications(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        String sql = "SELECT LINE, IS_READ, CREATED_AT FROM NOTIFICATIONS WHERE USER_ID = ? ORDER BY ID";
        StringBuilder result = new StringBuilder("NOTIFICATIONS|");
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                result.append(formatTime(rs.getTimestamp("CREATED_AT"))).append("~")
                      .append(rs.getBoolean("IS_READ")).append("~")
                      .append(rs.getString("LINE").replace(";", ",")).append(";");   // the line is last, so it can have ~ in it
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return "NOTIFICATIONS_ERROR|Database error";
        }
        return result.toString();
    }

    // MARK_NOTIFICATIONS_READ|userId
    public String markNotificationsRead(String[] parts) {
        int userId = Integer.parseInt(parts[1]);
        String sql = "UPDATE NOTIFICATIONS SET IS_READ = TRUE WHERE USER_ID = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ps.executeUpdate();
        } catch (SQLException e) {
            e.printStackTrace();
            return "MARK_READ_ERROR|Database error";
        }
        return "MARK_READ_SUCCESS";
    }

    // ---------- helpers ----------

    private List<Integer> getMembers(int groupId) {
        List<Integer> members = new ArrayList<>();
        String sql = "SELECT USER_ID FROM GIFT_GROUP_MEMBERS WHERE GROUP_ID = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, groupId);
            ResultSet rs = ps.executeQuery();
            while (rs.next()) {
                members.add(rs.getInt("USER_ID"));
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return members;
    }

    // groupId~ownerId~ownerName~giftName~groupName~creatorId~memberId:name,memberId:name
    private String groupInfo(int groupId) {
        String sql = "SELECT OWNER_ID, CREATOR_ID, GIFT_NAME, GROUP_NAME FROM GIFT_GROUPS WHERE ID = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, groupId);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) {
                return "";
            }
            int ownerId = rs.getInt("OWNER_ID");
            int creatorId = rs.getInt("CREATOR_ID");
            String giftName = rs.getString("GIFT_NAME");
            String groupName = rs.getString("GROUP_NAME");

            String members = "";
            for (int memberId : getMembers(groupId)) {
                if (!members.isEmpty()) {
                    members += ",";
                }
                members += memberId + ":" + cleanName(getName(memberId));
            }
            return groupId + "~" + ownerId + "~" + cleanName(getName(ownerId)) + "~" + cleanName(giftName) + "~"
                    + cleanName(groupName) + "~" + creatorId + "~" + members;
        } catch (SQLException e) {
            e.printStackTrace();
            return "";
        }
    }

    private String getName(int userId) {
        String sql = "SELECT NAME FROM USERS WHERE ID = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, userId);
            ResultSet rs = ps.executeQuery();
            if (rs.next()) {
                return rs.getString("NAME");
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return "Someone";
    }

    // today: "3:05 PM", older: "12/05 3:05 PM"
    private String formatTime(Timestamp time) {
        if (time == null) {
            return "";
        }
        String day = new SimpleDateFormat("dd/MM").format(time);
        String today = new SimpleDateFormat("dd/MM").format(new java.util.Date());
        String clock = new SimpleDateFormat("h:mm a").format(time);
        return day.equals(today) ? clock : day + " " + clock;
    }

    // ; and ~ separate the messages in the history, so they can't be inside one
    private String clean(String text) {
        return text == null ? "" : text.replace(";", ",").replace("~", "-");
    }

    private String cleanName(String text) {
        return clean(text).replace(":", " ").replace(",", " ");
    }
}
