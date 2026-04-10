package dev.androidmcp

import java.io.File

class AdbBridge(
    private val adbPath: String = "adb",
    private val deviceSerial: String = ""
) {
    private fun adbArgs(vararg args: String): List<String> {
        val base = mutableListOf(adbPath)
        if (deviceSerial.isNotBlank()) {
            base += listOf("-s", deviceSerial)
        }
        base += args.toList()
        return base
    }

    fun runCommand(vararg args: String): AdbResult {
        val cmd = adbArgs(*args)
        return runProcess(cmd)
    }

    fun shell(command: String): AdbResult {
        return runCommand("shell", command)
    }

    fun getDevices(): List<String> {
        val result = runProcess(listOf(adbPath, "devices"))
        return result.stdout.lines()
            .drop(1) // skip "List of devices attached"
            .filter { it.contains("\tdevice") }
            .map { it.split("\t").first().trim() }
    }

    fun screenshot(localPath: String): AdbResult {
        val remotePath = "/sdcard/android_mcp_screenshot.png"
        shell("screencap -p $remotePath")
        return runCommand("pull", remotePath, localPath)
    }

    fun dumpUiHierarchy(localPath: String): AdbResult {
        val remotePath = "/sdcard/android_mcp_ui.xml"
        shell("uiautomator dump $remotePath")
        return runCommand("pull", remotePath, localPath)
    }

    fun tap(x: Int, y: Int): AdbResult = shell("input tap $x $y")

    fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, durationMs: Int = 300): AdbResult =
        shell("input swipe $x1 $y1 $x2 $y2 $durationMs")

    fun typeText(text: String): AdbResult {
        val escaped = text.replace(" ", "%s")
            .replace("'", "\\'")
            .replace("\"", "\\\"")
        return shell("input text $escaped")
    }

    fun pressKey(keyCode: Int): AdbResult = shell("input keyevent $keyCode")

    fun back(): AdbResult = pressKey(4)
    fun home(): AdbResult = pressKey(3)
    fun enter(): AdbResult = pressKey(66)

    fun forceStop(packageName: String): AdbResult = shell("am force-stop $packageName")

    fun clearTextField(): AdbResult {
        // Select all text then delete
        shell("input keyevent KEYCODE_CTRL_A")
        return shell("input keyevent KEYCODE_DEL")
    }

    fun launchApp(packageName: String): AdbResult =
        shell("monkey -p $packageName -c android.intent.category.LAUNCHER 1")

    fun getInstalledPackages(): AdbResult = shell("pm list packages -3")

    fun getCurrentActivity(): AdbResult = shell("dumpsys activity activities | grep mResumedActivity")

    fun scrollDown(): AdbResult = swipe(540, 1400, 540, 400)
    fun scrollUp(): AdbResult = swipe(540, 400, 540, 1400)

    private fun runProcess(cmd: List<String>): AdbResult {
        return try {
            val process = ProcessBuilder(cmd)
                .redirectErrorStream(false)
                .start()
            val stdout = process.inputStream.bufferedReader().readText()
            val stderr = process.errorStream.bufferedReader().readText()
            val exitCode = process.waitFor()
            AdbResult(stdout = stdout, stderr = stderr, exitCode = exitCode)
        } catch (e: Exception) {
            AdbResult(stdout = "", stderr = e.message ?: "Unknown error", exitCode = -1)
        }
    }
}

data class AdbResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int
) {
    val isSuccess get() = exitCode == 0
    val output get() = stdout.ifBlank { stderr }
}
