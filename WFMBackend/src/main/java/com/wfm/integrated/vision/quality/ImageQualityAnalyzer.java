package com.wfm.integrated.vision.quality;

/** Measures pixel statistics for one image. Implementations must be thread-safe. */
public interface ImageQualityAnalyzer {

    /** Identifier surfaced in the report, e.g. {@code opencv-4.9.0}. */
    String analyzerId();

    boolean isAvailable();

    /**
     * @throws ImageDecodeException when the bytes cannot be decoded into pixels
     */
    ImageQualityMeasurements measure(byte[] bytes, ImageQualityProperties properties) throws ImageDecodeException;

    /** Raised when the image is undecodable, which the pipeline reports as corruption. */
    class ImageDecodeException extends Exception {
        public ImageDecodeException(String message) {
            super(message);
        }

        public ImageDecodeException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
