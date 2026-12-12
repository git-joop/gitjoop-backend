package com.gitjoop.core.repoimage;

import static org.assertj.core.api.Assertions.assertThat;

import com.gitjoop.core.repo.Repo;
import com.gitjoop.core.repo.RepoRepository;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.PostgresContainerConfiguration;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

/** BE-068: repo_image 표(02-architecture.md §4.1)와 화면·제공용 조회(§6.2 레포 이미지 경로). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PostgresContainerConfiguration.class, RepoImageQuery.class})
@TestPropertySource(properties = "spring.jpa.hibernate.ddl-auto=validate")
class RepoImageQueryTest {

    static final Instant NOW = Instant.parse("2026-12-11T18:30:00Z");
    static final byte[] BYTES = "jpeg bytes".getBytes(StandardCharsets.UTF_8);

    @Autowired
    EntityManager em;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RepoRepository repos;

    @Autowired
    RepoImageRepository images;

    @Autowired
    RepoImageQuery query;

    long repoId;

    @BeforeEach
    void setUp() {
        new DatabaseCleaner(jdbc).clean();
        repoId = Objects.requireNonNull(repos.saveAndFlush(new Repo("octo", "cat", LocalDate.of(2026, 12, 1), NOW))
                .getId());
    }

    @Test
    void 저장하면_모든_칸이_남고_hidden은_false_content_hash는_SHA256_hex다() {
        save(RepoImage.JPEG);

        RepoImage row = images.findById(repoId).orElseThrow();
        assertThat(row.getBytes()).isEqualTo(BYTES);
        assertThat(row.getContentType()).isEqualTo("image/jpeg");
        assertThat(row.getWidth()).isEqualTo(1280);
        assertThat(row.getHeight()).isEqualTo(640);
        assertThat(row.getSourceUrl()).isEqualTo("https://repository-images.githubusercontent.com/1/a");
        assertThat(row.getContentHash())
                .isEqualTo("1b48e21282963dfba2ffff3a4c331471242fe42fd0a51161e56df72085c445c9")
                .hasSize(64);
        assertThat(row.isHidden()).isFalse();
        assertThat(row.getFetchedAt()).isEqualTo(NOW);
        assertThat(jdbc.queryForObject("select hidden from repo_image where repo_id = ?", Boolean.class, repoId))
                .isFalse();
    }

    @Test
    void 화면용_조회는_주소와_폭_높이를_주고_숨김이나_없는_행이면_비어_있다() {
        RepoImage saved = save(RepoImage.JPEG);
        String hash8 = saved.getContentHash().substring(0, 8);

        assertThat(query.visible(repoId)).hasValueSatisfying(ref -> {
            assertThat(ref.url()).isEqualTo("/repo-images/" + repoId + "-" + hash8 + ".jpg");
            assertThat(ref.width()).isEqualTo(1280);
            assertThat(ref.height()).isEqualTo(640);
        });
        assertThat(query.visible(repoId + 1)).isEmpty();

        hide();
        assertThat(query.visible(repoId)).isEmpty();
    }

    @Test
    void PNG는_png_확장자_주소다() {
        RepoImage saved = save(RepoImage.PNG);

        assertThat(query.visible(repoId).orElseThrow().url())
                .isEqualTo(
                        "/repo-images/" + repoId + "-" + saved.getContentHash().substring(0, 8) + ".png");
    }

    @Test
    void 제공용_조회는_해시_앞_8글자와_확장자가_맞을_때만_바이트를_준다() {
        RepoImage saved = save(RepoImage.JPEG);
        String hash8 = saved.getContentHash().substring(0, 8);

        assertThat(query.served(repoId, hash8, "jpg")).hasValueSatisfying(image -> {
            assertThat(image.bytes()).isEqualTo(BYTES);
            assertThat(image.contentType()).isEqualTo("image/jpeg");
        });
        assertThat(query.served(repoId, "00000000", "jpg")).as("틀린 해시").isEmpty();
        assertThat(query.served(repoId, saved.getContentHash(), "jpg"))
                .as("해시 전체")
                .isEmpty();
        assertThat(query.served(repoId, hash8, "png")).as("틀린 확장자").isEmpty();
        assertThat(query.served(repoId + 1, hash8, "jpg")).as("없는 행").isEmpty();

        hide();
        assertThat(query.served(repoId, hash8, "jpg")).as("숨김").isEmpty();
    }

    @Test
    void 다시_받아_바꾸면_hidden은_그대로고_content_hash가_바뀐다() {
        RepoImage saved = save(RepoImage.JPEG);
        String before = saved.getContentHash();
        hide();

        RepoImage row = images.findById(repoId).orElseThrow();
        row.replace(
                new byte[] {1, 2, 3},
                RepoImage.PNG,
                600,
                300,
                "https://repository-images.githubusercontent.com/1/b",
                NOW);
        images.saveAndFlush(row);
        em.clear();

        RepoImage after = images.findById(repoId).orElseThrow();
        assertThat(after.isHidden()).isTrue();
        assertThat(after.getContentHash())
                .isNotEqualTo(before)
                .isEqualTo("039058c6f2c0cb492c533b0a4d14ef77cc0f78abccced5287d84a1a2011cfb81");
    }

    @Test
    void 행을_지우는_조회는_있는_행만_지운다() {
        save(RepoImage.JPEG);

        assertThat(images.deleteByRepoId(repoId + 1)).isZero();
        assertThat(images.deleteByRepoId(repoId)).isEqualTo(1);
        assertThat(images.findSourceUrl(repoId)).isEmpty();
    }

    RepoImage save(String contentType) {
        RepoImage saved = images.saveAndFlush(new RepoImage(
                repoId, BYTES, contentType, 1280, 640, "https://repository-images.githubusercontent.com/1/a", NOW));
        em.clear();
        return saved;
    }

    void hide() {
        jdbc.update("update repo_image set hidden = true where repo_id = ?", repoId);
        em.clear();
    }
}
