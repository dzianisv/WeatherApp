plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Built-in OpenWeather key: supplied at build time, never committed.
// CI: repo secret OPENWEATHER_API_KEY. Local: local.properties openweather.key=...
val owKey: String = System.getenv("OPENWEATHER_API_KEY")
    ?: (rootProject.file("local.properties").takeIf { it.exists() }?.let { f ->
        f.readLines().firstOrNull { it.startsWith("openweather.key=") }?.substringAfter("=")?.trim()
    } ?: "")

android {
    namespace = "app.weatherapp"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.weatherapp"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "0.3.2"
        buildConfigField("String", "OPENWEATHER_API_KEY", "\"$owKey\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    buildTypes {
        release {
            isMinifyEnabled = false
            // Prototype: debug-sign the release APK so it is installable.
            // (v0.1.0 shipped unsigned and Android refused to install it.)
            // A real keystore build will need a reinstall, not an update.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui:1.7.2")
    implementation("androidx.compose.material3:material3:1.3.0")
    implementation("androidx.compose.foundation:foundation:1.7.2")
    implementation("com.google.android.gms:play-services-location:21.3.0")
}
