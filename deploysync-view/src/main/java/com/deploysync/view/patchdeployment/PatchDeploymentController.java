package com.deploysync.view.patchdeployment;

import com.deploysync.model.serversetup.entity.EnvironmentSetup;
import com.deploysync.model.serversetup.service.ServerSetupStore;
import com.deploysync.view.shell.MainShellController;
import com.deploysync.view.shell.ShellModule;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignR;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Shell module for selecting a saved environment and deploying Application, Report, and Database patches.
 */
@Component
@Order(6)
public class PatchDeploymentController implements ShellModule {
    private static final String FXML_PATH = "/com/deploysync/view/patchdeployment/PatchDeployment.fxml";

    private final ServerSetupStore serverSetupStore;
    private final ObjectProvider<MainShellController> mainShellProvider;

    @FXML private FlowPane environmentGrid;
    @FXML private Label emptyStateLabel;

    public PatchDeploymentController(ServerSetupStore serverSetupStore,
                                     ObjectProvider<MainShellController> mainShellProvider) {
        this.serverSetupStore = serverSetupStore;
        this.mainShellProvider = mainShellProvider;
    }

    @Override public String displayName() { return "Patch Deployment"; }
    @Override public String fxmlResourcePath() { return FXML_PATH; }
    @Override public Ikon icon() { return MaterialDesignR.ROCKET_LAUNCH_OUTLINE; }

    @FXML
    private void initialize() {
        renderEnvironmentGrid();
    }

    private void onDeployPatch(EnvironmentSetup env) {
        String tabKey = "patch-execution:" + env.name();
        String tabTitle = "Deploy Patch - " + env.name();
        mainShellProvider.getObject().openSubPage(
                tabKey,
                tabTitle,
                PatchExecutionController.FXML_PATH,
                MaterialDesignR.ROCKET_LAUNCH_OUTLINE,
                PatchExecutionController::busyProperty,
                controller -> controller.startForEnvironment(env)
        );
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
                ? "No servers configured"
                : configuredCount + " / 3 servers configured";
        Label subtitle = new Label(subtitleText);
        subtitle.getStyleClass().add("environment-card-subtitle");

        Button deployButton = new Button("Deploy Patch");
        deployButton.getStyleClass().addAll("accent", "small");
        deployButton.setOnAction(event -> onDeployPatch(env));
        VBox.setMargin(deployButton, new Insets(6, 0, 0, 0));

        VBox card = new VBox(6, title, subtitle, deployButton);
        card.setAlignment(Pos.CENTER);
        card.setPrefSize(210, 140);
        card.setMinSize(190, 130);
        card.getStyleClass().add("environment-card");
        return card;
    }
}
