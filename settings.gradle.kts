pluginManagement {
    includeBuild("build-logic")
    repositories {
        google()
        // Google-hosted mirror of Maven Central (avoids 429 rate limits); Central stays as fallback.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Google-hosted mirror of Maven Central (avoids 429 rate limits); Central stays as fallback.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

rootProject.name = "INNOVA-Drive"

include(":app")
include(":core:model", ":core:common", ":core:design", ":core:network", ":core:settings", ":core:location", ":core:safety", ":core:navigation")
include(":data:radio", ":data:fuel", ":data:weather", ":data:traffic", ":data:places", ":data:trip")
include(":data:tv", ":data:youtube", ":data:spotify", ":data:localmedia")
include(":media")
include(":car")
include(":ui:car", ":ui:phone")
include(":data:pharmacy", ":data:earthquake", ":data:speedlimit", ":data:toll", ":data:vehicle")
