package com.wfm.integrated.task.web;

import com.wfm.integrated.common.exception.ResourceNotFoundException;
import com.wfm.integrated.order.repository.OrderSpringRepository;
import com.wfm.integrated.process.domain.TaskInstanceDocument;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.security.TokenPrincipal;
import com.wfm.integrated.task.domain.TaskDocumentDocument;
import com.wfm.integrated.task.domain.TaskNoteDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import com.wfm.integrated.task.repository.TaskNoteRepository;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.util.UriUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Task documents and notes API ({@code /api/v1/tasks}). */
@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskNoteRepository noteRepository;
    private final TaskDocumentRepository documentRepository;
    private final TaskInstanceRepository taskInstanceRepository;
    private final OrderSpringRepository orderRepository;
    private final Path storageRoot = initStorageRoot();
    private final Path planningDocumentRoot;
    private final String planningDocumentBaseUrl;
    private final String planningDocumentUrlTemplate;
    private final boolean verifyRemotePlanningDocument;

    public TaskController(
            TaskNoteRepository noteRepository,
            TaskDocumentRepository documentRepository,
            TaskInstanceRepository taskInstanceRepository,
            OrderSpringRepository orderRepository,
            @Value("${wfm.task.planning-document-root:D:\\MyWork\\Planning_Doc}") String planningDocumentRoot,
            @Value("${wfm.task.planning-document-base-url:}") String planningDocumentBaseUrl,
            @Value("${wfm.task.planning-document-url-template:}") String planningDocumentUrlTemplate,
            @Value("${wfm.task.planning-document-verify-remote:true}") boolean verifyRemotePlanningDocument) {
        this.noteRepository = noteRepository;
        this.documentRepository = documentRepository;
        this.taskInstanceRepository = taskInstanceRepository;
        this.orderRepository = orderRepository;
        this.planningDocumentRoot = Path.of(planningDocumentRoot).normalize();
        this.planningDocumentBaseUrl = trimTrailingSlash(planningDocumentBaseUrl);
        this.planningDocumentUrlTemplate = planningDocumentUrlTemplate != null ? planningDocumentUrlTemplate.trim() : "";
        this.verifyRemotePlanningDocument = verifyRemotePlanningDocument;
    }

    private static Path initStorageRoot() {
        try {
            Path root = Path.of(System.getProperty("java.io.tmpdir"), "wfm-task-storage");
            Files.createDirectories(root);
            return root;
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to initialize task storage", ex);
        }
    }

    @PostMapping("/{taskId}/notes")
    public Map<String, Object> addNote(
            @PathVariable String taskId,
            @RequestParam String note,
            @AuthenticationPrincipal TokenPrincipal principal) {
        Instant now = Instant.now();
        TaskNoteDocument noteDoc = new TaskNoteDocument();
        noteDoc.setId(UUID.randomUUID().toString());
        noteDoc.setTaskId(taskId);
        noteDoc.setText(note);
        noteDoc.setCreatedBy(principal != null ? principal.userId() : "unknown");
        noteDoc.setCreatedAt(now);
        noteDoc.setUpdatedAt(now);
        return Map.of("status", "success", "note", toNoteMap(noteRepository.save(noteDoc)));
    }

    @GetMapping("/{taskId}/notes")
    public Map<String, Object> getNotes(@PathVariable String taskId) {
        List<Map<String, Object>> notes = noteRepository.findByTaskIdOrderByCreatedAtAsc(taskId).stream()
                .map(TaskController::toNoteMap)
                .toList();
        return Map.of("notes", notes, "count", notes.size());
    }

    @PutMapping("/{taskId}/notes/{noteId}")
    public Map<String, Object> updateNote(
            @PathVariable String taskId,
            @PathVariable String noteId,
            @RequestParam String note,
            @AuthenticationPrincipal TokenPrincipal principal) {
        TaskNoteDocument noteDoc = noteRepository
                .findByTaskIdAndId(taskId, noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note not found"));
        noteDoc.setText(note);
        noteDoc.setUpdatedAt(Instant.now());
        if (principal != null) {
            noteDoc.setUpdatedBy(principal.userId());
        }
        return Map.of("status", "success", "note", toNoteMap(noteRepository.save(noteDoc)));
    }

    @DeleteMapping("/{taskId}/notes/{noteId}")
    public Map<String, Object> deleteNote(@PathVariable String taskId, @PathVariable String noteId) {
        TaskNoteDocument noteDoc = noteRepository
                .findByTaskIdAndId(taskId, noteId)
                .orElseThrow(() -> new ResourceNotFoundException("Note not found"));
        noteRepository.delete(noteDoc);
        return Map.of("status", "success", "note_id", noteId);
    }

    @PostMapping(value = "/{taskId}/upload-document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> uploadDocument(
            @PathVariable String taskId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "document") String document_type,
            @AuthenticationPrincipal TokenPrincipal principal)
            throws IOException {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("File is empty");
        }
        String documentId = UUID.randomUUID().toString();
        String safeName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "upload.bin";
        Path stored = storageRoot.resolve(documentId + "_" + safeName.replaceAll("[^a-zA-Z0-9._-]", "_"));
        Files.write(stored, file.getBytes());

        TaskDocumentDocument doc = new TaskDocumentDocument();
        doc.setId(documentId);
        doc.setTaskId(taskId);
        doc.setFilename(safeName);
        doc.setDocumentType(document_type);
        doc.setStoragePath(stored.toString());
        doc.setFileSize(file.getSize());
        doc.setUploadedBy(principal != null ? principal.userId() : "unknown");
        doc.setUrl("/api/v1/tasks/storage/" + documentId + "/" + UriUtils.encodePathSegment(safeName, java.nio.charset.StandardCharsets.UTF_8));
        doc.setProvider("local");
        doc.setNomenclatureValid(null);
        doc.setCreatedAt(Instant.now());

        return toDocumentMap(documentRepository.save(doc));
    }

    @GetMapping("/{taskId}/documents")
    public Map<String, Object> getDocuments(@PathVariable String taskId) {
        List<Map<String, Object>> documents = documentRepository.findByTaskIdOrderByCreatedAtAsc(taskId).stream()
                .map(TaskController::toDocumentMap)
                .toList();
        return Map.of("documents", documents, "count", documents.size());
    }

    @GetMapping("/{taskId}/planning-document")
    public Map<String, Object> getPlanningDocument(@PathVariable String taskId) throws IOException {
        TaskInstanceDocument task = taskInstanceRepository
                .findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        return planningDocumentResponse(task);
    }

    @GetMapping("/planning-document/lookup")
    public Map<String, Object> lookupPlanningDocument(
            @RequestParam String orderId, @RequestParam String taskName) throws IOException {
        TaskInstanceDocument task = findPlanningDocumentTask(orderId, taskName);
        if (task == null) {
            String expectedOrderId = safeFilenamePart(orderId);
            String expectedTaskName = safeFilenamePart(taskName);
            return Map.of(
                    "available", false,
                    "expected_filename", expectedOrderId + "-" + expectedTaskName + "-Approved.pdf",
                    "expected_pattern", expectedOrderId + "-" + expectedTaskName + "[-planningCode]-Approved.pdf",
                    "planning_path", planningDocumentRoot.toString(),
                    "planning_base_url", planningDocumentBaseUrl);
        }
        return planningDocumentResponse(task);
    }

    private Map<String, Object> planningDocumentResponse(TaskInstanceDocument task) throws IOException {
        PlanningDocumentRef document = planningDocumentRef(task);
        String filename = document != null ? document.filename() : planningDocumentFilename(task);
        if (document == null) {
            return Map.of(
                    "available", false,
                    "expected_filename", filename,
                    "expected_pattern", planningDocumentPattern(task),
                    "planning_path", planningDocumentRoot.toString(),
                    "planning_base_url", planningDocumentBaseUrl);
        }
        Map<String, Object> doc = new HashMap<>();
        doc.put("id", "planning-" + task.getId());
        doc.put("_id", "planning-" + task.getId());
        doc.put("task_id", task.getId());
        doc.put("filename", filename);
        doc.put("document_type", "planning_document");
        doc.put("storage_path", document.storagePath());
        doc.put("file_size", document.fileSize());
        doc.put("uploaded_by", "Planning");
        doc.put("url", document.url(task.getId()));
        doc.put("created_at", document.createdAt());
        doc.put("source", document.source());
        return Map.of(
                "available", true,
                "document", doc);
    }

    private TaskInstanceDocument findPlanningDocumentTask(String orderId, String taskName) throws IOException {
        List<String> orderIds = new ArrayList<>();
        String normalizedOrderId = orderId != null ? orderId.trim() : "";
        if (!normalizedOrderId.isBlank()) {
            orderIds.add(normalizedOrderId);
            orderRepository.findByExternalId(normalizedOrderId)
                    .map(order -> order.getId())
                    .filter(id -> id != null && !id.isBlank() && !orderIds.contains(id))
                    .ifPresent(orderIds::add);
        }

        TaskInstanceDocument firstMatch = null;
        for (String candidateOrderId : orderIds) {
            for (TaskInstanceDocument task : taskInstanceRepository.findByOrderIdAndNameIgnoreCase(candidateOrderId, taskName)) {
                if (firstMatch == null) {
                    firstMatch = task;
                }
                if (planningDocumentRef(task) != null) {
                    return task;
                }
            }
        }
        return firstMatch;
    }

    @GetMapping("/{taskId}/planning-document/file")
    public ResponseEntity<Resource> servePlanningDocument(@PathVariable String taskId) throws IOException {
        TaskInstanceDocument task = taskInstanceRepository
                .findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task not found"));
        PlanningDocumentRef document = planningDocumentRef(task);
        if (document == null) {
            throw new ResourceNotFoundException("Planning document not found");
        }
        if (document.localPath() == null) {
            return ResponseEntity.status(302)
                    .header(HttpHeaders.LOCATION, document.externalUrl())
                    .build();
        }
        Path file = document.localPath();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .body(new FileSystemResource(file));
    }

    @GetMapping("/storage/{documentId}/{filename}")
    public ResponseEntity<Resource> serveDocument(
            @PathVariable String documentId, @PathVariable String filename) throws IOException {
        TaskDocumentDocument doc = documentRepository
                .findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        if (doc.getStoragePath() == null || doc.getStoragePath().isBlank()) {
            throw new ResourceNotFoundException("Document file not found");
        }
        Path path = Path.of(doc.getStoragePath());
        if (!Files.exists(path)) {
            throw new ResourceNotFoundException("Document file not found");
        }
        String contentType = Files.probeContentType(path);
        if (contentType == null || contentType.isBlank()) {
            contentType = contentTypeForFilename(filename);
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType != null ? contentType : "application/octet-stream"))
                .body(new FileSystemResource(path));
    }

    private static String contentTypeForFilename(String filename) {
        String lower = filename != null ? filename.toLowerCase() : "";
        if (lower.endsWith(".m4a") || lower.endsWith(".mp4a")) return "audio/mp4";
        if (lower.endsWith(".mp3")) return "audio/mpeg";
        if (lower.endsWith(".wav")) return "audio/wav";
        if (lower.endsWith(".ogg")) return "audio/ogg";
        if (lower.endsWith(".webm")) return "audio/webm";
        if (lower.endsWith(".mp4")) return "video/mp4";
        if (lower.endsWith(".mov")) return "video/quicktime";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".gif")) return "image/gif";
        if (lower.endsWith(".webp")) return "image/webp";
        if (lower.endsWith(".pdf")) return "application/pdf";
        if (lower.endsWith(".txt")) return "text/plain";
        return "application/octet-stream";
    }

    private String planningDocumentFilename(TaskInstanceDocument task) {
        String orderId = safeFilenamePart(planningWorkOrderId(task));
        String taskName = safeFilenamePart(task.getName());
        return orderId + "-" + taskName + "-Approved.pdf";
    }

    private Path planningDocumentPath(TaskInstanceDocument task) throws IOException {
        String exactFilename = planningDocumentFilename(task);
        Path exact = planningDocumentRoot.resolve(exactFilename).normalize();
        if (exact.startsWith(planningDocumentRoot) && Files.isRegularFile(exact)) {
            return exact;
        }

        String prefix = planningDocumentPrefix(task).toLowerCase();
        String suffix = "-approved.pdf";
        if (!Files.isDirectory(planningDocumentRoot)) {
            return exact;
        }
        try (Stream<Path> files = Files.list(planningDocumentRoot)) {
            return files
                    .filter(Files::isRegularFile)
                    .filter(path -> {
                        String filename = path.getFileName().toString().toLowerCase();
                        return filename.startsWith(prefix) && filename.endsWith(suffix);
                    })
                    .findFirst()
                    .orElse(exact);
        }
    }

    private PlanningDocumentRef planningDocumentRef(TaskInstanceDocument task) throws IOException {
        Path local = planningDocumentPath(task);
        if (local.startsWith(planningDocumentRoot) && Files.exists(local) && Files.isRegularFile(local)) {
            return PlanningDocumentRef.local(
                    local,
                    local.getFileName().toString(),
                    Files.size(local),
                    Files.getLastModifiedTime(local).toInstant().toString());
        }

        String filename = planningDocumentFilename(task);
        String remoteUrl = planningDocumentRemoteUrl(task, filename);
        if (remoteUrl != null && remotePlanningDocumentExists(remoteUrl)) {
            return PlanningDocumentRef.remote(remoteUrl, filename);
        }
        return null;
    }

    private String planningDocumentRemoteUrl(TaskInstanceDocument task, String filename) {
        String encodedFilename = UriUtils.encodePathSegment(filename, java.nio.charset.StandardCharsets.UTF_8);
        if (!planningDocumentUrlTemplate.isBlank()) {
            return planningDocumentUrlTemplate
                    .replace("{filename}", encodedFilename)
                    .replace("{rawFilename}", filename)
                    .replace("{prefix}", UriUtils.encodePathSegment(planningDocumentPrefix(task), java.nio.charset.StandardCharsets.UTF_8))
                    .replace("{orderId}", UriUtils.encodePathSegment(safeFilenamePart(task.getOrderId()), java.nio.charset.StandardCharsets.UTF_8))
                    .replace("{taskName}", UriUtils.encodePathSegment(safeFilenamePart(task.getName()), java.nio.charset.StandardCharsets.UTF_8));
        }
        if (planningDocumentBaseUrl.isBlank()) {
            return null;
        }
        return planningDocumentBaseUrl + "/" + encodedFilename;
    }

    private boolean remotePlanningDocumentExists(String remoteUrl) {
        if (!verifyRemotePlanningDocument) {
            return true;
        }
        try {
            URL url = URI.create(remoteUrl).toURL();
            HttpURLConnection connection = (HttpURLConnection) url.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("HEAD");
            connection.setConnectTimeout(5000);
            connection.setReadTimeout(5000);
            int status = connection.getResponseCode();
            return status >= 200 && status < 300;
        } catch (Exception ignored) {
            return false;
        }
    }

    private static String trimTrailingSlash(String value) {
        String trimmed = value != null ? value.trim() : "";
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private record PlanningDocumentRef(
            Path localPath,
            String externalUrl,
            String filename,
            String storagePath,
            long fileSize,
            String createdAt,
            String source) {
        static PlanningDocumentRef local(Path path, String filename, long size, String createdAt) {
            return new PlanningDocumentRef(path, null, filename, path.toString(), size, createdAt, "local");
        }

        static PlanningDocumentRef remote(String url, String filename) {
            return new PlanningDocumentRef(null, url, filename, url, 0, Instant.now().toString(), "sharepoint");
        }

        String url(String taskId) {
            return localPath != null ? "/api/v1/tasks/" + taskId + "/planning-document/file" : externalUrl;
        }
    }

    private String planningDocumentPattern(TaskInstanceDocument task) {
        return planningDocumentPrefix(task) + "[-planningCode]-Approved.pdf";
    }

    private String planningDocumentPrefix(TaskInstanceDocument task) {
        String orderId = safeFilenamePart(planningWorkOrderId(task));
        String taskName = safeFilenamePart(task.getName());
        return orderId + "-" + taskName;
    }

    private String planningWorkOrderId(TaskInstanceDocument task) {
        String orderId = task.getOrderId();
        if (orderId == null || orderId.isBlank()) {
            return orderId;
        }
        return orderRepository.findById(orderId)
                .map(order -> order.getExternalId() != null && !order.getExternalId().isBlank()
                        ? order.getExternalId()
                        : orderId)
                .orElse(orderId);
    }

    private static String safeFilenamePart(String value) {
        String safe = value != null ? value.trim() : "";
        safe = safe.replaceAll("[\\\\/:*?\"<>|]", "_");
        safe = safe.replaceAll("\\s+", " ");
        return safe.isBlank() ? "unknown" : safe;
    }

    @DeleteMapping("/documents/{documentId}")
    public Map<String, Object> deleteDocument(@PathVariable String documentId) {
        TaskDocumentDocument doc = documentRepository
                .findById(documentId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        documentRepository.delete(doc);
        try {
            if (doc.getStoragePath() != null && !doc.getStoragePath().isBlank()) {
                Files.deleteIfExists(Path.of(doc.getStoragePath()));
            }
        } catch (IOException ignored) {
            // Best-effort file cleanup.
        }
        return Map.of("status", "success", "document_id", documentId);
    }

    private static Map<String, Object> toNoteMap(TaskNoteDocument note) {
        Map<String, Object> out = new HashMap<>();
        out.put("id", note.getId());
        out.put("text", note.getText());
        out.put("created_by", note.getCreatedBy());
        out.put("created_at", note.getCreatedAt() != null ? note.getCreatedAt().toString() : null);
        out.put("updated_at", note.getUpdatedAt() != null ? note.getUpdatedAt().toString() : null);
        if (note.getUpdatedBy() != null) {
            out.put("updated_by", note.getUpdatedBy());
        }
        return out;
    }

    private static Map<String, Object> toDocumentMap(TaskDocumentDocument doc) {
        Map<String, Object> out = new HashMap<>();
        out.put("id", doc.getId());
        out.put("_id", doc.getId());
        out.put("task_id", doc.getTaskId());
        out.put("filename", doc.getFilename());
        out.put("document_type", doc.getDocumentType());
        out.put("storage_path", doc.getStoragePath());
        out.put("file_size", doc.getFileSize());
        out.put("uploaded_by", doc.getUploadedBy());
        out.put("url", doc.getUrl());
        out.put("provider", doc.getProvider() != null ? doc.getProvider() : "local");
        out.put("external_ref", doc.getExternalRef());
        out.put("nomenclature_valid", doc.getNomenclatureValid());
        out.put("created_at", doc.getCreatedAt() != null ? doc.getCreatedAt().toString() : null);
        return out;
    }
}
