import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

composeCompiler {
    stabilityConfigurationFiles.add(layout.projectDirectory.file("compose_stability.conf"))
}

android {
    // The two mail libraries each carry the same licence files.
    packaging {
        resources.excludes += setOf("META-INF/NOTICE.md", "META-INF/LICENSE.md", "META-INF/NOTICE", "META-INF/LICENSE", "META-INF/DEPENDENCIES")
    }
    namespace = "com.metrowin.launcher"
    compileSdk = 36
    // RNNoise (voice against background noise in the video editor), built from the sources in app/src/main/cpp.
    ndkVersion = "27.2.12479018"
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    defaultConfig {
        applicationId = "com.metrowin.launcher"
        minSdk = 26
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 127
        versionName = "27.1S"
    }

    // The key of the official release comes from keystore.properties in the root of the project (never committed: it is in
    // .gitignore): storeFile, storePassword, keyAlias and keyPassword. Without that file the release build stays unsigned.
    val keystoreFile = rootProject.file("keystore.properties")
    val official = keystoreFile.takeIf { it.exists() }?.let { file ->
        val keys = Properties().apply { file.inputStream().use { load(it) } }
        signingConfigs.create("official") {
            storeFile = rootProject.file(keys.getProperty("storeFile"))
            storePassword = keys.getProperty("storePassword")
            keyAlias = keys.getProperty("keyAlias")
            keyPassword = keys.getProperty("keyPassword")
        }
    }

    buildTypes {
        // -PidSuffix=.test builds a debug app with an id of its own, to try on a phone that has the real one, which it must not replace.
        getByName("debug") {
            providers.gradleProperty("idSuffix").orNull?.let { applicationIdSuffix = it }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (official != null) signingConfig = official
            // AGP writes the hash of the git commit into the APK (META-INF/version-control-info.textproto): a build from a checkout of
            // the tag and one from the working tree would differ by those bytes, which breaks a reproducible build (docs/progetti/build-riproducibile.md).
            vcsInfo.include = false
        }
        // The release build (shrunk and optimized, nothing of the debugging in it: the one to live with, it draws less battery than the
        // debug build) signed with the debug key, so that it installs over the debug build without losing anything. The release build
        // itself stays unsigned, for the key of whoever publishes it.
        create("optimized") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        // The user service that Shizuku starts (shizukuservice/IShellService.aidl).
        aidl = true
    }

    // F-Droid's scanner reports the dependency list the plugin signs into the APK, and it keeps the build from being reproducible.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    testOptions {
        unitTests {
            isReturnDefaultValues = true
            // Robolectric needs the merged resources and manifest for the screenshot tests.
            isIncludeAndroidResources = true
            // The screenshot tests of six languages in one process need more than the 512 MB a test process gets by default.
            all { it.maxHeapSize = "3g" }
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    implementation(project(":parsers"))
    implementation(project(":logic"))
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.common)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.android.mail)
    implementation(libs.android.activation)
    // Draws and reads the barcodes of the wallet (QR, Aztec, PDF417, EAN, Code 128, Code 39): Apache 2.0, nothing else is pulled in.
    implementation(libs.zxing.core)
    implementation(libs.osmdroid)
    // 7z archives: read and write (LZMA2 needs xz).
    implementation(libs.commons.compress)
    implementation(libs.xz)
    // Switches Wi-Fi and Bluetooth for people who run Shizuku (MIT): without Shizuku the buttons open the panels of Android as before.
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)

    testImplementation(libs.junit)
    // The SDK of the live tiles is tried against a provider that answers as the launcher does (TileSdkTest).
    testImplementation(project(":tile-sdk"))
    testImplementation(libs.org.json)
    testImplementation(libs.robolectric)
    // A mail server inside the tests (IMAP and SMTP on a local port), for the mail client: no real account. It brings its own copy of JavaMail, which the app already has.
    testImplementation("com.icegreen:greenmail-junit4:1.6.15") { exclude(group = "com.sun.mail"); exclude(group = "jakarta.mail"); exclude(group = "jakarta.activation") }
    testImplementation(libs.androidx.test.core)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Smoke tests on a device or emulator (src/androidTest): the safety net for the big refactors.
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.ext.junit)
    // 3.7 reads the input manager the way Android 17 allows; the version the Compose test library pulls in does not.
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
