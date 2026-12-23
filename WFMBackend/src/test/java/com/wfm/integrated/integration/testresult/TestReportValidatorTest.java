package com.wfm.integrated.integration.testresult;

import static org.assertj.core.api.Assertions.assertThat;

import com.wfm.integrated.integration.testresult.TestReportValidator.Validation;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.util.unit.DataSize;

class TestReportValidatorTest {

    private static final String PDF = Base64.getEncoder().encodeToString("%PDF-1.7 report".getBytes(StandardCharsets.US_ASCII));
    private static final String CSV = Base64.getEncoder().encodeToString("name,value\nrx,-18.2\n".getBytes(StandardCharsets.UTF_8));

    private final TestReportValidator validator = new TestReportValidator(TestResultDocumentProperties.defaults());

    private static Map<String, Object> document(String fileName, String contentType, String url, String content) {
        Map<String, Object> document = new HashMap<>();
        document.put("fileName", fileName);
        document.put("contentType", contentType);
        document.put("url", url);
        document.put("contentBase64", content);
        return document;
    }

    @Test
    void inlinePdf_isValidWithContentHash() {
        Validation validation = validator.validate(document("otdr.pdf", "application/pdf", null, PDF));

        assertThat(validation.valid()).isTrue();
        assertThat(validation.report().content()).startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
        assertThat(validation.report().sha256())
                .hasSize(64)
                .isEqualTo(TestReportValidator.sha256(Base64.getDecoder().decode(PDF)));
    }

    @Test
    void inlineCsvWithoutContentType_defaultsToOctetStream() {
        Validation validation = validator.validate(document("olts.CSV", null, null, CSV));

        assertThat(validation.valid()).isTrue();
        assertThat(validation.report().contentType()).isEqualTo("application/octet-stream");
    }

    @Test
    void urlReference_isValidWithoutContentAndHashedByUrl() {
        Validation validation =
                validator.validate(document("trace.sor", "application/octet-stream", "https://tc.example.com/1.sor", null));

        assertThat(validation.valid()).isTrue();
        assertThat(validation.report().content()).isNull();
        assertThat(validation.report().sha256())
                .isEqualTo(TestReportValidator.sha256("url:https://tc.example.com/1.sor".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void noDocument_isAbsent() {
        assertThat(validator.validate(null).absent()).isTrue();
        assertThat(validator.validate(Map.of()).absent()).isTrue();
    }

    @Test
    void unsupportedExtension_isRejected() {
        Validation validation = validator.validate(document("payload.exe", null, null, PDF));

        assertThat(validation.valid()).isFalse();
        assertThat(validation.errors()).singleElement().asString().contains("unsupported file type 'payload.exe'");
    }

    @Test
    void contentTypeNotMatchingExtension_isRejected() {
        assertThat(validator.validate(document("report.pdf", "image/png", null, PDF)).errors())
                .containsExactly("document.contentType: 'image/png' does not match file type '.pdf'");
    }

    @Test
    void pdfWithoutPdfSignature_isRejected() {
        assertThat(validator.validate(document("report.pdf", "application/pdf", null, CSV)).errors())
                .containsExactly("document.contentBase64: content is not a PDF document");
    }

    @Test
    void invalidBase64_isRejected() {
        assertThat(validator.validate(document("report.csv", "text/csv", null, "@@not-base64@@")).errors())
                .containsExactly("document.contentBase64: is not valid Base64");
    }

    @Test
    void declaredSizeMismatch_isRejected() {
        Map<String, Object> document = document("olts.csv", "text/csv", null, CSV);
        document.put("sizeBytes", 1);

        assertThat(validator.validate(document).errors()).singleElement().asString().startsWith("document.sizeBytes: 1");
    }

    @Test
    void contentOverLimit_isRejected() {
        TestReportValidator small = new TestReportValidator(
                new TestResultDocumentProperties(List.of(".CSV"), DataSize.ofBytes(4), null));

        assertThat(small.validate(document("olts.csv", null, null, CSV)).errors())
                .singleElement()
                .asString()
                .contains("exceeds the 4 byte limit");
    }

    @Test
    void nonHttpUrl_isRejected() {
        assertThat(validator.validate(document("trace.sor", null, "file:///etc/passwd", null)).errors())
                .containsExactly("document.url: must be an absolute http(s) URL");
    }
}
