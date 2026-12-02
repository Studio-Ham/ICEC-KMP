package com.studioham.icec.media

import androidx.compose.runtime.Composable

/**
 * Saves and shares a finished Mochi clip. Each call works on its own copy named `ICEC-mochi-<yyyyMMdd-HHmmss>.mp4`, so
 * deleting the temporary clip (Close, Back, leaving the screen) cannot break a running save or share.
 */
interface MochiClipExporter {
    /** Saves the MP4 at [path] with [PhotoLibrary.saveVideo]. Throws [SaveException] for a full disk or a missing permission. */
    suspend fun save(path: String)

    /** Opens the system share sheet with the MP4 at [path] and returns once it shows. Throws when it cannot open. */
    suspend fun share(path: String)
}

@Composable
expect fun rememberMochiClipExporter(): MochiClipExporter
