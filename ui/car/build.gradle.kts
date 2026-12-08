plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.innova.android.compose)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    api(project(":core:design"))
    implementation(project(":core:settings"))
    implementation(project(":core:safety"))
    implementation(project(":core:location"))
    implementation(project(":media"))
    implementation(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.ui)
    implementation(libs.coil.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.palette)
    implementation(libs.youtube.player)
}
