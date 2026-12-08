plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
}
dependencies {
    // Only contracts (RadioRepository, LocalMediaRepository, SettingsRepository) from :core:model via :core:common;
    // implementations are bound by their data modules in the app graph.
    implementation(project(":core:common"))
    implementation(project(":core:network")) // app-wide OkHttpClient
    implementation(libs.androidx.core.ktx)
    api(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
}
