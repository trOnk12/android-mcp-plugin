package dev.androidmcp

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TestRunner(
    private val adb: AdbBridge,
    private val anthropic: AnthropicClient,
    private val outputDir: File,
    private val maxIterations: Int = 30,
    private val appPackage: String = "",
    private val logger: (String) -> Unit = ::println
) {
    private val mapper = jacksonObjectMapper()
    private val screenshotDir = File(outputDir, "screenshots").also { it.mkdirs() }
    private var screenshotCounter = 0

    fun run(scenario: String): TestResult {
        logger("🤖 AI Test: $scenario")
        logger("─".repeat(60))

        // Reset app to clean state before every scenario
        if (appPackage.isNotBlank()) {
            logger("🔄 Resetting app: $appPackage")
            adb.forceStop(appPackage)
            Thread.sleep(500)
            adb.launchApp(appPackage)
            Thread.sleep(2000)
        }

        val systemPrompt = """You are an AI QA engineer controlling an Android device via ADB.
Your task: $scenario

Rules:
- Always start by taking a screenshot to see the current state.
- Use find_and_tap to tap elements by their visible text — never use pixel coordinates unless necessary.
- After tapping a text field, use type_text to type into it. Fields start empty after app launch.
- To submit a form: tap the submit button. If the keyboard is visible, press_back first to close it, then tap the button.
- If login shows an error (e.g. "Invalid email or password"), use restart_app to get a clean state, then retry all steps from scratch.
- DO NOT try to retype individual fields after an error — always restart_app for a fresh start.
- When done (pass or fail), call report_result with your verdict and a clear reason.
- Be decisive — execute the test autonomously without asking for confirmation."""

        val messages = mutableListOf<Map<String, Any>>(
            mapOf("role" to "user", "content" to listOf(
                mapOf("type" to "text", "text" to systemPrompt)
            ))
        )

        var verdict: TestVerdict? = null
        var lastError: String? = null

        repeat(maxIterations) { iteration ->
            if (verdict != null) return@repeat

            logger("\n[Step ${iteration + 1}]")

            val response = try {
                anthropic.sendMessage(messages)
            } catch (e: Exception) {
                lastError = e.message
                logger("❌ API error: ${e.message}")
                return@repeat
            }

            val assistantContent = mutableListOf<Map<String, Any>>()
            val toolResults = mutableListOf<Map<String, Any>>()

            for (block in response.content) {
                when (block) {
                    is ContentBlock.Text -> {
                        if (block.text.isNotBlank()) {
                            logger("Claude: ${block.text.take(300)}")
                            assistantContent += mapOf("type" to "text", "text" to block.text)
                        }
                    }
                    is ContentBlock.ToolUse -> {
                        val inputSummary = block.inputNode.toString().take(120)
                        logger("→ ${block.name}($inputSummary)")

                        assistantContent += mapOf(
                            "type" to "tool_use",
                            "id" to block.id,
                            "name" to block.name,
                            "input" to mapper.convertValue(block.inputNode, Map::class.java)
                        )

                        val toolResult = executeTool(block)

                        if (block.name == "report_result") {
                            verdict = TestVerdict(
                                passed = block.getString("verdict") == "PASS",
                                reason = block.getString("reason") ?: ""
                            )
                            logger(if (verdict!!.passed) "✅ PASS: ${verdict!!.reason}" else "❌ FAIL: ${verdict!!.reason}")
                        }

                        toolResults += mapOf(
                            "type" to "tool_result",
                            "tool_use_id" to block.id,
                            "content" to toolResult.content
                        )
                    }
                }
            }

            if (assistantContent.isNotEmpty()) {
                messages += mapOf("role" to "assistant", "content" to assistantContent)
            }
            if (toolResults.isNotEmpty()) {
                messages += mapOf("role" to "user", "content" to toolResults)
            }

            if (response.stopReason == "end_turn" && verdict == null) {
                verdict = TestVerdict(passed = false, reason = "Test ended without a verdict")
            }
        }

        val finalVerdict = verdict ?: TestVerdict(
            passed = false,
            reason = lastError ?: "Max iterations ($maxIterations) reached without a verdict"
        )

        return TestResult(
            scenario = scenario,
            verdict = finalVerdict,
            steps = messages.size,
            screenshotPaths = screenshotDir.listFiles()
                ?.sortedBy { it.name }
                ?.map { it.absolutePath } ?: emptyList()
        )
    }

    private fun executeTool(block: ContentBlock.ToolUse): ToolResult = when (block.name) {
        "take_screenshot" -> {
            screenshotCounter++
            val path = File(screenshotDir, "step_${screenshotCounter.toString().padStart(3, '0')}.png").absolutePath
            val result = adb.screenshot(path)
            if (result.isSuccess && File(path).exists()) {
                val base64 = java.util.Base64.getEncoder().encodeToString(File(path).readBytes())
                ToolResult(listOf(
                    mapOf("type" to "image", "source" to mapOf(
                        "type" to "base64", "media_type" to "image/png", "data" to base64
                    )),
                    mapOf("type" to "text", "text" to "Screenshot captured.")
                ))
            } else {
                ToolResult(text("Screenshot failed: ${result.stderr}"))
            }
        }

        "tap_screen" -> {
            val x = block.getInt("x") ?: 0
            val y = block.getInt("y") ?: 0
            adb.tap(x, y); Thread.sleep(500)
            ToolResult(text("Tapped ($x, $y)"))
        }

        "find_and_tap" -> run {
            val query = block.getString("query") ?: ""
            val uiFile = File(outputDir, "ui_temp.xml")
            val dump = adb.dumpUiHierarchy(uiFile.absolutePath)
            if (!dump.isSuccess || !uiFile.exists()) return@run ToolResult(text("UI dump failed: ${dump.stderr}"))
            val element = findElement(uiFile, query)
            if (element == null) {
                ToolResult(text("Element not found: '$query'"))
            } else {
                adb.tap(element.centerX, element.centerY); Thread.sleep(500)
                ToolResult(text("Tapped '$query' at (${element.centerX}, ${element.centerY})"))
            }
        }

        "type_text" -> {
            val t = block.getString("text") ?: ""
            adb.typeText(t)
            ToolResult(text("Typed: '$t'"))
        }

        "swipe" -> {
            val x1 = block.getInt("x1") ?: 0; val y1 = block.getInt("y1") ?: 0
            val x2 = block.getInt("x2") ?: 0; val y2 = block.getInt("y2") ?: 0
            val dur = block.getInt("duration_ms") ?: 300
            adb.swipe(x1, y1, x2, y2, dur); Thread.sleep(300)
            ToolResult(text("Swiped ($x1,$y1)→($x2,$y2)"))
        }

        "press_back"  -> { adb.back();  Thread.sleep(300); ToolResult(text("Back pressed")) }
        "press_home"  -> { adb.home();  Thread.sleep(300); ToolResult(text("Home pressed")) }
        "press_enter" -> { adb.enter(); Thread.sleep(300); ToolResult(text("Enter pressed")) }
        "scroll_down" -> { adb.scrollDown(); Thread.sleep(400); ToolResult(text("Scrolled down")) }
        "scroll_up"   -> { adb.scrollUp();   Thread.sleep(400); ToolResult(text("Scrolled up")) }

        "restart_app" -> {
            if (appPackage.isNotBlank()) {
                adb.forceStop(appPackage)
                Thread.sleep(500)
                adb.launchApp(appPackage)
                Thread.sleep(2000)
                ToolResult(text("App restarted: $appPackage"))
            } else {
                ToolResult(text("No appPackage configured — cannot restart"))
            }
        }

        "launch_app" -> {
            val pkg = block.getString("package_name") ?: ""
            adb.launchApp(pkg); Thread.sleep(2000)
            ToolResult(text("Launched: $pkg"))
        }

        "get_ui_hierarchy" -> run {
            val uiFile = File(outputDir, "ui_hierarchy.xml")
            val dump = adb.dumpUiHierarchy(uiFile.absolutePath)
            if (!dump.isSuccess || !uiFile.exists()) return@run ToolResult(text("UI dump failed"))
            val elements = parseUiHierarchy(uiFile)
            val summary = elements.take(60).joinToString("\n") { el ->
                buildString {
                    if (el.text.isNotBlank()) append("text='${el.text}' ")
                    if (el.resourceId.isNotBlank()) append("id='${el.resourceId}' ")
                    if (el.contentDesc.isNotBlank()) append("desc='${el.contentDesc}' ")
                    append("clickable=${el.clickable} center=(${el.centerX},${el.centerY})")
                }
            }
            ToolResult(text(summary.ifBlank { "No elements found" }))
        }

        "get_current_activity" -> ToolResult(text(adb.getCurrentActivity().output.trim()))

        "get_installed_packages" -> ToolResult(text(adb.getInstalledPackages().stdout.take(2000)))

        "assert_text_visible" -> {
            val textToFind = block.getString("text") ?: ""
            val uiFile = File(outputDir, "ui_assert.xml")
            adb.dumpUiHierarchy(uiFile.absolutePath)
            val content = uiFile.takeIf { it.exists() }?.readText() ?: ""
            val found = content.contains(textToFind, ignoreCase = true)
            ToolResult(text(if (found) "PASS: '$textToFind' is visible" else "FAIL: '$textToFind' not found on screen"))
        }

        "report_result" -> ToolResult(text("Verdict recorded."))

        else -> ToolResult(text("Unknown tool: ${block.name}"))
    }

    private fun findElement(uiFile: File, query: String): UiElement? =
        parseUiHierarchy(uiFile).firstOrNull { el ->
            el.text.contains(query, ignoreCase = true) ||
            el.resourceId.contains(query, ignoreCase = true) ||
            el.contentDesc.contains(query, ignoreCase = true)
        }

    private fun parseUiHierarchy(file: File): List<UiElement> {
        val elements = mutableListOf<UiElement>()
        return try {
            val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
            flattenNodes(doc.documentElement, elements)
            elements
        } catch (_: Exception) { elements }
    }

    private fun flattenNodes(node: org.w3c.dom.Node, results: MutableList<UiElement>) {
        if (node.nodeType == org.w3c.dom.Node.ELEMENT_NODE) {
            val attrs = node.attributes
            val text = attrs?.getNamedItem("text")?.nodeValue ?: ""
            val resourceId = attrs?.getNamedItem("resource-id")?.nodeValue ?: ""
            val contentDesc = attrs?.getNamedItem("content-desc")?.nodeValue ?: ""
            val clickable = attrs?.getNamedItem("clickable")?.nodeValue == "true"
            val bounds = parseBounds(attrs?.getNamedItem("bounds")?.nodeValue ?: "")
            if (text.isNotBlank() || resourceId.isNotBlank() || contentDesc.isNotBlank()) {
                results += UiElement(text, resourceId, contentDesc, clickable, bounds)
            }
            val children = node.childNodes
            for (i in 0 until children.length) flattenNodes(children.item(i), results)
        }
    }

    private fun parseBounds(s: String): Bounds {
        val nums = Regex("\\d+").findAll(s).map { it.value.toInt() }.toList()
        return if (nums.size >= 4) Bounds(nums[0], nums[1], nums[2], nums[3]) else Bounds(0, 0, 0, 0)
    }

    private fun text(t: String) = listOf(mapOf("type" to "text", "text" to t))
}

data class UiElement(val text: String, val resourceId: String, val contentDesc: String, val clickable: Boolean, val bounds: Bounds) {
    val centerX get() = (bounds.x1 + bounds.x2) / 2
    val centerY get() = (bounds.y1 + bounds.y2) / 2
}

data class Bounds(val x1: Int, val y1: Int, val x2: Int, val y2: Int)
data class ToolResult(val content: List<Map<String, Any>>)
data class TestVerdict(val passed: Boolean, val reason: String)
data class TestResult(val scenario: String, val verdict: TestVerdict, val steps: Int, val screenshotPaths: List<String>)
