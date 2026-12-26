import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.roborazzi)
}

val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

// Robolectric downloads its 209 MB android-all jar from Maven Central the first time a test
// class starts; one transient error then fails every Robolectric class before any test runs.
// Resolve the exact jar through Gradle (which caches it and retries like any dependency) and
// point Robolectric at the local copy, so test execution never downloads anything (#526).
val robolectricAndroidAll = configurations.create("robolectricAndroidAll") {
    isCanBeConsumed = false
    isCanBeResolved = true
}
val robolectricDependencyDir = layout.buildDirectory.dir("robolectric-deps")
val prepareRobolectricDependencies = tasks.register<Copy>("prepareRobolectricDependencies") {
    from(robolectricAndroidAll)
    into(robolectricDependencyDir)
}
val liveScreens = providers.gradleProperty("liveScreens").getOrElse("false")

android {
    namespace = "com.streamtube.app"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "app.bbmtube.player"
        minSdk = 26
        targetSdk = 36
        versionCode = 211
        versionName = "2.0.11"
        // Where in-app updates come from, as owner/name; it can also be set in the app (Settings › About).
        buildConfigField("String", "UPDATE_REPO", "\"${providers.gradleProperty("updateRepo").getOrElse("xskysharma/bbm-tube")}\"")
        vectorDrawables { useSupportLibrary = true }
        // 64-bit phones and older 32-bit ones, in one file. -Pabi=x86_64 makes one for the emulator.
        ndk { abiFilters += providers.gradleProperty("abi").getOrElse("arm64-v8a,armeabi-v7a").split(',') }
    }

    // Two apps from one source: phones and tablets, and Android TV. Each has its own package, so both can be installed.
    flavorDimensions += "device"
    productFlavors {
        create("phone") { dimension = "device"; buildConfigField("boolean", "TELEVISION", "false") }
        create("tv") { dimension = "device"; applicationId = "app.bbmtube.tv"; buildConfigField("boolean", "TELEVISION", "true") }
    }

    signingConfigs {
        create("release") {
            val envStore = System.getenv("ANDROID_KEYSTORE_PATH")
            if (!envStore.isNullOrBlank() && file(envStore).exists()) {
                storeFile = file(envStore)
                storePassword = System.getenv("ANDROID_STORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            } else if (keystoreProps.isNotEmpty()) {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
            // Every scheme, for phone makers' installers that check the older ones; v3 also lets the key be changed later.
            enableV1Signing = true
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            isDebuggable = false
            isJniDebuggable = false
            if (!providers.gradleProperty("unsignedForOfflineSigning").isPresent) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    splits {
        abi { isEnable = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
            freeCompilerArgs.addAll(
                "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
                "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
                "-opt-in=androidx.compose.animation.ExperimentalSharedTransitionApi",
            )
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        // Python and FFmpeg run as programs, so they must be real files on disk.
        jniLibs { useLegacyPackaging = true }
        resources {
            excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module")
        }
    }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "4g"
                // Test classes side by side: -PtestForks=3.
                it.maxParallelForks = providers.gradleProperty("testForks").getOrElse("1").toInt()
                // Each class starts with a fresh app: settings are shared within a process.
                it.setForkEvery(1)
                it.systemProperty("robolectric.graphicsMode", "NATIVE")
                it.systemProperty("robolectric.dependency.dir", robolectricDependencyDir.get().asFile.absolutePath)
                it.systemProperty("streamtube.liveScreens", liveScreens)
                it.dependsOn(prepareRobolectricDependencies)
            }
        }
    }
    lint {
        abortOnError = true
        checkReleaseBuilds = true
    }
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    coreLibraryDesugaring(libs.desugar)

    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation)
    implementation(libs.androidx.window)

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.animation)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.dash)
    implementation(libs.media3.hls)
    implementation(libs.media3.session)
    implementation(libs.media3.ui)
    implementation(libs.media3.okhttp)

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.datastore)
    implementation(libs.work)

    implementation(libs.coil.compose)
    implementation(libs.coil.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.okhttp)
    implementation(libs.okhttp.doh)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    implementation(libs.newpipe.extractor)
    implementation(libs.ytdlp.library)
    implementation(libs.ytdlp.ffmpeg)
    implementation(libs.mlkit.translate)
    implementation(libs.haze)
    // The QR code that moves subscriptions: drawn and read in the app itself. Only phones have the camera part.
    implementation(libs.zxing.core)
    "phoneImplementation"(libs.camera.core)
    "phoneImplementation"(libs.camera.camera2)
    "phoneImplementation"(libs.camera.lifecycle)
    "phoneImplementation"(libs.camera.compose)
    implementation(libs.media3.database)
    implementation(libs.media3.datasource)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.work.testing)
    // The SDK 36 jar that Robolectric 4.18 asks for; keep it out of the test classpath.
    // When bumping Robolectric or adding a `@Config(sdk = ...)`, check its SdkConfig for the
    // matching android-all-instrumented version and update this pin: dependency.dir has no
    // Maven Central fallback, so a missing jar fails the test class immediately.
    robolectricAndroidAll("org.robolectric:android-all-instrumented:16-robolectric-13921718-2-i7")
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
