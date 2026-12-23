package com.wfm.integrated.integration.testresult;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Checks the report sent with a test result ({@code result_payload.document}) before it is handed to
 * the {@code DocumentStore}: supported extension, content type consistent with it, decodable and
 * size-limited inline content (PDFs must start with {@code %PDF-}), or an absolute http(s) URL.
 */
@Component
public class TestReportValidator {

    private static final String OCTET_STREAM = "application/octet-stream";
    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final Map<String, Set<String>> CONTENT_TYPES = Map.of(
            "pdf", Set.of("application/pdf"),
            "csv", Set.of("text/csv", "application/csv", "text/plain", "application/vnd.ms-excel"),
            "txt", Set.of("text/plain"),
            "json", Set.of("application/json", "text/plain"),
            "xml", Set.of("application/xml", "text/xml"),
            "xlsx", Set.of("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
            "png", Set.of("image/png"),
            "jpg", Set.of("image/jpeg"),
            "jpeg", Set.of("image/jpeg"));

    private final TestResultDocumentProperties properties;

    public TestReportValidator(TestResultDocumentProperties properties) {
        this.properties = properties;
    }

    /** A report ready to store; {@code content} is null for a URL reference. */
    public record TestReport(String fileName, String contentType, String url, byte[] content, String sha256) {}

    /** Exactly one of {@code report} and {@code errors} is meaningful; both empty means no document. */
    public record Validation(TestReport report, List<String> errors) {
        public boolean absent() {
            return report == null && errors.isEmpty();
        }

        public boolean valid() {
            return report != null;
        }
    }

    public Validation validate(Map<String, Object> document) {
        if (document == null || document.isEmpty()) {
            return new Validation(null, List.of());
        }
        String fileName = text(document.get("fileName"));
        String contentType = text(document.get("contentType"));
        String url = text(document.get("url"));
        String contentBase64 = text(document.get("contentBase64"));
        List<String> errors = new ArrayList<>();

        String extension = extensionOf(fileName);
        if (fileName == null) {
            errors.add("document.fileName: must not be blank");
        } else if (extension == null || !properties.allowedExtensions().contains(extension)) {
            errors.add("document.fileName: unsupported file type '%s'; allowed: %s"
                    .formatted(fileName, String.join(", ", properties.allowedExtensions())));
        } else if (contentType != null && !isContentTypeOf(contentType, extension)) {
            errors.add("document.contentType: '%s' does not match file type '.%s'".formatted(contentType, extension));
        }

        byte[] content = null;
        if (contentBase64 != null) {
            content = decode(contentBase64, errors);
            if (content != null) {
                checkContent(content, extension, document.get("sizeBytes"), errors);
            }
        } else if (url == null) {
            errors.add("document: url or contentBase64 is required");
        } else if (!isHttpUrl(url)) {
            errors.add("document.url: must be an absolute http(s) URL");
        }

        if (!errors.isEmpty()) {
            return new Validation(null, List.copyOf(errors));
        }
        String sha256 = content != null ? sha256(content) : sha256(("url:" + url).getBytes(StandardCharsets.UTF_8));
        return new Validation(
                new TestReport(fileName, contentType != null ? contentType : OCTET_STREAM, url, content, sha256),
                List.of());
    }

    private byte[] decode(String contentBase64, List<String> errors) {
        try {
            byte[] content = Base64.getDecoder().decode(contentBase64.replaceAll("\\s", ""));
            if (content.length == 0) {
                errors.add("document.contentBase64: must not be empty");
                return null;
            }
            return content;
        } catch (IllegalArgumentException ex) {
            errors.add("document.contentBase64: is not valid Base64");
            return null;
        }
    }

    private void checkContent(byte[] content, String extension, Object declaredSize, List<String> errors) {
        long maxBytes = properties.maxSize().toBytes();
        if (content.length > maxBytes) {
            errors.add("document.contentBase64: %d bytes exceeds the %d byte limit".formatted(content.length, maxBytes));
        }
        if (declaredSize instanceof Number size && size.longValue() != content.length) {
            errors.add("document.sizeBytes: %d does not match decoded content size %d"
                    .formatted(size.longValue(), content.length));
        }
        if ("pdf".equals(extension) && !startsWith(content, PDF_MAGIC)) {
            errors.add("document.contentBase64: content is not a PDF document");
        }
    }

    private static boolean isContentTypeOf(String contentType, String extension) {
        String mediaType = contentType.split(";", 2)[0].trim().toLowerCase(Locale.ROOT);
        Set<String> expected = CONTENT_TYPES.get(extension);
        return OCTET_STREAM.equals(mediaType) || expected == null || expected.contains(mediaType);
    }

    private static boolean isHttpUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            return uri.getHost() != null && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme));
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static String extensionOf(String fileName) {
        if (fileName == null) {
            return null;
        }
        int dot = fileName.lastIndexOf('.');
        return dot > 0 && dot < fileName.length() - 1 ? fileName.substring(dot + 1).toLowerCase(Locale.ROOT) : null;
    }

    private static boolean startsWith(byte[] content, byte[] prefix) {
        if (content.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (content[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private static String text(Object value) {
        return value == null || String.valueOf(value).isBlank() ? null : String.valueOf(value).trim();
    }
}
