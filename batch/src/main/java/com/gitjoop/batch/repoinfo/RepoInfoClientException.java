package com.gitjoop.batch.repoinfo;

public class RepoInfoClientException extends RuntimeException {

    public RepoInfoClientException(String message, Throwable cause) {
        super(message, cause);
    }

    public RepoInfoClientException(String message) {
        super(message);
    }
}
