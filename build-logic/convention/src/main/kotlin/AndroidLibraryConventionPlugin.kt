import com.android.build.gradle.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        pluginManager.apply("com.android.library")
        pluginManager.apply("org.jetbrains.kotlin.android")
        extensions.configure<LibraryExtension> {
            configureKotlinAndroid(this)
            defaultConfig.consumerProguardFiles("consumer-rules.pro")
            // Module namespace derived from path, e.g. :data:fuel -> com.innova.drive.data.fuel
            if (namespace == null) {
                namespace = "com.innova.drive" + path.replace(':', '.').replace('-', '_')
            }
        }
        dependencies.add("implementation", libs.lib("kotlinx-coroutines-android"))
        addCommonTestDeps()
    }
}
