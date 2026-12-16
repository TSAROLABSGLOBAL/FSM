package com.wfm.integrated.integration.documents;

import com.wfm.integrated.config.DocumentIntegrationProperties;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

@Configuration
public class DocumentStoreConfiguration {

    @Bean
    DocumentNomenclatureValidator documentNomenclatureValidator(
            DocumentIntegrationProperties properties) {
        DocumentIntegrationProperties.Nomenclature nom = properties.nomenclature();
        boolean enabled = nom == null || nom.enabled();
        String pattern =
                nom != null && nom.pattern() != null
                        ? nom.pattern()
                        : DocumentNomenclatureValidator.DEFAULT_PATTERN;
        return new DocumentNomenclatureValidator(enabled, pattern);
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "wfm.integration.documents",
            name = "provider",
            havingValue = "local",
            matchIfMissing = true)
    DocumentStore localDocumentStore(
            TaskDocumentRepository documentRepository,
            DocumentNomenclatureValidator nomenclatureValidator,
            DocumentIntegrationProperties properties) {
        return new LocalDocumentStore(
                documentRepository, nomenclatureValidator, resolveLocalRoot(properties.localPath()));
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "wfm.integration.documents",
            name = "provider",
            havingValue = "sharepoint")
    DocumentStore sharePointDocumentStore(
            TaskDocumentRepository documentRepository,
            DocumentNomenclatureValidator nomenclatureValidator,
            DocumentIntegrationProperties properties,
            RestClient.Builder restClientBuilder) {
        return new SharePointDocumentStore(
                documentRepository,
                nomenclatureValidator,
                properties.sharepoint(),
                restClientBuilder);
    }

    static Path resolveLocalRoot(String configured) {
        Path root;
        if (configured != null && !configured.isBlank()) {
            root = Path.of(configured).toAbsolutePath().normalize();
        } else {
            root = Path.of(System.getProperty("java.io.tmpdir"), "wfm-task-storage");
        }
        try {
            Files.createDirectories(root);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to create document storage root: " + root, ex);
        }
        return root;
    }
}
