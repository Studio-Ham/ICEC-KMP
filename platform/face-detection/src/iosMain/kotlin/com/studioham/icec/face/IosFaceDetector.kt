package com.studioham.icec.face

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.CGSizeMake
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.Photos.PHAsset
import platform.Photos.PHImageContentModeAspectFit
import platform.Photos.PHImageManager
import platform.Photos.PHImageRequestOptions
import platform.Photos.PHImageRequestOptionsDeliveryModeHighQualityFormat
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFace
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceDetector
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceDetectorLandmarkModeAll
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceDetectorLandmarkModeNone
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceDetectorOptions
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceDetectorPerformanceModeAccurate
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceLandmarkTypeLeftEye
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceLandmarkTypeMouthBottom
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceLandmarkTypeNoseBase
import swiftPMImport.ICEC.platform.platform.face.detection.MLKFaceLandmarkTypeRightEye
import swiftPMImport.ICEC.platform.platform.face.detection.MLKVisionImage
import kotlin.coroutines.resume
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@OptIn(ExperimentalForeignApi::class)
class IosFaceDetector : FaceDetector {
    private val detector = createDetector(MLKFaceDetectorLandmarkModeNone)
    private val verifier by lazy { createDetector(MLKFaceDetectorLandmarkModeAll) }

    private fun createDetector(mode: Long) =
        MLKFaceDetector.faceDetectorWithOptions(
            MLKFaceDetectorOptions().apply {
                performanceMode = MLKFaceDetectorPerformanceModeAccurate
                minFaceSize = MIN_FACE_SIZE.toDouble()
                landmarkMode = mode
            },
        )

    /** UX-040: asks iOS for background time so leaving the app does not suspend a running analysis. */
    override suspend fun detect(photoId: String): List<FaceBounds> {
        val app = UIApplication.sharedApplication
        val task = app.beginBackgroundTaskWithExpirationHandler(null)
        try {
            val start = TimeSource.Monotonic.markNow()
            return detect(load(photoId), start)
        } finally {
            app.endBackgroundTask(task)
        }
    }

    /** ML Kit's synchronous API throws when called on the main thread. */
    internal suspend fun detect(
        image: UIImage,
        start: TimeMark = TimeSource.Monotonic.markNow(),
    ): List<FaceBounds> =
        withContext(Dispatchers.Default) {
            val vision = MLKVisionImage(image.rgbx()).apply { orientation = image.imageOrientation }
            val (width, height) = image.size.useContents { width to height }
            val faces = detector.resultsInImage(vision, null) ?: error("Face detection failed")
            val boxes = faces.map { (it as MLKFace).box(width, height) }
            resolveFaceDuplicates(boxes, start.elapsedNow()) {
                verify(vision).map { (it as MLKFace).landmarks(width, height) }
            }
        }

    /** Use the asynchronous API so a slow recheck cannot block the primary result. */
    private suspend fun verify(image: MLKVisionImage): List<*> =
        suspendCancellableCoroutine { continuation ->
            verifier.processImage(image) { faces, _ -> continuation.resume(faces.orEmpty()) }
        }

    private fun MLKFace.box(
        width: Double,
        height: Double,
    ) = frame.useContents {
        bounds(origin.x, origin.y, origin.x + size.width, origin.y + size.height, width, height)
    }

    private fun MLKFace.landmarks(
        width: Double,
        height: Double,
    ): LandmarkFace {
        fun point(type: String?): FacePoint? {
            val position = landmarkOfType(type ?: return null)?.position ?: return null
            return FacePoint((position.x / width).toFloat(), (position.y / height).toFloat())
        }

        return LandmarkFace(
            box(width, height),
            point(MLKFaceLandmarkTypeLeftEye),
            point(MLKFaceLandmarkTypeRightEye),
            point(MLKFaceLandmarkTypeNoseBase),
            point(MLKFaceLandmarkTypeMouthBottom),
        )
    }

    /** Photo no larger than [MAX_SIDE], downloading from iCloud when needed. */
    private suspend fun load(photoId: String): UIImage {
        val asset = PHAsset.fetchAssetsWithLocalIdentifiers(listOf(photoId), null).firstObject as? PHAsset ?: error("No photo $photoId")
        val options =
            PHImageRequestOptions().apply {
                deliveryMode = PHImageRequestOptionsDeliveryModeHighQualityFormat
                networkAccessAllowed = true
            }
        return suspendCancellableCoroutine { continuation ->
            PHImageManager.defaultManager().requestImageForAsset(
                asset,
                CGSizeMake(MAX_SIDE, MAX_SIDE),
                PHImageContentModeAspectFit,
                options,
            ) { image, _ ->
                continuation.resume(image ?: error("Cannot load photo $photoId"))
            }
        }
    }

    private companion object {
        const val MAX_SIDE = 2048.0
    }
}

/** ML Kit on physical devices fails to find faces in BGRX images or images with row padding. */
@OptIn(ExperimentalForeignApi::class)
internal fun UIImage.rgbx(): UIImage {
    val source = CGImage ?: return this
    val width = CGImageGetWidth(source)
    val height = CGImageGetHeight(source)
    val colorSpace = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return this
    val context = CGBitmapContextCreate(null, width, height, 8u, width * 4u, colorSpace, CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value)
    CGColorSpaceRelease(colorSpace)
    context ?: return this

    CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), source)
    val converted = CGBitmapContextCreateImage(context)
    CGContextRelease(context)
    converted ?: return this

    return try {
        UIImage.imageWithCGImage(converted, scale = scale, orientation = imageOrientation)
    } finally {
        CGImageRelease(converted)
    }
}
