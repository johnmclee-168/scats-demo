/*
 * events: shared event model for the field side (simulator, status-processor, bridge).
 * Avro schemas come from /schemas/avro (single source of truth, also used by the e2e tests).
 */
plugins {
    id("scatsdemo.java-conventions")
    `java-library`
}

dependencies {
    api("org.apache.avro:avro:1.12.1")
    api("org.apache.kafka:kafka-clients:3.9.2")
    // SERDE_MODE=glue: AWS Glue Schema Registry serialisers (schemas registered by Terraform).
    implementation("software.amazon.glue:schema-registry-serde:1.1.27")
}

sourceSets {
    main {
        resources.srcDir(rootProject.file("schemas"))
    }
}
