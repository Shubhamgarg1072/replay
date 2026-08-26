package com.replay.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class ReplayAndroidLibraryComposeConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("replay.android.library")

        extensions.configure<LibraryExtension> {
            buildFeatures { compose = true }
        }
        configureComposeDependencies()
    }
}
