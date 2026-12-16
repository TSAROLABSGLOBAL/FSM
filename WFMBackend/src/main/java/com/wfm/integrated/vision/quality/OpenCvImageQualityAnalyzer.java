package com.wfm.integrated.vision.quality;

import java.util.ArrayList;
import java.util.List;
import org.opencv.core.Core;
import org.opencv.core.CvType;
import org.opencv.core.Mat;
import org.opencv.core.MatOfByte;
import org.opencv.core.MatOfDouble;
import org.opencv.core.MatOfFloat;
import org.opencv.core.MatOfInt;
import org.opencv.core.Scalar;
import org.opencv.core.Size;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.springframework.stereotype.Component;

/** Measures image quality with OpenCV. Selected whenever the bundled natives load. */
@Component
public class OpenCvImageQualityAnalyzer implements ImageQualityAnalyzer {

    /** Luminance at or below this counts as crushed to black. */
    private static final int SHADOW_CLIP_LEVEL = 5;

    /** Luminance at or above this counts as blown out to white. */
    private static final int HIGHLIGHT_CLIP_LEVEL = 250;

    /** Noise is read off the quietest part of the frame so texture is not mistaken for grain. */
    private static final double NOISE_PERCENTILE = 0.10;

    @Override
    public String analyzerId() {
        return isAvailable() ? "opencv-" + OpenCvNativeLibrary.version() : "opencv-unavailable";
    }

    @Override
    public boolean isAvailable() {
        return OpenCvNativeLibrary.isLoaded();
    }

    @Override
    public ImageQualityMeasurements measure(byte[] bytes, ImageQualityProperties properties)
            throws ImageDecodeException {
        MatOfByte buffer = new MatOfByte(bytes);
        Mat source = null;
        Mat working = null;
        Mat gray = null;
        try {
            source = Imgcodecs.imdecode(buffer, Imgcodecs.IMREAD_COLOR);
            if (source.empty() || source.width() <= 0 || source.height() <= 0) {
                throw new ImageDecodeException("The image could not be decoded.");
            }
            int width = source.width();
            int height = source.height();

            working = scaleToWorkingSize(source, properties.workingMaxDimension());
            gray = new Mat();
            Imgproc.cvtColor(working, gray, Imgproc.COLOR_BGR2GRAY);

            ChannelStats channels = channelStats(working);
            double[] exposure = exposureClipping(gray);
            double[] luminance = meanAndStdDev(gray);

            return new ImageQualityMeasurements(
                    width,
                    height,
                    source.channels(),
                    blurVariance(gray),
                    sharpness(gray),
                    luminance[0],
                    luminance[1],
                    noiseSigma(gray),
                    meanSaturation(working),
                    channels.minStdDev(),
                    channels.maxDeviation(),
                    exposure[0],
                    exposure[1]);
        } catch (ImageDecodeException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new ImageDecodeException("OpenCV could not analyse the image: " + e.getMessage(), e);
        } finally {
            release(buffer, source, working, gray);
        }
    }

    private static Mat scaleToWorkingSize(Mat source, int maxDimension) {
        int longestEdge = Math.max(source.width(), source.height());
        if (longestEdge <= maxDimension) {
            return source.clone();
        }
        double scale = maxDimension / (double) longestEdge;
        Mat resized = new Mat();
        Imgproc.resize(
                source,
                resized,
                new Size(Math.max(1, Math.round(source.width() * scale)), Math.max(1, Math.round(source.height() * scale))),
                0,
                0,
                Imgproc.INTER_AREA);
        return resized;
    }

    /** Variance of the Laplacian — the standard focus measure. */
    private static double blurVariance(Mat gray) {
        Mat laplacian = new Mat();
        try {
            Imgproc.Laplacian(gray, laplacian, CvType.CV_64F);
            double stdDev = meanAndStdDev(laplacian)[1];
            return stdDev * stdDev;
        } finally {
            release(laplacian);
        }
    }

    /** Tenengrad: mean Sobel gradient magnitude. Complements blur on low-texture subjects. */
    private static double sharpness(Mat gray) {
        Mat dx = new Mat();
        Mat dy = new Mat();
        Mat magnitude = new Mat();
        try {
            Imgproc.Sobel(gray, dx, CvType.CV_32F, 1, 0, 3);
            Imgproc.Sobel(gray, dy, CvType.CV_32F, 0, 1, 3);
            Core.magnitude(dx, dy, magnitude);
            return Core.mean(magnitude).val[0];
        } finally {
            release(dx, dy, magnitude);
        }
    }

    /**
     * Noise is estimated as a low percentile of the local standard deviation, which isolates flat
     * areas of the frame. A plain global standard deviation would score a detailed-but-clean photo as
     * noisy.
     */
    private static double noiseSigma(Mat gray) {
        Mat floats = new Mat();
        Mat localMean = new Mat();
        Mat squares = new Mat();
        Mat meanOfSquares = new Mat();
        Mat variance = new Mat();
        Mat localStdDev = new Mat();
        Mat sorted = new Mat();
        try {
            gray.convertTo(floats, CvType.CV_32F);
            Size window = new Size(7, 7);
            Imgproc.blur(floats, localMean, window);
            Core.multiply(floats, floats, squares);
            Imgproc.blur(squares, meanOfSquares, window);
            Core.subtract(meanOfSquares, localMean.mul(localMean), variance);
            Core.max(variance, new Scalar(0), variance);
            Core.sqrt(variance, localStdDev);

            Mat continuous = localStdDev.isContinuous() ? localStdDev : localStdDev.clone();
            Mat flattened = continuous.reshape(1, 1);
            Core.sort(flattened, sorted, Core.SORT_EVERY_ROW + Core.SORT_ASCENDING);
            if (sorted.cols() == 0) {
                return 0d;
            }
            int index = Math.min(sorted.cols() - 1, (int) Math.floor(sorted.cols() * NOISE_PERCENTILE));
            return sorted.get(0, index)[0];
        } finally {
            release(floats, localMean, squares, meanOfSquares, variance, localStdDev, sorted);
        }
    }

    private static double meanSaturation(Mat bgr) {
        Mat hsv = new Mat();
        List<Mat> planes = new ArrayList<>();
        try {
            Imgproc.cvtColor(bgr, hsv, Imgproc.COLOR_BGR2HSV);
            Core.split(hsv, planes);
            return planes.size() > 1 ? Core.mean(planes.get(1)).val[0] : 0d;
        } finally {
            release(hsv);
            planes.forEach(OpenCvImageQualityAnalyzer::release);
        }
    }

    private record ChannelStats(double minStdDev, double maxDeviation) {}

    private static ChannelStats channelStats(Mat bgr) {
        List<Mat> planes = new ArrayList<>();
        try {
            Core.split(bgr, planes);
            if (planes.isEmpty()) {
                return new ChannelStats(0d, 0d);
            }
            double minStdDev = Double.MAX_VALUE;
            double sumOfMeans = 0d;
            double[] means = new double[planes.size()];
            for (int i = 0; i < planes.size(); i++) {
                double[] stats = meanAndStdDev(planes.get(i));
                means[i] = stats[0];
                sumOfMeans += stats[0];
                minStdDev = Math.min(minStdDev, stats[1]);
            }
            double overallMean = sumOfMeans / planes.size();
            double maxDeviation = 0d;
            if (overallMean > 1d) {
                for (double mean : means) {
                    maxDeviation = Math.max(maxDeviation, Math.abs(mean - overallMean) / overallMean);
                }
            }
            return new ChannelStats(minStdDev, maxDeviation);
        } finally {
            planes.forEach(OpenCvImageQualityAnalyzer::release);
        }
    }

    /** @return {@code [shadowClipPercent, highlightClipPercent]} */
    private static double[] exposureClipping(Mat gray) {
        Mat histogram = new Mat();
        try {
            Imgproc.calcHist(
                    List.of(gray),
                    new MatOfInt(0),
                    new Mat(),
                    histogram,
                    new MatOfInt(256),
                    new MatOfFloat(0f, 256f));
            double total = gray.total();
            if (total <= 0) {
                return new double[] {0d, 0d};
            }
            double shadow = 0d;
            for (int level = 0; level <= SHADOW_CLIP_LEVEL; level++) {
                shadow += histogram.get(level, 0)[0];
            }
            double highlight = 0d;
            for (int level = HIGHLIGHT_CLIP_LEVEL; level < 256; level++) {
                highlight += histogram.get(level, 0)[0];
            }
            return new double[] {shadow / total * 100d, highlight / total * 100d};
        } finally {
            release(histogram);
        }
    }

    /** @return {@code [mean, standardDeviation]} */
    private static double[] meanAndStdDev(Mat mat) {
        MatOfDouble mean = new MatOfDouble();
        MatOfDouble stdDev = new MatOfDouble();
        try {
            Core.meanStdDev(mat, mean, stdDev);
            return new double[] {mean.get(0, 0)[0], stdDev.get(0, 0)[0]};
        } finally {
            release(mean, stdDev);
        }
    }

    private static void release(Mat... mats) {
        for (Mat mat : mats) {
            if (mat != null) {
                mat.release();
            }
        }
    }
}
