package com.gitjoop.batch.repoinfo;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.intro.IntroVolume;
import com.gitjoop.core.intro.Introduction;
import com.gitjoop.core.intro.IntroductionRepository;
import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.repoimage.RepoImage;
import com.gitjoop.core.repoimage.RepoImageRepository;
import com.gitjoop.core.run.DailyRun;
import com.gitjoop.core.run.DailyRunRepository;
import com.gitjoop.core.run.DailyRunStatus;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Objects;
import java.util.Optional;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * BE-068 수용 기준: 레포 정보 갱신 결과로 레포 이미지를 맞춘다(02-architecture.md §2.7 ③). 실제 postgres:18, 메모리 가짜 GraphQL·이미지
 * 클라이언트, 테스트 그림으로 확인한다.
 */
@SpringBootTest(
        classes = RepoInfoRefresherTest.App.class,
        properties = {
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
@Import(PostgresContainerConfiguration.class)
class RepoImageRefreshTest {

    static final LocalDate SENT_DAY = LocalDate.of(2026, 12, 1);
    static final LocalDate TODAY = LocalDate.of(2026, 12, 12);
    static final String IMAGE_A = "https://repository-images.githubusercontent.com/1/aaa";
    static final String IMAGE_B = "https://repository-images.githubusercontent.com/1/bbb";
    static final String GENERATED = "https://opengraph.githubassets.com/abc/octo/cat";

    @Autowired
    RepoInfoRefresher refresher;

    @Autowired
    FakeRepoInfoClient info;

    @Autowired
    FakeRepoImageClient images;

    @Autowired
    RepoImageRepository imageRows;

    @Autowired
    MutableClock clock;

    @Autowired
    RepoRepository repos;

    @Autowired
    DailyRunRepository runs;

    @Autowired
    IntroductionRepository introductions;

    @Autowired
    JdbcTemplate jdbc;

    DailyRun sentRun;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        info.reset();
        images.reset();
        clock.set(TODAY, LocalTime.of(3, 30));
        sentRun = runs.save(new DailyRun(SENT_DAY, DailyRunStatus.SENT, clock.instant()));
        images.answers.put(IMAGE_A, new DownloadedImage(TestImages.opaquePng(3000, 1000, Color.BLUE), "image/png"));
        images.answers.put(IMAGE_B, new DownloadedImage(TestImages.opaqueJpeg(800, 600, Color.RED), "image/jpeg"));
    }

    @Test
    void 직접_올린_허용_호스트_이미지만_받아_다시_인코딩해_저장한다() {
        long cat = archived("octo/cat");
        long generated = archived("octo/generated");
        long plain = archived("octo/plain");
        long other = archived("octo/other");
        info.customImages.put("octo/cat", IMAGE_A);
        info.customImages.put("octo/generated", GENERATED);
        info.customImages.put("octo/other", "https://avatars.githubusercontent.com/u/1");

        refresher.refresh();

        assertThat(images.calls).containsExactly(IMAGE_A);
        assertThat(imageRows.findById(generated)).isEmpty();
        assertThat(imageRows.findById(plain)).isEmpty();
        assertThat(imageRows.findById(other)).isEmpty();
        RepoImage row = imageRows.findById(cat).orElseThrow();
        assertThat(row.getSourceUrl()).isEqualTo(IMAGE_A);
        assertThat(row.getContentType()).isEqualTo("image/jpeg");
        assertThat(row.getWidth()).isEqualTo(1280);
        assertThat(row.getHeight()).isEqualTo(640);
        assertThat(row.getContentHash()).matches("[0-9a-f]{64}");
        assertThat(row.isHidden()).isFalse();
        assertThat(row.getFetchedAt()).isEqualTo(clock.instant());
        BufferedImage stored = decode(row.getBytes());
        assertThat(stored.getWidth()).isEqualTo(1280);
        assertThat(stored.getHeight()).isEqualTo(640);
    }

    @Test
    void 허용_호스트와_비슷하기만_한_주소는_부르지_않는다() {
        String[] lookalikes = {
            "https://repository-images.githubusercontent.com.evil.example/x",
            "https://repository-images.githubusercontent.com@evil.example/x",
            "https://repository-images.githubusercontent.com:8443/x",
            "https://REPOSITORY-IMAGES.GITHUBUSERCONTENT.COM/1/aaa",
            "http://repository-images.githubusercontent.com/1/aaa",
            "https://repository-images.githubusercontent.com"
        };
        long[] repoIds = new long[lookalikes.length];
        for (int i = 0; i < lookalikes.length; i++) {
            String name = "octo/lookalike" + i;
            repoIds[i] = archived(name);
            info.customImages.put(name, lookalikes[i]);
            images.answers.put(
                    lookalikes[i], new DownloadedImage(TestImages.opaquePng(200, 100, Color.GREEN), "image/png"));
        }

        refresher.refresh();

        assertThat(images.calls).isEmpty();
        for (long repoId : repoIds) {
            assertThat(imageRows.findById(repoId)).isEmpty();
        }
    }

    @Test
    void 같은_source_url이면_다시_받지_않고_바뀌면_다시_받아_content_hash가_바뀐다() {
        long cat = archived("octo/cat");
        info.customImages.put("octo/cat", IMAGE_A);
        refresher.refresh();
        String firstHash = imageRows.findById(cat).orElseThrow().getContentHash();

        clock.set(TODAY.plusDays(1), LocalTime.of(3, 30));
        refresher.refresh();

        assertThat(images.calls).containsExactly(IMAGE_A);
        assertThat(imageRows.findById(cat).orElseThrow().getContentHash()).isEqualTo(firstHash);

        info.customImages.put("octo/cat", IMAGE_B);
        clock.set(TODAY.plusDays(2), LocalTime.of(3, 30));
        refresher.refresh();

        assertThat(images.calls).containsExactly(IMAGE_A, IMAGE_B);
        RepoImage row = imageRows.findById(cat).orElseThrow();
        assertThat(row.getSourceUrl()).isEqualTo(IMAGE_B);
        assertThat(row.getContentHash()).isNotEqualTo(firstHash);
        assertThat(row.getWidth()).isEqualTo(800);
        assertThat(row.getHeight()).isEqualTo(400);
        assertThat(row.getFetchedAt()).isEqualTo(clock.instant());
    }

    @Test
    void 정보를_받은_날_이미지를_뺀_레포는_행이_지워지고_못_받은_날은_남는다() {
        long batchFailed = archived("octo/batchfailed");
        long gone = archived("octo/gone");
        long removed = archived("octo/removed");
        for (String name : new String[] {"octo/batchfailed", "octo/gone", "octo/removed"}) {
            info.customImages.put(name, IMAGE_A);
        }
        refresher.refresh();
        assertThat(imageRows.findAll()).hasSize(3);
        info.customImages.clear();

        info.missing.add("octo/gone");
        info.failAll = true;
        refresher.refresh();
        assertThat(imageRows.findById(batchFailed)).as("묶음 실패한 날").isPresent();
        assertThat(imageRows.findById(gone)).isPresent();
        assertThat(imageRows.findById(removed)).isPresent();

        info.failAll = false;
        refresher.refresh();

        assertThat(imageRows.findById(gone)).as("응답이 null인 날").isPresent();
        assertThat(imageRows.findById(batchFailed)).as("받은 날 이미지가 빠짐").isEmpty();
        assertThat(imageRows.findById(removed)).isEmpty();
    }

    @Test
    void 받기나_검사가_실패하면_이전_이미지를_그대로_둔다() {
        long cat = archived("octo/cat");
        long big = archived("octo/big");
        info.customImages.put("octo/cat", IMAGE_A);
        info.customImages.put("octo/big", IMAGE_A);
        refresher.refresh();
        RepoImage before = imageRows.findById(cat).orElseThrow();

        String failing = "https://repository-images.githubusercontent.com/1/failing";
        String huge = "https://repository-images.githubusercontent.com/1/huge";
        images.answers.put(huge, new DownloadedImage(TestImages.opaquePng(4097, 100, Color.BLACK), "image/png"));
        info.customImages.put("octo/cat", failing);
        info.customImages.put("octo/big", huge);
        clock.set(TODAY.plusDays(1), LocalTime.of(3, 30));

        Optional<RepoInfoRefresher.Summary> summary = refresher.refresh();

        assertThat(summary).contains(new RepoInfoRefresher.Summary(2, 2, 0, 0));
        assertThat(images.calls).containsExactly(IMAGE_A, IMAGE_A, failing, huge);
        for (long repoId : new long[] {cat, big}) {
            RepoImage after = imageRows.findById(repoId).orElseThrow();
            assertThat(after.getSourceUrl()).isEqualTo(IMAGE_A);
            assertThat(after.getContentHash()).isEqualTo(before.getContentHash());
            assertThat(after.getFetchedAt()).isEqualTo(before.getFetchedAt());
        }
        assertThat(reload("octo/cat").getInfoDate()).as("이미지 실패는 정보 갱신 실패가 아니다").isEqualTo(TODAY.plusDays(1));
    }

    @Test
    void 다시_받아도_hidden은_그대로다() {
        long cat = archived("octo/cat");
        info.customImages.put("octo/cat", IMAGE_A);
        refresher.refresh();
        jdbc.update("update repo_image set hidden = true where repo_id = ?", cat);

        info.customImages.put("octo/cat", IMAGE_B);
        refresher.refresh();

        RepoImage row = imageRows.findById(cat).orElseThrow();
        assertThat(row.getSourceUrl()).isEqualTo(IMAGE_B);
        assertThat(row.isHidden()).isTrue();
    }

    long archived(String fullName) {
        String[] parts = fullName.split("/", -1);
        Repo repo = new Repo(parts[0], parts[1], SENT_DAY, clock.instant());
        repo.setGithubNodeId(FakeRepoInfoClient.nodeIdOf(fullName));
        repo = repos.save(repo);
        introductions.save(new Introduction(sentRun, repo, 1, IntroVolume.FULL, clock.instant()));
        return Objects.requireNonNull(repo.getId());
    }

    Repo reload(String fullName) {
        return repos.findByFullName(fullName).orElseThrow();
    }

    static BufferedImage decode(byte[] bytes) {
        try {
            return ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
