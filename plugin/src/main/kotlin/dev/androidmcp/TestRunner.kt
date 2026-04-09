package dev.androidmcp

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class TestRunner(
    private val adb: AdbBridge,
    private val anthropic: AnthropicClient,
    private val outputDir: File,
    private val maxIterations: Int = 30,
    private val logger: (String) -> Unit = ::println
) {
    private val screenshotDir = File(outputDir, "screenshots").also { it.mkdirs() }
    private var screenshotCounter = 0

    fun run(scenario: String): TestResult {
        logger("🤖 AI Test: $scenario")
        logger("─".repeat(60))

        val systemPrompt = """You are an AI QA engineer controlling an Android device via ADB.
Your task: $scenario

Available tools let you interact with the device: take screenshots, tap elements, type text, swipe, etc.
Always start by taking a screenshot to see the current state.
Use find_and_tap to tap elements by their text — more reliable than tapping coordinates.
When done (success or failure), call report_result with PASS or FAIL and a clear reason.

Be decisive. Don't ask for confirmation. Execute the test autonomously."""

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

            // Build assistant message from response
            val assistantContent = mutableListOf<Map<String, Any>>()
            val toolResults = mutableListOf<Map<String, Any>>()

            for (block in response.content) {
                when (block) {
                    is ContentBlock.Text -> {
                        if (block.text.isNotBlank()) {
                            logger("Claude: ${block.text.take(200)}")
                            assistantContent += mapOf("type" to "text", "text" to block.text)
                        }
                    }
                    is ContentBlock.ToolUse -> {
                        logger("→ ${block.name}(${block.inputJson.take(100)})")
                        assistantContent += mapOf(
                            "type" to "tool_use",
                            "id" to block.id,
                            "name" to block.name,
                            "input" to mapOf<String, Any>() // placeholder, real input parsed inside executeTool
                        )
                        val toolResult = executeTool(block)

                        if (block.name == "report_result") {
                            val v = extractField(block.inputJson, "verdict")
                            val reason = extractField(block.inputJson, "reason") ?: ""
                            verdict = TestVerdict(
                                passed = v == "PASS",
                                reason = reason
                            )
                            logger(if (verdict!!.passed) "✅ PASS: $reason" else "❌ FAIL: $reason")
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
                // Claude stopped without reporting result — treat as FAIL
                verdict = TestVerdict(passed = false, reason = "Test ended without a verdict from Claude")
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
            screenshotPaths = screenshotDir.listFiles()?.map { it.absolutePath } ?: emptyList()
        )
    }

    private fun executeTool(block: ContentBlock.ToolUse): ToolResult {
        return when (block.name) {
            "take_screenshot" -> {
                screenshotCounter++
                val path = File(screenshotDir, "step_${screenshotCounter.toString().padStart(3, '0')}.png").absolutePath
                val result = adb.screenshot(path)
                if (result.isSuccess && File(path).exists()) {
                    val imageBytes = File(path).readBytes()
                    val base64 = java.util.Base64.getEncoder().encodeToString(imageBytes)
                    ToolResult(content = listOf(
                        mapOf("type" to "image", "source" to mapOf(
                            "type" to "base64",
                            "media_type" to "image/png",
                            "data" to base64
                        )),
                        mapOf("type" to "text", "text" to "Screenshot captured: step_$screenshotCounter.png")
                    ))
                } else {
                    ToolResult(content = listOf(mapOf("type" to "text", "text" to "Screenshot failed: ${result.stderr}")))
                }
            }

            "tap_screen" -> {
                val x = extractInt(block.inputJson, "x") ?: 0
                val y = extractInt(block.inputJson, "y") ?: 0
                val result = adb.tap(x, y)
                Thread.sleep(500)
                ToolResult(text("Tapped ($x, $y): ${if (result.isSuccess) "OK" else result.stderr}"))
            }

            "find_and_tap" -> {
                val query = extractField(block.inputJson, "query") ?: ""
                val uiFile = File(outputDir, "ui_hierarchy.xml")
                val dumpResult = adb.dumpUiHierarchy(uiFile.absolutePath)
                if (!dumpResult.isSuccess || !uiFile.exists()) {
                    return ToolResult(text("Could not dump UI hierarchy: ${dumpResult.stderr}"))
                }
                val element = findElement(uiFile, query)
                if (element == null) {
                    ToolResult(text("Element not found: '$query'"))
                } else {
                    adb.tap(element.centerX, element.centerY)
                    Thread.sleep(500)
                    ToolResult(text("Tapped '$query' at (${element.centerX}, ${element.centerY})"))
                }
            }

            "type_text" -> {
                val textToType = extractField(block.inputJson, "text") ?: ""
                val result = adb.typeText(textToType)
                ToolResult(text("Typed '$textToType': ${if (result.isSuccess) "OK" else result.stderr}"))
            }

            "swipe" -> {
                val x1 = extractInt(block.inputJson, "x1") ?: 0
                val y1 = extractInt(block.inputJson, "y1") ?: 0
                val x2 = extractInt(block.inputJson, "x2") ?: 0
                val y2 = extractInt(block.inputJson, "y2") ?: 0
                val dur = extractInt(block.inputJson, "duration_ms") ?: 300
                adb.swipe(x1, y1, x2, y2, dur)
                Thread.sleep(300)
                ToolResult(text("Swiped ($x1,$y1) → ($x2,$y2)"))
            }

            "press_back" -> { adb.back(); Thread.sleep(300); ToolResult(text("Back pressed")) }
            "press_home" -> { adb.home(); Thread.sleep(300); ToolResult(text("Home pressed")) }
            "press_enter" -> { adb.enter(); Thread.sleep(300); ToolResult(text("Enter pressed")) }
            "scroll_down" -> { adb.scrollDown(); Thread.sleep(400); ToolResult(text("Scrolled down")) }
            "scroll_up" -> { adb.scrollUp(); Thread.sleep(400); ToolResult(text("Scrolled up")) }

            "launch_app" -> {
                val pkg = extractField(block.inputJson, "package_name") ?: ""
                val result = adb.launchApp(pkg)
                Thread.sleep(2000)
                ToolResult(text("Launch $pkg: ${if (result.isSuccess) "OK" else result.stderr}"))
            }

            "get_ui_hierarchy" -> {
                val uiFile = File(outputDir, "ui_hierarchy.xml")
                val dumpResult = adb.dumpUiHierarchy(uiFile.absolutePath)
                if (!dumpResult.isSuccess || !uiFile.exists()) {
                    ToolResult(text("Failed to get UI hierarchy: ${dumpResult.stderr}"))
                } else {
                    val elements = parseUiHierarchy(uiFile)
                    val summary = elements.take(50).joinToString("\n") { el ->
                        buildString {
                            if (el.text.isNotBlank()) append("text='${el.text}' ")
                            if (el.resourceId.isNotBlank()) append("id='${el.resourceId}' ")
                            if (el.contentDesc.isNotBlank()) append("desc='${el.contentDesc}' ")
                            append("clickable=${el.clickable} bounds=(${el.centerX},${el.centerY})")
                        }
                    }
                    ToolResult(text(summary.ifBlank { "No elements found" }))
                }
            }

            "get_current_activity" -> {
                val result = adb.getCurrentActivity()
                ToolResult(text(result.output.trim()))
            }

            "get_installed_packages" -> {
                val result = adb.getInstalledPackages()
                ToolResult(text(result.stdout.take(2000)))
            }

            "assert_text_visible" -> {
                val textToFind = extractField(block.inputJson, "text") ?: ""
                val uiFile = File(outputDir, "ui_hierarchy_assert.xml")
                adb.dumpUiHierarchy(uiFile.absolutePath)
                val content = uiFile.takeIf { it.exists() }?.readText() ?: ""
                val found = content.contains(textToFind, ignoreCase = true)
                ToolResult(text(if (found) "PASS: '$textToFind' is visible" else "FAIL: '$textToFind' not found on screen"))
            }

            "report_result" -> {
                val verdict = extractField(block.inputJson, "verdict") ?: "FAIL"
                val reason = extractField(block.inputJson, "reason") ?: ""
                ToolResult(text("Verdict recorded: $verdict — $reason"))
            }

            else -> ToolResult(text("Unknown tool: ${block.name}"))
        }
    }

    private fun findElement(uiFile: File, query: String): UiElement? {
        val elements = parseUiHierarchy(uiFile)
        return elements.firstOrNull { el ->
            el.text.contains(query, ignoreCase = true) ||
            el.resourceId.contains(query, ignoreCase = true) ||
            el.contentDesc.contains(query, ignoreCase = true)
        }
    }

    private fun parseUiHierarchy(file: File): List<UiElement> {
        val elements = mutableListOf<UiElement>()
        try {
            val db = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            val doc = db.parse(file)
            flattenNodes(doc.documentElement, elements)
        } catch (_: Exception) {}
        return elements
    }

    private fun flattenNodes(node: org.w3c.dom.Node, results: MutableList<UiElement>) {
        if (node.nodeType == org.w3c.dom.Node.ELEMENT_NODE) {
            val attrs = node.attributes
            val text = attrs?.getNamedItem("text")?.nodeValue ?: ""
            val resourceId = attrs?.getNamedItem("resource-id")?.nodeValue ?: ""
            val contentDesc = attrs?.getNamedItem("content-desc")?.nodeValue ?: ""
            val clickable = attrs?.getNamedItem("clickable")?.nodeValue == "true"
            val boundsStr = attrs?.getNamedItem("bounds")?.nodeValue ?: ""
            val bounds = parseBounds(boundsStr)
            if (text.isNotBlank() || resourceId.isNotBlank() || contentDesc.isNotBlank()) {
                results += UiElement(text, resourceId, contentDesc, clickable, bounds)
            }
            val children = node.childNodes
            for (i in 0 until children.length) flattenNodes(children.item(i), results)
        }
    }

    private fun parseBounds(boundsStr: String): Bounds {
        // Format: [x1,y1][x2,y2]
        val nums = Regex("\\d+").findAll(boundsStr).map { it.value.toInt() }.toList()
        return if (nums.size >= 4) Bounds(nums[0], nums[1], nums[2], nums[3])
        else Bounds(0, 0, 0, 0)
    }

    private fun extractField(json: String, field: String): String? {
        val pattern = Regex(""""$field"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        return pattern.find(json)?.groupValues?.get(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\n", "\n")
    }

    private fun extractInt(json: String, field: String): Int? {
        val pattern = Regex(""""$field"\s*:\s*(\d+)""")
        return pattern.find(json)?.groupValues?.get(1)?.toIntOrNull()
    }

    private fun text(t: String) = listOf(mapOf("type" to "text", "text" to t))
}

data class UiElement(
    val text: String,
    val resourceId: String,
    val contentDesc: String,
    val clickable: Boolean,
    val bounds: Bounds
) {
    val centerX get() = (bounds.x1 + bounds.x2) / 2
    val centerY get() = (bounds.y1 + bounds.y2) / 2
}

data class Bounds(val x1: Int, val y1: Int, val x2: Int, val y2: Int)

data class ToolResult(val content: List<Map<String, Any>>)

data class TestVerdict(val passed: Boolean, val reason: String)

data class TestResult(
    val scenario: String,
    val verdict: TestVerdict,
    val steps: Int,
    val screenshotPaths: List<String>
)
