@file:OptIn(kotlinx.cinterop.BetaInteropApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package com.studioham.icec.designsystem

import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIAccessibilityTraitButton
import platform.UIKit.UIColor
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UIImage
import platform.UIKit.UIImageSymbolConfiguration
import platform.UIKit.UIImageSymbolWeightMedium
import platform.UIKit.UIImageView
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIVisualEffectView
import platform.UIKit.accessibilityLabel
import platform.UIKit.accessibilityTraits
import platform.UIKit.isAccessibilityElement
import platform.objc.sel_registerName

/**
 * A 48pt touch target that centers a smaller circular, dark-adapted interactive iOS 26+ Liquid Glass surface.
 * It has no UIButton highlight state.
 */
internal class NavigationGlassView : UIView(frame = CGRectZero.readValue()) {
    val glass = UIVisualEffectView(effect = null)
    private val highlights: GlassHighlights
    private val glyph = UIImageView()
    private var icon: NavigationIcon? = null
    var onClick: (() -> Unit)? = null

    init {
        // ICEC screens render on a dark canvas; force dark traits before attaching UIGlassEffect so mounting under
        // a light-mode iOS window never flashes light glass and fades dark during screen transitions.
        overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
        glass.cornerConfiguration = UICornerConfiguration.capsuleConfiguration()
        userInteractionEnabled = true
        isAccessibilityElement = true
        accessibilityTraits = UIAccessibilityTraitButton
        UIView.performWithoutAnimation { glass.effect = icecGlassEffect(interactive = true) }
        highlights = GlassHighlights(glass.contentView)
        glyph.tintColor = UIColor.whiteColor
        glass.contentView.addSubview(glyph)
        addSubview(glass)
        val tap = UITapGestureRecognizer(target = this, action = sel_registerName("handleTap"))
        tap.cancelsTouchesInView = false
        addGestureRecognizer(tap)
    }

    fun update(
        icon: NavigationIcon,
        contentDescription: String,
        onClick: () -> Unit,
    ) {
        this.onClick = onClick
        accessibilityLabel = contentDescription
        if (this.icon != icon) {
            this.icon = icon
            val symbolConfig =
                UIImageSymbolConfiguration.configurationWithPointSize(
                    icon.glyphPointSize,
                    weight = UIImageSymbolWeightMedium,
                )
            glyph.image =
                UIImage.systemImageNamed(
                    when (icon) {
                        NavigationIcon.Back -> "chevron.backward"
                        NavigationIcon.BackArrow -> "arrow.backward"
                        NavigationIcon.ScrollTop -> "arrow.up"
                    },
                    withConfiguration = symbolConfig,
                )
            setNeedsLayout()
        }
    }

    @ObjCAction
    fun handleTap() {
        onClick?.invoke()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        val targetWidth = bounds.useContents { size.width }
        val targetHeight = bounds.useContents { size.height }
        val size = icon?.glassSize ?: BACK_GLASS_SIZE
        val width = minOf(size, targetWidth)
        val height = minOf(size, targetHeight)
        glass.setFrame(CGRectMake((targetWidth - width) / 2, (targetHeight - height) / 2, width, height))
        highlights.layout(glass.bounds)
        val image = glyph.image ?: return
        image.size.useContents {
            glyph.setFrame(CGRectMake((width - this.width) / 2, (height - this.height) / 2, this.width, this.height))
        }
    }
}

/** Visible glass diameters inside the 48pt touch target (ICEC-Design 867:141, 2026-12-06): back 36pt, scroll-to-top 44pt. */
internal const val BACK_GLASS_SIZE = 36.0
internal const val SCROLL_TOP_GLASS_SIZE = 44.0

internal val NavigationIcon.glassSize get() = if (this == NavigationIcon.ScrollTop) SCROLL_TOP_GLASS_SIZE else BACK_GLASS_SIZE
internal val NavigationIcon.glyphPointSize get() = if (this == NavigationIcon.ScrollTop) 17.0 else 18.0
