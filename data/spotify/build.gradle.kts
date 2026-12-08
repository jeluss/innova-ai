plugins {
    alias(libs.plugins.innova.android.library)
    alias(libs.plugins.innova.hilt)
}
dependencies {
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(project(":core:settings"))
    implementation(libs.spotify.auth)
    implementation(libs.gson)
    // Local AAR cannot be bundled into a library AAR: compileOnly here, packaged by :app.
    compileOnly(files("libs/spotify-app-remote-release-0.8.0.aar"))
    testImplementation(files("libs/spotify-app-remote-release-0.8.0.aar"))
}

android {
    defaultConfig {
        // Required by the Spotify auth library manifest (also set in :app). Redirect: innovadrive://spotify-callback
        manifestPlaceholders["redirectSchemeName"] = "innovadrive"
        manifestPlaceholders["redirectHostName"] = "spotify-callback"
        manifestPlaceholders["redirectPathPattern"] = ".*"
    }
}
