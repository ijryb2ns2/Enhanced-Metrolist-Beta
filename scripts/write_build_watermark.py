#!/usr/bin/env python3
"""Stamp the current commit into BuildWatermark.kt so the running app can show what it was built from."""
import pathlib
import subprocess

ROOT = pathlib.Path(__file__).resolve().parent.parent
TARGET = ROOT / "shared/src/commonMain/kotlin/com/metrolist/shared/BuildWatermark.kt"
try:
    sha = subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, text=True).strip()
except Exception:
    sha = "unknown"
TARGET.write_text(
    "package com.metrolist.shared\n"
    "\n"
    "/**\n"
    " * Short commit the running binary was built from. Overwritten at CI build time by\n"
    " * scripts/write_build_watermark.py so a screenshot can prove which package is installed.\n"
    " */\n"
    f'internal const val BUILD_WATERMARK: String = "{sha}"\n',
    encoding="utf-8",
)
print(f"Stamped BUILD_WATERMARK={sha}")
