package com.gitjoop.batch.detail;

public record RepoFile(String path, String mode, String type, long size) {

    static final String BLOB = "blob";
    static final String SYMLINK_MODE = "120000";

    boolean isRegularFile() {
        return BLOB.equals(type) && !SYMLINK_MODE.equals(mode);
    }
}
