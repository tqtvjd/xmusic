#!/usr/bin/env python3
"""将脱敏采样 JSONL 汇总为 XMusic 性能基线报告。"""

import argparse
from collections import defaultdict
import io
import json
import math
import sys


TIME_METRICS = {
    "startup_home_ms", "startup_displayed_ms", "search_first_ms",
    "playback_start_ms", "script_init_ms", "url_resolve_ms", "media_ready_ms",
}
COUNTS = {"lyric_requests", "cover_requests", "cache_bytes"}
FRAME_METRIC = "scroll_jank_pct"
EVIDENCE = {"device", "emulator", "synthetic"}
GROUP_FIELDS = ("evidence", "build", "device", "scenario", "metric", "method")
INPUT_FIELDS = set(GROUP_FIELDS) | {
    "run", "status", "start_ms", "end_ms", "value", "janky", "frames", "reason",
}


def nonnegative(value):
    return type(value) in (int, float) and 0 <= value <= sys.float_info.max


def parse_sample(record):
    if not isinstance(record, dict) or record.keys() - INPUT_FIELDS:
        raise ValueError("只接受约定字段的 JSON 对象")
    for field in GROUP_FIELDS:
        if not isinstance(record.get(field), str) or not record[field].strip():
            raise ValueError(f"{field} 必须为非空字符串")
    if record["evidence"] not in EVIDENCE:
        raise ValueError("evidence 必须为 device、emulator 或 synthetic")
    if type(record.get("run")) is not int or record["run"] < 1:
        raise ValueError("run 必须为正整数")

    metric = record["metric"]
    if metric not in TIME_METRICS | COUNTS | {FRAME_METRIC}:
        raise ValueError(f"未知指标 {metric}")
    status = record.get("status")
    if status not in ("ok", "failed", "blocked"):
        raise ValueError("status 必须为 ok、failed 或 blocked")
    sample_fields = record.keys() - set(GROUP_FIELDS) - {"run", "status"}
    if status != "ok":
        if sample_fields != {"reason"} or not isinstance(record["reason"], str) or not record["reason"].strip():
            raise ValueError("失败或受阻样本只填写 reason，不填数值")
        return None

    if metric == FRAME_METRIC:
        if sample_fields != {"janky", "frames"}:
            raise ValueError("慢帧样本必须填写 janky 和 frames")
        janky, frames = record["janky"], record["frames"]
        if type(janky) is not int or type(frames) is not int or not 0 <= janky <= frames or frames == 0:
            raise ValueError("慢帧计数无效，应满足 0 ≤ janky ≤ frames 且 frames > 0")
        return 100 * (janky / frames)
    if metric in COUNTS:
        if sample_fields != {"value"} or type(record["value"]) is not int or record["value"] < 0:
            raise ValueError("次数和字节数必须填写非负整数 value")
        return record["value"]
    if sample_fields == {"value"} and nonnegative(record["value"]):
        return record["value"]
    if sample_fields != {"start_ms", "end_ms"}:
        raise ValueError("耗时样本必须填写 value，或同时填写 start_ms 和 end_ms")
    start, end = record["start_ms"], record["end_ms"]
    if not nonnegative(start) or not nonnegative(end) or end < start:
        raise ValueError("耗时边界必须有限、非负且结束不早于开始")
    return end - start


def percentile(values, percent):
    return values[math.ceil(len(values) * percent / 100) - 1] if values else None


def summarize(lines):
    groups = defaultdict(dict)
    for line_number, line in enumerate(lines, 1):
        if not line.strip():
            continue
        try:
            record = json.loads(line)
            value = parse_sample(record)
            group = groups[tuple(record[field] for field in GROUP_FIELDS)]
            if record["run"] in group:
                raise ValueError("同一分组内出现重复 run")
            group[record["run"]] = (record, value)
        except (TypeError, ValueError) as error:
            raise ValueError(f"第 {line_number} 行：{error}") from error
    if not groups:
        raise ValueError("文件中没有样本")

    result = []
    for key, group in sorted(groups.items()):
        values = sorted(value for _, value in group.values() if value is not None)
        failed = [run for run, (record, _) in sorted(group.items()) if record["status"] == "failed"]
        blocked = [run for run, (record, _) in sorted(group.items()) if record["status"] == "blocked"]
        attempted = len(values) + len(failed)
        entry = {
            **dict(zip(GROUP_FIELDS, key)),
            "attempted": attempted,
            "ok": len(values),
            "failed": len(failed),
            "blocked": len(blocked),
            "failed_runs": failed,
            "blocked_runs": blocked,
            "failure_pct": 100 * len(failed) / attempted if attempted else None,
            "p50": percentile(values, 50),
            "p95": percentile(values, 95),
            "twenty_attempts": attempted >= 20,
        }
        if entry["metric"] == FRAME_METRIC:
            janky = sum(record["janky"] for record, value in group.values() if value is not None)
            frames = sum(record["frames"] for record, value in group.values() if value is not None)
            entry.update(janky=janky, frames=frames, pooled_jank_pct=100 * (janky / frames) if frames else None)
        result.append(entry)
    return result


def self_test():
    def sample(metric, run, scenario="stable", **measurement):
        return json.dumps(dict(
            evidence="synthetic", build="example", device="fixture",
            method="virtual-clock", scenario=scenario, metric=metric, run=run,
            **measurement,
        ))

    # 使用可控时钟的请求边界，分别注入 0 或 300 ms 的平台延迟。
    lines = [
        sample("search_first_ms", run, scenario,
               status="ok", start_ms=1000, end_ms=1000 + run * 10 + delay)
        for scenario, delay in (("stable", 0), ("delayed", 300))
        for run in range(1, 21)
    ]
    lines.extend([
        sample("search_first_ms", 21, status="failed", reason="timeout"),
        sample("search_first_ms", 22, status="blocked", reason="device_unavailable"),
        sample("scroll_jank_pct", 1, status="ok", janky=1, frames=10),
        sample("scroll_jank_pct", 2, status="ok", janky=30, frames=100),
        sample("lyric_requests", 1, status="ok", value=0),
        sample("playback_start_ms", 1, status="blocked", reason="device_unavailable"),
    ])
    result = summarize(io.StringIO("\n".join(lines)))
    reports = {(entry["metric"], entry["scenario"]): entry for entry in result}
    stable = reports["search_first_ms", "stable"]
    delayed = reports["search_first_ms", "delayed"]
    frames = reports["scroll_jank_pct", "stable"]
    blocked = reports["playback_start_ms", "stable"]
    assert (stable["attempted"], stable["failed"], stable["blocked"]) == (21, 1, 1)
    assert (stable["p50"], stable["p95"], stable["failure_pct"]) == (100, 190, 100 / 21)
    assert (delayed["p50"], delayed["p95"], delayed["twenty_attempts"]) == (400, 490, True)
    assert math.isclose(frames["pooled_jank_pct"], 100 * 31 / 110)
    assert reports["lyric_requests", "stable"]["p50"] == 0
    assert (blocked["attempted"], blocked["p50"], blocked["failure_pct"]) == (0, None, None)

    for invalid in (
        [lines[0], lines[0]],
        [sample("search_first_ms", 1, status="ok", start_ms=30, end_ms=29)],
        [sample("search_first_ms", 1, status="ok", value=float("nan"))],
        [sample("scroll_jank_pct", 1, status="ok", janky=0, frames=0)],
    ):
        try:
            summarize(invalid)
        except ValueError:
            continue
        raise AssertionError("错误样本未被拒绝")
    print("合成数据逻辑验收通过。已覆盖延迟、耗时边界、分组统计、失败分母、慢帧比率和无效样本。")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("samples", nargs="?", help="UTF-8 编码的 JSONL 文件，- 表示从标准输入读取")
    parser.add_argument("--self-test", action="store_true", help="执行无设备的合成数据逻辑验收")
    args = parser.parse_args()
    if args.self_test and args.samples is None:
        self_test()
        return
    if args.samples is None or args.self_test:
        parser.error("指定采样文件或 --self-test")
    try:
        if args.samples == "-":
            report = summarize(sys.stdin)
        else:
            with open(args.samples, encoding="utf-8-sig") as source:
                report = summarize(source)
    except (OSError, ValueError) as error:
        parser.exit(1, f"无法生成报告：{error}\n")
    print(json.dumps(report, ensure_ascii=True, indent=2, allow_nan=False))


if __name__ == "__main__":
    main()
