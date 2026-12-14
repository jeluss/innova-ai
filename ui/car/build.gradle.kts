plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.innova.android.compose)
}
dependencies {
    api(project(":core:design"))
    implementation(project(":core:common"))
    // Shared guidance session UI pieces + MapLibre/TomTom map (same map as the phone).
    implementation(project(":core:navigation"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    // No compile dependency on :media — the car UI talks to InnovaMediaService only through a
    // Media3 MediaController (SessionToken by component name), see CarMediaConnection.
    implementation(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.ui)
    implementation(libs.coil.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.youtube.player)

    testImplementation(libs.compose.ui.test.manifest)
}
