// mail: 메일 렌더링·템플릿, MailSender(Resend·파일), 웹훅 서명 검증, 반송 처리. core에만 의존.
dependencies {
    api(project(":core"))
    api("org.springframework.boot:spring-boot-starter-thymeleaf")
}
