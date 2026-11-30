#!/usr/bin/env bash
# Runs Gradle with the JDK and SDK of this machine (see README).
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Android/Sdk}"
J="${JAVA_HOME:-$(ls -d $HOME/.jdks/jdk-25* 2>/dev/null | head -1)}"
cd "$(dirname "$0")"
JAVA_HOME="$J" exec nice -n 19 ./gradlew --max-workers=2 \
  -Porg.gradle.java.installations.auto-detect=false \
  -Porg.gradle.java.installations.paths="$J" "$@"
