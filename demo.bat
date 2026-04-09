@echo off
REM android-mcp demo script (Windows)
REM Prerequisites: emulator running, ANTHROPIC_API_KEY set
REM Usage: set ANTHROPIC_API_KEY=sk-ant-... && demo.bat

echo.
echo  android-mcp demo - AI-powered Android UI tests in plain English
echo  ================================================================
echo.

IF "%ANTHROPIC_API_KEY%"=="" (
    echo ERROR: ANTHROPIC_API_KEY is not set.
    echo   set ANTHROPIC_API_KEY=sk-ant-...
    exit /b 1
)

echo Checking for connected device...
adb devices | findstr /R "device$" > nul
IF ERRORLEVEL 1 (
    echo ERROR: No device found. Start an emulator or connect a device.
    exit /b 1
)
echo Device found OK

cd sample

echo.
echo Building sample app...
call gradlew.bat :app:assembleDebug --quiet
echo Build complete

echo.
echo Installing on device...
adb install -r app\build\outputs\apk\debug\app-debug.apk
echo Installed OK

echo.
echo Running AI test scenarios...
echo --------------------------------------------------
call gradlew.bat :app:aiTest --scenarios-file app\ai-tests\smoke.txt --no-daemon

echo.
echo Demo complete! Check sample\app\build\ai-test-results\
