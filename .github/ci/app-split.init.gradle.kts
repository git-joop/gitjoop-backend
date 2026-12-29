val part = gradle.startParameter.projectProperties["appPart"]
val acceptance = "com.gitjoop.acceptance.*"

allprojects {
    if (path == ":app") {
        tasks.withType<Test>().configureEach {
            when (part) {
                "acceptance" -> filter.includeTestsMatching(acceptance)
                "rest" -> filter.excludeTestsMatching(acceptance)
                else -> throw GradleException("[CI] appPart는 acceptance나 rest입니다: $part")
            }
        }
    }
}
