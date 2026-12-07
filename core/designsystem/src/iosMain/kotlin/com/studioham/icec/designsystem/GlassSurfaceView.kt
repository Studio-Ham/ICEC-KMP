@file:OptIn(kotlinx.cinterop.BetaInteropApi::class, kotlinx.cinterop.ExperimentalForeignApi::class)

package com.studioham.icec.designsystem

import kotlinx.cinterop.ObjCAction
import kotlinx.cinterop.readValue
import kotlinx.cinterop.useContents
import platform.CoreGraphics.CGRectInset
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGRectZero
import platform.UIKit.UIAccessibilityElement
import platform.UIKit.UIAccessibilityTraitButton
import platform.UIKit.UIAccessibilityTraitNotEnabled
import platform.UIKit.UICornerConfiguration
import platform.UIKit.UIImage
import platform.UIKit.UIImageView
import platform.UIKit.UITapGestureRecognizer
import platform.UIKit.UIUserInterfaceStyle
import platform.UIKit.UIView
import platform.UIKit.UIVisualEffectView
import platform.UIKit.accessibilityElements
import platform.UIKit.accessibilityLabel
import platform.UIKit.accessibilityTraits
import platform.UIKit.setAccessibilityElements
import platform.objc.sel_registerName

/**
 * A capsule of dark iOS 26+ Liquid Glass that fills its bounds and shows a snapshot of Compose content on top.
 * The width splits evenly into one segment per action; a tap runs the action under the finger.
 */
internal class GlassSurfaceView : UIView(frame = CGRectZero.readValue()) {
    val glass = UIVisualEffectView(effect = null)
    private val highlights: GlassHighlights
    private val content = UIImageView()
    private var actions: List<GlassAction> = emptyList()
    private var interactive: Boolean? = null
    private var insetX = 0.0
    private var insetY = 0.0

    init {
        // The same dark traits as NavigationGlassView, so a light-mode window never flashes light glass.
        overrideUserInterfaceStyle = UIUserInterfaceStyle.UIUserInterfaceStyleDark
        glass.cornerConfiguration = UICornerConfiguration.capsuleConfiguration()
        highlights = GlassHighlights(glass.contentView)
        glass.contentView.addSubview(content)
        addSubview(glass)
        val tap = UITapGestureRecognizer(target = this, action = sel_registerName("handleTap:"))
        tap.cancelsTouchesInView = false
        addGestureRecognizer(tap)
    }

    /** [insetX] and [insetY] shrink the visible glass on each side; taps still use the whole bounds. */
    fun update(
        actions: List<GlassAction>,
        insetX: Double = 0.0,
        insetY: Double = 0.0,
    ) {
        this.actions = actions
        if (this.insetX != insetX || this.insetY != insetY) {
            this.insetX = insetX
            this.insetY = insetY
            setNeedsLayout()
        }
        val interactive = actions.isNotEmpty()
        userInteractionEnabled = interactive
        if (this.interactive != interactive) {
            this.interactive = interactive
            UIView.performWithoutAnimation { glass.effect = icecGlassEffect(interactive) }
        }
        updateAccessibility()
    }

    fun setContent(image: UIImage?) {
        content.image = image
    }

    @ObjCAction
    fun handleTap(sender: UITapGestureRecognizer) {
        if (actions.isEmpty()) return
        val x = sender.locationInView(this).useContents { x }
        val width = bounds.useContents { size.width }
        val index = (x / (width / actions.size)).toInt().coerceIn(0, actions.lastIndex)
        actions[index].takeIf { it.enabled }?.onClick?.invoke()
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        glass.setFrame(CGRectInset(bounds, insetX, insetY))
        // The snapshot keeps the whole layout's coordinates, so it sits on the glass shifted back by the inset.
        content.setFrame(CGRectMake(-insetX, -insetY, bounds.useContents { size.width }, bounds.useContents { size.height }))
        highlights.layout(glass.bounds)
        updateAccessibility()
    }

    /** One screen reader element per labeled action, over its segment. Unlabeled actions stay silent. */
    private fun updateAccessibility() {
        val width = bounds.useContents { size.width } / actions.size.coerceAtLeast(1)
        val height = bounds.useContents { size.height }
        setAccessibilityElements(
            actions.mapIndexedNotNull { index, action ->
                val label = action.label ?: return@mapIndexedNotNull null
                UIAccessibilityElement(accessibilityContainer = this).apply {
                    accessibilityLabel = label
                    accessibilityTraits =
                        if (action.enabled) UIAccessibilityTraitButton else UIAccessibilityTraitButton or UIAccessibilityTraitNotEnabled
                    accessibilityFrameInContainerSpace = CGRectMake(width * index, 0.0, width, height)
                }
            },
        )
    }

    internal val accessibleLabels: List<String?>
        get() = accessibilityElements?.map { (it as? UIAccessibilityElement)?.accessibilityLabel } ?: emptyList()
}
