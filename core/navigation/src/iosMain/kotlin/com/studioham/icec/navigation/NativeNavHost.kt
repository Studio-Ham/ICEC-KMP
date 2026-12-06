@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

package com.studioham.icec.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.window.ComposeUIViewController
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import platform.Foundation.NSSelectorFromString
import platform.Foundation.valueForKey
import platform.UIKit.UIColor
import platform.UIKit.UIGestureRecognizer
import platform.UIKit.UIGestureRecognizerDelegateProtocol
import platform.UIKit.UINavigationController
import platform.UIKit.UINavigationControllerDelegateProtocol
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIViewController
import platform.UIKit.transitionCoordinator
import platform.darwin.NSObject
import kotlin.native.runtime.GC

/**
 * iOS 26+ host (ADR-0009, ADR-0010): each entry of [navigator] is its own `ComposeUIViewController` in a
 * `UINavigationController`, so native glass inside a screen moves with the native push and pop. [navigator] stays the
 * only navigation state. The host mirrors it, and a finished swipe back is written back into it. The bar stays hidden:
 * the screens draw their own top bars (UX-057).
 *
 * Keep this object alive as long as [controller]: UIKit holds its delegates weakly. [content] must not capture this
 * host or [controller], or the popped screens stay alive (see [entry]).
 *
 * ponytail: one host for the app's whole life; nothing stops its stack collector. Add a `dispose()` that cancels
 * [scope] before a second host (a scene, a test) can come and go.
 */
class NativeNavHost<K : Any>(
    private val navigator: Navigator<K>,
    private val gesture: (K) -> BackGesture,
    private val content: @Composable (K) -> Unit,
) {
    private var entries = emptyList<Entry<K>>()

    /** Popped entries whose ViewModels clear once their controller has left (after the pop animation). */
    private val retired = mutableListOf<Entry<K>>()
    private val callbacks = Callbacks(this)
    private val scope = MainScope()

    private val navigationController =
        UINavigationController(nibName = null, bundle = null).apply {
            setNavigationBarHidden(true, animated = false)
            overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
            view.backgroundColor = UIColor.blackColor
            delegate = callbacks
            // A hidden bar turns the edge swipe off; this delegate turns it back on where [gesture] allows it.
            interactivePopGestureRecognizer?.delegate = callbacks
        }

    /** The root view controller to show. Only [navigator] changes its stack. */
    val controller: UIViewController get() = navigationController

    init {
        sync(animated = false)
        scope.launch { snapshotFlow { navigator.backStack.toList() }.collect { sync(animated = true) } }
    }

    private fun sync(animated: Boolean) {
        navigationController.transitionCoordinator?.let {
            // A push, a pop or a swipe is running: apply the newest stack on the next main-loop turn after it ends,
            // finished or cancelled. By then the coordinator is gone and didShow has trimmed a finished swipe.
            val later = { scope.launch { sync(animated = true) } }
            if (!it.animateAlongsideTransition(null) { _ -> later() }) later()
            return
        }
        val keys = navigator.backStack.toList()
        val kept = entries.map { it.key }.keptDepth(keys)
        retired += entries.drop(kept)
        entries = entries.take(kept) + keys.drop(kept).map(::entry)
        val controllers = entries.map { it.controller }
        if (navigationController.viewControllers != controllers) navigationController.setViewControllers(controllers, animated)
        if (navigationController.transitionCoordinator == null) releaseRetired()
        updateContentSwipe()
    }

    /** `navigationController:didShowViewController:`: the end of every transition, including a finished swipe. */
    internal fun didShow() {
        val count = navigationController.viewControllers.size
        if (count < entries.size) {
            retired += entries.drop(count)
            entries = entries.take(count)
            // The swipe already popped natively; the back stack follows, so the next sync finds nothing to change.
            navigator.trimTo(count)
        }
        // Also applies a stack change that came in during the transition.
        sync(animated = true)
    }

    /**
     * The edge swipe pops natively only where [gesture] allows it. Like the system delegate this one replaces, it
     * refuses the swipe during another transition.
     */
    internal fun canSwipeBack() =
        navigationController.transitionCoordinator == null &&
            navigationController.viewControllers.size == entries.size &&
            entries.size > 1 &&
            gesture(entries.last().key) != BackGesture.Screen

    private fun releaseRetired() {
        if (retired.isEmpty()) return
        retired.forEach { it.release() }
        retired.clear()
        // A popped controller's UIKit and Metal memory goes only when Kotlin collects its wrapper, and native memory
        // does not trigger a collection; ask for one so repeated visits do not pile up (ADR-0009).
        GC.schedule()
    }

    /** iOS 26's full-screen swipe back (`interactiveContentPopGestureRecognizer`) only where [gesture] allows it. */
    private fun updateContentSwipe() {
        val name = "interactiveContentPopGestureRecognizer"
        if (!navigationController.respondsToSelector(NSSelectorFromString(name))) return
        val recognizer = navigationController.valueForKey(name) as? UIGestureRecognizer ?: return
        recognizer.enabled = entries.size > 1 && gesture(entries.last().key) == BackGesture.EdgeAndFullScreen
    }

    /**
     * The controller captures only locals: a lambda that held this host or its [Entry] would close a reference cycle
     * across Kotlin and Objective-C, which Kotlin/Native does not collect, and every popped screen would stay alive.
     */
    private fun entry(key: K): Entry<K> {
        val store = ViewModelStore()
        val owner =
            object : ViewModelStoreOwner {
                override val viewModelStore = store
            }
        // False once popped: the screen leaves composition at once.
        val shown = mutableStateOf(true)
        val content = content
        val controller =
            ComposeUIViewController {
                if (shown.value) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { content(key) }
                }
            }.apply { view.backgroundColor = UIColor.blackColor }
        return Entry(key, controller) {
            shown.value = false
            store.clear()
        }
    }

    private class Entry<K>(
        val key: K,
        val controller: UIViewController,
        val release: () -> Unit,
    )
}

private class Callbacks(
    private val host: NativeNavHost<*>,
) : NSObject(),
    UINavigationControllerDelegateProtocol,
    UIGestureRecognizerDelegateProtocol {
    override fun navigationController(
        navigationController: UINavigationController,
        didShowViewController: UIViewController,
        animated: Boolean,
    ) = host.didShow()

    override fun gestureRecognizerShouldBegin(gestureRecognizer: UIGestureRecognizer) = host.canSwipeBack()
}
