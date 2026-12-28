// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    id("org.jetbrains.kotlin.plugin.serialization") version "2.3.21"
    alias(libs.plugins.ksp)
}

android {
    sourceSets["main"].java.srcDir("src/providers/kotlin")
    sourceSets["androidTest"].assets.srcDir("$projectDir/schemas")
    namespace = "app.tiviate"
    compileSdk = 36

    val testbed = project.hasProperty("testbed")
    defaultConfig {
        applicationId = if (testbed) "tv.colossus.guide.testbed" else "tv.colossus.guide"
        minSdk = 24
        targetSdk = 35
        versionCode = 90
        // One APK for 32-bit Fire OS and Google TV, 64-bit Android and Intel devices.
        ndk { abiFilters += setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64") }
        versionName = "1.4.5"
        resValue("string", "app_name", if (testbed) "Colossus QA" else "Colossus TV")
        testInstrumentationRunner = "app.tiviate.TiviateTestRunner"
        // Each instrumented test runs in a fresh process with cleared app data.
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        // Only the production release can request an Android package update.
        buildConfigField("boolean", "SELF_UPDATE", "false")
        buildConfigField("boolean", "PLAY", "false")
        buildConfigField("boolean", "TEST_TV", (testbed && project.hasProperty("tvTest")).toString())
    }

    if (!testbed) sourceSets["release"].manifest.srcFile("src/updater/AndroidManifest.xml")

    // No Google-encrypted dependency list in the APK: F-Droid and IzzyOnDroid reject it.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    val keystoreProps = Properties().apply {
        val f = rootProject.file("keystore.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    signingConfigs {
        if (keystoreProps.getProperty("storeFile") != null) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            buildConfigField("boolean", "SELF_UPDATE", (!testbed).toString())
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        animationsDisabled = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
}

kotlin {
    jvmToolchain(21)
    compilerOptions.freeCompilerArgs.add("-Xcontext-parameters")
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

ksp {
    arg("room.generateKotlin", "true")
    // Exported schemas let migrations be checked, so an update never wipes the viewer's data.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    // Menu and option icons (Apache-2.0); R8 keeps only the ones used.
    implementation(libs.compose.icons)
    // Android TV home screen rows (Favorites, Recent).
    implementation(libs.tvprovider)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.tv.material)
    implementation(libs.coroutines.android)
    implementation(libs.profileinstaller)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.room.paging)
    // AC3/E-AC3/DTS/MP2 audio the TV chip cannot decode (GPL-3.0; see NOTICE).
    implementation(libs.media3.ffmpeg.decoder)
    ksp(libs.room.compiler)
    androidTestImplementation(libs.room.testing)
    // room-testing reads schemas with kotlinx-serialization-json 1.8.1; tests resolve against the app's
    // classpath, so the app carries the matching core (Room pulls in 1.7.3 otherwise).
    implementation(libs.kotlinx.serialization.core)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")
    implementation("org.jsoup:jsoup:1.22.1")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation(libs.paging.runtime)
    implementation(libs.paging.compose)
    implementation(libs.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.datastore.preferences)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    // rtsp:// channels (IP cameras, some providers): report #132 crashed on one.
    implementation(libs.media3.exoplayer.rtsp)
    // DASH (.mpd): most DRM-protected channels (Widevine, ClearKey, PlayReady) come this way.
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.svg)
    // Recordings copied to a network folder (Settings → Recording) and played from it.
    implementation(libs.smbj)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.snakeyaml)
    testImplementation(libs.swagger.parser)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.work.testing)

    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.uiautomator)
    // Compose's test library brings Espresso 3.5, which fails on Android 16 phones; 3.7 works on both.
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.coroutines.test)
    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestUtil(libs.androidx.test.services)
}

// Carry AGP's API-specific dex metadata inside the signed, single APK. The
// updater can then stage base.dm without a second download or a hardcoded SDK map.
abstract class PackageInstallProfiles : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val artOutputs: ConfigurableFileCollection
    @get:Input abstract val packageName: Property<String>
    @get:Input abstract val version: Property<Int>
    @get:OutputDirectory abstract val generatedAssets: DirectoryProperty

    @TaskAction fun stage() {
        val root = generatedAssets.get().asFile
        root.deleteRecursively()
        val out = root.resolve("colossus-profiles").apply { mkdirs() }
        val index = artOutputs.asFileTree.files.single { it.name == "dex-metadata-map.properties" }
        val sdkMap = Properties().apply { index.inputStream().use { load(it) } }
        val ranges = sdkMap.stringPropertyNames().groupBy { sdkMap.getProperty(it) }
        check(ranges.isNotEmpty()) { "Missing release dex metadata" }
        val manifest = """{"packageName":"${packageName.get()}","versionCode":${version.get()}}"""
        for ((file, levels) in ranges) {
            val sdk = levels.map(String::toInt)
            val target = out.resolve("${sdk.min()}-${sdk.max()}.dm")
            ZipFile(index.parentFile.resolve(file)).use { source ->
                ZipOutputStream(target.outputStream().buffered()).use { zip ->
                    fun put(name: String, bytes: ByteArray) {
                        zip.putNextEntry(ZipEntry(name).apply { time = 315532800000L })
                        zip.write(bytes)
                        zip.closeEntry()
                    }
                    for (name in listOf("primary.prof", "primary.profm")) {
                        val entry = checkNotNull(source.getEntry(name)) { "Missing $name for $levels" }
                        put(name, source.getInputStream(entry).use { it.readBytes() })
                    }
                    put("manifest.json", manifest.toByteArray())
                }
            }
        }
    }
}

androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
    val id = variant.name.replaceFirstChar { it.uppercase() }
    val profileCompiler = tasks.matching { it.name == "compile${id}ArtProfile" }
    val stage = tasks.register<PackageInstallProfiles>("stage${id}InstallProfiles") {
        artOutputs.from(profileCompiler)
        packageName.set(variant.applicationId)
        version.set(variant.outputs.single().versionCode)
    }
    variant.sources.assets?.addGeneratedSourceDirectory(stage, PackageInstallProfiles::generatedAssets)
}

// OpenApiSpecTest reads docs/openapi.yaml, outside the module: Gradle must re-run the tests when it changes,
// or a spec-only edit would keep the last, now stale, results.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    inputs.file(rootProject.file("docs/openapi.yaml"))
}
