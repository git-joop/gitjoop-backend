// batch: 하루 배치, 미인증 신청 정리, Trending·GitHub·LLM 클라이언트.
// core, mail만 의존한다. web을 넣지 않아 web 클래스를 참조하면 컴파일 오류가 난다 (DEC-18).
dependencies {
    api(project(":core"))
    api(project(":mail"))

    // Trending 스크래핑 (01-backend-setup.md §4.1). Spring Boot BOM에 없어 버전을 적는다.
    implementation("org.jsoup:jsoup:1.21.2")
    // detail: GitHub REST API는 RestClient로 직접 부른다 (01-backend-setup.md §4.2)
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-jackson")
    // detail: README 바뀐 부분·CHANGELOG 추가분 계산 (F-022)
    implementation("io.github.java-diff-utils:java-diff-utils:4.15")
    // analyze: Claude 호출은 Anthropic 공식 Java SDK (01-backend-setup.md §5.1). batch에만 넣는다.
    api("com.anthropic:anthropic-java-core:3.8.0")
    implementation("com.anthropic:anthropic-java-client-okhttp:3.8.0")

    testImplementation(testFixtures(project(":core")))
}

// LocalBatchCommandTest가 app의 application-local.yml을 읽으므로 그 파일만 바뀌어도 test가 다시 돈다 (01-backend-setup.md §7, BE-092).
tasks.test {
    inputs.file("../app/src/main/resources/application-local.yml")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("appLocalConfig")
}
