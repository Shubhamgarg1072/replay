package com.replay.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.ProjectDependency
import org.gradle.api.GradleException
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.plugin.KotlinBasePlugin

internal const val TEST_RUNNER = "androidx.test.runner.AndroidJUnitRunner"

/**
 * AGP 9 ships built-in Kotlin support, so the `org.jetbrains.kotlin.android` plugin must not be
 * applied by hand. The Kotlin extension is registered by AGP itself, and only appears once the
 * Android plugin has finished applying — hence the lazy lookup.
 */
internal fun Project.configureKotlinAndroid() {
    plugins.withType(KotlinBasePlugin::class.java) {
        extensions.configure<KotlinAndroidProjectExtension> {
            compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
        }
    }
}

internal fun Project.configureAndroidLibraryDefaults() {
    extensions.configure<LibraryExtension> {
        compileSdk { version = release(libs.int("compileSdk")) }
        defaultConfig {
            minSdk = libs.int("minSdk")
            testInstrumentationRunner = TEST_RUNNER
        }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }
}

internal fun Project.configureAndroidApplicationDefaults() {
    extensions.configure<ApplicationExtension> {
        compileSdk { version = release(libs.int("compileSdk")) }
        defaultConfig {
            minSdk = libs.int("minSdk")
            targetSdk = libs.int("targetSdk")
            testInstrumentationRunner = TEST_RUNNER
        }
        compileOptions {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
    }
}

/** Compose compiler + the BOM-managed Compose dependencies every UI module needs. */
internal fun Project.configureComposeDependencies() {
    pluginManager.apply("org.jetbrains.kotlin.plugin.compose")

    dependencies {
        val bom = platform(libs.lib("androidx-compose-bom"))
        add("implementation", bom)
        add("androidTestImplementation", bom)

        add("implementation", libs.lib("androidx-compose-ui"))
        add("implementation", libs.lib("androidx-compose-ui-graphics"))
        add("implementation", libs.lib("androidx-compose-ui-tooling-preview"))
        add("implementation", libs.lib("androidx-compose-material3"))
        add("implementation", libs.lib("kotlinx-collections-immutable"))

        add("debugImplementation", libs.lib("androidx-compose-ui-tooling"))
        add("debugImplementation", libs.lib("androidx-compose-ui-test-manifest"))
        add("androidTestImplementation", libs.lib("androidx-compose-ui-test-junit4"))
    }
}

private val DECLARABLE_CONFIGURATIONS = listOf(
    "api",
    "implementation",
    "compileOnly",
    "runtimeOnly",
    "debugImplementation",
    "releaseImplementation",
    "testImplementation",
    "androidTestImplementation",
)

/**
 * Architecture rule 1: feature modules depend on :domain, never on :data or :engine.
 * :app is the only module allowed to see both interfaces and implementations.
 */
internal fun Project.forbidProjectDependencies(vararg forbidden: String) {
    val banned = forbidden.toSet()
    afterEvaluate {
        DECLARABLE_CONFIGURATIONS.mapNotNull { configurations.findByName(it) }.forEach { configuration ->
            configuration.dependencies
                .filterIsInstance<ProjectDependency>()
                .firstOrNull { it.path in banned }
                ?.let { offender ->
                    throw GradleException(
                        "$path must not depend on ${offender.path} (REPLAY.md, architecture rule 1). " +
                            "Feature modules depend on :domain only; :app binds implementations via Hilt."
                    )
                }
        }
    }
}
