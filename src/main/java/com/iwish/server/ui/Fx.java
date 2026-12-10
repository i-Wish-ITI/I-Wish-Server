package com.iwish.server.ui;

import javafx.application.Platform;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Small helpers shared by the server controllers: background work, icons built in code, chips, dialogs, money. */
public final class Fx {

    /** Icon paths on a 24 x 24 grid (same style as the Shell icons: 2px round stroke, no fill). */
    public static final String ICON_EDIT = "M12 20h9 M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z";
    public static final String ICON_TRASH = "M3 6h18 M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6 M10 11v6 M14 11v6 M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2";
    public static final String ICON_KICK = "M16 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2 M8.5 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8z M18 8l5 5 M23 8l-5 5";

    private static final ExecutorService WORKERS = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "iwish-worker");
        thread.setDaemon(true);
        return thread;
    });

    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.##");

    private Fx() {
    }

    /**
     * Runs work on a background thread (database calls, starting the server) and then calls
     * onDone or onError on the JavaFX thread.
     */
    public static <T> void async(Callable<T> work, Consumer<T> onDone, Consumer<Throwable> onError) {
        WORKERS.execute(() -> {
            try {
                T result = work.call();
                Platform.runLater(() -> onDone.accept(result));
            } catch (Throwable error) {
                Platform.runLater(() -> onError.accept(error));
            }
        });
    }

    /** An icon exactly like the ones in the shell: StackPane "iNN" holding an SVGPath "ico", scaled from the 24px grid. */
    public static StackPane icon(String svgContent, int size) {
        SVGPath path = new SVGPath();
        path.setContent(svgContent);
        path.getStyleClass().add("ico");
        double scale = size / 24.0;
        path.setScaleX(scale);
        path.setScaleY(scale);
        StackPane box = new StackPane(path);
        box.getStyleClass().add("i" + size);
        return box;
    }

    /** Category chip: the colour follows the category. */
    public static HBox categoryChip(String category) {
        Label label = new Label(category);
        HBox chip = new HBox(label);
        chip.getStyleClass().addAll("chip", chipStyleFor(category));
        return chip;
    }

    private static String chipStyleFor(String category) {
        if (category == null) {
            return "chip-outline";
        }
        return switch (category) {
            case "TECH" -> "chip-lilac";
            case "HOME" -> "chip-gold";
            case "BOOKS" -> "chip-mint";
            case "FASHION" -> "chip-coral";
            default -> "chip-outline";
        };
    }

    /** "EGP 1,200" or "EGP 1,200.5". */
    public static String money(BigDecimal amount) {
        return "EGP " + MONEY.format(amount == null ? BigDecimal.ZERO : amount);
    }

    public static void showError(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
        alert.setTitle("i-Wish Server");
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    public static void showInfo(String title, String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        alert.setTitle("i-Wish Server");
        alert.setHeaderText(title);
        alert.showAndWait();
    }

    public static boolean confirm(String title, String message, String yesText) {
        ButtonType yes = new ButtonType(yesText, javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, yes, ButtonType.CANCEL);
        alert.setTitle("i-Wish Server");
        alert.setHeaderText(title);
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == yes;
    }
}
