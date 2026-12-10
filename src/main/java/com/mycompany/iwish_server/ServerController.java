package com.mycompany.iwish_server;

import java.io.File;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import javafx.beans.property.SimpleStringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.stage.FileChooser;

/**
 * i-Wish SERVER window (server.fxml).
 * Catalog, connected clients and live log. Real start/stop, DB and sockets come later.
 */
public class ServerController {

    // ---------- top bar ----------
    @FXML
    private HBox statusPill;
    @FXML
    private Circle statusDot;
    @FXML
    private Label statusLabel;
    @FXML
    private Button startStopButton;

    // ---------- catalog ----------
    @FXML
    private Label itemCountLabel;
    @FXML
    private TextField itemNameField;
    @FXML
    private ComboBox<String> categoryBox;
    @FXML
    private TextField priceField;
    @FXML
    private Button chooseImageButton;
    @FXML
    private Label imageNameLabel;
    @FXML
    private Button addItemButton;
    @FXML
    private TableView<CatalogItem> catalogTable;
    @FXML
    private TableColumn<CatalogItem, String> idColumn;
    @FXML
    private TableColumn<CatalogItem, String> nameColumn;
    @FXML
    private TableColumn<CatalogItem, String> categoryColumn;
    @FXML
    private TableColumn<CatalogItem, String> priceColumn;
    @FXML
    private TableColumn<CatalogItem, CatalogItem> deleteColumn;

    // ---------- clients + log ----------
    @FXML
    private Label onlineCountLabel;
    @FXML
    private VBox clientsBox;
    @FXML
    private ScrollPane logScroll;
    @FXML
    private VBox logBox;

    // ---------- bottom bar ----------
    @FXML
    private Circle dbDot;
    @FXML
    private Label dbStatusLabel;
    @FXML
    private Label portLabel;

    private final ObservableList<CatalogItem> items = FXCollections.observableArrayList();
    private boolean running = true;
    private int nextId = 105;
    private File chosenImage;

    /** One row of the catalog table. */
    public static class CatalogItem {
        final int id;
        final String name;
        final String category;
        final int price;

        CatalogItem(int id, String name, String category, int price) {
            this.id = id;
            this.name = name;
            this.category = category;
            this.price = price;
        }
    }

    @FXML
    public void initialize() {
        idColumn.setCellValueFactory(c -> new SimpleStringProperty("#" + c.getValue().id));
        nameColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().name));
        categoryColumn.setCellValueFactory(c -> new SimpleStringProperty(c.getValue().category));
        priceColumn.setCellValueFactory(c -> new SimpleStringProperty(String.format("E£%,d", c.getValue().price)));
        idColumn.getStyleClass().add("mono-cell");
        priceColumn.getStyleClass().add("mono-cell");

        // last column: a red "Delete" button in every row
        deleteColumn.setCellValueFactory(c -> new javafx.beans.property.SimpleObjectProperty<>(c.getValue()));
        deleteColumn.setCellFactory(col -> new TableCell<CatalogItem, CatalogItem>() {
            private final Button delete = new Button("Delete");
            {
                delete.getStyleClass().add("btn-delete");
            }

            @Override
            protected void updateItem(CatalogItem item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                } else {
                    delete.setOnAction(e -> deleteItem(item));
                    setGraphic(delete);
                }
            }
        });

        // sample data (later: load from the database)
        items.addAll(
                new CatalogItem(101, "Wireless headphones", "Tech", 2400),
                new CatalogItem(102, "Leather wallet", "Fashion", 950),
                new CatalogItem(103, "Scented candle set", "Home", 620),
                new CatalogItem(104, "Football", "Sports", 480));
        catalogTable.setItems(items);
        catalogTable.setPlaceholder(new Label("No items yet - add one above"));
        updateItemCount();
    }

    @FXML
    private void toggleServer() {
        running = !running;
        statusPill.getStyleClass().removeAll("status-running", "status-stopped");
        statusDot.getStyleClass().removeAll("status-dot-on", "status-dot-off");
        startStopButton.getStyleClass().remove("btn-start");
        if (running) {
            statusPill.getStyleClass().add("status-running");
            statusDot.getStyleClass().add("status-dot-on");
            statusLabel.setText("RUNNING");
            startStopButton.setText("■  Stop Server");
            log("Server - started on port 8080 - OK");
        } else {
            statusPill.getStyleClass().add("status-stopped");
            statusDot.getStyleClass().add("status-dot-off");
            statusLabel.setText("STOPPED");
            startStopButton.setText("▶  Start Server");
            startStopButton.getStyleClass().add("btn-start");
            log("Server - stopped");
        }
    }

    @FXML
    private void chooseImage() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose item image");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Images", "*.png", "*.jpg", "*.jpeg"));
        File file = chooser.showOpenDialog(chooseImageButton.getScene().getWindow());
        if (file != null) {
            chosenImage = file;
            imageNameLabel.setText(file.getName().toUpperCase());
        }
    }

    @FXML
    private void addItem() {
        String name = itemNameField.getText().trim();
        String priceText = priceField.getText().trim().replace(",", "");
        if (name.isEmpty() || priceText.isEmpty()) {
            log("Admin - add item - missing name or price");
            return;
        }
        int price;
        try {
            price = Integer.parseInt(priceText);
        } catch (NumberFormatException ex) {
            log("Admin - add item - price must be a number");
            return;
        }
        items.add(new CatalogItem(nextId++, name, categoryBox.getValue(), price));
        log("Admin - add item " + name + " - OK");
        itemNameField.clear();
        priceField.clear();
        chosenImage = null;
        imageNameLabel.setText("NO IMAGE");
        updateItemCount();
    }

    private void deleteItem(CatalogItem item) {
        items.remove(item);
        log("Admin - delete item " + item.name + " - OK");
        updateItemCount();
    }

    private void updateItemCount() {
        itemCountLabel.setText(items.size() + (items.size() == 1 ? " ITEM" : " ITEMS"));
    }

    /** Adds a line at the bottom of the live log. */
    public void log(String message) {
        Label line = new Label(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + " " + message);
        line.getStyleClass().add("log-line");
        logBox.getChildren().add(line);
        logScroll.layout();
        logScroll.setVvalue(1.0);
    }
}
