package com.studioham.icec.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp

/** One tap segment of a [GlassSurface]. A null [label] keeps the segment silent for screen readers. */
class GlassAction(
    val label: String?,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)

/** True on iOS 26+, where the approved Liquid Glass layouts replace solid bars and button fills. */
expect val isLiquidGlassAvailable: Boolean

/**
 * False while the screen moves in or out. Native glass views sit above Compose and cannot follow a screen
 * transition, so [GlassSurface] and [NavigationButton] draw a Compose look-alike until the screen settles.
 */
val LocalNativeGlassEnabled = compositionLocalOf { true }

/**
 * [content] on a capsule of native Liquid Glass on iOS 26+, and plain [content] elsewhere.
 * The capsule fills this layout less [glassInset] on each side; the whole width splits evenly into one tap segment per action.
 * With [actions] the glass reacts to touch and owns taps and screen reader buttons, so [content] only draws.
 * Without them the glass is decoration and [content] keeps its semantics.
 * Set [useNativeGlass] to false while a Compose overlay covers the surface: native views sit above Compose.
 */
@Composable
expect fun GlassSurface(
    actions: List<GlassAction>,
    modifier: Modifier = Modifier,
    useNativeGlass: Boolean = true,
    glassInset: DpSize = DpSize.Zero,
    content: @Composable () -> Unit,
)

@Preview
@Composable
private fun GlassSurfacePreview() {
    GlassSurface(listOf(GlassAction("Undo") {}, GlassAction("Redo", enabled = false) {})) {
        Row {
            listOf(1f, 0.38f).forEach { alpha ->
                Canvas(Modifier.size(48.dp)) {
                    drawCircle(Color.White.copy(alpha = alpha), radius = 8.dp.toPx(), center = Offset(size.width / 2, size.height / 2))
                }
            }
        }
    }
}
