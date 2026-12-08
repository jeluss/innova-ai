plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.innova.android.compose)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(project(":core:design"))
    implementation(project(":core:settings"))
    implementation(project(":core:safety"))
    implementation(project(":core:location"))
    implementation(project(":ui:car"))
    implementation(project(":media"))
    api(libs.car.app)
    implementation(libs.car.app.projected)
    implementation(libs.androidx.lifecycle.service)
    testImplementation(libs.car.app.testing)
}
