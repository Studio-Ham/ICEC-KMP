package com.studioham.icec

import kotlin.test.Test
import kotlin.test.assertEquals

class BackStackTest {
    private val gallery = Route.Gallery()
    private val editor = Route.Editor("photo", emptyList())

    @Test
    fun repeatedPopRemovesOnlyTheSourceRoute() {
        val backStack = mutableListOf<Route>(Route.Home, gallery, editor)

        backStack.pop(editor)
        backStack.pop(editor)

        assertEquals(listOf<Route>(Route.Home, gallery), backStack)
    }

    @Test
    fun popKeepsHomeAtTheRoot() {
        val backStack = mutableListOf<Route>(Route.Home)

        backStack.pop(Route.Home)

        assertEquals(listOf<Route>(Route.Home), backStack)
    }

    @Test
    fun repeatedPushAddsOnlyOneDestination() {
        val backStack = mutableListOf<Route>(Route.Home)

        backStack.push(Route.Home, gallery)
        backStack.push(Route.Home, gallery)

        assertEquals(listOf<Route>(Route.Home, gallery), backStack)
    }

    @Test
    fun callbacksFromAnInactiveRouteDoNotChangeTheStack() {
        val backStack = mutableListOf<Route>(Route.Home, gallery, editor)

        backStack.pop(gallery)
        backStack.push(gallery, Route.FaceAnalysis("another-photo"))

        assertEquals(listOf<Route>(Route.Home, gallery, editor), backStack)
    }

    @Test
    fun mosaicStacksOnThePaletteAndAnalysisBackReturnsToIt() {
        val palette = Route.PhotoPreview("photo")
        val analysis = Route.FaceAnalysis("photo")
        val backStack = mutableListOf(Route.Home, gallery, palette)

        backStack.push(palette, analysis)
        backStack.push(palette, Route.FaceAnalysis("photo")) // a second tap from the covered palette
        assertEquals(listOf(Route.Home, gallery, palette, analysis), backStack)

        backStack.pop(analysis) // top back or system back while analyzing, no face, failed or timeout
        assertEquals(listOf(Route.Home, gallery, palette), backStack)
    }

    @Test
    fun pickAnotherFromAnalysisReturnsToTheGallery() {
        val palette = Route.PhotoPreview("photo")
        val analysis = Route.FaceAnalysis("photo")
        val backStack = mutableListOf(Route.Home, gallery, palette, analysis)

        backStack.popToGallery(palette) // the covered palette cannot act
        assertEquals(listOf(Route.Home, gallery, palette, analysis), backStack)

        backStack.popToGallery(analysis) // `다른 사진 선택` (UX-038)
        backStack.popToGallery(analysis) // a repeated tap
        assertEquals(listOf<Route>(Route.Home, gallery), backStack)
    }

    @Test
    fun editorReplacesAnalysisAndKeepsThePalette() {
        val palette = Route.PhotoPreview("photo")
        val analysis = Route.FaceAnalysis("photo")
        val backStack = mutableListOf(Route.Home, gallery, palette, analysis)

        backStack.replace(analysis, editor)
        backStack.replace(analysis, Route.Editor("photo", emptyList())) // a late second result
        assertEquals(listOf(Route.Home, gallery, palette, editor), backStack)

        backStack.push(editor, Route.Result("saved"))
        backStack.pop(Route.Result("saved")) // `다시 편집하기`
        backStack.pop(editor) // `나가기`
        assertEquals(listOf(Route.Home, gallery, palette), backStack)
    }

    @Test
    fun basicEditStacksOnThePalette() {
        val palette = Route.PhotoPreview("photo")
        val edit = Route.BasicEdit("photo")
        val backStack = mutableListOf(Route.Home, gallery, palette)

        backStack.push(palette, edit)
        backStack.push(edit, Route.Result("saved"))
        backStack.pop(Route.Result("saved")) // `다시 편집하기`
        backStack.pop(edit)

        assertEquals(listOf(Route.Home, gallery, palette), backStack)
    }

    @Test
    fun mochiStacksOnThePaletteAndBackReturnsToIt() {
        val palette = Route.PhotoPreview("photo")
        val mochi = Route.MochiEdit("photo")
        val backStack = mutableListOf(Route.Home, gallery, palette)

        backStack.push(palette, mochi) // AC-01
        backStack.push(palette, Route.MochiEdit("photo")) // a second tap from the covered palette
        assertEquals(listOf(Route.Home, gallery, palette, mochi), backStack)

        backStack.pop(mochi) // back, with or without a mask: no dialog, no Result step (AC-11)
        assertEquals(listOf(Route.Home, gallery, palette), backStack)
    }

    @Test
    fun nativeShellKeepsOnlyTheUnchangedBottomScreens() {
        val preview = Route.PhotoPreview("photo")
        val analysis = Route.FaceAnalysis("photo")
        val stack = listOf(Route.Home, gallery, preview, analysis)

        assertEquals(4, stack.keptDepth(stack + Route.MochiEdit("photo")))
        assertEquals(3, stack.keptDepth(stack.dropLast(1) + editor))
        assertEquals(2, stack.keptDepth(listOf(Route.Home, gallery)))
        assertEquals(1, stack.keptDepth(listOf(Route.Home, Route.Gallery(session = 1))))
    }
}
