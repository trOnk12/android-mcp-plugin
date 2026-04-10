package dev.androidmcp

import org.gradle.api.Project
import org.gradle.api.Plugin

class AndroidMcpPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val extension = project.extensions.create("androidMcp", AndroidMcpExtension::class.java, project)

        project.tasks.register("aiTest", AiTestTask::class.java) { task ->
            task.group = "verification"
            task.description = "Run AI-driven Android UI tests using Claude"
            task.anthropicApiKey.set(extension.anthropicApiKey)
            task.model.set(extension.model)
            task.maxIterations.set(extension.maxIterations)
            task.adbPath.set(extension.adbPath)
            task.outputDir.set(extension.outputDir)
            task.deviceSerial.set(extension.deviceSerial)
            task.androidMcpApiKey.set(extension.androidMcpApiKey)
            task.reportingEnabled.set(extension.reportingEnabled)
            task.reportsBaseUrl.set(extension.reportsBaseUrl)
            task.projectName.set(extension.projectName)
        }

        // afterEvaluate must be outside tasks.register to avoid context errors
        project.afterEvaluate {
            project.tasks.named("aiTest", AiTestTask::class.java) { task ->
                val extPkg = extension.appPackage.getOrElse("")
                if (extPkg.isNotBlank() && task.appPackage.isBlank()) {
                    task.appPackage = extPkg
                }
            }
        }
    }
}
