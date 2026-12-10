/*
 * site-api: sites, status, alerts, counts and notes over PostgreSQL + PostGIS, secured as an
 * OAuth 2.0 resource server, with ArcGIS LGA enrichment. See docs/architecture.md.
 */
plugins {
    id("scatsdemo.spring-service")
}

dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web")
    implementation("org.springframework.boot:spring-boot-starter-validation")
    implementation("org.springframework.boot:spring-boot-starter-jdbc")
    implementation("org.springframework.boot:spring-boot-starter-oauth2-resource-server")
    implementation("org.flywaydb:flyway-core")
    implementation("org.flywaydb:flyway-database-postgresql")
    runtimeOnly("org.postgresql:postgresql")

    testImplementation("org.springframework.security:spring-security-test")
    "integrationTestImplementation"("org.springframework.security:spring-security-test")
    "integrationTestImplementation"("org.testcontainers:postgresql")
    "integrationTestImplementation"("org.yaml:snakeyaml")
}
