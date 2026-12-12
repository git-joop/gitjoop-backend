package com.gitjoop.acceptance.support;

import com.gitjoop.batch.repoinfo.DownloadedImage;
import com.gitjoop.batch.repoinfo.RepoImageClient;
import com.gitjoop.batch.repoinfo.RepoImageException;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.imageio.ImageIO;

/**
 * 가짜 레포 이미지 받기 (BE-068 {@link RepoImageClient}, TE-017). 주소별로 이미지를 정해 둔다({@link #givenImage}).
 * 정하지 않은 주소는 {@link RepoImageException}을 던진다(모르는 주소를 조용히 성공시키지 않는다).
 * 부른 주소는 {@link #calls()}로 본다. 실제 이미지 호스트를 부르지 않는다.
 */
public class FakeRepoImageClient implements RepoImageClient {

    /** 앱이 받는 이미지 주소의 앞부분({@code RepoImageFetcher}가 이 호스트만 받는다). */
    public static final String HOST = "https://repository-images.githubusercontent.com/";

    private final Map<URI, DownloadedImage> images = new ConcurrentHashMap<>();
    private final List<URI> calls = new CopyOnWriteArrayList<>();

    public void reset() {
        images.clear();
        calls.clear();
    }

    /** {@code url}은 {@code width}×{@code height} 불투명 PNG를 돌려준다. */
    public void givenImage(String url, int width, int height) {
        images.put(URI.create(url), new DownloadedImage(png(width, height), "image/png"));
    }

    public List<URI> calls() {
        return List.copyOf(calls);
    }

    @Override
    public DownloadedImage download(URI uri) {
        calls.add(uri);
        DownloadedImage image = images.get(uri);
        if (image == null) {
            throw new RepoImageException("가짜 이미지 호스트에 정해지지 않은 주소 (acceptance): " + uri);
        }
        return image;
    }

    private static byte[] png(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setColor(new Color(0x3366cc));
            g.fillRect(0, 0, width, height);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }
}
