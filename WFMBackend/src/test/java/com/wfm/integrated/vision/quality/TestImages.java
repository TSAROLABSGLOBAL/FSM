package com.wfm.integrated.vision.quality;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Arrays;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Synthetic images with known defects, so the quality gate can be asserted without checking binary
 * fixtures into the repository.
 */
public final class TestImages {

    private static final int DEFAULT_WIDTH = 1280;
    private static final int DEFAULT_HEIGHT = 960;

    private TestImages() {}

    /**
     * Large flat colour tiles: crisp edges for the focus metrics, wide interiors so the noise estimate
     * has quiet regions to read, and mid-tone values that avoid clipping at either end.
     */
    public static BufferedImage sharpTiles() {
        BufferedImage image = new BufferedImage(DEFAULT_WIDTH, DEFAULT_HEIGHT, BufferedImage.TYPE_INT_RGB);
        int tile = 40;
        for (int y = 0; y < DEFAULT_HEIGHT; y++) {
            for (int x = 0; x < DEFAULT_WIDTH; x++) {
                int index = ((x / tile) + (y / tile) * 3) % 6;
                int red = 45 + (index * 37) % 160;
                int green = 45 + (index * 71) % 160;
                int blue = 45 + (index * 113) % 160;
                image.setRGB(x, y, (red << 16) | (green << 8) | blue);
            }
        }
        return image;
    }

    public static BufferedImage solid(int red, int green, int blue) {
        BufferedImage image = new BufferedImage(DEFAULT_WIDTH, DEFAULT_HEIGHT, BufferedImage.TYPE_INT_RGB);
        int rgb = (red << 16) | (green << 8) | blue;
        for (int y = 0; y < DEFAULT_HEIGHT; y++) {
            for (int x = 0; x < DEFAULT_WIDTH; x++) {
                image.setRGB(x, y, rgb);
            }
        }
        return image;
    }

    /** Two box-blur passes turn every tile edge into a long ramp, collapsing the Laplacian variance. */
    public static BufferedImage blurred() {
        return boxBlur(boxBlur(sharpTiles(), 9), 9);
    }

    public static BufferedImage scaled(BufferedImage source, int width, int height) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int sourceX = Math.min(source.getWidth() - 1, x * source.getWidth() / width);
                int sourceY = Math.min(source.getHeight() - 1, y * source.getHeight() / height);
                target.setRGB(x, y, source.getRGB(sourceX, sourceY));
            }
        }
        return target;
    }

    public static byte[] png(BufferedImage image) {
        return encode(image, "png");
    }

    public static byte[] jpeg(BufferedImage image) {
        return encode(image, "jpg");
    }

    /** A JPEG missing its trailing EOI marker, mimicking an upload cut short mid-transfer. */
    public static byte[] truncatedJpeg() {
        byte[] complete = jpeg(sharpTiles());
        return Arrays.copyOf(complete, complete.length - 64);
    }

    public static byte[] truncatedPng() {
        byte[] complete = png(sharpTiles());
        return Arrays.copyOf(complete, complete.length - 64);
    }

    /** Random bytes with no recognisable container signature. */
    public static byte[] garbage(int length) {
        byte[] bytes = new byte[length];
        new Random(42).nextBytes(bytes);
        // Guarantee the first bytes cannot be mistaken for a known signature.
        bytes[0] = 'Z';
        bytes[1] = 'Z';
        bytes[2] = 'Z';
        bytes[3] = 'Z';
        bytes[4] = 'Z';
        bytes[5] = 'Z';
        bytes[6] = 'Z';
        bytes[7] = 'Z';
        return bytes;
    }

    private static BufferedImage boxBlur(BufferedImage source, int radius) {
        int width = source.getWidth();
        int height = source.getHeight();
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                long red = 0;
                long green = 0;
                long blue = 0;
                int samples = 0;
                for (int dy = -radius; dy <= radius; dy++) {
                    int sampleY = Math.clamp(y + dy, 0, height - 1);
                    for (int dx = -radius; dx <= radius; dx++) {
                        int sampleX = Math.clamp(x + dx, 0, width - 1);
                        int rgb = source.getRGB(sampleX, sampleY);
                        red += (rgb >> 16) & 0xFF;
                        green += (rgb >> 8) & 0xFF;
                        blue += rgb & 0xFF;
                        samples++;
                    }
                }
                target.setRGB(
                        x,
                        y,
                        (((int) (red / samples)) << 16) | (((int) (green / samples)) << 8) | ((int) (blue / samples)));
            }
        }
        return target;
    }

    private static byte[] encode(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, out)) {
                throw new IllegalStateException("No ImageIO writer for " + format);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
