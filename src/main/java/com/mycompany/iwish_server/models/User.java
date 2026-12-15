package com.mycompany.iwish_server.models;

public class User {
    private int id;
    private String username;
    private String email;
    private String passwordHash;
    private String name;
    private String birthday;
    private String avatarPath;

    public User(int id, String username, String email, String passwordHash, String name, String birthday, String avatarPath) {
        this.id = id;
        this.username = username;
        this.email = email;
        this.passwordHash = passwordHash;
        this.name = name;
        this.birthday = birthday;
        this.avatarPath = avatarPath;
    }

    public int getId() { return id; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getName() { return name; }
    public String getBirthday() { return birthday; }
    public String getAvatarPath() { return avatarPath; }
}