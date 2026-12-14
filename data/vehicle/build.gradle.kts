plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.kotlin.serialization)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.kotlinx.serialization.json)
}
