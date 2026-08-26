package com.replay.buildlogic

import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.register

class ReplayAndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")

        configureAndroidApplicationDefaults()
        configureKotlinAndroid()

        extensions.configure<ApplicationExtension> {
            buildFeatures { compose = true }
        }
        configureComposeDependencies()
        pluginManager.apply("replay.android.hilt")

        dependencies {
            add("implementation", libs.lib("androidx-core-ktx"))
            add("implementation", libs.lib("androidx-activity-compose"))
            add("implementation", libs.lib("androidx-lifecycle-runtime-ktx"))
            add("implementation", libs.lib("androidx-lifecycle-runtime-compose"))
            add("implementation", libs.lib("androidx-navigation-compose"))
            add("implementation", libs.lib("kotlinx-coroutines-android"))
            add("testImplementation", libs.lib("junit"))
            add("androidTestImplementation", libs.lib("androidx-junit"))
        }

        registerNoInternetPermissionCheck()
    }
}

/**
 * Architecture rule: Replay is local-only. Every variant's merged manifest is checked, and the
 * check is wired into `assemble` so it cannot be forgotten.
 */
private fun Project.registerNoInternetPermissionCheck() {
    extensions.configure<ApplicationAndroidComponentsExtension> {
        onVariants { variant ->
            val check = tasks.register<CheckNoInternetPermissionTask>(
                "check${variant.name.replaceFirstChar(Char::uppercase)}NoInternetPermission",
            ) {
                group = "verification"
                description = "Fails if the merged manifest requests network access."
                mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            }
            // `assembleDebug` does not exist yet when onVariants runs, and depending on the
            // already-realised lifecycle `assemble` is silently a no-op. A live filtered collection
            // wires the dependency whenever AGP gets round to creating the task.
            val assembleName = "assemble${variant.name.replaceFirstChar(Char::uppercase)}"
            tasks.matching { it.name == assembleName }.configureEach { dependsOn(check) }
        }
    }
}
