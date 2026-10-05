#!/usr/bin/env bash
set -euo pipefail

if [[ ! -f .env ]]; then
  cp .env.example .env
fi

GRADLE_CACHE_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}"
if [[ ! -w "$GRADLE_CACHE_HOME" ]]; then
  sudo chown -R "$(id -u):$(id -g)" "$GRADLE_CACHE_HOME"
fi

./gradlew --no-daemon resolveAllDependencies testClasses
chmod +x ./api
./api db up
