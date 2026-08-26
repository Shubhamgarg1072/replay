plugins {
    id("replay.android.library")
    id("replay.android.hilt")
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.replay.data"

    ksp {
        // Schemas are committed so every migration has a before-and-after to be written against;
        // REPLAY.md rules out ever destroying a database that holds unexported work.
        arg("room.schemaLocation", "$projectDir/schemas")
    }
}

dependencies {
    api(project(":domain"))
    implementation(project(":core:common"))
    implementation(libs.kotlinx.collections.immutable)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.androidx.datastore.preferences)
}
