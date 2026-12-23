import java.security.MessageDigest

plugins {
    id("com.android.application")
    kotlin("android")
    kotlin("plugin.compose")
}

android {
    namespace = "dev.helto"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.helto"
        minSdk = 26
        targetSdk = 35
        versionCode = 9
        versionName = "0.9.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { jvmToolchain(17) }

// Resolve the public weights at build time. The app has no network permission.
val personModel by configurations.creating { isCanBeConsumed = false }
abstract class BundleDetector : DefaultTask() {
    @get:InputFiles abstract val model: ConfigurableFileCollection
    @get:OutputDirectory abstract val destination: DirectoryProperty

    @TaskAction fun bundle() {
        val bytes = model.singleFile.readBytes()
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(digest == "2e04c53bfeac0ac2a30c057c7e2a777594ce39baaac35a92f74fb1e8c4fc4e0b")
        destination.file("efficientdet-lite0.tflite").get().asFile.writeBytes(bytes)
    }
}
androidComponents.onVariants { variant ->
    val bundle = tasks.register<BundleDetector>("bundle${variant.name.replaceFirstChar { it.uppercase() }}Detector") {
        model.from(personModel)
    }
    variant.sources.assets?.addGeneratedSourceDirectory(bundle, BundleDetector::destination)
}

dependencies {
    implementation(project(":core"))
    implementation("com.google.ai.edge.litert:litert:1.4.2")
    personModel("tensorflow.models:efficientdet_lite0_detection_metadata:1@tflite")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.compose.material3:material3")

    val cameraX = "1.4.2"
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-video:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")

    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.04.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
}
