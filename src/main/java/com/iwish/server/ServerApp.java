package com.iwish.server;

import com.iwish.server.controller.ServerShellController;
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

        FXMLLoader loader = new FXMLLoader(getClass().getResource("fxml/ServerShell.fxml"));
        Parent root = loader.load();
        ServerShellController shell = loader.getController();

        stage.setTitle("i-Wish Server");
        stage.setScene(new Scene(root, 1440, 900));
        stage.setMinWidth(1100);
        stage.setMinHeight(700);
        stage.setOnCloseRequest(event -> shell.shutdown());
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