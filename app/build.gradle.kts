plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// TomTom key for live traffic. Set the repository secret TOMTOM_API_KEY on GitHub
// (Settings > Secrets and variables > Actions). It can also be typed into the app's Settings.
val tomtomKey: String = System.getenv("TOMTOM_API_KEY") ?: (project.findProperty("TOMTOM_API_KEY") as String? ?: "")

android {
    namespace = "com.rosestudios.derech"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.rosestudios.derech"
        minSdk = 26
        targetSdk = 37
        // Every GitHub build gets a higher number, so the app can tell when a newer build is out
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()?.plus(100) ?: 7
        versionName = "0.5.0"
        buildConfigField("String", "TOMTOM_API_KEY", "\"$tomtomKey\"")
        // Phones only (no x86 emulators): the offline-routing library is huge for each chip type
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // One fixed signing key (from the DERECH_KEYSTORE file, set up by the build workflow) so every
    // new APK installs over the old one. Without it, builds fall back to the throwaway debug key.
    val keyPassword = System.getenv("DERECH_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
    val keystore = System.getenv("DERECH_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() && keyPassword != null }
    signingConfigs {
        if (keystore != null) create("derech") {
            storeFile = keystore
            storePassword = keyPassword
            keyAlias = "derech"
            this.keyPassword = keyPassword
        }
    }

    buildTypes {
        debug {
            if (keystore != null) signingConfig = signingConfigs.getByName("derech")
        }
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keystore != null) signingConfigs.getByName("derech") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
        // Compress the native libraries inside the APK: a much smaller download for updates
        jniLibs {
            useLegacyPackaging = true
            // The 130 MB offline-routing engine is NOT in the APK: a tiny placeholder of the same name
            // is (app/src/main/jniLibs), and the real engine is downloaded when you turn on offline directions.
            pickFirsts += "**/libvalhalla-wrapper.so"
        }
        resources { excludes += setOf("META-INF/LICENSE*", "META-INF/NOTICE*", "META-INF/*.kotlin_module") }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_21)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.material.icons.extended)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.maplibre.android)
    implementation(libs.valhalla.mobile)
    implementation(libs.valhalla.models)
    implementation(libs.valhalla.models.config)
    implementation(libs.osrm.openapi)
}
