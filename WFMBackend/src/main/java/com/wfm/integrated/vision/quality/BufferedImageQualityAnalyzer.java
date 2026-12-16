package com.wfm.integrated.vision.quality;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Pure-Java implementation of the same measurements as {@link OpenCvImageQualityAnalyzer}, used when
 * the OpenCV natives cannot load (unsupported CPU architecture, locked-down container, no writable
 * temp dir). Keeping the quality gate working in that case matters more than the marginal accuracy
 * difference, and the formulas and thresholds are shared, so verdicts stay comparable.
 */
@Component
public class BufferedImageQualityAnalyzer implements ImageQualityAnalyzer {

    private static final int SHADOW_CLIP_LEVEL = 5;
    private static final int HIGHLIGHT_CLIP_LEVEL = 250;
    private static final double NOISE_PERCENTILE = 0.10;
    private static final int NOISE_WINDOW_RADIUS = 3;

    @Override
    public String analyzerId() {
        return "java2d-imageio";
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public ImageQualityMeasurements measure(byte[] bytes, ImageQualityProperties properties)
            throws ImageDecodeException {
        BufferedImage source = decode(bytes);
        int width = source.getWidth();
        int height = source.getHeight();

        BufferedImage working = scaleToWorkingSize(source, properties.workingMaxDimension());
        int workWidth = working.getWidth();
        int workHeight = working.getHeight();
        int pixelCount = workWidth * workHeight;

        float[] gray = new float[pixelCount];
        float[] red = new float[pixelCount];
        float[] green = new float[pixelCount];
        float[] blue = new float[pixelCount];
        double saturationSum = 0d;
        long[] histogram = new long[256];

        int[] argb = working.getRGB(0, 0, workWidth, workHeight, null, 0, workWidth);
        for (int i = 0; i < pixelCount; i++) {
            int r = (argb[i] >> 16) & 0xFF;
            int g = (argb[i] >> 8) & 0xFF;
            int b = argb[i] & 0xFF;
            red[i] = r;
            green[i] = g;
            blue[i] = b;
            // Matches OpenCV's COLOR_BGR2GRAY weighting so both analyzers stay comparable.
            float luminance = (float) (0.299 * r + 0.587 * g + 0.114 * b);
            gray[i] = luminance;
            histogram[Math.min(255, Math.max(0, Math.round(luminance)))]++;

            int max = Math.max(r, Math.max(g, b));
            int min = Math.min(r, Math.min(g, b));
            saturationSum += max == 0 ? 0d : 255d * (max - min) / max;
        }

        double[] luminanceStats = meanAndStdDev(gray);
        double[] redStats = meanAndStdDev(red);
        double[] greenStats = meanAndStdDev(green);
        double[] blueStats = meanAndStdDev(blue);
        double overallMean = (redStats[0] + greenStats[0] + blueStats[0]) / 3d;
        double maxDeviation = overallMean > 1d
                ? Math.max(
                        Math.abs(redStats[0] - overallMean),
                        Math.max(Math.abs(greenStats[0] - overallMean), Math.abs(blueStats[0] - overallMean)))
                        / overallMean
                : 0d;

        return new ImageQualityMeasurements(
                width,
                height,
                source.getColorModel().getNumComponents(),
                blurVariance(gray, workWidth, workHeight),
                sharpness(gray, workWidth, workHeight),
                luminanceStats[0],
                luminanceStats[1],
                noiseSigma(gray, workWidth, workHeight),
                saturationSum / pixelCount,
                Math.min(redStats[1], Math.min(greenStats[1], blueStats[1])),
                maxDeviation,
                clippedPercent(histogram, pixelCount, 0, SHADOW_CLIP_LEVEL),
                clippedPercent(histogram, pixelCount, HIGHLIGHT_CLIP_LEVEL, 255));
    }

    private BufferedImage decode(byte[] bytes) throws ImageDecodeException {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
            if (image == null) {
                throw new ImageDecodeException("The image format is not supported or the file is damaged.");
            }
            if (image.getWidth() <= 0 || image.getHeight() <= 0) {
                throw new ImageDecodeException("The image has no pixel data.");
            }
            return image;
        } catch (IOException | ArrayIndexOutOfBoundsException | IllegalArgumentException e) {
            throw new ImageDecodeException("The image could not be decoded: " + e.getMessage(), e);
        }
    }

    private static BufferedImage scaleToWorkingSize(BufferedImage source, int maxDimension) {
        int longestEdge = Math.max(source.getWidth(), source.getHeight());
        double scale = longestEdge <= maxDimension ? 1d : maxDimension / (double) longestEdge;
        int targetWidth = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int targetHeight = Math.max(1, (int) Math.round(source.getHeight() * scale));

        BufferedImage target = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, 0, targetWidth, targetHeight, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /** 4-neighbour Laplacian, the same kernel OpenCV uses at its default aperture. */
    private static double blurVariance(float[] gray, int width, int height) {
        if (width < 3 || height < 3) {
            return 0d;
        }
        double sum = 0d;
        double sumOfSquares = 0d;
        int count = 0;
        for (int y = 1; y < height - 1; y++) {
            int row = y * width;
            for (int x = 1; x < width - 1; x++) {
                int i = row + x;
                double value = gray[i - 1] + gray[i + 1] + gray[i - width] + gray[i + width] - 4 * gray[i];
                sum += value;
                sumOfSquares += value * value;
                count++;
            }
        }
        double mean = sum / count;
        return Math.max(0d, sumOfSquares / count - mean * mean);
    }

    /** Tenengrad: mean 3x3 Sobel gradient magnitude. */
    private static double sharpness(float[] gray, int width, int height) {
        if (width < 3 || height < 3) {
            return 0d;
        }
        double total = 0d;
        int count = 0;
        for (int y = 1; y < height - 1; y++) {
            int row = y * width;
            for (int x = 1; x < width - 1; x++) {
                int i = row + x;
                int up = i - width;
                int down = i + width;
                double dx = (gray[up + 1] + 2 * gray[i + 1] + gray[down + 1])
                        - (gray[up - 1] + 2 * gray[i - 1] + gray[down - 1]);
                double dy = (gray[down - 1] + 2 * gray[down] + gray[down + 1])
                        - (gray[up - 1] + 2 * gray[up] + gray[up + 1]);
                total += Math.sqrt(dx * dx + dy * dy);
                count++;
            }
        }
        return total / count;
    }

    /**
     * Low percentile of the local standard deviation over a sliding window, computed from integral
     * images so the cost stays linear in pixel count.
     */
    private static double noiseSigma(float[] gray, int width, int height) {
        int pixelCount = width * height;
        if (pixelCount == 0) {
            return 0d;
        }
        double[] sums = new double[(width + 1) * (height + 1)];
        double[] squareSums = new double[(width + 1) * (height + 1)];
        int stride = width + 1;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                double value = gray[y * width + x];
                int at = (y + 1) * stride + (x + 1);
                sums[at] = value + sums[at - 1] + sums[at - stride] - sums[at - stride - 1];
                squareSums[at] =
                        value * value + squareSums[at - 1] + squareSums[at - stride] - squareSums[at - stride - 1];
            }
        }

        double[] localStdDev = new double[pixelCount];
        for (int y = 0; y < height; y++) {
            int top = Math.max(0, y - NOISE_WINDOW_RADIUS);
            int bottom = Math.min(height - 1, y + NOISE_WINDOW_RADIUS);
            for (int x = 0; x < width; x++) {
                int left = Math.max(0, x - NOISE_WINDOW_RADIUS);
                int right = Math.min(width - 1, x + NOISE_WINDOW_RADIUS);
                int area = (bottom - top + 1) * (right - left + 1);
                double sum = rectangleSum(sums, stride, top, left, bottom, right);
                double squareSum = rectangleSum(squareSums, stride, top, left, bottom, right);
                double mean = sum / area;
                localStdDev[y * width + x] = Math.sqrt(Math.max(0d, squareSum / area - mean * mean));
            }
        }

        Arrays.sort(localStdDev);
        int index = Math.min(pixelCount - 1, (int) Math.floor(pixelCount * NOISE_PERCENTILE));
        return localStdDev[index];
    }

    private static double rectangleSum(double[] integral, int stride, int top, int left, int bottom, int right) {
        int bottomRight = (bottom + 1) * stride + (right + 1);
        int topRight = top * stride + (right + 1);
        int bottomLeft = (bottom + 1) * stride + left;
        int topLeft = top * stride + left;
        return integral[bottomRight] - integral[topRight] - integral[bottomLeft] + integral[topLeft];
    }

    private static double clippedPercent(long[] histogram, int pixelCount, int fromLevel, int toLevel) {
        if (pixelCount == 0) {
            return 0d;
        }
        long clipped = 0;
        for (int level = fromLevel; level <= toLevel; level++) {
            clipped += histogram[level];
        }
        return clipped / (double) pixelCount * 100d;
    }

    /** @return {@code [mean, standardDeviation]} */
    private static double[] meanAndStdDev(float[] values) {
        if (values.length == 0) {
            return new double[] {0d, 0d};
        }
        double sum = 0d;
        double sumOfSquares = 0d;
        for (float value : values) {
            sum += value;
            sumOfSquares += (double) value * value;
        }
        double mean = sum / values.length;
        double variance = Math.max(0d, sumOfSquares / values.length - mean * mean);
        return new double[] {mean, Math.sqrt(variance)};
    }
}
