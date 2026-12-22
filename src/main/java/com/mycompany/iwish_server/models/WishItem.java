package com.mycompany.iwish_server.models;

public class WishItem {
    private int id;
    private String name;
    private double price;
    private double targetAmount;
    private double collectedAmount;
    private boolean isCompleted;

    public WishItem(int id, String name, double price, double targetAmount, double collectedAmount, boolean isCompleted) {
        this.id = id;
        this.name = name;
        this.price = price;
        this.targetAmount = targetAmount;
        this.collectedAmount = collectedAmount;
        this.isCompleted = isCompleted;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public double getPrice() { return price; }
    public double getTargetAmount() { return targetAmount; }
    public double getCollectedAmount() { return collectedAmount; }
    public boolean isCompleted() { return isCompleted; }
}