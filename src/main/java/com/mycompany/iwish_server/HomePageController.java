package com.mycompany.iwish_server;

import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.*;

public class HomePageController {

    @FXML private Label lblStatus;
    @FXML private Label lblOnlineCount;
    @FXML private ListView<String> lstClients;
    @FXML private ListView<String> lstLogs;
    @FXML private TextField txtItemName;
    @FXML private TextField txtItemPrice;
    
    private Server serverLogic;
    private ObservableList<String> clientNames = FXCollections.observableArrayList();

    @FXML
    public void initialize() {
        lstClients.setItems(clientNames);

        serverLogic = new Server();
        new Thread(() -> serverLogic.startServer()).start();
        
        startClientMonitor();
        
        addLog("Server UI initialized and listening on port 5000.");
    }

    private void startClientMonitor() {
        Thread monitorThread = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(1000);
                    
                    int onlineCount = Server.activeClients.size();

                    Platform.runLater(() -> {
                        lblOnlineCount.setText(onlineCount + " ONLINE");
                        
                        clientNames.clear();
                        Server.activeClients.forEach((userId, handler) -> {
                            clientNames.add("User ID: " + userId + " | IP: " + handler.getClientIP());
                        });
                    });
                    
                } catch (InterruptedException e) {
                    e.printStackTrace();
                }
            }
        });
        
        monitorThread.setDaemon(true);
        monitorThread.start();
    }

    public void addLog(String message) {
        Platform.runLater(() -> {
            lstLogs.getItems().add(message);
            if (!lstLogs.getItems().isEmpty()) {
                lstLogs.scrollTo(lstLogs.getItems().size() - 1);
            }
        });
    }

    @FXML
    public void handleAddItem() {
        String name = txtItemName.getText();
        String price = txtItemPrice.getText();
        
        if (name.isEmpty() || price.isEmpty()) {
            addLog("Error: Missing item details.");
            return;
        }
        
        addLog("Added item: " + name + " for " + price + " EGP");
        txtItemName.clear();
        txtItemPrice.clear();
    }

    @FXML
    public void handleStopServer() {
        lblStatus.setText("● STOPPED");
        lblStatus.setStyle("-fx-background-color: #5C0E0E; -fx-text-fill: #FF4444;");
        addLog("Server stopped by admin.");
        System.exit(0);
    }
}