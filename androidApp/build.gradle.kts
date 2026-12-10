import com.android.aapt.Resources
import com.android.apksig.ApkVerifier
import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuiltArtifactsLoader
import com.android.build.api.variant.ResValue
import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.MapProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Properties
import java.util.zip.ZipFile
import javax.inject.Inject

val icecApplicationId = "com.studioham.icec"
val qaApplicationId = "$icecApplicationId.qa"
val qaAppLabel = "ICEC-QA"
val advertisingIdPermission = "com.google.android.gms.permission.AD_ID"
val demoAdMobAppId = "ca-app-pub-3940256099942544~3347511713"
val demoBannerUnit = "ca-app-pub-3940256099942544/9214589741"
val bannerProperties =
    mapOf(
        "admob_banner_home" to "icec.admob.homeUnitId",
        "admob_banner_photo_result" to "icec.admob.photoResultUnitId",
        "admob_banner_mochi_saved" to "icec.admob.mochiSavedUnitId",
    )
val demoAdMobResources =
    bannerProperties.keys.associateWith { demoBannerUnit } + ("admob_app_id" to demoAdMobAppId)

val defaultProductionAdMobPath =
    "${System.getProperty("user.home")}/.icec/admob/android-production.properties"
val defaultReleaseKeystorePath =
    "${System.getProperty("user.home")}/.icec/keystore.properties"

data class KeystoreValues(
    val storeFile: File,
    val storePassword: String,
    val keyAlias: String,
    val keyPassword: String,
)

fun loadKeystoreValues(
    keystoreFile: File,
    contents: String,
    resolveStoreFile: (String) -> File,
): KeystoreValues {
    val props = Properties().apply { contents.reader().use(::load) }

    fun required(key: String): String =
        props.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() }
            ?: throw GradleException("Missing '$key' in keystore properties: ${keystoreFile.absolutePath}")

    val resolvedStoreFile = resolveStoreFile(required("storeFile"))
    if (!resolvedStoreFile.isFile) {
        throw GradleException("Keystore storeFile not found: ${resolvedStoreFile.absolutePath}")
    }
    return KeystoreValues(
        storeFile = resolvedStoreFile,
        storePassword = required("storePassword"),
        keyAlias = required("keyAlias"),
        keyPassword = required("keyPassword"),
    )
}

fun parseAndValidateProductionAdMob(
    contents: String,
    sourceDescription: String,
): Map<String, String> {
    val props = Properties().apply { contents.reader().use(::load) }
    val releaseAppId = props.getProperty("icec.admob.appId")?.trim()
    if (releaseAppId == null ||
        !releaseAppId.matches(Regex("ca-app-pub-[0-9]{16}~[0-9]+")) ||
        releaseAppId.startsWith("ca-app-pub-3940256099942544~")
    ) {
        throw GradleException("Set icec.admob.appId to a production AdMob app ID in $sourceDescription.")
    }
    val publisher = releaseAppId.substringBefore('~')
    val units =
        bannerProperties.mapValues { (_, property) ->
            val unit = props.getProperty(property)?.trim()
            if (unit == null || !unit.matches(Regex("$publisher/[0-9]+"))) {
                throw GradleException("Set $property for publisher $publisher in $sourceDescription.")
            }
            unit
        }
    if (units.values.toSet().size != bannerProperties.size) {
        throw GradleException("Use a separate AdMob banner unit for each placement in $sourceDescription.")
    }
    return units + ("admob_app_id" to releaseAppId)
}

abstract class VerifyQaApkTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkDir: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val aapt2Executable: RegularFileProperty

    @get:Internal
    abstract val builtArtifactsLoader: Property<BuiltArtifactsLoader>

    @get:Input
    abstract val expectedPackage: Property<String>

    @get:Input
    abstract val expectedLabel: Property<String>

    @get:Input
    abstract val expectedFileProviderAuthority: Property<String>

    @get:Input
    abstract val forbiddenPermission: Property<String>

    @get:Input
    abstract val expectedDemoResources: MapProperty<String, String>

    @get:Input
    @get:Optional
    abstract val expectedVersionCode: Property<Int>

    @get:Input
    abstract val requireSigned: Property<Boolean>

    @get:Inject
    abstract val execOperations: ExecOperations

    private fun runAapt2(
        aapt2: File,
        vararg args: String,
    ): String {
        val stdout = ByteArrayOutputStream()
        val stderr = ByteArrayOutputStream()
        val result =
            execOperations.exec {
                executable = aapt2.absolutePath
                args(*args)
                standardOutput = stdout
                errorOutput = stderr
                isIgnoreExitValue = true
            }
        if (result.exitValue != 0) {
            throw GradleException(
                "aapt2 ${args.joinToString(" ")} failed (${result.exitValue}):\n${stderr.toString(Charsets.UTF_8)}",
            )
        }
        return stdout.toString(Charsets.UTF_8)
    }

    @TaskAction
    fun verify() {
        val artifacts =
            builtArtifactsLoader.get().load(apkDir.get())
                ?: throw GradleException("No QA APK built artifacts found in ${apkDir.get().asFile.absolutePath}")
        val elements = artifacts.elements
        if (elements.size != 1) {
            throw GradleException("Expected exactly 1 QA APK, found ${elements.size}.")
        }
        val apkFile = File(elements.single().outputFile)
        if (!apkFile.isFile) {
            throw GradleException("QA APK file does not exist: ${apkFile.absolutePath}")
        }

        val aapt2 = aapt2Executable.get().asFile
        val pkg = expectedPackage.get()
        val label = expectedLabel.get()
        val fpAuthority = expectedFileProviderAuthority.get()
        val forbiddenPerm = forbiddenPermission.get()

        val badging = runAapt2(aapt2, "dump", "badging", apkFile.absolutePath)
        val packageMatch = Regex("""(?m)^package:\s+name='([^']+)'""").find(badging)
        val actualPackage = packageMatch?.groupValues?.get(1)
        if (actualPackage != pkg) {
            throw GradleException("QA APK manifest package mismatch: expected '$pkg', got '$actualPackage'.")
        }
        val labelMatch = Regex("""(?m)^application-label:'([^']*)'""").find(badging)
        val actualLabel = labelMatch?.groupValues?.get(1)
        if (actualLabel != label) {
            throw GradleException("QA APK launcher label mismatch: expected '$label', got '$actualLabel'.")
        }
        val expectedCode = expectedVersionCode.orNull
        if (expectedCode != null) {
            val codeMatch = Regex("""(?m)^package:[^\n]*\bversionCode='([^']+)'""").find(badging)
            val actualCode = codeMatch?.groupValues?.get(1)?.toIntOrNull()
            if (actualCode != expectedCode) {
                throw GradleException("QA APK versionCode mismatch: expected '$expectedCode', got '$actualCode'.")
            }
        }

        val permissions = runAapt2(aapt2, "dump", "permissions", apkFile.absolutePath)
        if (permissions.lines().any { it.contains("'$forbiddenPerm'") || it.contains(forbiddenPerm) }) {
            throw GradleException("QA APK must not declare $forbiddenPerm.")
        }

        val manifestTree = runAapt2(aapt2, "dump", "xmltree", apkFile.absolutePath, "--file", "AndroidManifest.xml")
        if (manifestTree.contains(forbiddenPerm)) {
            throw GradleException("QA APK AndroidManifest.xml must not contain $forbiddenPerm.")
        }
        val providerBlockRegex = Regex("""E:\s+provider\b[\s\S]*?(?=\n\s*E:\s+(?!meta-data\b)|\z)""")
        val hasFileProvider =
            providerBlockRegex.findAll(manifestTree).any { match ->
                val block = match.value
                block.contains("\"androidx.core.content.FileProvider\"") && block.contains("\"$fpAuthority\"")
            }
        if (!hasFileProvider) {
            throw GradleException("QA APK FileProvider with authority '$fpAuthority' not found in AndroidManifest.xml.")
        }

        val resourcesDump = runAapt2(aapt2, "dump", "resources", apkFile.absolutePath)
        val expectedStrings = expectedDemoResources.get() + ("app_name" to label)
        var admobAppIdResourceId: String? = null
        expectedStrings.forEach { (resName, expectedValue) ->
            val resourceBlockRegex =
                Regex(
                    """resource\s+(0x[0-9a-fA-F]+)\s+string/$resName\b[\s\S]*?(?=\n\s*resource\s+0x|\n\s*type\s+|\z)""",
                )
            val match =
                resourceBlockRegex.find(resourcesDump)
                    ?: throw GradleException("QA APK is missing string resource '$resName'.")
            if (resName == "admob_app_id") {
                admobAppIdResourceId = match.groupValues[1]
            }
            val escaped = Regex.escape(expectedValue)
            if (!Regex("""\(\)\s+\"$escaped\"""").containsMatchIn(match.value)) {
                throw GradleException("QA APK string/$resName does not match expected '$expectedValue'. Block:\n${match.value}")
            }
        }

        val expectedAppId = expectedDemoResources.get().getValue("admob_app_id")
        val metaDataBlockRegex = Regex("""E:\s+meta-data\b[\s\S]*?(?=\n\s*E:\s+|\z)""")
        val appIdMetaData =
            metaDataBlockRegex
                .findAll(manifestTree)
                .map { it.value }
                .firstOrNull { it.contains("\"com.google.android.gms.ads.APPLICATION_ID\"") }
                ?: throw GradleException("QA APK is missing AdMob APPLICATION_ID meta-data.")
        val resIdRef = admobAppIdResourceId?.let { "@$it" }
        if ((resIdRef == null || !appIdMetaData.contains(resIdRef)) && !appIdMetaData.contains("\"$expectedAppId\"")) {
            throw GradleException("QA APK AdMob APPLICATION_ID meta-data does not point to demo admob_app_id.")
        }

        if (requireSigned.get()) {
            val verification = ApkVerifier.Builder(apkFile).build().verify()
            if (!verification.isVerified || verification.signerCertificates.isEmpty()) {
                val errors = verification.errors.joinToString("; ")
                throw GradleException("QA APK signature verification failed for ${apkFile.name}: $errors")
            }
        }
    }
}

abstract class VerifyAdMobBundleTask : DefaultTask() {
    @get:InputFile
    @get:Optional
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val bundleFile: RegularFileProperty

    @get:Input
    abstract val expectedPackage: Property<String>

    @get:Input
    abstract val requiredPermission: Property<String>

    @get:Input
    @get:Optional
    abstract val expectedResources: MapProperty<String, String>

    @TaskAction
    fun verify() {
        val bundle =
            bundleFile.orNull?.asFile
                ?: throw GradleException("Set -Picec.distributionBundle=<path> to verify an Android bundle.")
        if (!bundle.isFile) {
            throw GradleException("Android bundle not found: ${bundle.absolutePath}")
        }
        val expected = expectedResources.get()
        val packageName = expectedPackage.get()
        val permission = requiredPermission.get()

        ZipFile(bundle).use { archive ->
            val resources =
                archive.getEntry("base/resources.pb")
                    ?: throw GradleException("Bundle has no base resource table.")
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
                if (values != setOf(id)) {
                    throw GradleException("Android bundle resource $name does not match production config.")
                }
            }

            val manifest =
                archive.getEntry("base/manifest/AndroidManifest.xml")
                    ?: throw GradleException("Bundle has no base manifest.")
            val root = archive.getInputStream(manifest).use(Resources.XmlNode::parseFrom).element
            val requestsAdvertisingId =
                root.childList.any { node ->
                    node.element.name == "uses-permission" &&
                        node.element.attributeList.any { attribute ->
                            attribute.name == "name" && attribute.value == permission
                        }
                }
            if (!requestsAdvertisingId) {
                throw GradleException("Production Android bundle must declare $permission.")
            }
        }
    }
}

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.googleServices)
    alias(libs.plugins.firebaseCrashlytics)
}

val rootProjectDir = rootProject.layout.projectDirectory

val productionAdMobPath = providers.gradleProperty("icec.admob.productionProperties").orElse(defaultProductionAdMobPath).get()
val productionAdMobFile = rootProjectDir.file(productionAdMobPath)
val productionAdMobContents = providers.fileContents(productionAdMobFile).asText.orNull

val releaseAdMobResources: Provider<Map<String, String>> =
    providers.provider {
        val contents =
            productionAdMobContents ?: throw GradleException(
                "Production AdMob properties file is missing: $productionAdMobPath. " +
                    "Create it or pass -Picec.admob.productionProperties=<path>.",
            )
        parseAndValidateProductionAdMob(contents, productionAdMobPath)
    }

val qaVersionCodeProvider: Provider<Int> =
    providers.gradleProperty("icec.qa.versionCode").map { raw ->
        raw.trim().toIntOrNull()?.takeIf { it > 0 }
            ?: throw GradleException("icec.qa.versionCode must be a positive integer, got '$raw'.")
    }

val qaKeystorePathProvider: Provider<String> = providers.gradleProperty("icec.qa.keystoreProperties")
val qaRequireSignedProvider: Provider<Boolean> =
    providers.gradleProperty("icec.qa.requireSigned").map { it.equals("true", ignoreCase = true) }.orElse(false)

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
        versionCode = 9
        versionName = "1.3.0"
        resValue("bool", "push_notifications_enabled", "false")
        demoAdMobResources.forEach { (name, value) -> resValue("string", name, value) }
    }

    // Release keys stay outside the repository. No file means an unsigned release (CI).
    val releaseKeystorePath =
        providers.gradleProperty("icec.keystoreProperties").orElse(defaultReleaseKeystorePath).get()
    val releaseKeystoreFile = rootProjectDir.file(releaseKeystorePath).asFile
    val releaseKeystoreContents = providers.fileContents(rootProjectDir.file(releaseKeystorePath)).asText.orNull
    if (releaseKeystoreContents != null) {
        val values = loadKeystoreValues(releaseKeystoreFile, releaseKeystoreContents) { raw -> file(raw) }
        signingConfigs.create("release") {
            storeFile = values.storeFile
            storePassword = values.storePassword
            keyAlias = values.keyAlias
            keyPassword = values.keyPassword
        }
    }

    // Optional independent QA signing. Omitted in PR CI to keep QA builds unsigned.
    val qaKeystorePath = qaKeystorePathProvider.orNull
    if (qaKeystorePath != null) {
        val qaKeystoreRegularFile = rootProjectDir.file(qaKeystorePath)
        val qaKeystoreFile = qaKeystoreRegularFile.asFile
        val qaKeystoreContents =
            providers.fileContents(qaKeystoreRegularFile).asText.orNull
                ?: throw GradleException("QA keystore properties file is missing: ${qaKeystoreFile.absolutePath}")
        val values =
            loadKeystoreValues(qaKeystoreFile, qaKeystoreContents) { raw ->
                val candidate = File(raw)
                if (candidate.isAbsolute) {
                    candidate
                } else {
                    file(raw).takeIf { it.isFile } ?: qaKeystoreFile.parentFile.resolve(raw)
                }
            }
        signingConfigs.create("qa") {
            storeFile = values.storeFile
            storePassword = values.storePassword
            keyAlias = values.keyAlias
            keyPassword = values.keyPassword
        }
    }

    buildTypes {
        release {
            resValue("bool", "push_notifications_enabled", "true")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = signingConfig != null
            }
        }
        create("qa") {
            initWith(getByName("release"))
            applicationIdSuffix = ".qa"
            signingConfig = signingConfigs.findByName("qa")
            matchingFallbacks += listOf("release")
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = signingConfig != null
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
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
    implementation(libs.google.datatransport.cct)
    implementation(libs.google.datatransport.runtime)
    implementation(libs.firebase.messaging)
    add("releaseImplementation", libs.firebase.crashlytics)
    add("qaImplementation", libs.firebase.crashlytics)
    testImplementation(kotlin("test-junit"))
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        demoAdMobResources.keys.forEach { key ->
            variant.resValues.put(
                variant.makeResValueKey("string", key),
                releaseAdMobResources.map { values -> ResValue(values.getValue(key)) },
            )
        }
    }

    onVariants(selector().withBuildType("qa")) { variant ->
        demoAdMobResources.forEach { (key, value) ->
            variant.resValues.put(variant.makeResValueKey("string", key), ResValue(value))
        }
        if (qaVersionCodeProvider.isPresent) {
            val code = qaVersionCodeProvider.get()
            variant.outputs.forEach { output ->
                output.versionCode.set(code)
            }
        }
        tasks.register("verifyQaApk", VerifyQaApkTask::class.java) {
            group = "verification"
            description = "Verifies the QA APK manifest, FileProvider authority, AD_ID absence, and demo AdMob resources."
            apkDir.set(variant.artifacts.get(SingleArtifact.APK))
            aapt2Executable.set(sdkComponents.aapt2.flatMap { it.executable })
            builtArtifactsLoader.set(variant.artifacts.getBuiltArtifactsLoader())
            expectedPackage.set(qaApplicationId)
            expectedLabel.set(qaAppLabel)
            expectedFileProviderAuthority.set("$qaApplicationId.fileprovider")
            forbiddenPermission.set(advertisingIdPermission)
            expectedDemoResources.set(demoAdMobResources)
            expectedVersionCode.set(qaVersionCodeProvider)
            requireSigned.set(qaRequireSignedProvider)
        }
    }
}

tasks.register("verifyAdMobBundle", VerifyAdMobBundleTask::class.java) {
    group = "verification"
    description = "Verifies a production Android App Bundle's AdMob resources and AD_ID permission."
    mustRunAfter("bundleRelease")
    val bundlePathProvider = providers.gradleProperty("icec.distributionBundle")
    bundleFile.set(bundlePathProvider.map { rootProjectDir.file(it) })
    expectedPackage.set(icecApplicationId)
    requiredPermission.set(advertisingIdPermission)
    expectedResources.set(releaseAdMobResources)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
