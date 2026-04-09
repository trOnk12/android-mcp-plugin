plugins {
    id("dev.androidmcp")
}

androidMcp {
    anthropicApiKey = System.getenv("ANTHROPIC_API_KEY") ?: ""
    outputDir = "build/ai-test-results"
}
