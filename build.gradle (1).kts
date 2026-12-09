plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.portbay.prototype"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.portbay.prototype"
        minSdk = 24
        targetSdk = 34
        versionCode = 3
        versionName = "0.3-driving-slice"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    androidResources { noCompress += listOf("bin") }
}
