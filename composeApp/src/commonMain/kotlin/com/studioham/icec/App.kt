package com.studioham.icec

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.studioham.icec.ads.BannerAds
import com.studioham.icec.ads.BannerPlacement
import com.studioham.icec.ads.BannerSlot
import com.studioham.icec.designsystem.LocalNativeGlassEnabled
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
import com.studioham.icec.navigation.ComposeNavHost
import com.studioham.icec.navigation.LocalEntrySettled
import com.studioham.icec.navigation.Navigator

// ponytail: in-memory back stack; a cold start begins at Home (UX-034). Android keeps it across
// rotation via configChanges in the manifest.
@Composable
fun App(
    graph: AppGraph,
    modifier: Modifier = Modifier,
    ads: BannerAds? = null,
) {
    val navigator = remember { Navigator<Route>(Route.Home) }
    ComposeNavHost(navigator, modifier) { RouteContent(it, navigator, graph, ads) }
}

/**
 * One route's screen and where its events lead (ADR-0010). Both hosts show it: [ComposeNavHost] here, and on iOS 26
 * `NativeNavHost`. Native glass waits until the screen has stopped moving ([LocalEntrySettled]).
 */
@Composable
internal fun RouteContent(
    route: Route,
    navigator: Navigator<Route>,
    graph: AppGraph,
    ads: BannerAds? = null,
) = CompositionLocalProvider(LocalNativeGlassEnabled provides LocalEntrySettled.current) {
    when (route) {
        Route.Home -> {
            LaunchedEffect(ads) { ads?.onHomeEntered() }
            HomeScreen(
                onLoadPhotoClick = { navigator.push(route, Route.Gallery()) },
                banner = { BannerSlot(ads, BannerPlacement.Home) },
                onPrivacyOptions = ads?.takeIf { it.privacyOptionsRequired }?.let { it::showPrivacyOptions },
            )
        }

        is Route.Gallery -> {
            GalleryScreen(
                viewModel { graph.galleryViewModel },
                onBack = { navigator.pop(route) },
                onPhotoSelected = { navigator.push(route, Route.PhotoPreview(it.id)) },
            )
        }

        is Route.PhotoPreview -> {
            PhotoPreviewScreen(
                route.photoId,
                graph.photoLibrary,
                onBack = { navigator.pop(route) },
                // Basic edit stacks on the palette, so its back returns here (D1).
                onEdit = { navigator.push(route, Route.BasicEdit(route.photoId)) },
                // Mosaic stacks on the palette, so analysis back and Editor exit return to this photo (build 10 #2).
                onMosaic = { navigator.push(route, Route.FaceAnalysis(route.photoId)) },
                // Mochi stacks on the palette like basic edit, so leaving it returns here (AC-01).
                onMochi = { navigator.push(route, Route.MochiEdit(route.photoId)) },
            )
        }

        is Route.BasicEdit -> {
            BasicEditScreen(
                viewModel { BasicEditViewModel(route.photoId, graph.photoLibrary, graph.photoPermission) },
                onExit = { navigator.pop(route) },
                // Result sits on top, so `다시 편집하기` returns to the same edit.
                onSaved = { navigator.push(route, Route.Result(it)) },
            )
        }

        is Route.MochiEdit -> {
            // No Result route: a recording saves or shares from its own overlay. Back with work asks first.
            MochiEditScreen(
                viewModel { MochiEditViewModel(route.photoId, graph.photoLibrary, graph.faceDetector) },
                onExit = { navigator.pop(route) },
                resultBanner = { visible -> BannerSlot(ads, BannerPlacement.MochiResult, visible = visible) },
            )
        }

        is Route.FaceAnalysis -> {
            FaceAnalysisScreen(
                viewModel { FaceAnalysisViewModel(route.photoId, graph.faceDetector, graph.photoLibrary) },
                // Replace FaceAnalysis so leaving the Editor returns to the palette, not to analysis (UX-037).
                onFacesDetected = { faces -> navigator.replace(route, Route.Editor(route.photoId, faces)) },
                onBack = { navigator.pop(route) },
                // `다른 사진 선택` stays an explicit Gallery action (UX-038).
                onPickAnother = { navigator.popToGallery(route) },
            )
        }

        is Route.Editor -> {
            EditorScreen(
                viewModel { EditorViewModel(route.photoId, route.faces, graph.photoLibrary, graph.photoPermission) },
                // Editor replaced FaceAnalysis, so leaving returns to the palette of the same photo.
                onExit = { navigator.pop(route) },
                // Result sits on top of the Editor, so back returns to the same editing session.
                onSaved = { navigator.push(route, Route.Result(it)) },
            )
        }

        is Route.Result -> {
            ResultScreen(
                route.savedPhotoId,
                graph.photoLibrary,
                // Result sits on top of the Editor, so popping restores the editing session.
                onEditAgain = { navigator.pop(route) },
                onOtherPhoto = { navigator.startOver(route, gallery = true) },
                onHome = { navigator.startOver(route, gallery = false) },
                banner = { BannerSlot(ads, BannerPlacement.PhotoResult) },
            )
        }
    }
}

/** `다른 사진 선택`: drops [from] and every route above the newest Gallery, so the Gallery keeps its position (UX-038). */
internal fun Navigator<Route>.popToGallery(from: Route) = popTo(from) { it is Route.Gallery }

/** Ends the editing session: keeps only Home, then opens a fresh Gallery when [gallery] is true (Wiki Result UX). */
internal fun Navigator<Route>.startOver(
    from: Route.Result,
    gallery: Boolean,
) {
    // The whole flow needs the Result on top: after `홈으로`, a late `다른 사진 편집하기` would push on top of Home.
    if (backStack.last() != from) return
    val session = (backStack.filterIsInstance<Route.Gallery>().maxOfOrNull { it.session } ?: 0) + 1
    popTo(from) { it == Route.Home }
    if (gallery) push(Route.Home, Route.Gallery(session))
}
