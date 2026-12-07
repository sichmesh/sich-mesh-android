// SICH Mesh for Android. The screens are Jetpack Compose (Google's open-source AndroidX libraries); the link to
// the device (Bluetooth, the service, ORLYK's HTTPS) is the Android SDK only. No analytics, no ads, no trackers.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "org.sichmesh.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.sichmesh.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.2.2"
    }

    // The SICH release key. It is never in this repository: GitHub Actions takes it from the repository's
    // secrets (see .github/workflows/build.yml), a developer's own machine from these environment variables.
    // Without them (a fork, a pull request, a local build) the APK is signed with the debug key: test builds only.
    signingConfigs {
        val ks = System.getenv("SICH_KEYSTORE")
        if (!ks.isNullOrEmpty()) create("sich") {
            storeFile = file(ks)
            storePassword = System.getenv("SICH_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("SICH_KEY_ALIAS")
            keyPassword = System.getenv("SICH_KEYSTORE_PASSWORD")   // PKCS12 (keytool's default): one password for both
        }
    }

    buildTypes {
        // the test build: its own app ("SICH Mesh DEV", org.sichmesh.app.dev) next to the release one, debug key
        debug {
            applicationIdSuffix = ".dev"
            versionNameSuffix = "-dev"
        }
        release {
            isMinifyEnabled = true            // R8: smaller, names obfuscated
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("sich") ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true; compose = true }
}

dependencies {
    val bom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(bom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.biometric:biometric:1.1.0")          // the app lock: fingerprint / face (Google, open source)
    // biometric 1.1.0 brings fragment 1.2.5, which crashes on activity 1.9 permission requests
    // ("Can only use lower 16 bits for requestCode"): a current fragment replaces it
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")            // the real org.json for the PC tests (Android's is a stub there)
}
