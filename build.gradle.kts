import net.ltgt.gradle.errorprone.errorprone
import net.ltgt.gradle.nullaway.nullaway
import org.springframework.boot.gradle.plugin.SpringBootPlugin

plugins {
    id("org.springframework.boot") version "4.2.0" apply false
    id("com.diffplug.spotless") version "8.12.0" apply false
    id("net.ltgt.errorprone") version "5.2.0" apply false
    id("net.ltgt.nullaway") version "3.3.0" apply false
    id("com.autonomousapps.dependency-analysis") version "3.21.0"
    base
}

dependencyAnalysis {
    reporting {
        printBuildHealth(true)
    }
    issues {
        all {
            onAny {
                severity("fail")
            }
            onUnusedDependencies {
                severity("fail")
                excludeRegex("org\\.springframework\\.boot:spring-boot-starter-.*")
            }
            onUsedTransitiveDependencies {
                severity("ignore")
            }
        }
    }
}

tasks.named("check") {
    dependsOn(tasks.named("buildHealth"))
}

subprojects {
    apply(plugin = "java-library")
    apply(plugin = "com.diffplug.spotless")
    apply(plugin = "checkstyle")
    apply(plugin = "net.ltgt.errorprone")
    apply(plugin = "net.ltgt.nullaway")
    apply(plugin = "com.autonomousapps.dependency-analysis")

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
        "errorprone"("com.uber.nullaway:nullaway:0.14.4")
    }

    extensions.configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            palantirJavaFormat("2.103.0")
            removeUnusedImports()
            formatAnnotations()
        }
    }

    extensions.configure<net.ltgt.gradle.nullaway.NullAwayExtension> {
        annotatedPackages.add("com.gitjoop")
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
            error("UnnecessarilyFullyQualified")
            nullaway {
                if (name == "compileJava") error() else disable()
            }
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}
