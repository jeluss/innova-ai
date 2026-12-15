plugins {
    alias(libs.plugins.innova.android.application)
    alias(libs.plugins.innova.android.compose)
    alias(libs.plugins.innova.hilt)
}

android {
    namespace = "com.innova.drive"
    defaultConfig {
        applicationId = "com.innova.drive"
        versionCode = (System.getenv("INNOVA_VERSION_CODE") ?: "1").toInt()
        versionName = "1.0.0-alpha" + (System.getenv("INNOVA_VERSION_SUFFIX") ?: "")
        resourceConfigurations += listOf("tr", "en")
        // Spotify auth redirect: innovadrive://spotify-callback (must be registered in Spotify Developer Dashboard)
        manifestPlaceholders["redirectSchemeName"] = "innovadrive"
        manifestPlaceholders["redirectHostName"] = "spotify-callback"
        manifestPlaceholders["redirectPathPattern"] = ".*"
    }
    signingConfigs {
        // Release signing is the user's: provide keystore via env/CI secrets. Never committed.
        create("release") {
            val ks = System.getenv("INNOVA_KEYSTORE_FILE")
            if (ks != null && file(ks).exists()) {
                storeFile = file(ks)
                storePassword = System.getenv("INNOVA_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("INNOVA_KEY_ALIAS")
                keyPassword = System.getenv("INNOVA_KEY_PASSWORD")
            }
        }
        // Stable debug key committed in repo so CI debug APKs update in place over each other.
        getByName("debug") {
            storeFile = rootProject.file("config/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ""
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // User's own key if provided; otherwise the repo debug key so the APK still installs and
            // updates over debug builds. Replace with your own key before distributing.
            val rel = signingConfigs.getByName("release")
            signingConfig = if (rel.storeFile != null) rel else signingConfigs.getByName("debug")
        }
    }
    buildFeatures { buildConfig = true }
}

dependencies {
    implementation(project(":core:common"))
    implementation(project(":core:design"))
    implementation(project(":core:network"))
    implementation(project(":core:settings"))
    implementation(project(":core:location"))
    implementation(project(":core:navigation"))
    implementation(project(":core:safety"))
    implementation(project(":data:radio"))
    implementation(project(":data:fuel"))
    implementation(project(":data:weather"))
    implementation(project(":data:traffic"))
    implementation(project(":data:places"))
    implementation(project(":data:trip"))
    implementation(project(":data:tv"))
    implementation(project(":data:youtube"))
    implementation(project(":data:spotify"))
    implementation(files("../data/spotify/libs/spotify-app-remote-release-0.8.0.aar"))
    implementation(libs.gson)
    implementation(project(":data:localmedia"))
    implementation(project(":data:pharmacy"))
    implementation(project(":data:earthquake"))
    implementation(project(":data:speedlimit"))
    implementation(project(":data:toll"))
    implementation(project(":data:vehicle"))
    implementation(libs.androidx.work.runtime)
    implementation(project(":media"))
    implementation(project(":car"))
    implementation(project(":ui:car"))
    implementation(project(":ui:phone"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.media3.session)
}
