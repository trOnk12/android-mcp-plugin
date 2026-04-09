# android-mcp-plugin 🤖

> **AI-powered Android UI testing. No Espresso. No YAML. Just English.**

[![JitPack](https://jitpack.io/v/trOnk12/android-mcp-plugin.svg)](https://jitpack.io/#trOnk12/android-mcp-plugin)
[![License](https://img.shields.io/badge/license-Apache%202.0-blue.svg)](LICENSE)
[![CI](https://github.com/trOnk12/android-mcp-plugin/actions/workflows/ci.yml/badge.svg)](https://github.com/trOnk12/android-mcp-plugin/actions)

---

## ⚡ 30-second demo

```bash
# Clone, set your key, run — that's it
git clone https://github.com/trOnk12/android-mcp-plugin
cd android-mcp-plugin
export ANTHROPIC_API_KEY=sk-ant-...   # get one at console.anthropic.com
./demo.sh                              # Windows: demo.bat
```

Watch Claude navigate the sample app, tap "Log In", enter credentials, and verify the result — fully autonomously.

### What it looks like

| Wrong password → error | Correct login → home | Logout → back |
|:---:|:---:|:---:|
| ![error](docs/screenshots/demo-error.png) | ![home](docs/screenshots/demo-home.png) | ![logout](docs/screenshots/demo-logout.png) |

---

## 😤 The problem

Writing Android UI tests is painful:
- **Espresso** requires knowing exact resource IDs — breaks with every redesign
- **UI Automator** requires XPath-like selectors — brittle and verbose
- **Maestro** requires YAML — still a DSL to learn
- All of them require a human to **write** and **maintain** the test code

---

## ✅ The solution

```bash
./gradlew aiTest --scenario "User logs in with valid credentials and sees the home screen"
```

Claude AI **sees your screen**, **finds elements by their text**, and **executes the test autonomously**.  
No resource IDs. No coordinates. No YAML. Just describe what should happen.

---

## 🚀 Setup

**Step 1** — Add JitPack to `settings.gradle.kts`:
```kotlin
pluginManagement {
    repositories {
        gradlePluginPortal()
        maven("https://jitpack.io")
    }
}
```

**Step 2** — Apply plugin in your app module:
```kotlin
plugins {
    id("com.android.application")
    id("dev.androidmcp") version "1.0.0"
}

androidMcp {
    anthropicApiKey = System.getenv("ANTHROPIC_API_KEY") ?: ""
    appPackage = "com.yourcompany.yourapp"   // auto-launches before tests
    // optional:
    // model = "claude-opus-4-5"
    // maxIterations = 30
    // outputDir = "build/ai-test-results"
}
```

**Step 3** — Run a test:
```bash
./gradlew aiTest --scenario "User can login and see the dashboard"
```

**Step 4** — Open the HTML report:
```
build/ai-test-results/index.html
```

---

## 📖 Usage examples

```bash
# Single scenario
./gradlew aiTest --scenario "Search for 'pizza' and verify results appear"

# Launch specific app before testing
./gradlew aiTest \
  --scenario "Add item to cart and proceed to checkout" \
  --package "com.example.myapp"

# Multiple scenarios from a file
./gradlew aiTest --scenarios-file ai-tests/smoke.txt

# Specific device (multiple connected)
./gradlew aiTest --scenario "..." -PdeviceSerial="emulator-5554"
```

**`ai-tests/smoke.txt`** format:
```
# Smoke tests — one scenario per line
User can open the app and see the home screen
User can search for a product
User can add item to cart
```

---

## 🧠 How it works

```
Your scenario (English)
        ↓
    Claude AI ← screenshot (sees your screen)
        ↓
  find_and_tap("Login")    ← semantic, not coordinates
  type_text("user@example.com")
  find_and_tap("Submit")
  assert_text_visible("Welcome back!")
        ↓
   PASS / FAIL + HTML report
```

Claude uses these tools on your device:

| Tool | Description |
|------|-------------|
| `take_screenshot` | See the current screen |
| `find_and_tap` | Tap element by text/label (no IDs needed) |
| `type_text` | Type into focused field |
| `swipe` | Scroll, swipe gestures |
| `get_ui_hierarchy` | Full element tree as JSON |
| `launch_app` | Start app by package name |
| `assert_text_visible` | Verify text is on screen |
| `press_back/home/enter` | Navigation keys |
| `report_result` | Final PASS/FAIL verdict |

---

## 📊 Reports

HTML report with screenshots at each step + JUnit XML for CI integration:

```
build/ai-test-results/
├── index.html              ← Beautiful HTML report
├── test-results.xml        ← JUnit XML (Jenkins, GitHub Actions)
└── screenshots/
    ├── step_001.png
    ├── step_002.png
    └── ...
```

---

## 🔄 GitHub Actions

```yaml
- name: Run AI UI tests
  env:
    ANTHROPIC_API_KEY: ${{ secrets.ANTHROPIC_API_KEY }}
  run: ./gradlew aiTest --scenario "User can login"

- name: Upload test report
  uses: actions/upload-artifact@v4
  if: always()
  with:
    name: ai-test-report
    path: build/ai-test-results/
```

---

## 🆚 vs Espresso

| | android-mcp | Espresso |
|--|--|--|
| Test language | **English** | Java/Kotlin |
| Element finding | **By text/label** | By resource ID |
| Maintenance when UI changes | **Zero** (AI re-finds) | Manual |
| Setup time | **5 minutes** | Hours |
| Requires test code | **No** | Yes |

---

## 💰 Pricing

| Tier | Price | Limits |
|------|-------|--------|
| **Free** | $0 | Bring your own Anthropic API key, unlimited |
| **Pro** _(coming soon)_ | $19/mo | Managed API key + hosted reports |
| **Team** _(coming soon)_ | $49/mo | Dashboard, history, Slack alerts |

> **Interested in Pro/Team early access?** → [mateusz@android-mcp.dev](mailto:mateusz@android-mcp.dev)

---

## 📋 Requirements

- JDK 17+
- ADB installed and in PATH (or configure `adbPath`)
- Android device/emulator connected
- Anthropic API key ([get one here](https://console.anthropic.com))

---

## 📄 License

Apache 2.0 — Copyright 2026 Mateusz Pachulski
