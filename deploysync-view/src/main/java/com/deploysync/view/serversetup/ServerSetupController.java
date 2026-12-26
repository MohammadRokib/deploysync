package com.deploysync.view.serversetup;

import com.deploysync.model.database.dto.DatabaseCheckResult;
import com.deploysync.model.database.service.DatabaseService;
import com.deploysync.model.reportserver.dto.ReportCatalogFolder;
import com.deploysync.model.reportserver.dto.ReportServerMetadataResult;
import com.deploysync.model.reportserver.service.ReportServerService;
import com.deploysync.model.serversetup.entity.DatabaseServerConfig;
import com.deploysync.model.serversetup.entity.EnvironmentSetup;
import com.deploysync.model.serversetup.entity.ServerCredentials;
import com.deploysync.model.serversetup.service.ServerSetupStore;
import com.deploysync.model.weblogic.dto.WeblogicMetadataResult;
import com.deploysync.model.weblogic.service.WeblogicService;
import com.deploysync.view.shell.ShellModule;
import com.deploysync.view.support.AppIcon;
import com.deploysync.view.support.Popups;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Pos;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;
import org.kordamp.ikonli.materialdesign2.MaterialDesignS;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URL;
import java.util.List;

/**
 * Shell module for viewing, adding, editing, and persisting environment server configurations.
 */
@Component
@Order(5)
public class ServerSetupController implements ShellModule {
    private static final String FXML_PATH = "/com/deploysync/view/serversetup/ServerSetup.fxml";
    private static final String MODAL_FXML_PATH = "/com/deploysync/view/serversetup/ServerSetupModal.fxml";
    private static final String CSS_PATH = "/com/deploysync/view/serversetup/ServerSetup.css";

    private final ServerSetupStore serverSetupStore;
    private final WeblogicService weblogicService;
    private final ReportServerService reportServerService;
    private final DatabaseService databaseService;

    @FXML private Button addEnvironmentButton;
    @FXML private FlowPane environmentGrid;
    @FXML private Label emptyStateLabel;

    public ServerSetupController(ServerSetupStore serverSetupStore,
                                 WeblogicService weblogicService,
                                 ReportServerService reportServerService,
                                 DatabaseService databaseService) {
        this.serverSetupStore = serverSetupStore;
        this.weblogicService = weblogicService;
        this.reportServerService = reportServerService;
        this.databaseService = databaseService;
    }

    @Override public String displayName() { return "Server Setup"; }
    @Override public String fxmlResourcePath() { return FXML_PATH; }
    @Override public Ikon icon() { return MaterialDesignS.SERVER_NETWORK; }

    @FXML
    private void initialize() {
        addEnvironmentButton.setGraphic(new FontIcon(MaterialDesignP.PLUS));
        renderEnvironmentGrid();
    }

    @FXML
    private void onAddEnvironment() {
        openEnvironmentModal(null);
    }

    private void renderEnvironmentGrid() {
        List<EnvironmentSetup> environments = serverSetupStore.list();
        environmentGrid.getChildren().clear();

        boolean empty = environments.isEmpty();
        environmentGrid.setVisible(!empty);
        environmentGrid.setManaged(!empty);
        emptyStateLabel.setVisible(empty);
        emptyStateLabel.setManaged(empty);

        for (EnvironmentSetup env : environments) {
            environmentGrid.getChildren().add(createEnvironmentCard(env));
        }
    }

    private VBox createEnvironmentCard(EnvironmentSetup env) {
        Label title = new Label(env.name());
        title.getStyleClass().add("environment-card-title");
        title.setWrapText(true);

        int configuredCount = env.configuredServerCount();
        String subtitleText = configuredCount == 0
                ? "Click to configure"
                : configuredCount + " / 3 servers configured";
        Label subtitle = new Label(subtitleText);
        subtitle.getStyleClass().add("environment-card-subtitle");

        VBox card = new VBox(6, title, subtitle);
        card.setAlignment(Pos.CENTER);
        card.setPrefSize(200, 120);
        card.setMinSize(180, 110);
        card.getStyleClass().add("environment-card");
        card.setOnMouseClicked(event -> openEnvironmentModal(env));
        return card;
    }

    private void openEnvironmentModal(EnvironmentSetup existing) {
        try {
            URL modalUrl = getClass().getResource(MODAL_FXML_PATH);
            if (modalUrl == null) {
                throw new IllegalStateException("Modal FXML not found: " + MODAL_FXML_PATH);
            }

            FXMLLoader loader = new FXMLLoader(modalUrl);
            Parent root = loader.load();
            ServerSetupModalController modalController = loader.getController();

            Stage modalStage = new Stage();
            Window owner = environmentGrid.getScene() != null ? environmentGrid.getScene().getWindow() : null;
            if (owner != null) {
                modalStage.initOwner(owner);
                modalStage.initModality(Modality.WINDOW_MODAL);
            } else {
                modalStage.initModality(Modality.APPLICATION_MODAL);
            }
            modalStage.getIcons().addAll(
                    AppIcon.render(16), AppIcon.render(32), AppIcon.render(64), AppIcon.render(128)
            );
            modalStage.setTitle(existing == null ? "Add Environment" : existing.name() + " - Server Setup");
            modalStage.setMinWidth(520);
            modalStage.setMinHeight(480);

            Scene modalScene = new Scene(root);
            if (environmentGrid.getScene() != null) {
                modalScene.getStylesheets().addAll(environmentGrid.getScene().getStylesheets());
            }
            URL cssUrl = getClass().getResource(CSS_PATH);
            if (cssUrl != null) {
                modalScene.getStylesheets().add(cssUrl.toExternalForm());
            }
            modalScene.setOnKeyPressed(event -> {
                if (event.getCode() == KeyCode.ESCAPE) {
                    modalStage.close();
                }
            });

            String originalName = existing != null ? existing.name() : null;
            modalController.init(
                    modalStage,
                    existing,
                    candidate -> isDuplicateName(candidate, originalName),
                    this::fetchWeblogicMetadata,
                    this::fetchReportMetadata,
                    this::fetchReportChildFolders,
                    this::checkDatabaseConnection
            );

            modalStage.setScene(modalScene);
            modalStage.showAndWait();

            if (modalController.isDeleted() && originalName != null) {
                serverSetupStore.delete(originalName);
                renderEnvironmentGrid();
                return;
            }

            EnvironmentSetup updated = modalController.getSavedResult();
            if (updated != null) {
                serverSetupStore.save(originalName, updated);
                renderEnvironmentGrid();
            }
        } catch (IOException e) {
            Popups.showError("Failed to open modal", e.getMessage());
        }
    }

    private WeblogicMetadataResult fetchWeblogicMetadata(ServerCredentials credentials) {
        int port;
        try {
            port = Integer.parseInt(credentials.port().trim());
        } catch (NumberFormatException e) {
            return WeblogicMetadataResult.failure("Application Server port must be a valid number.");
        }
        return weblogicService.fetchMetadata(credentials.host(), port, credentials.username(), credentials.password());
    }

    private ReportServerMetadataResult fetchReportMetadata(ServerCredentials credentials) {
        int port;
        try {
            port = Integer.parseInt(credentials.port().trim());
        } catch (NumberFormatException e) {
            return ReportServerMetadataResult.failure("Report Server port must be a valid number.");
        }
        return reportServerService.fetchMetadata(credentials.host(), port, credentials.username(), credentials.password());
    }

    private List<ReportCatalogFolder> fetchReportChildFolders(ServerCredentials credentials, String folderPath) {
        int port = Integer.parseInt(credentials.port().trim());
        return reportServerService.fetchChildFolders(
                credentials.host(), port, credentials.username(), credentials.password(), folderPath);
    }

    private DatabaseCheckResult checkDatabaseConnection(DatabaseServerConfig config) {
        int port;
        try {
            port = Integer.parseInt(config.connection().port().trim());
        } catch (NumberFormatException e) {
            return DatabaseCheckResult.failure("Database port must be a valid number.");
        }
        return databaseService.checkConnection(
                config.type(),
                config.connection().host(),
                port,
                config.connection().username(),
                config.connection().password(),
                config.serviceName()
        );
    }

    private boolean isDuplicateName(String candidateName, String ignoreName) {
        return serverSetupStore.list().stream()
                .map(EnvironmentSetup::name)
                .filter(name -> ignoreName == null || !name.equals(ignoreName))
                .anyMatch(name -> name.equalsIgnoreCase(candidateName));
    }
}
