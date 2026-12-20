package com.studioham.icec.face

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.os.Build
import android.provider.MediaStore.Images.Media
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.TimeSource
import com.google.mlkit.vision.face.FaceDetector as MlKitFaceDetector

class AndroidFaceDetector(
    context: Context,
) : FaceDetector {
    private val resolver = context.applicationContext.contentResolver
    private val detector = createDetector(FaceDetectorOptions.LANDMARK_MODE_NONE)
    private val verifier by lazy { createDetector(FaceDetectorOptions.LANDMARK_MODE_ALL) }

    private fun createDetector(landmarkMode: Int) =
        FaceDetection.getClient(
            FaceDetectorOptions
                .Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setMinFaceSize(MIN_FACE_SIZE)
                .setLandmarkMode(landmarkMode)
                .build(),
        )

    override suspend fun detect(photoId: String): List<FaceBounds> =
        withContext(Dispatchers.IO) {
            val start = TimeSource.Monotonic.markNow()
            val image = InputImage.fromBitmap(decode(photoId), 0)
            val faces = detector.faces(image).map { it.box(image) }
            resolveFaceDuplicates(faces, start.elapsedNow()) {
                verifier.faces(image).map { it.landmarks(image) }
            }
        }

    private suspend fun MlKitFaceDetector.faces(image: InputImage): List<Face> =
        suspendCancellableCoroutine { continuation ->
            process(image)
                .addOnSuccessListener { continuation.resume(it) }
                .addOnFailureListener { continuation.resumeWithException(it) }
        }

    private fun Face.box(image: InputImage) = with(boundingBox) { bounds(left, top, right, bottom, image.width, image.height) }

    private fun Face.landmarks(image: InputImage): LandmarkFace {
        fun point(type: Int) = getLandmark(type)?.position?.let { FacePoint(it.x / image.width, it.y / image.height) }

        return LandmarkFace(
            box(image),
            point(FaceLandmark.LEFT_EYE),
            point(FaceLandmark.RIGHT_EYE),
            point(FaceLandmark.NOSE_BASE),
            point(FaceLandmark.MOUTH_BOTTOM),
        )
    }

    /** Upright bitmap no larger than [MAX_SIDE]; the PRD allows downsampling for detection. */
    private fun decode(photoId: String): Bitmap {
        val uri = ContentUris.withAppendedId(Media.EXTERNAL_CONTENT_URI, photoId.toLong())
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                val scale = MAX_SIDE.toFloat() / maxOf(info.size.width, info.size.height)
                if (scale < 1) decoder.setTargetSize((info.size.width * scale).toInt(), (info.size.height * scale).toInt())
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
        }
        // API 24-27: BitmapFactory ignores EXIF, so turn the pixels upright to match PhotoLibrary.original().
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, size) }
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(maxOf(size.outWidth, size.outHeight)) }
        val bitmap =
            resolver.openInputStream(uri).use { BitmapFactory.decodeStream(it, null, options) }
                ?: error("Cannot decode photo $photoId")
        // A broken or unsupported EXIF block must not lose a photo that decoded; a missing permission already failed above.
        val orientation =
            runCatching {
                resolver.openInputStream(uri)?.use {
                    ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
                }
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        return bitmap.upright(orientation)
    }

    /**
     * This bitmap turned upright for an EXIF [orientation] (1-8). ponytail: copy of AndroidPhotoLibrary's matrix because
     * platform modules do not depend on each other; both must stay identical.
     */
    private fun Bitmap.upright(orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.setScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> matrix.apply { setRotate(90f) }.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> matrix.apply { setRotate(-90f) }.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return this
        }
        return Bitmap.createBitmap(this, 0, 0, width, height, matrix, true).also { if (it !== this) recycle() }
    }

    private companion object {
        const val MAX_SIDE = 2048

        fun sampleSize(side: Int): Int {
            var sample = 1
            while (side / (sample * 2) >= MAX_SIDE) sample *= 2
            return sample
        }
    }
}
