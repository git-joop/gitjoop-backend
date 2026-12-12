package com.gitjoop.batch.repoinfo;

public final class DownloadedImage {

    private final byte[] bytes;
    private final String contentType;

    public DownloadedImage(byte[] bytes, String contentType) {
        this.bytes = bytes.clone();
        this.contentType = contentType;
    }

    public byte[] bytes() {
        return bytes.clone();
    }

    public String contentType() {
        return contentType;
    }
}
