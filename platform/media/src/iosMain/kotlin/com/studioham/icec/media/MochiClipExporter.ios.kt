@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package com.studioham.icec.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGRectMake
import platform.Foundation.NSCocoaErrorDomain
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileWriteOutOfSpaceError
import platform.Foundation.NSLocale
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIViewController
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.UIKit.popoverPresentationController

@Composable
actual fun rememberMochiClipExporter(): MochiClipExporter = remember { IosMochiClipExporter }

/**
 * Copies live in `tmp/mochi-export`: `save/` until PhotoKit has imported the copy, `share/` until the next share. The
 * first use after app start removes copies left by an earlier run.
 */
private object IosMochiClipExporter : MochiClipExporter {
    private val files = NSFileManager.defaultManager
    private val root = NSTemporaryDirectory().trimEnd('/') + "/mochi-export"
    private val library = IosPhotoLibrary()

    init {
        files.removeItemAtPath(root, null)
    }

    override suspend fun save(path: String) {
        val copy = withContext(Dispatchers.IO) { namedCopy(path, "$root/save") }
        try {
            library.saveVideo(copy)
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { files.removeItemAtPath(copy, null) }
        }
    }

    override suspend fun share(path: String) {
        val copy =
            withContext(Dispatchers.IO) {
                files.removeItemAtPath("$root/share", null)
                namedCopy(path, "$root/share")
            }
        withContext(Dispatchers.Main) { present(copy) }
    }

    /** A hard link (a full copy when linking fails) named for the user, in [directory]. */
    private fun namedCopy(
        path: String,
        directory: String,
    ): String =
        memScoped {
            val error = alloc<ObjCObjectVar<NSError?>>()
            check(files.createDirectoryAtPath(directory, true, null, error.ptr)) { error.value?.localizedDescription.orEmpty() }
            val formatter =
                NSDateFormatter().apply {
                    locale = NSLocale(localeIdentifier = "en_US_POSIX")
                    dateFormat = "yyyyMMdd-HHmmss"
                }
            val target = "$directory/ICEC-mochi-${formatter.stringFromDate(NSDate())}.mp4"
            files.removeItemAtPath(target, null)
            if (!files.linkItemAtPath(path, target, null) && !files.copyItemAtPath(path, target, error.ptr)) {
                val failure = error.value
                if (failure?.domain == NSCocoaErrorDomain && failure?.code == NSFileWriteOutOfSpaceError) throw SaveException.NoSpace()
                error(failure?.localizedDescription ?: "Could not copy the Mochi clip")
            }
            target
        }

    /** Presents from the top-most presented controller; on iPad the popover points at the middle of its view. */
    private fun present(path: String) {
        val window =
            UIApplication.sharedApplication.connectedScenes
                .filterIsInstance<UIWindowScene>()
                .flatMap { it.windows.filterIsInstance<UIWindow>() }
                .let { windows -> windows.firstOrNull { it.isKeyWindow() } ?: windows.firstOrNull() }
        var top: UIViewController = window?.rootViewController ?: error("No view controller to share from")
        while (true) top = top.presentedViewController?.takeUnless { it.isBeingDismissed() } ?: break
        val sheet = UIActivityViewController(listOf(NSURL.fileURLWithPath(path)), null)
        sheet.popoverPresentationController?.let { popover ->
            val view = top.view
            popover.sourceView = view
            popover.sourceRect = view.bounds.useContents { CGRectMake(size.width / 2, size.height / 2, 0.0, 0.0) }
            popover.permittedArrowDirections = 0u
        }
        top.presentViewController(sheet, animated = true, completion = null)
    }
}
