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
        versionCode = 12
        versionName = "1.1.10"
    }

    buildTypes {
        release {
            // R8 usuwa nieużywany kod bibliotek (głównie Compose) i skraca nazwy, a potem
            // usuwane są nieużywane zasoby – APK jest kilka razy mniejszy niż wersja debug.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Próbna wersja release do testów na telefonach: .\gradlew.bat assembleRelease -PtestRelease
            // podpisuje ją kluczem debug z tego komputera. Bez tego APK nie jest podpisany
            // (tak buduje F-Droid, który podpisuje go sam). Do publikacji potrzebny własny klucz wydań.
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
        // BuildConfig.VERSION_NAME – numer wersji na dole ekranu głównego.
        buildConfig = true
    }
    // Język można zmienić w aplikacji, więc paczka AAB (Google Play) musi zawierać
    // wszystkie tłumaczenia – bez dzielenia na osobne pliki dla każdego języka.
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
    // WebSocket (Binance) i zapytania REST (Binance, CoinGecko, NBP)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    testImplementation("junit:junit:4.13.2")
}
