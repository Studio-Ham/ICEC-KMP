package com.studioham.icec

import com.google.android.datatransport.cct.CctBackendFactory
import com.google.android.datatransport.runtime.EventInternal
import com.google.android.datatransport.runtime.backends.BackendFactory
import com.google.android.datatransport.runtime.backends.BackendRequest
import com.google.android.datatransport.runtime.backends.BackendResponse
import com.google.android.datatransport.runtime.backends.CreationContext
import com.google.android.datatransport.runtime.backends.TransportBackend

// ponytail: Recheck the SDK's transport name when upgrading Crashlytics. Unknown transports stay blocked.
private const val CRASHLYTICS_REPORT = "FIREBASE_CRASHLYTICS_REPORT"

class CrashlyticsBackendFactory : BackendFactory {
    override fun create(context: CreationContext): TransportBackend = CrashlyticsTransportBackend(CctBackendFactory().create(context))
}

internal class CrashlyticsTransportBackend(
    private val backend: TransportBackend,
) : TransportBackend {
    override fun decorate(event: EventInternal): EventInternal =
        if (event.transportName == CRASHLYTICS_REPORT) backend.decorate(event) else event

    override fun send(request: BackendRequest): BackendResponse {
        val reports = request.events.filter { it.transportName == CRASHLYTICS_REPORT }
        if (reports.isEmpty()) return BackendResponse.ok(0, null)
        return backend.send(
            BackendRequest
                .builder()
                .setEvents(reports)
                .setExtras(request.extras)
                .build(),
        )
    }
}
