import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.hilt.android)
    alias(libs.plugins.ksp)
}

// Release signing comes from keystore.properties (never committed). Without it,
// release builds are produced unsigned and cannot be installed or published.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

android {
    namespace = "com.example.alpr"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.alpr"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        if (keystoreProperties.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.findByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
            ndk {
                // Emulators on CI runners are x86_64
                abiFilters += listOf("x86_64")
            }
        }
    }

    lint {
        lintConfig = rootProject.file("lint.xml")
        warningsAsErrors = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += listOf("/META-INF/{AL2.0,LGPL2.1}")
        }
    }

    androidResources {
        noCompress += listOf("onnx", "ort")
    }
}

/**
 * Copies the single-source-of-truth files into the app's generated assets so the APK can never
 * carry a stale copy: the syntax rules from shared-specs/, and from ml-platform/artifacts/models
 * the manifest plus exactly the model files it lists (nothing else in that folder ships).
 */
abstract class SyncSharedAssetsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val syntaxRules: RegularFileProperty

    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val modelsDir: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        syntaxRules.get().asFile.copyTo(File(out, "regional_syntax_rules.json"))

        val models = modelsDir.get().asFile
        val manifest = File(models, "manifest.json")
        if (!manifest.exists()) throw GradleException("Missing $manifest: build the models first (ml-platform: dvc repro)")
        manifest.copyTo(File(out, manifest.name))
        @Suppress("UNCHECKED_CAST")
        val entries = (groovy.json.JsonSlurper().parse(manifest) as Map<String, Any>)["models"] as Map<String, Map<String, Any>>
        for ((role, entry) in entries) {
            val file = File(models, entry.getValue("file") as String)
            if (!file.exists()) throw GradleException("Manifest entry '$role' points at missing ${file.name}")
            file.copyTo(File(out, file.name))
        }
    }
}

val repoRoot = rootProject.layout.projectDirectory.dir("..")
val syncSharedAssets = tasks.register<SyncSharedAssetsTask>("syncSharedAssets") {
    syntaxRules.set(repoRoot.file("shared-specs/regional_syntax_rules.json"))
    modelsDir.set(repoRoot.dir("ml-platform/artifacts/models"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(syncSharedAssets, SyncSharedAssetsTask::outputDir)
    }
}

dependencies {
    // Project Core Modules
    implementation(project(":core-alpr-engine"))
    implementation(project(":core-model-manager"))
    implementation(project(":core-database"))

    // Project Feature Modules
    implementation(project(":feature-scanner"))
    implementation(project(":feature-history"))
    implementation(project(":feature-settings"))

    // AndroidX & Architecture
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // Jetpack Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    // Hilt Dependency Injection
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
