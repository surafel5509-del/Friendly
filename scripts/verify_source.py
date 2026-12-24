#!/usr/bin/env python3
"""Cheap offline checks; Gradle and real-device tests remain required."""
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
errors = []
required = [
    "app/src/main/AndroidManifest.xml",
    "app/src/main/java/app/friendly/FriendlyApplication.kt",
    "app/src/main/java/app/friendly/vpn/WireGuardConnectionManager.kt",
    "app/src/main/java/app/friendly/data/PairingRepository.kt",
    "supabase/migrations/20261224000000_friendly.sql",
    "supabase/migrations/20261224000003_least_privilege.sql",
]
for name in required:
    if not (ROOT / name).is_file():
        errors.append(f"missing {name}")

for path in (ROOT / "app/src/main").rglob("*.xml"):
    try:
        ET.parse(path)
    except ET.ParseError as exc:
        errors.append(f"invalid XML {path.relative_to(ROOT)}: {exc}")


def code_only(text: str) -> str:
    """Remove Kotlin strings/chars/comments while preserving code delimiters."""
    out = []
    i = 0
    state = "code"
    while i < len(text):
        c = text[i]
        n = text[i + 1] if i + 1 < len(text) else ""
        if state == "code":
            if c == '"': state = "string"; out.append(" ")
            elif c == "'": state = "char"; out.append(" ")
            elif c == "/" and n == "/": state = "line"; out.extend("  "); i += 1
            elif c == "/" and n == "*": state = "block"; out.extend("  "); i += 1
            else: out.append(c)
        elif state == "string":
            if c == "\\": out.extend("  "); i += 1
            elif c == '"': state = "code"; out.append(" ")
            else: out.append("\n" if c == "\n" else " ")
        elif state == "char":
            if c == "\\": out.extend("  "); i += 1
            elif c == "'": state = "code"; out.append(" ")
            else: out.append("\n" if c == "\n" else " ")
        elif state == "line":
            if c == "\n": state = "code"; out.append("\n")
            else: out.append(" ")
        elif state == "block":
            if c == "*" and n == "/": state = "code"; out.extend("  "); i += 1
            else: out.append("\n" if c == "\n" else " ")
        i += 1
    return "".join(out)


for path in (ROOT / "app/src").rglob("*.kt"):
    text = path.read_text()
    stripped = code_only(text)
    for left, right in [("{", "}"), ("(", ")"), ("[", "]")]:
        if stripped.count(left) != stripped.count(right):
            errors.append(f"unbalanced {left}{right} in {path.relative_to(ROOT)}")
    if re.search(r'(?i)service[_-]?role(?:_key)?\s*[:=]\s*["\'][A-Za-z0-9_-]{16,}', text):
        errors.append(f"possible embedded service-role credential: {path.relative_to(ROOT)}")

sql = (ROOT / "supabase/migrations/20261224000000_friendly.sql").read_text()
for table in ["friendly_profiles", "friendly_devices", "friendly_pairing_sessions", "friendly_connection_sessions", "friendly_usage_events"]:
    if f"alter table public.{table} enable row level security" not in sql:
        errors.append(f"RLS missing for {table}")
if re.search(r'(?i)service_role\s*[:=]\s*["\'][A-Za-z0-9_-]{16,}', sql):
    errors.append("possible embedded service-role credential in migration")

if errors:
    print("\n".join(errors), file=sys.stderr)
    sys.exit(1)
print(f"Offline source checks passed ({len(list((ROOT / 'app/src').rglob('*.kt')))} Kotlin files).")
print("Not run: Gradle compilation, Android lint, Supabase integration, or physical-device tests.")
