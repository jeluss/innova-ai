plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.android.compose)
    alias(libs.plugins.innova.hilt)
}
dependencies {
    implementation(project(":core:common"))
    api(project(":core:design"))
    implementation(project(":ui:car"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.ui)
    implementation(libs.youtube.player)
    implementation(libs.androidx.documentfile)
    // In-app navigation map: MapLibre Native (BSD-2-Clause) rendering TomTom Orbis vector tiles.
    implementation(libs.maplibre.android)
    implementation(libs.okhttp)
    implementation(project(":core:location"))

    testImplementation(libs.compose.ui.test.manifest)
}
