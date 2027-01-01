plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.chenavin.callrecorder"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.chenavin.callrecorder"
        minSdk = 31
        targetSdk = 34
        versionCode = 1
        versionName = "0.1-test"
    }

    signingConfigs {
        // The same checked-in key CallBypass uses, so new builds install over old ones.
        getByName("debug") {
            storeFile = rootProject.file("../keystore/debug.keystore")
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
