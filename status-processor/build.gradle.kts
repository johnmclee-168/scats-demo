/*
 * status-processor: Kafka Streams application that turns field events into live site status,
 * aggregates, DS estimates, link-loss and detector alerts in PostgreSQL. See docs/architecture.md.
 */
plugins {
    id("scatsdemo.spring-service")
}

dependencies {
    implementation(project(":events"))
    implementation("io.micrometer:micrometer-registry-cloudwatch2")
    implementation(platform("software.amazon.awssdk:bom:2.32.33"))
    implementation("software.amazon.awssdk:cloudwatch")
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.apache.kafka:kafka-streams")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.apache.kafka:kafka-streams-test-utils")
    "integrationTestImplementation"("org.testcontainers:postgresql")
    "integrationTestImplementation"("org.postgresql:postgresql")
    "integrationTestImplementation"("org.flywaydb:flyway-core")
    "integrationTestImplementation"("org.flywaydb:flyway-database-postgresql")
}

// Integration tests apply site-api's Flyway migrations (site-api owns the schema).
sourceSets.named("integrationTest") {
    resources.srcDir(rootProject.file("site-api/src/main/resources/db")) // -> classpath:migration
}
