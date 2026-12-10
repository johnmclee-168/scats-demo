/*
 * bridge: forwards field events from Kafka to Kinesis Data Streams at least once (ADR-001),
 * committing Kafka offsets only after Kinesis accepted the records. See docs/architecture.md.
 */
plugins {
    id("scatsdemo.spring-service")
}

dependencies {
    implementation(project(":events"))
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation(platform("software.amazon.awssdk:bom:2.32.33"))
    implementation("software.amazon.awssdk:kinesis")
    "integrationTestImplementation"("org.testcontainers:kafka")
}
