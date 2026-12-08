package com.resolveiq.service;

import com.resolveiq.config.AppProperties;
import com.resolveiq.exception.ResourceNotFoundException;
import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.PathResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/** Stores files under random names. The user's file name is never used as a path. */
@Slf4j
@Service
public class FileStorageService {

    private final Path root;

    public FileStorageService(AppProperties properties) {
        this.root = Path.of(properties.storage().directory()).toAbsolutePath().normalize();
    }

    @PostConstruct
    void createDirectory() throws IOException {
        Files.createDirectories(root);
    }

    public String store(MultipartFile file) {
        String key = UUID.randomUUID().toString();
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, root.resolve(key));
            return key;
        } catch (IOException e) {
            throw new UncheckedIOException("Could not store the uploaded file", e);
        }
    }

    public Resource load(String key) {
        Resource resource = new PathResource(root.resolve(key));
        if (!resource.exists()) {
            throw new ResourceNotFoundException("The file is no longer available");
        }
        return resource;
    }

    public void delete(String key) {
        try {
            Files.deleteIfExists(root.resolve(key));
        } catch (IOException e) {
            log.warn("Could not delete stored file {}", key, e);
        }
    }

    /** Display name only: path parts and control characters removed, length limited. */
    public static String safeName(String original) {
        if (original == null) {
            return "file";
        }
        String name = original.substring(Math.max(original.lastIndexOf('/'), original.lastIndexOf('\\')) + 1)
                .replaceAll("\\p{Cntrl}", "").trim();
        if (name.isEmpty()) {
            return "file";
        }
        return name.length() <= 200 ? name : name.substring(name.length() - 200);
    }

    public static String extension(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? "" : name.substring(dot + 1).toLowerCase();
    }
}
