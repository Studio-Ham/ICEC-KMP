@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlin.native.runtime.NativeRuntimeApi::class)

package com.studioham.icec

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
 * iOS 26+ host (ADR-0009): each route is its own `ComposeUIViewController` in a `UINavigationController`, so native
 * glass inside a screen moves with the native push and pop. [backStack] stays the only navigation state. The shell
 * mirrors it, and a finished swipe back is written back into it. The bar stays hidden: the screens draw their own
 * approved top bars (UX-057).
 */
internal class NativeNavigationShell(
    private val graph: AppGraph,
) {
    private val backStack = mutableStateListOf<Route>(Route.Home)
    private var entries = emptyList<Entry>()

    /** Popped entries whose ViewModels clear once their controller has left (after the pop animation). */
    private val retired = mutableListOf<Entry>()
    private val callbacks = Callbacks(this)
    private val scope = MainScope()

    val controller =
        UINavigationController(nibName = null, bundle = null).apply {
            setNavigationBarHidden(true, animated = false)
            overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
            view.backgroundColor = UIColor.blackColor
            delegate = callbacks
            // A hidden bar turns the edge swipe off; this delegate turns it back on where UX-057 allows it.
            interactivePopGestureRecognizer?.delegate = callbacks
        }

    init {
        sync(animated = false)
        scope.launch { snapshotFlow { backStack.toList() }.collect { sync(animated = true) } }
    }

    private fun sync(animated: Boolean) {
        controller.transitionCoordinator?.let {
            // A push, a pop or a swipe is running: apply the newest stack on the next main-loop turn after it ends,
            // finished or cancelled. By then the coordinator is gone and didShow has trimmed a finished swipe.
            val later = { scope.launch { sync(animated = true) } }
            if (!it.animateAlongsideTransition(null) { _ -> later() }) later()
            return
        }
        val routes = backStack.toList()
        val kept = entries.map { it.route }.keptDepth(routes)
        retired += entries.drop(kept)
        entries = entries.take(kept) + routes.drop(kept).map(::entry)
        val controllers = entries.map { it.controller }
        if (controller.viewControllers != controllers) controller.setViewControllers(controllers, animated)
        if (controller.transitionCoordinator == null) releaseRetired()
        updateContentSwipe()
    }

    /** `navigationController:didShowViewController:`: the end of every transition, including a finished swipe. */
    fun didShow() {
        val count = controller.viewControllers.size
        if (count < entries.size) {
            retired += entries.drop(count)
            entries = entries.take(count)
            // The swipe already popped natively; the back stack follows, so the next sync finds nothing to change.
            while (backStack.size > count) backStack.removeAt(backStack.lastIndex)
        }
        // Also applies a stack change that came in during the transition.
        sync(animated = true)
    }

    /**
     * The edge swipe pops natively only on screens without their own back handler (UX-057). Like the system delegate
     * this one replaces, it refuses the swipe during another transition.
     */
    fun canSwipeBack() =
        controller.transitionCoordinator == null &&
            controller.viewControllers.size == entries.size &&
            entries.size > 1 &&
            entries.last().route.nativeEdgeSwipe

    private fun releaseRetired() {
        if (retired.isEmpty()) return
        retired.forEach { it.release() }
        retired.clear()
        // A popped controller's UIKit and Metal memory goes only when Kotlin collects its wrapper, and native memory
        // does not trigger a collection; ask for one so repeated visits do not pile up (ADR-0009).
        GC.schedule()
    }

    /** iOS 26's full-screen swipe back (`interactiveContentPopGestureRecognizer`) only where UX-057 allows it. */
    private fun updateContentSwipe() {
        val name = "interactiveContentPopGestureRecognizer"
        if (!controller.respondsToSelector(NSSelectorFromString(name))) return
        val recognizer = controller.valueForKey(name) as? UIGestureRecognizer ?: return
        recognizer.enabled = entries.size > 1 && entries.last().route.contentSwipe
    }

    /**
     * The controller captures only locals: a lambda that held this shell or its [Entry] would close a reference cycle
     * across Kotlin and Objective-C, which Kotlin/Native does not collect, and every popped screen would stay alive.
     */
    private fun entry(route: Route): Entry {
        val store = ViewModelStore()
        val owner =
            object : ViewModelStoreOwner {
                override val viewModelStore = store
            }
        // False once popped: the screen leaves composition at once.
        val shown = mutableStateOf(true)
        val stack = backStack
        val graph = graph
        val controller =
            ComposeUIViewController {
                if (shown.value) {
                    CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { RouteContent(route, stack, graph) }
                }
            }.apply { view.backgroundColor = UIColor.blackColor }
        return Entry(route, controller) {
            shown.value = false
            store.clear()
        }
    }

    private class Entry(
        val route: Route,
        val controller: UIViewController,
        val release: () -> Unit,
    )
}

/**
 * UX-057 swipe table. Basic edit, the mosaic editor, Mochi and Result own a `NavigationBackHandler`: Compose takes their
 * edge swipe and asks, closes or blocks, so the native pop stays off there.
 */
private val Route.nativeEdgeSwipe get() = this is Route.Gallery || this is Route.PhotoPreview || this is Route.FaceAnalysis

private val Route.contentSwipe get() = this is Route.Gallery || this is Route.FaceAnalysis

private class Callbacks(
    private val shell: NativeNavigationShell,
) : NSObject(),
    UINavigationControllerDelegateProtocol,
    UIGestureRecognizerDelegateProtocol {
    override fun navigationController(
        navigationController: UINavigationController,
        didShowViewController: UIViewController,
        animated: Boolean,
    ) = shell.didShow()

    override fun gestureRecognizerShouldBegin(gestureRecognizer: UIGestureRecognizer) = shell.canSwipeBack()
}
