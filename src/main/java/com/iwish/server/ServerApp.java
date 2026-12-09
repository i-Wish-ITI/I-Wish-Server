package com.iwish.server;

import com.iwish.server.db.Db;
import com.iwish.server.net.ServerContext;
import com.iwish.server.net.SocketServerService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class ServerApp extends Application {

    @Override
    public void start(Stage stage) throws Exception {
        Db.init();
        // Server core card: the real socket server is installed once, before the window opens.
        // It opens no port until the Start button is pressed.
        ServerContext.install(new SocketServerService());

        Parent root = FXMLLoader.load(getClass().getResource("fxml/S01_Dashboard.fxml"));
        stage.setTitle("i-Wish Server");
        stage.setScene(new Scene(root));
        stage.show();
    }

    @Override
    public void stop() {
        Db.shutdown();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
