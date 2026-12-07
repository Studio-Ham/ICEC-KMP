package com.studioham.icec.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/** Navigation glyphs with native equivalents. The feature owns the localized label and action. */
enum class NavigationIcon { Back, BackArrow, ScrollTop }

/**
 * A 48dp touch target with a 44pt native glass circle on iOS 26+, with the original Compose content elsewhere.
 * Set [useNativeGlass] to false while a Compose overlay covers the button: native overlays sit above Compose.
 */
@Composable
expect fun NavigationButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: NavigationIcon,
    modifier: Modifier = Modifier,
    useNativeGlass: Boolean = true,
    fallback: @Composable (Modifier) -> Unit,
)

@Preview
@Composable
private fun NavigationButtonPreview() {
    NavigationButton({}, "Back", NavigationIcon.Back) { modifier ->
        Canvas(modifier.size(48.dp)) {
            drawLine(
                Color.White,
                Offset(28.dp.toPx(), 16.dp.toPx()),
                Offset(20.dp.toPx(), 24.dp.toPx()),
                2.dp.toPx(),
            )
            drawLine(
                Color.White,
                Offset(20.dp.toPx(), 24.dp.toPx()),
                Offset(28.dp.toPx(), 32.dp.toPx()),
                2.dp.toPx(),
            )
        }
    }
}
