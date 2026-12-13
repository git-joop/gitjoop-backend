package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.junit.jupiter.api.Test;

/** BE-068: 레포 이미지 다시 인코딩(02-architecture.md §2.7 ③). 테스트 그림으로 확인한다. */
class RepoImageEncoderTest {

    @Test
    void 넓은_불투명_그림은_가운데를_2대1로_잘라_폭_1280으로_줄이고_JPEG로_쓴다() throws IOException {
        BufferedImage source = TestImages.solid(3000, 1000, Color.RED, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = source.createGraphics();
        g.setColor(Color.BLUE);
        g.fillRect(500, 0, 2000, 1000);
        g.dispose();

        EncodedImage encoded = RepoImageEncoder.encode(TestImages.write(source, "png"));

        assertThat(encoded.contentType()).isEqualTo("image/jpeg");
        assertThat(encoded.width()).isEqualTo(1280);
        assertThat(encoded.height()).isEqualTo(640);
        assertThat(formatOf(encoded.bytes())).isEqualTo("jpeg");
        BufferedImage out = read(encoded.bytes());
        assertThat(out.getWidth()).isEqualTo(1280);
        assertThat(out.getHeight()).isEqualTo(640);
        for (int[] p : new int[][] {{0, 0}, {1279, 0}, {0, 639}, {1279, 639}, {640, 320}}) {
            Color c = new Color(out.getRGB(p[0], p[1]));
            assertThat(c.getBlue()).as("가운데만 남아 바깥 빨강이 없다 %s", c).isGreaterThan(200);
            assertThat(c.getRed()).isLessThan(60);
        }
    }

    @Test
    void 높은_그림은_세로_가운데를_2대1로_자르고_작으면_키우지_않는다() {
        EncodedImage encoded = RepoImageEncoder.encode(TestImages.opaqueJpeg(801, 1200, Color.GREEN));

        assertThat(encoded.contentType()).isEqualTo("image/jpeg");
        assertThat(encoded.width()).isEqualTo(800);
        assertThat(encoded.height()).isEqualTo(400);
        BufferedImage out = read(encoded.bytes());
        assertThat(out.getWidth()).isEqualTo(2 * out.getHeight());
    }

    @Test
    void 투명_PNG는_PNG로_쓰고_투명을_지킨다() {
        EncodedImage encoded = RepoImageEncoder.encode(TestImages.transparentPng(1600, 900));

        assertThat(encoded.contentType()).isEqualTo("image/png");
        assertThat(formatOf(encoded.bytes())).isEqualTo("png");
        assertThat(encoded.width()).isEqualTo(1280);
        assertThat(encoded.height()).isEqualTo(640);
        BufferedImage out = read(encoded.bytes());
        assertThat(out.getColorModel().hasAlpha()).isTrue();
        assertThat(out.getRGB(10, 10) >>> 24).isLessThan(255);
    }

    @Test
    void 투명이_없는_PNG는_JPEG로_쓴다() {
        EncodedImage encoded = RepoImageEncoder.encode(TestImages.opaquePng(600, 300, Color.ORANGE));

        assertThat(encoded.contentType()).isEqualTo("image/jpeg");
        assertThat(encoded.width()).isEqualTo(600);
        assertThat(encoded.height()).isEqualTo(300);
    }

    @Test
    void 움직이는_GIF는_첫_프레임만_쓴다() throws IOException {
        byte[] gif = animatedGif(
                TestImages.solid(400, 200, Color.RED, BufferedImage.TYPE_INT_RGB),
                TestImages.solid(400, 200, Color.GREEN, BufferedImage.TYPE_INT_RGB));

        EncodedImage encoded = RepoImageEncoder.encode(gif);

        assertThat(encoded.contentType()).isEqualTo("image/jpeg");
        Color c = new Color(read(encoded.bytes()).getRGB(200, 100));
        assertThat(c.getRed()).isGreaterThan(200);
        assertThat(c.getGreen()).isLessThan(60);
    }

    @Test
    void 한_변이_4096px를_넘으면_버린다() {
        byte[] wide = TestImages.opaquePng(4097, 10, Color.BLACK);
        byte[] tall = TestImages.opaquePng(10, 4097, Color.BLACK);

        assertThatThrownBy(() -> RepoImageEncoder.encode(wide))
                .isInstanceOf(RepoImageException.class)
                .hasMessageContaining("4096px");
        assertThatThrownBy(() -> RepoImageEncoder.encode(tall))
                .isInstanceOf(RepoImageException.class)
                .hasMessageContaining("4096px");
        EncodedImage edge = RepoImageEncoder.encode(TestImages.opaquePng(4096, 2048, Color.BLACK));
        assertThat(edge.width()).isEqualTo(1280);
    }

    @Test
    void 그림이_아니거나_허용하지_않는_형식이면_실패한다() {
        assertThatThrownBy(() -> RepoImageEncoder.encode("not an image".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(RepoImageException.class);
        byte[] bmp = TestImages.write(TestImages.solid(40, 20, Color.BLACK, BufferedImage.TYPE_INT_RGB), "bmp");
        assertThatThrownBy(() -> RepoImageEncoder.encode(bmp))
                .isInstanceOf(RepoImageException.class)
                .hasMessageContaining("bmp");
    }

    static BufferedImage read(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String formatOf(byte[] bytes) {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            ImageReader reader = ImageIO.getImageReaders(in).next();
            return reader.getFormatName().toLowerCase(Locale.ROOT);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] animatedGif(BufferedImage... frames) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            writer.prepareWriteSequence(null);
            for (BufferedImage frame : frames) {
                writer.writeToSequence(new IIOImage(frame, null, null), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
