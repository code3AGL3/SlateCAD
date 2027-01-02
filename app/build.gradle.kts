plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.s25cad"
    compileSdk = 35
    ndkVersion = "28.2.13676358"

    defaultConfig {
        applicationId = "com.s25cad"
        minSdk = 29
        targetSdk = 35
        versionCode = 6
        versionName = "0.2.1-dev"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    val releaseKeystorePath = System.getenv("KEYSTORE_PATH")
    val releaseKeystorePassword = System.getenv("KEYSTORE_PASSWORD")
    val releaseKeyAlias = System.getenv("KEY_ALIAS")
    val releaseKeyPassword = System.getenv("KEY_PASSWORD")
    val hasReleaseSigning = !releaseKeystorePath.isNullOrBlank() &&
        !releaseKeystorePassword.isNullOrBlank() &&
        !releaseKeyAlias.isNullOrBlank() &&
        !releaseKeyPassword.isNullOrBlank() &&
        file(releaseKeystorePath).exists()

    val debugKeystorePath = System.getenv("DEBUG_KEYSTORE_PATH")?.trim()
    val hasExplicitDebugKeystore = !debugKeystorePath.isNullOrEmpty() && file(debugKeystorePath).exists()

    signingConfigs {
        getByName("debug") {
            if (hasExplicitDebugKeystore) {
                storeFile = file(debugKeystorePath!!)
                storePassword = System.getenv("DEBUG_KEYSTORE_PASSWORD")?.takeIf { it.isNotEmpty() } ?: "android"
                keyAlias = System.getenv("DEBUG_KEY_ALIAS")?.takeIf { it.isNotEmpty() } ?: "androiddebugkey"
                keyPassword = System.getenv("DEBUG_KEY_PASSWORD")?.takeIf { it.isNotEmpty() } ?: "android"
            }
        }
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(releaseKeystorePath!!)
                storePassword = releaseKeystorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".test"
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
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

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

val debugVersionCodeEnv = System.getenv("DEBUG_VERSION_CODE")?.trim()?.toIntOrNull()
val debugVersionNameEnv = System.getenv("DEBUG_VERSION_NAME")?.trim()?.takeIf { it.isNotEmpty() }

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        if (debugVersionCodeEnv != null && debugVersionCodeEnv > 0) {
            variant.outputs.forEach { output ->
                output.versionCode.set(debugVersionCodeEnv)
            }
        }
        if (debugVersionNameEnv != null) {
            variant.outputs.forEach { output ->
                output.versionName.set(debugVersionNameEnv)
            }
        }
    }
}

val buildRustCore by tasks.registering(Exec::class) {
    group = "rust"
    description = "Cross-compile cad_core for arm64-v8a via cargo-ndk and generate UniFFI Kotlin bindings"
    workingDir = rootProject.projectDir
    commandLine("bash", "scripts/build_rust.sh", "release")
    inputs.dir(rootProject.file("cad_core/src"))
    inputs.file(rootProject.file("cad_core/Cargo.toml"))
    inputs.file(rootProject.file("cad_core/uniffi.toml"))
    outputs.file(file("src/main/jniLibs/arm64-v8a/libcad_core.so"))
}

// Guard packaging so APK builds always ensure the native .so is present.
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach {
    dependsOn(buildRustCore)
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // UniFFI Kotlin runtime dependency (must be @aar on Android)
    implementation("net.java.dev.jna:jna:5.15.0@aar")

    testImplementation("junit:junit:4.13.2")
}
