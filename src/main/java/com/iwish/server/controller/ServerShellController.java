package com.iwish.server.controller;

import com.iwish.server.db.Db;
import com.iwish.server.net.ServerContext;
import com.iwish.server.net.ServerService;
import com.iwish.server.ui.Fx;
import com.iwish.server.util.ServerLog;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;

/**
 * Shell of the server admin window: sidebar, top bar and the page host.
 *
 * Card mapping (6 Figma screens merged into 4 pages):
 *   S01 Dashboard                      -> Dashboard.fxml
 *   S02 Connected clients + S03 Users  -> Clients.fxml (S04 User details is the side panel)
 *   S05 Log and statistics             -> Logs.fxml (the statistics live on the Dashboard)
 *   S06 Catalog manager                -> Catalog.fxml
 */
public class ServerShellController {

    private enum Page {
        DASHBOARD("Dashboard.fxml"), CLIENTS("Clients.fxml"), CATALOG("Catalog.fxml"), LOGS("Logs.fxml");

        final String file;

        Page(String file) {
            this.file = file;
        }
    }

    @FXML private HBox navDashboard;
    @FXML private HBox navClients;
    @FXML private HBox navCatalog;
    @FXML private HBox navLogs;
    @FXML private Label pageTitle;
    @FXML private Label pageSubtitle;
    @FXML private StackPane pageHost;
    @FXML private ScrollPane contentScroll;
    @FXML private HBox runningChip;
    @FXML private Region runningDot;
    @FXML private Label runningLabel;
    @FXML private Label addressLabel;
    @FXML private Button stopButton;
    @FXML private Button startButton;
    @FXML private Region dbDot;
    @FXML private Label dbStatusLabel;

    private final Map<Page, Parent> nodes = new EnumMap<>(Page.class);
    private final Map<Page, ServerPageController> controllers = new EnumMap<>(Page.class);
    private Page current;
    private Timeline ticker;
    private int tickCount;
    private boolean busy;
    private boolean dbReady;

    @FXML
    private void initialize() {
        ServerLog.info("Admin window opened");
        applyServerState();
        showPage(Page.DASHBOARD);

        // Which address do the clients type? Looked up off the JavaFX thread (it asks every network adapter).
        Fx.async(() -> ServerContext.lanAddress() + ":" + ServerContext.service().getPort(),
                addressLabel::setText, error -> addressLabel.setText("unknown"));

        // Create the tables and load the seed data the first time, then refresh the page.
        Fx.async(() -> {
            Db.init();
            return Boolean.TRUE;
        }, ok -> {
            dbReady = true;
            setDatabaseStatus(true, "Database connected");
            refreshCurrent();
        }, error -> {
            setDatabaseStatus(false, "Database error");
            ServerLog.error("Database: " + error.getMessage());
            Fx.showError("The database could not be opened", String.valueOf(error.getMessage()));
        });

        ticker = new Timeline(new KeyFrame(Duration.seconds(1), event -> onTick()));
        ticker.setCycleCount(Timeline.INDEFINITE);
        ticker.play();
    }

    /** Called by ServerApp when the window closes. */
    public void shutdown() {
        if (ticker != null) {
            ticker.stop();
        }
        ServerService service = ServerContext.service();
        if (service.isRunning()) {
            try {
                service.stop();
            } catch (Exception e) {
                ServerLog.error("Stopping the server on exit failed: " + e.getMessage());
            }
        }
    }

    // ---------- navigation ----------

    @FXML private void showDashboard() { showPage(Page.DASHBOARD); }
    @FXML private void showClients() { showPage(Page.CLIENTS); }
    @FXML private void showCatalog() { showPage(Page.CATALOG); }
    @FXML private void showLogs() { showPage(Page.LOGS); }

    private void showPage(Page page) {
        if (!nodes.containsKey(page)) {
            try {
                FXMLLoader loader = new FXMLLoader(getClass().getResource("/com/iwish/server/fxml/" + page.file));
                Parent node = loader.load();
                nodes.put(page, node);
                controllers.put(page, loader.getController());
            } catch (IOException | RuntimeException e) {
                ServerLog.error("Cannot open " + page.file + ": " + e);
                Fx.showError("This page could not be opened", page.file + ": " + e.getMessage());
                return;
            }
        }
        current = page;
        pageHost.getChildren().setAll(nodes.get(page));
        contentScroll.setVvalue(0);
        markActive(navDashboard, page == Page.DASHBOARD);
        markActive(navClients, page == Page.CLIENTS);
        markActive(navCatalog, page == Page.CATALOG);
        markActive(navLogs, page == Page.LOGS);

        ServerPageController controller = controllers.get(page);
        pageTitle.setText(controller.title());
        pageSubtitle.setText(controller.subtitle());
        if (dbReady) {
            controller.refresh(); // before that, the database callback in initialize() refreshes the page
        }
    }

    private void markActive(HBox navItem, boolean active) {
        navItem.getStyleClass().remove("active");
        if (active) {
            navItem.getStyleClass().add("active");
        }
    }

    private void refreshCurrent() {
        if (current != null) {
            controllers.get(current).refresh();
        }
    }

    private void onTick() {
        tickCount++;
        applyServerState();
        if (current != null) {
            ServerPageController controller = controllers.get(current);
            controller.tick();
            if (dbReady && tickCount % 10 == 0 && controller.refreshesPeriodically()) {
                controller.refresh();
            }
        }
    }

    // ---------- start / stop ----------

    @FXML
    private void onStartServer() {
        runLifecycle(true);
    }

    @FXML
    private void onStopServer() {
        runLifecycle(false);
    }

    private void runLifecycle(boolean start) {
        if (busy) {
            return;
        }
        busy = true;
        applyServerState();
        ServerService service = ServerContext.service();
        ServerLog.info(start ? "Start server requested" : "Stop server requested");
        Fx.async(() -> {
            if (start) {
                service.start();
            } else {
                service.stop();
            }
            return Boolean.TRUE;
        }, ok -> {
            busy = false;
            applyServerState();
        }, error -> {
            busy = false;
            applyServerState();
            ServerLog.error((start ? "Could not start the server: " : "Could not stop the server: ") + error.getMessage());
            Fx.showError(start ? "The server could not start" : "The server could not stop",
                    String.valueOf(error.getMessage()));
        });
    }

    /** Reads the real state of the server and sets the chip and the two buttons (only one is active at a time). */
    private void applyServerState() {
        boolean running = ServerContext.service().isRunning();
        startButton.setDisable(busy || running);
        stopButton.setDisable(busy || !running);
        runningLabel.setText(running ? "RUNNING" : "STOPPED");
        swapClass(runningChip, running ? "chip-mint" : "chip-coral", running ? "chip-coral" : "chip-mint");
        swapClass(runningDot, running ? "dot-ok" : "dot-bad", running ? "dot-bad" : "dot-ok");
    }

    private void setDatabaseStatus(boolean ok, String text) {
        dbStatusLabel.setText(text);
        swapClass(dbDot, ok ? "dot-ok" : "dot-bad", ok ? "dot-bad" : "dot-ok");
    }

    private static void swapClass(Region node, String add, String remove) {
        node.getStyleClass().remove(remove);
        if (!node.getStyleClass().contains(add)) {
            node.getStyleClass().add(add);
        }
    }
}
