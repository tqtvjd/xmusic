"""依据 Gradle 产物和已签名 APK 生成 GitHub Release 版本清单。"""
import hashlib
import json
import os
import subprocess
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
# 保留旧客户端字段。新客户端直接验签原始 UTF-8 正文，无需跨语言重建 JSON。
payload = json.dumps(manifest, ensure_ascii=False, separators=(",", ":"))
signer = Path(__file__).with_name("SignManifest.java")
signature = subprocess.check_output(["java", "-Dfile.encoding=UTF-8", str(signer)], input=payload.encode())
manifest.update(signedPayload=payload, signature=signature.decode("ascii"))
data = json.dumps(manifest, ensure_ascii=False, indent=2).encode()
if len(data) > 65536 or not signature:
    raise ValueError("版本清单过大或无签名，停止发布")
Path("update.json").write_bytes(data)
