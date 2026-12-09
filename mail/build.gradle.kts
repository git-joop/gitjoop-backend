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
