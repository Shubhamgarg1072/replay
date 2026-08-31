package com.replay.data.screenshot

import android.content.Context
import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.model.ScreenshotRef
import com.replay.domain.port.ScreenshotStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * [ScreenshotStore] over internal storage — see the port for why files rather than database blobs.
 *
 * Layout is `files/screenshots/cases/<caseId>/<index>.png` and `.../runs/<runId>/<index>.png`. One
 * directory per case is what makes [deleteFor] a directory delete instead of a scan, and it is why a
 * case id has to be safe as a file name — see [safe].
 *
 * A [ScreenshotRef] holds a path *relative to* the screenshots root, never an absolute one. An
 * absolute path embeds `/data/user/0/<package>/`, which changes for a work profile, a second user,
 * and any future rename of the application id — and it would be written into the M5 JSON export, so
 * a case exported on one device would point at a directory that does not exist on another.
 */
@Singleton
class FileScreenshotStore @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dispatchers: DispatcherProvider,
) : ScreenshotStore {

    private val root: File get() = File(context.filesDir, "screenshots")

    override suspend fun writeForStep(caseId: CaseId, stepIndex: Int, png: ByteArray): ScreenshotRef? =
        write("cases/${caseId.value.safe()}/$stepIndex.png", png)

    override suspend fun writeForRun(runId: RunId, stepIndex: Int, png: ByteArray): ScreenshotRef? =
        write("runs/${runId.value.safe()}/$stepIndex.png", png)

    private suspend fun write(relative: String, png: ByteArray): ScreenshotRef? =
        withContext(dispatchers.io) {
            runCatching {
                val file = File(root, relative)
                file.parentFile?.mkdirs()
                file.writeBytes(png)
                ScreenshotRef(relative)
            }.getOrNull()
        }

    override suspend fun read(ref: ScreenshotRef): ByteArray? = withContext(dispatchers.io) {
        runCatching {
            val file = File(root, ref.path)
            // A ref comes off a row that may have been written by an older build or edited by hand
            // in an imported JSON; nothing outside the screenshots directory is ours to read.
            if (!file.canonicalPath.startsWith(root.canonicalPath)) return@runCatching null
            file.takeIf { it.isFile }?.readBytes()
        }.getOrNull()
    }

    override suspend fun deleteFor(caseIds: Collection<CaseId>) = withContext(dispatchers.io) {
        caseIds.forEach { id ->
            runCatching { File(root, "cases/${id.value.safe()}").deleteRecursively() }
        }
    }

    /**
     * A case id is minted as `case-<epochMillis>`, so this never fires today. It exists because the
     * id is also what an imported case brings with it, and a path separator in one would otherwise
     * write outside the store — or, in [deleteFor], delete outside it.
     */
    private fun String.safe(): String = map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }
        .joinToString("")
        .ifEmpty { "unnamed" }
}
