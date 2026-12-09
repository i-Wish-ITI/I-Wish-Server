package com.iwish.server.controller;

import com.iwish.server.db.CatalogDao;
import com.iwish.server.db.Db;
import com.iwish.server.model.CatalogEntry;
import com.iwish.server.ui.Fx;
import com.iwish.server.util.ServerLog;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.SQLException;
import java.util.List;

/** S06 Catalog manager -> Catalog.fxml */
public class CatalogController extends ServerPageController {

    private static final BigDecimal MAX_PRICE = new BigDecimal("99999999.99"); // DECIMAL(10,2)

    @FXML private Label itemCount;
    @FXML private TableView<CatalogEntry> catalogTable;
    @FXML private TableColumn<CatalogEntry, String> colCatName;
    @FXML private TableColumn<CatalogEntry, String> colCatCategory;
    @FXML private TableColumn<CatalogEntry, BigDecimal> colCatPrice;
    @FXML private TableColumn<CatalogEntry, Void> colCatActions;

    @FXML private Label formTitle;
    @FXML private TextField nameField;
    @FXML private TextArea descriptionArea;
    @FXML private ComboBox<String> categoryCombo;
    @FXML private TextField priceField;
    @FXML private Label formError;
    @FXML private Button saveButton;
    @FXML private Button clearButton;

    private final CatalogDao catalogDao = new CatalogDao();
    private int editingId; // 0 = adding a new item

    @FXML
    private void initialize() {
        colCatName.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().name()));
        colCatCategory.setCellValueFactory(cell -> new ReadOnlyStringWrapper(cell.getValue().category()));
        colCatPrice.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(cell.getValue().price()));

        colCatCategory.setCellFactory(column -> new TableCell<>() {
            {
                setAlignment(Pos.CENTER_LEFT);
            }

            @Override
            protected void updateItem(String category, boolean empty) {
                super.updateItem(category, empty);
                if (empty || category == null) {
                    setGraphic(null);
                } else {
                    HBox chip = Fx.categoryChip(category);
                    chip.setMaxSize(javafx.scene.layout.Region.USE_PREF_SIZE, javafx.scene.layout.Region.USE_PREF_SIZE);
                    setGraphic(chip);
                }
            }
        });
        colCatPrice.setCellFactory(column -> new TableCell<>() {
            @Override
            protected void updateItem(BigDecimal price, boolean empty) {
                super.updateItem(price, empty);
                setText(empty || price == null ? null : Fx.money(price));
            }
        });
        colCatActions.setCellFactory(column -> new TableCell<>() {
            private final Button edit = new Button(null, Fx.icon(Fx.ICON_EDIT, 16));
            private final Button delete = new Button(null, Fx.icon(Fx.ICON_TRASH, 16));
            private final HBox box = new HBox(8, edit, delete);

            {
                edit.getStyleClass().addAll("btn-ghost", "btn-quiet", "btn-sm", "btn-icon");
                delete.getStyleClass().addAll("btn-ghost", "btn-quiet", "btn-sm", "btn-icon");
                edit.setOnAction(event -> loadIntoForm(getTableView().getItems().get(getIndex())));
                delete.setOnAction(event -> confirmDelete(getTableView().getItems().get(getIndex())));
                box.setAlignment(Pos.CENTER_RIGHT);
            }

            @Override
            protected void updateItem(Void item, boolean empty) {
                super.updateItem(item, empty);
                setGraphic(empty ? null : box);
            }
        });
        catalogTable.setPlaceholder(placeholder("The catalog is empty"));

        categoryCombo.setItems(FXCollections.observableArrayList("TECH", "HOME", "BOOKS", "FASHION", "OTHER"));
        // Show the prompt again after the form is cleared (a plain ComboBox stays blank).
        categoryCombo.setButtonCell(new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                setText(empty || item == null ? "Choose a category" : item);
            }
        });
        saveButton.setOnAction(event -> save());
        clearButton.setOnAction(event -> clearForm());
        clearForm();
    }

    @Override
    public String title() {
        return "Catalog";
    }

    @Override
    public String subtitle() {
        return "The gifts users can put on their wish lists";
    }

    @Override
    public void refresh() {
        Fx.async(catalogDao::findAll, this::show, error -> {
            ServerLog.error("Catalog: " + error.getMessage());
            showFormError("Could not load the catalog: " + error.getMessage());
        });
    }

    private void show(List<CatalogEntry> items) {
        catalogTable.setItems(FXCollections.observableArrayList(items));
        itemCount.setText(String.valueOf(items.size()));
    }

    // ---------- form ----------

    private void loadIntoForm(CatalogEntry item) {
        editingId = item.id();
        formTitle.setText("Edit item");
        saveButton.setText("Save changes");
        clearButton.setText("Cancel");
        nameField.setText(item.name());
        descriptionArea.setText(item.description() == null ? "" : item.description());
        categoryCombo.setValue(item.category());
        priceField.setText(item.price().stripTrailingZeros().toPlainString());
        hideFormError();
    }

    private void clearForm() {
        editingId = 0;
        formTitle.setText("New item");
        saveButton.setText("Add item");
        clearButton.setText("Clear");
        nameField.clear();
        descriptionArea.clear();
        categoryCombo.setValue(null);
        priceField.clear();
        hideFormError();
    }

    private void save() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        String description = descriptionArea.getText() == null ? "" : descriptionArea.getText().trim();
        String category = categoryCombo.getValue();
        if (name.isEmpty()) {
            showFormError("Enter a name.");
            return;
        }
        if (name.length() > 150) {
            showFormError("The name can have at most 150 characters.");
            return;
        }
        if (description.length() > 1000) {
            showFormError("The description can have at most 1000 characters.");
            return;
        }
        if (category == null) {
            showFormError("Choose a category.");
            return;
        }
        BigDecimal price;
        try {
            price = new BigDecimal(priceField.getText().trim().replace(",", "")).setScale(2, RoundingMode.HALF_UP);
        } catch (RuntimeException e) {
            showFormError("The price must be a number, for example 450 or 99.50.");
            return;
        }
        if (price.signum() <= 0 || price.compareTo(MAX_PRICE) > 0) {
            showFormError("The price must be more than 0 and less than 100,000,000.");
            return;
        }

        hideFormError();
        CatalogEntry item = new CatalogEntry(editingId, name, description.isEmpty() ? null : description, category, price);
        boolean adding = editingId == 0;
        saveButton.setDisable(true);
        Fx.async(() -> {
            if (adding) {
                catalogDao.insert(item);
            } else {
                catalogDao.update(item);
            }
            return catalogDao.findAll();
        }, items -> {
            saveButton.setDisable(false);
            ServerLog.info("Catalog: " + (adding ? "added " : "updated ") + "'" + name + "' (" + category + ", " + Fx.money(price) + ")");
            show(items);
            clearForm();
        }, error -> {
            saveButton.setDisable(false);
            ServerLog.error("Catalog save failed: " + error.getMessage());
            showFormError("Could not save: " + error.getMessage());
        });
    }

    // ---------- delete ----------

    private void confirmDelete(CatalogEntry item) {
        if (!Fx.confirm("Delete '" + item.name() + "'?", "This removes the item from the catalog.", "Delete")) {
            return;
        }
        Fx.async(() -> {
            try {
                catalogDao.delete(item.id());
                return null;
            } catch (SQLException e) {
                if (Db.isForeignKeyViolation(e)) {
                    int wishes = catalogDao.countWishes(item.id());
                    return "'" + item.name() + "' cannot be deleted because "
                            + (wishes == 1 ? "1 wish uses it." : wishes + " wishes use it.")
                            + " Remove those wishes first.";
                }
                throw e;
            }
        }, blocked -> {
            if (blocked != null) {
                ServerLog.warn("Catalog: delete blocked for '" + item.name() + "' (used by wishes)");
                Fx.showInfo("This item is in use", blocked);
                return;
            }
            ServerLog.info("Catalog: deleted '" + item.name() + "'");
            if (editingId == item.id()) {
                clearForm();
            }
            refresh();
        }, error -> {
            ServerLog.error("Catalog delete failed: " + error.getMessage());
            Fx.showError("Could not delete the item", String.valueOf(error.getMessage()));
        });
    }

    private void showFormError(String message) {
        formError.setText(message);
        formError.setVisible(true);
        formError.setManaged(true);
    }

    private void hideFormError() {
        formError.setVisible(false);
        formError.setManaged(false);
    }

    private static Label placeholder(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("muted");
        return label;
    }
}
