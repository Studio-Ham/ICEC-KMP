package com.studioham.icec.media.graphics

import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.asComposeShader
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.SamplingMode

// P5-T1 minimal actual; P5-T4 owns and verifies it.

actual fun createLinearImageShader(image: ImageBitmap): Shader =
    image.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR).asComposeShader()

/** iOS always draws `drawVertices`; [image], [cols], [rows] and [deformedPixels] serve only Android API 24–28. */
actual fun Canvas.drawMeshGrid(
    image: ImageBitmap,
    cols: Int,
    rows: Int,
    deformedPixels: FloatArray,
    paint: Paint,
    verticesProvider: () -> Vertices,
    shaderProvider: () -> Shader,
) {
    paint.shader = shaderProvider()
    drawVertices(verticesProvider(), BlendMode.Modulate, paint)
}
