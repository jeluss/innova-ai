plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
}
dependencies {
    api(project(":core:model"))
    api(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.process)
}
