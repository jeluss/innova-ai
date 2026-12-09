plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.room)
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
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.room.testing)
    implementation(project(":core:location"))
    implementation(project(":data:fuel"))
}

room { schemaDirectory("$projectDir/schemas") }

