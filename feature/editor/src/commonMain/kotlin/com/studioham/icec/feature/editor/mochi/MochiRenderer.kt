package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import com.studioham.icec.media.graphics.createLinearImageShader
import com.studioham.icec.media.graphics.drawMeshGrid

/**
 * Draws [image] through [mesh] for the preview and the save (spec 6절).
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
    private val indices =
        buildList(mesh.cols * mesh.rows * 6) {
            for (r in 0 until mesh.rows) {
                for (c in 0 until mesh.cols) {
                    val v00 = r * (mesh.cols + 1) + c
                    val v01 = v00 + mesh.cols + 1
                    addAll(listOf(v00, v00 + 1, v01, v01, v00 + 1, v01 + 1))
                }
            }
        }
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

    /** [deformedPixels] changed; the next draw builds new [Vertices]. */
    fun invalidate() {
        vertices = null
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
    canvas.drawRect(0f, 0f, source.width.toFloat(), source.height.toFloat(), Paint().apply { color = Color.White })
    MochiRenderer(source, mesh, deformedPixels).draw(canvas)
    return result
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
