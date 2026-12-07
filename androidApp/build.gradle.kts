import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties

val demoAdMobAppId = "ca-app-pub-3940256099942544~3347511713"
val demoBannerUnit = "ca-app-pub-3940256099942544/9214589741"
val adMobAppId = providers.gradleProperty("icec.admob.appId").orElse(demoAdMobAppId).get()
val liveAds = providers.gradleProperty("icec.admob.liveAds").orNull == "true"
val bannerProperties =
    mapOf(
        "admob_banner_home" to "icec.admob.homeUnitId",
        "admob_banner_photo_result" to "icec.admob.photoResultUnitId",
        "admob_banner_mochi_saved" to "icec.admob.mochiSavedUnitId",
    )

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

dependencies {
    implementation(projects.composeApp)
    implementation(projects.platform.media)
    implementation(projects.platform.faceDetection)
    implementation(libs.androidx.activity.compose)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.admob.android)
    implementation(libs.admob.ump)
}

android {
    namespace = "com.studioham.icec"
    buildFeatures {
        resValues = true
    }
    compileSdk =
        libs.versions.android.compileSdk
            .get()
            .toInt()

    defaultConfig {
        applicationId = "com.studioham.icec"
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.android.targetSdk
                .get()
                .toInt()
        versionCode = 6
        versionName = "1.2.0"
        resValue(
            "string",
            "admob_app_id",
            adMobAppId,
        )
        bannerProperties.keys.forEach { resValue("string", it, demoBannerUnit) }
    }

    // Release keys stay outside the repository. No file means an unsigned release (CI).
    val keystoreFile =
        file(
            providers.gradleProperty("icec.keystoreProperties").orNull
                ?: "${System.getProperty("user.home")}/.icec/keystore.properties",
        )
    if (keystoreFile.exists()) {
        val keystore = Properties().apply { keystoreFile.inputStream().use(::load) }
        signingConfigs.create("release") {
            storeFile = file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            if (liveAds) {
                require(adMobAppId != demoAdMobAppId && adMobAppId.matches(Regex("ca-app-pub-[0-9]+~[0-9]+")))
                val publisher = adMobAppId.substringBefore('~')
                val units =
                    bannerProperties.mapValues { (_, property) ->
                        val unit = providers.gradleProperty(property).orNull
                        require(unit != null && unit.matches(Regex("$publisher/[0-9]+"))) { "Set $property for the AdMob app publisher." }
                        unit
                    }
                require(units.values.toSet().size == bannerProperties.size) { "Use a separate AdMob banner unit for each placement." }
                units.forEach { (name, id) -> resValue("string", name, id) }
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
