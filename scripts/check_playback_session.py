#!/usr/bin/env python3
"""校验隔离测试包的 Android 媒体会话快照。"""

import argparse
import json
from pathlib import Path
import re
import sys


PACKAGE_LINE = re.compile(r"^([ \t]*)package=(\S+)[ \t]*$", re.MULTILINE)
STATE_LINE = re.compile(r"state=PlaybackState\s*\{\s*state=(?:[A-Z_]+\()?([0-9]+)\)?,\s*position=(-?\d+)")
DESCRIPTION_LINE = re.compile(r"^\s*metadata:.*?\bdescription=(.+)$", re.MULTILINE)
STATES = {"none": 0, "stopped": 1, "paused": 2, "playing": 3, "buffering": 6, "error": 7}


def read_sessions(dump, package):
    sessions = []
    markers = list(PACKAGE_LINE.finditer(dump))
    for i, marker in enumerate(markers):
        if marker[2] != package:
            continue
        end = markers[i + 1].start() if i + 1 < len(markers) else len(dump)
        block = dump[marker.end():end]
        # 进入外层的下一个会话时立即截断，避免后者在 package 行前的字段串入。
        block = re.split(r"\n[ \t]{0," + str(max(0, len(marker[1]) - 1)) + r"}\S", block, maxsplit=1)[0]
        state = STATE_LINE.search(block)
        description = DESCRIPTION_LINE.search(block)
        sessions.append({
            "state": int(state[1]) if state else None,
            "position_ms": int(state[2]) if state else None,
            "description": description[1].strip() if description else None,
        })
    return sessions


def matches(sessions, *, track, state, min_ms, max_ms):
    return [
        session for session in sessions
        if session["state"] is not None
        and (track is None or session["description"] == track or
            (session["description"] or "").startswith(f"{track}, "))
        and (state is None or session["state"] == STATES[state])
        and (min_ms is None or session["position_ms"] >= min_ms)
        and (max_ms is None or session["position_ms"] <= max_ms)
    ]


def self_test():
    dump = """Media session stack:
    session0:
      package=com.xmusic.app.sessionverify
      state=PlaybackState {state=2, position=38019, buffered position=0}
      metadata:size=6, description=播控合成音 B, 本地验收, null

    session1:
      package=com.xmusic.app.other
      state=PlaybackState {state=3, position=0, buffered position=0}
      metadata:size=6, description=播控合成音 C, 本地验收, null

    session2:
      package=com.xmusic.app.sessionverify.elsewhere
      state=PlaybackState {state=3, position=38100, buffered position=0}
      metadata:size=6, description=播控合成音 B, 本地验收, null
"""
    sessions = read_sessions(dump, "com.xmusic.app.sessionverify")
    assert len(sessions) == 1
    assert matches(sessions, track="播控合成音 B", state="paused", min_ms=38000, max_ms=39000)
    assert not matches(sessions, track="播控合成音 B", state="playing", min_ms=None, max_ms=None)
    assert not matches(sessions, track="播控合成音", state="paused", min_ms=None, max_ms=None)
    assert not matches(sessions, track=None, state=None, min_ms=39000, max_ms=None)
    assert not read_sessions(dump, "com.xmusic.app")
    empty_state = read_sessions("      package=com.xmusic.app.sessionverify\n      state=null", "com.xmusic.app.sessionverify")
    assert len(empty_state) == 1
    assert not matches(empty_state, track=None, state=None, min_ms=None, max_ms=None)
    named_states = read_sessions(dump.replace("state=2,", "state=PAUSED(2),"), "com.xmusic.app.sessionverify")
    assert named_states == sessions
    print("媒体会话合成回归通过。")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("dump", type=Path, nargs="?")
    parser.add_argument("--self-test", action="store_true")
    parser.add_argument("--package", default="com.xmusic.app.sessionverify")
    parser.add_argument("--track")
    parser.add_argument("--state", choices=STATES)
    parser.add_argument("--min-ms", type=int)
    parser.add_argument("--max-ms", type=int)
    parser.add_argument("--absent", action="store_true", help="要求当前系统没有该包的媒体会话")
    args = parser.parse_args()
    if args.self_test:
        self_test()
        return 0
    if not args.dump:
        parser.error("请提供 adb shell dumpsys media_session 的输出文件")
    bounds = (args.min_ms, args.max_ms)
    if None not in bounds and args.min_ms > args.max_ms:
        parser.error("断点下限不得大于上限")
    if args.absent and any(value is not None for value in (args.track, args.state, *bounds)):
        parser.error("--absent 不能与具体会话断言同时使用")
    raw = args.dump.read_bytes()
    encoding = "utf-16" if raw.startswith((b"\xff\xfe", b"\xfe\xff")) else "utf-8-sig"
    dump = raw.decode(encoding).replace("\r\n", "\n")
    if not PACKAGE_LINE.search(dump) and "MEDIA SESSION SERVICE" not in dump.upper():
        parser.error("输出中没有媒体会话字段或系统服务头，无法判定")
    sessions = read_sessions(dump, args.package)
    matched = matches(sessions, track=args.track, state=args.state, min_ms=args.min_ms, max_ms=args.max_ms)
    passed = not sessions if args.absent else len(sessions) == len(matched) == 1
    print(json.dumps({"通过": passed, "包名": args.package, "会话": sessions}, ensure_ascii=False))
    return 0 if passed else 1


if __name__ == "__main__":
    sys.exit(main())
