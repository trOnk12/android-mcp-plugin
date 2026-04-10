package dev.androidmcp

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

class AnthropicClient(private val apiKey: String, private val model: String) {

    private val mapper = jacksonObjectMapper()
    private val httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .build()

    fun sendMessage(messages: List<Map<String, Any>>): AnthropicResponse {
        val body = mapper.writeValueAsString(mapOf(
            "model" to model,
            "max_tokens" to 4096,
            "tools" to buildTools(),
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

        // Retry up to 3 times on rate limit (429) with exponential backoff
        var lastResponse: HttpResponse<String>? = null
        for (attempt in 1..4) {
            lastResponse = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (lastResponse.statusCode() == 429 && attempt < 4) {
                val waitMs = attempt * 15_000L
                Thread.sleep(waitMs)
                continue
            }
            break
        }
        val response = lastResponse!!
        if (response.statusCode() != 200) {
            throw RuntimeException("Anthropic API error ${response.statusCode()}: ${response.body()}")
        }
        return parseResponse(response.body())
    }

    fun parseResponse(json: String): AnthropicResponse {
        val root = mapper.readTree(json)
        val stopReason = root.path("stop_reason").asText("end_turn")
        val blocks = mutableListOf<ContentBlock>()
        root.path("content").forEach { block ->
            when (block.path("type").asText()) {
                "text" -> blocks += ContentBlock.Text(block.path("text").asText(""))
                "tool_use" -> blocks += ContentBlock.ToolUse(
                    id = block.path("id").asText(""),
                    name = block.path("name").asText(""),
                    inputNode = block.path("input")
                )
            }
        }
        return AnthropicResponse(stopReason, blocks)
    }

    private fun buildTools(): List<Map<String, Any>> = listOf(
        tool("take_screenshot", "Capture the current screen state of the Android device", emptySchema()),
        tool("tap_screen", "Tap at specific pixel coordinates on the screen",
            schema("x" to int("X coordinate"), "y" to int("Y coordinate"), required = listOf("x", "y"))),
        tool("find_and_tap", "Find a UI element by text, resource ID, or content description and tap it",
            schema("query" to str("Text, resource-id, or content-desc of element to tap"), required = listOf("query"))),
        tool("type_text", "Type text into the currently focused input field",
            schema("text" to str("Text to type"), required = listOf("text"))),
        tool("swipe", "Swipe from one point to another on the screen",
            schema(
                "x1" to int("Start X"), "y1" to int("Start Y"),
                "x2" to int("End X"), "y2" to int("End Y"),
                "duration_ms" to int("Duration ms, default 300"),
                required = listOf("x1", "y1", "x2", "y2")
            )),
        tool("press_back", "Press the Android back button", emptySchema()),
        tool("press_home", "Press the Android home button", emptySchema()),
        tool("press_enter", "Press the Enter/confirm key", emptySchema()),
        tool("scroll_down", "Scroll down on the current screen", emptySchema()),
        tool("scroll_up", "Scroll up on the current screen", emptySchema()),
        tool("restart_app", "Force-stop and relaunch the app to get a clean state — use when form is in unexpected state", emptySchema()),
        tool("launch_app", "Launch an app by package name",
            schema("package_name" to str("Android package name e.g. com.example.app"), required = listOf("package_name"))),
        tool("get_ui_hierarchy", "Get the full UI element tree of the current screen as JSON", emptySchema()),
        tool("get_current_activity", "Get the currently displayed Activity name", emptySchema()),
        tool("get_installed_packages", "List all third-party installed packages", emptySchema()),
        tool("assert_text_visible", "Assert that specific text is visible on the current screen",
            schema("text" to str("Text to check for on screen"), required = listOf("text"))),
        tool("report_result", "Report the final test result — always call this when done",
            schema(
                "verdict" to mapOf("type" to "string", "enum" to listOf("PASS", "FAIL"), "description" to "Test verdict"),
                "reason" to str("Clear explanation of the verdict"),
                required = listOf("verdict", "reason")
            ))
    )

    private fun tool(name: String, desc: String, schema: Map<String, Any>) =
        mapOf("name" to name, "description" to desc, "input_schema" to schema)

    private fun emptySchema() =
        mapOf("type" to "object", "properties" to emptyMap<String, Any>(), "required" to emptyList<String>())

    private fun schema(vararg props: Pair<String, Any>, required: List<String> = emptyList()) =
        mapOf("type" to "object", "properties" to props.toMap(), "required" to required)

    private fun str(desc: String) = mapOf("type" to "string", "description" to desc)
    private fun int(desc: String) = mapOf("type" to "integer", "description" to desc)
}

data class AnthropicResponse(val stopReason: String, val content: List<ContentBlock>)

sealed class ContentBlock {
    data class Text(val text: String) : ContentBlock()
    data class ToolUse(val id: String, val name: String, val inputNode: JsonNode) : ContentBlock() {
        fun getString(field: String): String? =
            inputNode.path(field).takeIf { !it.isMissingNode && !it.isNull }?.asText()
        fun getInt(field: String): Int? =
            inputNode.path(field).takeIf { !it.isMissingNode && !it.isNull }?.asInt()
    }
}
