plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
}
dependencies {
    api(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.play.services.location)
    implementation(libs.kotlinx.coroutines.play.services)
}
