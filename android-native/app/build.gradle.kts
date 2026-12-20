import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}

// The commit this build was made from, baked in at build time so the
// in-app update check can compare it with the branch head on GitHub.
// Falls back to "unknown" when git is not around (a build from a bare
// source copy), so the build never fails over it.
val buildCommitSha: String = runCatching {
    ProcessBuilder("git", "rev-parse", "--short", "HEAD")
        .directory(rootDir)
        .redirectErrorStream(true)
        .start()
        .inputStream.bufferedReader().readText().trim()
}.getOrDefault("").ifBlank { "unknown" }

android {
    namespace = "com.charlotte.luke.nativeapp"
    compileSdk = 36

    defaultConfig {
        // Different id from the Capacitor app (com.charlotte.luke) so both
        // can sit on the same phone side by side.
        applicationId = "com.charlotte.luke.native"
        minSdk = 26
        targetSdk = 36
        versionCode = 31
        versionName = "1.0"

        // The in-app update check compares this with the branch head.
        buildConfigField("String", "BUILD_COMMIT_SHA", "\"$buildCommitSha\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            if (keystorePropertiesFile.exists()) {
                storeFile = rootProject.file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        // The in-app update check reads BuildConfig.BUILD_COMMIT_SHA.
        buildConfig = true
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-process:2.8.5")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.navigation:navigation-compose:2.8.0")

    // Networking + JSON: Retrofit + OkHttp + kotlinx.serialization.
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // Images: Coil, with its own disk cache (kept small for a 4 GB phone).
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Sticker background cut-out (Batch F3): ML Kit Subject
    // Segmentation. Unbundled — the model lives in Google Play
    // services and downloads on first use (~200 KB added to the app,
    // no model bundled), still beta (16.0.0-beta1). See
    // logic/Cutout.kt for why this model and not the website's ISNet.
    implementation("com.google.android.gms:play-services-mlkit-subject-segmentation:16.0.0-beta1")

    // Roster scan (v30): ML Kit Text Recognition v2, unbundled — the
    // model lives in Google Play services and downloads on first use
    // (~260 KB added to the app, no model bundled), the same on-demand
    // shape as the subject-segmentation model above. The roster
    // screenshot is read on the phone and never uploaded. See
    // data/RosterOcr.kt for the choice over Tesseract Android.
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")

    // The gallery sign-in token lives in EncryptedSharedPreferences.
    implementation("androidx.security:security-crypto:1.1.0-alpha06")

    // Fingerprint / face unlock for the sign-in: BiometricPrompt +
    // a Keystore key that only unlocks with a biometric, so the saved
    // password can only be read after a fingerprint or face check.
    // FragmentActivity is the prompt's host (BiometricPrompt takes a
    // FragmentActivity, not a plain ComponentActivity) — it comes in
    // explicitly here rather than only transitively through biometric.
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.6.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
