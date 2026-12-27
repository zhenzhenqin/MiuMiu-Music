@echo off
setlocal
set "OUT=%~dp0..\build\media"
if not exist "%OUT%" mkdir "%OUT%"
if exist "%OUT%\media.dll" del "%OUT%\media.dll"
set "VSWHERE=%ProgramFiles(x86)%\Microsoft Visual Studio\Installer\vswhere.exe"
if not exist "%VSWHERE%" goto skip
for /f "usebackq tokens=*" %%i in (`"%VSWHERE%" -latest -products * -requires Microsoft.VisualStudio.Component.VC.Tools.x86.x64 -property installationPath`) do set "TOOLS=%%i"
if not defined TOOLS goto skip
call "%TOOLS%\Common7\Tools\VsDevCmd.bat" -arch=x64 -host_arch=x64 -no_logo || exit /b 1
if not exist "%WindowsSdkDir%Include\%WindowsSDKVersion%cppwinrt\winrt\Windows.Media.h" goto skip
pushd "%OUT%"
cl /nologo /utf-8 /std:c++17 /EHsc /O2 /LD /MT /I"%JAVA_HOME%\include" /I"%JAVA_HOME%\include\win32" "%~dp0media.cpp" windowsapp.lib user32.lib gdi32.lib /link /OUT:media.dll
exit /b %errorlevel%
:skip
echo Windows SDK or MSVC not installed, skipping optional SMTC
exit /b 0
