plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
val hasUploadKey = System.getenv("UPLOAD_KEYSTORE")?.let { File(it).exists() } == true

android {
    namespace = "com.burningdisk.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.burningdisk.app"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        ndk { abiFilters += listOf("arm64-v8a") }
    }

    signingConfigs {
        // A shared debug key kept in the repo so every friends build can update
        // the previous install. Never used for the Play Store edition.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // The private Play upload key, supplied by CI secrets (see docs/PLAY_STORE.md).
        create("upload") {
            val path = System.getenv("UPLOAD_KEYSTORE")
            if (hasUploadKey) {
                storeFile = file(path!!)
                storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("UPLOAD_KEY_ALIAS")
                keyPassword = System.getenv("UPLOAD_KEY_PASSWORD")
            }
        }
    }

    flavorDimensions += "edition"
    productFlavors {
        // Everything: hack catalog, box art downloads, Snes9x. For you and friends.
        create("full") {
            dimension = "edition"
            buildConfigField("boolean", "STORE_EDITION", "false")
            signingConfig = signingConfigs.getByName("debug")
        }
        // Google Play: no hack catalog, no box art downloads, no internet,
        // bsnes instead of the non-commercial Snes9x.
        create("store") {
            dimension = "edition"
            applicationId = "com.burningdisk.player"
            buildConfigField("boolean", "STORE_EDITION", "true")
            // Without the upload key (e.g. on pull requests) it falls back to the
            // debug key: fine for testing, but Play will only accept upload-key builds.
            signingConfig = signingConfigs.getByName(if (hasUploadKey) "upload" else "debug")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            // R8 code shrinking (Google Play requires it from 2027): removes unused code
            // and resources and obfuscates the rest. Keep rules are in proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signing comes from the edition (see productFlavors).
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        jniLibs { useLegacyPackaging = true }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    testOptions {
        unitTests.all {
            // xz's encoder (used only by tests to build LZMA patches) trips an internal assert on flush.
            it.jvmArgs("-da:org.tukaani...")
            it.testLogging {
                events("passed", "failed")
                showStandardStreams = true
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
            }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    // Cast pulls in an old androidx.fragment (1.1.0) that Play flags as outdated; use a current one.
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Libretro frontend library (also powers Lemuroid).
    implementation("com.github.Swordfish90:LibretroDroid:0.14.0")

    // xz/LZMA decoder for xdelta patches that use LZMA secondary compression.
    implementation("org.tukaani:xz:1.9")
    // .7z archives (ROMs and patches are often shipped as 7z). 1.21 sticks to Java 8 APIs, which suits Android.
    implementation("org.apache.commons:commons-compress:1.21")
    // .rar archives (RAR4; RAR5 gets a clear message).
    implementation("com.github.junrar:junrar:7.5.5")

    // QR codes for inviting friends' phones as controllers
    implementation("com.google.zxing:core:3.5.3")

    // TV casting: Google Cast opens our page on the TV, WebRTC carries the game
    // picture to it (or to a TV's web browser) with almost no buffering.
    implementation("com.google.android.gms:play-services-cast-framework:22.0.0")
    implementation("io.getstream:stream-webrtc-android:1.3.10")

    testImplementation("junit:junit:4.13.2")
}
