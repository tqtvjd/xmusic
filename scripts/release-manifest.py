"""依据 Gradle 产物和已签名 APK 生成 GitHub Release 版本清单。"""
import hashlib
import json
import os
import sys
from pathlib import Path

apk, notes = map(Path, sys.argv[1:])
output = Path("composeApp/build/outputs/apk/release/output-metadata.json")
artifact, = json.loads(output.read_text(encoding="utf-8"))["elements"]
tag = os.environ["GITHUB_REF_NAME"]
if tag != "v" + artifact["versionName"] or apk.name != f"xmusic-{tag}-arm64-v8a.apk":
    raise ValueError("发布标签、APK 文件名与构建版本不匹配")
repo = os.environ["GITHUB_REPOSITORY"]
manifest = {
    "versionName": artifact["versionName"],
    "versionCode": artifact["versionCode"],
    "channel": "preview" if "-" in tag else "stable",
    "changelog": notes.read_text(encoding="utf-8").strip()[:4000],
    "apk": {
        "abi": "arm64-v8a",
        "url": f"https://github.com/{repo}/releases/download/{tag}/{apk.name}",
        "size": apk.stat().st_size,
        "sha256": hashlib.sha256(apk.read_bytes()).hexdigest(),
    },
}
Path("update.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8")
