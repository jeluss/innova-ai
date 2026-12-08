plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.kotlin.serialization)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(project(":core:network"))
    implementation(project(":core:settings"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.okhttp)
    testImplementation(libs.okhttp.mockwebserver)
    implementation(project(":core:location"))
}
