package com.mycompany.iwish_server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;

public class ClientHandler extends Thread {

    private Socket clientSocket;
    private PrintWriter out;
    private BufferedReader in;
    private Server serverLogic;
    private int userId = -1;
    private volatile boolean running = true;

    public ClientHandler(Socket socket, Server serverLogic) {
        this.clientSocket = socket;
        this.serverLogic = serverLogic;
    }

    public void sendMessage(String message) {
        if (out != null) {
            out.println(message);
        }
    }

    public String getClientIP() {
        return clientSocket.getInetAddress().getHostAddress();
    }

    public void closeConnection() {
        running = false;
        try {
            sendMessage("SERVER_SHUTDOWN|Server is stopping.");
        } catch (Exception ignored) {
        }
        try {
            if (clientSocket != null && !clientSocket.isClosed()) {
                clientSocket.shutdownInput();
                clientSocket.shutdownOutput();
                clientSocket.close();
            }
        } catch (IOException ignored) {
        }
        if (userId != -1) {
            Server.activeClients.remove(userId);
        }
    }

    @Override
    public void run() {
        try {
            out = new PrintWriter(clientSocket.getOutputStream(), true);
            in = new BufferedReader(new InputStreamReader(clientSocket.getInputStream()));

            String clientMessage;
            while (running && (clientMessage = in.readLine()) != null) {
                String response = serverLogic.handleClientMessage(clientMessage, this);

                if (response.startsWith("LOGIN_SUCCESS")) {
                    String[] parts = response.split("\\|");
                    this.userId = Integer.parseInt(parts[1]);
                    Server.activeClients.put(this.userId, this);
                }

                out.println(response);
            }
        } catch (IOException e) {
            System.out.println("Client disconnected.");
        } finally {
            if (userId != -1) {
                Server.activeClients.remove(userId);
            }
            try {
                if (in != null) in.close();
                if (out != null) out.close();
                if (clientSocket != null && !clientSocket.isClosed()) {
                    clientSocket.close();
                }
            } catch (IOException ex) {
                ex.printStackTrace();
            }
        }
    }
}