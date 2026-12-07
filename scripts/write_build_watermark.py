#!/usr/bin/env python3
"""Stamp the current commit watermark without mutating iOS commonMain caches."""
import argparse
import pathlib
import plistlib
import subprocess

ROOT = pathlib.Path(__file__).resolve().parent.parent
JVM_TARGET = ROOT / "shared/src/jvmSharedMain/kotlin/com/metrolist/shared/BuildWatermark.jvm.kt"


def resolve_short_sha() -> str:
    try:
        return subprocess.check_output(["git", "rev-parse", "--short", "HEAD"], cwd=ROOT, text=True).strip()
    except Exception:
        return "unknown"


def stamp_plist(plist_path: pathlib.Path, sha: str) -> None:
    data = plistlib.loads(plist_path.read_bytes())
    data["MetrolistBuildWatermark"] = sha
    plist_path.write_bytes(plistlib.dumps(data))
    print(f"Stamped MetrolistBuildWatermark={sha} in {plist_path}")


def stamp_jvm_kotlin(sha: str) -> None:
    JVM_TARGET.write_text(
        "package com.metrolist.shared\n"
        "\n"
        "/**\n"
        " * Short commit the running binary was built from. Overwritten at CI build time by\n"
        " * scripts/write_build_watermark.py so a screenshot can prove which package is installed.\n"
        " */\n"
        f'private const val JVM_BUILD_WATERMARK: String = "{sha}"\n'
        "\n"
        "internal actual fun buildWatermark(): String = JVM_BUILD_WATERMARK\n",
        encoding="utf-8",
    )
    print(f"Stamped JVM_BUILD_WATERMARK={sha}")


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--plist", type=pathlib.Path, help="Stamp MetrolistBuildWatermark into an Info.plist file")
    parser.add_argument("--sha", type=str, help="Override commit watermark string")
    args = parser.parse_args()
    sha = (args.sha or resolve_short_sha()).strip() or "unknown"
    if args.plist is not None:
        stamp_plist(args.plist, sha)
    else:
        stamp_jvm_kotlin(sha)


if __name__ == "__main__":
    main()
