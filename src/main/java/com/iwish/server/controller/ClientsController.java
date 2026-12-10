package com.iwish.server.controller;

import com.iwish.server.db.StatsDao;
import com.iwish.server.db.UserDAO;
import com.iwish.server.model.User;
import com.iwish.server.model.UserSummary;
import com.iwish.server.net.ClientInfo;
import com.iwish.server.net.ServerContext;
import com.iwish.server.ui.Fx;
import com.iwish.server.util.ServerLog;
import javafx.animation.PauseTransition;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.util.Duration;

import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * S02 Connected clients + S03 Users -> Clients.fxml
 * (S04 User details is the side panel on the right of this page.)
 */
public class ClientsController extends ServerPageController {

    private static final DateTimeFormatter SINCE = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy");
    private static final Color[] AVATAR_COLORS = {
        Color.web("#FF6B57"), Color.web("#2BB89A"), Color.web("#4A3FA8"), Color.web("#A3134C"), Color.web("#8A5A00")
    };

    @FXML private Label connectedCount;
    @FXML private TableView<ClientInfo> connectedTable;
    @FXML private TableColumn<ClientInfo, String> colUsername;
    @FXML private TableColumn<ClientInfo, String> colIp;
    @FXML private TableColumn<ClientInfo, String> colSince;
    @FXML private TableColumn<ClientInfo, Void> colKick;

    @FXML private TextField searchField;
    @FXML private Label usersCount;
    @FXML private TableView<UserSummary> usersTable;
    @FXML private TableColumn<UserSummary, String> colName;
    @FXML private TableColumn<UserSummary, String> colEmail;
    @FXML private TableColumn<UserSummary, String> colBirth;
    @FXML private TableColumn<UserSummary, Number> colWishes;

    @FXML private VBox detailPanel;
    @FXML private Circle detailCircle;
    @FXML private Label detailInitial;
    @FXML private Label detailName;
    @FXML private Label detailEmail;
    @FXML private Label detailBirthday;
    @FXML private Label detailJoined;
    @FXML private Label detailWishes;
    @FXML private Button closeDetailButton;

    private final UserDAO userDao = new UserDAO();
    private final StatsDao statsDao = new StatsDao();
    private final PauseTransition searchDelay = new PauseTransition(Duration.millis(250));
    private int selectedUserId = -1;
    private int searchRun;

    @FXML
    private void initialize() {
        // Connected clients (fed from the server's list, no database).
        colUsername.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().username()));
        colIp.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().ip()));
        colSince.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().since().format(SINCE)));
        colKick.setCellFactory(column -> new TableCell<>() {
            private final Button kick = new Button("Kick", Fx.icon(Fx.ICON_KICK, 16));

            {
                kick.getStyleClass().addAll("btn-ghost", "btn-quiet", "btn-sm");
                kick.setOnAction(event -> kick(getTableView().getItems().get(getIndex())));
                setAlignment(Pos.CENTER_RIGHT);
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : kick);
            }
        });
        connectedTable.setPlaceholder(placeholder("No clients connected"));

        // Registered users (from UserDAO).
        colName.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().fullName()));
        colEmail.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().email()));
        colBirth.setCellValueFactory(cell -> new ReadOnlyStringWrapper(birthText(cell.getValue())));
        colWishes.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().wishCount()));
        usersTable.setPlaceholder(placeholder("No users match"));
        usersTable.getSelectionModel().selectedItemProperty().addListener((obs, old, user) -> showDetails(user));

        searchDelay.setOnFinished(event -> loadUsers());
        searchField.textProperty().addListener((obs, old, text) -> searchDelay.playFromStart());

        closeDetailButton.setOnAction(event -> usersTable.getSelectionModel().clearSelection());
        showDetails(null);
        tick();
    }

    @Override
    public String title() {
        return "Clients";
    }

    @Override
    public String subtitle() {
        return "Who is connected now, and everyone who has registered";
    }

    @Override
    public boolean refreshesPeriodically() {
        return true;
    }

    @Override
    public void refresh() {
        loadUsers();
    }

    /** Once per second: copy the server's connected list into the table, but only when it changed. */
    @Override
    public void tick() {
        List<ClientInfo> clients = ServerContext.service().getConnectedClients();
        if (!clients.equals(connectedTable.getItems())) {
            connectedTable.setItems(FXCollections.observableArrayList(clients));
        }
        connectedCount.setText(String.valueOf(clients.size()));
    }

    private void kick(ClientInfo client) {
        if (Fx.confirm("Kick " + client.username() + "?", "The client will be disconnected from the server.", "Kick")) {
            ServerLog.info("Admin kicked " + client.username() + " (" + client.ip() + ")");
            Fx.async(() -> {
                ServerContext.service().kick(client.username());
                return Boolean.TRUE;
            }, ok -> tick(), error -> Fx.showError("Could not kick " + client.username(), String.valueOf(error.getMessage())));
        }
    }

    private void loadUsers() {
        final String text = searchField.getText();
        final int run = ++searchRun;
        Fx.async(() -> {
            List<UserSummary> rows = new ArrayList<>();
            for (User user : userDao.search(text, 100)) {
                rows.add(new UserSummary(user.getId(), user.getFullName(), user.getEmail(),
                        user.getBirthday(), user.getCreatedAt(), statsDao.countWishesFor(user.getId())));
            }
            return rows;
        }, users -> {
            if (run != searchRun) {
                return; // a newer search is already on its way
            }
            usersTable.setItems(FXCollections.observableArrayList(users));
            usersCount.setText(String.valueOf(users.size()));
            // Keep the same user selected after a reload.
            for (UserSummary user : users) {
                if (user.id() == selectedUserId) {
                    usersTable.getSelectionModel().select(user);
                    break;
                }
            }
        }, error -> ServerLog.error("Users: " + error.getMessage()));
    }

    private void showDetails(UserSummary user) {
        boolean open = user != null;
        detailPanel.setVisible(open);
        detailPanel.setManaged(open);
        if (!open) {
            selectedUserId = -1;
            return;
        }
        selectedUserId = user.id();
        detailName.setText(user.fullName());
        detailEmail.setText(user.email());
        detailBirthday.setText(birthText(user));
        detailJoined.setText(user.createdAt() == null ? "-" : user.createdAt().format(DATE));
        detailWishes.setText(String.valueOf(user.wishCount()));
        detailInitial.setText(user.fullName().isEmpty() ? "?" : user.fullName().substring(0, 1).toUpperCase());
        detailCircle.setFill(AVATAR_COLORS[Math.floorMod(user.id(), AVATAR_COLORS.length)]);
    }

    private static String birthText(UserSummary user) {
        return user.birthday() == null ? "-" : user.birthday().format(DATE);
    }

    private static Label placeholder(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        return label;
    }
}
