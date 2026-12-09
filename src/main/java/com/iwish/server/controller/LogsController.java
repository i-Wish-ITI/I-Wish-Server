package com.iwish.server.controller;

import com.iwish.server.util.ServerLog;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.TextArea;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * S05 Log and statistics -> Logs.fxml
 * (The statistics part of S05 lives on the Dashboard; this page is the log only.)
 */
public class LogsController extends ServerPageController {

    @FXML private TextArea logArea;
    @FXML private Button clearLogButton;
    @FXML private CheckBox autoScrollCheck;

    private final AtomicBoolean flushPending = new AtomicBoolean(false);
    private final Consumer<String> listener = line -> scheduleFlush();

    @FXML
    private void initialize() {
        clearLogButton.setOnAction(event -> {
            ServerLog.clear();
            logArea.clear();
        });
        autoScrollCheck.selectedProperty().addListener((obs, old, on) -> {
            if (on) {
                scrollToEnd();
            }
        });
        ServerLog.addListener(listener); // lines can arrive from any thread
        flush();
    }

    @Override
    public String title() {
        return "Logs";
    }

    @Override
    public String subtitle() {
        return "Requests and errors, the last " + ServerLog.MAX_LINES + " lines";
    }

    @Override
    public void refresh() {
        flush();
    }

    /** Many lines can arrive at once; show them in one update on the JavaFX thread. */
    private void scheduleFlush() {
        if (flushPending.compareAndSet(false, true)) {
            Platform.runLater(() -> {
                flushPending.set(false);
                flush();
            });
        }
    }

    private void flush() {
        List<String> lines = ServerLog.snapshot();
        double scrollTop = logArea.getScrollTop();
        logArea.setText(String.join("\n", lines));
        if (autoScrollCheck.isSelected()) {
            scrollToEnd();
        } else {
            Platform.runLater(() -> logArea.setScrollTop(scrollTop));
        }
    }

    private void scrollToEnd() {
        Platform.runLater(() -> {
            logArea.positionCaret(logArea.getLength());
            logArea.setScrollTop(Double.MAX_VALUE);
        });
    }
}
