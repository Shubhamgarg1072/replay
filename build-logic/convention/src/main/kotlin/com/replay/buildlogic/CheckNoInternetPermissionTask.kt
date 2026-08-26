package com.replay.buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

/**
 * Fails the build if `INTERNET` reaches the *merged* manifest (REPLAY.md §2).
 *
 * Checking the merged manifest rather than the hand-written one is the point: a transitive library
 * can inject the permission during manifest merge, and "we never typed it" is not the same claim as
 * "the APK cannot open a socket". Replay is local-only, and this is what makes that mechanical
 * rather than a promise in a comment.
 */
abstract class CheckNoInternetPermissionTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val mergedManifest: RegularFileProperty

    @TaskAction
    fun check() {
        val manifest = mergedManifest.get().asFile
        if (!manifest.exists()) return

        val text = manifest.readText()
        val offenders = FORBIDDEN.filter { text.contains(it) }
        if (offenders.isEmpty()) return

        throw GradleException(
            buildString {
                appendLine("Replay is local-only and must not request network access (REPLAY.md §2).")
                appendLine("The merged manifest at ${manifest.path} declares:")
                offenders.forEach { appendLine("  - $it") }
                appendLine()
                appendLine("If this came from a dependency, remove the dependency — do not add a")
                appendLine("tools:node=\"remove\" override. There is no backend and no reason to reach one.")
            },
        )
    }

    private companion object {
        val FORBIDDEN = listOf(
            "android.permission.INTERNET",
            "android.permission.ACCESS_NETWORK_STATE",
        )
    }
}
