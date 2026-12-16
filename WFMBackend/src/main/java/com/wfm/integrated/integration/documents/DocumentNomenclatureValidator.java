package com.wfm.integrated.integration.documents;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Compiles a config pattern such as {@code {workOrderId}_{taskId}_{docType}_v{n}_approved}
 * into a regex using the concrete work-order / task ids and a wildcard doc type / version.
 * Planning filenames must end with {@code _approved} (before the extension).
 */
public final class DocumentNomenclatureValidator {

    public static final String DEFAULT_PATTERN = "{workOrderId}_{taskId}_{docType}_v{n}_approved";

    private final boolean enabled;
    private final String patternTemplate;

    public DocumentNomenclatureValidator(boolean enabled, String patternTemplate) {
        this.enabled = enabled;
        this.patternTemplate =
                patternTemplate != null && !patternTemplate.isBlank()
                        ? patternTemplate.trim()
                        : DEFAULT_PATTERN;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String patternTemplate() {
        return patternTemplate;
    }

    public boolean matches(String filename, NomenclatureContext context) {
        if (!enabled) {
            return true;
        }
        if (filename == null || filename.isBlank() || context == null) {
            return false;
        }
        String base = stripDirectory(filename);
        // Ignore optional file extension for matching (e.g. .pdf)
        String stem = stripExtension(base);
        Pattern regex = compile(context);
        return regex.matcher(stem).matches();
    }

    Pattern compile(NomenclatureContext context) {
        String wo = safe(context.workOrderId());
        String task = safe(context.taskId());
        String docType = context.docType();

        StringBuilder regex = new StringBuilder("^");
        String template = patternTemplate;
        int i = 0;
        while (i < template.length()) {
            if (template.startsWith("{workOrderId}", i)) {
                regex.append(Pattern.quote(wo));
                i += "{workOrderId}".length();
            } else if (template.startsWith("{taskId}", i)) {
                regex.append(Pattern.quote(task));
                i += "{taskId}".length();
            } else if (template.startsWith("{docType}", i)) {
                if (docType != null && !docType.isBlank()) {
                    regex.append(Pattern.quote(docType.trim()));
                } else {
                    regex.append("[A-Za-z0-9][A-Za-z0-9_-]*");
                }
                i += "{docType}".length();
            } else if (template.startsWith("{n}", i)) {
                regex.append("\\d+");
                i += "{n}".length();
            } else {
                char c = template.charAt(i);
                if ("\\.[]{}()+-^$|?".indexOf(c) >= 0) {
                    regex.append('\\').append(c);
                } else {
                    regex.append(c);
                }
                i++;
            }
        }
        regex.append("$");
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static String stripDirectory(String filename) {
        int slash = Math.max(filename.lastIndexOf('/'), filename.lastIndexOf('\\'));
        return slash >= 0 ? filename.substring(slash + 1) : filename;
    }

    private static String stripExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot <= 0) {
            return filename;
        }
        String ext = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (ext.length() <= 5 && ext.chars().allMatch(Character::isLetterOrDigit)) {
            return filename.substring(0, dot);
        }
        return filename;
    }
}
