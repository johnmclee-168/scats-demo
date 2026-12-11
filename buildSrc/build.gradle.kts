/*
 * buildSrc: hosts the shared convention plugins so every module builds, tests and formats the same way.
 */
plugins {
    `kotlin-dsl`
}

repositories {
    // Google's mirror of Maven Central first: Maven Central rate-limits shared CI runners (HTTP 429)
    // when a job starts with an empty cache. Same artefacts; mavenCentral() stays as the fallback.
    maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralGoogleMirror" }
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    implementation("com.diffplug.spotless:spotless-plugin-gradle:7.2.1")
    implementation("org.springframework.boot:spring-boot-gradle-plugin:3.5.16")
    implementation("io.spring.gradle:dependency-management-plugin:1.1.7")
}
