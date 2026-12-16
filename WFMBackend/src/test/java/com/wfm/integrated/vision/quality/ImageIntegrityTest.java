package com.wfm.integrated.vision.quality;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ImageIntegrityTest {

    @Test
    void reportsEmptyUploadAsCorrupt() {
        ImageIntegrity.Result result = ImageIntegrity.inspect(new byte[0], "photo.jpg");

        assertThat(result.intact()).isFalse();
        assertThat(result.reason()).contains("empty");
    }

    @Test
    void reportsUnknownContainerAsCorrupt() {
        ImageIntegrity.Result result = ImageIntegrity.inspect(TestImages.garbage(4096), "photo.jpg");

        assertThat(result.intact()).isFalse();
        assertThat(result.format()).isEqualTo("jpg");
        assertThat(result.reason()).contains("not a recognised image");
    }

    @Test
    void reportsImplausiblySmallFileAsCorrupt() {
        byte[] stub = new byte[400];
        stub[0] = (byte) 0xFF;
        stub[1] = (byte) 0xD8;
        stub[2] = (byte) 0xFF;

        ImageIntegrity.Result result = ImageIntegrity.inspect(stub, "photo.jpg");

        assertThat(result.intact()).isFalse();
        assertThat(result.reason()).contains("incomplete");
    }

    @Test
    void reportsTruncatedJpegAsCorrupt() {
        ImageIntegrity.Result result = ImageIntegrity.inspect(TestImages.truncatedJpeg(), "photo.jpg");

        assertThat(result.intact()).isFalse();
        assertThat(result.format()).isEqualTo("jpeg");
        assertThat(result.reason()).contains("truncated");
    }

    @Test
    void reportsTruncatedPngAsCorrupt() {
        ImageIntegrity.Result result = ImageIntegrity.inspect(TestImages.truncatedPng(), "photo.png");

        assertThat(result.intact()).isFalse();
        assertThat(result.format()).isEqualTo("png");
        assertThat(result.reason()).contains("truncated");
    }

    @Test
    void acceptsCompleteJpegAndPng() {
        assertThat(ImageIntegrity.inspect(TestImages.jpeg(TestImages.sharpTiles()), "photo.jpg"))
                .isEqualTo(ImageIntegrity.Result.intact("jpeg"));
        assertThat(ImageIntegrity.inspect(TestImages.png(TestImages.sharpTiles()), "photo.png"))
                .isEqualTo(ImageIntegrity.Result.intact("png"));
    }

    @Test
    void detectsCommonPhoneFormatsFromTheirSignature() {
        assertThat(ImageIntegrity.detectFormat(new byte[] {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0x00}))
                .isEqualTo("jpeg");
        assertThat(ImageIntegrity.detectFormat("RIFF____WEBPVP8 ".getBytes())).isEqualTo("webp");
        assertThat(ImageIntegrity.detectFormat("____ftypheic".getBytes())).isEqualTo("heic");
        assertThat(ImageIntegrity.detectFormat("BM______".getBytes())).isEqualTo("bmp");
        assertThat(ImageIntegrity.detectFormat("GIF89a__".getBytes())).isEqualTo("gif");
        assertThat(ImageIntegrity.detectFormat("not-an-image".getBytes())).isNull();
    }
}
