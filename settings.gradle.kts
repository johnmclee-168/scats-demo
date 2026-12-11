/*
 * Gradle settings for John Lee SCATS Demo: the multi-module Java build.
 * Modules: shared event model (events), field side (simulator, status-processor, bridge)
 * and APIs (site-api, insights-api).
 */
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}

rootProject.name = "scats-demo"

include("events", "simulator", "status-processor", "bridge", "site-api", "insights-api")
