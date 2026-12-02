package com.studioham.icec.media.graphics

import android.os.Build
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.nativePaint

actual val drawsFreeMeshes: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

actual fun createLinearImageShader(image: ImageBitmap): Shader = ImageShader(image, TileMode.Clamp, TileMode.Clamp)

actual fun Canvas.drawMeshGrid(
    image: ImageBitmap,
    cols: Int,
    rows: Int,
    deformedPixels: FloatArray,
    paint: Paint,
    verticesProvider: () -> Vertices,
    shaderProvider: () -> Shader,
) {
    // Linear sampling for both paths; on Android the paint, not the shader, selects it.
    paint.filterQuality = FilterQuality.Low
    // Hardware drawVertices needs API 29; drawBitmapMesh is hardware-accelerated from API 18. API 24–28 software
    // canvases take drawBitmapMesh too: their drawVertices JNI needs one color per float, twice what Compose Vertices
    // holds, and aborts the process (AOSP android_graphics_Canvas.cpp).
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
        // The bitmap itself is the texture; a shader left by an earlier drawVertices would replace it.
        paint.shader = null
        nativeCanvas.drawBitmapMesh(image.asAndroidBitmap(), cols, rows, deformedPixels, 0, null, 0, paint.nativePaint)
    } else {
        paint.shader = shaderProvider()
        drawVertices(verticesProvider(), BlendMode.Modulate, paint)
    }
}
