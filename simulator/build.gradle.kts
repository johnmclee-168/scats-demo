/*
 * simulator: generates synthetic field traffic (heartbeats, detector counts, cycle reports) to
 * Kafka and daily files per region, with chaos controls for the drills. See docs/architecture.md.
 */
plugins {
    id("scatsdemo.spring-service")
}

dependencies {
    implementation(project(":events"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    "integrationTestImplementation"("org.testcontainers:kafka")
}
