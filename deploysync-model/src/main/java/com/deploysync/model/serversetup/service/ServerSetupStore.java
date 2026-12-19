package com.deploysync.model.serversetup.service;

import com.deploysync.model.serversetup.entity.EnvironmentSetup;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Persists environment server configurations in {@code environments.json}.
 */
@Service
public class ServerSetupStore {
    private static final int FILE_VERSION = 1;

    private final ObjectMapper objectMapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    private final Path storeFile;

    ServerSetupStore(Path storeFile) {
        this.storeFile = storeFile;
    }

    public ServerSetupStore() {
        this(resolveDefaultStoreFile());
    }

    public static Path resolveDefaultStoreFile() {
        String appDir = System.getProperty("deploysync.appdir");
        Path base = (appDir != null && !appDir.isBlank())
                ? Path.of(appDir)
                : Path.of(System.getProperty("user.dir"));
        return base.resolve("environments.json");
    }

    public synchronized List<EnvironmentSetup> list() {
        return new ArrayList<>(readAll().values());
    }

    public synchronized Optional<EnvironmentSetup> find(String name) {
        return Optional.ofNullable(readAll().get(name));
    }

    /**
     * Saves a new or updated environment. If {@code originalName} differs from {@code setup.name()},
     * the renamed entry preserves its position or replaces the old key cleanly.
     */
    public synchronized void save(String originalName, EnvironmentSetup setup) {
        Map<String, EnvironmentSetup> all = readAll();

        if (originalName != null && !originalName.isBlank() && !originalName.equals(setup.name())) {
            Map<String, EnvironmentSetup> reordered = new LinkedHashMap<>();
            boolean replaced = false;
            for (Map.Entry<String, EnvironmentSetup> entry : all.entrySet()) {
                if (entry.getKey().equals(originalName)) {
                    reordered.put(setup.name(), setup);
                    replaced = true;
                } else {
                    reordered.put(entry.getKey(), entry.getValue());
                }
            }
            if (!replaced) {
                reordered.put(setup.name(), setup);
            }
            writeAll(reordered.values());
            return;
        }

        all.put(setup.name(), setup);
        writeAll(all.values());
    }

    public synchronized void delete(String name) {
        Map<String, EnvironmentSetup> all = readAll();
        all.remove(name);
        writeAll(all.values());
    }

    private Map<String, EnvironmentSetup> readAll() {
        if (!Files.isRegularFile(storeFile)) {
            return new LinkedHashMap<>();
        }

        try {
            EnvironmentsFile file = objectMapper.readValue(storeFile.toFile(), EnvironmentsFile.class);
            Map<String, EnvironmentSetup> byName = new LinkedHashMap<>();
            if (file.environments() != null) {
                for (EnvironmentSetup setup : file.environments()) {
                    byName.put(setup.name(), setup);
                }
            }
            return byName;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read environments file: " + storeFile, e);
        }
    }

    private void writeAll(Collection<EnvironmentSetup> environments) {
        try {
            Files.createDirectories(storeFile.getParent());
            Path tempFile = storeFile.resolveSibling(storeFile.getFileName() + ".tmp");
            objectMapper.writeValue(tempFile.toFile(), new EnvironmentsFile(FILE_VERSION, new ArrayList<>(environments)));
            Files.move(tempFile, storeFile, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("Failed to write environments file: " + storeFile, e);
        }
    }

    private record EnvironmentsFile(int version, List<EnvironmentSetup> environments) {}
}
