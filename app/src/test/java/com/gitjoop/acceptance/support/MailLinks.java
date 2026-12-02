package com.gitjoop.acceptance.support;

import com.gitjoop.core.testsupport.TestGitjoopProperties;
import java.util.regex.Pattern;

/**
 * 메일에 실리는 링크의 앞부분과 토큰을 꺼내는 정규식 (TE-011). 앱은 테스트 공개 주소
 * ({@link TestGitjoopProperties#PUBLIC_BASE_URL_VALUE})로 링크를 만든다(01-backend-setup.md §6.1). 토큰은 첫 그룹이다.
 */
public final class MailLinks {

    /** 테스트 공개 주소(기준 주소). */
    public static final String BASE_URL = TestGitjoopProperties.PUBLIC_BASE_URL_VALUE;

    /** 인증 메일의 인증 주소 앞부분 (W4a). */
    public static final String VERIFY_URL_PREFIX = BASE_URL + "/subscribe/verify?token=";
    /** 정기 메일의 수신 거부 링크 앞부분 (W6). */
    public static final String UNSUBSCRIBE_URL_PREFIX = BASE_URL + "/unsubscribe?token=";
    /** {@code List-Unsubscribe} 헤더의 원클릭 주소 앞부분. */
    public static final String ONE_CLICK_URL_PREFIX = BASE_URL + "/unsubscribe/one-click?token=";

    /** 인증 주소. 첫 그룹이 토큰. */
    public static final Pattern VERIFY_URL = tokenAfter(VERIFY_URL_PREFIX);
    /** 수신 거부 링크. 첫 그룹이 토큰. */
    public static final Pattern UNSUBSCRIBE_URL = tokenAfter(UNSUBSCRIBE_URL_PREFIX);
    /** {@code List-Unsubscribe} 헤더 값 전체({@code <원클릭 주소>}). 첫 그룹이 토큰. */
    public static final Pattern ONE_CLICK_HEADER =
            Pattern.compile("^<" + Pattern.quote(ONE_CLICK_URL_PREFIX) + "([A-Za-z0-9_-]+)>$");

    private MailLinks() {}

    private static Pattern tokenAfter(String prefix) {
        return Pattern.compile(Pattern.quote(prefix) + "([A-Za-z0-9_-]+)");
    }
}
