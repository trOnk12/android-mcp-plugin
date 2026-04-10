plugins {
    id("com.android.application") version "8.3.0"
    id("org.jetbrains.kotlin.android") version "1.9.23"
    id("dev.androidmcp")
}

android {
    namespace = "dev.androidmcp.sample"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.androidmcp.sample"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildFeatures {
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.0")
}

androidMcp {
    anthropicApiKey = System.getenv("ANTHROPIC_API_KEY") ?: ""
    adbPath = "${System.getenv("LOCALAPPDATA") ?: "C:/Users/Mateusz/AppData/Local"}/Android/Sdk/platform-tools/adb"
    outputDir = "build/ai-test-results"
    appPackage = "dev.androidmcp.sample"
    projectName = "android-mcp-sample"
}
