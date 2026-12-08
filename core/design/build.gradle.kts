plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.android.compose)
}
dependencies {
    api(project(":core:model"))
    api(libs.compose.material3)
    api("androidx.compose.material:material-icons-extended")
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.androidx.core.ktx)
}
