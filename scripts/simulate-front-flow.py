#!/usr/bin/env python3
"""Replays the app's purchase flow against a running API, screen by screen.

Each step sends the requests the Mercadô app would send for one prototype screen and prints what
that screen would render. Real barcodes exercise the Open Facts adapter, so start the API with
CATALOG_PROVIDER=open-facts; with the local catalog only, scans fall back to manual entry.

Usage: BASE_URL=http://localhost:18080 python3 scripts/simulate-front-flow.py
"""

import json
import os
import sys
import time
import urllib.error
import urllib.parse
import urllib.request

BASE_URL = os.getenv("BASE_URL", "http://localhost:18080")

# Real products sold in Brazil, from four Open Facts databases.
SCANS = [
    ("7896089012019", "Open Food Facts: coffee 500 g"),
    ("7891000100103", "Open Food Facts: condensed milk 395 g"),
    ("7891022100372", "Open Products Facts: dish detergent 500 ml"),
    ("7898242036214", "Open Pet Food Facts: cat food 1.5 kg"),
]


def call(method, path, body=None, token=None):
    headers = {"Accept": "application/json"}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    if token:
        headers["Authorization"] = f"Bearer {token}"
    request = urllib.request.Request(f"{BASE_URL}{path}", data=data, headers=headers, method=method)
    started = time.monotonic()
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            status, payload = response.status, response.read()
    except urllib.error.HTTPError as error:
        status, payload = error.code, error.read()
    elapsed = (time.monotonic() - started) * 1000
    print(f"    {method} {path} -> {status} ({elapsed:.0f} ms)")
    return status, json.loads(payload) if payload else None


def expect(condition, message):
    if not condition:
        raise AssertionError(message)


def brl(amount):
    if amount is None:
        return "-"
    whole, cents = f"{float(amount):,.2f}".split(".")
    return f"R$ {whole.replace(',', '.')},{cents}"


def screen(title):
    print(f"\n== {title}")


def render_header(session):
    summary = session["summary"]
    remaining = summary.get("remainingAmount")
    used = summary.get("budgetUsedPercent")
    print(f"    Compra atual {brl(summary['totalAmount'])} | Restante {brl(remaining)}"
          f" | {used if used is not None else '-'}% usado | over budget: {summary['overBudget']}"
          f" | {summary['itemCount']} itens")


def main():
    screen("Login (register a demo shopper)")
    status, tokens = call("POST", "/api/authentication/register", {
        "email": f"front-sim-{time.time_ns()}@example.test",
        "password": "front-simulation-password",
    })
    expect(status == 201, "registration failed")
    token = tokens["accessToken"]

    screen("Purchase tab: decide between setup and current purchase")
    status, _ = call("GET", "/api/shopping-sessions/active", token=token)
    expect(status == 404, "a new shopper should have no active session")
    print("    -> no active session: open 'Nova compra'")
    status, units = call("GET", "/api/measurement-units", token=token)
    print("    unit picker:", ", ".join(unit["code"] for unit in units["items"]))

    screen("Container: Nova compra (teto R$ 200,50, sem lista)")
    status, session = call("POST", "/api/shopping-sessions", {"budgetAmount": "200.50"}, token)
    expect(status == 201, "could not start a session")
    base = f"/api/shopping-sessions/{session['id']}"
    render_header(session)

    added = []
    for barcode, label in SCANS:
        screen(f"Container-5: scan {barcode} ({label})")
        status, lookup = call("GET", f"/api/catalog/lookup?barcode={barcode}", token=token)
        expect(status == 200, "lookup must never fail")
        if lookup["found"]:
            sku = lookup["sku"]
            content = sku.get("packageContent")
            source = sku.get("source", {}).get("displayName", "cadastrado por usuários")
            category = sku.get("category", {}).get("path", "sem categoria")
            print(f"    form prefilled: {sku['name']} | {sku.get('brand')} | "
                  f"{content['quantity'] + ' ' + content['unit'] if content else 'sem conteúdo'} | "
                  f"{category} | Dados: {source}")
            expect("price" not in json.dumps(lookup).lower(), "a lookup must never carry a price")
            body = {"skuId": sku["id"], "quantity": "1", "unit": "PACKAGE", "priceAmount": "9.90"}
        else:
            print("    not found -> manual entry with the barcode")
            body = {"barcode": barcode, "name": label, "quantity": "1", "unit": "PACKAGE",
                    "priceAmount": "9.90"}
        status, session = call("POST", f"{base}/cart-items", body, token)
        expect(status == 201, f"could not add {barcode}")
        added.append(session["items"][-1])
        render_header(session)

    screen("Container-5: second scan of the same coffee is answered locally")
    status, again = call("GET", f"/api/catalog/lookup?barcode={SCANS[0][0]}", token=token)
    expect(again["found"] == (added[0].get("skuId") is not None), "local answer should match")

    screen("Container-5: unknown barcode -> manual entry registers a shared product")
    unknown = "789" + str(time.time_ns())[-9:]
    unknown += str((10 - sum(int(d) * (3 if i % 2 == 0 else 1)
                             for i, d in enumerate(reversed(unknown))) % 10) % 10)
    status, lookup = call("GET", f"/api/catalog/lookup?barcode={unknown}", token=token)
    expect(status == 200 and not lookup["found"], "an unknown code is a normal not-found")
    status, session = call("POST", f"{base}/cart-items", {
        "barcode": unknown, "name": "Biscoito da padaria", "brand": "Local",
        "packageContent": {"quantity": "200", "unit": "G"},
        "quantity": "2", "unit": "PACKAGE", "priceAmount": "4.50"}, token)
    expect(session["items"][-1]["contributedByShoppers"], "manual product should be shopper-contributed")
    render_header(session)

    screen("Container-3: manual coffee 4 x R$ 13,90 (500 g) and loose tomatoes 1,2 kg")
    status, session = call("POST", f"{base}/cart-items", {
        "name": "Café torrado e moído", "brand": "Melitta", "variant": "Tradicional",
        "packageContent": {"quantity": "500", "unit": "G"},
        "quantity": "4", "unit": "PACKAGE", "priceAmount": "13.90"}, token)
    melitta = session["items"][-1]
    expect(melitta["lineTotal"] == "55.60", "4 x 13.90 must be 55.60")
    expect(melitta["comparablePrice"] == {"amount": "27.80", "unit": "KG"}, "27.80/kg expected")
    print(f"    card: {melitta['name']} {melitta['brand']} 500 g x4 = {brl(melitta['lineTotal'])}"
          f" ({brl(melitta['comparablePrice']['amount'])}/kg)")
    status, session = call("POST", f"{base}/cart-items", {
        "name": "Tomate", "quantity": "1.2", "unit": "KG", "priceAmount": "7.50"}, token)
    expect(session["items"][-1]["lineTotal"] == "9.00", "1.2 kg x 7.50 must be 9.00")
    render_header(session)

    screen("Container-1: Editar (3 pacotes) e Remover (tomate)")
    status, session = call("PATCH", f"{base}/cart-items/{melitta['id']}", {"quantity": "3"}, token)
    tomato = session["items"][-1]
    status, session = call("DELETE", f"{base}/cart-items/{tomato['id']}", token=token)
    status, retried = call("DELETE", f"{base}/cart-items/{tomato['id']}", token=token)
    expect(status == 200, "a retried DELETE must succeed")
    render_header(session)

    screen("Container-7: Comparar -> escolher café 1 kg por R$ 25,00")
    status, session = call("POST", f"{base}/cart-items/{melitta['id']}/substitutions", {
        "replacement": {"name": "Café torrado e moído", "brand": "Melitta",
                        "packageContent": {"quantity": "1", "unit": "KG"},
                        "quantity": "1", "unit": "PACKAGE", "priceAmount": "25.00"}}, token)
    expect(status == 201, "substitution failed")
    substitution = session["substitutions"][-1]
    print(f"    estimated difference at decision time: {brl(substitution['estimatedSavingsAmount'])}")
    render_header(session)

    screen("Budget change: remove the ceiling, then set it back")
    status, session = call("PATCH", base, {"budgetAmount": None}, token)
    expect("budgetAmount" not in session, "null must remove the budget")
    render_header(session)
    status, session = call("PATCH", base, {"budgetAmount": "200.50"}, token)
    render_header(session)

    screen("Container-2: Conferir e finalizar")
    status, review = call("GET", base, token=token)
    for item in review["items"]:
        print(f"    {item['quantity']} x {item['name']} ({item.get('brand') or '-'}) "
              f"{brl(item['priceAmount'])}/{item['priceUnit'].lower()} = {brl(item['lineTotal'])}")
    render_header(review)
    status, purchase = call("POST", f"{base}/complete", token=token)
    expect(status == 201, "completion failed")
    expect(purchase["totalAmount"] == review["summary"]["totalAmount"], "purchase total must match review")
    status, again = call("POST", f"{base}/complete", token=token)
    expect(status == 200 and again["id"] == purchase["id"], "completion must be idempotent")

    screen("Container-6: Compra concluída")
    print(f"    Valor final registrado {brl(purchase['totalAmount'])} | Teto {brl(purchase.get('budgetAmount'))}"
          f" | Restante do teto {brl(purchase.get('remainingAmount'))} | {purchase['lineCount']} produtos"
          f" | {purchase['completedAt']}")

    screen("Next trip, Container-4: Pesquisar itens anteriores")
    status, _ = call("POST", "/api/shopping-sessions", {}, token)
    status, history = call("GET", "/api/me/item-history?sort=frequent&limit=5", token=token)
    for item in history["items"]:
        price = item["lastPrice"]
        print(f"    {item['name']} | {item.get('brand') or '-'} | último preço {brl(price['amount'])}"
              f"/{price['unit'].lower()} em {price['observedAt'][:10]} | {item['timesPurchased']}x")
    status, page = call("GET", "/api/purchases", token=token)
    expect(page["total"] == 1, "one purchase expected")
    print("\nFront-end flow simulation passed.")


if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        print(f"\nFront-end flow simulation failed: {error}", file=sys.stderr)
        sys.exit(1)
