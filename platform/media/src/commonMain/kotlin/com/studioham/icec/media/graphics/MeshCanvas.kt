package com.studioham.icec.media.graphics

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.Vertices

/** A clamped image shader with linear sampling; iOS `ImageShader` samples nearest (docs/specs/mochi-elastic.md 5절). */
expect fun createLinearImageShader(image: ImageBitmap): Shader

/**
 * True where [drawMeshGrid] draws the texture points of its [Vertices]: iOS and Android API 29+. Android API 24–28
 * draws only the regular texel grid (docs/specs/mochi-elastic.md 5절).
 */
expect val drawsFreeMeshes: Boolean

/**
 * Draws [image] through a `cols × rows` mesh (docs/specs/mochi-elastic.md 5절).
 *
 * [deformedPixels] holds the row-major `(cols + 1) * (rows + 1)` vertex positions as `(x, y)` pairs in [image]
 * pixels. Android API 24–28 draws with `drawBitmapMesh` on every canvas and never calls the providers: vertex `(c, r)`
 * samples texel `(c * image.width / cols, r * image.height / rows)`. Where [drawsFreeMeshes] is true, the texture
 * points of the [Vertices] decide.
 * Every other case sets `paint.shader = shaderProvider()` and calls `drawVertices(verticesProvider(), BlendMode.Modulate, paint)`.
 * The caller reuses [paint]; it must not share it across threads.
 */
expect fun Canvas.drawMeshGrid(
    image: ImageBitmap,
    cols: Int,
    rows: Int,
    deformedPixels: FloatArray,
    paint: Paint,
    verticesProvider: () -> Vertices,
    shaderProvider: () -> Shader,
)
