import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

if (file("google-services.json").exists()) apply(plugin = "com.google.gms.google-services")

val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.codesphere.sample"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "com.codesphere.sample"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "CODESPHERE_KEY", "\"${local.getProperty("codesphere.apiKey", "")}\"")
        buildConfigField(
            "String",
            "CODESPHERE_BASE_URL",
            "\"${local.getProperty("codesphere.baseUrl", "http://10.0.2.2:3000/api/v1/")}\"",
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":ui"))
    implementation(project(":push"))
    implementation(platform(libs.sample.compose.bom))
    implementation(libs.androidx.compose.material3)
    implementation(libs.sample.activity.compose)
    implementation(libs.sample.lifecycle.runtime.compose)
    implementation(libs.sample.firebase.messaging)
}
