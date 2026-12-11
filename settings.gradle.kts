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
    }
}

rootProject.name = "etched"

include(":aerium-api-stub")
project(":aerium-api-stub").projectDir = file("harness/aerium-api-stub")
include(":api-ext")
include(":ui")
include(":harness")
