package com.iwish.server.controller;

import com.iwish.server.db.ItemDAO;
import com.iwish.server.model.CatalogEntry;
import com.iwish.server.model.CatalogItem;
import com.iwish.server.ui.Fx;
import com.iwish.server.util.CatalogImporter;
import com.iwish.server.util.CatalogPictures;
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
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URL;
import java.util.ArrayList;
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

    @FXML private Label importMessage;
    @FXML private Button importButton;

    @FXML private Label formTitle;
    @FXML private TextField nameField;
    @FXML private TextArea descriptionArea;
    @FXML private ComboBox<String> categoryCombo;
    @FXML private TextField priceField;
    @FXML private ImageView pictureView;
    @FXML private Label noPicture;
    @FXML private Button pictureButton;
    @FXML private Button removePictureButton;
    @FXML private Label formError;
    @FXML private Button saveButton;
    @FXML private Button clearButton;

    // The table holds CatalogEntry records, but the database layer works with CatalogItem beans,
    // so refresh() copies one into the other.
    private final ItemDAO itemDao = new ItemDAO();
    private int editingId; // 0 = adding a new item
    private String savedPicture;  // image_path of the item in the form, null when it has none
    private File chosenPicture;   // picked from the disk and not saved yet
    private boolean keepPicture;  // false after Remove, or when another one is chosen
    private File lastFolder;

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
                // Both buttons work on the row selected in the table, so they stay disabled
                // until a row is selected.
                edit.disableProperty().bind(catalogTable.getSelectionModel().selectedItemProperty().isNull());
                delete.disableProperty().bind(catalogTable.getSelectionModel().selectedItemProperty().isNull());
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
        importButton.setOnAction(event -> importFromWeb());
        pictureButton.setOnAction(event -> choosePicture());
        removePictureButton.setOnAction(event -> removePicture());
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
        // Database work always runs on a worker thread (Fx.async), never on the JavaFX thread.
        Fx.async(() -> {
            List<CatalogEntry> rows = new ArrayList<>();
            for (CatalogItem item : itemDao.listAll()) {
                rows.add(new CatalogEntry(item.getId(), item.getName(), item.getDescription(),
                        item.getCategory(), item.getPrice(), item.getImagePath()));
            }
            return rows;
        }, this::show, error -> {
            ServerLog.error("Catalog: " + error.getMessage());
            show(List.of());
            catalogTable.setPlaceholder(placeholder("The catalog could not be loaded"));
        });
    }

    private void show(List<CatalogEntry> items) {
        catalogTable.setItems(FXCollections.observableArrayList(items));
        catalogTable.setPlaceholder(placeholder("The catalog is empty"));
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
        savedPicture = item.imagePath();
        chosenPicture = null;
        keepPicture = true;
        showPicture(openSaved(savedPicture));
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
        savedPicture = null;
        removePicture();
        hideFormError();
    }

    // ---------- picture ----------

    private void choosePicture() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose a picture");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Pictures (PNG, JPG)",
                "*.png", "*.jpg", "*.jpeg", "*.PNG", "*.JPG", "*.JPEG"));
        if (lastFolder != null && lastFolder.isDirectory()) {
            chooser.setInitialDirectory(lastFolder);
        }
        File file = chooser.showOpenDialog(pictureButton.getScene().getWindow());
        if (file != null) {
            lastFolder = file.getParentFile();
            usePicture(file);
        }
    }

    private void usePicture(File file) {
        Image image = open(file.toURI().toString());
        if (image.isError()) {
            showFormError("This picture can't be opened. Use a PNG or JPG file.");
            return; // the one that was there stays
        }
        chosenPicture = file;
        keepPicture = false;
        showPicture(image);
        hideFormError();
    }

    private void removePicture() {
        chosenPicture = null;
        keepPicture = false;
        showPicture(null);
    }

    /** With null the box says "No picture". */
    private void showPicture(Image image) {
        boolean has = image != null && !image.isError();
        pictureView.setImage(has ? image : null);
        noPicture.setVisible(!has);
        removePictureButton.setDisable(!has);
        pictureButton.setText(has ? "Change" : "Choose picture");
    }

    private static Image openSaved(String imagePath) {
        if (imagePath == null) {
            return null;
        }
        if (imagePath.startsWith("data/images/")) {
            return open(new File(imagePath).toURI().toString());
        }
        URL url = CatalogController.class.getResource(imagePath);
        return url == null ? null : open(url.toString());
    }

    private static Image open(String url) {
        return new Image(url, 160, 160, true, true); // 80 px on the screen, sharp on a retina one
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

        // Read now: the form can change while the worker thread is saving
        File newPicture = chosenPicture;
        String oldPicture = savedPicture;
        String kept = keepPicture ? savedPicture : null;
        saveButton.setDisable(true);
        if (editingId != 0) {
            // Edit mode: loadIntoForm() put a row in the form, so save it back to that same item.
            int itemId = editingId; // read now: clearForm() sets editingId back to 0
            Fx.async(() -> {
                String imagePath = newPicture == null ? kept : CatalogPictures.save(newPicture);
                boolean saved = false;
                try {
                    ItemDAO.CatalogMutationResult result =
                            itemDao.updateCatalog(itemId, name, description, category, price, imagePath);
                    saved = result.ok;
                    return result;
                } finally {
                    if (!saved && newPicture != null) {
                        CatalogPictures.delete(imagePath);
                    } else if (saved && oldPicture != null && !oldPicture.equals(imagePath)) {
                        CatalogPictures.delete(oldPicture);
                    }
                }
            }, result -> {
                saveButton.setDisable(false);
                if (result.ok) {
                    clearForm(); // leaves edit mode
                    showFormMessage("Item saved.", false);
                    refresh();
                } else {
                    showFormError("Could not save the item (" + result.code + ").");
                }
            }, error -> {
                saveButton.setDisable(false);
                ServerLog.error("Catalog save: " + error.getMessage());
                showFormError("Could not save the item: " + error.getMessage());
            });
            return;
        }
        Fx.async(() -> {
            String imagePath = newPicture == null ? null : CatalogPictures.save(newPicture);
            boolean saved = false;
            try {
                ItemDAO.AddItemResult result = itemDao.addItem(name, description, category, price, imagePath);
                saved = result.ok;
                return result;
            } finally {
                if (!saved) {
                    CatalogPictures.delete(imagePath);
                }
            }
        }, result -> {
            saveButton.setDisable(false);
            if (result.ok) {
                clearForm();
                showFormMessage("Item added to the catalog.", false);
                refresh();
            } else {
                showFormError("Could not add the item (" + result.code + ").");
            }
        }, error -> {
            saveButton.setDisable(false);
            ServerLog.error("Catalog save: " + error.getMessage());
            showFormError("Could not add the item: " + error.getMessage());
        });
    }

    // ---------- import from web ----------

    private void importFromWeb() {
        importButton.setDisable(true);
        showImportMessage("Importing...", "muted");
        Fx.async(() -> new CatalogImporter().importAll(), result -> {
            importButton.setDisable(false);
            if (result.added() == 0) {
                showImportMessage("No new items on " + result.service() + ".", "muted");
            } else {
                showImportMessage(result.added() + (result.added() == 1 ? " new item" : " new items")
                        + " added from " + result.service() + ".", "text-mint");
            }
            refresh();
        }, error -> {
            importButton.setDisable(false);
            ServerLog.error("Import from web: " + error);
            showImportMessage(error instanceof IOException
                    ? "Can't reach the web service." : "The import failed, see Logs.", "error-text");
            refresh(); // some items may be in already
        });
    }

    private void showImportMessage(String message, String style) {
        importMessage.setText(message);
        importMessage.getStyleClass().removeAll("muted", "text-mint", "error-text");
        importMessage.getStyleClass().add(style);
        importMessage.setVisible(true);
        importMessage.setManaged(true);
    }

    // ---------- delete ----------

    private void confirmDelete(CatalogEntry item) {
        boolean confirmed = Fx.confirm("Delete item",
                "Delete \"" + item.name() + "\" from the catalog? This cannot be undone.", "Delete");
        if (!confirmed) {
            return;
        }
        Fx.async(() -> itemDao.deleteCatalog(item.id()), result -> {
            if (result.ok) {
                CatalogPictures.delete(item.imagePath());
                if (editingId == item.id()) {
                    clearForm(); // the row being edited is gone
                }
                showFormMessage("Item deleted.", false);
                refresh();
            } else if (ItemDAO.HAS_WISHES.equals(result.code)) {
                showFormError("This item is on " + result.wishCount
                        + " wish list(s), so it cannot be deleted.");
            } else {
                showFormError("Could not delete the item (" + result.code + ").");
            }
        }, error -> {
            ServerLog.error("Catalog delete: " + error.getMessage());
            showFormError("Could not delete the item: " + error.getMessage());
        });
    }

    private void showFormMessage(String message, boolean error) {
        formError.setText(message);
        formError.getStyleClass().removeAll("error-text", "text-mint");
        formError.getStyleClass().add(error ? "error-text" : "text-mint");
        formError.setVisible(true);
        formError.setManaged(true);
    }

    private void showFormError(String message) {
        showFormMessage(message, true);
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
