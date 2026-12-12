package com.gitjoop.core.repoimage;

public final class ServedRepoImage {

    private final byte[] bytes;
    private final String contentType;

    public ServedRepoImage(byte[] bytes, String contentType) {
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
