plugins {
    id("replay.jvm.domain")
}

dependencies {
    api(project(":core:common"))
    implementation(libs.kotlinx.collections.immutable)

    // Test-only, and deliberately only the runtime — no serialization compiler plugin and no
    // @Serializable on a domain model. The fixture corpus is read as generic JsonElement by
    // `FixtureTrees`; :data owns the DTOs that the production JSON goes through.
    testImplementation(libs.kotlinx.serialization.json)
}
