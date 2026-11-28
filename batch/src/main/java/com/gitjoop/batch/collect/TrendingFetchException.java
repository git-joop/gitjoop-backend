package com.gitjoop.batch.collect;

public class TrendingFetchException extends RuntimeException {

    public TrendingFetchException(String message, Throwable cause) {
        super(message, cause);
    }

    public TrendingFetchException(String message) {
        super(message);
    }
}
