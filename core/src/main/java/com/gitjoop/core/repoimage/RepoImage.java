package com.gitjoop.core.repoimage;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;

@Entity
@Table(name = "repo_image")
public class RepoImage {

    public static final String PNG = "image/png";
    public static final String JPEG = "image/jpeg";

    @Id
    @Column(name = "repo_id")
    private Long repoId;

    @Column(name = "bytes", nullable = false)
    private byte[] bytes;

    @Column(name = "content_type", nullable = false)
    private String contentType;

    @Column(name = "width", nullable = false)
    private int width;

    @Column(name = "height", nullable = false)
    private int height;

    @Column(name = "source_url", nullable = false)
    private String sourceUrl;

    @Column(name = "content_hash", nullable = false)
    private String contentHash;

    @Column(name = "hidden", nullable = false)
    private boolean hidden;

    @Column(name = "fetched_at", nullable = false)
    private Instant fetchedAt;

    protected RepoImage() {}

    public RepoImage(
            long repoId, byte[] bytes, String contentType, int width, int height, String sourceUrl, Instant fetchedAt) {
        extensionOf(contentType);
        this.repoId = repoId;
        this.bytes = bytes.clone();
        this.contentType = contentType;
        this.width = width;
        this.height = height;
        this.sourceUrl = sourceUrl;
        this.contentHash = sha256Hex(bytes);
        this.fetchedAt = fetchedAt;
    }

    public void replace(byte[] bytes, String contentType, int width, int height, String sourceUrl, Instant fetchedAt) {
        extensionOf(contentType);
        this.bytes = bytes.clone();
        this.contentType = contentType;
        this.width = width;
        this.height = height;
        this.sourceUrl = sourceUrl;
        this.contentHash = sha256Hex(bytes);
        this.fetchedAt = fetchedAt;
    }

    public static String extensionOf(String contentType) {
        return switch (contentType) {
            case PNG -> "png";
            case JPEG -> "jpg";
            default -> throw new IllegalArgumentException("레포 이미지는 PNG·JPEG만 저장합니다: " + contentType);
        };
    }

    public static String path(long repoId, String contentHash, String contentType) {
        return "/repo-images/" + repoId + "-" + contentHash.substring(0, RepoImageQuery.HASH_PREFIX_LENGTH) + "."
                + extensionOf(contentType);
    }

    static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256을 쓸 수 없습니다", e);
        }
    }

    public long getRepoId() {
        return repoId;
    }

    public byte[] getBytes() {
        return bytes.clone();
    }

    public String getContentType() {
        return contentType;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public String getContentHash() {
        return contentHash;
    }

    public boolean isHidden() {
        return hidden;
    }

    public void setHidden(boolean hidden) {
        this.hidden = hidden;
    }

    public Instant getFetchedAt() {
        return fetchedAt;
    }
}
