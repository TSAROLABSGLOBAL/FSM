package com.wfm.integrated.integration.documents;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.config.DocumentIntegrationProperties;
import com.wfm.integrated.task.domain.TaskDocumentDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriUtils;

/**
 * SharePoint adapter: optionally registers with a SharePoint HTTP API, and/or stores bytes under a
 * local folder stand-in ({@code sharepoint.local-path}) for demos.
 */
public class SharePointDocumentStore implements DocumentStore {

    private static final Logger log = LoggerFactory.getLogger(SharePointDocumentStore.class);

    private final TaskDocumentRepository documentRepository;
    private final DocumentNomenclatureValidator nomenclatureValidator;
    private final DocumentIntegrationProperties.SharePoint sharepoint;
    private final RestClient restClient;

    public SharePointDocumentStore(
            TaskDocumentRepository documentRepository,
            DocumentNomenclatureValidator nomenclatureValidator,
            DocumentIntegrationProperties.SharePoint sharepoint,
            RestClient.Builder builder) {
        this.documentRepository = documentRepository;
        this.nomenclatureValidator = nomenclatureValidator;
        this.sharepoint =
                sharepoint != null
                        ? sharepoint
                        : new DocumentIntegrationProperties.SharePoint(null, null, null, "/sharepoint/documents", null);
        this.restClient = builder.build();
    }

    @Override
    public DocumentRef attach(DocumentAttachRequest request) {
        boolean valid =
                validateNomenclature(
                        request.filename(),
                        new NomenclatureContext(
                                request.workOrderId(), request.taskId(), request.documentType()));

        String safeName =
                request.filename() != null && !request.filename().isBlank()
                        ? request.filename().replaceAll("[^a-zA-Z0-9._-]", "_")
                        : "planning.pdf";

        String externalRef = request.externalRef();
        String browseUrl = null;
        String storagePath = null;
        long fileSize = request.content() != null ? request.content().length : 0;

        Path localRoot = resolveLocalRoot();
        if (localRoot != null) {
            try {
                Files.createDirectories(localRoot);
                Path stored = localRoot.resolve(safeName);
                byte[] bytes = request.content();
                if ((bytes == null || bytes.length == 0) && externalRef != null && !externalRef.isBlank()) {
                    Path source = Path.of(externalRef);
                    if (!source.isAbsolute()) {
                        source = localRoot.resolve(externalRef).normalize();
                    }
                    if (Files.isRegularFile(source)) {
                        bytes = Files.readAllBytes(source);
                    }
                }
                if (bytes != null && bytes.length > 0) {
                    Files.write(stored, bytes);
                    storagePath = stored.toAbsolutePath().toString();
                    fileSize = bytes.length;
                    browseUrl =
                            "/api/v1/planning-docs/"
                                    + UriUtils.encodePathSegment(
                                            safeName, java.nio.charset.StandardCharsets.UTF_8);
                    externalRef = storagePath;
                    log.info(
                            "SharePoint local-path stored planning doc for task {} → {}",
                            request.taskId(),
                            storagePath);
                } else {
                    // Metadata-only: still expose a browse URL under the local folder name
                    storagePath = stored.toAbsolutePath().toString();
                    browseUrl =
                            "/api/v1/planning-docs/"
                                    + UriUtils.encodePathSegment(
                                            safeName, java.nio.charset.StandardCharsets.UTF_8);
                    if (externalRef == null || externalRef.isBlank()) {
                        externalRef = storagePath;
                    }
                    log.info(
                            "SharePoint local-path registered metadata for task {} → {}",
                            request.taskId(),
                            storagePath);
                }
            } catch (IOException ex) {
                throw new IllegalStateException(
                        "Failed to store planning document under SharePoint local-path", ex);
            }
        }

        String baseUrl = sharepoint.baseUrl();
        if (baseUrl != null && !baseUrl.isBlank()) {
            String path =
                    sharepoint.notifyPath() != null && !sharepoint.notifyPath().isBlank()
                            ? sharepoint.notifyPath()
                            : "/sharepoint/documents";
            String url =
                    baseUrl.endsWith("/")
                            ? baseUrl.substring(0, baseUrl.length() - 1) + path
                            : baseUrl + path;
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("sitePath", sharepoint.sitePath());
            body.put("driveId", sharepoint.driveId());
            body.put("filename", request.filename());
            body.put("documentType", request.documentType());
            body.put("taskId", request.taskId());
            body.put("workOrderId", request.workOrderId());
            body.put("externalRef", externalRef);
            body.put("localPath", storagePath);
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> response =
                        restClient
                                .post()
                                .uri(url)
                                .contentType(MediaType.APPLICATION_JSON)
                                .body(body)
                                .retrieve()
                                .body(Map.class);
                if (response != null) {
                    Object webUrl = response.getOrDefault("webUrl", response.get("url"));
                    // Prefer local browse URL when local-path is configured; otherwise use SP webUrl
                    if (browseUrl == null && webUrl != null) {
                        browseUrl = String.valueOf(webUrl);
                    }
                    Object id = response.getOrDefault("id", response.get("itemId"));
                    if (id != null && (externalRef == null || externalRef.isBlank())) {
                        externalRef = String.valueOf(id);
                    }
                    log.info(
                            "SharePoint attach accepted for task {} → {}",
                            request.taskId(),
                            response);
                }
            } catch (RestClientException ex) {
                if (localRoot == null) {
                    log.error(
                            "SharePoint attach failed for task {}: {}",
                            request.taskId(),
                            ex.getMessage());
                    throw ex;
                }
                log.warn(
                        "SharePoint HTTP notify failed (continuing with local-path): {}",
                        ex.getMessage());
            }
        } else if (localRoot == null) {
            log.warn(
                    "SharePoint base-url and local-path not configured; storing metadata only for task {}",
                    request.taskId());
        }

        if (browseUrl == null) {
            browseUrl = externalRef;
        }

        String documentId = UUID.randomUUID().toString();
        TaskDocumentDocument doc = new TaskDocumentDocument();
        doc.setId(documentId);
        doc.setTaskId(request.taskId());
        doc.setFilename(request.filename());
        doc.setDocumentType(request.documentType() != null ? request.documentType() : "planning");
        doc.setStoragePath(storagePath);
        doc.setFileSize(fileSize);
        doc.setUploadedBy(request.uploadedBy() != null ? request.uploadedBy() : "system");
        doc.setUrl(browseUrl);
        doc.setProvider("sharepoint");
        doc.setExternalRef(externalRef);
        doc.setNomenclatureValid(valid);
        doc.setCreatedAt(Instant.now());
        documentRepository.save(doc);
        return toRef(doc, request.metadata());
    }

    @Override
    public DocumentRef resolve(String documentIdOrExternalRef) {
        if (documentIdOrExternalRef == null || documentIdOrExternalRef.isBlank()) {
            throw new ResourceNotFoundException("Document not found");
        }
        return documentRepository
                .findById(documentIdOrExternalRef)
                .or(() -> documentRepository.findFirstByExternalRef(documentIdOrExternalRef))
                .map(d -> toRef(d, Map.of()))
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
    }

    @Override
    public boolean validateNomenclature(String filename, NomenclatureContext context) {
        return nomenclatureValidator.matches(filename, context);
    }

    private Path resolveLocalRoot() {
        String configured = sharepoint.localPath();
        if (configured == null || configured.isBlank()) {
            return null;
        }
        return Path.of(configured).toAbsolutePath().normalize();
    }

    private static DocumentRef toRef(TaskDocumentDocument doc, Map<String, Object> metadata) {
        Map<String, Object> meta =
                metadata != null ? new LinkedHashMap<>(metadata) : new LinkedHashMap<>();
        return new DocumentRef(
                doc.getId(),
                doc.getTaskId(),
                doc.getFilename(),
                doc.getDocumentType(),
                doc.getProvider() != null ? doc.getProvider() : "sharepoint",
                doc.getExternalRef(),
                doc.getUrl(),
                Boolean.TRUE.equals(doc.getNomenclatureValid()),
                meta);
    }
}
