plugins {
    id("replay.android.library.compose")
}

android {
    namespace = "com.replay.core.designsystem"
}

dependencies {
    // The graph allows :core:designsystem -> :domain; status/selector tokens speak the domain
    // vocabulary so no feature has to re-map Status into a UI enum.
    api(project(":domain"))
    api(libs.kotlinx.collections.immutable)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
