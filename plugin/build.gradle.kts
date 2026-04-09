plugins {
    `java-gradle-plugin`
    embeddedKotlin("jvm")
    `maven-publish`
    id("com.gradle.plugin-publish") version "1.2.1"
}

group = "dev.androidmcp"
version = "1.0.0"

repositories {
    google()
    mavenCentral()
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    compileOnly("com.android.tools.build:gradle:8.3.0")
    implementation("com.fasterxml.jackson.module:jackson-module-kotlin:2.17.2")
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.10.2")
}

tasks.withType<ProcessResources> {
    duplicatesStrategy = DuplicatesStrategy.INCLUDE
}

gradlePlugin {
    website = "https://github.com/trOnk12/android-mcp-plugin"
    vcsUrl = "https://github.com/trOnk12/android-mcp-plugin"
    plugins {
        create("androidMcp") {
            id = "dev.androidmcp"
            implementationClass = "dev.androidmcp.AndroidMcpPlugin"
            displayName = "Android MCP AI Test Runner"
            description = "Run AI-driven Android UI tests in plain English using Claude. No Espresso, no YAML — just describe what to test."
            tags = listOf("android", "testing", "ai", "claude", "adb", "ui-test", "espresso")
        }
    }
}

tasks.test {
    useJUnitPlatform()
}

publishing {
    publications {
        afterEvaluate {
            publications.withType<MavenPublication> {
                pom {
                    name.set("Android MCP AI Test Runner")
                    description.set("Run AI-driven Android UI tests in plain English — no Espresso, no YAML")
                    url.set("https://github.com/trOnk12/android-mcp-plugin")
                    licenses {
                        license {
                            name.set("Apache-2.0")
                            url.set("https://www.apache.org/licenses/LICENSE-2.0")
                        }
                    }
                    developers {
                        developer {
                            id.set("trOnk12")
                            name.set("Mateusz Pachulski")
                            url.set("https://github.com/trOnk12")
                        }
                    }
                    scm {
                        connection.set("scm:git:git://github.com/trOnk12/android-mcp-plugin.git")
                        developerConnection.set("scm:git:ssh://github.com/trOnk12/android-mcp-plugin.git")
                        url.set("https://github.com/trOnk12/android-mcp-plugin")
                    }
                }
            }
        }
    }
}
