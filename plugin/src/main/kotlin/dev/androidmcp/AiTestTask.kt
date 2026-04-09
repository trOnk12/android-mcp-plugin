package dev.androidmcp

import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.options.Option
import java.io.File

abstract class AiTestTask : DefaultTask() {

    @get:Input
    abstract val anthropicApiKey: Property<String>

    @get:Input
    abstract val model: Property<String>

    @get:Input
    abstract val maxIterations: Property<Int>

    @get:Input
    abstract val adbPath: Property<String>

    @get:Input
    abstract val outputDir: Property<String>

    @get:Input
    @get:Optional
    abstract val deviceSerial: Property<String>

    @set:Option(option = "scenario", description = "Natural language test scenario to execute")
    @get:Input
    @get:Optional
    var scenario: String = ""

    @set:Option(option = "scenarios-file", description = "Path to a file containing one scenario per line")
    @get:Input
    @get:Optional
    var scenariosFile: String = ""

    @set:Option(option = "package", description = "Android package name to launch before testing")
    @get:Input
    @get:Optional
    var appPackage: String = ""

    @TaskAction
    fun run() {
        val apiKey = anthropicApiKey.get()
        if (apiKey.isBlank()) {
            throw GradleException(
                "android-mcp: ANTHROPIC_API_KEY is not set.\n" +
                "Set it in your environment or in build.gradle.kts:\n" +
                "  androidMcp { anthropicApiKey = System.getenv(\"ANTHROPIC_API_KEY\") }"
            )
        }

        val scenarios = collectScenarios()
        if (scenarios.isEmpty()) {
            throw GradleException(
                "android-mcp: No test scenario provided.\n" +
                "Usage: ./gradlew aiTest --scenario \"User can login successfully\""
            )
        }

        val outDir = File(project.rootDir, outputDir.get()).also { it.mkdirs() }
        val adb = AdbBridge(adbPath = adbPath.get(), deviceSerial = deviceSerial.getOrElse(""))
        val anthropic = AnthropicClient(apiKey = apiKey, model = model.get())
        val runner = TestRunner(
            adb = adb,
            anthropic = anthropic,
            outputDir = outDir,
            maxIterations = maxIterations.get(),
            logger = { logger.lifecycle(it) }
        )
        val reporter = ReportGenerator(outDir)

        // Check ADB connectivity
        val devices = adb.getDevices()
        if (devices.isEmpty()) {
            throw GradleException(
                "android-mcp: No Android device found.\n" +
                "Connect a device via USB or start an emulator, then retry."
            )
        }
        logger.lifecycle("📱 Device(s) found: ${devices.joinToString()}")

        // Optional: launch app before tests
        if (appPackage.isNotBlank()) {
            logger.lifecycle("🚀 Launching $appPackage...")
            adb.launchApp(appPackage)
            Thread.sleep(2000)
        }

        // Run all scenarios
        val results = mutableListOf<TestResult>()
        for ((index, s) in scenarios.withIndex()) {
            logger.lifecycle("\n[${ index + 1}/${scenarios.size}] Running: $s")
            val result = runner.run(s)
            results += result
        }

        // Generate reports
        val htmlReport = reporter.generateHtml(results)
        val xmlReport = reporter.generateJunitXml(results)
        logger.lifecycle("\n📊 HTML report: ${htmlReport.absolutePath}")
        logger.lifecycle("📋 JUnit XML: ${xmlReport.absolutePath}")

        // Summary
        val passed = results.count { it.verdict.passed }
        val failed = results.count { !it.verdict.passed }
        logger.lifecycle("\n" + "═".repeat(60))
        logger.lifecycle("Results: $passed passed, $failed failed out of ${results.size} scenarios")
        logger.lifecycle("═".repeat(60))

        if (failed > 0) {
            val failures = results.filter { !it.verdict.passed }
                .joinToString("\n") { "  ❌ ${it.scenario}\n     ${it.verdict.reason}" }
            throw GradleException("android-mcp: $failed test(s) failed:\n$failures")
        }

        logger.lifecycle("✅ All tests passed!")
    }

    private fun collectScenarios(): List<String> {
        val result = mutableListOf<String>()
        if (scenario.isNotBlank()) result += scenario
        if (scenariosFile.isNotBlank()) {
            val file = File(scenariosFile).let { if (it.isAbsolute) it else File(project.rootDir, scenariosFile) }
            if (!file.exists()) throw GradleException("Scenarios file not found: ${file.absolutePath}")
            result += file.readLines().map { it.trim() }.filter { it.isNotBlank() && !it.startsWith("#") }
        }
        return result
    }
}
