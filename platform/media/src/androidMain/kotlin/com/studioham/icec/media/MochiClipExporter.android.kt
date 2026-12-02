package com.studioham.icec.media

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.system.Os
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.io.File
import java.util.TimeZone

@Composable
actual fun rememberMochiClipExporter(): MochiClipExporter {
    val context = LocalContext.current
    return remember(context) { AndroidMochiClipExporter(context) }
}

/** [context] is the screen's context, so a share can start the system chooser from it. */
private class AndroidMochiClipExporter(
    private val context: Context,
) : MochiClipExporter {
    /** Saves from its own copy, so Close can delete the temporary clip while the save runs. */
    override suspend fun save(path: String) {
        val copy = withContext(Dispatchers.IO) { prepareSaveCopy(path, context.cacheDir) }
        try {
            AndroidPhotoLibrary(context).saveVideo(copy.absolutePath)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { copy.delete() }
        }
    }

    override suspend fun share(path: String) {
        val copy = withContext(Dispatchers.IO) { prepareShareCopy(path, context.cacheDir) }
        withContext(Dispatchers.Main) {
            val uri = FileProvider.getUriForFile(context, mochiShareAuthority(context.packageName), copy)
            val activity = context.findActivity()
            val chooser = mochiShareIntentSpec(fromActivity = activity != null).toChooserIntent(uri)
            (activity ?: context).startActivity(chooser)
        }
    }
}

internal const val MOCHI_SHARE_DIRECTORY_NAME = "mochi-share"
internal const val MOCHI_SAVE_DIRECTORY_NAME = "mochi-save"

/**
 * A hard link to [sourcePath] in `<cacheDir>/mochi-save`, or a full copy when [link] fails, for one save. The caller
 * deletes it after the save. Each call gets a new name, so two saves never share a file.
 */
internal fun prepareSaveCopy(
    sourcePath: String,
    cacheDir: File,
    link: (String, String) -> Unit = Os::link,
): File {
    val source = File(sourcePath)
    check(source.isFile) { "Missing Mochi clip: $sourcePath" }
    val saveDir = File(cacheDir, MOCHI_SAVE_DIRECTORY_NAME)
    check(saveDir.isDirectory || saveDir.mkdirs() || saveDir.isDirectory) {
        "Could not create save directory: ${saveDir.absolutePath}"
    }
    val target = File.createTempFile("save-", ".mp4", saveDir)
    target.delete()
    if (runCatching { link(source.absolutePath, target.absolutePath) }.isSuccess && target.isFile) return target
    try {
        source.copyTo(target, overwrite = true)
    } catch (e: Exception) {
        runCatching { target.delete() }
        throw mapSaveException(e)
    }
    return target
}

internal fun mochiShareAuthority(packageName: String): String = "$packageName.fileprovider"

/**
 * Copies [sourcePath] into `<cacheDir>/mochi-share/ICEC-mochi-<yyyyMMdd-HHmmss>.mp4` so closing the result screen
 * cannot break a running share. Previous copies in that folder are removed first.
 */
internal fun prepareShareCopy(
    sourcePath: String,
    cacheDir: File,
    epochMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault(),
): File {
    val source = File(sourcePath)
    check(source.isFile) { "Missing Mochi clip: $sourcePath" }
    val shareDir = File(cacheDir, MOCHI_SHARE_DIRECTORY_NAME)
    check(shareDir.isDirectory || shareDir.mkdirs() || shareDir.isDirectory) {
        "Could not create share directory: ${shareDir.absolutePath}"
    }
    shareDir.listFiles()?.forEach { it.deleteRecursively() }
    val target = File(shareDir, mochiClipFileName(epochMillis, timeZone))
    try {
        source.inputStream().use { input ->
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
    } catch (e: Exception) {
        runCatching { target.delete() }
        throw mapSaveException(e)
    }
    return target
}

internal data class MochiShareIntentSpec(
    val action: String,
    val mimeType: String,
    val streamExtraKey: String,
    val sendFlags: Int,
    val chooserFlags: Int,
)

internal fun mochiShareIntentSpec(fromActivity: Boolean): MochiShareIntentSpec =
    MochiShareIntentSpec(
        action = Intent.ACTION_SEND,
        mimeType = MOCHI_VIDEO_MIME_TYPE,
        streamExtraKey = Intent.EXTRA_STREAM,
        sendFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION,
        chooserFlags =
            if (fromActivity) {
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            } else {
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK
            },
    )

internal fun MochiShareIntentSpec.toChooserIntent(uri: Uri): Intent {
    val send =
        Intent(action).apply {
            type = mimeType
            putExtra(streamExtraKey, uri)
            clipData = ClipData.newRawUri(null, uri)
            addFlags(sendFlags)
        }
    return Intent.createChooser(send, null).apply {
        addFlags(chooserFlags)
    }
}

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext?.takeIf { it !== this }?.findActivity()
        else -> null
    }
