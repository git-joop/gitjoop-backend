// batch: 하루 배치, 미인증 신청 정리, Trending·GitHub·LLM 클라이언트.
// core, mail만 의존한다. web을 넣지 않아 web 클래스를 참조하면 컴파일 오류가 난다 (DEC-18).
dependencies {
    api(project(":core"))
    api(project(":mail"))

    // Trending 스크래핑 (01-backend-setup.md §4.1). Spring Boot BOM에 없어 버전을 적는다.
    implementation("org.jsoup:jsoup:1.21.2")

    testImplementation(testFixtures(project(":core")))
}
