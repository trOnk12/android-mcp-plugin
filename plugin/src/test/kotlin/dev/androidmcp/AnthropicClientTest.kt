package dev.androidmcp

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class AnthropicClientTest {

    private val client = AnthropicClient(apiKey = "test-key", model = "claude-opus-4-5")

    @Test
    fun `parses text block correctly`() {
        val json = """
        {
          "id": "msg_01",
          "type": "message",
          "role": "assistant",
          "stop_reason": "end_turn",
          "model": "claude-opus-4-5",
          "content": [
            {"type": "text", "text": "I will start by taking a screenshot."}
          ]
        }
        """.trimIndent()

        val response = client.parseResponse(json)
        assertEquals("end_turn", response.stopReason)
        assertEquals(1, response.content.size)
        val block = response.content[0]
        assertIs<ContentBlock.Text>(block)
        assertEquals("I will start by taking a screenshot.", block.text)
    }

    @Test
    fun `parses tool_use block correctly`() {
        val json = """
        {
          "id": "msg_02",
          "type": "message",
          "role": "assistant",
          "stop_reason": "tool_use",
          "model": "claude-opus-4-5",
          "content": [
            {
              "type": "tool_use",
              "id": "toolu_01",
              "name": "find_and_tap",
              "input": {"query": "Login"}
            }
          ]
        }
        """.trimIndent()

        val response = client.parseResponse(json)
        assertEquals("tool_use", response.stopReason)
        assertEquals(1, response.content.size)
        val block = response.content[0]
        assertIs<ContentBlock.ToolUse>(block)
        assertEquals("find_and_tap", block.name)
        assertEquals("Login", block.getString("query"))
    }

    @Test
    fun `parses report_result with PASS verdict`() {
        val json = """
        {
          "id": "msg_03",
          "type": "message",
          "role": "assistant",
          "stop_reason": "tool_use",
          "model": "claude-opus-4-5",
          "content": [
            {
              "type": "tool_use",
              "id": "toolu_02",
              "name": "report_result",
              "input": {"verdict": "PASS", "reason": "Login was successful and home screen is visible"}
            }
          ]
        }
        """.trimIndent()

        val response = client.parseResponse(json)
        val block = response.content[0] as ContentBlock.ToolUse
        assertEquals("report_result", block.name)
        assertEquals("PASS", block.getString("verdict"))
        assertTrue(block.getString("reason")!!.contains("successful"))
    }

    @Test
    fun `parses mixed content with text and tool_use`() {
        val json = """
        {
          "id": "msg_04",
          "type": "message",
          "role": "assistant",
          "stop_reason": "tool_use",
          "model": "claude-opus-4-5",
          "content": [
            {"type": "text", "text": "Taking a screenshot first."},
            {"type": "tool_use", "id": "toolu_03", "name": "take_screenshot", "input": {}}
          ]
        }
        """.trimIndent()

        val response = client.parseResponse(json)
        assertEquals(2, response.content.size)
        assertIs<ContentBlock.Text>(response.content[0])
        assertIs<ContentBlock.ToolUse>(response.content[1])
    }

    @Test
    fun `parses tap_screen with integer coordinates`() {
        val json = """
        {
          "id": "msg_05",
          "stop_reason": "tool_use",
          "content": [
            {
              "type": "tool_use",
              "id": "toolu_04",
              "name": "tap_screen",
              "input": {"x": 540, "y": 1200}
            }
          ]
        }
        """.trimIndent()

        val block = client.parseResponse(json).content[0] as ContentBlock.ToolUse
        assertEquals(540, block.getInt("x"))
        assertEquals(1200, block.getInt("y"))
    }
}
