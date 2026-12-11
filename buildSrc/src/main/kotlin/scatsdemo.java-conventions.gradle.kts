/*
 * Convention plugin applied by every Java module.
 * - Java 21 toolchain, JUnit 5, AssertJ, Mockito.
 * - Separate `test` (unit: no Docker, network or database) and `integrationTest` (Testcontainers) suites.
 * - JaCoCo coverage gate on unit tests: >= 80% lines per module, >= 90% for `domain` packages.
 *   Adapters (I/O), configuration and application entry points are excluded from the unit gate;
 *   they are covered by integration tests (see CLAUDE.md "Unit testing per module").
 * - Spotless with google-java-format.
 */
plugins {
    java
    jacoco
    id("com.diffplug.spotless")
}

group = "dev.johnlee.scatsdemo"
version = "0.1.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

repositories {
    // Google's mirror of Maven Central first: Maven Central rate-limits shared CI runners (HTTP 429)
    // when a job starts with an empty cache. Same artefacts; mavenCentral() stays as the fallback.
    maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralGoogleMirror" }
    mavenCentral()
}

val junitVersion = "5.12.2"

testing {
    suites {
        val test by getting(JvmTestSuite::class) {
            useJUnitJupiter(junitVersion)
            dependencies {
                implementation("org.assertj:assertj-core:3.27.3")
                implementation("org.mockito:mockito-junit-jupiter:5.17.0")
            }
        }
        register<JvmTestSuite>("integrationTest") {
            useJUnitJupiter(junitVersion)
            dependencies {
                implementation("org.assertj:assertj-core:3.27.3")
            }
            targets.all {
                testTask.configure { shouldRunAfter(test) }
            }
        }
    }
}

// The integration suite sees main classes and main dependencies directly (works even when the
// plain jar is disabled for Spring Boot services).
sourceSets.named("integrationTest") {
    compileClasspath += sourceSets.main.get().output
    runtimeClasspath += sourceSets.main.get().output
}
configurations.named("integrationTestImplementation") { extendsFrom(configurations.implementation.get()) }
configurations.named("integrationTestRuntimeOnly") { extendsFrom(configurations.runtimeOnly.get()) }

tasks.withType<Test>().configureEach {
    // Colima / Docker Desktop socket for Testcontainers when DOCKER_HOST is set by scripts/dev-env.
    environment("TESTCONTAINERS_RYUK_DISABLED", System.getenv("TESTCONTAINERS_RYUK_DISABLED") ?: "false")
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

val coverageExcludes = listOf(
    "**/*Application.class",
    "**/config/**",
    "**/adapter/**",
)

tasks.jacocoTestReport {
    dependsOn(tasks.test)
    classDirectories.setFrom(files(classDirectories.files.map { fileTree(it) { exclude(coverageExcludes) } }))
    reports { xml.required.set(true); html.required.set(true) }
}

tasks.jacocoTestCoverageVerification {
    dependsOn(tasks.test)
    classDirectories.setFrom(files(classDirectories.files.map { fileTree(it) { exclude(coverageExcludes) } }))
    violationRules {
        rule {
            limit { counter = "LINE"; minimum = "0.80".toBigDecimal() }
        }
        rule {
            element = "PACKAGE"
            includes = listOf("dev.johnlee.scatsdemo.*.domain")
            limit { counter = "LINE"; minimum = "0.90".toBigDecimal() }
        }
    }
}

tasks.named("check") {
    dependsOn(tasks.jacocoTestCoverageVerification)
    dependsOn(testing.suites.named("integrationTest"))
}

tasks.register("unitTest") {
    description = "Runs unit tests and the coverage gate only (no Docker)."
    group = "verification"
    dependsOn(tasks.test, tasks.jacocoTestCoverageVerification)
}

spotless {
    java {
        target("src/**/*.java")
        googleJavaFormat("1.28.0")
        removeUnusedImports()
    }
}
