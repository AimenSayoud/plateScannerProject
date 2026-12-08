// Standalone, zero-UI computer vision and inference SDK

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.example.alpr.engine"
    compileSdk = 37

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    lint {
        lintConfig = rootProject.file("lint.xml")
        warningsAsErrors = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources {
        // Keep ONNX/ORT models uncompressed so ONNX Runtime can memory-map them
        noCompress += listOf("onnx", "ort")
    }

    testOptions {
        unitTests.all {
            // Conformance vectors and golden data are shared with the Python test suite
            it.systemProperty("alpr.sharedSpecsDir", rootProject.file("../shared-specs").absolutePath)
            it.systemProperty("alpr.modelsDir", rootProject.file("../ml-platform/artifacts/models").absolutePath)
        }
    }
}

dependencies {
    // Exposed in the engine's public API (OrtEnvironment, Mat, Point)
    api(libs.onnxruntime.android)
    api(libs.opencv.android)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // android.jar stubs org.json in local unit tests; use the real implementation there
    testImplementation(libs.org.json)
    // Desktop OpenCV and ONNX Runtime natives so the real engine code runs in JVM unit tests
    testImplementation(libs.opencv.jvm)
    testRuntimeOnly(libs.onnxruntime.jvm)
}

// Unit tests run on the desktop JVM: swap the Android AARs (Android-only natives) for desktop builds.
configurations.configureEach {
    if (name.endsWith("UnitTestRuntimeClasspath")) {
        exclude(group = "com.microsoft.onnxruntime", module = "onnxruntime-android")
        exclude(group = "org.opencv", module = "opencv")
    }
}
