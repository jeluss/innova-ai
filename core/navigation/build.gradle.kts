plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.innova.android.compose)
    alias(libs.plugins.kotlin.serialization)
}
dependencies {
    api(project(":core:common"))
    api(project(":core:design"))
    implementation(project(":core:location"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // In-app navigation map: MapLibre Native (BSD-2-Clause) rendering TomTom Orbis vector tiles.
    api(libs.maplibre.android)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
}
