package com.gitjoop.batch.collect;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** 테스트용 저장 HTML (src/test/resources/collect). */
final class TrendingSamples {

    /** 2026-11-29 github.com/trending?since=daily 실제 응답 그대로. 레포 16개. */
    static final String DAILY = "collect/trending-daily-2026-11-29.html";
    /** 2026-12-25 github.com/trending?since=weekly 실제 응답. 추적용 서명값(hmac)만 test-hmac으로 바꿈. 레포 15개. */
    static final String WEEKLY = "collect/trending-weekly-2026-12-25.html";
    /** 실제 응답의 앞 9개만. */
    static final String NINE_REPOS = "collect/trending-nine-repos.html";
    /** 실제 응답에서 5위의 총 스타 수만 비움. */
    static final String BLANK_STARS = "collect/trending-blank-stars.html";

    private TrendingSamples() {}

    static String read(String path) {
        try (InputStream in = TrendingSamples.class.getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("샘플 없음: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
