package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.unit.IntSize
import com.studioham.icec.media.graphics.MaskOverlaySurface
import com.studioham.icec.media.graphics.createLinearImageShader
import com.studioham.icec.media.graphics.drawMeshGrid

/**
 * Draws [image] through [mesh] for the preview, the mask overlay and the save (spec 6절).
 *
 * [deformedPixels] holds row-major `(x, y)` per vertex in [image] pixels. The owner rewrites it in place and calls
 * [invalidate]. Texture coordinates are the same texels in [image] pixels, so a vertex left on its texel draws the
 * original pixels. The [Vertices] and the shader are built only when a draw needs them (never on the Android API 24–28
 * preview), then reused until [invalidate]; a zoom or pan of a settled mesh allocates nothing.
 * One instance draws on one thread.
 */
internal class MochiRenderer(
    private val image: ImageBitmap,
    private val mesh: MeshSpec,
    private val deformedPixels: FloatArray,
) {
    init {
        require(deformedPixels.size == mesh.vertexCount * 2) { "deformedPixels ${deformedPixels.size} for $mesh" }
    }

    private val paint = Paint()
    private val textureCoordinates = List(mesh.vertexCount) { texel(image, mesh, it) }

    // Android ignores the blend mode and always multiplies; white vertices keep the texture color on both platforms.
    private val colors = List(mesh.vertexCount) { Color.White }
    private val indices = mochiMeshIndices(mesh)
    private val positions =
        object : AbstractList<Offset>() {
            override val size get() = mesh.vertexCount

            override fun get(index: Int) = Offset(deformedPixels[index * 2], deformedPixels[index * 2 + 1])
        }
    private var vertices: Vertices? = null
    private var shader: Shader? = null
    private val verticesProvider = {
        vertices ?: Vertices(VertexMode.Triangles, positions, textureCoordinates, colors, indices).also { vertices = it }
    }
    private val shaderProvider = { shader ?: createLinearImageShader(image).also { shader = it } }

    /** [deformedPixels] changed; the next draw builds new [Vertices]. [imageChanged]: the pixels of [image] changed too. */
    fun invalidate(imageChanged: Boolean = false) {
        vertices = null
        // An iOS shader holds a copy of the bitmap pixels.
        if (imageChanged) shader = null
    }

    fun draw(canvas: Canvas) {
        canvas.drawMeshGrid(image, mesh.cols, mesh.rows, deformedPixels, paint, verticesProvider, shaderProvider)
    }
}

/**
 * The saved photo: [source] through the frozen mesh on a `#FFFFFF` background, so transparent pixels save white
 * (spec 9절, AC-14). A zero offset keeps its vertex exactly on its texel, so a fixed area saves unchanged (AC-12).
 */
internal fun renderMochiOffscreen(
    source: ImageBitmap,
    snapshot: MochiSaveSnapshot,
): ImageBitmap {
    val mesh = snapshot.mesh
    val offsets = snapshot.displacementUv
    require(offsets.size == mesh.vertexCount * 2) { "displacementUv ${offsets.size} for $mesh" }
    val deformedPixels = FloatArray(offsets.size)
    for (k in 0 until mesh.vertexCount) {
        val texel = texel(source, mesh, k)
        deformedPixels[k * 2] = texel.x + offsets[k * 2] * source.width
        deformedPixels[k * 2 + 1] = texel.y + offsets[k * 2 + 1] * source.height
    }
    val result = ImageBitmap(source.width, source.height)
    val canvas = Canvas(result)
    val width = source.width.toFloat()
    val height = source.height.toFloat()
    canvas.drawRect(0f, 0f, width, height, Paint().apply { color = Color.White })
    MochiRenderer(source, mesh, deformedPixels).draw(canvas)
    snapshot.maskWeights?.let { weights ->
        // A cell triangle across the mask edge also moves its weight-0 pixels; those get the original back (AC-12).
        // The preview keeps the mesh alone, about a pixel off along that edge.
        val maskWidth = snapshot.maskWidth
        val maskHeight = weights.size / maskWidth
        val deformed = MaskOverlaySurface(maskWidth, maskHeight)
        deformed.update(ByteArray(weights.size) { if (weights[it].toInt() == 0) 0 else -1 }, Color.Black, 0, 0, maskWidth, maskHeight)
        // Nearest sampling: a pixel whose bilinear weight is 0 lands on a 0 texel. DstIn keeps the mesh only where the
        // mask moves; the original, then white, fill the rest from below.
        canvas.drawImageRect(
            deformed.image,
            srcSize = IntSize(maskWidth, maskHeight),
            dstSize = IntSize(source.width, source.height),
            paint =
                Paint().apply {
                    filterQuality = FilterQuality.None
                    blendMode = BlendMode.DstIn
                },
        )
        canvas.drawImage(source, Offset.Zero, Paint().apply { blendMode = BlendMode.DstOver })
        canvas.drawRect(
            0f,
            0f,
            width,
            height,
            Paint().apply {
                color = Color.White
                blendMode = BlendMode.DstOver
            },
        )
    }
    return result
}

/**
 * Two triangles per cell, cut from top-left to bottom-right like AOSP `SkiaCanvas::drawBitmapMesh` on Android API
 * 24–28, so every path draws the same pixels and [MochiMeshDeformer.toOriginal] inverts them.
 */
internal fun mochiMeshIndices(mesh: MeshSpec): List<Int> =
    buildList(mesh.cols * mesh.rows * 6) {
        for (r in 0 until mesh.rows) {
            for (c in 0 until mesh.cols) {
                val v00 = r * (mesh.cols + 1) + c
                val v01 = v00 + mesh.cols + 1
                addAll(listOf(v00, v01, v01 + 1, v00, v01 + 1, v00 + 1))
            }
        }
    }

/** Vertex [k]'s texel in [image] pixels; `drawBitmapMesh` samples the same point. */
private fun texel(
    image: ImageBitmap,
    mesh: MeshSpec,
    k: Int,
) = Offset(
    (k % (mesh.cols + 1)) * image.width / mesh.cols.toFloat(),
    (k / (mesh.cols + 1)) * image.height / mesh.rows.toFloat(),
)
