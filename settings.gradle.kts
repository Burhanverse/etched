pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://maven.mozilla.org/maven2/") {
            content {
                includeGroupByRegex("org\\.mozilla\\..*")
            }
        }
    }
}

rootProject.name = "etched"

include(":engine-api")
include(":engine-gecko")
include(":browser")
include(":sync-online")
include(":core-ui")
include(":app")
if (file("harness").exists()) {
    include(":harness")
}
