package com.studioham.icec

import androidx.compose.animation.EnterExitState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import com.studioham.icec.designsystem.LocalNativeGlassEnabled
import com.studioham.icec.face.FaceBounds
import com.studioham.icec.feature.editor.BasicEditScreen
import com.studioham.icec.feature.editor.BasicEditViewModel
import com.studioham.icec.feature.editor.EditorScreen
import com.studioham.icec.feature.editor.EditorViewModel
import com.studioham.icec.feature.editor.FaceAnalysisScreen
import com.studioham.icec.feature.editor.FaceAnalysisViewModel
import com.studioham.icec.feature.editor.PhotoPreviewScreen
import com.studioham.icec.feature.editor.mochi.MochiEditScreen
import com.studioham.icec.feature.editor.mochi.MochiEditViewModel
import com.studioham.icec.feature.gallery.GalleryScreen
import com.studioham.icec.feature.result.ResultScreen
import com.studioham.icec.home.HomeScreen

sealed interface Route {
    data object Home : Route

    /** A new [session] gives a fresh Gallery at the newest photos (Result `다른 사진 편집하기`). */
    data class Gallery(
        val session: Int = 0,
    ) : Route

    /** The chosen photo with the tool palette (Wiki 기본 사진 편집). */
    data class PhotoPreview(
        val photoId: String,
    ) : Route

    data class BasicEdit(
        val photoId: String,
    ) : Route

    /** Mochi elastic play (Wiki 모찌 이미지 변형): paint, pull, rebound; nothing is saved. */
    data class MochiEdit(
        val photoId: String,
    ) : Route

    data class FaceAnalysis(
        val photoId: String,
    ) : Route

    data class Editor(
        val photoId: String,
        val faces: List<FaceBounds>,
    ) : Route

    data class Result(
        val savedPhotoId: String,
    ) : Route
}

// ponytail: in-memory back stack; a cold start begins at Home (UX-034). Android keeps it across
// rotation via configChanges in the manifest.
@Composable
fun App(
    graph: AppGraph,
    modifier: Modifier = Modifier,
) {
    val backStack = remember { mutableStateListOf<Route>(Route.Home) }
    NavDisplay(
        backStack = backStack,
        modifier = modifier,
        onBack = { if (backStack.size > 1) backStack.removeLastOrNull() },
        // Each entry owns its ViewModels, so every FaceAnalysis analyzes its own photo and is cleared on pop.
        entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator(), rememberViewModelStoreNavEntryDecorator()),
        entryProvider =
            entryProvider {
                entry<Route.Home> { route ->
                    SettledGlass {
                        HomeScreen(onLoadPhotoClick = { backStack.push(route, Route.Gallery()) })
                    }
                }
                entry<Route.Gallery> { route ->
                    SettledGlass {
                        GalleryScreen(
                            viewModel { graph.galleryViewModel },
                            onBack = { backStack.pop(route) },
                            onPhotoSelected = { backStack.push(route, Route.PhotoPreview(it.id)) },
                        )
                    }
                }
                entry<Route.PhotoPreview> { route ->
                    SettledGlass {
                        PhotoPreviewScreen(
                            route.photoId,
                            graph.photoLibrary,
                            onBack = { backStack.pop(route) },
                            // Basic edit stacks on the palette, so its back returns here (D1).
                            onEdit = { backStack.push(route, Route.BasicEdit(route.photoId)) },
                            // Mosaic stacks on the palette, so analysis back and Editor exit return to this photo (build 10 #2).
                            onMosaic = { backStack.push(route, Route.FaceAnalysis(route.photoId)) },
                            // Mochi stacks on the palette like basic edit, so leaving it returns here (AC-01).
                            onMochi = { backStack.push(route, Route.MochiEdit(route.photoId)) },
                        )
                    }
                }
                entry<Route.BasicEdit> { route ->
                    SettledGlass {
                        BasicEditScreen(
                            viewModel { BasicEditViewModel(route.photoId, graph.photoLibrary, graph.photoPermission) },
                            onExit = { backStack.pop(route) },
                            // Result sits on top, so `다시 편집하기` returns to the same edit.
                            onSaved = { backStack.push(route, Route.Result(it)) },
                        )
                    }
                }
                entry<Route.MochiEdit> { route ->
                    SettledGlass {
                        // No Result route: a recording saves or shares from its own overlay. Back with work asks first.
                        MochiEditScreen(
                            viewModel { MochiEditViewModel(route.photoId, graph.photoLibrary, graph.faceDetector) },
                            onExit = { backStack.pop(route) },
                        )
                    }
                }
                entry<Route.FaceAnalysis> { route ->
                    SettledGlass {
                        FaceAnalysisScreen(
                            viewModel { FaceAnalysisViewModel(route.photoId, graph.faceDetector, graph.photoLibrary) },
                            // Replace FaceAnalysis so leaving the Editor returns to the palette, not to analysis (UX-037).
                            onFacesDetected = { faces -> backStack.replace(route, Route.Editor(route.photoId, faces)) },
                            onBack = { backStack.pop(route) },
                            // `다른 사진 선택` stays an explicit Gallery action (UX-038).
                            onPickAnother = { backStack.popToGallery(route) },
                        )
                    }
                }
                entry<Route.Editor> { route ->
                    SettledGlass {
                        EditorScreen(
                            viewModel { EditorViewModel(route.photoId, route.faces, graph.photoLibrary, graph.photoPermission) },
                            // Editor replaced FaceAnalysis, so leaving returns to the palette of the same photo.
                            onExit = { backStack.pop(route) },
                            // Result sits on top of the Editor, so back returns to the same editing session.
                            onSaved = { backStack.push(route, Route.Result(it)) },
                        )
                    }
                }
                entry<Route.Result> { route ->
                    SettledGlass {
                        ResultScreen(
                            route.savedPhotoId,
                            graph.photoLibrary,
                            // Result sits on top of the Editor, so popping restores the editing session.
                            onEditAgain = { backStack.pop(route) },
                            onOtherPhoto = { backStack.startOver(route, gallery = true) },
                            onHome = { backStack.startOver(route, gallery = false) },
                        )
                    }
                }
            },
    )
}

/**
 * Native glass sits above Compose and cannot follow a NavDisplay transition, so an entry shows it only once it stops
 * moving; until then the glass controls draw their Compose look-alike, which moves with the screen.
 */
@Composable
private fun SettledGlass(content: @Composable () -> Unit) {
    val transition = LocalNavAnimatedContentScope.current.transition
    val settled = transition.currentState == EnterExitState.Visible && transition.targetState == EnterExitState.Visible
    CompositionLocalProvider(LocalNativeGlassEnabled provides settled, content = content)
}

internal fun MutableList<Route>.pop(from: Route) {
    if (size > 1 && last() == from) removeAt(lastIndex)
}

internal fun MutableList<Route>.replace(
    from: Route,
    to: Route,
) {
    if (lastOrNull() == from) set(lastIndex, to)
}

/** Drops [from] and every route above the newest Gallery, so the Gallery keeps its previous position. */
internal fun MutableList<Route>.popToGallery(from: Route) {
    if (lastOrNull() != from) return
    while (size > 1 && last() !is Route.Gallery) removeAt(lastIndex)
}

internal fun MutableList<Route>.push(
    from: Route,
    to: Route,
) {
    if (lastOrNull() == from) add(to)
}

/** Ends the editing session: keeps only Home, then opens a fresh Gallery when [gallery] is true (Wiki Result UX). */
private fun MutableList<Route>.startOver(
    from: Route.Result,
    gallery: Boolean,
) {
    if (lastOrNull() != from) return
    val session = filterIsInstance<Route.Gallery>().maxOfOrNull { it.session } ?: 0
    retainAll { it == Route.Home }
    if (gallery) add(Route.Gallery(session + 1))
}
