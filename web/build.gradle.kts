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

// 다른 모듈의 파일을 읽는 테스트의 입력 (01-backend-setup.md §7, BE-092). 그 파일만 바뀌어도 test가 다시 돈다.
// ConfigFileValuesTest는 app/src/main/resources, ResourceCommentRulesTest는 모든 모듈의 src/main/resources를 읽는다.
tasks.test {
    for (module in listOf("core", "mail", "batch", "app")) {
        inputs.dir("../$module/src/main/resources")
            .withPathSensitivity(PathSensitivity.RELATIVE)
            .withPropertyName("${module}Resources")
    }
}
