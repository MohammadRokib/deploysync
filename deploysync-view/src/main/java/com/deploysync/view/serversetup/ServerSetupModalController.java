package com.deploysync.view.serversetup;

import com.deploysync.model.serversetup.entity.ApplicationServerConfig;
import com.deploysync.model.serversetup.entity.DatabaseServerConfig;
import com.deploysync.model.serversetup.entity.EnvironmentSetup;
import com.deploysync.model.serversetup.entity.ReportServerConfig;
import com.deploysync.model.serversetup.entity.ServerCredentials;
import com.deploysync.model.weblogic.dto.WeblogicDeploymentInfo;
import com.deploysync.model.weblogic.dto.WeblogicMetadataResult;
import com.deploysync.view.support.Popups;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Controller for the environment add/edit modal containing Application, Report, and Database server blocks.
 */
public class ServerSetupModalController {
    @FXML private Label modalTitleLabel;
    @FXML private TextField environmentNameField;
    @FXML private Button deleteButton;

    @FXML private CommonServerFieldsController appCommonFieldsController;
    @FXML private Button fetchWeblogicButton;
    @FXML private Label weblogicFetchStatusLabel;
    @FXML private ComboBox<String> appNameCombo;
    @FXML private ComboBox<String> targetServerCombo;
    @FXML private ComboBox<String> masterFilePathCombo;

    @FXML private CommonServerFieldsController reportCommonFieldsController;
    @FXML private TextField reportPathField;

    @FXML private CommonServerFieldsController dbCommonFieldsController;
    @FXML private TextField dbServiceNameField;
    @FXML private Label dbPreviewLabel;

    private final BooleanProperty fetchingWeblogic = new SimpleBooleanProperty(false);
    private final Map<String, WeblogicDeploymentInfo> deploymentsByName = new LinkedHashMap<>();

    private Stage stage;
    private Predicate<String> duplicateNameCheck = name -> false;
    private Function<ServerCredentials, WeblogicMetadataResult> weblogicMetadataFetcher =
            creds -> WeblogicMetadataResult.failure("WebLogic discovery service is unavailable.");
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
                "e.g. 192.168.10.34", "e.g. 9002", "e.g. weblogic"
        );
        dbCommonFieldsController.configureLabels(
                "User", "Password",
                "e.g. 172.17.0.1", "e.g. 1521", "e.g. icbdb"
        );

        fetchWeblogicButton.disableProperty().bind(Bindings.createBooleanBinding(() ->
                        fetchingWeblogic.get()
                                || appCommonFieldsController.hostProperty().get().trim().isEmpty()
                                || appCommonFieldsController.portProperty().get().trim().isEmpty()
                                || appCommonFieldsController.usernameProperty().get().trim().isEmpty()
                                || appCommonFieldsController.passwordProperty().get().isEmpty(),
                fetchingWeblogic,
                appCommonFieldsController.hostProperty(),
                appCommonFieldsController.portProperty(),
                appCommonFieldsController.usernameProperty(),
                appCommonFieldsController.passwordProperty()
        ));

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
            String host = dbCommonFieldsController.hostProperty().get().trim();
            String port = dbCommonFieldsController.portProperty().get().trim();
            String user = dbCommonFieldsController.usernameProperty().get().trim();
            String service = dbServiceNameField.getText().trim();
            if (host.isEmpty() && port.isEmpty() && user.isEmpty() && service.isEmpty()) {
                return "Preview: user@host:1521/serviceName";
            }
            return "Preview: "
                    + (user.isEmpty() ? "<user>" : user) + "@"
                    + (host.isEmpty() ? "<host>" : host) + ":"
                    + (port.isEmpty() ? "1521" : port) + "/"
                    + (service.isEmpty() ? "<service>" : service);
        },
                dbCommonFieldsController.hostProperty(),
                dbCommonFieldsController.portProperty(),
                dbCommonFieldsController.usernameProperty(),
                dbServiceNameField.textProperty()));
    }

    public void init(Stage stage,
                     EnvironmentSetup existing,
                     Predicate<String> duplicateNameCheck,
                     Function<ServerCredentials, WeblogicMetadataResult> weblogicMetadataFetcher) {
        this.stage = stage;
        this.duplicateNameCheck = duplicateNameCheck != null ? duplicateNameCheck : name -> false;
        if (weblogicMetadataFetcher != null) {
            this.weblogicMetadataFetcher = weblogicMetadataFetcher;
        }

        boolean isEdit = existing != null;
        modalTitleLabel.setText(isEdit ? "Edit Environment" : "Add Environment");
        deleteButton.setVisible(isEdit);
        deleteButton.setManaged(isEdit);

        EnvironmentSetup source = isEdit ? existing : EnvironmentSetup.empty("");
        environmentNameField.setText(source.name());

        appCommonFieldsController.setCredentials(source.applicationServer().connection());
        updatingCombos = true;
        try {
            setComboText(appNameCombo, source.applicationServer().applicationName());
            setComboText(targetServerCombo, source.applicationServer().targetServer());
            setComboText(masterFilePathCombo, source.applicationServer().masterFilePath());
        } finally {
            updatingCombos = false;
        }

        reportCommonFieldsController.setCredentials(source.reportServer().connection());
        reportPathField.setText(source.reportServer().reportPath());

        dbCommonFieldsController.setCredentials(source.databaseServer().connection());
        dbServiceNameField.setText(source.databaseServer().serviceName());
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
            weblogicFetchStatusLabel.setText("Application Server port must be between 1 and 65535.");
            return;
        }

        ServerCredentials credentials = appCommonFieldsController.getCredentials();
        fetchingWeblogic.set(true);
        weblogicFetchStatusLabel.setText("Loading from WebLogic...");

        Task<WeblogicMetadataResult> task = new Task<>() {
            @Override
            protected WeblogicMetadataResult call() {
                return weblogicMetadataFetcher.apply(credentials);
            }
        };

        task.setOnSucceeded(event -> {
            fetchingWeblogic.set(false);
            applyMetadataResult(task.getValue());
        });
        task.setOnFailed(event -> {
            fetchingWeblogic.set(false);
            Throwable ex = task.getException();
            weblogicFetchStatusLabel.setText("Failed to load: " + (ex != null ? ex.getMessage() : "unknown error"));
        });

        Thread thread = new Thread(task, "weblogic-discovery");
        thread.setDaemon(true);
        thread.start();
    }

    private void applyMetadataResult(WeblogicMetadataResult result) {
        if (result == null || !result.success()) {
            weblogicFetchStatusLabel.setText(result != null ? result.message() : "Failed to query WebLogic.");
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

        weblogicFetchStatusLabel.setText(result.message());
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
    private void onBrowseReportPath() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select report folder");
        File selected = chooser.showDialog(stage);
        if (selected != null) {
            reportPathField.setText(selected.getAbsolutePath());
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
                        reportPathField.getText()
                ),
                new DatabaseServerConfig(
                        dbCommonFieldsController.getCredentials(),
                        dbServiceNameField.getText()
                )
        );
        stage.close();
    }

    @FXML
    private void onDelete() {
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
        stage.close();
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
