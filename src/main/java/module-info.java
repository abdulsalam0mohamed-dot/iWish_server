module com.mycompany.iwish_server {
    requires javafx.controls;
    requires javafx.fxml;

    opens com.mycompany.iwish_server to javafx.fxml;
    exports com.mycompany.iwish_server;
}
