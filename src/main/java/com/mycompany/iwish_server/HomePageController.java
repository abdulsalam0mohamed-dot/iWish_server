package com.mycompany.iwish_server;

import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;

public class HomePageController {

    @FXML private Label lblStatus;
    @FXML private Button btnStartStop;
    @FXML private Label lblOnlineCount;
    @FXML private VBox clientsBox;
    @FXML private ScrollPane logScroll;
    @FXML private VBox logBox;
    @FXML private Label dbStatusLabel;
    @FXML private Label portLabel;

    private Server serverLogic;
    private Thread serverThread;
    private boolean serverRunning = false;

    @FXML
    public void initialize() {
        startClientMonitor();
        startServer();
    }

    private void startServer() {
        if (serverRunning) return;

        serverLogic = new Server();
        serverThread = new Thread(() -> serverLogic.startServer());
        serverThread.setDaemon(true);
        serverThread.start();

        setServerRunning(true);
        addLog("Server started and listening on port 5000.");
    }

    private void stopServer() {
        if (!serverRunning) return;

        setServerRunning(false);

        if (serverLogic != null) {
            serverLogic.stopServer();
        }

        addLog("Server stopped by admin. All clients disconnected.");
    }

    private void startClientMonitor() {
        Thread monitorThread = new Thread(() -> {
            while (true) {
                try {
                    Thread.sleep(1000);
                    int onlineCount = Server.activeClients.size();

                    Platform.runLater(() -> {
                        lblOnlineCount.setText(onlineCount + " ONLINE");
                        rebuildClients();
                    });
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        });
        monitorThread.setDaemon(true);
        monitorThread.start();
    }

    private void rebuildClients() {
        clientsBox.getChildren().clear();
        Server.activeClients.forEach((userId, handler) -> {
            HBox row = new HBox(8.0);
            row.setAlignment(Pos.CENTER_LEFT);
            row.getStyleClass().add("client-row");

            Circle dot = new Circle(4.0);
            dot.getStyleClass().add("online-dot");

            Label name = new Label("User " + userId);
            name.getStyleClass().add("client-name");

            Region spacer = new Region();
            HBox.setHgrow(spacer, Priority.ALWAYS);

            Label ip = new Label(handler.getClientIP());
            ip.getStyleClass().add("client-meta");

            row.getChildren().addAll(dot, name, spacer, ip);
            clientsBox.getChildren().add(row);
        });
    }

    public void addLog(String message) {
        Runnable task = () -> {
            Label line = new Label(message);
            line.getStyleClass().add("log-line");
            logBox.getChildren().add(line);
            Platform.runLater(() -> logScroll.setVvalue(1.0));
        };
        if (Platform.isFxApplicationThread()) task.run();
        else Platform.runLater(task);
    }

    @FXML
    public void handleStopServer() {
        if (serverRunning) {
            stopServer();
        } else {
            startServer();
        }
    }

    private void setServerRunning(boolean running) {
        serverRunning = running;
        if (running) {
            lblStatus.setText("RUNNING");
            lblStatus.getStyleClass().removeAll("status-label-stopped");
            lblStatus.getStyleClass().add("status-label");
            if (btnStartStop != null) btnStartStop.setText("■  Stop Server");
        } else {
            lblStatus.setText("STOPPED");
            lblStatus.getStyleClass().removeAll("status-label");
            lblStatus.getStyleClass().add("status-label-stopped");
            if (btnStartStop != null) btnStartStop.setText("▶  Start Server");
        }
    }
}