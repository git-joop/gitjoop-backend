// web: 컨트롤러, 웹 템플릿, static, 웹훅 수신.
// core, mail만 의존한다. batch를 넣지 않아 batch 클래스를 참조하면 컴파일 오류가 난다 (DEC-18).
dependencies {
    api(project(":core"))
    api(project(":mail"))
    api("org.springframework.boot:spring-boot-starter-webmvc")
    api("org.springframework.boot:spring-boot-starter-thymeleaf")

    testImplementation(testFixtures(project(":core")))
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.jsoup:jsoup:1.21.2")
}
