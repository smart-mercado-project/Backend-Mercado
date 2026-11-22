#!/usr/bin/env python3
"""Seeds ~15 backdated purchases over 6 months for the local demo user (not a Flyway migration)."""

import os
import subprocess
import sys
from pathlib import Path

ROOT_DIR = Path(__file__).resolve().parents[1]
SQL_FILE = Path(__file__).resolve().parent / "seed-demo-purchases.sql"


def configured_value(name, default):
    if name in os.environ:
        return os.environ[name]
    env_file = ROOT_DIR / ".env"
    try:
        lines = env_file.read_text(encoding="utf-8").splitlines()
    except OSError:
        return default
    for line in lines:
        key, separator, value = line.partition("=")
        if separator and key.strip() == name:
            return value.strip().strip("\"'")
    return default


def main():
    db_user = configured_value("DB_USER", "backend")
    db_name = configured_value("DB_NAME", "backend_dev")
    seed_email = configured_value("SEED_USER_EMAIL", "developer@example.test")

    sql = f"SET mercado.seed_email = '{seed_email}';\n" + SQL_FILE.read_text(encoding="utf-8")
    cmd = [
        "docker",
        "compose",
        "exec",
        "-T",
        "database",
        "psql",
        "-v",
        "ON_ERROR_STOP=1",
        "-U",
        db_user,
        "-d",
        db_name,
    ]
    result = subprocess.run(cmd, input=sql, text=True, cwd=ROOT_DIR, capture_output=True)
    if result.returncode != 0:
        print(result.stderr or result.stdout, file=sys.stderr)
        sys.exit(result.returncode)

    print(f"Seeded 15 backdated demo purchases over 6 months for '{seed_email}'.")


if __name__ == "__main__":
    main()
