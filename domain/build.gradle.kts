plugins {
    id("replay.jvm.domain")
}

dependencies {
    api(project(":core:common"))
    implementation(libs.kotlinx.collections.immutable)
}
