@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.studioham.icec.designsystem

import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.UIKit.UIAccessibilityTraitButton
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIImageView
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.accessibilityLabel
import platform.UIKit.accessibilityTraits
import platform.UIKit.isAccessibilityElement
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

class NavigationGlassViewTest {
    @Test
    fun glassUsesCircularDarkInteractiveSurface() {
        if (!supportsNavigationGlass()) return
        val view = NavigationGlassView()
        val glass = view.glass.effect as UIGlassEffect
        assertTrue(view.userInteractionEnabled)
        assertTrue(view.isAccessibilityElement)
        assertEquals(UIAccessibilityTraitButton, view.accessibilityTraits)
        assertTrue(glass.isInteractive())
        assertEquals(UIUserInterfaceStyle.UIUserInterfaceStyleDark, view.overrideUserInterfaceStyle)
        assertEquals(UICornerConfiguration.capsuleConfiguration(), view.glass.cornerConfiguration)
        assertNotNull(glass.tintColor)
    }

    @Test
    fun glassIsSmallerThanTheTouchTarget() {
        if (!supportsNavigationGlass()) return
        val view = NavigationGlassView()
        view.setFrame(CGRectMake(0.0, 0.0, 48.0, 48.0))
        view.layoutIfNeeded()
        view.glass.frame.useContents {
            assertEquals(GLASS_SIZE, size.width)
            assertEquals(GLASS_SIZE, size.height)
            assertEquals(2.0, origin.x)
            assertEquals(2.0, origin.y)
        }
    }

    @Test
    fun eachScreenOwnsItsViewLabelAndClickAction() {
        if (!supportsNavigationGlass()) return
        val editor = NavigationGlassView()
        val preview = NavigationGlassView()
        var editorClicks = 0
        var previewClicks = 0
        editor.update(NavigationIcon.BackArrow, "Editor back") { editorClicks++ }
        preview.update(NavigationIcon.Back, "Preview back") { previewClicks++ }
        val editorIcon =
            editor.glass.contentView.subviews
                .single() as UIImageView
        val previewIcon =
            preview.glass.contentView.subviews
                .single() as UIImageView
        assertNotSame(editorIcon, previewIcon)
        assertEquals("Editor back", editor.accessibilityLabel)
        assertEquals("Preview back", preview.accessibilityLabel)
        editor.handleTap()
        assertEquals(1, editorClicks)
        assertEquals(0, previewClicks)
        preview.handleTap()
        assertEquals(1, previewClicks)
    }
}
