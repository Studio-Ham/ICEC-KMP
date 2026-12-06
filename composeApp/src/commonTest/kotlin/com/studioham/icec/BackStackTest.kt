package com.studioham.icec

import com.studioham.icec.navigation.BackGesture
import com.studioham.icec.navigation.Navigator
import kotlin.test.Test
import kotlin.test.assertEquals

/** App flows on top of the generic [Navigator] rules (`NavigatorTest` in core/navigation). */
class BackStackTest {
    private fun navigatorOf(vararg routes: Route) =
        Navigator(routes.first()).apply { routes.toList().zipWithNext { from, to -> push(from, to) } }

    private val gallery = Route.Gallery()
    private val editor = Route.Editor("photo", emptyList())

    @Test
    fun mosaicStacksOnThePaletteAndAnalysisBackReturnsToIt() {
        val palette = Route.PhotoPreview("photo")
        val analysis = Route.FaceAnalysis("photo")
        val navigator = navigatorOf(Route.Home, gallery, palette)

        navigator.push(palette, analysis)
        navigator.push(palette, Route.FaceAnalysis("photo")) // a second tap from the covered palette
        assertEquals(listOf(Route.Home, gallery, palette, analysis), navigator.backStack.toList())

        navigator.pop(analysis) // top back or system back while analyzing, no face, failed or timeout
        assertEquals(listOf(Route.Home, gallery, palette), navigator.backStack.toList())
    }

    @Test
    fun pickAnotherFromAnalysisReturnsToTheGallery() {
        val palette = Route.PhotoPreview("photo")
        val analysis = Route.FaceAnalysis("photo")
        val navigator = navigatorOf(Route.Home, gallery, palette, analysis)

        navigator.popToGallery(palette) // the covered palette cannot act
        assertEquals(listOf(Route.Home, gallery, palette, analysis), navigator.backStack.toList())

        navigator.popToGallery(analysis) // `다른 사진 선택` (UX-038)
        navigator.popToGallery(analysis) // a repeated tap
        assertEquals(listOf<Route>(Route.Home, gallery), navigator.backStack.toList())
    }

    @Test
    fun editorReplacesAnalysisAndKeepsThePalette() {
        val palette = Route.PhotoPreview("photo")
        val analysis = Route.FaceAnalysis("photo")
        val navigator = navigatorOf(Route.Home, gallery, palette, analysis)

        navigator.replace(analysis, editor)
        navigator.replace(analysis, Route.Editor("photo", emptyList())) // a late second result
        assertEquals(listOf(Route.Home, gallery, palette, editor), navigator.backStack.toList())

        navigator.push(editor, Route.Result("saved"))
        navigator.pop(Route.Result("saved")) // `다시 편집하기`
        navigator.pop(editor) // `나가기`
        assertEquals(listOf(Route.Home, gallery, palette), navigator.backStack.toList())
    }

    @Test
    fun basicEditStacksOnThePalette() {
        val palette = Route.PhotoPreview("photo")
        val edit = Route.BasicEdit("photo")
        val navigator = navigatorOf(Route.Home, gallery, palette)

        navigator.push(palette, edit)
        navigator.push(edit, Route.Result("saved"))
        navigator.pop(Route.Result("saved")) // `다시 편집하기`
        navigator.pop(edit)

        assertEquals(listOf(Route.Home, gallery, palette), navigator.backStack.toList())
    }

    @Test
    fun mochiStacksOnThePaletteAndBackReturnsToIt() {
        val palette = Route.PhotoPreview("photo")
        val mochi = Route.MochiEdit("photo")
        val navigator = navigatorOf(Route.Home, gallery, palette)

        navigator.push(palette, mochi) // AC-01
        navigator.push(palette, Route.MochiEdit("photo")) // a second tap from the covered palette
        assertEquals(listOf(Route.Home, gallery, palette, mochi), navigator.backStack.toList())

        navigator.pop(mochi) // back, with or without a mask: no dialog, no Result step (AC-11)
        assertEquals(listOf(Route.Home, gallery, palette), navigator.backStack.toList())
    }

    @Test
    fun resultStartsOverAtHomeOrAFreshGallery() {
        val result = Route.Result("saved")
        val navigator = navigatorOf(Route.Home, gallery, Route.PhotoPreview("photo"), editor, result)

        navigator.startOver(result, gallery = true) // `다른 사진 편집하기`
        navigator.startOver(result, gallery = true) // a repeated tap
        assertEquals(listOf(Route.Home, Route.Gallery(session = 1)), navigator.backStack.toList())

        val again = navigatorOf(Route.Home, gallery, editor, result)
        again.startOver(result, gallery = false) // `홈으로`
        again.startOver(result, gallery = true) // a late `다른 사진 편집하기` from the Result that already left
        assertEquals(listOf<Route>(Route.Home), again.backStack.toList())
    }

    @Test
    fun everyRouteFollowsTheSwipeTable() {
        // UX-057: native pop only where the screen has no back handler of its own.
        val table =
            mapOf(
                Route.Home to BackGesture.Screen,
                gallery to BackGesture.EdgeAndFullScreen,
                Route.PhotoPreview("photo") to BackGesture.Edge,
                Route.BasicEdit("photo") to BackGesture.Screen,
                Route.MochiEdit("photo") to BackGesture.Screen,
                Route.FaceAnalysis("photo") to BackGesture.EdgeAndFullScreen,
                editor to BackGesture.Screen,
                Route.Result("saved") to BackGesture.Screen,
            )

        assertEquals(table, table.mapValues { (route, _) -> route.backGesture })
    }
}
