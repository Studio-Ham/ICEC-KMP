package com.studioham.icec.feature.editor.mochi.recording

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.studioham.icec.media.MochiClipExporter
import com.studioham.icec.media.SaveException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal enum class MochiClipSave {
    Ready,
    Saving,
    Saved,
}

internal enum class MochiClipIssue {
    NoSpace,
    NoPermission,
    SaveFailed,
    ShareFailed,
}

/** A shown [issue]; identity, not equality, so the same issue again restarts its timer. */
internal class MochiClipNotice(
    val issue: MochiClipIssue,
)

/**
 * Save and share for one finished clip at [path]. A new clip gets a new instance, so `저장됨` belongs to its clip.
 * The exporter works on its own copy, so a save or share keeps running when the result closes.
 */
internal class MochiClipActions(
    private val path: String,
    private val exporter: MochiClipExporter,
    private val scope: CoroutineScope,
) {
    var save by mutableStateOf(MochiClipSave.Ready)
        private set
    var sharing by mutableStateOf(false)
        private set
    var notice by mutableStateOf<MochiClipNotice?>(null)
        private set

    /** Saves once; after success the clip stays [MochiClipSave.Saved]. A failure shows a notice and allows a retry. */
    fun save() {
        if (save != MochiClipSave.Ready) return
        save = MochiClipSave.Saving
        scope.launch {
            save =
                try {
                    exporter.save(path)
                    MochiClipSave.Saved
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    notice = MochiClipNotice(e.issue(MochiClipIssue.SaveFailed))
                    MochiClipSave.Ready
                }
        }
    }

    fun share() {
        if (sharing) return
        sharing = true
        scope.launch {
            try {
                exporter.share(path)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice = MochiClipNotice(e.issue(MochiClipIssue.ShareFailed))
            } finally {
                sharing = false
            }
        }
    }

    fun dismiss(shown: MochiClipNotice) {
        if (notice === shown) notice = null
    }
}

private fun Exception.issue(other: MochiClipIssue): MochiClipIssue =
    when (this) {
        is SaveException.NoSpace -> MochiClipIssue.NoSpace
        is SaveException.NoPermission -> MochiClipIssue.NoPermission
        else -> other
    }
