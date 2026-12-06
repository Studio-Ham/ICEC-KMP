package com.studioham.icec

import com.studioham.icec.face.FaceBounds
import com.studioham.icec.navigation.BackGesture

internal sealed interface Route {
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

/** UX-057 swipe table for the iOS 26 host. Basic edit, the mosaic editor, Mochi and Result own a `NavigationBackHandler`. */
internal val Route.backGesture: BackGesture
    get() =
        when (this) {
            is Route.Gallery, is Route.FaceAnalysis -> BackGesture.EdgeAndFullScreen
            is Route.PhotoPreview -> BackGesture.Edge
            Route.Home, is Route.BasicEdit, is Route.MochiEdit, is Route.Editor, is Route.Result -> BackGesture.Screen
        }
