package com.wfm.integrated.integration.testresult;

import java.util.List;
import java.util.Locale;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Report documents (PDF, CSV, traces, ...) sent with external test results and stored through the
 * {@code DocumentStore} as {@code document-type} documents on the result's task.
 *
 * <pre>
 * wfm.integration.test-results.documents:
 *   allowed-extensions: [pdf, csv, sor, txt]
 *   max-size: 20MB
 *   document-type: test_report
 * </pre>
 */
@ConfigurationProperties(prefix = "wfm.integration.test-results.documents")
public record TestResultDocumentProperties(List<String> allowedExtensions, DataSize maxSize, String documentType) {

    static final List<String> DEFAULT_ALLOWED_EXTENSIONS =
            List.of("pdf", "csv", "sor", "txt", "json", "xml", "xlsx", "png", "jpg", "jpeg");
    static final DataSize DEFAULT_MAX_SIZE = DataSize.ofMegabytes(20);
    static final String DEFAULT_DOCUMENT_TYPE = "test_report";

    public TestResultDocumentProperties {
        allowedExtensions = allowedExtensions == null || allowedExtensions.isEmpty()
                ? DEFAULT_ALLOWED_EXTENSIONS
                : allowedExtensions.stream()
                        .filter(ext -> ext != null && !ext.isBlank())
                        .map(ext -> ext.trim().replaceFirst("^\\.", "").toLowerCase(Locale.ROOT))
                        .distinct()
                        .toList();
        maxSize = maxSize != null ? maxSize : DEFAULT_MAX_SIZE;
        documentType = documentType != null && !documentType.isBlank() ? documentType.trim() : DEFAULT_DOCUMENT_TYPE;
    }

    public static TestResultDocumentProperties defaults() {
        return new TestResultDocumentProperties(null, null, null);
    }
}
