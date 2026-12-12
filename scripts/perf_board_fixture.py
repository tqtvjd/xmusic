#!/usr/bin/env python3
"""为 XMusic 隔离包生成固定 300 首曲目的排行榜缓存。"""

import argparse
import hashlib
import json
from pathlib import Path
import time
import xml.etree.ElementTree as ET


BOARD_KEY = "wy_19723756"
TRACK_COUNT = 300


def generate(saved_at_ms):
    tracks = [
        {
            "id": f"synthetic-board-{index:03d}",
            "songMid": f"synthetic-board-{index:03d}",
            "name": f"合成榜单 {index:03d}",
            "artist": f"合成歌手 {(index - 1) % 20 + 1:02d}",
            "album": f"合成专辑 {(index - 1) % 8 + 1:02d}",
            "durationMs": 180_000 + index * 1_000,
            "platform": "WY",
        }
        for index in range(1, TRACK_COUNT + 1)
    ]
    rows = json.dumps(tracks, ensure_ascii=False, separators=(",", ":"))
    entry = f'{{"savedAt":{saved_at_ms},"items":{rows}}}'
    root = ET.Element("map")
    ET.SubElement(root, "string", name=BOARD_KEY).text = entry
    return root, hashlib.sha256(rows.encode("utf-8")).hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("output", type=Path, help="xmusic_leaderboard_cache.xml 的本地输出路径")
    parser.add_argument("--saved-at-ms", type=int, help="隔离设备的 Unix 时间戳，单位毫秒")
    args = parser.parse_args()
    saved_at_ms = args.saved_at_ms if args.saved_at_ms is not None else time.time_ns() // 1_000_000
    if saved_at_ms <= 0:
        parser.error("缓存时刻必须是正整数 Unix 毫秒")
    root, digest = generate(saved_at_ms)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    ET.ElementTree(root).write(args.output, encoding="utf-8", xml_declaration=True)
    print(f"已生成 {TRACK_COUNT} 首合成曲目，内容 SHA-256 为 {digest}")


if __name__ == "__main__":
    main()
