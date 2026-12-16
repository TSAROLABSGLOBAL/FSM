package com.wfm.integrated.integration.documents.web;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.config.DocumentIntegrationProperties;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/** Serves planning docs from the configured SharePoint/local folder for demos. */
@RestController
public class PlanningDocFileController {

    private final DocumentIntegrationProperties properties;

    public PlanningDocFileController(DocumentIntegrationProperties properties) {
        this.properties = properties;
    }

    @GetMapping("/api/v1/planning-docs/{filename}")
    public ResponseEntity<Resource> get(@PathVariable String filename) {
        Path root = resolveRoot();
        if (root == null) {
            throw new ResourceNotFoundException("Planning document storage not configured");
        }
        String safe = filename.replace("..", "").replace('/', '_').replace('\\', '_');
        Path file = root.resolve(safe).normalize();
        if (!file.startsWith(root) || !Files.isRegularFile(file)) {
            throw new ResourceNotFoundException("Planning document not found: " + filename);
        }
        String contentType = probeContentType(file);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + safe + "\"")
                .contentType(MediaType.parseMediaType(contentType))
                .body(new FileSystemResource(file));
    }

    private Path resolveRoot() {
        if (properties.sharepoint() != null
                && properties.sharepoint().localPath() != null
                && !properties.sharepoint().localPath().isBlank()) {
            return Path.of(properties.sharepoint().localPath()).toAbsolutePath().normalize();
        }
        if (properties.localPath() != null && !properties.localPath().isBlank()) {
            return Path.of(properties.localPath()).toAbsolutePath().normalize();
        }
        return null;
    }

    private static String probeContentType(Path file) {
        try {
            String detected = Files.probeContentType(file);
            if (detected != null && !detected.isBlank()) {
                return detected;
            }
        } catch (Exception ignored) {
            // fall through
        }
        String name = file.getFileName().toString().toLowerCase();
        if (name.endsWith(".pdf")) {
            return "application/pdf";
        }
        if (name.endsWith(".txt") || name.endsWith(".md")) {
            return "text/plain";
        }
        return "application/octet-stream";
    }
}
