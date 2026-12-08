plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
}
