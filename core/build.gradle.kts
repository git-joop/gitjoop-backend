import java.io.ByteArrayOutputStream
import javax.inject.Inject

// core: 엔티티·리포지토리, 도메인 서비스, 화면·메일 공용 DTO, 설정값, 테마 값, Flyway SQL.
// 다른 모듈에 의존하지 않는다 (01-backend-setup.md §9).
plugins {
    `java-test-fixtures`
}

dependencies {
    api("org.springframework.boot:spring-boot-starter-data-jpa")
    api("org.springframework.boot:spring-boot-starter-flyway")
    api("org.springframework.boot:spring-boot-starter-validation")
    api("org.jspecify:jspecify:1.0.1")
    implementation("tools.jackson.core:jackson-databind")
    runtimeOnly("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    // DB 테스트 기본 설정: 다른 모듈도 testImplementation(testFixtures(project(":core")))로 쓴다.
    testFixturesApi(platform(org.springframework.boot.gradle.plugin.SpringBootPlugin.BOM_COORDINATES))
    testFixturesApi("org.springframework.boot:spring-boot-testcontainers")
    testFixturesApi("org.testcontainers:testcontainers-postgresql")
    testFixturesApi("org.springframework.boot:spring-boot-starter-data-jpa-test")

    testImplementation("org.springframework.boot:spring-boot-starter-data-jpa-test")
}

abstract class CheckMigrationsUnchanged @Inject constructor(private val execOps: ExecOperations) : DefaultTask() {
    @get:Internal
    abstract val repoDir: DirectoryProperty

    @get:Input
    abstract val migrationDir: Property<String>

    @TaskAction
    fun check() {
        val base = comparisonBase()
        if (base == null) {
            logger.lifecycle("[B-7] 비교 기준 없음(origin/main을 찾지 못함): 마이그레이션 검사를 건너뜁니다.")
            return
        }
        val changed = git("diff", "--name-status", base, "--", migrationDir.get())
            .lines()
            .filter { it.isNotBlank() }
            .map { it.split('\t') }
            .filter { !it[0].startsWith("A") }
        if (changed.isNotEmpty()) {
            val messages = changed.joinToString("\n") { cols ->
                val file = cols[1].substringAfterLast('/')
                "[B-7] main에 들어간 마이그레이션 ${file}를 고치거나 지웠습니다(${cols.joinToString(" ")}). " +
                    "되돌리고, 바꿀 내용은 새 파일 V{yyyy}_{MM}_{dd}_{HHmm}__설명.sql로 더하세요. (design/06-code-rules.md B-7)"
            }
            throw GradleException(messages)
        }
        logger.lifecycle("[B-7] 마이그레이션 검사 통과 (비교 기준 ${base.take(12)})")
    }

    private fun comparisonBase(): String? {
        val mainPush = System.getenv("GITHUB_EVENT_NAME") == "push" && System.getenv("GITHUB_REF") == "refs/heads/main"
        if (mainPush) {
            return gitOrNull("rev-parse", "--verify", "--quiet", "HEAD^")
        }
        if (gitOrNull("rev-parse", "--verify", "--quiet", "origin/main") == null) {
            return null
        }
        return gitOrNull("merge-base", "HEAD", "origin/main")
    }

    private fun gitOrNull(vararg args: String): String? {
        val out = ByteArrayOutputStream()
        val result = execOps.exec {
            workingDir = repoDir.get().asFile
            commandLine(listOf("git") + args)
            standardOutput = out
            errorOutput = ByteArrayOutputStream()
            isIgnoreExitValue = true
        }
        return if (result.exitValue == 0) out.toString().trim().ifEmpty { null } else null
    }

    private fun git(vararg args: String): String {
        val out = ByteArrayOutputStream()
        execOps.exec {
            workingDir = repoDir.get().asFile
            commandLine(listOf("git") + args)
            standardOutput = out
        }
        return out.toString()
    }
}

val checkMigrationsUnchanged = tasks.register<CheckMigrationsUnchanged>("checkMigrationsUnchanged") {
    group = "verification"
    description = "main에 들어간 Flyway 마이그레이션 파일을 고치거나 지우지 않았는지 검사한다 (B-7)."
    repoDir = rootProject.layout.projectDirectory
    migrationDir = "core/src/main/resources/db/migration/"
}

tasks.named("check") {
    dependsOn(checkMigrationsUnchanged)
}

// 다른 모듈의 파일을 읽는 테스트의 입력 (01-backend-setup.md §7, BE-092). 그 파일만 바뀌어도 test가 다시 돈다.
// MigrationNamingTest는 app/src/main/resources, QueryPlacementTest는 모든 모듈의 src를 읽는다(core 자신은 이미 입력).
// RepoWordSqlTest는 deploy/sql을 읽는다.
tasks.test {
    inputs.dir("../deploy/sql")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("deploySql")
    inputs.dir("../app/src/main/resources")
        .withPathSensitivity(PathSensitivity.RELATIVE)
        .withPropertyName("appResources")
    for (module in listOf("mail", "batch", "web", "app")) {
        inputs.dir("../$module/src")
            .withPathSensitivity(PathSensitivity.RELATIVE)
            .withPropertyName("${module}Sources")
    }
}
