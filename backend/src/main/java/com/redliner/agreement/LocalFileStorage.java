package com.redliner.agreement;

import com.redliner.common.AppProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

@Component
public class LocalFileStorage implements FileStorage {

    private final Path rootDir;

    public LocalFileStorage(AppProperties props) {
        this.rootDir = Path.of(props.storage().root()).toAbsolutePath().normalize();
    }

    @Override
    public String store(String extension, InputStream data) throws IOException {
        Files.createDirectories(rootDir);
        String safeExt = sanitizeExtension(extension);
        String key = UUID.randomUUID() + (safeExt.isEmpty() ? "" : "." + safeExt);
        Path target = resolveSafe(key);
        Files.copy(data, target, StandardCopyOption.REPLACE_EXISTING);
        return key;
    }

    @Override
    public InputStream open(String storageKey) throws IOException {
        return Files.newInputStream(resolveSafe(storageKey));
    }

    @Override
    public void delete(String storageKey) {
        try {
            Files.deleteIfExists(resolveSafe(storageKey));
        } catch (IOException ignored) {
        }
    }

    private Path resolveSafe(String storageKey) {
        Path resolved = rootDir.resolve(storageKey).normalize();
        if (!resolved.startsWith(rootDir)) {
            throw new IllegalArgumentException("Invalid storage key");
        }
        return resolved;
    }

    private String sanitizeExtension(String extension) {
        if (extension == null) return "";
        return extension.toLowerCase().replaceAll("[^a-z0-9]", "");
    }
}
