plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Versions: a release passes PUPPETIER_VERSION (1.2.3) and PUPPETIER_VERSION_CODE (10203);
// other CI builds count up by run number.
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
val versionNameFromCi = System.getenv("PUPPETIER_VERSION")?.takeIf { it.isNotBlank() } ?: "0.0.$buildNumber" // test builds stay below every release, so they are offered it
val versionCodeFromCi = System.getenv("PUPPETIER_VERSION_CODE")?.toIntOrNull() ?: buildNumber

// The upload key, when CI has it (a PKCS12 file). Without it, release builds use the debug key so test builds still install.
val uploadKeystore: String? = System.getenv("PUPPETIER_KEYSTORE")?.takeIf { it.isNotBlank() && File(it).exists() }

android {
    namespace = "com.pptier.remote"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.puppetier.app"
        minSdk = 26
        targetSdk = 37
        versionCode = versionCodeFromCi
        versionName = versionNameFromCi
        buildConfigField("String", "GITHUB_REPO", "\"Sayandeep1013/PuppeTier\"")
    }

    signingConfigs {
        // One fixed debug key, so every test APK installs over the previous one.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (uploadKeystore != null) {
            create("upload") {
                storeFile = File(uploadKeystore)
                storeType = "pkcs12"
                storePassword = System.getenv("PUPPETIER_KEYSTORE_PASSWORD")
                keyAlias = "upload"
                keyPassword = System.getenv("PUPPETIER_KEYSTORE_PASSWORD")
            }
        }
    }

    // Where the app comes from decides how it updates itself.
    flavorDimensions += "store"
    productFlavors {
        // The APK on GitHub Releases: downloads and installs its own updates (Android asks to confirm).
        create("github") {
            dimension = "store"
            buildConfigField("String", "STORE", "\"github\"")
        }
        // Google Play: updates come from Play (in-app update API), never from anywhere else.
        create("play") {
            dimension = "store"
            buildConfigField("String", "STORE", "\"play\"")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (uploadKeystore != null) "upload" else "debug")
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
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.12.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.graphics:graphics-shapes:1.1.0")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("com.squareup.okhttp3:okhttp-sse:5.3.2")

    // Google Play in-app updates: in the Play build only.
    "playImplementation"("com.google.android.play:app-update-ktx:2.1.0")
}
