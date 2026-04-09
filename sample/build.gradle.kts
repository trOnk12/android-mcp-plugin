// Sample project — demonstrates android-mcp Gradle plugin
// Uses the local plugin via composite build (see settings.gradle.kts)
//
// Usage:
//   ./gradlew :sample:app:aiTest --scenario "User can see home screen"
//   ./gradlew :sample:app:aiTest --scenarios-file ai-tests/smoke.txt

plugins {
    id("dev.androidmcp")
}

androidMcp {
    anthropicApiKey = System.getenv("ANTHROPIC_API_KEY") ?: ""
    model = "claude-opus-4-5"
    maxIterations = 30
    outputDir = "build/ai-test-results"
    // deviceSerial = "emulator-5554"  // optional: target specific device
}
