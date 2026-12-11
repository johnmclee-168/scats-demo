/*
 * buildSrc: hosts the shared convention plugins so every module builds, tests and formats the same way.
 */
plugins {
    `kotlin-dsl`
}

repositories {
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    implementation("com.diffplug.spotless:spotless-plugin-gradle:7.2.1")
    implementation("org.springframework.boot:spring-boot-gradle-plugin:3.5.16")
    implementation("io.spring.gradle:dependency-management-plugin:1.1.7")
}
