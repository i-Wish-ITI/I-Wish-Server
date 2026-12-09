package com.iwish.server;

import com.iwish.server.db.Db;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

public class ServerApp extends Application {

    @Override
    public void start(Stage stage) throws Exception {
        Db.init();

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
