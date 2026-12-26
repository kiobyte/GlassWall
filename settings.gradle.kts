pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepository {
                maven("https://api.xposed.info/")
            }
            filter {
                includeGroup("de.robv.android.xposed")
            }
        }
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        maven("https://raw.githubusercontent.com/HighCapable/maven-repository/main/repository/releases")
        mavenCentral()
    }
}

rootProject.name = "GlassWall"
include(":app")
