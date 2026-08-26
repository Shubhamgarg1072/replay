plugins {
    id("replay.android.application")
}

android {
    namespace = "com.replay.app"

    // The report names the build that produced it; there is no auto-update path, so fleet version
    // drift has to be visible.
    buildFeatures { buildConfig = true }

    defaultConfig {
        applicationId = "com.replay.app"
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            optimization {
                enable = false
            }
        }
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":domain"))
    implementation(project(":data"))
    implementation(project(":engine"))
    implementation(project(":feature:cases"))
    implementation(project(":feature:recording"))
    implementation(project(":feature:execution"))
}
