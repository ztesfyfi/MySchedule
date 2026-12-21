pluginManagement {
    repositories {
        google()
        // Google-hosted Maven Central mirror reduces transient 429 failures from repo.maven.apache.org.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Keep a second upstream for artifacts such as OkHttp when Maven Central is rate-limited.
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2") }
        mavenCentral()
    }
}
rootProject.name = "MySchedule"
include(":app")
