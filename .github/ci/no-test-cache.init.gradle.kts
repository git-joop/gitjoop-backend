allprojects {
    tasks.withType<Test>().configureEach {
        outputs.doNotCacheIf("CI는 테스트를 늘 돌린다") { true }
    }
}
