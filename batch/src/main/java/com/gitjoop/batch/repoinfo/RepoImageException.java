package com.gitjoop.batch.repoinfo;

public class RepoImageException extends RuntimeException {

    public RepoImageException(String message) {
        super(message);
    }

    public RepoImageException(String message, Throwable cause) {
        super(message, cause);
    }
}
