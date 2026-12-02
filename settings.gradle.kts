pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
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

rootProject.name = "KryonLauncher"
include(":app")
include(":core:model")
include(":core:performance")
include(":core:auth")
include(":core:skins")
include(":core:modplatform")
include(":core:instances")
include(":core:installer")
include(":core:runtime")
