plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.chenavin.callbypass"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chenavin.callbypass"
        minSdk = 31
        // Kept at 34 on purpose: apps targeting 35+ can no longer lift a
        // Do Not Disturb that the user turned on. This app is sideloaded, so
        // the Play Store target requirement does not apply.
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }

    signingConfigs {
        // A fixed debug key checked into the repo, so every APK the cloud
        // build makes can be installed over the previous one.
        getByName("debug") {
            storeFile = rootProject.file("keystore/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
