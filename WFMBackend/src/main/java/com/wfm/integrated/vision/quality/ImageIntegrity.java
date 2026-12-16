package com.wfm.integrated.vision.quality;

/**
 * Structural checks that run before any pixel maths.
 *
 * <p>Decoders are deliberately lenient — OpenCV happily returns a usable {@code Mat} for a JPEG that
 * was cut off mid-transfer, so a decode success alone is not proof the file is intact. Verifying the
 * container signature and end-of-stream marker catches the truncated uploads that a flaky mobile
 * connection produces.
 */
public final class ImageIntegrity {

    /** Smallest plausible camera JPEG; anything below this is a stub or a failed write. */
    private static final int MIN_PLAUSIBLE_BYTES = 1024;

    private ImageIntegrity() {}

    public record Result(boolean intact, String format, String reason) {

        public static Result intact(String format) {
            return new Result(true, format, null);
        }

        public static Result corrupt(String format, String reason) {
            return new Result(false, format, reason);
        }
    }

    public static Result inspect(byte[] bytes, String fileName) {
        if (bytes == null || bytes.length == 0) {
            return Result.corrupt("unknown", "The uploaded file is empty.");
        }

        String format = detectFormat(bytes);
        if (format == null) {
            return Result.corrupt(
                    extension(fileName),
                    "The file is not a recognised image (expected JPEG, PNG, WEBP, HEIC, BMP or GIF).");
        }
        if (bytes.length < MIN_PLAUSIBLE_BYTES) {
            return Result.corrupt(format, "The image file is only " + bytes.length + " bytes — it is incomplete.");
        }

        return switch (format) {
            case "jpeg" -> verifyJpeg(bytes);
            case "png" -> verifyPng(bytes);
            default -> Result.intact(format);
        };
    }

    private static Result verifyJpeg(byte[] bytes) {
        // A complete JPEG ends with the EOI marker FFD9, occasionally followed by padding bytes.
        int tail = Math.max(0, bytes.length - 32);
        for (int i = bytes.length - 2; i >= tail; i--) {
            if ((bytes[i] & 0xFF) == 0xFF && (bytes[i + 1] & 0xFF) == 0xD9) {
                return Result.intact("jpeg");
            }
        }
        return Result.corrupt("jpeg", "The JPEG data is truncated — the upload did not finish.");
    }

    private static Result verifyPng(byte[] bytes) {
        int tail = Math.max(0, bytes.length - 32);
        for (int i = bytes.length - 4; i >= tail; i--) {
            if (bytes[i] == 'I' && bytes[i + 1] == 'E' && bytes[i + 2] == 'N' && bytes[i + 3] == 'D') {
                return Result.intact("png");
            }
        }
        return Result.corrupt("png", "The PNG data is truncated — the upload did not finish.");
    }

    static String detectFormat(byte[] b) {
        if (startsWith(b, 0xFF, 0xD8, 0xFF)) {
            return "jpeg";
        }
        if (startsWith(b, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A)) {
            return "png";
        }
        if (startsWith(b, 'R', 'I', 'F', 'F') && matchesAt(b, 8, 'W', 'E', 'B', 'P')) {
            return "webp";
        }
        if (matchesAt(b, 4, 'f', 't', 'y', 'p')) {
            return "heic";
        }
        if (startsWith(b, 'B', 'M')) {
            return "bmp";
        }
        if (startsWith(b, 'G', 'I', 'F', '8')) {
            return "gif";
        }
        return null;
    }

    private static boolean startsWith(byte[] bytes, int... signature) {
        return matchesAt(bytes, 0, signature);
    }

    private static boolean matchesAt(byte[] bytes, int offset, int... signature) {
        if (bytes.length < offset + signature.length) {
            return false;
        }
        for (int i = 0; i < signature.length; i++) {
            if ((bytes[offset + i] & 0xFF) != (signature[i] & 0xFF)) {
                return false;
            }
        }
        return true;
    }

    private static String extension(String fileName) {
        if (fileName == null) {
            return "unknown";
        }
        int dot = fileName.lastIndexOf('.');
        return dot >= 0 && dot < fileName.length() - 1
                ? fileName.substring(dot + 1).toLowerCase()
                : "unknown";
    }
}
