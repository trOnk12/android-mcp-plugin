#!/usr/bin/env bash
# android-mcp demo script
# Installs the sample app on the running emulator and fires all 3 test scenarios.
#
# Prerequisites:
#   1. Android emulator running (or device connected via USB)
#   2. ANTHROPIC_API_KEY set in environment
#
# Usage:
#   chmod +x demo.sh
#   export ANTHROPIC_API_KEY=sk-ant-...
#   ./demo.sh

set -e

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SAMPLE_DIR="$SCRIPT_DIR/sample"

echo ""
echo "╔══════════════════════════════════════════════════╗"
echo "║         android-mcp  •  demo                     ║"
echo "║  AI-powered Android UI tests in plain English    ║"
echo "╚══════════════════════════════════════════════════╝"
echo ""

# Check API key
if [ -z "$ANTHROPIC_API_KEY" ]; then
  echo "❌  ANTHROPIC_API_KEY is not set."
  echo "    export ANTHROPIC_API_KEY=sk-ant-..."
  exit 1
fi

# Check ADB / emulator
echo "📱 Checking for connected device..."
DEVICES=$(adb devices | grep -v "List of devices" | grep "device$" | wc -l | tr -d ' ')
if [ "$DEVICES" -eq "0" ]; then
  echo "❌  No device found. Start an emulator or connect a device."
  exit 1
fi
echo "   Found $DEVICES device(s) ✓"

# Build + install sample APK
echo ""
echo "🔨 Building sample app..."
cd "$SAMPLE_DIR"
./gradlew :app:assembleDebug --quiet
echo "   Build complete ✓"

echo ""
echo "📦 Installing on device..."
adb install -r app/build/outputs/apk/debug/app-debug.apk
echo "   Installed ✓"

# Run AI tests
echo ""
echo "🤖 Running AI test scenarios..."
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
./gradlew :app:aiTest \
  --scenarios-file app/ai-tests/smoke.txt \
  --no-daemon

echo ""
echo "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━"
echo "✅  Demo complete! Check sample/app/build/ai-test-results/"
