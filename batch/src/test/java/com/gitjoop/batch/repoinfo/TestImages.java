package com.gitjoop.batch.repoinfo;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import javax.imageio.ImageIO;

/** 테스트 그림을 만든다. 실제 이미지 서버는 부르지 않는다. */
final class TestImages {

    private TestImages() {}

    static BufferedImage solid(int width, int height, Color color, int type) {
        BufferedImage image = new BufferedImage(width, height, type);
        Graphics2D g = image.createGraphics();
        g.setColor(color);
        g.fillRect(0, 0, width, height);
        g.dispose();
        return image;
    }

    static byte[] write(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            if (!ImageIO.write(image, format, out)) {
                throw new IllegalStateException("쓸 수 없는 형식: " + format);
            }
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static byte[] opaquePng(int width, int height, Color color) {
        return write(solid(width, height, color, BufferedImage.TYPE_INT_RGB), "png");
    }

    static byte[] opaqueJpeg(int width, int height, Color color) {
        return write(solid(width, height, color, BufferedImage.TYPE_INT_RGB), "jpeg");
    }

    static byte[] transparentPng(int width, int height) {
        return write(solid(width, height, new Color(0, 128, 255, 100), BufferedImage.TYPE_INT_ARGB), "png");
    }
}
