// Sample project showing android-mcp Gradle plugin usage
// This demonstrates the plugin API without requiring a real Android project

plugins {
    id("dev.androidmcp")
}

androidMcp {
    anthropicApiKey = System.getenv("ANTHROPIC_API_KEY") ?: ""
    model = "claude-opus-4-5"
    maxIterations = 30
    outputDir = "build/ai-test-results"
}
