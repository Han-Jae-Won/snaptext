import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// GitHub counts its builds up, so a newer one always installs over an older one. 0 on a developer's computer.
val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
val buildTime = if (buildNumber == 0) "" else ZonedDateTime.now(ZoneId.of("Asia/Seoul")).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))

android {
    namespace = "com.snaptext"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.snaptext"
        minSdk = 26
        targetSdk = 36
        versionCode = maxOf(buildNumber, 1)
        versionName = "0.1.0"
        buildConfigField("int", "NUMBER", "$buildNumber")
        buildConfigField("String", "TIME", "\"$buildTime\"")
        ndk {
            // Real phones are arm64; keeps the APK small (ML Kit ships per-ABI native libs).
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        getByName("debug") {
            // Fixed debug key so each new CI build installs over the previous one.
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // Google ML Kit text recognition, bundled models (works offline, no Play Services download).
    implementation("com.google.mlkit:text-recognition-korean:16.0.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Offline translation (language packs download on first use) and language detection.
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.mlkit:language-id:17.0.6")
    // QR codes and barcodes in the live camera view (bundled model).
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    // Handwriting: runs the models that are downloaded on first use. 1.23.2 because later Android builds
    // carry a telemetry client and are 9-17MB larger.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    // "명사만 뽑기": on-device Korean morphological analysis.
    implementation("com.github.shin285:KOMORAN:3.3.9")

    testImplementation("junit:junit:4.13.2")
    // Android's own JSON classes are empty stubs in unit tests.
    testImplementation("org.json:json:20240303")
}
