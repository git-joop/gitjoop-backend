package com.gitjoop.core.admin;

import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.repoimage.RepoImageRepository;
import com.gitjoop.core.repoimage.ServedRepoImage;
import com.gitjoop.core.view.admin.AdminNotice;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AdminRepoImageService {

    private final RepoRepository repos;
    private final RepoImageRepository images;

    public AdminRepoImageService(RepoRepository repos, RepoImageRepository images) {
        this.repos = repos;
        this.images = images;
    }

    @Transactional(readOnly = true)
    public Optional<ServedRepoImage> image(String fullName) {
        return repos.findBestByFullNameIgnoreCase(fullName)
                .flatMap(repo -> images.findById(Objects.requireNonNull(repo.getId())))
                .map(image -> new ServedRepoImage(image.getBytes(), image.getContentType()));
    }

    @Transactional
    public Optional<AdminNotice> setHidden(String fullName, boolean hidden) {
        return repos.findBestByFullNameIgnoreCase(fullName)
                .map(repo -> images.findById(Objects.requireNonNull(repo.getId()))
                        .map(image -> {
                            image.setHidden(hidden);
                            return hidden ? AdminNotice.IMAGE_HIDDEN : AdminNotice.IMAGE_SHOWN;
                        })
                        .orElse(AdminNotice.IMAGE_NONE));
    }
}
