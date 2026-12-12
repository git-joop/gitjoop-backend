package com.gitjoop.core.repoimage;

import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RepoImageQuery {

    public static final int HASH_PREFIX_LENGTH = 8;

    private final RepoImageRepository images;

    public RepoImageQuery(RepoImageRepository images) {
        this.images = images;
    }

    @Transactional(readOnly = true)
    public Optional<RepoImageRef> visible(long repoId) {
        return images.findVisibleRef(repoId);
    }

    @Transactional(readOnly = true)
    public Optional<ServedRepoImage> served(long repoId, String hashPrefix, String extension) {
        return images.findById(repoId)
                .filter(image -> !image.isHidden())
                .filter(image -> hashPrefix.length() == HASH_PREFIX_LENGTH
                        && image.getContentHash().startsWith(hashPrefix))
                .filter(image -> RepoImage.extensionOf(image.getContentType()).equals(extension))
                .map(image -> new ServedRepoImage(image.getBytes(), image.getContentType()));
    }
}
