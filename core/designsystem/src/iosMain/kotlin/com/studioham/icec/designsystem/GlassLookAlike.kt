package com.studioham.icec.designsystem

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * A Compose capsule close to the native glass. It moves with screen transitions and sits under Compose overlays,
 * where the native view cannot.
 */
internal fun Modifier.glassLookAlike(): Modifier = clip(Capsule).background(LookAlikeFill).border(1.dp, LookAlikeLine, Capsule)

/** The [NavigationGlassView] look in Compose: the same glass circle in the 48dp target with the same glyph. */
@Composable
internal fun NavigationLookAlike(
    onClick: () -> Unit,
    contentDescription: String,
    icon: NavigationIcon,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier
            .size(48.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        Alignment.Center,
    ) {
        Box(Modifier.size(icon.glassSize.dp).glassLookAlike())
        Canvas(Modifier.size(if (icon == NavigationIcon.ScrollTop) 22.dp else 20.dp)) {
            val unit = size.width / 24f
            val path =
                Path().apply {
                    when (icon) {
                        NavigationIcon.Back -> {
                            moveTo(15f, 5f)
                            lineTo(8f, 12f)
                            lineTo(15f, 19f)
                        }

                        NavigationIcon.BackArrow -> {
                            moveTo(19f, 12f)
                            lineTo(5f, 12f)
                            moveTo(11f, 6f)
                            lineTo(5f, 12f)
                            lineTo(11f, 18f)
                        }

                        NavigationIcon.ScrollTop -> {
                            moveTo(12f, 19f)
                            lineTo(12f, 5f)
                            moveTo(6f, 11f)
                            lineTo(12f, 5f)
                            lineTo(18f, 11f)
                        }
                    }
                }
            path.transform(Matrix().apply { scale(unit, unit) })
            drawPath(path, Color.White, style = Stroke(2.2f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

private val Capsule = RoundedCornerShape(50)
private val LookAlikeFill = Color.White.copy(alpha = 0.10f)
private val LookAlikeLine = Color.White.copy(alpha = 0.25f)
