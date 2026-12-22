import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.ireinamaid150700.skiptale"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.ireinamaid150700.skiptale"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0-spike"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests { isIncludeAndroidResources = true } }

    val keystorePath = signingValue("SKIPTALE_KEYSTORE", "skiptale.keystore")
    if (keystorePath != null) {
        signingConfigs.create("release") {
            storeFile = file(keystorePath)
            storePassword = signingValue("SKIPTALE_KEYSTORE_PASSWORD", "skiptale.keystore.password")
            keyAlias = signingValue("SKIPTALE_KEY_ALIAS", "skiptale.key.alias")
            keyPassword = signingValue("SKIPTALE_KEY_PASSWORD", "skiptale.key.password")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// Ký release chỉ khi có keystore: đọc biến môi trường, nếu thiếu thì đọc gradle property cùng tên viết thường, `_` đổi thành `.`.
fun signingValue(env: String, prop: String): String? =
    System.getenv(env) ?: providers.gradleProperty(prop).orNull

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.opencv.android)
    implementation(libs.mlkit.text.recognition)

    testImplementation(libs.junit)
    testImplementation(libs.truth)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
}
