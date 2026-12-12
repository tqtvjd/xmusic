#!/usr/bin/env python3
"""用指定 Android 测试设备采集 XMusic 的 ADB 性能代理指标。"""

import argparse
import json
from pathlib import Path
import re
import subprocess
import sys
import time
from unittest.mock import Mock
import xml.etree.ElementTree as ET

from check_playback_session import matches, read_sessions


class SampleFailure(Exception):
    """保存可以写入脱敏样本的失败原因。"""


def adb(executable, serial, *args):
    try:
        result = subprocess.run(
            [executable, "-s", serial, *args], check=False,
            capture_output=True, text=True, encoding="utf-8", errors="replace", timeout=45,
        )
    except subprocess.TimeoutExpired as error:
        raise SampleFailure("adb_timeout") from error
    if result.returncode:
        raise SampleFailure("adb_failed")
    return result.stdout


def startup_measurement(shell, activity):
    output = shell("am", "start", "-S", "-W", "-n", activity)
    total = re.findall(r"^TotalTime:[ \t]*(\d+)[ \t]*$", output, re.MULTILINE)
    if not re.search(r"^Status:[ \t]*ok[ \t]*$", output, re.MULTILINE) or len(total) != 1:
        raise SampleFailure("startup_timing_unavailable")
    if int(total[0]) <= 0:
        raise SampleFailure("startup_no_drawing_time")
    return {"value": int(total[0])}


def scroll_measurement(shell, package, swipe, repeat, settle):
    shell("dumpsys", "gfxinfo", package, "reset")
    for _ in range(repeat):
        shell("input", "swipe", *map(str, swipe))
        time.sleep(settle)
    output = shell("dumpsys", "gfxinfo", package)
    frames = re.findall(r"^Total frames rendered:[ \t]*(\d+)[ \t]*$", output, re.MULTILINE)
    janky = re.findall(r"^Janky frames:[ \t]*(\d+)(?:[ \t]+\([^\n]*\))?[ \t]*$", output, re.MULTILINE)
    if len(frames) != 1 or len(janky) != 1:
        raise SampleFailure("gfxinfo_single_summary_unavailable")
    frames, janky = int(frames[0]), int(janky[0])
    if not 0 <= janky <= frames or frames == 0:
        raise SampleFailure("gfxinfo_invalid_frames")
    return {"frames": frames, "janky": janky}


def prepare_synthetic_board(shell, package, activity, tab, settle, reset_tab=None):
    if reset_tab is None:
        shell("am", "start", "-S", "-W", "-n", activity)
    else:
        shell("input", "tap", *map(str, reset_tab))
    time.sleep(settle)
    shell("input", "tap", *map(str, tab))
    time.sleep(settle)
    path = "/data/local/tmp/xmusic-perf-board-ui.xml"
    shell("rm", "-f", path)
    try:
        try:
            shell("uiautomator", "dump", "--compressed", path)
            output = shell("cat", path)
            root = ET.fromstring(output)
        except (SampleFailure, ET.ParseError) as error:
            raise SampleFailure("board_ui_dump_unavailable") from error
        labels = [
            label
            for node in root.iter("node")
            if node.get("package") == package
            for label in (node.get("text", ""), node.get("content-desc", ""))
        ]
        if not any(re.search(r"合成榜单 001(?!\d)", text) for text in labels) or not any(
            "300 首" in text for text in labels
        ):
            raise SampleFailure("board_fixture_not_visible_at_top")
    finally:
        shell("rm", "-f", path)
    # 将页面与系统 UI 扫描产生的绘制隔离在正式帧统计之前。
    time.sleep(settle)


def target_is_foreground(shell, package):
    activity = shell("dumpsys", "activity", "activities")
    return bool(re.search(
        rf"^\s*(?:mResumedActivity|topResumedActivity)\s*[:=].*\s{re.escape(package)}/",
        activity, re.MULTILINE,
    ))


def session_has_state(shell, package, track, state):
    sessions = read_sessions(shell("dumpsys", "media_session"), package)
    return len(sessions) == 1 and bool(matches(
        sessions, track=track, state=state, min_ms=None, max_ms=None,
    ))


def wait_for_session(shell, package, track, state, timeout, poll_interval):
    deadline = time.monotonic_ns() + int(timeout * 1_000_000_000)
    while time.monotonic_ns() <= deadline:
        if session_has_state(shell, package, track, state):
            observed = time.monotonic_ns()
            if observed <= deadline:
                return observed
            break
        time.sleep(poll_interval)
    raise SampleFailure(f"playback_{state}_timeout")


def playback_measurement(shell, package, track, tap, timeout, poll_interval, settle):
    if not target_is_foreground(shell, package):
        raise SampleFailure("playback_target_not_foreground")
    if not session_has_state(shell, package, track, "paused"):
        raise SampleFailure("playback_target_not_paused")
    volume = shell("media", "volume", "--stream", "3", "--get")
    if not re.search(r"\bvolume is 0 in range\s*\[\s*0\s*\.\.\s*\d+\s*\]", volume):
        raise SampleFailure("playback_media_volume_not_zero")

    coordinates = tuple(map(str, tap))
    began = time.monotonic_ns()
    try:
        shell("input", "tap", *coordinates)
        observed = wait_for_session(shell, package, track, "playing", timeout, poll_interval)
        if not target_is_foreground(shell, package):
            raise SampleFailure("playback_target_left_foreground")
        shell("input", "tap", *coordinates)
        wait_for_session(shell, package, track, "paused", timeout, poll_interval)
    except SampleFailure:
        # 脚本仅允许作用于隔离模拟器包，状态意外时停止测试音频。
        shell("am", "force-stop", package)
        raise
    time.sleep(settle)
    return {"value": (observed - began) // 1_000_000}


def measure(group, run, operation):
    record = {**group, "run": run}
    try:
        return {**record, "status": "ok", **operation()}
    except SampleFailure as error:
        return {**record, "status": "failed", "reason": str(error)}


def self_test():
    shell = Mock(side_effect=["Status: ok\nTotalTime: 1234\nWaitTime: 1280\n", "Status: ok\nTotalTime: 0\n"])
    group = dict(evidence="synthetic", build="sample", device="fixture", scenario="cold",
                 metric="startup_displayed_ms", method="am-start-total-time")
    startup = lambda: startup_measurement(shell, "com.xmusic.test/com.xmusic.app.MainActivity")
    cold = [measure(group, run, startup) for run in (1, 2)]
    shell.assert_called_with("am", "start", "-S", "-W", "-n", "com.xmusic.test/com.xmusic.app.MainActivity")
    assert cold[0]["value"] == 1234 and cold[1]["reason"] == "startup_no_drawing_time"

    output = "Total frames rendered: 120\nJanky frames: 4 (3.33%)\nJanky frames (legacy): 9 (7.50%)\n"
    shell = Mock(side_effect=["", "", output, "", "", output * 2])
    group.update(scenario="long-board", metric="scroll_jank_pct", method="gfxinfo-summary")
    scroll = lambda: scroll_measurement(shell, "com.xmusic.test", (100, 500, 100, 200, 300), 1, 0)
    rolling = [measure(group, run, scroll) for run in (1, 2)]
    assert [call.args for call in shell.call_args_list[:3]] == [
        ("dumpsys", "gfxinfo", "com.xmusic.test", "reset"),
        ("input", "swipe", "100", "500", "100", "200", "300"),
        ("dumpsys", "gfxinfo", "com.xmusic.test"),
    ]
    assert (rolling[0]["frames"], rolling[0]["janky"]) == (120, 4)
    assert rolling[1]["reason"] == "gfxinfo_single_summary_unavailable"

    valid_board = (
        '<hierarchy><node package="com.xmusic.test" text="合成榜单 001" />'
        '<node package="com.xmusic.test" text="日更 · 300 首" /></hierarchy>'
    )
    invalid_board = valid_board.replace("合成榜单 001", "合成榜单 095")
    shell = Mock(side_effect=["", "", "", "", valid_board, "", "", "", "", "", invalid_board, ""])
    board = lambda: prepare_synthetic_board(
        shell, "com.xmusic.test", "com.xmusic.test/com.xmusic.app.MainActivity", (220, 1200), 0,
    )
    board()
    rejected = measure(group, 3, board)
    assert rejected["reason"] == "board_fixture_not_visible_at_top"
    shell = Mock(side_effect=["", "", "", "", valid_board, ""])
    prepare_synthetic_board(
        shell, "com.xmusic.test", "com.xmusic.test/com.xmusic.app.MainActivity", (220, 1200), 0, (640, 1200),
    )
    assert [call.args for call in shell.call_args_list[:2]] == [
        ("input", "tap", "640", "1200"), ("input", "tap", "220", "1200"),
    ]

    package = "com.xmusic.app.sessionverify"
    active = f"  mResumedActivity: ActivityRecord{{test u0 {package}/MainActivity}}"
    paused = f"""    session:
      package={package}
      state=PlaybackState {{state=2, position=38000, buffered position=0}}
      metadata:size=6, description=播控合成音 B, 本地验收, null
"""
    playing = paused.replace("state=2,", "state=PLAYING(3),")
    volume = "[v] volume is 0 in range [0..15]"
    shell = Mock(side_effect=[active, paused, volume, "", playing, active, "", paused])
    play = lambda: playback_measurement(shell, package, "播控合成音 B", (320, 1000), 1.0, 0.01, 0)
    group.update(scenario="synthetic-play-warm", metric="playback_start_ms", method="adb-media-session-poll")
    good_play = measure(group, 1, play)
    assert good_play["status"] == "ok" and good_play["value"] >= 0
    assert [call.args for call in shell.call_args_list if call.args[0] == "input"] == [
        ("input", "tap", "320", "1000"), ("input", "tap", "320", "1000"),
    ]
    shell = Mock(side_effect=[active, paused, volume.replace("volume is 0", "volume is 1")])
    refused_play = measure(group, 2, play)
    assert refused_play["reason"] == "playback_media_volume_not_zero"
    assert not any(call.args[0] == "input" for call in shell.call_args_list)
    shell = Mock(side_effect=[active, paused.replace("合成音 B", "合成音 C")])
    assert measure(group, 3, play)["reason"] == "playback_target_not_paused"
    assert not any(call.args[0] == "input" for call in shell.call_args_list)
    result = subprocess.run(
        [sys.executable, str(Path(__file__).with_name("perf_baseline.py")), "-"],
        input="\n".join(map(json.dumps, cold + rolling + [good_play, refused_play])),
        capture_output=True, text=True, check=True,
    )
    reports = json.loads(result.stdout)
    assert all(report["ok"] == report["failed"] == 1 for report in reports)
    print("合成 ADB 采集与汇总验收通过。")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", choices=("startup", "scroll", "play", "self-test"))
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", help="ADB 序列号，仅用于选设备")
    parser.add_argument("--device", help="写入样本的脱敏设备代号")
    parser.add_argument("--evidence", choices=("device", "emulator"))
    parser.add_argument("--build", help="关联安装包摘要的构建代号")
    parser.add_argument("--scenario", help="已锁定样本及环境的场景代号")
    parser.add_argument("--package", help="隔离测试包或指定候选包的包名")
    parser.add_argument("--activity", default="com.xmusic.app.MainActivity")
    parser.add_argument("--runs", type=int, default=20, help="冷启动、自动复位榜单或暖态起播的测量轮数")
    parser.add_argument("--start-run", type=int, default=1, help="样本起始轮次")
    parser.add_argument("--swipe", type=int, nargs=5, metavar=("X1", "Y1", "X2", "Y2", "MS"))
    parser.add_argument("--repeat-swipes", type=int, default=1)
    parser.add_argument("--settle", type=float, default=1.5, help="每次手势后的固定等待秒数")
    parser.add_argument("--board-tab", type=int, nargs=2, metavar=("X", "Y"),
                        help="批量滚动采样时，冷启并点击排行榜标签，每轮验证固定夹具置顶")
    parser.add_argument("--board-reset-tab", type=int, nargs=2, metavar=("X", "Y"),
                        help="已在主页面时，用另一个底部标签切出榜单再复位，省略则每轮冷启")
    parser.add_argument("--prepare-delay", type=float, default=2.0, help="冷启、切换榜单和节点检查后的静置秒数")
    parser.add_argument("--play-tap", type=int, nargs=2, metavar=("X", "Y"),
                        help="隔离模拟器播放页中，同一播放／暂停按钮的坐标")
    parser.add_argument("--play-track", help="媒体会话显示的合成曲目名")
    parser.add_argument("--play-timeout", type=float, default=8.0, help="等待播放或暂停状态的最长秒数")
    parser.add_argument("--play-poll", type=float, default=0.075, help="媒体会话读取间隔秒数")
    args = parser.parse_args()
    if args.mode == "self-test":
        self_test()
        return

    if not all((args.serial, args.device, args.evidence, args.build, args.scenario, args.package)):
        parser.error("采集时必须指定 --serial、--device、--evidence、--build、--scenario 和 --package")
    for identifier in (args.package, args.activity):
        if not re.fullmatch(r"[A-Za-z_][A-Za-z0-9_.]*", identifier):
            parser.error("包名或 Activity 名格式有误")
    if args.runs < 1 or args.start_run < 1:
        parser.error("轮数及起始轮次必须为正整数")
    if args.mode == "scroll" and (
        args.swipe is None or min(args.swipe[:4]) < 0 or args.swipe[4] <= 0
        or args.repeat_swipes < 1 or not 0 <= args.settle <= 30
    ):
        parser.error("滚动采集需要合法的手势坐标、时长、重复次数和等待秒数")
    if args.board_tab is not None and (
        args.mode != "scroll" or min(args.board_tab) < 0 or not 0 <= args.prepare_delay <= 30
    ):
        parser.error("排行榜自动复位仅用于滚动采集，需要合法的标签坐标及静置秒数")
    if args.board_reset_tab is not None and (
        args.board_tab is None or min(args.board_reset_tab) < 0 or args.board_reset_tab == args.board_tab
    ):
        parser.error("榜单暖态复位需要两个不同且合法的标签坐标")
    if args.mode == "play" and (
        not re.fullmatch(r"emulator-\d+", args.serial) or args.evidence != "emulator"
        or args.package != "com.xmusic.app.sessionverify"
        or args.play_tap is None or min(args.play_tap) < 0 or not args.play_track
        or not 0 < args.play_timeout <= 30 or not 0 < args.play_poll <= 1 or not 0 <= args.settle <= 30
    ):
        parser.error("起播代理只用于指定隔离模拟器包，需要播放坐标、合成曲名和合法的采样时间")

    def shell(*command):
        return adb(args.adb, args.serial, "shell", *command)

    group = dict(evidence=args.evidence, build=args.build, device=args.device, scenario=args.scenario)
    try:
        if not shell("pm", "path", args.package).startswith("package:"):
            parser.exit(1, "指定测试包未安装，未执行采集。\n")
        if args.mode == "startup":
            group.update(metric="startup_displayed_ms", method="am-start-total-time")

            def operation():
                return startup_measurement(shell, f"{args.package}/{args.activity}")

            operation()
            runs = args.runs
        elif args.mode == "scroll":
            group.update(metric="scroll_jank_pct", method="gfxinfo-summary")

            def operation():
                if args.board_tab is not None:
                    prepare_synthetic_board(
                        shell, args.package, f"{args.package}/{args.activity}", args.board_tab, args.prepare_delay,
                        args.board_reset_tab,
                    )
                return scroll_measurement(shell, args.package, args.swipe, args.repeat_swipes, args.settle)

            runs = args.runs if args.board_tab is not None else 1
        else:
            group.update(metric="playback_start_ms", method="adb-media-session-poll")

            def operation():
                return playback_measurement(
                    shell, args.package, args.play_track, args.play_tap,
                    args.play_timeout, args.play_poll, args.settle,
                )

            runs = args.runs
        for run in range(args.start_run, args.start_run + runs):
            record = measure(group, run, operation)
            print(json.dumps(record), flush=True)
            if args.mode == "play" and record["status"] != "ok":
                parser.exit(1, "起播采样提前停止，请恢复隔离包的暂停状态后继续。\n")
    except (OSError, SampleFailure) as error:
        parser.exit(1, f"采集准备失败，未生成样本（{type(error).__name__}）。\n")


if __name__ == "__main__":
    main()
