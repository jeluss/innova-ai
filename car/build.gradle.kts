plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.innova.android.compose)
}
dependencies {
    // Contracts only (Fuel/Places/Weather/Trip/Settings repositories, SafetyController) via :core:model.
    implementation(project(":core:common"))
    // Only so that this module's res/xml/automotive_app_desc.xml (media + template) overrides :media's.
    implementation(project(":media"))
    implementation(libs.androidx.core.ktx)
    api(libs.car.app)
    implementation(libs.car.app.projected)
    implementation(libs.androidx.lifecycle.service)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    // OnBackPressedDispatcherOwner for the surface view tree (content may use BackHandler).
    implementation(libs.androidx.activity.compose)
    testImplementation(libs.car.app.testing)
}
