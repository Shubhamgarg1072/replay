// Top-level build file. Shared configuration lives in build-logic convention plugins;
// versions live in gradle/libs.versions.toml.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    // Declared here so the convention plugins can apply them by id in any module.
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}
