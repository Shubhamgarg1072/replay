package com.replay.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.project

/**
 * :feature:cases, :feature:recording, :feature:execution.
 * Compose UI + :domain + :core:designsystem, and nothing from :data or :engine.
 */
class ReplayAndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("replay.android.library.compose")
        pluginManager.apply("replay.android.hilt")

        forbidProjectDependencies(":data", ":engine")

        dependencies {
            add("implementation", project(":domain"))
            add("implementation", project(":core:common"))
            add("implementation", project(":core:designsystem"))

            add("implementation", libs.lib("androidx-lifecycle-runtime-compose"))
            add("implementation", libs.lib("androidx-lifecycle-viewmodel-compose"))
            add("implementation", libs.lib("androidx-navigation-compose"))
            add("implementation", libs.lib("androidx-hilt-navigation-compose"))
        }
    }
}
