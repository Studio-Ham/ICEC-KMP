package com.studioham.icec.face

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.fail
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class FaceDuplicateResolverTest {
    private val whole = FaceBounds(0.125f, 0.125f, 0.625f, 0.625f)
    private val upper = FaceBounds(0.1875f, 0.15625f, 0.5625f, 0.4375f)
    private val cropped = upper.copy(bottom = 0.49f)
    private val offset = FaceBounds(0.27f, 0.16f, 0.67f, 0.49f)
    private val other = FaceBounds(0.75f, 0.125f, 0.875f, 0.25f)
    private val evidence =
        LandmarkFace(
            bounds = whole.copy(left = 0.13f),
            leftEye = FacePoint(0.25f, 0.35f),
            rightEye = FacePoint(0.45f, 0.32f),
            nose = FacePoint(0.35f, 0.45f),
            mouth = FacePoint(0.375f, 0.54f),
        )

    @Test
    fun keepsTheOriginalWholeFaceAndUnrelatedFacesInOrder() =
        runTest {
            // #104: the smaller detection covers the eyes but ends above the mouth. IoU alone misses this case.
            for (faces in listOf(listOf(upper, other, whole), listOf(other, whole, upper))) {
                val result = resolveFaceDuplicates(faces, Duration.ZERO) { listOf(evidence) }
                assertEquals(listOf(other, whole), result)
            }
        }

    @Test
    fun keepsOneWholeFaceWhenTheSecondPassRepeatsSeveralCropsWithTheSameLandmarks() =
        runTest {
            // #104 on Android: one crop covers only one eye. Both crops have the whole face's landmarks.
            val repeated = evidence.copy(bounds = offset, leftEye = FacePoint(0.256f, 0.35f))
            val results = listOf(repeated, evidence, evidence.copy(bounds = cropped))
            for (faces in listOf(listOf(offset, whole, cropped, other), listOf(cropped, offset, whole, other))) {
                assertEquals(listOf(whole, other), resolveFaceDuplicates(faces, Duration.ZERO) { results })
            }
        }

    @Test
    fun preservesOverlappingDetectionsWhenOneLandmarkDiffersOrIsMissing() =
        runTest {
            val faces = listOf(whole, cropped, offset)
            val repeated = evidence.copy(bounds = offset)
            for (ambiguous in listOf(repeated.copy(nose = FacePoint(0.4f, 0.45f)), repeated.copy(mouth = null))) {
                val result =
                    resolveFaceDuplicates(faces, Duration.ZERO) {
                        listOf(evidence, evidence.copy(bounds = cropped), ambiguous)
                    }
                assertEquals(faces, result)
            }
        }

    @Test
    fun verifiesMultipleIndependentPairsOnlyOnce() =
        runTest {
            var calls = 0
            val shifted = whole.copy(left = 0.2f, right = 0.7f)
            val another =
                LandmarkFace(
                    other,
                    FacePoint(0.78f, 0.16f),
                    FacePoint(0.84f, 0.16f),
                    FacePoint(0.81f, 0.18f),
                    FacePoint(0.81f, 0.21f),
                )
            val result =
                resolveFaceDuplicates(listOf(whole, other, shifted, other), Duration.ZERO) {
                    calls++
                    listOf(another, evidence)
                }
            assertEquals(1, calls)
            assertEquals(listOf(whole, other), result)
        }

    @Test
    fun keepsTheBestMatchingOriginalBoxWhenTheTwoBoxesAreAlmostIdentical() =
        runTest {
            val shifted = whole.copy(left = 0.15f, right = 0.65f)
            val faces = listOf(shifted, other, whole)
            assertEquals(listOf(other, whole), resolveFaceDuplicates(faces, Duration.ZERO) { listOf(evidence) })
        }

    @Test
    fun includesTheOverlapThresholdsButKeepsUnverifiedBoxes() =
        runTest {
            // The first pair has IoU 26/40. The second covers 90% of a quarter-size box.
            val equalSize = bounds(0, 0, 33, 33, 64, 64)
            val shifted = bounds(7, 0, 40, 33, 64, 64)
            val large = bounds(0, 0, 40, 40, 64, 64)
            val nested = bounds(22, 0, 42, 20, 64, 64)
            for (faces in listOf(listOf(equalSize, shifted), listOf(large, nested))) {
                var calls = 0
                val result =
                    resolveFaceDuplicates(faces, Duration.ZERO) {
                        calls++
                        emptyList()
                    }
                assertEquals(1, calls)
                assertEquals(faces, result)
            }
        }

    @Test
    fun skipsVerificationForOrdinaryPhotosAndVerySmallNestedFaces() =
        runTest {
            val adjacent = FaceBounds(0.48f, 0.125f, 0.98f, 0.625f)
            val tiny = FaceBounds(0.25f, 0.25f, 0.49f, 0.49f)
            val inputs =
                listOf(
                    emptyList(),
                    listOf(whole),
                    listOf(whole, other),
                    listOf(whole, adjacent),
                    listOf(whole, tiny),
                    listOf(whole, offset),
                    listOf(whole, whole.copy(right = whole.left)),
                )
            for (faces in inputs) {
                assertEquals(faces, resolveFaceDuplicates(faces, Duration.ZERO) { fail("Unexpected second pass") })
            }
        }

    @Test
    fun preservesOverlappingPeopleEvenWhenOneHasNoLandmarks() =
        runTest {
            val faces = listOf(whole, upper)
            val second = LandmarkFace(upper, null, null, null, null)
            assertEquals(faces, resolveFaceDuplicates(faces, Duration.ZERO) { listOf(evidence, second) })
        }

    @Test
    fun preservesOriginalBoxesWhenTheVerifierIsInconclusive() =
        runTest {
            val faces = listOf(whole, upper)
            for (verification in listOf(
                emptyList(),
                listOf(evidence.copy(bounds = other)),
                listOf(evidence.copy(bounds = upper)),
                listOf(evidence.copy(rightEye = null)),
                listOf(evidence.copy(nose = null)),
                listOf(evidence.copy(mouth = null)),
                listOf(evidence.copy(leftEye = FacePoint(0.16f, 0.35f))),
                listOf(evidence.copy(mouth = FacePoint(0.4f, 0.41f))),
            )) {
                assertEquals(faces, resolveFaceDuplicates(faces, Duration.ZERO) { verification })
            }
        }

    @Test
    fun neverCollapsesAnAmbiguousChainOfOverlaps() =
        runTest {
            val faces = listOf(upper, whole, whole.copy(left = 0.225f, right = 0.725f))
            assertEquals(faces, resolveFaceDuplicates(faces, Duration.ZERO) { listOf(evidence) })
        }

    @Test
    fun keepsPrimaryResultsOnFailureOrTimeoutAndSkipsLateVerification() =
        runTest {
            val faces = listOf(whole, upper)
            assertEquals(faces, resolveFaceDuplicates(faces, Duration.ZERO) { error("Verification failed") })
            assertEquals(faces, resolveFaceDuplicates(faces, Duration.ZERO) { awaitCancellation() })
            assertEquals(faces, resolveFaceDuplicates(faces, 9.seconds) { fail("No time for verification") })
        }

    @Test
    fun propagatesCancellationAndRespectsTheCallersTimeout() =
        runTest {
            val faces = listOf(whole, upper)
            assertFailsWith<CancellationException> {
                resolveFaceDuplicates(faces, Duration.ZERO) { throw CancellationException() }
            }
            assertNull(withTimeoutOrNull(1L) { resolveFaceDuplicates(faces, Duration.ZERO) { awaitCancellation() } })
        }
}
