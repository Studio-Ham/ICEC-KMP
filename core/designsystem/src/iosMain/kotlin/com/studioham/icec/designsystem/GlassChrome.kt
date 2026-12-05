@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.studioham.icec.designsystem

import kotlinx.cinterop.CValue
import kotlinx.cinterop.useContents
import platform.CoreFoundation.CFRetain
import platform.CoreGraphics.CGPointMake
import platform.CoreGraphics.CGRect
import platform.CoreGraphics.CGRectInset
import platform.Foundation.CFBridgingRelease
import platform.QuartzCore.CAGradientLayer
import platform.QuartzCore.CAShapeLayer
import platform.QuartzCore.CATransaction
import platform.UIKit.UIAccessibilityIsReduceTransparencyEnabled
import platform.UIKit.UIBezierPath
import platform.UIKit.UIColor
import platform.UIKit.UIGlassEffect
import platform.UIKit.UIGlassEffectStyle
import platform.UIKit.UIView

/** The dark-tinted regular glass shared by every native glass control. */
internal fun icecGlassEffect(interactive: Boolean): UIGlassEffect =
    UIGlassEffect.effectWithStyle(UIGlassEffectStyle.UIGlassEffectStyleRegular).apply {
        setInteractive(interactive)
        tintColor = UIColor.colorWithWhite(1.0, alpha = GLASS_TINT_ALPHA)
    }

/** A top sheen and a diagonal rim on [container]'s layer; hidden when the system reduces transparency. */
internal class GlassHighlights(
    container: UIView,
) {
    private val sheen = CAGradientLayer()
    private val rim = CAGradientLayer()
    private val rimMask = CAShapeLayer()

    init {
        sheen.colors = listOf(white(0.22), white(0.05), white(0.0))
        sheen.locations = listOf(0.0, 0.40, 0.72)
        sheen.startPoint = CGPointMake(0.15, 0.0)
        sheen.endPoint = CGPointMake(0.75, 0.85)
        sheen.masksToBounds = true
        rim.colors = listOf(white(0.65), white(0.12), white(0.08), white(0.42))
        rim.locations = listOf(0.0, 0.30, 0.70, 1.0)
        rim.startPoint = CGPointMake(0.0, 0.0)
        rim.endPoint = CGPointMake(1.0, 1.0)
        rimMask.fillColor = null
        rimMask.strokeColor = UIColor.whiteColor.CGColor
        rimMask.lineWidth = RIM_LINE_WIDTH
        rim.mask = rimMask
        container.layer.addSublayer(sheen)
        container.layer.addSublayer(rim)
    }

    /** Fits both layers to a capsule in [bounds] without implicit animations. */
    fun layout(bounds: CValue<CGRect>) {
        val radius = bounds.useContents { minOf(size.width, size.height) / 2.0 }
        val reduceTransparency = UIAccessibilityIsReduceTransparencyEnabled()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        try {
            sheen.hidden = reduceTransparency
            rim.hidden = reduceTransparency
            sheen.frame = bounds
            sheen.cornerRadius = radius
            rim.frame = bounds
            rimMask.frame = bounds
            val inset = RIM_LINE_WIDTH / 2.0
            rimMask.path = UIBezierPath.bezierPathWithRoundedRect(CGRectInset(bounds, inset, inset), radius - inset).CGPath
        } finally {
            CATransaction.commit()
        }
    }

    private fun white(alpha: Double): Any? = CFBridgingRelease(CFRetain(UIColor.colorWithWhite(1.0, alpha = alpha).CGColor))
}

internal const val GLASS_TINT_ALPHA = 0.04
private const val RIM_LINE_WIDTH = 1.0
