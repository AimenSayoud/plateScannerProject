// core-alpr-engine/build.gradle.kts
// Standalone, Zero-UI Mobile Computer Vision & Inference SDK

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "com.example.alpr.engine"
    compileSdk = 35

    defaultConfig {
        minSdk = 26

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")

        ndk {
            // Restrict native binaries to 64-bit ARM (>98% of modern Android devices) to keep SDK lean (~11 MB)
            abiFilters += listOf("arm64-v8a")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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

    androidResources {
        // Prevent AAPT from compressing ONNX and ORT models so OrtSession can memory-map them directly
        noCompress += listOf("onnx", "ort")
    }
}

dependencies {
    // 1. Microsoft ONNX Runtime Mobile (Supports all YOLO pose & Transformer ops)
    implementation(libs.onnxruntime.android)

    // 2. Official OpenCV Android Archive (Maven Central)
    implementation(libs.opencv.android)

    // 3. Kotlin Coroutines for non-blocking asynchronous pipeline execution
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    // 4. Testing
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
