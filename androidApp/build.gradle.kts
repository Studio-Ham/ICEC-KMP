import com.android.aapt.Resources
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.util.Properties
import java.util.zip.ZipFile

val icecApplicationId = "com.studioham.icec"
val advertisingIdPermission = "com.google.android.gms.permission.AD_ID"
val demoAdMobAppId = "ca-app-pub-3940256099942544~3347511713"
val demoBannerUnit = "ca-app-pub-3940256099942544/9214589741"
val distribution = providers.gradleProperty("icec.distribution").orNull
require(distribution == null || distribution in setOf("qa", "production")) { "Set icec.distribution to qa or production." }
val adMobAppId =
    if (distribution == null) {
        providers.gradleProperty("icec.admob.appId").orElse(demoAdMobAppId).get()
    } else {
        demoAdMobAppId
    }
val productionAdMobFile = layout.file(providers.gradleProperty("icec.admob.productionProperties").map { rootProject.file(it) })
val productionAdMobProperties =
    productionAdMobFile.orNull?.takeUnless { distribution == "qa" }?.let { file ->
        val contents =
            requireNotNull(providers.fileContents(file).asText.orNull) { "The file set by icec.admob.productionProperties is missing." }
        Properties().apply { contents.reader().use(::load) }
    }
val liveAds =
    when (distribution) {
        "qa" -> false
        "production" -> true
        else -> productionAdMobProperties != null || providers.gradleProperty("icec.admob.liveAds").orNull == "true"
    }
val bannerProperties =
    mapOf(
        "admob_banner_home" to "icec.admob.homeUnitId",
        "admob_banner_photo_result" to "icec.admob.photoResultUnitId",
        "admob_banner_mochi_saved" to "icec.admob.mochiSavedUnitId",
    )

fun releaseAdMobProperty(name: String): String? =
    if (productionAdMobProperties == null) {
        providers.gradleProperty(name).orNull
    } else {
        productionAdMobProperties.getProperty(name)
    }

val releaseAdMobResources =
    if (liveAds) {
        val releaseAppId = releaseAdMobProperty("icec.admob.appId")
        require(
            releaseAppId != null &&
                releaseAppId.matches(Regex("ca-app-pub-[0-9]{16}~[0-9]+")) &&
                !releaseAppId.startsWith("ca-app-pub-3940256099942544~"),
        ) {
            "Set icec.admob.appId to a production AdMob app ID."
        }
        val publisher = releaseAppId.substringBefore('~')
        val units =
            bannerProperties.mapValues { (_, property) ->
                val unit = releaseAdMobProperty(property)
                require(unit != null && unit.matches(Regex("$publisher/[0-9]+"))) { "Set $property for the AdMob app publisher." }
                unit
            }
        require(units.values.toSet().size == bannerProperties.size) { "Use a separate AdMob banner unit for each placement." }
        units + ("admob_app_id" to releaseAppId)
    } else {
        bannerProperties.keys.associateWith { demoBannerUnit } + ("admob_app_id" to adMobAppId)
    }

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
    namespace = icecApplicationId
    buildFeatures {
        resValues = true
    }
    compileSdk =
        libs.versions.android.compileSdk
            .get()
            .toInt()

    defaultConfig {
        applicationId = icecApplicationId
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.android.targetSdk
                .get()
                .toInt()
        versionCode = 8
        versionName = "1.3.0"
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
                releaseAdMobResources.forEach { (name, id) -> resValue("string", name, id) }
            }
        }
    }
    if (distribution == "qa") {
        sourceSets.named("release") {
            manifest.srcFile("src/qa/AndroidManifest.xml")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

tasks.register("verifyAdMobBundle") {
    val channel = requireNotNull(distribution) { "Set icec.distribution to verify an Android bundle." }
    val bundle = rootProject.file(requireNotNull(providers.gradleProperty("icec.distributionBundle").orNull))
    val expected = releaseAdMobResources
    val packageName = icecApplicationId
    val requiredPermission = advertisingIdPermission
    inputs.file(bundle)

    doLast {
        ZipFile(bundle).use { archive ->
            val resources = requireNotNull(archive.getEntry("base/resources.pb")) { "Bundle has no base resource table." }
            val table = archive.getInputStream(resources).use(Resources.ResourceTable::parseFrom)
            val strings =
                table.packageList
                    .singleOrNull { it.packageName == packageName }
                    ?.typeList
                    ?.singleOrNull { it.name == "string" }
                    ?.entryList
                    .orEmpty()
                    .associateBy { it.name }
            expected.forEach { (name, id) ->
                val values = strings[name]?.configValueList?.map { it.value.item.str.value }?.toSet()
                require(values == setOf(id)) { "Android bundle resource $name does not match the $channel channel." }
            }

            val manifest = requireNotNull(archive.getEntry("base/manifest/AndroidManifest.xml")) { "Bundle has no base manifest." }
            val root = archive.getInputStream(manifest).use(Resources.XmlNode::parseFrom).element
            val requestsAdvertisingId =
                root.childList.any { node ->
                    node.element.name == "uses-permission" &&
                        node.element.attributeList.any { attribute -> attribute.name == "name" && attribute.value == requiredPermission }
                }
            require(requestsAdvertisingId == (channel == "production")) {
                "Android bundle AD_ID permission does not match the $channel channel."
            }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
