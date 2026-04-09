package dev.androidmcp

import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration

/**
 * Uploads test reports to the android-mcp hosted reports backend.
 * Requires an android-mcp API key (different from Anthropic API key).
 * Free tier: 20 reports/month. Pro: unlimited + hosted HTML.
 */
class ReportsUploader(
    private val apiKey: String,
    private val baseUrl: String = "https://reports.android-mcp.dev"
) {
    private val mapper = jacksonObjectMapper()
    private val client = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(30))
        .build()

    fun upload(result: TestResult, htmlContent: String?, projectName: String = ""): UploadResult {
        val payload = mapper.writeValueAsString(mapOf(
            "scenario" to result.scenario,
            "verdict" to if (result.verdict.passed) "PASS" else "FAIL",
            "reason" to result.verdict.reason,
            "steps" to result.steps,
            "html_content" to htmlContent,
            "project_name" to projectName
        ))

        return try {
            val request = HttpRequest.newBuilder()
                .uri(URI.create("$baseUrl/api/reports"))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer $apiKey")
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .timeout(Duration.ofSeconds(30))
                .build()

            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            val body = mapper.readTree(response.body())

            if (response.statusCode() == 200) {
                val url = body.path("url").asText("")
                val runsThisMonth = body.path("runs_this_month").asInt(0)
                val runsLimit = body.path("runs_limit").asInt(0)
                UploadResult.Success(
                    reportUrl = url,
                    runsThisMonth = runsThisMonth,
                    runsLimit = if (body.path("runs_limit").isNull) null else runsLimit
                )
            } else if (response.statusCode() == 429) {
                val upgradeUrl = body.path("upgrade_url").asText("https://android-mcp.dev/pricing")
                UploadResult.LimitReached(upgradeUrl)
            } else {
                UploadResult.Error("Upload failed (${response.statusCode()}): ${body.path("error").asText()}")
            }
        } catch (e: Exception) {
            UploadResult.Error("Upload error: ${e.message}")
        }
    }
}

sealed class UploadResult {
    data class Success(val reportUrl: String, val runsThisMonth: Int, val runsLimit: Int?) : UploadResult()
    data class LimitReached(val upgradeUrl: String) : UploadResult()
    data class Error(val message: String) : UploadResult()
}
