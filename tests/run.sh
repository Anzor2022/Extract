#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
tmp="$(mktemp -d "$PWD/.test.XXXXXXXX")"
trap 'rm -rf "$tmp"' EXIT
if command -v javac >/dev/null 2>&1; then compiler=(javac); else compiler=(java -m jdk.compiler/com.sun.tools.javac.Main); fi
"${compiler[@]}" -d "$tmp" app/src/main/java/ru/swipecontrol/apkextractor/ZipExport.java tests/ZipExportTest.java
java -cp "$tmp" ZipExportTest
python3 - <<'PY'
from pathlib import Path
import xml.etree.ElementTree as ET
src=Path("app/src/main")
for p in src.rglob("*.xml"): ET.parse(p)
manifest=ET.parse(src/"AndroidManifest.xml").getroot()
key="{http://schemas.android.com/apk/res/android}name"
assert [p.get(key) for p in manifest.findall("uses-permission")]==["android.permission.QUERY_ALL_PACKAGES"]
app=manifest.find("application")
for tag in ("service","receiver","provider"): assert not app.findall(tag),tag
for file in src.rglob("*.java"):
    assert not any(x in file.read_text() for x in ("AccessibilityService","dispatchTouchEvent","Runtime.getRuntime","ProcessBuilder","getDataDir(","openConnection("))
print("PASS: no accessibility service, touch interception, root or network permissions")
PY
