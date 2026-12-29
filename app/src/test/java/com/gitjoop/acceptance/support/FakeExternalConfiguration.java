package com.gitjoop.acceptance.support;

import com.gitjoop.batch.admin.AdminBatchExecutor;
import com.gitjoop.batch.collect.TrendingClient;
import com.gitjoop.batch.detail.GitHubClient;
import com.gitjoop.batch.llm.LlmClient;
import com.gitjoop.batch.repoinfo.RepoImageClient;
import com.gitjoop.batch.repoinfo.RepoInfoClient;
import com.gitjoop.core.config.GitjoopProperties;
import com.gitjoop.core.inquiry.InquiryAlertExecutor;
import com.gitjoop.core.port.OperatorAlertPort;
import com.gitjoop.core.subscription.VerificationMailExecutor;
import com.gitjoop.core.testsupport.DatabaseCleaner;
import com.gitjoop.core.testsupport.MutableClock;
import com.gitjoop.mail.send.MailSender;
import java.util.List;
import java.util.Set;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 인수 테스트용 가짜 외부 연동과 시계.
 *
 * <ul>
 *   <li>앱의 {@link java.time.Clock}은 {@link MutableClock}이 대신한다 ({@link Primary}).</li>
 *   <li>{@link TrendingClient}·{@link GitHubClient}·{@link LlmClient}·{@link MailSender}·{@link OperatorAlertPort}는 가짜만
 *       남긴다. 각 구현 티켓(BE-002·004·005·008·031)이 만든 실제 구현 빈은 정의 단계에서 지워, 만들어지지도 않는다
 *       (실제 구현 빈의 비밀값 검증·외부 호출이 일어나지 않는다). 운영자 알림은 {@link RecordingOperatorAlerts}에 기록된다.</li>
 *   <li>레포 정보 갱신의 {@link RepoInfoClient}(BE-067, 실제는 GraphQL)와 레포 이미지 받기의 {@link RepoImageClient}(BE-068)도
 *       가짜({@link FakeRepoInfoClient}, {@link FakeRepoImageClient})만 남긴다 (TE-017).</li>
 *   <li>인증 메일 실행기는 동기 실행기({@link VerificationMailExecutor#sync()})가 대신한다 ({@link Primary}).
 *       {@code POST /subscribe} 응답이 온 뒤에는 인증 메일이 이미 {@link RecordingMailSender}에 기록되어 있다
 *       (01-backend-setup.md §7, gitjoop-docs#62, TE-002).</li>
 *   <li>새 문의 알림 실행기도 동기 실행기({@link InquiryAlertExecutor#sync()})가 대신한다 ({@link Primary}). 문의를 저장한 뒤에는
 *       알림이 이미 {@link RecordingOperatorAlerts}에 기록되어 있다 (BE-148).</li>
 *   <li>관리 페이지 배치 실행 실행기는 동기 실행기({@link AdminBatchExecutor#sync()})가 대신한다 ({@link Primary}).
 *       {@code POST /admin/batch} 응답이 온 뒤에는 그날 배치가 끝까지 돌아 있다(폴링 대기 없음, TE-012).</li>
 *   <li>발송 단계의 대기 도구({@link com.gitjoop.batch.support.Pauser})는 기다리지 않고 기록만 하는 {@link RecordingPauser}다
 *       (TE-011, gitjoop-docs#86). 테스트가 발송 단계를 직접 만들 때도 이 빈을 넘긴다.</li>
 * </ul>
 */
@TestConfiguration(proxyBeanMethods = false)
public class FakeExternalConfiguration {

    static final Set<String> FAKE_BEAN_NAMES = Set.of(
            "fakeTrendingClient",
            "fakeGitHubClient",
            "fakeLlmClient",
            "recordingMailSender",
            "recordingOperatorAlerts",
            "fakeRepoInfoClient",
            "fakeRepoImageClient");
    static final List<Class<?>> REPLACED_TYPES = List.of(
            TrendingClient.class,
            GitHubClient.class,
            LlmClient.class,
            MailSender.class,
            OperatorAlertPort.class,
            RepoInfoClient.class,
            RepoImageClient.class);

    @Bean
    @Primary
    MutableClock acceptanceClock() {
        return new MutableClock();
    }

    @Bean
    @Primary
    FakeTrendingClient fakeTrendingClient() {
        return new FakeTrendingClient();
    }

    @Bean
    @Primary
    FakeGitHubClient fakeGitHubClient() {
        return new FakeGitHubClient();
    }

    @Bean
    @Primary
    FakeLlmClient fakeLlmClient(MutableClock acceptanceClock) {
        return new FakeLlmClient(acceptanceClock);
    }

    @Bean
    @Primary
    FakeRepoInfoClient fakeRepoInfoClient() {
        return new FakeRepoInfoClient();
    }

    @Bean
    @Primary
    FakeRepoImageClient fakeRepoImageClient() {
        return new FakeRepoImageClient();
    }

    @Bean
    @Primary
    RecordingMailSender recordingMailSender() {
        return new RecordingMailSender();
    }

    @Bean
    @Primary
    RecordingOperatorAlerts recordingOperatorAlerts(GitjoopProperties properties) {
        return new RecordingOperatorAlerts(properties.site().name());
    }

    /** 인증 메일을 신청 요청 스레드에서 바로 보낸다. 시간 제한 대기 없이 결정적으로 확인하기 위함 (TE-002). */
    @Bean
    @Primary
    VerificationMailExecutor syncVerificationMailExecutor() {
        return VerificationMailExecutor.sync();
    }

    /** 새 문의 알림을 요청 스레드에서 바로 보낸다 (BE-148). */
    @Bean
    @Primary
    InquiryAlertExecutor syncInquiryAlertExecutor() {
        return InquiryAlertExecutor.sync();
    }

    /** 관리 페이지 배치 실행을 요청 스레드에서 바로 돌린다. 인증 메일 동기 실행기와 같은 방식 (TE-012). */
    @Bean
    @Primary
    AdminBatchExecutor syncAdminBatchExecutor() {
        return AdminBatchExecutor.sync();
    }

    /** 발송 속도 대기·429 대기를 실제로 기다리지 않는다. 앱의 발송 단계가 {@code ObjectProvider<Pauser>}로 받는다 (TE-011). */
    @Bean
    RecordingPauser recordingPauser() {
        return new RecordingPauser();
    }

    @Bean
    TestData testData() {
        return new TestData();
    }

    @Bean
    DatabaseCleaner databaseCleaner(JdbcTemplate jdbc) {
        return new DatabaseCleaner(jdbc);
    }

    /** 가짜가 아닌 외부 연동 구현 빈 정의를 지운다. */
    @Bean
    static BeanFactoryPostProcessor removeRealExternalClients() {
        return FakeExternalConfiguration::removeRealBeans;
    }

    private static void removeRealBeans(ConfigurableListableBeanFactory beanFactory) {
        BeanDefinitionRegistry registry = (BeanDefinitionRegistry) beanFactory;
        for (Class<?> type : REPLACED_TYPES) {
            for (String name : beanFactory.getBeanNamesForType(type, true, false)) {
                if (!FAKE_BEAN_NAMES.contains(name) && registry.containsBeanDefinition(name)) {
                    registry.removeBeanDefinition(name);
                }
            }
        }
    }
}
