package com.gitjoop.batch.repoinfo;

import java.net.URI;

public interface RepoImageClient {

    DownloadedImage download(URI uri) throws RepoImageException;
}
