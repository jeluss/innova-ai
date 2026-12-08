plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.kotlin.serialization)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    api(libs.okhttp)
    api(libs.retrofit)
    api(libs.retrofit.kotlinx.serialization)
    api(libs.kotlinx.serialization.json)
    implementation(libs.okhttp.logging)
    testImplementation(libs.okhttp.mockwebserver)
}
android { buildFeatures { buildConfig = true } }
