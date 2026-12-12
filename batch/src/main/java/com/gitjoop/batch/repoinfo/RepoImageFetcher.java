package com.gitjoop.batch.repoinfo;

import com.gitjoop.core.log.LogSafe;
import com.gitjoop.core.repoimage.RepoImage;
import com.gitjoop.core.repoimage.RepoImageRepository;
import java.net.URI;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class RepoImageFetcher {

    private static final Logger log = LoggerFactory.getLogger(RepoImageFetcher.class);

    static final String ALLOWED_PREFIX = "https://repository-images.githubusercontent.com/";

    private final RepoImageClient client;
    private final RepoImageRepository images;
    private final TransactionTemplate tx;
    private final Clock clock;

    public RepoImageFetcher(
            RepoImageClient client,
            RepoImageRepository images,
            PlatformTransactionManager transactionManager,
            Clock clock) {
        this.client = client;
        this.images = images;
        this.tx = new TransactionTemplate(transactionManager);
        this.clock = clock;
    }

    public void sync(long repoId, FetchedRepoInfo info) {
        if (!info.usesCustomOpenGraphImage()) {
            images.deleteByRepoId(repoId);
            return;
        }
        String url = info.openGraphImageUrl();
        if (url == null || !url.startsWith(ALLOWED_PREFIX)) {
            return;
        }
        if (images.findSourceUrl(repoId).filter(url::equals).isPresent()) {
            return;
        }
        try {
            DownloadedImage downloaded = client.download(URI.create(url));
            EncodedImage encoded = RepoImageEncoder.encode(downloaded.bytes());
            save(repoId, encoded, url);
        } catch (RepoImageException e) {
            log.warn("레포 {}의 이미지를 맞추지 못해 이전 이미지를 둡니다: {} ({})", repoId, e.getMessage(), LogSafe.describe(e));
        } catch (RuntimeException e) {
            log.warn("레포 {}의 이미지를 맞추지 못해 이전 이미지를 둡니다 ({})", repoId, LogSafe.describe(e));
        }
    }

    private void save(long repoId, EncodedImage encoded, String url) {
        tx.executeWithoutResult(status -> images.findById(repoId)
                .ifPresentOrElse(
                        image -> image.replace(
                                encoded.bytes(),
                                encoded.contentType(),
                                encoded.width(),
                                encoded.height(),
                                url,
                                clock.instant()),
                        () -> images.save(new RepoImage(
                                repoId,
                                encoded.bytes(),
                                encoded.contentType(),
                                encoded.width(),
                                encoded.height(),
                                url,
                                clock.instant()))));
    }
}
