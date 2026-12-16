import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.openassist.app"
    compileSdk = 34
    ndkVersion = "25.2.9519653"

    defaultConfig {
        applicationId = "com.openassist.app"
        minSdk = 29
        targetSdk = 34
        versionCode = 76
        versionName = "1.68.2"

        ndk {
            abiFilters.addAll(listOf("arm64-v8a", "x86_64"))
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    signingConfigs {
        val persistentDebugKeystore = file("debug.keystore")
        val persistentDebugKeystoreB64 = file("debug.keystore.b64")
        if (!persistentDebugKeystore.exists() && persistentDebugKeystoreB64.exists()) {
            val cleanB64 = persistentDebugKeystoreB64.readText().replace("\\s+".toRegex(), "")
            persistentDebugKeystore.writeBytes(Base64.getDecoder().decode(cleanB64))
        }

        getByName("debug") {
            if (persistentDebugKeystore.exists()) {
                storeFile = persistentDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
        maybeCreate("release").apply {
            val envKeystorePath = System.getenv("OPENASSIST_KEYSTORE_PATH")
            val releaseKeystore = if (!envKeystorePath.isNullOrBlank()) file(envKeystorePath) else file("release.keystore")
            val envStorePass = System.getenv("OPENASSIST_STORE_PASSWORD")
            if (releaseKeystore.exists() && !envStorePass.isNullOrBlank()) {
                storeFile = releaseKeystore
                storePassword = envStorePass
                keyAlias = System.getenv("OPENASSIST_KEY_ALIAS") ?: "openassist"
                keyPassword = System.getenv("OPENASSIST_KEY_PASSWORD") ?: envStorePass
            } else if (persistentDebugKeystore.exists()) {
                storeFile = persistentDebugKeystore
                storePassword = "android"
                keyAlias = "androiddebugkey"
                keyPassword = "android"
            }
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            val releaseSigning = signingConfigs.getByName("release")
            signingConfig = if (releaseSigning.storeFile != null) {
                releaseSigning
            } else {
                signingConfigs.getByName("debug")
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

    sourceSets {
        getByName("main") {
            assets.setSrcDirs(listOf("../assets"))
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
}
