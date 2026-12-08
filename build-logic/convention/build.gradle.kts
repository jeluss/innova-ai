plugins { `kotlin-dsl` }

group = "com.innova.drive.buildlogic"


dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") { id = "innova.android.application"; implementationClass = "AndroidApplicationConventionPlugin" }
        register("androidLibrary") { id = "innova.android.library"; implementationClass = "AndroidLibraryConventionPlugin" }
        register("androidCompose") { id = "innova.android.compose"; implementationClass = "AndroidComposeConventionPlugin" }
        register("hilt") { id = "innova.hilt"; implementationClass = "HiltConventionPlugin" }
        register("jvmLibrary") { id = "innova.jvm.library"; implementationClass = "JvmLibraryConventionPlugin" }
    }
}
