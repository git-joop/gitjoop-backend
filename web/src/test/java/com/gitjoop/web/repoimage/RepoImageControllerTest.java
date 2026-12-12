package com.gitjoop.web.repoimage;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.repoimage.ServedRepoImage;
import com.gitjoop.web.WebSliceTest;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

/** BE-068: 레포 이미지 제공 GET /repo-images/{repoId}-{hash8}.{jpg|png} (02-architecture.md §6.2). */
@WebSliceTest
class RepoImageControllerTest {

    static final byte[] BYTES = {(byte) 0xFF, (byte) 0xD8, 1, 2, 3};

    @Autowired
    MockMvc mvc;

    @Autowired
    RepoImageQuery images;

    @Test
    void 맞는_주소면_바이트와_Content_Type과_1년_불변_캐시를_준다() throws Exception {
        given(images.served(42L, "0a1b2c3d", "jpg")).willReturn(Optional.of(new ServedRepoImage(BYTES, "image/jpeg")));

        mvc.perform(get("/repo-images/42-0a1b2c3d.jpg"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/jpeg"))
                .andExpect(header().string("Cache-Control", "public, max-age=31536000, immutable"))
                .andExpect(content().bytes(BYTES));
    }

    @Test
    void PNG도_준다() throws Exception {
        given(images.served(7L, "ffffffff", "png")).willReturn(Optional.of(new ServedRepoImage(BYTES, "image/png")));

        mvc.perform(get("/repo-images/7-ffffffff.png"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("Cache-Control", "public, max-age=31536000, immutable"));
    }

    @Test
    void 조회가_비면_틀린_해시_숨김_없는_행_모두_404다() throws Exception {
        given(images.served(anyLong(), anyString(), anyString())).willReturn(Optional.empty());

        mvc.perform(get("/repo-images/42-0a1b2c3d.jpg")).andExpect(status().isNotFound());
        verify(images).served(42L, "0a1b2c3d", "jpg");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "42-0a1b2c3d.webp",
                "42-0a1b2c3d.jpeg",
                "42-0a1b2c3.jpg",
                "42-0a1b2c3d0.jpg",
                "42-0A1B2C3D.jpg",
                "x-0a1b2c3d.jpg",
                "0-0a1b2c3d.jpg",
                "42-0a1b2c3d",
                "99999999999999999999-0a1b2c3d.jpg"
            })
    void 주소_모양이_틀리면_조회하지_않고_404다(String file) throws Exception {
        mvc.perform(get("/repo-images/" + file)).andExpect(status().isNotFound());

        verify(images, never()).served(anyLong(), anyString(), anyString());
    }

    @Test
    void 확장자_없는_주소도_404다() throws Exception {
        mvc.perform(get("/repo-images/")).andExpect(status().isNotFound());
    }
}
