package com.gitjoop.batch.repoinfo;

public final class EncodedImage {

    private final byte[] bytes;
    private final String contentType;
    private final int width;
    private final int height;

    public EncodedImage(byte[] bytes, String contentType, int width, int height) {
        this.bytes = bytes.clone();
        this.contentType = contentType;
        this.width = width;
        this.height = height;
    }

    public byte[] bytes() {
        return bytes.clone();
    }

    public String contentType() {
        return contentType;
    }

    public int width() {
        return width;
    }

    public int height() {
        return height;
    }
}
