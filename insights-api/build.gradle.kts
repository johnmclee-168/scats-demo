/*
 * insights-api: asynchronous, fixed-template insight queries - Athena over the Iceberg lake in AWS,
 * PostgreSQL hot data locally. OAuth 2.0 resource server. See docs/architecture.md.
 */
plugins {
    id("scatsdemo.spring-service")
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation(platform("software.amazon.awssdk:bom:2.32.33"))
    implementation("software.amazon.awssdk:athena")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.security:spring-security-test")
    "integrationTestImplementation"("org.springframework.security:spring-security-test")
    "integrationTestImplementation"("org.testcontainers:postgresql")
    "integrationTestImplementation"("org.postgresql:postgresql")
    "integrationTestImplementation"("org.flywaydb:flyway-core")
    "integrationTestImplementation"("org.flywaydb:flyway-database-postgresql")
}

// Integration tests apply site-api's Flyway migrations (site-api owns the schema).
sourceSets.named("integrationTest") {
    resources.srcDir(rootProject.file("site-api/src/main/resources/db")) // -> classpath:migration
}
