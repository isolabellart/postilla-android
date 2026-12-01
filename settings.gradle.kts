pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        // Keep the Magpie plugin marker on the Plugin Portal; Maven Central can rate-limit.
        exclusiveContent {
            forRepository { gradlePluginPortal() }
            filter { includeGroup("com.vitorpamplona.magpie") }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("com.vitorpamplona.magpie") version "0.2.3"
}

magpie {
    group("com.vitorpamplona.quartz")
    group("com.vitorpamplona.crypto")
    group("com.vitorpamplona.negentropy")
    group("com.vitorpamplona.schnorr256k1")
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        ivy {
            name = "FoxletGitHubRelease"
            url = uri("https://github.com/yinvoke/foxlet-translate/releases/download")
            patternLayout { artifact("v[revision]/foxlet-v[revision].[ext]") }
            metadataSources { artifact() }
            content { includeModule("io.github.yinvoke", "foxlet-translate") }
        }
        maven { url = uri("https://mvn.breez.technology/releases") }
    }
}

rootProject.name = "dark-wisp-android"
include(":app")
