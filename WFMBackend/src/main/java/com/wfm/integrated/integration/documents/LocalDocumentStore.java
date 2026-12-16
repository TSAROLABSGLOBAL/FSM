package com.wfm.integrated.integration.documents;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.task.domain.TaskDocumentDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.util.UriUtils;

/** Default adapter: persists metadata in {@code task_documents} and optional bytes under tmpdir. */
public class LocalDocumentStore implements DocumentStore {

    private final TaskDocumentRepository documentRepository;
    private final DocumentNomenclatureValidator nomenclatureValidator;
    private final Path storageRoot;

    public LocalDocumentStore(
            TaskDocumentRepository documentRepository,
            DocumentNomenclatureValidator nomenclatureValidator,
            Path storageRoot) {
        this.documentRepository = documentRepository;
        this.nomenclatureValidator = nomenclatureValidator;
        this.storageRoot = storageRoot;
    }

    @Override
    public DocumentRef attach(DocumentAttachRequest request) {
        boolean valid =
                validateNomenclature(
                        request.filename(),
                        new NomenclatureContext(
                                request.workOrderId(), request.taskId(), request.documentType()));

        String documentId = UUID.randomUUID().toString();
        String safeName =
                request.filename() != null && !request.filename().isBlank()
                        ? request.filename().replaceAll("[^a-zA-Z0-9._-]", "_")
                        : "document.bin";

        String storagePath = null;
        long fileSize = 0;
        String url;
        if (request.content() != null && request.content().length > 0) {
            try {
                Files.createDirectories(storageRoot);
                Path stored = storageRoot.resolve(documentId + "_" + safeName);
                Files.write(stored, request.content());
                storagePath = stored.toString();
                fileSize = request.content().length;
                url =
                        "/api/v1/tasks/storage/"
                                + documentId
                                + "/"
                                + UriUtils.encodePathSegment(
                                        safeName, java.nio.charset.StandardCharsets.UTF_8);
            } catch (IOException ex) {
                throw new IllegalStateException("Failed to store document locally", ex);
            }
        } else if (request.externalRef() != null && !request.externalRef().isBlank()) {
            url = request.externalRef();
        } else {
            url = null;
        }

        TaskDocumentDocument doc = new TaskDocumentDocument();
        doc.setId(documentId);
        doc.setTaskId(request.taskId());
        doc.setFilename(request.filename() != null ? request.filename() : safeName);
        doc.setDocumentType(request.documentType() != null ? request.documentType() : "document");
        doc.setStoragePath(storagePath);
        doc.setFileSize(fileSize);
        doc.setUploadedBy(request.uploadedBy() != null ? request.uploadedBy() : "system");
        doc.setUrl(url);
        doc.setProvider("local");
        doc.setExternalRef(request.externalRef());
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

    private static DocumentRef toRef(TaskDocumentDocument doc, Map<String, Object> metadata) {
        Map<String, Object> meta =
                metadata != null ? new LinkedHashMap<>(metadata) : new LinkedHashMap<>();
        return new DocumentRef(
                doc.getId(),
                doc.getTaskId(),
                doc.getFilename(),
                doc.getDocumentType(),
                doc.getProvider() != null ? doc.getProvider() : "local",
                doc.getExternalRef(),
                doc.getUrl(),
                Boolean.TRUE.equals(doc.getNomenclatureValid()),
                meta);
    }
}
