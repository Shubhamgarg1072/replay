package com.replay.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.ListProperty
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.TaskAction

/**
 * Fails the build if anything Android-flavoured reaches the compile classpath of a module that
 * is required to stay pure Kotlin (architecture rule 2 in REPLAY.md).
 *
 * Each entry is "<component display name>|<artifact file name>", captured at configuration time
 * so the task stays configuration-cache compatible.
 */
abstract class CheckNoAndroidDependenciesTask : DefaultTask() {

    @get:Input
    abstract val artifacts: ListProperty<String>

    @get:Input
    abstract val modulePath: ListProperty<String>

    @TaskAction
    fun check() {
        val offenders = artifacts.get().filter(::isAndroid).map { it.substringBefore('|') }.distinct().sorted()
        if (offenders.isEmpty()) return

        val path = modulePath.get().firstOrNull() ?: "this module"
        throw GradleException(
            buildString {
                appendLine("$path must stay a pure Kotlin module (REPLAY.md, architecture rule 2).")
                appendLine("Android artifacts found on its compile classpath:")
                offenders.forEach { appendLine("  - $it") }
                appendLine()
                appendLine("Map Android types to pure Kotlin types at the :engine or :data boundary instead.")
            }
        )
    }

    private fun isAndroid(entry: String): Boolean {
        val id = entry.substringBefore('|')
        val file = entry.substringAfter('|')
        if (file.endsWith(".aar")) return true
        return ANDROID_GROUP_PREFIXES.any { id.startsWith(it) }
    }

    private companion object {
        val ANDROID_GROUP_PREFIXES = listOf(
            "com.android.",
            "androidx.",
            "com.google.android.",
            "org.robolectric:",
        )
    }
}
