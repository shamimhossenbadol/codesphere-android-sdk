import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.google.services) apply false
    alias(libs.plugins.maven.publish) apply false
}

val sdkVersion: String = providers.gradleProperty("VERSION_NAME").get()
val sdkGroup: String = providers.gradleProperty("GROUP").get()

subprojects {
    group = sdkGroup
    version = sdkVersion

    pluginManager.withPlugin("com.android.library") {
        tasks.matching { it.name == "internalDumpKotlinAbi" }.configureEach {
            val release = project.tasks.named<KotlinCompile>("compileReleaseKotlin")
            dependsOn(release)
            val info = javaClass.classLoader
                .loadClass("org.jetbrains.kotlin.gradle.tasks.abi.KotlinAbiDumpTaskImpl\$JvmTargetInfo")
                .getConstructor(String::class.java, FileCollection::class.java)
                .newInstance("", project.files(release.flatMap { it.destinationDirectory }))
            @Suppress("UNCHECKED_CAST")
            val jvm = javaClass.getMethod("getJvm").invoke(this) as ListProperty<Any>
            jvm.set(listOf(info))
        }
    }
}
