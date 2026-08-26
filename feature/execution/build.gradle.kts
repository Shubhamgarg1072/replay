plugins {
    id("replay.android.feature")
}

android {
    namespace = "com.replay.feature.execution"
}

dependencies {
    // NotificationCompat for the ongoing-run notification; the runner service posts it in M4.
    implementation(libs.androidx.core.ktx)
}
