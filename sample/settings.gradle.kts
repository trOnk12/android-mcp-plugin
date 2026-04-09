pluginManagement {
    // Use the local plugin build for development
    includeBuild("..")
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

rootProject.name = "android-mcp-sample"
include(":app")
