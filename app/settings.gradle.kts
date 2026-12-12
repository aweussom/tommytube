pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "tommytube-app"
include(":core")    // YouTube, the parsers: plain Kotlin, no Android, tested on the PC
include(":android") // the app
