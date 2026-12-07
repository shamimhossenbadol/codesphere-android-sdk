plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.google.services) apply false
}

// JitPack passes the tag as VERSION; local builds use VERSION_NAME from gradle.properties.
val sdkVersion: String = System.getenv("VERSION")?.takeIf { it.isNotBlank() }
    ?: providers.gradleProperty("VERSION_NAME").get()

subprojects {
    group = "com.github.shamimhossenbadol.codesphere-android-sdk"
    version = sdkVersion
}
