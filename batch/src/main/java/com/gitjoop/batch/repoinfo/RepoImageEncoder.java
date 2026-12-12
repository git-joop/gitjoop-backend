package com.gitjoop.batch.repoinfo;

import com.gitjoop.core.repoimage.RepoImage;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;

public final class RepoImageEncoder {

    static final int MAX_SOURCE_SIDE = 4096;
    static final int MAX_WIDTH = 1280;
    static final float JPEG_QUALITY = 0.85f;
    static final Set<String> READ_FORMATS = Set.of("png", "jpeg", "gif");

    private RepoImageEncoder() {}

    public static EncodedImage encode(byte[] source) {
        try {
            BufferedImage firstFrame = readFirstFrame(source);
            BufferedImage resized = cropAndResize(firstFrame);
            return hasTransparency(resized)
                    ? new EncodedImage(writePng(resized), RepoImage.PNG, resized.getWidth(), resized.getHeight())
                    : new EncodedImage(
                            writeJpeg(opaque(resized)), RepoImage.JPEG, resized.getWidth(), resized.getHeight());
        } catch (IOException e) {
            throw new RepoImageException("이미지를 읽거나 다시 쓰지 못함", e);
        }
    }

    private static BufferedImage readFirstFrame(byte[] source) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(source))) {
            if (in == null) {
                throw new RepoImageException("이미지 입력을 만들지 못함");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) {
                throw new RepoImageException("읽을 수 있는 이미지 형식이 아님");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!READ_FORMATS.contains(format)) {
                    throw new RepoImageException("허용하지 않는 이미지 형식: " + format);
                }
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width > MAX_SOURCE_SIDE || height > MAX_SOURCE_SIDE) {
                    throw new RepoImageException("이미지가 " + MAX_SOURCE_SIDE + "px를 넘음: " + width + "x" + height);
                }
                if (width < 2 || height < 1) {
                    throw new RepoImageException("이미지가 너무 작음: " + width + "x" + height);
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        }
    }

    private static BufferedImage cropAndResize(BufferedImage source) {
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        int cropHeight = Math.min(sourceHeight, sourceWidth / 2);
        int cropWidth = cropHeight * 2;
        int x = (sourceWidth - cropWidth) / 2;
        int y = (sourceHeight - cropHeight) / 2;
        int width = Math.min(cropWidth, MAX_WIDTH);
        int height = width / 2;
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, width, height, x, y, x + cropWidth, y + cropHeight, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static boolean hasTransparency(BufferedImage image) {
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) != 0xFF) {
                    return true;
                }
            }
        }
        return false;
    }

    private static BufferedImage opaque(BufferedImage image) {
        BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        try {
            g.drawImage(image, 0, 0, null);
        } finally {
            g.dispose();
        }
        return out;
    }

    private static byte[] writePng(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) {
            throw new RepoImageException("PNG로 쓰지 못함");
        }
        return out.toByteArray();
    }

    private static byte[] writeJpeg(BufferedImage image) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(out)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(JPEG_QUALITY);
            writer.write(null, new IIOImage(image, null, null), param);
        } finally {
            writer.dispose();
        }
        return out.toByteArray();
    }
}
