plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
    alias(libs.plugins.room)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    testImplementation(libs.room.testing)
}

room { schemaDirectory("$projectDir/schemas") }
