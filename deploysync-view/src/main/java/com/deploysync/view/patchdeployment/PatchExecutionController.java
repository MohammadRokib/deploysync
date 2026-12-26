package com.deploysync.view.patchdeployment;

import com.deploysync.model.database.dto.DatabaseCheckResult;
import com.deploysync.model.database.service.DatabaseService;
import com.deploysync.model.reportserver.dto.ReportServerMetadataResult;
import com.deploysync.model.reportserver.service.ReportServerService;
import com.deploysync.model.serversetup.entity.ApplicationServerConfig;
import com.deploysync.model.serversetup.entity.DatabaseServerConfig;
import com.deploysync.model.serversetup.entity.EnvironmentSetup;
import com.deploysync.model.serversetup.entity.ReportServerConfig;
import com.deploysync.model.serversetup.entity.ServerCredentials;
import com.deploysync.model.weblogic.dto.WeblogicMetadataResult;
import com.deploysync.model.weblogic.service.WeblogicService;
import javafx.animation.PauseTransition;
import javafx.beans.binding.BooleanExpression;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.collections.ListChangeListener;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.util.Duration;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.javafx.FontIcon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.context.annotation.Scope;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.List;
import java.util.function.Supplier;

/**
 * Secondary view opened from {@link PatchDeploymentController} to verify server connectivity
 * and prepare a patch folder for an environment.
 */
@Component
@Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
public class PatchExecutionController {
    public static final String FXML_PATH = "/com/deploysync/view/patchdeployment/PatchExecution.fxml";
    private static final Duration SUCCESS_DISMISS_DELAY = Duration.seconds(3);

    private final DatabaseService databaseService;
    private final WeblogicService weblogicService;
    private final ReportServerService reportServerService;
    private final SimpleBooleanProperty checking = new SimpleBooleanProperty(false);

    @FXML private Label environmentLabel;
    @FXML private TextField patchFolderField;
    @FXML private Button browsePatchFolderButton;
    @FXML private VBox connectionStatusBox;

    public PatchExecutionController(DatabaseService databaseService,
                                    WeblogicService weblogicService,
                                    ReportServerService reportServerService) {
        this.databaseService = databaseService;
        this.weblogicService = weblogicService;
        this.reportServerService = reportServerService;
    }

    public BooleanExpression busyProperty() {
        return checking;
    }

    @FXML
    private void initialize() {
        browsePatchFolderButton.disableProperty().bind(checking);

        connectionStatusBox.getChildren().addListener((ListChangeListener<Node>) change -> {
            boolean hasItems = !connectionStatusBox.getChildren().isEmpty();
            connectionStatusBox.setVisible(hasItems);
            connectionStatusBox.setManaged(hasItems);
        });
    }

    /**
     * Binds this view to an environment and immediately runs sequential connectivity checks
     * across Database, Application, and Report servers.
     */
    public void startForEnvironment(EnvironmentSetup environment) {
        environmentLabel.setText("Environment: " + environment.name());
        connectionStatusBox.getChildren().clear();
        checking.set(true);

        List<ServerCheckStep> steps = List.of(
                new ServerCheckStep(
                        "Trying to connect to the Database Server",
                        "Database Server connection successful",
                        "Database Server connection failed",
                        () -> checkDatabase(environment.databaseServer())
                ),
                new ServerCheckStep(
                        "Trying to connect to the Application Server",
                        "Application Server connection successful",
                        "Application Server connection failed",
                        () -> checkApplicationServer(environment.applicationServer())
                ),
                new ServerCheckStep(
                        "Trying to connect to the Report Server",
                        "Report Server connection successful",
                        "Report Server connection failed",
                        () -> checkReportServer(environment.reportServer())
                )
        );

        runCheckStep(steps, 0);
    }

    @FXML
    private void onBrowsePatchFolder() {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle("Select patch folder");

        String currentPath = patchFolderField.getText();
        if (currentPath != null && !currentPath.isBlank()) {
            File currentDir = new File(currentPath.trim());
            if (currentDir.isDirectory()) {
                chooser.setInitialDirectory(currentDir);
            }
        }

        File selected = chooser.showDialog(patchFolderField.getScene().getWindow());
        if (selected != null) {
            patchFolderField.setText(selected.getAbsolutePath());
        }
    }

    private void runCheckStep(List<ServerCheckStep> steps, int index) {
        if (index >= steps.size()) {
            checking.set(false);
            return;
        }

        ServerCheckStep step = steps.get(index);
        StatusRow row = createLoadingRow(step.loadingMessage());
        connectionStatusBox.getChildren().add(row.container());

        Task<CheckOutcome> task = new Task<>() {
            @Override
            protected CheckOutcome call() {
                return step.action().get();
            }
        };

        task.setOnSucceeded(event -> completeStep(steps, index, step, row, task.getValue()));
        task.setOnFailed(event -> {
            Throwable ex = task.getException();
            String reason = ex != null && ex.getMessage() != null ? ex.getMessage() : "Unexpected error";
            completeStep(steps, index, step, row, CheckOutcome.fail(reason));
        });

        Thread worker = new Thread(task, "server-check-" + index);
        worker.setDaemon(true);
        worker.start();
    }

    private void completeStep(List<ServerCheckStep> steps, int index, ServerCheckStep step,
                              StatusRow row, CheckOutcome outcome) {
        if (outcome.success()) {
            markRowSuccess(row, step.successMessage());
            runCheckStep(steps, index + 1);

            PauseTransition delay = new PauseTransition(SUCCESS_DISMISS_DELAY);
            delay.setOnFinished(e -> connectionStatusBox.getChildren().remove(row.container()));
            delay.play();
            return;
        }

        markRowError(row, formatFailureMessage(step.failureMessage(), outcome.errorDetail()));
        runCheckStep(steps, index + 1);
    }

    private StatusRow createLoadingRow(String message) {
        ProgressIndicator spinner = new ProgressIndicator(ProgressIndicator.INDETERMINATE_PROGRESS);
        spinner.getStyleClass().add("connection-spinner");

        StackPane iconSlot = new StackPane(spinner);
        iconSlot.setMinSize(16, 16);
        iconSlot.setPrefSize(16, 16);
        iconSlot.setMaxSize(16, 16);

        Label messageLabel = new Label(message);
        messageLabel.getStyleClass().add("connection-text-loading");
        messageLabel.setWrapText(true);
        messageLabel.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(messageLabel, Priority.ALWAYS);

        FontIcon closeIcon = new FontIcon(MaterialDesignC.CLOSE);
        closeIcon.getStyleClass().add("connection-dismiss-icon");
        Button dismissButton = new Button();
        dismissButton.setGraphic(closeIcon);
        dismissButton.getStyleClass().addAll("flat", "connection-dismiss-button");
        dismissButton.setFocusTraversable(false);
        dismissButton.setVisible(false);
        dismissButton.setManaged(false);

        HBox container = new HBox(8, iconSlot, messageLabel, dismissButton);
        container.setAlignment(Pos.CENTER_LEFT);
        dismissButton.setOnAction(e -> connectionStatusBox.getChildren().remove(container));

        return new StatusRow(container, iconSlot, messageLabel, dismissButton);
    }

    private void markRowSuccess(StatusRow row, String text) {
        setRowIcon(row.iconSlot(), MaterialDesignC.CHECK_CIRCLE_OUTLINE, "connection-icon-success");
        row.messageLabel().setText(text);
        row.messageLabel().getStyleClass().remove("connection-text-loading");
        row.messageLabel().getStyleClass().add("connection-text-success");
    }

    private void markRowError(StatusRow row, String text) {
        setRowIcon(row.iconSlot(), MaterialDesignC.CLOSE_CIRCLE_OUTLINE, "connection-icon-error");
        row.messageLabel().setText(text);
        row.messageLabel().getStyleClass().remove("connection-text-loading");
        row.messageLabel().getStyleClass().add("connection-text-error");
        row.dismissButton().setVisible(true);
        row.dismissButton().setManaged(true);
    }

    private void setRowIcon(StackPane iconSlot, Ikon ikon, String styleClass) {
        FontIcon icon = new FontIcon(ikon);
        icon.getStyleClass().add(styleClass);
        iconSlot.getChildren().setAll(icon);
    }

    private CheckOutcome checkDatabase(DatabaseServerConfig config) {
        if (config == null || !config.hasAnyValue()) {
            return CheckOutcome.fail("Database server is not configured.");
        }
        try {
            ServerCredentials creds = config.connection();
            int port = parsePort(creds.port(), config.type().defaultPort());
            DatabaseCheckResult result = databaseService.checkConnection(
                    config.type(), creds.host(), port, creds.username(), creds.password(), config.serviceName());
            return result.success() ? CheckOutcome.ok() : CheckOutcome.fail(result.message());
        } catch (RuntimeException e) {
            return CheckOutcome.fail(e.getMessage());
        }
    }

    private CheckOutcome checkApplicationServer(ApplicationServerConfig config) {
        if (config == null || !config.hasAnyValue()) {
            return CheckOutcome.fail("Application server is not configured.");
        }
        try {
            ServerCredentials creds = config.connection();
            int port = validateAndParseCredentials(creds, "Application Server");
            WeblogicMetadataResult result = weblogicService.fetchMetadata(
                    creds.host(), port, creds.username(), creds.password());
            return result.success() ? CheckOutcome.ok() : CheckOutcome.fail(result.message());
        } catch (RuntimeException e) {
            return CheckOutcome.fail(e.getMessage());
        }
    }

    private CheckOutcome checkReportServer(ReportServerConfig config) {
        if (config == null || !config.hasAnyValue()) {
            return CheckOutcome.fail("Report server is not configured.");
        }
        try {
            ServerCredentials creds = config.connection();
            int port = validateAndParseCredentials(creds, "Report Server");
            ReportServerMetadataResult result = reportServerService.fetchMetadata(
                    creds.host(), port, creds.username(), creds.password());
            return result.success() ? CheckOutcome.ok() : CheckOutcome.fail(result.message());
        } catch (RuntimeException e) {
            return CheckOutcome.fail(e.getMessage());
        }
    }

    private static int validateAndParseCredentials(ServerCredentials creds, String serverLabel) {
        if (creds.host().isBlank() || creds.username().isBlank()) {
            throw new IllegalArgumentException(serverLabel + " host and username are required.");
        }
        return parsePort(creds.port(), -1);
    }

    private static int parsePort(String rawPort, int defaultPort) {
        if (rawPort == null || rawPort.isBlank()) {
            if (defaultPort > 0) {
                return defaultPort;
            }
            throw new IllegalArgumentException("Port is required.");
        }
        try {
            int port = Integer.parseInt(rawPort.trim());
            if (port < 1 || port > 65535) {
                throw new IllegalArgumentException("Port must be between 1 and 65535.");
            }
            return port;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid port number: " + rawPort);
        }
    }

    private static String formatFailureMessage(String prefix, String detail) {
        if (detail == null || detail.isBlank()) {
            return prefix;
        }
        String singleLine = detail.replaceAll("\\s+", " ").trim();
        return prefix + " — " + singleLine;
    }

    private record ServerCheckStep(
            String loadingMessage,
            String successMessage,
            String failureMessage,
            Supplier<CheckOutcome> action) {
    }

    private record StatusRow(
            HBox container,
            StackPane iconSlot,
            Label messageLabel,
            Button dismissButton) {
    }

    private record CheckOutcome(boolean success, String errorDetail) {
        static CheckOutcome ok() {
            return new CheckOutcome(true, "");
        }

        static CheckOutcome fail(String errorDetail) {
            return new CheckOutcome(false, errorDetail != null ? errorDetail : "");
        }
    }
}
