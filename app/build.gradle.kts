plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "com.aetherproxy.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.aetherproxy.app"
        minSdk = 24
        targetSdk = 35
        versionCode = 3
        versionName = "1.1.0"

        // The UI is English only; drop the translations that libraries bundle.
        resourceConfigurations += listOf("en")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables.useSupportLibrary = true

        buildConfigField("String", "XRAY_VERSION", "\"26.11.9\"")
    }

    // Never commit a signing key or signing password. Debug builds use the
    // standard local Android debug key. Release builds are signed only when
    // explicit CI/local environment credentials are supplied.
    val releaseKeystorePath = providers.environmentVariable("AETHER_KEYSTORE_PATH").orNull
    if (!releaseKeystorePath.isNullOrBlank()) {
        signingConfigs {
            create("releaseEnv") {
                storeFile = file(releaseKeystorePath)
                storeType = "pkcs12"
                storePassword = providers.environmentVariable("AETHER_KEYSTORE_PASSWORD").orNull
                    ?: error("AETHER_KEYSTORE_PASSWORD is required")
                keyAlias = providers.environmentVariable("AETHER_KEY_ALIAS").orNull
                    ?: error("AETHER_KEY_ALIAS is required")
                keyPassword = providers.environmentVariable("AETHER_KEY_PASSWORD").orNull
                    ?: error("AETHER_KEY_PASSWORD is required")
            }
        }
    }

    // The Xray library is ~12 MB per CPU architecture. Build one APK per
    // architecture (phones need only arm64-v8a) plus a universal fallback.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
            isUniversalApk = true
        }
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
        release {
            if (!releaseKeystorePath.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("releaseEnv")
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        buildConfig = true
        aidl = true
    }

    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*",
            "/META-INF/*.version",
            "/kotlin/**",
            "DebugProbesKt.bin"
        )
        jniLibs.useLegacyPackaging = true
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    // Native Xray-core bridge (libXray v26.11.9, includes Xray-core v1.260327+).
    implementation(files("libs/libXray.aar"))

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation(platform("androidx.compose:compose-bom:2025.01.00"))
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("com.google.android.material:material:1.12.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("com.tencent:mmkv:1.3.17")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0")
    testImplementation("org.json:json:20240303")
}
