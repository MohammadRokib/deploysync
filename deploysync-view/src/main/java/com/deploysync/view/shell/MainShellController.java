package com.deploysync.view.shell;

import com.deploysync.view.support.AppIcon;
import com.deploysync.view.support.HostServicesHolder;
import com.deploysync.view.support.SpringFxmlLoader;
import com.deploysync.view.support.ThemeManager;
import com.deploysync.view.support.WindowChrome;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanExpression;
import javafx.fxml.FXML;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.SplitPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.image.ImageView;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignW;
import org.springframework.boot.info.BuildProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

@Component
public class MainShellController {
    private static final String REPO_URL = "https://github.com/MohammadRokib/deploysync";

    private final SpringFxmlLoader fxmlLoader;
    private final ThemeManager themeManager;
    private final HostServicesHolder hostServicesHolder;
    private final BuildProperties buildProperties;
    private final Map<String, ShellModule> modulesByName = new LinkedHashMap<>();
    private final Map<String, Tab> openTabsByKey = new LinkedHashMap<>();

    @FXML private ListView<String> moduleList;
    @FXML private TabPane tabPane;
    @FXML private Button themeToggleButton;
    @FXML private Hyperlink versionLink;
    @FXML private HBox titleBar;
    @FXML private ImageView headerIcon;
    @FXML private Button minimizeButton;
    @FXML private Button maximizeButton;
    @FXML private Button closeButton;

    private final FontIcon maximizeIcon = new FontIcon(MaterialDesignW.WINDOW_MAXIMIZE);
    private WindowChrome windowChrome;

    public MainShellController(SpringFxmlLoader fxmlLoader, ThemeManager themeManager,
                                HostServicesHolder hostServicesHolder, BuildProperties buildProperties,
                                List<ShellModule> modules) {
        this.fxmlLoader = fxmlLoader;
        this.themeManager = themeManager;
        this.hostServicesHolder = hostServicesHolder;
        this.buildProperties = buildProperties;
        for (ShellModule module : modules) {
            modulesByName.put(module.displayName(), module);
        }
    }

    @FXML
    private void initialize() {
        moduleList.getItems().addAll(modulesByName.keySet());
        versionLink.setText("DeploySync v" + buildProperties.getVersion());

        headerIcon.setImage(AppIcon.render(18));
        minimizeButton.setGraphic(new FontIcon(MaterialDesignW.WINDOW_MINIMIZE));
        maximizeButton.setGraphic(maximizeIcon);
        closeButton.setGraphic(new FontIcon(MaterialDesignW.WINDOW_CLOSE));

        titleBar.sceneProperty().flatMap(Scene::windowProperty).subscribe(window -> {
            if (window instanceof Stage stage) {
                windowChrome = WindowChrome.install(stage, titleBar.getScene(), titleBar);
                windowChrome.maximizedProperty().addListener((o, wasMaximized, isMaximized) ->
                        maximizeIcon.setIconCode(isMaximized ? MaterialDesignW.WINDOW_RESTORE : MaterialDesignW.WINDOW_MAXIMIZE));
            }
        });

        themeToggleButton.textProperty().bind(
                Bindings.when(themeManager.darkModeProperty()).then("Light Mode").otherwise("Dark Mode"));

        moduleList.setOnKeyPressed(event -> {
            if (event.getCode() == KeyCode.ENTER) {
                openOrFocusModule(moduleList.getSelectionModel().getSelectedItem());
            }
        });

        moduleList.setCellFactory(list -> {
            ListCell<String> cell = new ListCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    if (empty || item == null) {
                        setText(null);
                        setGraphic(null);
                    } else {
                        setText(item);
                        ShellModule module = modulesByName.get(item);
                        setGraphic(module != null ? new FontIcon(module.icon()) : null);
                    }
                }
            };
            cell.setOnMouseClicked(event -> {
                if (!cell.isEmpty()) {
                    openOrFocusModule(cell.getItem());
                }
            });
            return cell;
        });

        tabPane.getSelectionModel().selectedItemProperty().addListener((obs, oldTab, newTab) -> {
            if (newTab != null && newTab.getUserData() instanceof String key && modulesByName.containsKey(key)) {
                moduleList.getSelectionModel().select(key);
            } else {
                moduleList.getSelectionModel().clearSelection();
            }
        });

        SplitPane.setResizableWithParent(moduleList, false);
    }

    /**
     * Opens or focuses a tab for a secondary view that is not listed in the left navigation sidebar.
     */
    public <C> void openSubPage(String tabKey, String title, String fxmlResourcePath, Ikon icon,
                                Function<C, BooleanExpression> busyExtractor, Consumer<C> controllerInitializer) {
        openTab(tabKey, title, fxmlResourcePath, icon, busyExtractor, controllerInitializer);
    }

    @FXML
    private void onToggleTheme() {
        themeManager.toggle();
    }

    @FXML
    private void onOpenRepo() {
        hostServicesHolder.openUrl(REPO_URL);
    }

    @FXML
    private void onMinimize() {
        ((Stage) titleBar.getScene().getWindow()).setIconified(true);
    }

    @FXML
    private void onMaximizeRestore() {
        windowChrome.toggleMaximize();
    }

    @FXML
    private void onClose() {
        ((Stage) titleBar.getScene().getWindow()).close();
    }

    private void openOrFocusModule(String moduleName) {
        if (moduleName == null) {
            return;
        }

        ShellModule module = modulesByName.get(moduleName);
        if (module == null) {
            throw new IllegalArgumentException("Unknown module: " + moduleName);
        }

        openTab(moduleName, moduleName, module.fxmlResourcePath(), module.icon(),
                controller -> module.busyProperty(), null);
    }

    private <C> void openTab(String tabKey, String title, String fxmlResourcePath, Ikon icon,
                             Function<C, BooleanExpression> busyExtractor, Consumer<C> controllerInitializer) {
        if (tabKey == null) {
            return;
        }

        Tab existing = openTabsByKey.get(tabKey);
        if (existing != null) {
            selectWithoutFeedback(existing);
            return;
        }

        try {
            SpringFxmlLoader.LoadedView<C> loaded = fxmlLoader.loadView(fxmlResourcePath);
            C controller = loaded.controller();
            if (controllerInitializer != null) {
                controllerInitializer.accept(controller);
            }

            Parent view = wrapInScrollPaneIfNeeded(loaded.view());

            Tab tab = new Tab(title, view);
            tab.setUserData(tabKey);
            tab.setGraphic(new FontIcon(icon));
            BooleanExpression busy = busyExtractor != null ? busyExtractor.apply(controller) : null;
            if (busy != null) {
                tab.closableProperty().bind(busy.not());
            }
            tab.setOnClosed(e -> openTabsByKey.remove(tabKey));

            openTabsByKey.put(tabKey, tab);
            tabPane.getTabs().add(tab);
            selectWithoutFeedback(tab);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load view: " + fxmlResourcePath, e);
        }
    }

    private Parent wrapInScrollPaneIfNeeded(Parent view) {
        if (view instanceof VBox) {
            ScrollPane sp = new ScrollPane(view);
            sp.setFitToWidth(true);
            sp.getStyleClass().add("edge-to-edge");
            return sp;
        }
        return view;
    }

    private void selectWithoutFeedback(Tab tab) {
        if (tabPane.getSelectionModel().getSelectedItem() != tab) {
            tabPane.getSelectionModel().select(tab);
        }
    }
}
