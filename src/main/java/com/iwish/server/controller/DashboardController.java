package com.iwish.server.controller;

import com.iwish.server.db.CatalogDao;
import com.iwish.server.db.NoticeDao;
import com.iwish.server.db.StatsDao;
import com.iwish.server.db.UserAdminDao;
import com.iwish.server.model.NoticeRow;
import com.iwish.server.net.ServerContext;
import com.iwish.server.net.ServerService;
import com.iwish.server.ui.Fx;
import com.iwish.server.util.ServerLog;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * S01 Dashboard -> Dashboard.fxml
 * (Also shows the statistics of S05 Log and statistics; the log itself is on the Logs page.)
 */
public class DashboardController extends ServerPageController {

    private record Snapshot(int users, int catalog, int wishes, int funded, BigDecimal contributed,
                            BigDecimal wishTotal, List<NoticeRow> notices) {
    }

    @FXML private Label statUsers;
    @FXML private Label statOnline;
    @FXML private Label statCatalog;
    @FXML private Label statWishes;
    @FXML private Label statusState;
    @FXML private Label statusUptime;
    @FXML private Label statusDatabase;
    @FXML private Label statusPort;
    @FXML private VBox activityList;
    @FXML private Label totalAmount;
    @FXML private Label totalHint;
    @FXML private Label giftsCompleted;
    @FXML private StackPane totalTrack;
    @FXML private Region totalFill;

    private final UserAdminDao userDao = new UserAdminDao();
    private final CatalogDao catalogDao = new CatalogDao();
    private final StatsDao statsDao = new StatsDao();
    private final NoticeDao noticeDao = new NoticeDao();

    private final javafx.beans.property.SimpleDoubleProperty fraction = new javafx.beans.property.SimpleDoubleProperty(0);

    @FXML
    private void initialize() {
        // The mint fill is as wide as the track times the fraction.
        totalFill.maxWidthProperty().bind(totalTrack.widthProperty().multiply(fraction));
        statusDatabase.setText("Derby, embedded (database/iwishDB)");
        tick();
    }

    @Override
    public String title() {
        return "Dashboard";
    }

    @Override
    public String subtitle() {
        return "What the server is doing right now";
    }

    @Override
    public boolean refreshesPeriodically() {
        return true;
    }

    @Override
    public void refresh() {
        Fx.async(() -> new Snapshot(
                userDao.count(),
                catalogDao.count(),
                statsDao.countWishItems(),
                statsDao.countFundedWishes(),
                statsDao.sumContributions(),
                statsDao.sumWishPrices(),
                noticeDao.latest(5)), this::show, error -> {
            ServerLog.error("Dashboard: " + error.getMessage());
            statUsers.setText("-");
            statCatalog.setText("-");
            statWishes.setText("-");
        });
    }

    @Override
    public void tick() {
        ServerService service = ServerContext.service();
        boolean running = service.isRunning();
        statOnline.setText(String.valueOf(service.getConnectedClients().size()));
        statusState.setText(running ? "Running" : "Stopped");
        statusState.getStyleClass().removeAll("text-mint", "text-coral");
        statusState.getStyleClass().add(running ? "text-mint" : "text-coral");
        statusUptime.setText(running ? formatUptime(service.getStartedAt()) : "-");
        statusPort.setText(String.valueOf(service.getPort()));
    }

    private void show(Snapshot snapshot) {
        statUsers.setText(String.valueOf(snapshot.users()));
        statCatalog.setText(String.valueOf(snapshot.catalog()));
        statWishes.setText(String.valueOf(snapshot.wishes()));
        totalAmount.setText(Fx.money(snapshot.contributed()));
        giftsCompleted.setText(snapshot.funded() + " of " + snapshot.wishes() + " gifts completed");

        double share = 0;
        if (snapshot.wishTotal().signum() > 0) {
            share = snapshot.contributed()
                    .divide(snapshot.wishTotal(), 4, RoundingMode.HALF_UP).doubleValue();
        }
        share = Math.max(0, Math.min(1, share));
        fraction.set(share);
        totalHint.setText(Math.round(share * 100) + "% of the " + Fx.money(snapshot.wishTotal())
                + " that all wishes ask for");

        activityList.getChildren().clear();
        if (snapshot.notices().isEmpty()) {
            Label empty = new Label("No activity yet");
            empty.getStyleClass().add("muted");
            activityList.getChildren().add(empty);
        }
        for (NoticeRow notice : snapshot.notices()) {
            Label message = new Label(notice.message());
            message.setWrapText(true);
            message.setMaxWidth(Double.MAX_VALUE);
            HBox.setHgrow(message, Priority.ALWAYS);
            Label ago = new Label(notice.ago());
            ago.getStyleClass().addAll("muted", "small");
            HBox row = new HBox(12, message, ago);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(10, 0, 10, 0));
            activityList.getChildren().add(row);
        }
    }

    private static String formatUptime(LocalDateTime startedAt) {
        if (startedAt == null) {
            return "-";
        }
        Duration up = Duration.between(startedAt, LocalDateTime.now());
        long hours = up.toHours();
        long minutes = up.toMinutesPart();
        long seconds = up.toSecondsPart();
        return hours > 0
                ? String.format("%dh %02dm %02ds", hours, minutes, seconds)
                : String.format("%dm %02ds", minutes, seconds);
    }
}
