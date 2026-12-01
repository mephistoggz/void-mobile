// Google's public mirror of Maven Central comes first: Maven Central itself rate-limits shared
// build machines and then answers 404 for a day. On a normal computer either one works.
val centralMirror = "https://maven-central.storage-download.googleapis.com/maven2/"

pluginManagement {
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven(centralMirror)
        mavenCentral()
        maven("https://jitpack.io")
    }
}
rootProject.name = "Nocturne"
include(":app")
