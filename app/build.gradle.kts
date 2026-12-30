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
    compileSdk = 36
    defaultConfig {
        applicationId = "app.weatherapp"
        minSdk = 26
        targetSdk = 36
        versionCode = 39
        versionName = "0.5.29"
        buildConfigField("String", "OPENWEATHER_API_KEY", "\"$owKey\"")
    }
    buildFeatures { compose = true; buildConfig = true }
    signingConfigs {
        create("upload") {
            // Upload key for Google Play App Signing. CI supplies the keystore
            // file + passwords via env; locally they come from signing.properties
            // (gitignored). When absent, release falls back to debug signing so
            // sideload builds stay installable.
            val ksFile = System.getenv("UPLOAD_KEYSTORE_FILE")
                ?: rootProject.file("signing.properties").takeIf { it.exists() }?.let { f ->
                    f.readLines().firstOrNull { it.startsWith("storeFile=") }?.substringAfter("=")?.trim() }
            if (ksFile != null) {
                storeFile = file(ksFile)
                storePassword = System.getenv("UPLOAD_KEYSTORE_PASSWORD") ?: ""
                keyAlias = System.getenv("UPLOAD_KEY_ALIAS") ?: "weatherapp-upload"
                keyPassword = System.getenv("UPLOAD_KEY_PASSWORD") ?: storePassword
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("UPLOAD_KEYSTORE_FILE") != null) signingConfigs.getByName("upload")
                            else signingConfigs.getByName("debug")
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
