plugins {
    id("replay.android.library")
    id("replay.android.hilt")
}

android {
    namespace = "com.replay.engine"
}

dependencies {
    api(project(":domain"))
    implementation(libs.androidx.core.ktx)
    implementation(project(":core:common"))
}
