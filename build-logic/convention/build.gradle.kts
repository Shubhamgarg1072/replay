plugins {
    `kotlin-dsl`
}

group = "com.replay.buildlogic"

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("jvmLibrary") {
            id = "replay.jvm.library"
            implementationClass = "com.replay.buildlogic.ReplayJvmLibraryConventionPlugin"
        }
        register("jvmDomain") {
            id = "replay.jvm.domain"
            implementationClass = "com.replay.buildlogic.ReplayJvmDomainConventionPlugin"
        }
        register("androidLibrary") {
            id = "replay.android.library"
            implementationClass = "com.replay.buildlogic.ReplayAndroidLibraryConventionPlugin"
        }
        register("androidLibraryCompose") {
            id = "replay.android.library.compose"
            implementationClass = "com.replay.buildlogic.ReplayAndroidLibraryComposeConventionPlugin"
        }
        register("hilt") {
            id = "replay.android.hilt"
            implementationClass = "com.replay.buildlogic.ReplayHiltConventionPlugin"
        }
        register("androidFeature") {
            id = "replay.android.feature"
            implementationClass = "com.replay.buildlogic.ReplayAndroidFeatureConventionPlugin"
        }
        register("androidApplication") {
            id = "replay.android.application"
            implementationClass = "com.replay.buildlogic.ReplayAndroidApplicationConventionPlugin"
        }
    }
}
