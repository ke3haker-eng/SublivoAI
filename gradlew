#!/bin/sh
# Sublivo AI Gradle wrapper entrypoint.
# If gradle-wrapper.jar is absent (e.g. fresh archive), CI bootstraps Gradle 8.9 via setup-gradle.
APP_HOME="$(cd "$(dirname "$0")" && pwd)"
CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"

if [ ! -f "$CLASSPATH" ]; then
  if command -v gradle >/dev/null 2>&1; then
    exec gradle "$@"
  else
    echo "gradle-wrapper.jar not found and system 'gradle' is unavailable."
    echo "Open this project in Android Studio (it will download the wrapper automatically)"
    echo "or run via GitHub Actions (.github/workflows/build.yml)."
    exit 1
  fi
fi

exec java -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
