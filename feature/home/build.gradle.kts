plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.liquid.launcher.feature.home"
    compileSdk = libs.versions.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
    }
    buildFeatures {
        compose = true
    }
    // 0.20.0 (D238): the picture tests draw real screens on the JVM. `./gradlew :feature:home:testDebugUnitTest
    // -Ppictures=record` saves new pictures in src/test/pictures; without it a test compares with the saved ones.
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all {
            val record = providers.gradleProperty("pictures").orNull == "record"
            it.systemProperty("roborazzi.test.record", record)
            it.systemProperty("roborazzi.test.verify", !record)
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            it.maxHeapSize = "2g"
            it.inputs.dir("src/test/pictures").withPropertyName("pictures").optional()
        }
    }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:settings"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:redirect"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    // 0.15.3 (D196): the board camera (several photos in a row, each saved at once in the class's folder).
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    // 0.16.0 (D207): video wallpapers: the player, and re-encoding at import (resolution, frame rate, blur).
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.transformer)
    implementation(libs.androidx.media3.effect)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
