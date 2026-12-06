@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.studioham.icec.designsystem

import platform.CoreGraphics.CGRectMake
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIUserInterfaceStyle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GlassSurfaceViewTest {
    @Test
    fun actionsMakeInteractiveDarkCapsuleWithLabeledSegments() {
        if (!isLiquidGlassAvailable) return
        val view = GlassSurfaceView()
        view.setFrame(CGRectMake(0.0, 0.0, 96.0, 48.0))
        view.update(listOf(GlassAction("Undo") {}, GlassAction(null) {}, GlassAction("Redo", enabled = false) {}))
        view.layoutIfNeeded()
        val glass = view.glass.effect as UIGlassEffect
        assertTrue(glass.isInteractive())
        assertTrue(view.userInteractionEnabled)
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleDark, view.overrideUserInterfaceStyle)
        assertEquals(UICornerConfiguration.capsuleConfiguration(), view.glass.cornerConfiguration)
        assertEquals(listOf("Undo", "Redo"), view.accessibleLabels)
    }

    @Test
    fun noActionsIsSilentDecoration() {
        if (!isLiquidGlassAvailable) return
        val view = GlassSurfaceView()
        view.update(emptyList())
        assertFalse((view.glass.effect as UIGlassEffect).isInteractive())
        assertFalse(view.userInteractionEnabled)
        assertEquals(emptyList(), view.accessibleLabels)
    }
}
