package dev.androidmcp

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

class AnthropicClient(private val apiKey: String, private val model: String) {

    private val client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .build()

    private val tools = listOf(
        tool("take_screenshot", "Capture the current screen state of the Android device",
            mapOf("type" to "object", "properties" to emptyMap<String, Any>(), "required" to emptyList<String>())),
        tool("tap_screen", "Tap at specific pixel coordinates on the screen",
            mapOf("type" to "object", "properties" to mapOf(
                "x" to mapOf("type" to "integer", "description" to "X coordinate"),
                "y" to mapOf("type" to "integer", "description" to "Y coordinate")
            ), "required" to listOf("x", "y"))),
        tool("find_and_tap", "Find a UI element by text, resource ID, or content description and tap it",
            mapOf("type" to "object", "properties" to mapOf(
                "query" to mapOf("type" to "string", "description" to "Text, resource-id, or content-desc of the element to find and tap")
            ), "required" to listOf("query"))),
        tool("type_text", "Type text into the currently focused input field",
            mapOf("type" to "object", "properties" to mapOf(
                "text" to mapOf("type" to "string", "description" to "Text to type")
            ), "required" to listOf("text"))),
        tool("swipe", "Swipe from one point to another",
            mapOf("type" to "object", "properties" to mapOf(
                "x1" to mapOf("type" to "integer"),
                "y1" to mapOf("type" to "integer"),
                "x2" to mapOf("type" to "integer"),
                "y2" to mapOf("type" to "integer"),
                "duration_ms" to mapOf("type" to "integer", "description" to "Swipe duration in milliseconds, default 300")
            ), "required" to listOf("x1", "y1", "x2", "y2"))),
        tool("press_back", "Press the Android back button", emptyInputSchema()),
        tool("press_home", "Press the Android home button", emptyInputSchema()),
        tool("press_enter", "Press the Enter/confirm key", emptyInputSchema()),
        tool("scroll_down", "Scroll down on the current screen", emptyInputSchema()),
        tool("scroll_up", "Scroll up on the current screen", emptyInputSchema()),
        tool("launch_app", "Launch an app by package name",
            mapOf("type" to "object", "properties" to mapOf(
                "package_name" to mapOf("type" to "string", "description" to "Android package name, e.g. com.example.app")
            ), "required" to listOf("package_name"))),
        tool("get_ui_hierarchy", "Get the full UI element tree of the current screen as JSON", emptyInputSchema()),
        tool("get_current_activity", "Get the currently displayed Activity name", emptyInputSchema()),
        tool("get_installed_packages", "List all third-party installed packages", emptyInputSchema()),
        tool("assert_text_visible", "Assert that a specific text is visible on screen. Returns PASS or FAIL.",
            mapOf("type" to "object", "properties" to mapOf(
                "text" to mapOf("type" to "string", "description" to "Text to check for on screen")
            ), "required" to listOf("text"))),
        tool("report_result", "Report the final test result",
            mapOf("type" to "object", "properties" to mapOf(
                "verdict" to mapOf("type" to "string", "enum" to listOf("PASS", "FAIL"), "description" to "Test verdict"),
                "reason" to mapOf("type" to "string", "description" to "Explanation of the verdict")
            ), "required" to listOf("verdict", "reason")))
    )

    fun sendMessage(messages: List<Map<String, Any>>): AnthropicResponse {
        val body = buildJsonBody(mapOf(
            "model" to model,
            "max_tokens" to 4096,
            "tools" to tools,
            "messages" to messages
        ))

        val request = HttpRequest.newBuilder()
            .uri(URI.create("https://api.anthropic.com/v1/messages"))
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .timeout(Duration.ofSeconds(120))
            .build()

        val response = client.send(request, HttpResponse.BodyHandlers.ofString())

        if (response.statusCode() != 200) {
            throw RuntimeException("Anthropic API error ${response.statusCode()}: ${response.body()}")
        }

        return parseResponse(response.body())
    }

    private fun tool(name: String, description: String, inputSchema: Map<String, Any>): Map<String, Any> =
        mapOf("name" to name, "description" to description, "input_schema" to inputSchema)

    private fun emptyInputSchema(): Map<String, Any> =
        mapOf("type" to "object", "properties" to emptyMap<String, Any>(), "required" to emptyList<String>())

    private fun buildJsonBody(data: Map<String, Any>): String = toJson(data)

    private fun toJson(value: Any?): String = when (value) {
        null -> "null"
        is String -> "\"${value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")}\""
        is Number -> value.toString()
        is Boolean -> value.toString()
        is List<*> -> "[${value.joinToString(",") { toJson(it) }}]"
        is Map<*, *> -> "{${value.entries.joinToString(",") { (k, v) -> "\"$k\":${toJson(v)}" }}}"
        else -> "\"$value\""
    }

    fun parseResponse(json: String): AnthropicResponse {
        val stopReason = extractStringField(json, "stop_reason") ?: "end_turn"
        val contentBlocks = mutableListOf<ContentBlock>()

        // Extract content array
        val contentMatch = Regex(""""content"\s*:\s*\[(.+?)\](?=\s*,\s*"(?:stop_reason|model|usage)")""", RegexOption.DOT_MATCHES_ALL)
            .find(json)

        if (contentMatch != null) {
            val contentArray = contentMatch.groupValues[1]
            // Split into individual block objects (naive but works for our controlled output)
            val blockPattern = Regex("""\{[^{}]*(?:\{[^{}]*\}[^{}]*)?\}""", RegexOption.DOT_MATCHES_ALL)
            blockPattern.findAll(contentArray).forEach { match ->
                val block = match.value
                val type = extractStringField(block, "type")
                when (type) {
                    "text" -> {
                        val text = extractStringField(block, "text") ?: ""
                        contentBlocks += ContentBlock.Text(text)
                    }
                    "tool_use" -> {
                        val id = extractStringField(block, "id") ?: ""
                        val name = extractStringField(block, "name") ?: ""
                        val inputJson = extractObjectField(block, "input") ?: "{}"
                        contentBlocks += ContentBlock.ToolUse(id = id, name = name, inputJson = inputJson)
                    }
                }
            }
        }

        return AnthropicResponse(stopReason = stopReason, content = contentBlocks)
    }

    fun extractStringField(json: String, field: String): String? {
        val pattern = Regex(""""$field"\s*:\s*"((?:[^"\\]|\\.)*)"""")
        return pattern.find(json)?.groupValues?.get(1)
            ?.replace("\\\"", "\"")
            ?.replace("\\n", "\n")
            ?.replace("\\t", "\t")
            ?.replace("\\\\", "\\")
    }

    private fun extractObjectField(json: String, field: String): String? {
        val startIdx = json.indexOf("\"$field\"")
        if (startIdx < 0) return null
        val colonIdx = json.indexOf(":", startIdx)
        if (colonIdx < 0) return null
        var i = colonIdx + 1
        while (i < json.length && json[i].isWhitespace()) i++
        if (i >= json.length || json[i] != '{') return null
        var depth = 0
        val sb = StringBuilder()
        while (i < json.length) {
            val c = json[i]
            if (c == '{') depth++
            else if (c == '}') depth--
            sb.append(c)
            if (depth == 0) break
            i++
        }
        return sb.toString()
    }
}

data class AnthropicResponse(
    val stopReason: String,
    val content: List<ContentBlock>
)

sealed class ContentBlock {
    data class Text(val text: String) : ContentBlock()
    data class ToolUse(val id: String, val name: String, val inputJson: String) : ContentBlock()
}
