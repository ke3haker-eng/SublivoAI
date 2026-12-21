@echo off
setlocal
set APP_HOME=%~dp0
set CLASSPATH=%APP_HOME%gradle\wrapper\gradle-wrapper.jar

if not exist "%CLASSPATH%" (
  where gradle >nul 2>nul
  if %ERRORLEVEL% equ 0 (
    gradle %*
    exit /b %ERRORLEVEL%
  )
  echo gradle-wrapper.jar not found. Open in Android Studio or build via GitHub Actions.
  exit /b 1
)

java -classpath "%CLASSPATH%" org.gradle.wrapper.GradleWrapperMain %*
