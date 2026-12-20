package com.studioham.icec.face

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SIMILAR_IOU = 0.65f
private const val MIN_CONTAINMENT = 0.90f
private const val MIN_AREA_RATIO = 0.25f
private const val CONFIRMED_IOU = 0.80f
private const val LANDMARK_TOLERANCE = 0.03f

/** Points use the same upright image fractions as [FaceBounds]. */
internal data class FacePoint(
    val x: Float,
    val y: Float,
)

/** Keep the box even when landmarks are missing. It can be a second person. */
internal data class LandmarkFace(
    val bounds: FaceBounds,
    val leftEye: FacePoint?,
    val rightEye: FacePoint?,
    val nose: FacePoint?,
    val mouth: FacePoint?,
)

/** Verify candidates once per image. Never substitute the second pass for the primary detections. */
internal suspend fun resolveFaceDuplicates(
    faces: List<FaceBounds>,
    elapsed: Duration,
    verify: suspend () -> List<LandmarkFace>,
): List<FaceBounds> {
    // Leave room for the caller's 10-second deadline, including the time spent loading the photo.
    if (faces.size < 2 || elapsed >= 8.seconds) return faces
    val candidates = faces.mapIndexed { i, face -> faces.indices.filter { j -> i != j && face.isCandidate(faces[j]) } }
    if (candidates.all { it.isEmpty() }) return faces
    val verified =
        try {
            withTimeoutOrNull(1500.milliseconds) { verify() } ?: return faces
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return faces
        }

    val duplicates = mutableSetOf<Int>()
    for ((i, whole) in faces.withIndex()) {
        if (candidates[i].isEmpty()) continue
        val nearby = verified.filter { it.bounds.intersection(whole) > 0f }
        val match = nearby.singleOrNull { it.bounds.iou(whole) >= CONFIRMED_IOU } ?: continue
        if (!match.fits(whole)) continue
        if (nearby.size > 1) {
            val crops = faces.repeatedCrops(whole, match, nearby)
            if (crops.any { it in candidates[i] }) duplicates.addAll(crops)
            continue
        }

        // With only one landmark set, never suppress through a chain of overlapping faces.
        val j = candidates[i].singleOrNull() ?: continue
        if (candidates[j].size != 1 || verified.any { it !== match && it.bounds.intersection(faces[j]) > 0f }) continue
        val score = match.bounds.iou(whole)
        val otherScore = match.bounds.iou(faces[j])
        if (score < otherScore || (score == otherScore && i > j)) continue
        if (match.confirms(whole, faces[j])) duplicates.add(j)
    }
    return faces.filterIndexed { index, _ -> index !in duplicates }
}

/** ML Kit can return several upper-face boxes with the very same landmarks, even outside those boxes. */
private fun List<FaceBounds>.repeatedCrops(
    whole: FaceBounds,
    match: LandmarkFace,
    nearby: List<LandmarkFace>,
): List<Int> {
    if (nearby.any { !match.sameLandmarks(it, whole) }) return emptyList()
    return nearby.mapNotNull { face ->
        if (face === match) return@mapNotNull null
        val index = indices.singleOrNull { face.bounds.iou(this[it]) >= CONFIRMED_IOU } ?: return@mapNotNull null
        val crop = this[index]
        val ratio = crop.area / whole.area
        if (ratio >= MIN_AREA_RATIO && ratio < 1f && face.nose in crop && face.mouth != null && face.mouth.y > crop.bottom) {
            index
        } else {
            null
        }
    }
}

private fun LandmarkFace.sameLandmarks(
    other: LandmarkFace,
    whole: FaceBounds,
): Boolean {
    fun close(
        a: FacePoint?,
        b: FacePoint?,
    ) = a != null && b != null &&
        abs(a.x - b.x) <= (whole.right - whole.left) * LANDMARK_TOLERANCE &&
        abs(a.y - b.y) <= (whole.bottom - whole.top) * LANDMARK_TOLERANCE

    return close(leftEye, other.leftEye) && close(rightEye, other.rightEye) && close(nose, other.nose) && close(mouth, other.mouth)
}

private fun FaceBounds.isCandidate(other: FaceBounds): Boolean {
    val overlap = intersection(other)
    if (overlap <= 0f) return false
    val smaller = minOf(area, other.area)
    return overlap / (area + other.area - overlap) >= SIMILAR_IOU ||
        (overlap / smaller >= MIN_CONTAINMENT && smaller / maxOf(area, other.area) >= MIN_AREA_RATIO)
}

private fun LandmarkFace.fits(box: FaceBounds) = leftEye in box && rightEye in box && nose in box && mouth in box

private fun LandmarkFace.confirms(
    whole: FaceBounds,
    other: FaceBounds,
): Boolean {
    if (leftEye !in other || rightEye !in other || mouth == null) return false
    // Nearly identical boxes must share all four points. For a nested box, require a cropped upper face.
    return if (whole.iou(other) >= SIMILAR_IOU) {
        nose in other && mouth in other
    } else {
        whole.area > other.area && mouth.y > other.bottom
    }
}

private val FaceBounds.area get() = (right - left) * (bottom - top)

private operator fun FaceBounds.contains(point: FacePoint?) = point != null && point.x in left..right && point.y in top..bottom

private fun FaceBounds.intersection(other: FaceBounds): Float {
    val width = minOf(right, other.right) - maxOf(left, other.left)
    val height = minOf(bottom, other.bottom) - maxOf(top, other.top)
    return width.coerceAtLeast(0f) * height.coerceAtLeast(0f)
}

private fun FaceBounds.iou(other: FaceBounds): Float {
    val overlap = intersection(other)
    return overlap / (area + other.area - overlap)
}
