package com.studioham.icec

import com.google.android.datatransport.Encoding
import com.google.android.datatransport.runtime.EncodedPayload
import com.google.android.datatransport.runtime.EventInternal
import com.google.android.datatransport.runtime.backends.BackendRequest
import com.google.android.datatransport.runtime.backends.BackendResponse
import com.google.android.datatransport.runtime.backends.TransportBackend
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CrashlyticsTransportBackendTest {
    @Test
    fun onlyCrashReportsReachTheNetworkBackend() {
        val forwarded = mutableListOf<BackendRequest>()
        val backend =
            CrashlyticsTransportBackend(
                object : TransportBackend {
                    override fun decorate(event: EventInternal): EventInternal = event

                    override fun send(request: BackendRequest): BackendResponse {
                        forwarded.add(request)
                        return BackendResponse.ok(0, null)
                    }
                },
            )
        val mlKitEvent = event("FIREBASE_ML_SDK")
        val sessionEvent = event("FIREBASE_APPQUALITY_SESSION")
        val crashReport = event("FIREBASE_CRASHLYTICS_REPORT")
        val destination = byteArrayOf(1, 2)

        backend.send(BackendRequest.create(listOf(mlKitEvent, sessionEvent)))
        assertTrue(forwarded.isEmpty())

        backend.send(
            BackendRequest
                .builder()
                .setEvents(listOf(mlKitEvent, crashReport, sessionEvent))
                .setExtras(destination)
                .build(),
        )
        assertEquals(listOf(crashReport), forwarded.single().events.toList())
        assertContentEquals(destination, forwarded.single().extras)
    }

    private fun event(name: String): EventInternal =
        EventInternal
            .builder()
            .setTransportName(name)
            .setEncodedPayload(EncodedPayload(Encoding.of("json"), byteArrayOf()))
            .setEventMillis(0)
            .setUptimeMillis(0)
            .build()
}
