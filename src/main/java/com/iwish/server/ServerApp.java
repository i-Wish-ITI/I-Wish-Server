package com.iwish.server;

import com.iwish.server.controller.ServerShellController;
import com.iwish.server.db.Db;
import com.iwish.server.net.ServerContext;
import com.iwish.server.net.SocketServerService;
import com.iwish.server.net.ServerContext;
import com.iwish.server.net.SocketServerService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.text.Font;
import javafx.stage.Stage;

public class ServerApp extends Application {

    private static final String[] FONTS = {
        "Manrope-Medium.ttf", "Manrope-Bold.ttf", "Manrope-ExtraBold.ttf",
        "Sora-Regular.ttf", "Sora-SemiBold.ttf", "Sora-Bold.ttf"
    };

    @Override
    public void start(Stage stage) throws Exception {
        // The @font-face lines in theme.css do not work when the project folder has a space in its path
        for (String f : FONTS) {
            Font.loadFont(getClass().getResourceAsStream("fonts/" + f), 14);
        }

        Db.init();
        // Server core card: the real socket server is installed once, before the window opens.
        // It opens no port until the Start button is pressed.
        ServerContext.install(new SocketServerService());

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