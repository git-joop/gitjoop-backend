// mail: 메일 렌더링·템플릿, MailSender(Resend·파일), 웹훅 서명 검증, 반송 처리. core에만 의존.
dependencies {
    api(project(":core"))
    api("org.springframework.boot:spring-boot-starter-thymeleaf")
    // Resend HTTP API 호출 (01-backend-setup.md §5.2)
    implementation("org.springframework.boot:spring-boot-starter-restclient")
    implementation("org.springframework.boot:spring-boot-starter-jackson")

    testImplementation(testFixtures(project(":core")))
    testImplementation("org.jsoup:jsoup:1.21.2")
}

// RenderedMailsTest가 web의 static을 읽으므로 그 폴더만 바뀌어도 test가 다시 돈다 (01-backend-setup.md §7, BE-092).
tasks.test {
    inputs.dir("../web/src/main/resources/static")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("webStatic")
}
