package com.deploysync.view.serversetup;

import com.deploysync.model.serversetup.entity.ServerCredentials;
import javafx.beans.property.StringProperty;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;

/**
 * Controller for the shared Host/Port/Username/Password fields inside each server card.
 */
public class CommonServerFieldsController {
    @FXML private Label usernameLabel;
    @FXML private Label passwordLabel;
    @FXML private TextField hostField;
    @FXML private TextField portField;
    @FXML private TextField usernameField;
    @FXML private PasswordField passwordField;

    public void configureLabels(String usernameLabelText, String passwordLabelText,
                                String hostHint, String portHint, String usernameHint) {
        usernameLabel.setText(usernameLabelText);
        passwordLabel.setText(passwordLabelText);
        hostField.setPromptText(hostHint);
        portField.setPromptText(portHint);
        usernameField.setPromptText(usernameHint);
    }

    public void setCredentials(ServerCredentials credentials) {
        ServerCredentials safe = credentials != null ? credentials : ServerCredentials.empty();
        hostField.setText(safe.host());
        portField.setText(safe.port());
        usernameField.setText(safe.username());
        passwordField.setText(safe.password());
    }

    public ServerCredentials getCredentials() {
        return new ServerCredentials(
                hostField.getText(),
                portField.getText(),
                usernameField.getText(),
                passwordField.getText()
        );
    }

    public boolean isPortValidOrBlank() {
        String raw = portField.getText().trim();
        if (raw.isEmpty()) {
            return true;
        }
        try {
            int port = Integer.parseInt(raw);
            return port >= 1 && port <= 65535;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    public StringProperty hostProperty() { return hostField.textProperty(); }
    public StringProperty portProperty() { return portField.textProperty(); }
    public StringProperty usernameProperty() { return usernameField.textProperty(); }
    public StringProperty passwordProperty() { return passwordField.textProperty(); }
}
