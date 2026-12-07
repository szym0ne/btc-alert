plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "pl.btcalert"
    compileSdk = 35

    defaultConfig {
        applicationId = "pl.btcalert"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "1.1.13"
    }

    buildTypes {
        release {
            // R8 removes unused library code (mainly Compose) and shortens names, and then
            // unused resources are removed – the APK is several times smaller than the debug one.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Test release build for phones: .\gradlew.bat assembleRelease -PtestRelease
            // signs it with this computer's debug key. Without it the APK is unsigned
            // (F-Droid builds it this way and signs it itself). Publishing needs a separate release key.
            if (project.hasProperty("testRelease")) {
                signingConfig = signingConfigs.getByName("debug")
            }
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
        // BuildConfig.VERSION_NAME – version number at the bottom of the main screen.
        buildConfig = true
    }
    // The language can be changed in the app, so an AAB (Google Play) must contain
    // all translations – without splitting into separate files per language.
    bundle {
        language {
            enableSplit = false
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // WebSocket (Binance) and REST requests (Binance, CoinGecko, NBP)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
}
