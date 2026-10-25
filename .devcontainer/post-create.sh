#!/usr/bin/env bash
set -euo pipefail

if [[ ! -f .env ]]; then
  cp .env.example .env
fi

GRADLE_CACHE_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
if [[ ! -w "$GRADLE_CACHE_HOME" ]]; then
  sudo chown -R "$(id -u):$(id -g)" "$GRADLE_CACHE_HOME"
fi

# Build outputs can survive a container rebuild with ownership from an earlier
# container user. Remove the ignored output directory so Gradle recreates it
# with the current user's permissions.
if [[ -d build ]]; then
  sudo rm -rf -- build
fi

./gradlew --no-daemon resolveAllDependencies testClasses
if [[ ! -x ./api ]]; then
  chmod +x ./api 2>/dev/null || true
fi
bash ./api db up
