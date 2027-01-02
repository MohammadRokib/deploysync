package com.deploysync.view.serversetup;

import com.deploysync.model.reportserver.dto.ReportCatalogFolder;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TreeItem;
import javafx.scene.control.TreeView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Popup;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignF;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Lazy-loading directory tree dropdown anchored beneath a Model or Report path field.
 */
final class ReportCatalogTreeDropdown {
    private static final String LOADING_LABEL = "Loading...";

    private final Popup popup = new Popup();
    private final VBox container = new VBox();
    private final TreeView<ReportCatalogFolder> treeView = new TreeView<>();
    private final Label selectedPathLabel = new Label("Select a folder from the tree");
    private final Button selectButton = new Button("Select");

    private final Set<TreeItem<ReportCatalogFolder>> loadingItems = new HashSet<>();
    private Function<String, List<ReportCatalogFolder>> childFetcher = path -> List.of();
    private TextField activeTargetField;
    private Node activeAnchor;

    ReportCatalogTreeDropdown() {
        popup.setAutoHide(true);
        popup.setHideOnEscape(true);
        popup.setOnHidden(e -> {
            activeTargetField = null;
            activeAnchor = null;
        });

        treeView.setShowRoot(false);
        treeView.setPrefHeight(220);
        treeView.getStyleClass().add("edge-to-edge");
        treeView.setRoot(new TreeItem<>());

        selectedPathLabel.getStyleClass().addAll("text-muted", "text-small");
        selectedPathLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(selectedPathLabel, Priority.ALWAYS);

        selectButton.getStyleClass().addAll("accent", "small");
        selectButton.setDisable(true);
        selectButton.setOnAction(e -> commitSelection());

        treeView.getSelectionModel().selectedItemProperty().addListener((obs, oldItem, newItem) -> {
            ReportCatalogFolder folder = newItem != null ? newItem.getValue() : null;
            boolean selectable = folder != null && !folder.path().isBlank();
            selectButton.setDisable(!selectable);
            selectedPathLabel.setText(selectable ? folder.path() : "Select a folder from the tree");
        });

        treeView.setOnMouseClicked(event -> {
            if (event.getClickCount() == 2) {
                commitSelection();
            }
        });

        HBox footer = new HBox(10, selectedPathLabel, selectButton);
        footer.setAlignment(Pos.CENTER_LEFT);
        footer.setPadding(new Insets(8, 10, 8, 10));
        footer.getStyleClass().add("directory-tree-footer");

        container.getStyleClass().add("directory-tree-popup");
        container.getChildren().addAll(treeView, footer);
        popup.getContent().add(container);
    }

    /**
     * Replaces root folders (e.g. "My Folders", "Shared Folders") after loading from the server.
     */
    void setRoots(List<ReportCatalogFolder> roots,
                  Function<String, List<ReportCatalogFolder>> childFetcher) {
        this.childFetcher = childFetcher != null ? childFetcher : path -> List.of();
        loadingItems.clear();

        TreeItem<ReportCatalogFolder> hiddenRoot = new TreeItem<>();
        for (ReportCatalogFolder rootFolder : roots) {
            hiddenRoot.getChildren().add(createFolderItem(rootFolder));
        }
        treeView.setRoot(hiddenRoot);
        selectedPathLabel.setText("Select a folder from the tree");
        selectButton.setDisable(true);
    }

    /**
     * Clears any cached tree folders when server credentials are reset or invalid.
     */
    void clear() {
        loadingItems.clear();
        treeView.setRoot(new TreeItem<>());
        popup.hide();
    }

    /**
     * Toggles the tree dropdown below {@code anchorNode} targeting {@code targetField}.
     */
    void toggle(Node anchorNode, TextField targetField) {
        if (popup.isShowing() && activeTargetField == targetField) {
            popup.hide();
            return;
        }
        if (treeView.getRoot() == null || treeView.getRoot().getChildren().isEmpty()
                || anchorNode.getScene() == null || anchorNode.getScene().getWindow() == null) {
            return;
        }

        activeTargetField = targetField;
        activeAnchor = anchorNode;

        container.getStylesheets().setAll(anchorNode.getScene().getStylesheets());
        double width = Math.max(360, anchorNode.getLayoutBounds().getWidth());
        container.setPrefWidth(width);

        Point2D screenPos = anchorNode.localToScreen(0, anchorNode.getLayoutBounds().getHeight() + 2);
        if (screenPos != null) {
            popup.show(anchorNode.getScene().getWindow(), screenPos.getX(), screenPos.getY());
        }
    }

    void hide() {
        popup.hide();
    }

    private TreeItem<ReportCatalogFolder> createFolderItem(ReportCatalogFolder folder) {
        FontIcon icon = new FontIcon(MaterialDesignF.FOLDER_OUTLINE);
        icon.getStyleClass().add("server-block-icon");
        TreeItem<ReportCatalogFolder> item = new TreeItem<>(folder, icon);

        TreeItem<ReportCatalogFolder> placeholder = new TreeItem<>(new ReportCatalogFolder("", LOADING_LABEL));
        item.getChildren().add(placeholder);

        item.expandedProperty().addListener((obs, wasExpanded, isExpanded) -> {
            if (isExpanded && needsLazyLoad(item) && loadingItems.add(item)) {
                loadChildrenAsync(item);
            }
        });
        return item;
    }

    private boolean needsLazyLoad(TreeItem<ReportCatalogFolder> item) {
        return item.getChildren().size() == 1
                && item.getChildren().getFirst().getValue() != null
                && item.getChildren().getFirst().getValue().path().isBlank();
    }

    private void loadChildrenAsync(TreeItem<ReportCatalogFolder> parentItem) {
        String parentPath = parentItem.getValue().path();
        Task<List<ReportCatalogFolder>> task = new Task<>() {
            @Override
            protected List<ReportCatalogFolder> call() {
                return childFetcher.apply(parentPath);
            }
        };

        task.setOnSucceeded(e -> {
            loadingItems.remove(parentItem);
            List<ReportCatalogFolder> children = task.getValue();
            if (children == null || children.isEmpty()) {
                parentItem.getChildren().clear();
            } else {
                parentItem.getChildren().setAll(children.stream().map(this::createFolderItem).toList());
            }
        });

        task.setOnFailed(e -> {
            loadingItems.remove(parentItem);
            Throwable ex = task.getException();
            parentItem.setExpanded(false);
            selectedPathLabel.setText("Failed to expand folder: " + (ex != null ? ex.getMessage() : "unknown error"));
        });

        Thread thread = new Thread(task, "report-catalog-tree");
        thread.setDaemon(true);
        thread.start();
    }

    private void commitSelection() {
        TreeItem<ReportCatalogFolder> selected = treeView.getSelectionModel().getSelectedItem();
        if (selected == null || selected.getValue() == null || selected.getValue().path().isBlank()) {
            return;
        }
        if (activeTargetField != null) {
            activeTargetField.setText(selected.getValue().path());
        }
        if (activeAnchor != null) {
            activeAnchor.requestFocus();
        }
        popup.hide();
    }
}
