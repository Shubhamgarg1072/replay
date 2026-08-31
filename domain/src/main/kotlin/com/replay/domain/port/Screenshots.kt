package com.replay.domain.port

import com.replay.domain.model.CaseId
import com.replay.domain.model.RunId
import com.replay.domain.model.ScreenshotRef

/**
 * Where step screenshots live.
 *
 * **Settles open decision 5: files on internal storage, never blobs in the database.** Three reasons,
 * and the first is the one that decides it. A case row is read on every list render and every editor
 * keystroke, and Room hands back whole rows — a fifty-step case with fifty PNGs in it would be a
 * multi-megabyte read to draw a list of names. Second, [ScreenshotRef] already models a path, and the
 * M5 JSON export is the same bytes as the row, so a blob would have to be base64'd into an export
 * that is supposed to be diffable. Third, an image on disk can be handed to a viewer or a share sheet
 * by path without being copied out of the database first.
 *
 * The cost is that the two can drift: a deleted case leaves orphaned files unless someone deletes
 * them, which is why [deleteFor] exists and why deleting a case calls it.
 */
interface ScreenshotStore {

    /**
     * @return the reference to store on the step, or null when the write failed — a full disk, a
     * revoked directory. A step with no screenshot is ordinary; a step that fails to save because
     * its screenshot could not be written is not.
     */
    suspend fun writeForStep(caseId: CaseId, stepIndex: Int, png: ByteArray): ScreenshotRef?

    /** The failure screenshot for a run, kept apart from a case's own steps. */
    suspend fun writeForRun(runId: RunId, stepIndex: Int, png: ByteArray): ScreenshotRef?

    suspend fun read(ref: ScreenshotRef): ByteArray?

    /** Every screenshot belonging to these cases. Called when a case is deleted. */
    suspend fun deleteFor(caseIds: Collection<CaseId>)
}
