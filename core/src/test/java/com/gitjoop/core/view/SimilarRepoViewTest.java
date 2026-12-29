package com.gitjoop.core.view;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** FE-036 (gitjoop-docs#314): 비슷한 레포 이름에서 name만 굵게 그리려고 나눈다. */
class SimilarRepoViewTest {

    @Test
    void owner와_name은_fullName을_빗금에서_나눈_값이다() {
        SimilarRepoView view =
                new SimilarRepoView("oxc-project/oxc", "/repos/oxc-project/oxc", new TileView("O", "dev-tools"));
        assertThat(view.owner()).isEqualTo("oxc-project");
        assertThat(view.name()).isEqualTo("oxc");
    }
}
