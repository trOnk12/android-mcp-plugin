package dev.androidmcp

import org.gradle.api.Project
import org.gradle.api.provider.Property
import javax.inject.Inject

abstract class AndroidMcpExtension @Inject constructor(project: Project) {
    val anthropicApiKey: Property<String> = project.objects.property(String::class.java)
        .convention(project.providers.environmentVariable("ANTHROPIC_API_KEY").orElse(""))

    val model: Property<String> = project.objects.property(String::class.java)
        .convention("claude-opus-4-5")

    val maxIterations: Property<Int> = project.objects.property(Int::class.java)
        .convention(30)

    val adbPath: Property<String> = project.objects.property(String::class.java)
        .convention("adb")

    val outputDir: Property<String> = project.objects.property(String::class.java)
        .convention("build/ai-test-results")

    val deviceSerial: Property<String> = project.objects.property(String::class.java)
        .convention("")
}
