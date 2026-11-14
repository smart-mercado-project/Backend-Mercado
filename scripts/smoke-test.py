#!/usr/bin/env python3
"""Black-box smoke checks for the API running through Docker Compose."""

import json
import os
import re
import subprocess
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

BASE_URL = os.getenv("BASE_URL", "http://localhost:18080")
# Container whose logs contain the verification code when MAIL_PROVIDER=none.
API_CONTAINER = os.getenv("API_CONTAINER", "backend-mercado-api")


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
SEED_USER_FIRST_NAME = configured_value("SEED_USER_FIRST_NAME", "Developer")
SEED_USER_LAST_NAME = configured_value("SEED_USER_LAST_NAME", "User")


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


def patch_profile(token, body):
    return json.loads(request("/api/users/me", "PATCH", body, token=token))


def main():
    for attempt in range(60):
        try:
            request("/actuator/health/readiness")
            break
        except (AssertionError, OSError):
            if attempt == 59:
                raise RuntimeError(f"API did not become ready at {BASE_URL}")
            time.sleep(2)

    openapi = request("/api").decode()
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

    me = json.loads(request("/api/users/me", token=token))
    assert me["email"] == SEED_USER_EMAIL, "GET /api/users/me returned the wrong user"
    seed_full_name = f"{SEED_USER_FIRST_NAME} {SEED_USER_LAST_NAME}".strip()
    assert me["fullName"] == seed_full_name, f"Seed user fullName mismatch: expected {seed_full_name!r}, got {me!r}"
    profile_update_flow(token, me)

    metrics = request("/actuator/prometheus", token=token).decode()
    assert "# HELP" in metrics, "Prometheus metrics endpoint did not return metrics"
    request("/api/authentication/logout", "POST", {"refreshToken": refresh_token}, expected=204)
    shopping_flow()
    print("Compose API smoke test passed.")


def profile_update_flow(token, original):
    """Both profile fields are optional: omitted keeps the value, explicit null clears the budget."""
    original_name = original["fullName"]
    original_budget = original.get("defaultBudgetAmount")
    try:
        updated = patch_profile(token, {"fullName": "Updated Name"})
        assert updated["fullName"] == "Updated Name", "PATCH /api/users/me did not update the name"
        assert updated.get("defaultBudgetAmount") == original_budget, f"Budget changed when only the name was sent: {updated}"

        updated = patch_profile(token, {"defaultBudgetAmount": 150.5})
        assert updated["fullName"] == "Updated Name", f"Name changed when only the budget was sent: {updated}"
        assert float(updated["defaultBudgetAmount"]) == 150.5, f"Budget was not updated: {updated}"

        updated = patch_profile(token, {"fullName": "Updated Name Again"})
        assert float(updated["defaultBudgetAmount"]) == 150.5, f"Budget was not kept when omitted: {updated}"

        updated = patch_profile(token, {"defaultBudgetAmount": None})
        assert updated.get("defaultBudgetAmount") is None, f"Budget was not cleared by an explicit null: {updated}"
        me = json.loads(request("/api/users/me", token=token))
        assert me.get("defaultBudgetAmount") is None, f"GET still returns the cleared budget: {me}"
    finally:
        # Leave the seed user as we found it so the script can be run again locally.
        patch_profile(token, {"fullName": original_name, "defaultBudgetAmount": original_budget})


def read_verification_code(email):
    """With MAIL_PROVIDER=none the code is only written to the API container log."""
    pattern = re.compile(rf"Verification code for '{re.escape(email)}': (\d{{6}})")
    for _ in range(15):
        try:
            result = subprocess.run(
                ["docker", "logs", "--tail", "500", API_CONTAINER],
                capture_output=True, text=True, timeout=30)
        except FileNotFoundError:
            raise RuntimeError("docker CLI not found; it is needed to read the verification code from the logs")
        matches = pattern.findall(result.stdout + result.stderr)
        if matches:
            return matches[-1]
        time.sleep(1)
    raise AssertionError(f"Verification code for {email} not found in the logs of {API_CONTAINER}")


def register_and_verify(email, password):
    """Two-step registration: register sends the code, verify creates the user and issues tokens."""
    request("/api/authentication/register", "POST", {
        "fullName": "Smoke Tester",
        "email": email,
        "password": password,
        "acceptedTermsVersion": "2026-11-07",
    }, expected=202)
    request("/api/authentication/login", "POST", {"email": email, "password": password}, expected=401)

    resend = json.loads(request("/api/authentication/register/resend", "POST", {"email": email}, expected=429))
    assert resend["code"] == "CODE_RESEND_TOO_SOON", f"Unexpected resend response: {resend}"

    code = read_verification_code(email)
    wrong_code = "111111" if code == "000000" else "000000"
    rejected = json.loads(request("/api/authentication/register/verify", "POST", {
        "email": email,
        "code": wrong_code,
    }, expected=400))
    assert rejected["code"] == "INVALID_VERIFICATION_CODE", f"Unexpected response for a wrong code: {rejected}"

    return json.loads(request("/api/authentication/register/verify", "POST", {
        "email": email,
        "code": code,
    }, expected=201))


def shopping_flow():
    """Read a shelf label, add its item to a budgeted trip, complete it, and find it in the history."""
    email = f"smoke-{time.time_ns()}@example.test"
    user = register_and_verify(email, "smoke-test-password")
    token = user["accessToken"]

    device = {"token": f"smoke-token-{time.time_ns()}", "platform": "ANDROID"}
    request("/api/me/push-devices", "POST", device, token=token, expected=204)
    request("/api/me/push-devices", "POST", device, token=token, expected=204)
    request(f"/api/me/push-devices/{device['token']}", "DELETE", token=token, expected=204)
    request(f"/api/me/push-devices/{device['token']}", "DELETE", token=token, expected=404)

    me = json.loads(request("/api/users/me", token=token))
    assert "updatedAt" not in me, f"updatedAt should be omitted for a user that was never edited: {me}"
    edited = patch_profile(token, {"fullName": "Smoke Edited"})
    assert edited.get("updatedAt"), f"updatedAt should be present after an edit: {edited}"
    units = json.loads(request("/api/measurement-units", token=token))
    assert any(unit["code"] == "PACKAGE" for unit in units["items"]), "PACKAGE unit is missing"

    reading = json.loads(request("/api/capture/label-readings", "POST", {
        "kind": "SHELF_LABEL",
        "lines": [
            {"text": "CAFE PILAO TRAD 500G", "box": {"left": 10, "top": 8, "width": 300, "height": 18}},
            {"text": "R$ 13,90", "box": {"left": 90, "top": 40, "width": 140, "height": 44}},
            {"text": "R$ 27,80/KG", "box": {"left": 10, "top": 96, "width": 200, "height": 14}},
        ],
    }, token=token))
    selected = [price for price in reading["prices"] if price["selected"]]
    assert selected and selected[0]["amount"] == "13.90", f"Unexpected label reading: {reading}"
    assert reading["priceConsistency"] == "MATCHES", f"Unexpected label check: {reading}"

    produce = json.loads(request("/api/capture/produce", token=token))
    mandioca = next(item for item in produce["items"] if item["slug"] == "mandioca")
    assert "macaxeira" in mandioca["aliases"], f"Produce synonyms missing: {mandioca}"
    sign = json.loads(request("/api/capture/label-readings", "POST", {
        "kind": "AUTO",
        "lines": [{"text": "TOMATE ITALIANO R$ 7,49 KG",
                   "box": {"left": 10, "top": 0, "width": 300, "height": 30}}],
    }, token=token))
    assert sign["kind"] == "PRODUCE_SIGN", f"Sign not recognized: {sign}"
    assert sign["produceMatch"]["slug"] == "tomate-italiano", f"Unexpected produce match: {sign}"

    session = json.loads(request("/api/shopping-sessions", "POST", {"budgetAmount": "200.50"},
                                 token=token, expected=201))
    cart = json.loads(request(f"/api/shopping-sessions/{session['id']}/cart-items", "POST", {
        "name": "Café torrado e moído",
        "brand": "Pilão",
        "packageContent": {"quantity": "500", "unit": "G"},
        "quantity": "4",
        "unit": "PACKAGE",
        "priceAmount": selected[0]["amount"],
        "entryMethod": "SHELF_LABEL",
        "priceSource": "SHELF_LABEL",
    }, token=token, expected=201))
    line = cart["items"][0]
    assert line["entryMethod"] == "SHELF_LABEL" and line["priceSource"] == "SHELF_LABEL", line
    summary = cart["summary"]
    assert summary["totalAmount"] == "55.60", f"Unexpected cart total: {summary}"
    assert summary["remainingAmount"] == "144.90", f"Unexpected remaining budget: {summary}"
    assert cart["items"][0]["comparablePrice"] == {"amount": "27.80", "unit": "KG"}

    purchase = json.loads(request(f"/api/shopping-sessions/{session['id']}/complete", "POST",
                                  token=token, expected=201))
    assert purchase["totalAmount"] == "55.60", f"Unexpected purchase total: {purchase}"
    history = json.loads(request("/api/me/item-history?q=cafe", token=token))
    assert history["items"][0]["lastPrice"]["amount"] == "13.90", f"Unexpected history: {history}"


if __name__ == "__main__":
    try:
        main()
    except Exception as error:  # provide a concise CI failure message
        print(f"Compose API smoke test failed: {error}", file=sys.stderr)
        sys.exit(1)
