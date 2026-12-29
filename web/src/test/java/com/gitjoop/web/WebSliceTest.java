package com.gitjoop.web;

import com.gitjoop.core.admin.AdminOverviewQuery;
import com.gitjoop.core.admin.AdminQueryService;
import com.gitjoop.core.admin.AdminRepoCorrectionService;
import com.gitjoop.core.admin.AdminRepoImageService;
import com.gitjoop.core.admin.AdminRepoQuery;
import com.gitjoop.core.archive.ArchiveQueryService;
import com.gitjoop.core.archive.RepoArchiveQuery;
import com.gitjoop.core.archive.SitemapQuery;
import com.gitjoop.core.config.CoreConfiguration;
import com.gitjoop.core.inquiry.InquiryAdminService;
import com.gitjoop.core.inquiry.InquiryService;
import com.gitjoop.core.ops.DailyOpsStats;
import com.gitjoop.core.port.AdminBatchPort;
import com.gitjoop.core.port.RepoDescriptionPort;
import com.gitjoop.core.port.RepoInfoRefreshPort;
import com.gitjoop.core.repoimage.RepoImageQuery;
import com.gitjoop.core.site.SiteViewConfiguration;
import com.gitjoop.core.subscription.SubscriptionService;
import com.gitjoop.core.testsupport.TestGitjoopProperties;
import com.gitjoop.core.theme.ThemeConfiguration;
import com.gitjoop.mail.bounce.BounceService;
import com.gitjoop.mail.bounce.ResendWebhookVerifier;
import com.gitjoop.mail.render.MailTemplateRenderer;
import com.gitjoop.mail.send.DailyMailService;
import com.gitjoop.web.admin.access.AdminProperties;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * web 화면 테스트 기본 설정: MVC 슬라이스 + 공통 모델 속성에 필요한 core 빈 + 필수 설정값.
 * {@code @WebMvcTest}는 모든 컨트롤러를 띄우므로, 컨트롤러가 쓰는 core 서비스는 목 빈으로 둔다 (gitjoop-docs#59).
 * 필터도 함께 뜨므로 관리 접속 필터({@code admin.access.AdminAccessFilter})가 읽는 {@link AdminProperties}를 등록한다 (BE-037).
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@WebMvcTest
@WebSliceTest.ControllerServiceMocks
@Import({CoreConfiguration.class, SiteViewConfiguration.class, ThemeConfiguration.class, MailTemplateRenderer.class})
@EnableConfigurationProperties(AdminProperties.class)
@TestPropertySource(
        properties = { // 필수 값은 TestGitjoopProperties.REQUIRED와 같은 상수를 쓴다 (TE-011)
            TestGitjoopProperties.PUBLIC_BASE_URL,
            TestGitjoopProperties.OPERATOR_ADDRESS,
            TestGitjoopProperties.FROM_ADDRESS
        })
public @interface WebSliceTest {

    /**
     * 컨트롤러가 주입받는 서비스(core·mail)의 목 빈 목록. web 전체를 띄우는 테스트(예: 실제 포트의
     * {@code archive.ErrorPageServerTest})도 이 애너테이션을 같이 쓰므로, 컨트롤러를 더하는 티켓은 여기에만 한 줄 더한다
     * (gitjoop-docs#59).
     */
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @MockitoBean(types = SubscriptionService.class)
    @MockitoBean(types = {InquiryService.class, InquiryAdminService.class})
    @MockitoBean(types = ArchiveQueryService.class)
    @MockitoBean(types = RepoArchiveQuery.class)
    @MockitoBean(types = SitemapQuery.class)
    @MockitoBean(types = DailyOpsStats.class)
    @MockitoBean(types = RepoImageQuery.class)
    @MockitoBean(types = {BounceService.class, ResendWebhookVerifier.class})
    @MockitoBean(
            types = {AdminQueryService.class, AdminOverviewQuery.class, AdminBatchPort.class, DailyMailService.class})
    @MockitoBean(
            types = {
                AdminRepoQuery.class,
                AdminRepoCorrectionService.class,
                AdminRepoImageService.class,
                RepoInfoRefreshPort.class,
                RepoDescriptionPort.class
            })
    @interface ControllerServiceMocks {}
}
