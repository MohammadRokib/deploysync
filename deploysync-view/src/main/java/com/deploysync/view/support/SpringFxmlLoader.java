package com.deploysync.view.support;

import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URL;

@Component
public class SpringFxmlLoader {
    private final ApplicationContext context;

    public SpringFxmlLoader(ApplicationContext context) {
        this.context = context;
    }

    public Parent load(String resourcePath) throws IOException {
        return loadView(resourcePath).view();
    }

    public <C> LoadedView<C> loadView(String resourcePath) throws IOException {
        URL location = getClass().getResource(resourcePath);
        if (location == null) {
            throw new IllegalArgumentException("FXML resource not found: " + resourcePath);
        }

        FXMLLoader loader = new FXMLLoader(location);
        loader.setControllerFactory(context::getBean);
        Parent view = loader.load();
        return new LoadedView<>(view, loader.getController());
    }

    public record LoadedView<C>(Parent view, C controller) {
    }
}
