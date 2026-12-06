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
        versionCode = 6
        versionName = "0.4.0-stage2b"
        buildConfigField("String", "TOMTOM_API_KEY", "\"$tomtomKey\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Signed with the debug key so the CI build installs; use a real keystore for distribution.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    packaging {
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
