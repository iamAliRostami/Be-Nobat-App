@echo off
setlocal enabledelayedexpansion
set "ADB="
if exist "E:\android\sdk\platform-tools\adb.exe" set "ADB=E:\android\sdk\platform-tools\adb.exe"
if not defined ADB if exist "D:\Android\sdk\platform-tools\adb.exe" set "ADB=D:\Android\sdk\platform-tools\adb.exe"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB set "ADB=adb"

for /f "tokens=1,2" %%A in ('"%ADB%" devices') do (
    if "%%B"=="device" (
        "%ADB%" -s %%A reverse tcp:5000 tcp:5000
        "%ADB%" -s %%A reverse tcp:8080 tcp:8080
        echo Ports 5000 and 8080 forwarded for: %%A
    )
)
