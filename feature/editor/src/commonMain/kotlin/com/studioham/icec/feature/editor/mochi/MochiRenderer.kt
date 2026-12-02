package com.studioham.icec.feature.editor.mochi

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.VertexMode
import androidx.compose.ui.graphics.Vertices
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.studioham.icec.media.graphics.MaskOverlaySurface
import com.studioham.icec.media.graphics.createLinearImageShader
import com.studioham.icec.media.graphics.drawMeshGrid

/**
 * Draws [image] in its own pixels (docs/specs/mochi-elastic.md 5절): the original as the back layer, then one front
 * layer per moving region, the latest grab on top. At rest it draws the original alone.
 *
 * A front layer is the photo through the region mesh, kept inside the region alpha at rest and moved: the moved part
 * stretches over the photo, and the stretched photo covers the region where it was, so a concave region never shows
 * its original twice. Everything is clipped to the photo rect, square corners kept. One instance draws on one thread.
 */
internal class MochiRenderer(
    private val image: ImageBitmap,
    private val physics: MochiPhysicsEngine,
    private val deformer: MochiMeshDeformer,
    private val regions: MochiRegions,
    private val maskWidth: Int,
    private val maskHeight: Int,
) {
    private val paint = Paint()
    private val meshPaint = Paint()
    private val layerPaint = Paint()
    private val inside = Paint().apply { blendMode = BlendMode.SrcIn }
    private val bounds = Rect(0f, 0f, image.width.toFloat(), image.height.toFloat())
    private val imageShader by lazy { createLinearImageShader(image) }
    private val bytes by lazy { ByteArray(maskWidth * maskHeight) }

    // ponytail: one mask-size alpha bitmap per region that moved since the last relabel; free settled ones if memory bites.
    private val alphas = HashMap<Int, Pair<MaskOverlaySurface, Lazy<Shader>>>()
    private var alphaLabels = -1
    private var pixels = FloatArray(0)
    private val indices = HashMap<MeshSpec, List<Int>>()
    private val white = HashMap<Int, List<Color>>()

    fun draw(canvas: Canvas) {
        canvas.save()
        canvas.clipRect(bounds)
        canvas.drawImage(image, Offset.Zero, paint)
        if (regions.labeledVersion != alphaLabels) {
            alphas.clear()
            alphaLabels = regions.labeledVersion
        }
        for (i in (0 until physics.count).sortedBy { physics.serial[it] }) {
            val id = physics.region[i]
            val mesh = deformer.meshOf(id) ?: continue
            val (surface, shader) =
                alphas.getOrPut(id) {
                    val surface = MaskOverlaySurface(maskWidth, maskHeight)
                    regions.bytes(id, bytes)
                    surface.update(bytes, Color.White, 0, 0, maskWidth, maskHeight)
                    surface to lazy { createLinearImageShader(surface.image) }
                }
            canvas.saveLayer(bounds, layerPaint)
            canvas.drawImageRect(
                surface.image,
                IntOffset.Zero,
                IntSize(maskWidth, maskHeight),
                IntOffset.Zero,
                IntSize(image.width, image.height),
                paint,
            )
            drawMesh(canvas, mesh, surface.image, meshPaint) { shader.value }
            drawMesh(canvas, mesh, image, inside) { imageShader }
            canvas.restore()
        }
        canvas.restore()
    }

    /** [texture] through [mesh]: texture points at the original uv, positions at the shown uv, in [image] pixels. */
    private fun drawMesh(
        canvas: Canvas,
        mesh: RegionMesh,
        texture: ImageBitmap,
        paint: Paint,
        shader: () -> Shader,
    ) {
        val spec = mesh.spec
        val n = spec.vertexCount
        if (pixels.size < 2 * n) pixels = FloatArray(2 * n)
        for (k in 0 until n) {
            pixels[2 * k] = mesh.shown[2 * k] * image.width
            pixels[2 * k + 1] = mesh.shown[2 * k + 1] * image.height
        }
        val vertices = {
            Vertices(
                VertexMode.Triangles,
                List(n) { Offset(pixels[2 * it], pixels[2 * it + 1]) },
                List(n) { Offset(mesh.base[2 * it] * texture.width, mesh.base[2 * it + 1] * texture.height) },
                // Android ignores the blend mode and always multiplies; white keeps the texture color on both platforms.
                white.getOrPut(n) { List(n) { Color.White } },
                indices.getOrPut(spec) { mochiMeshIndices(spec) },
            )
        }
        canvas.drawMeshGrid(texture, spec.cols, spec.rows, pixels, paint, vertices, shader)
    }
}

/**
 * Two triangles per cell, cut from top-left to bottom-right like AOSP `SkiaCanvas::drawBitmapMesh` on Android API
 * 24–28, so every path draws the same pixels and [RegionMesh.toOriginal] inverts them.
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
