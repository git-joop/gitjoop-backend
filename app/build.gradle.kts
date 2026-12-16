// app: 실행 조립 전용. 로직 없음.
plugins {
    id("org.springframework.boot")
}

dependencies {
    implementation("org.springframework.boot:spring-boot-autoconfigure")
    runtimeOnly(project(":batch"))
    runtimeOnly(project(":web"))

    // bootRun 때 루트 compose.yaml(postgres:18)을 함께 띄운다 (01-backend-setup.md §8)
    developmentOnly(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    developmentOnly("org.springframework.boot:spring-boot-docker-compose")

    testImplementation(project(":batch"))
    testImplementation(project(":web"))
    testImplementation(testFixtures(project(":core")))
    testImplementation("org.testcontainers:testcontainers-junit-jupiter")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("com.tngtech.archunit:archunit:1.5.1")
    testImplementation("com.tngtech.archunit:archunit-junit5-api:1.5.1")
    testRuntimeOnly("com.tngtech.archunit:archunit-junit5-engine:1.5.1")
    testImplementation("org.jsoup:jsoup:1.21.2")
}

tasks.named<org.springframework.boot.gradle.tasks.run.BootRun>("bootRun") {
    // compose.yaml이 레포 루트에 있으므로 작업 폴더를 루트로 둔다.
    workingDir = rootProject.projectDir
}

// AgentGuideRulesTest가 레포 루트 CLAUDE.md를 읽으므로 그 파일만 바뀌어도 test가 다시 돈다 (01-backend-setup.md §7, BE-092).
tasks.test {
    inputs.file("../CLAUDE.md")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("agentGuide")
}
