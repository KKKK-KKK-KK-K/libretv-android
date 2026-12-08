#!/usr/bin/env python3
"""把上游 LibreTV-App 的 Android 工程改成「看看 TV」。

用法：python3 tvtool/patch.py <android 工程目录>
"""
import json
import pathlib
import re
import sys

TOOL = pathlib.Path(__file__).resolve().parent
APP_ID = "com.dangruo.kankan.tv"
APP_NAME = "看看"
VERSION_CODE = 2024
VERSION_NAME = "2.0.24"

ICON_XML = """<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#E60012"
        android:pathData="M0,0 L108,0 L108,108 L0,108 Z" />
    <path
        android:fillColor="#FFFFFF"
        android:pathData="M40,24 L84,54 L40,84 Z" />
</vector>
"""


def main():
    if len(sys.argv) < 2:
        print("missing android project dir")
        return 2
    root = pathlib.Path(sys.argv[1])

    gradle = (root / "app" / "build.gradle").read_text(encoding="utf-8")
    gradle = re.sub(r"applicationId\s+'[^']*'", "applicationId '%s'" % APP_ID, gradle, count=1)
    gradle = re.sub(r"versionCode\s+\d+", "versionCode %d" % VERSION_CODE, gradle, count=1)
    gradle = re.sub(r"versionName\s+'[^']*'", "versionName '%s'" % VERSION_NAME, gradle, count=1)
    gradle = re.sub(
        r"resValue\s*'string',\s*'app_name',\s*'[^']*'",
        "resValue 'string', 'app_name', '%s'" % APP_NAME,
        gradle,
        count=1,
    )
    gradle = gradle.replace("keyAlias 'libretv-app'", "keyAlias 'kankan'")
    (root / "app" / "build.gradle").write_text(gradle, encoding="utf-8")

    for java in sorted((root / "app" / "src" / "main" / "java").rglob("*.java")):
        text = java.read_text(encoding="utf-8")
        if "静观 TV" not in text:
            continue
        java.write_text(text.replace("静观 TV", APP_NAME), encoding="utf-8")

    res = root / "app" / "src" / "main" / "res" / "drawable"
    (res / "ic_kankan.xml").write_text(ICON_XML, encoding="utf-8")
    manifest = root / "app" / "src" / "main" / "AndroidManifest.xml"
    manifest.write_text(
        manifest.read_text(encoding="utf-8").replace("@drawable/app_icon", "@drawable/ic_kankan"),
        encoding="utf-8",
    )
    banner = res / "tv_banner.xml"
    if banner.exists():
        banner.write_text(
            banner.read_text(encoding="utf-8").replace("@drawable/app_icon", "@drawable/ic_kankan"),
            encoding="utf-8",
        )

    sources_file = root / "app" / "src" / "main" / "assets" / "default-sources.json"
    try:
        existing = json.loads(sources_file.read_text(encoding="utf-8"))
    except Exception:
        existing = []
    ours = json.loads((TOOL / "sources-vod.json").read_text(encoding="utf-8"))
    have = {str(s.get("url", "")).rstrip("/") for s in existing}
    merged = [s for s in ours if s["url"].rstrip("/") not in have] + existing
    sources_file.write_text(json.dumps(merged, ensure_ascii=False, indent=2), encoding="utf-8")

    print("patched: id=%s name=%s ver=%s(%d) sources=%d" % (
        APP_ID, APP_NAME, VERSION_NAME, VERSION_CODE, len(merged)))
    return 0


if __name__ == "__main__":
    sys.exit(main())
