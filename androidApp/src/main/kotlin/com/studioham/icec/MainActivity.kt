package com.studioham.icec

import android.Manifest
import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.google.firebase.messaging.FirebaseMessaging
import com.studioham.icec.ads.AndroidBannerAds
import com.studioham.icec.face.AndroidFaceDetector
import com.studioham.icec.media.AndroidPhotoLibrary
import com.studioham.icec.media.AndroidPhotoPermission
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.Color as ComposeColor

class MainActivity : ComponentActivity() {
    private var ads: AndroidBannerAds? = null
    private var showingSplash by mutableStateOf(true)
    private var adConsentFinished = false

    // ComponentActivity owns the result registry and does not use FragmentActivity's callbacks.
    @SuppressLint("InvalidFragmentVersionForActivityResult")
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            if (adConsentFinished) finishStartup()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val graph = createAppGraph(AndroidPhotoPermission(this), AndroidPhotoLibrary(this), AndroidFaceDetector(this))
        val bannerAds = AndroidBannerAds(this)
        ads = bannerAds
        setContent {
            if (showingSplash) {
                Box(
                    modifier = Modifier.fillMaxSize().background(ComposeColor.Black),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = stringResource(R.string.app_name),
                        style = TextStyle(color = ComposeColor.White, fontSize = 32.sp, fontWeight = FontWeight.Bold),
                    )
                }
                LaunchedEffect(Unit) {
                    bannerAds.start {
                        lifecycleScope.launch {
                            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
                            adConsentFinished = true
                            requestNotificationPermission()
                        }
                    }
                }
            } else {
                App(graph, ads = bannerAds)
            }
        }
    }

    private fun requestNotificationPermission() {
        val preferences = getPreferences(MODE_PRIVATE)
        if (resources.getBoolean(R.bool.push_notifications_enabled) &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !NotificationManagerCompat.from(this).areNotificationsEnabled() &&
            !preferences.getBoolean("notification_permission_requested", false)
        ) {
            preferences.edit().putBoolean("notification_permission_requested", true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            finishStartup()
        }
    }

    private fun finishStartup() {
        if (resources.getBoolean(R.bool.push_notifications_enabled)) {
            FirebaseMessaging.getInstance().isAutoInitEnabled = NotificationManagerCompat.from(this).areNotificationsEnabled()
        }
        showingSplash = false
    }

    override fun onDestroy() {
        ads?.close()
        super.onDestroy()
    }
}
