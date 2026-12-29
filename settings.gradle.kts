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

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    // Mirror of Maven Central (repo.maven.apache.org is blocked with HTTP 403 in this build
    // environment); needed to resolve the dadb artifact that s1-key-lite does not depend on.
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
  }
}

rootProject.name = "Ola Key Manager"

include(":app")
