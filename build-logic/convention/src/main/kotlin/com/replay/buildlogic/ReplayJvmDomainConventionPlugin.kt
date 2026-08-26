package com.replay.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.register

/**
 * :domain and :core:common. Pure Kotlin, plus a guard that fails the build the moment an
 * Android dependency shows up on the compile classpath.
 */
class ReplayJvmDomainConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("replay.jvm.library")

        val classpathEntries = configurations.named("compileClasspath").flatMap { configuration ->
            configuration.incoming.artifacts.resolvedArtifacts.map { resolved ->
                resolved.map { "${it.id.componentIdentifier.displayName}|${it.file.name}" }
            }
        }

        val guard = tasks.register<CheckNoAndroidDependenciesTask>("checkNoAndroidDependencies") {
            group = "verification"
            description = "Fails if an Android dependency reaches this pure-Kotlin module."
            artifacts.set(classpathEntries)
            modulePath.set(listOf(this@with.path))
        }

        tasks.named("check") { dependsOn(guard) }
        tasks.named("compileKotlin") { dependsOn(guard) }
        Unit
    }
}
