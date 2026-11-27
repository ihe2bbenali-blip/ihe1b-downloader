import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Signing key lives in ../credentials (git-ignored). Created by scripts/create-keystore.ps1.
val keystoreProps = Properties().apply {
    val f = rootProject.file("credentials/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.ihe1b.downloader"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.ihe1b.downloader"
        minSdk = 29 // Android 10+: saving to Downloads via MediaStore needs no storage permission
        targetSdk = 34
        versionCode = 15
        versionName = "2.0.0"
        ndk { abiFilters += listOf("arm64-v8a") } // modern phones only; keeps the APK small
    }

    signingConfigs {
        create("release") {
            if (keystoreProps.isNotEmpty()) {
                storeFile = rootProject.file("credentials/" + keystoreProps["storeFile"])
                storePassword = keystoreProps["storePassword"] as String
                keyAlias = keystoreProps["keyAlias"] as String
                keyPassword = keystoreProps["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false // youtubedl-android uses Jackson reflection
            if (keystoreProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }

    // youtubedl-android runs bundled python/ffmpeg binaries: they must be extracted on install.
    packaging { jniLibs { useLegacyPackaging = true } }
}

dependencies {
    val ytdl = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$ytdl")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$ytdl")

    implementation(platform("androidx.compose:compose-bom:2024.09.03"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // Already pulled in by youtubedl-android; declared so our own JSON parsing compiles and is unit-testable.
    implementation("com.fasterxml.jackson.core:jackson-databind:2.11.1")

    // ihe1b Music: background player with media notification / lock-screen controls (Ihab approved 2026-11-26).
    val media3 = "1.4.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // Official Google sign-in/authorization for reading the user's YouTube likes / subscriptions.
    implementation("com.google.android.gms:play-services-auth:21.2.0")

    testImplementation("junit:junit:4.13.2")
}
