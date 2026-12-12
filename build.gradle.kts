import net.ltgt.gradle.errorprone.errorprone
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    id("org.springframework.boot") version "4.2.0" apply false
    id("com.diffplug.spotless") version "8.12.0" apply false
    id("net.ltgt.errorprone") version "5.2.0" apply false
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "checkstyle")
    apply(plugin = "net.ltgt.errorprone")

    group = "com.gitjoop"
    version = "0.0.1-SNAPSHOT"

    repositories {
        mavenCentral()
    }

    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion = JavaLanguageVersion.of(25)
        }
    }

    dependencies {
        // 버전은 Spring Boot BOM을 따른다 (01-backend-setup.md 머리말)
        val bom = platform(SpringBootPlugin.BOM_COORDINATES)
        "api"(bom)
        "annotationProcessor"(bom)
        "testImplementation"(bom)

        "testImplementation"("org.springframework.boot:spring-boot-starter-test")
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")

        "errorprone"("com.google.errorprone:error_prone_core:2.53.0")
    }

    extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            palantirJavaFormat("2.103.0")
            removeUnusedImports()
            formatAnnotations()
        }
    }

    extensions.configure<CheckstyleExtension> {
        toolVersion = "14.5.0"
        configFile = rootProject.file("config/checkstyle/main.xml")
        maxWarnings = 0
        maxErrors = 0
    }

    tasks.withType<Checkstyle>().configureEach {
        if (name != "checkstyleMain") {
            configFile = rootProject.file("config/checkstyle/test.xml")
        }
    }

    tasks.withType<JavaCompile>().configureEach {
        options.encoding = "UTF-8"
        options.compilerArgs.add("-parameters")
        options.compilerArgs.add("-Werror")
        options.errorprone {
            disableWarningsInGeneratedCode = true
            disable("UnicodeInCode")
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}
