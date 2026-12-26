package com.deploysync.view.serversetup;

import com.deploysync.model.database.dto.DatabaseCheckResult;
import com.deploysync.model.database.dto.DatabaseType;
import com.deploysync.model.reportserver.dto.ReportCatalogFolder;
import com.deploysync.model.reportserver.dto.ReportDataSourceInfo;
import com.deploysync.model.reportserver.dto.ReportServerMetadataResult;
import com.deploysync.model.serversetup.entity.ApplicationServerConfig;
import com.deploysync.model.serversetup.entity.DatabaseServerConfig;
import com.deploysync.model.serversetup.entity.EnvironmentSetup;
import com.deploysync.model.serversetup.entity.ReportServerConfig;
import com.deploysync.model.serversetup.entity.ServerCredentials;
import com.deploysync.model.weblogic.dto.WeblogicDeploymentInfo;
import com.deploysync.model.weblogic.dto.WeblogicMetadataResult;
import com.deploysync.view.support.Popups;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Controller for the environment add/edit modal containing Application, Report, and Database server blocks.
 */
public class ServerSetupModalController {
    @FXML private Label modalTitleLabel;
    @FXML private TextField environmentNameField;
    @FXML private Button deleteButton;

    // Application Server
    @FXML private CommonServerFieldsController appCommonFieldsController;
    @FXML private Button fetchWeblogicButton;
    @FXML private Label weblogicFetchStatusLabel;
    @FXML private ComboBox<String> appNameCombo;
    @FXML private ComboBox<String> targetServerCombo;
    @FXML private ComboBox<String> masterFilePathCombo;

    // Report Server
    @FXML private CommonServerFieldsController reportCommonFieldsController;
    @FXML private Button fetchReportServerButton;
    @FXML private Label reportFetchStatusLabel;
    @FXML private ComboBox<String> reportDataSourceCombo;
    @FXML private HBox reportModelPathBox;
    @FXML private TextField reportModelPathField;
    @FXML private Button reportModelTreeButton;
    @FXML private HBox reportPathBox;
    @FXML private TextField reportPathField;
    @FXML private Button reportPathTreeButton;

    // Database Server
    @FXML private ComboBox<DatabaseType> dbTypeCombo;
    @FXML private CommonServerFieldsController dbCommonFieldsController;
    @FXML private Label dbServiceNameLabel;
    @FXML private TextField dbServiceNameField;
    @FXML private Label dbPreviewLabel;
    @FXML private Label dbCheckStatusLabel;
    @FXML private Button checkDbButton;

    private final BooleanProperty fetchingWeblogic = new SimpleBooleanProperty(false);
    private final BooleanProperty fetchingReportServer = new SimpleBooleanProperty(false);
    private final BooleanProperty checkingDb = new SimpleBooleanProperty(false);
    private final BooleanProperty reportTreeReady = new SimpleBooleanProperty(false);
    private final Map<String, WeblogicDeploymentInfo> deploymentsByName = new LinkedHashMap<>();
    private final Map<String, ReportDataSourceInfo> reportDataSourcesByName = new LinkedHashMap<>();
    private final ReportCatalogTreeDropdown reportTreeDropdown = new ReportCatalogTreeDropdown();

    private Stage stage;
    private Predicate<String> duplicateNameCheck = name -> false;
    private Function<ServerCredentials, WeblogicMetadataResult> weblogicMetadataFetcher =
            creds -> WeblogicMetadataResult.failure("WebLogic discovery service is unavailable.");
    private Function<ServerCredentials, ReportServerMetadataResult> reportMetadataFetcher =
            creds -> ReportServerMetadataResult.failure("Report Server discovery service is unavailable.");
    private BiFunction<ServerCredentials, String, List<ReportCatalogFolder>> reportFolderFetcher =
            (creds, path) -> List.of();
    private Function<DatabaseServerConfig, DatabaseCheckResult> dbConnectionChecker =
            config -> DatabaseCheckResult.failure("Database service is unavailable.");
    private boolean updatingCombos;
    private EnvironmentSetup savedResult;
    private boolean deleted;

    @FXML
    private void initialize() {
        appCommonFieldsController.configureLabels(
                "Console Username", "Console Password",
                "e.g. 192.168.10.33", "e.g. 7001", "e.g. weblogic"
        );
        reportCommonFieldsController.configureLabels(
                "Username", "Password",
                "e.g. 192.168.10.33", "e.g. 9502", "e.g. weblogic"
        );
        dbCommonFieldsController.configureLabels(
                "User", "Password",
                "e.g. 172.17.0.1", "e.g. 1521", "e.g. icbdb"
        );

        dbTypeCombo.getItems().setAll(DatabaseType.values());
        dbTypeCombo.setValue(DatabaseType.ORACLE);
        dbTypeCombo.valueProperty().addListener((obs, oldType, newType) -> {
            DatabaseType resolved = newType != null ? newType : DatabaseType.ORACLE;
            dbServiceNameLabel.setText(resolved.databaseLabel());
            dbServiceNameField.setPromptText(resolved.databaseHint());
            clearStatus(dbCheckStatusLabel);
        });

        fetchWeblogicButton.disableProperty().bind(
                missingCredentialsBinding(appCommonFieldsController, fetchingWeblogic));
        fetchReportServerButton.disableProperty().bind(
                missingCredentialsBinding(reportCommonFieldsController, fetchingReportServer));
        checkDbButton.disableProperty().bind(
                missingCredentialsBinding(dbCommonFieldsController, checkingDb)
                        .or(Bindings.createBooleanBinding(
                                () -> dbServiceNameField.getText().trim().isEmpty(),
                                dbServiceNameField.textProperty())));

        reportDataSourceCombo.setCellFactory(listView -> new ListCell<>() {
            @Override
            protected void updateItem(String item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                } else {
                    ReportDataSourceInfo info = reportDataSourcesByName.get(item);
                    setText(info != null ? info.displayLabel() : item);
                }
            }
        });

        reportModelTreeButton.setGraphic(new FontIcon(MaterialDesignC.CHEVRON_DOWN));
        reportPathTreeButton.setGraphic(new FontIcon(MaterialDesignC.CHEVRON_DOWN));
        reportModelTreeButton.setTooltip(new Tooltip("Select Model directory from Report Server tree"));
        reportPathTreeButton.setTooltip(new Tooltip("Select Report directory from Report Server tree"));
        reportModelTreeButton.disableProperty().bind(reportTreeReady.not());
        reportPathTreeButton.disableProperty().bind(reportTreeReady.not());

        appNameCombo.valueProperty().addListener((obs, oldValue, newValue) -> {
            if (updatingCombos || newValue == null) {
                return;
            }
            WeblogicDeploymentInfo deployment = deploymentsByName.get(newValue.trim());
            if (deployment == null) {
                return;
            }
            updatingCombos = true;
            try {
                if (!deployment.targets().isEmpty()) {
                    setComboText(targetServerCombo, deployment.targets().getFirst());
                }
                if (!deployment.masterFilePath().isBlank()) {
                    setComboText(masterFilePathCombo, deployment.masterFilePath());
                }
            } finally {
                updatingCombos = false;
            }
        });

        dbPreviewLabel.textProperty().bind(Bindings.createStringBinding(() -> {
            DatabaseType type = selectedDatabaseType();
            String defaultPort = String.valueOf(type.defaultPort());
            String host = dbCommonFieldsController.hostProperty().get().trim();
            String port = dbCommonFieldsController.portProperty().get().trim();
            String user = dbCommonFieldsController.usernameProperty().get().trim();
            String service = dbServiceNameField.getText().trim();
            if (host.isEmpty() && port.isEmpty() && user.isEmpty() && service.isEmpty()) {
                return "Preview: user@host:" + defaultPort + "/serviceName";
            }
            return "Preview: "
                    + (user.isEmpty() ? "<user>" : user) + "@"
                    + (host.isEmpty() ? "<host>" : host) + ":"
                    + (port.isEmpty() ? defaultPort : port) + "/"
                    + (service.isEmpty() ? "<service>" : service);
        },
                dbTypeCombo.valueProperty(),
                dbCommonFieldsController.hostProperty(),
                dbCommonFieldsController.portProperty(),
                dbCommonFieldsController.usernameProperty(),
                dbServiceNameField.textProperty()));

        clearOnCredentialChange(appCommonFieldsController, weblogicFetchStatusLabel);
        clearOnCredentialChange(reportCommonFieldsController, reportFetchStatusLabel);
        clearOnCredentialChange(dbCommonFieldsController, dbCheckStatusLabel);
        dbServiceNameField.textProperty().addListener((o, ov, nv) -> clearStatus(dbCheckStatusLabel));
    }

    public void init(Stage stage,
                     EnvironmentSetup existing,
                     Predicate<String> duplicateNameCheck,
                     Function<ServerCredentials, WeblogicMetadataResult> weblogicMetadataFetcher,
                     Function<ServerCredentials, ReportServerMetadataResult> reportMetadataFetcher,
                     BiFunction<ServerCredentials, String, List<ReportCatalogFolder>> reportFolderFetcher,
                     Function<DatabaseServerConfig, DatabaseCheckResult> dbConnectionChecker) {
        this.stage = stage;
        this.duplicateNameCheck = duplicateNameCheck != null ? duplicateNameCheck : name -> false;
        if (weblogicMetadataFetcher != null) {
            this.weblogicMetadataFetcher = weblogicMetadataFetcher;
        }
        if (reportMetadataFetcher != null) {
            this.reportMetadataFetcher = reportMetadataFetcher;
        }
        if (reportFolderFetcher != null) {
            this.reportFolderFetcher = reportFolderFetcher;
        }
        if (dbConnectionChecker != null) {
            this.dbConnectionChecker = dbConnectionChecker;
        }

        stage.setOnHidden(e -> reportTreeDropdown.hide());

        boolean isEdit = existing != null;
        modalTitleLabel.setText(isEdit ? "Edit Environment" : "Add Environment");
        deleteButton.setVisible(isEdit);
        deleteButton.setManaged(isEdit);

        EnvironmentSetup source = isEdit ? existing : EnvironmentSetup.empty("");
        environmentNameField.setText(source.name());

        appCommonFieldsController.setCredentials(source.applicationServer().connection());
        reportCommonFieldsController.setCredentials(source.reportServer().connection());
        dbCommonFieldsController.setCredentials(source.databaseServer().connection());
        dbTypeCombo.setValue(source.databaseServer().type());

        updatingCombos = true;
        try {
            setComboText(appNameCombo, source.applicationServer().applicationName());
            setComboText(targetServerCombo, source.applicationServer().targetServer());
            setComboText(masterFilePathCombo, source.applicationServer().masterFilePath());
            setComboText(reportDataSourceCombo, source.reportServer().dataSource());
        } finally {
            updatingCombos = false;
        }

        reportModelPathField.setText(source.reportServer().modelPath());
        reportPathField.setText(source.reportServer().reportPath());
        dbServiceNameField.setText(source.databaseServer().serviceName());
        clearStatus(weblogicFetchStatusLabel);
        clearStatus(reportFetchStatusLabel);
        clearStatus(dbCheckStatusLabel);
    }

    public EnvironmentSetup getSavedResult() {
        return savedResult;
    }

    public boolean isDeleted() {
        return deleted;
    }

    @FXML
    private void onFetchWeblogic() {
        if (!appCommonFieldsController.isPortValidOrBlank()) {
            setStatus(weblogicFetchStatusLabel, "status-error",
                    "Application Server port must be between 1 and 65535.");
            return;
        }

        ServerCredentials credentials = appCommonFieldsController.getCredentials();
        fetchingWeblogic.set(true);
        setStatus(weblogicFetchStatusLabel, "text-muted", "Loading from WebLogic...");

        Task<WeblogicMetadataResult> task = new Task<>() {
            @Override
            protected WeblogicMetadataResult call() {
                return weblogicMetadataFetcher.apply(credentials);
            }
        };

        task.setOnSucceeded(event -> {
            fetchingWeblogic.set(false);
            applyWeblogicMetadata(task.getValue());
        });
        task.setOnFailed(event -> {
            fetchingWeblogic.set(false);
            Throwable ex = task.getException();
            setStatus(weblogicFetchStatusLabel, "status-error",
                    "Failed to load: " + (ex != null ? ex.getMessage() : "unknown error"));
        });

        Thread thread = new Thread(task, "weblogic-discovery");
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void onFetchReportServer() {
        if (!reportCommonFieldsController.isPortValidOrBlank()) {
            setStatus(reportFetchStatusLabel, "status-error",
                    "Report Server port must be between 1 and 65535.");
            return;
        }

        reportTreeDropdown.hide();
        ServerCredentials credentials = reportCommonFieldsController.getCredentials();
        fetchingReportServer.set(true);
        setStatus(reportFetchStatusLabel, "text-muted", "Loading from Report Server...");

        Task<ReportServerMetadataResult> task = new Task<>() {
            @Override
            protected ReportServerMetadataResult call() {
                return reportMetadataFetcher.apply(credentials);
            }
        };

        task.setOnSucceeded(event -> {
            fetchingReportServer.set(false);
            applyReportMetadata(task.getValue(), credentials);
        });
        task.setOnFailed(event -> {
            fetchingReportServer.set(false);
            reportTreeReady.set(false);
            reportTreeDropdown.clear();
            Throwable ex = task.getException();
            setStatus(reportFetchStatusLabel, "status-error",
                    "Failed to load: " + (ex != null ? ex.getMessage() : "unknown error"));
        });

        Thread thread = new Thread(task, "reportserver-discovery");
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void onCheckDatabaseConnection() {
        if (!dbCommonFieldsController.isPortValidOrBlank()) {
            setStatus(dbCheckStatusLabel, "status-error", "Database port must be between 1 and 65535.");
            return;
        }

        DatabaseServerConfig config = new DatabaseServerConfig(
                selectedDatabaseType(),
                dbCommonFieldsController.getCredentials(),
                dbServiceNameField.getText()
        );
        checkingDb.set(true);
        setStatus(dbCheckStatusLabel, "text-muted", "Checking connection...");

        Task<DatabaseCheckResult> task = new Task<>() {
            @Override
            protected DatabaseCheckResult call() {
                return dbConnectionChecker.apply(config);
            }
        };

        task.setOnSucceeded(event -> {
            checkingDb.set(false);
            DatabaseCheckResult result = task.getValue();
            if (result == null) {
                setStatus(dbCheckStatusLabel, "status-error", "Database check failed.");
            } else {
                setStatus(dbCheckStatusLabel, result.success() ? "status-success" : "status-error", result.message());
            }
        });
        task.setOnFailed(event -> {
            checkingDb.set(false);
            Throwable ex = task.getException();
            setStatus(dbCheckStatusLabel, "status-error",
                    "Check failed: " + (ex != null ? ex.getMessage() : "unknown error"));
        });

        Thread thread = new Thread(task, "db-connection-check");
        thread.setDaemon(true);
        thread.start();
    }

    @FXML
    private void onToggleModelTree() {
        reportTreeDropdown.toggle(reportModelPathBox, reportModelPathField);
    }

    @FXML
    private void onToggleReportTree() {
        reportTreeDropdown.toggle(reportPathBox, reportPathField);
    }

    @FXML
    private void onBrowseMasterFile() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Select master .ear file");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("EAR files", "*.ear"));
        File selected = chooser.showOpenDialog(stage);
        if (selected != null) {
            setComboText(masterFilePathCombo, selected.getAbsolutePath());
        }
    }

    @FXML
    private void onSave() {
        String name = environmentNameField.getText().trim();
        if (name.isBlank()) {
            Popups.showError("Environment name required", "Enter a name for the environment before saving.");
            environmentNameField.requestFocus();
            return;
        }
        if (duplicateNameCheck.test(name)) {
            Popups.showError("Duplicate environment", "An environment named '" + name + "' already exists.");
            environmentNameField.requestFocus();
            return;
        }
        if (!validatePort(appCommonFieldsController, "Application Server")
                || !validatePort(reportCommonFieldsController, "Report Server")
                || !validatePort(dbCommonFieldsController, "Database Server")) {
            return;
        }

        reportTreeDropdown.hide();
        savedResult = new EnvironmentSetup(
                name,
                new ApplicationServerConfig(
                        appCommonFieldsController.getCredentials(),
                        readComboText(appNameCombo),
                        readComboText(targetServerCombo),
                        readComboText(masterFilePathCombo)
                ),
                new ReportServerConfig(
                        reportCommonFieldsController.getCredentials(),
                        readComboText(reportDataSourceCombo),
                        reportModelPathField.getText(),
                        reportPathField.getText()
                ),
                new DatabaseServerConfig(
                        selectedDatabaseType(),
                        dbCommonFieldsController.getCredentials(),
                        dbServiceNameField.getText()
                )
        );
        stage.close();
    }

    @FXML
    private void onDelete() {
        reportTreeDropdown.hide();
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.initOwner(stage);
        confirm.setTitle("Delete environment");
        confirm.setHeaderText("Delete '" + environmentNameField.getText().trim() + "'?");
        confirm.setContentText("This will permanently remove the environment from environments.json.");
        if (confirm.showAndWait().filter(btn -> btn == ButtonType.OK).isPresent()) {
            deleted = true;
            stage.close();
        }
    }

    @FXML
    private void onCancel() {
        reportTreeDropdown.hide();
        stage.close();
    }

    private void applyWeblogicMetadata(WeblogicMetadataResult result) {
        if (result == null || !result.success()) {
            setStatus(weblogicFetchStatusLabel, "status-error",
                    result != null ? result.message() : "Failed to query WebLogic.");
            return;
        }

        deploymentsByName.clear();
        Set<String> appNames = new LinkedHashSet<>();
        Set<String> masterPaths = new LinkedHashSet<>();

        for (WeblogicDeploymentInfo deployment : result.deployments()) {
            deploymentsByName.put(deployment.name(), deployment);
            appNames.add(deployment.name());
            if (!deployment.masterFilePath().isBlank()) {
                masterPaths.add(deployment.masterFilePath());
            }
        }

        String currentApp = readComboText(appNameCombo);
        String currentTarget = readComboText(targetServerCombo);
        String currentMasterPath = readComboText(masterFilePathCombo);

        updatingCombos = true;
        try {
            replaceComboItems(appNameCombo, List.copyOf(appNames), currentApp);
            replaceComboItems(targetServerCombo, result.targetServers(), currentTarget);
            replaceComboItems(masterFilePathCombo, List.copyOf(masterPaths), currentMasterPath);

            WeblogicDeploymentInfo matched = deploymentsByName.get(currentApp);
            if (matched != null) {
                if (currentTarget.isEmpty() && !matched.targets().isEmpty()) {
                    setComboText(targetServerCombo, matched.targets().getFirst());
                }
                if (currentMasterPath.isEmpty() && !matched.masterFilePath().isBlank()) {
                    setComboText(masterFilePathCombo, matched.masterFilePath());
                }
            }
        } finally {
            updatingCombos = false;
        }

        setStatus(weblogicFetchStatusLabel, "text-muted", result.message());
    }

    private void applyReportMetadata(ReportServerMetadataResult result, ServerCredentials credentials) {
        if (result == null || !result.success()) {
            reportTreeReady.set(false);
            reportTreeDropdown.clear();
            setStatus(reportFetchStatusLabel, "status-error",
                    result != null ? result.message() : "Failed to query Report Server.");
            return;
        }

        reportDataSourcesByName.clear();
        for (ReportDataSourceInfo info : result.dataSources()) {
            reportDataSourcesByName.put(info.name(), info);
        }

        String currentDataSource = readComboText(reportDataSourceCombo);
        updatingCombos = true;
        try {
            replaceComboItems(reportDataSourceCombo, List.copyOf(reportDataSourcesByName.keySet()), currentDataSource);
        } finally {
            updatingCombos = false;
        }

        reportTreeDropdown.setRoots(
                result.rootFolders(),
                folderPath -> reportFolderFetcher.apply(credentials, folderPath)
        );
        reportTreeReady.set(!result.rootFolders().isEmpty());
        setStatus(reportFetchStatusLabel, "text-muted", result.message());
    }

    private DatabaseType selectedDatabaseType() {
        DatabaseType selected = dbTypeCombo.getValue();
        return selected != null ? selected : DatabaseType.ORACLE;
    }

    private void clearOnCredentialChange(CommonServerFieldsController fields, Label targetLabel) {
        fields.hostProperty().addListener((o, ov, nv) -> clearStatus(targetLabel));
        fields.portProperty().addListener((o, ov, nv) -> clearStatus(targetLabel));
        fields.usernameProperty().addListener((o, ov, nv) -> clearStatus(targetLabel));
        fields.passwordProperty().addListener((o, ov, nv) -> clearStatus(targetLabel));
    }

    private void setStatus(Label label, String activeClass, String message) {
        label.getStyleClass().removeAll("text-muted", "status-success", "status-error");
        label.getStyleClass().add(activeClass);
        label.setText(message);
    }

    private void clearStatus(Label label) {
        setStatus(label, "text-muted", "");
    }

    private BooleanBinding missingCredentialsBinding(CommonServerFieldsController fields, BooleanProperty busy) {
        return Bindings.createBooleanBinding(() ->
                        busy.get()
                                || fields.hostProperty().get().trim().isEmpty()
                                || fields.portProperty().get().trim().isEmpty()
                                || fields.usernameProperty().get().trim().isEmpty()
                                || fields.passwordProperty().get().isEmpty(),
                busy,
                fields.hostProperty(),
                fields.portProperty(),
                fields.usernameProperty(),
                fields.passwordProperty()
        );
    }

    private boolean validatePort(CommonServerFieldsController fields, String serverLabel) {
        if (!fields.isPortValidOrBlank()) {
            Popups.showError("Invalid port", serverLabel + " port must be a number between 1 and 65535.");
            return false;
        }
        return true;
    }

    private void replaceComboItems(ComboBox<String> combo, List<String> items, String preservedText) {
        combo.getItems().setAll(items);
        setComboText(combo, preservedText);
    }

    private String readComboText(ComboBox<String> combo) {
        String editorText = combo.getEditor() != null ? combo.getEditor().getText() : null;
        String raw = editorText != null ? editorText : combo.getValue();
        return raw != null ? raw.trim() : "";
    }

    private void setComboText(ComboBox<String> combo, String text) {
        String safe = text != null ? text : "";
        combo.setValue(safe);
        if (combo.getEditor() != null) {
            combo.getEditor().setText(safe);
        }
    }
}
