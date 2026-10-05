#!/usr/bin/env python3
"""Black-box smoke checks for the API running through Docker Compose."""

import json
import os
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

BASE_URL = os.getenv("BASE_URL", "http://localhost:18080")


def configured_value(name, default):
    """Read a setting from the process environment or the project's .env file."""
    if name in os.environ:
        return os.environ[name]

    env_file = Path(__file__).resolve().parents[1] / ".env"
    try:
        lines = env_file.read_text(encoding="utf-8").splitlines()
    except OSError:
        return default

    for line in lines:
        key, separator, value = line.partition("=")
        if separator and key.strip() == name:
            return value.strip().strip("\"'")
    return default


SEED_USER_EMAIL = configured_value("SEED_USER_EMAIL", "developer@example.test")
SEED_USER_PASSWORD = configured_value("SEED_USER_PASSWORD", "password123@")


def request(path, method="GET", body=None, token=None, expected=200):
    headers = {}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    if token:
        headers["Authorization"] = f"Bearer {token}"
    req = urllib.request.Request(f"{BASE_URL}{path}", data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(req, timeout=10) as response:
            status, payload = response.status, response.read()
    except urllib.error.HTTPError as error:
        status, payload = error.code, error.read()
    if status != expected:
        raise AssertionError(f"{method} {path}: expected HTTP {expected}, got {status}: {payload.decode(errors='replace')}")
    return payload


def main():
    for attempt in range(60):
        try:
            request("/actuator/health/readiness")
            break
        except (AssertionError, OSError):
            if attempt == 59:
                raise RuntimeError(f"API did not become ready at {BASE_URL}")
            time.sleep(2)

    request("/api/tasks", expected=401)
    openapi = request("/api").decode()
    assert '"/api/tasks"' in openapi, "OpenAPI document is missing the task endpoints"
    assert '"/api/authentication/login"' in openapi, "OpenAPI document is missing login"
    assert '"summary":"Login"' in openapi, "Login operation summary should stay concise"
    scalar = request("/docs").decode(errors="replace")
    assert "scalar" in scalar.lower(), "Scalar documentation page was not served"

    login = json.loads(request("/api/authentication/login", "POST", {
        "email": SEED_USER_EMAIL,
        "password": SEED_USER_PASSWORD,
    }))
    refresh_token = login["refreshToken"]
    assert refresh_token, "Login did not return a refresh token"
    refreshed = json.loads(request("/api/authentication/refresh", "POST", {
        "refreshToken": refresh_token,
    }))
    assert refreshed["refreshToken"] != refresh_token, "Refresh token was not rotated"
    token = refreshed["accessToken"]
    refresh_token = refreshed["refreshToken"]
    metrics = request("/actuator/prometheus", token=token).decode()
    assert "# HELP" in metrics, "Prometheus metrics endpoint did not return metrics"
    created = json.loads(request("/api/tasks", "POST", {"title": "CI smoke task"}, token, expected=201))
    task_id = created["id"]
    updated = json.loads(request(f"/api/tasks/{task_id}", "PATCH", {"completed": True}, token))
    assert updated["completed"] is True, "Task update did not persist"
    request(f"/api/tasks/{task_id}", "DELETE", token=token, expected=204)
    request("/api/authentication/logout", "POST", {"refreshToken": refresh_token}, expected=204)
    print("Compose API smoke test passed.")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:  # provide a concise CI failure message
        print(f"Compose API smoke test failed: {error}", file=sys.stderr)
        sys.exit(1)
