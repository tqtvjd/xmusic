#!/usr/bin/env python3
"""XMusic 真机多平台播放/换源/缓存基准采样与分析脚本。

用法示例:
  1. 自测离线日志解析与报告生成:
     python scripts/playback_benchmark.py --self-test
  2. 连接真机执行全自动多组采样（默认自动覆盖上次结果）:
     python scripts/playback_benchmark.py --serial 3B65BF01YNJ00000
  3. 仅测试指定配置组（如 playable_first,quality_first,disabled）:
     python scripts/playback_benchmark.py --serial 3B65BF01YNJ00000 --groups playable_first,quality_first
  4. 仅离线分析已有 logcat 文件:
     python scripts/playback_benchmark.py --analyze-only build/benchmark/playback/latest.logcat
"""

from __future__ import annotations

import argparse
from collections import Counter, defaultdict
from dataclasses import dataclass, field
import html
import json
import math
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import threading
import time
import xml.etree.ElementTree as ET


DEFAULT_PACKAGE = "com.xmusic.app.debug"
DEFAULT_PLATFORMS = ["kw", "wy", "tx", "kg", "mg"]
DEFAULT_OUT_DIR = Path("build/benchmark/playback")

PLATFORM_LABELS = {
    "kw": ["小蜗", "小蜗音乐", "酷我", "酷我音乐"],
    "wy": ["小云", "小云音乐", "网易", "网易云音乐"],
    "tx": ["小企", "小企音乐", "QQ", "QQ音乐"],
    "kg": ["小枸", "小枸音乐", "酷狗", "酷狗音乐"],
    "mg": ["小咪", "小咪音乐", "咪咕", "咪咕音乐"],
}

MODE_LABELS = {
    "PLAYABLE_FIRST": "能播优先",
    "QUALITY_FIRST": "音质优先",
    "DISABLED": "禁止换源",
}

QUALITY_LABELS = {
    "128k": "标准 128K",
    "320k": "高品 320K",
    "flac": "无损 FLAC",
    "flac24bit": "Hi-Res",
    "STANDARD_128K": "标准 128K",
    "HIGH_320K": "高品 320K",
    "FLAC": "无损 FLAC",
    "FLAC_24BIT": "Hi-Res",
}

BENCH_MARKER_RE = re.compile(r"XMusicBench[^:]*:\s*(.+)$")
PERF_PLAYBACK_RE = re.compile(r"\[PlaybackPerf\]\s+(.+)$")
PERF_DISCOVER_RE = re.compile(r"\[DiscoverPerf\]\s+(.+)$")
KV_PAIR_RE = re.compile(r"([A-Za-z0-9_]+)=([^\s]+)")
BOUNDS_RE = re.compile(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]")


def parse_kv(payload: str) -> dict[str, str]:
    return {m.group(1): m.group(2) for m in KV_PAIR_RE.finditer(payload)}


def percentile(values: list[float], p: float) -> float | None:
    if not values:
        return None
    ordered = sorted(values)
    if len(ordered) == 1:
        return float(ordered[0])
    rank = (len(ordered) - 1) * (p / 100.0)
    lo = math.floor(rank)
    hi = math.ceil(rank)
    if lo == hi:
        return float(ordered[lo])
    return float(ordered[lo] + (ordered[hi] - ordered[lo]) * (rank - lo))


def fmt_ms(val: float | None) -> str:
    if val is None:
        return "-"
    return f"{val:.0f} ms"


def fmt_pct(num: int, den: int) -> str:
    if den <= 0:
        return "-"
    return f"{(num * 100.0 / den):.1f}% ({num}/{den})"


@dataclass
class AttemptRecord:
    group: str
    platform: str
    scene: str
    action: str
    req_id: str | None = None
    req_quality: str | None = None
    actual_quality: str | None = None
    src_platform: str | None = None
    switched: bool = False
    target_type: str | None = None
    prefetch_hit: bool = False
    duration_verified: bool | None = None
    resolve_ms: int | None = None
    engine_ms: int | None = None
    total_ms: int | None = None
    ok: bool = False
    error_kind: str | None = None
    error_msg: str | None = None
    cache_layer: str | None = None
    cache_ms: int | None = None
    probe_outcomes: list[tuple[str, int]] = field(default_factory=list)
    probe_sources: list[str] = field(default_factory=list)
    url_steps: list[dict[str, str]] = field(default_factory=list)
    aggregate: bool = False
    blocked_platforms: list[str] = field(default_factory=list)
    alt_quality_switches: int = 0
    quality_first_fallback: bool = False
    pre_search_triggered: bool = False
    primary_grace_triggered: bool = False
    early_timeouts: int = 0
    candidate_starts: int = 0
    cooldown_errors: int = 0
    load_end_outcomes: list[str] = field(default_factory=list)
    search_candidates_count: int = 0
    retries: int = 0
    url_cache_hit: bool = False


@dataclass
class DiscoverApiRecord:
    group: str
    platform: str
    api: str
    ms: int
    ok: bool
    count: int
    error: str


@dataclass
class PrefetchRecord:
    group: str
    platform: str
    ok: bool
    ms: int
    target_type: str
    switched: bool
    src_platform: str
    req_quality: str
    actual_quality: str


def parse_logcat_lines(lines: list[str]) -> dict:
    current_group = "default"
    has_explicit_group = False
    current_platform = ""
    current_scene = ""
    attempts: list[AttemptRecord] = []
    active_by_req: dict[tuple[str, str], AttemptRecord] = {}
    last_attempt: AttemptRecord | None = None
    discover_apis: list[DiscoverApiRecord] = []
    prefetches: list[PrefetchRecord] = []
    group_meta: dict[str, dict[str, str]] = {}

    for raw_line in lines:
        line = raw_line.strip()
        if not line:
            continue

        marker_m = BENCH_MARKER_RE.search(line)
        if marker_m:
            kv = parse_kv(marker_m.group(1))
            event = kv.get("event", "")
            if event == "GROUP_START":
                has_explicit_group = True
                current_group = kv.get("group", current_group)
                group_meta[current_group] = kv
            elif event == "SCENARIO_START":
                current_platform = kv.get("platform", current_platform)
                current_scene = kv.get("scene", current_scene)
            elif event == "STEP_TIMEOUT":
                if last_attempt and not last_attempt.ok and last_attempt.total_ms is None:
                    last_attempt.error_kind = last_attempt.error_kind or "STEP_TIMEOUT"
            continue

        disc_m = PERF_DISCOVER_RE.search(line)
        if disc_m:
            kv = parse_kv(disc_m.group(1))
            if kv.get("event") == "DISCOVER_API":
                discover_apis.append(
                    DiscoverApiRecord(
                        group=current_group,
                        platform=kv.get("platform", current_platform or "unknown"),
                        api=kv.get("api", "unknown"),
                        ms=int(kv.get("ms", "-1")),
                        ok=kv.get("ok") == "true",
                        count=int(kv.get("count", "0")),
                        error=kv.get("error", "NONE"),
                    )
                )
            continue

        pb_m = PERF_PLAYBACK_RE.search(line)
        if not pb_m:
            continue
        kv = parse_kv(pb_m.group(1))
        event = kv.get("event", "")
        scope = kv.get("scope", "")
        if scope == "PREFETCH" and event != "PREFETCH_DONE":
            continue

        req_id = kv.get("reqId", "")
        target_rec = active_by_req.get((current_group, req_id)) if req_id else None

        if event == "LOAD_START":
            auto_mode = kv.get("autoMode", "")
            if not has_explicit_group and auto_mode:
                current_group = auto_mode
                if current_group not in group_meta:
                    group_meta[current_group] = {
                        "group": current_group,
                        "label": MODE_LABELS.get(current_group, current_group),
                    }
            key = (current_group, req_id)
            attempt_no = int(kv.get("attempt", "1")) if kv.get("attempt", "").isdigit() else 1
            if req_id and key in active_by_req and (kv.get("action") == "RELOAD" or attempt_no > 1):
                rec = active_by_req[key]
                rec.retries += 1
                last_attempt = rec
                continue
            prefetch_hit = (kv.get("prefetchHit") == "true") or (kv.get("prefetchClaimed") == "true")
            rec = AttemptRecord(
                group=current_group,
                platform=kv.get("platform", current_platform or "unknown"),
                scene=current_scene or "unknown",
                action=kv.get("action", "PLAY"),
                req_id=req_id,
                req_quality=kv.get("reqQuality"),
                prefetch_hit=prefetch_hit,
            )
            attempts.append(rec)
            if req_id:
                active_by_req[key] = rec
            last_attempt = rec

        elif event == "LOAD_END":
            rec = target_rec or last_attempt
            if rec is not None:
                outcome = kv.get("outcome", "UNKNOWN")
                rec.load_end_outcomes.append(outcome)
                if outcome in ("FAILED", "ENGINE_FAILED") and rec.total_ms is None and "totalMs" in kv:
                    rec.total_ms = int(kv.get("totalMs", "0"))

        elif event == "CACHE_CHECK":
            rec = target_rec or last_attempt
            if rec is not None:
                layer = kv.get("layer")
                # 仅记录最先命中的有效层级或 MISS
                if rec.cache_layer is None or (rec.cache_layer == "MISS" and layer != "MISS"):
                    rec.cache_layer = layer
                    rec.cache_ms = int(kv.get("ms", "0"))

        elif event == "URL_RESOLVE":
            rec = target_rec or last_attempt
            if rec is not None:
                rec.url_steps.append(kv)
                if kv.get("cacheHit") == "true":
                    rec.url_cache_hit = True
                if kv.get("aggregate") == "true":
                    rec.aggregate = True
                if kv.get("errorKind") == "COOLDOWN":
                    rec.cooldown_errors += 1

        elif event == "PROBE":
            rec = target_rec or last_attempt
            if rec is not None:
                rec.probe_outcomes.append((kv.get("outcome", "UNKNOWN"), int(kv.get("ms", "0"))))
                rec.probe_sources.append(kv.get("source", "LEGACY"))

        elif event == "CANDIDATE_START":
            rec = target_rec or last_attempt
            if rec is not None:
                rec.candidate_starts += 1

        elif event == "RACE_STAGE":
            rec = target_rec or last_attempt
            if rec is not None:
                stage = kv.get("stage", "")
                if kv.get("aggregate") == "true":
                    rec.aggregate = True
                if stage == "BLOCK_PLATFORM":
                    rec.blocked_platforms.append(kv.get("platform", ""))
                elif stage == "ALT_QUALITY":
                    rec.alt_quality_switches += 1
                elif stage == "QUALITY_FIRST_FALLBACK":
                    rec.quality_first_fallback = True
                elif stage == "PRE_SEARCH":
                    rec.pre_search_triggered = True
                elif stage == "PRIMARY_GRACE":
                    rec.primary_grace_triggered = True
                elif stage == "EARLY_TIMEOUT":
                    rec.early_timeouts += 1
                elif stage == "SEARCH_CANDIDATES":
                    rec.search_candidates_count += int(kv.get("count", "0"))

        elif event == "RESOLVE_SUMMARY":
            rec = target_rec or last_attempt
            if rec is not None:
                if kv.get("aggregate") == "true":
                    rec.aggregate = True

        elif event == "RESOLVE_DONE":
            rec = target_rec or last_attempt
            if rec is not None:
                rec.resolve_ms = int(kv.get("resolveMs", "0"))
                rec.target_type = kv.get("targetType")
                rec.switched = kv.get("switched") == "true"
                rec.src_platform = kv.get("srcPlatform")
                rec.actual_quality = kv.get("actualQuality")
                rec.duration_verified = kv.get("durationVerified") == "true"
                if kv.get("ok") != "true":
                    rec.ok = False
                    rec.error_kind = kv.get("errorKind")
                    rec.error_msg = kv.get("error")

        elif event == "PLAYING_READY":
            rec = target_rec or last_attempt
            if rec is not None:
                rec.ok = True
                rec.src_platform = kv.get("srcPlatform", rec.src_platform)
                rec.switched = kv.get("switched") == "true"
                rec.actual_quality = kv.get("actualQuality", rec.actual_quality)
                rec.target_type = kv.get("targetType", rec.target_type)
                rec.prefetch_hit = kv.get("prefetchHit") == "true"
                rec.duration_verified = kv.get("durationVerified") == "true"
                rec.resolve_ms = int(kv.get("resolveMs", str(rec.resolve_ms or 0)))
                rec.engine_ms = int(kv.get("engineMs", "0"))
                rec.total_ms = int(kv.get("totalMs", "0"))

        elif event == "PREFETCH_DONE":
            prefetches.append(
                PrefetchRecord(
                    group=current_group,
                    platform=kv.get("platform", current_platform or "unknown"),
                    ok=kv.get("ok") == "true",
                    ms=int(kv.get("ms", "0")),
                    target_type=kv.get("targetType", "NONE"),
                    switched=kv.get("switched") == "true",
                    src_platform=kv.get("srcPlatform", "none"),
                    req_quality=kv.get("reqQuality", ""),
                    actual_quality=kv.get("actualQuality", ""),
                )
            )

    return {
        "attempts": attempts,
        "discover_apis": discover_apis,
        "prefetches": prefetches,
        "group_meta": group_meta,
    }


def summarize_attempts(items: list[AttemptRecord]) -> dict:
    total = len(items)
    ok_items = [x for x in items if x.ok]
    fail_items = [x for x in items if not x.ok]
    total_ms = [float(x.total_ms) for x in ok_items if x.total_ms is not None]
    resolve_ms = [float(x.resolve_ms) for x in ok_items if x.resolve_ms is not None]
    engine_ms = [float(x.engine_ms) for x in ok_items if x.engine_ms is not None]
    probe_ms = [float(ms) for x in items for (_, ms) in x.probe_outcomes]

    switched_count = sum(1 for x in ok_items if x.switched)
    cached_count = sum(1 for x in ok_items if x.target_type == "CACHED")
    prefetch_items = [x for x in items if x.action == "NEXT"]
    prefetch_hits = sum(1 for x in prefetch_items if x.prefetch_hit)
    prev_items = [x for x in items if x.action == "PREV"]
    prev_cache_hits = sum(1 for x in prev_items if x.ok and x.target_type == "CACHED")
    prev_url_cache_hits = sum(1 for x in prev_items if x.ok and x.url_cache_hit)

    quality_matched = sum(
        1 for x in ok_items if x.req_quality and x.actual_quality and x.req_quality == x.actual_quality
    )
    trial_count = sum(1 for x in items for (out, _) in x.probe_outcomes if out == "TRIAL")
    l2_count = sum(1 for x in ok_items if x.duration_verified is False)
    block_count = sum(len(x.blocked_platforms) for x in items)
    grace_count = sum(1 for x in items if x.primary_grace_triggered)
    agg_count = sum(1 for x in items if x.aggregate)

    switch_flows = Counter(
        f"{x.platform}->{x.src_platform}" for x in ok_items if x.switched and x.src_platform
    )
    error_kinds = Counter(x.error_kind or "UNKNOWN" for x in fail_items)
    cache_layers = Counter(x.cache_layer for x in items if x.cache_layer and x.cache_layer != "MISS")
    probe_sources = Counter(src for x in items for src in x.probe_sources)
    load_end_outcomes = Counter(out for x in items for out in x.load_end_outcomes)
    candidate_counts = [x.candidate_starts for x in items if x.candidate_starts > 0]
    candidate_avg = round(sum(candidate_counts) / len(candidate_counts), 2) if candidate_counts else 0.0
    candidate_max = max(candidate_counts) if candidate_counts else 0
    early_timeouts = sum(x.early_timeouts for x in items)
    cooldown_errors = sum(x.cooldown_errors for x in items)

    return {
        "total": total,
        "ok": len(ok_items),
        "failed": len(fail_items),
        "total_p50": percentile(total_ms, 50),
        "total_p90": percentile(total_ms, 90),
        "total_max": max(total_ms) if total_ms else None,
        "resolve_p50": percentile(resolve_ms, 50),
        "resolve_p90": percentile(resolve_ms, 90),
        "engine_p50": percentile(engine_ms, 50),
        "probe_p50": percentile(probe_ms, 50),
        "probe_p90": percentile(probe_ms, 90),
        "switched": switched_count,
        "cached": cached_count,
        "prefetch_total": len(prefetch_items),
        "prefetch_hits": prefetch_hits,
        "prev_total": len(prev_items),
        "prev_cache_hits": prev_cache_hits,
        "prev_url_cache_hits": prev_url_cache_hits,
        "retries": sum(x.retries for x in items),
        "quality_matched": quality_matched,
        "trial_intercepts": trial_count,
        "l2_unverified": l2_count,
        "blocked_platforms": block_count,
        "primary_grace": grace_count,
        "aggregate_hits": agg_count,
        "early_timeouts": early_timeouts,
        "cooldown_errors": cooldown_errors,
        "candidate_avg": candidate_avg,
        "candidate_max": candidate_max,
        "probe_sources": dict(probe_sources),
        "load_end_outcomes": dict(load_end_outcomes),
        "switch_flows": dict(switch_flows.most_common(5)),
        "error_kinds": dict(error_kinds.most_common(5)),
        "cache_layers": dict(cache_layers),
    }


def render_markdown_report(parsed: dict) -> tuple[str, dict]:
    attempts: list[AttemptRecord] = parsed["attempts"]
    discover_apis: list[DiscoverApiRecord] = parsed["discover_apis"]
    prefetches: list[PrefetchRecord] = parsed["prefetches"]
    group_meta: dict[str, dict[str, str]] = parsed["group_meta"]

    groups_order = list(dict.fromkeys([a.group for a in attempts] + list(group_meta.keys())))
    if not groups_order:
        groups_order = ["default"]

    summary_json: dict = {"groups": {}, "discover_apis": {}}
    lines: list[str] = [
        "# XMusic 真机播放 / 换源 / 缓存基准测试报告",
        "",
        f"- 采样时间：{time.strftime('%Y-%m-%d %H:%M:%S')}",
        f"- 总起播样本：{len(attempts)} 次（配置组 {len(groups_order)} 组）",
        f"- 预加载记录：{len(prefetches)} 次；发现/搜索元数据接口记录：{len(discover_apis)} 次",
        "",
        "## 一、各配置组总体对比",
        "",
        "| 配置组 | 成功率 | 端到端 P50 | 端到端 P90 | 端到端 Max | 解析 P50 | 引擎 P50 | 换源率 | 期望音质达标 | 音频缓存 | PREV 直链缓存 | NEXT 预加载命中 |",
        "| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |",
    ]

    for g in groups_order:
        g_items = [a for a in attempts if a.group == g]
        s = summarize_attempts(g_items)
        summary_json["groups"][g] = {"overall": s, "platforms": {}}
        meta = group_meta.get(g, {})
        label = meta.get("label", g)
        lines.append(
            f"| {label} | {fmt_pct(s['ok'], s['total'])} | {fmt_ms(s['total_p50'])} | "
            f"{fmt_ms(s['total_p90'])} | {fmt_ms(s['total_max'])} | {fmt_ms(s['resolve_p50'])} | "
            f"{fmt_ms(s['engine_p50'])} | {fmt_pct(s['switched'], s['ok'])} | "
            f"{fmt_pct(s['quality_matched'], s['ok'])} | {fmt_pct(s['cached'], s['ok'])} | "
            f"{fmt_pct(s['prev_url_cache_hits'], s['prev_total'])} | {fmt_pct(s['prefetch_hits'], s['prefetch_total'])} |"
        )

    for g in groups_order:
        g_items = [a for a in attempts if a.group == g]
        meta = group_meta.get(g, {})
        label = meta.get("label", g)
        lines.extend([
            "",
            f"## 二、配置组详情：{label}",
            "",
            "| 平台 | 成功率 | 端到端 P50 | 端到端 P90 | 解析 P50 | 探测 P50 | 换源率 | 2.5s 宽限触发 | 试听拦截 | L2 放行 | 冷却屏蔽 | 主要换源去向 |",
            "| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |",
        ])
        platforms_seen = list(dict.fromkeys([p for p in DEFAULT_PLATFORMS if any(x.platform == p for x in g_items)] +
                                            [x.platform for x in g_items]))
        for p in platforms_seen:
            p_items = [x for x in g_items if x.platform == p]
            ps = summarize_attempts(p_items)
            summary_json["groups"][g]["platforms"][p] = ps
            flows = ", ".join(f"{k}({v})" for k, v in ps["switch_flows"].items()) or "-"
            lines.append(
                f"| {p} | {fmt_pct(ps['ok'], ps['total'])} | {fmt_ms(ps['total_p50'])} | "
                f"{fmt_ms(ps['total_p90'])} | {fmt_ms(ps['resolve_p50'])} | {fmt_ms(ps['probe_p50'])} | "
                f"{fmt_pct(ps['switched'], ps['ok'])} | {ps['primary_grace']} | {ps['trial_intercepts']} | "
                f"{ps['l2_unverified']} | {ps['blocked_platforms']} | {flows} |"
            )

        g_prefetches = [x for x in prefetches if x.group == g]
        if g_prefetches:
            p_ok = sum(1 for x in g_prefetches if x.ok)
            p_ms = [float(x.ms) for x in g_prefetches if x.ok]
            lines.append(
                f"\n- 后台预加载：成功率 {fmt_pct(p_ok, len(g_prefetches))}，平均/P50 耗时 {fmt_ms(percentile(p_ms, 50))} / P90 {fmt_ms(percentile(p_ms, 90))}"
            )

        g_overall = summary_json["groups"][g]["overall"]
        lines.append(
            f"- 换源与探测详情：单曲候选均值 {g_overall['candidate_avg']}（峰值 {g_overall['candidate_max']}），"
            f"16s 提前收尾 {g_overall['early_timeouts']} 次，冷却报错 {g_overall['cooldown_errors']} 次，"
            f"探测 P50/P90 {fmt_ms(g_overall['probe_p50'])} / {fmt_ms(g_overall['probe_p90'])}，"
            f"探测来源 {g_overall['probe_sources'] or '-'}"
        )
        if g_overall["load_end_outcomes"]:
            lines.append(f"- LOAD_END 结局分布：{g_overall['load_end_outcomes']}")
        if g_overall["error_kinds"]:
            lines.append(f"- 失败归因分布：{g_overall['error_kinds']}")
        if g_overall["cache_layers"]:
            lines.append(f"- 缓存分层命中：{g_overall['cache_layers']}")

    lines.extend([
        "",
        "## 三、各平台接口健康度（歌单 / 榜单 / 换源搜索）",
        "",
        "| 平台 | 接口 | 成功率 | P50 耗时 | P90 耗时 | 平均条数 | 常见错误 |",
        "| :--- | :--- | :--- | :--- | :--- | :--- | :--- |",
    ])
    api_groups: dict[tuple[str, str], list[DiscoverApiRecord]] = defaultdict(list)
    for d in discover_apis:
        api_groups[(d.platform, d.api)].append(d)

    for (platform, api), recs in sorted(api_groups.items()):
        ok_recs = [r for r in recs if r.ok]
        valid_ms = [float(r.ms) for r in recs if r.ms >= 0]
        avg_cnt = sum(r.count for r in ok_recs) / len(ok_recs) if ok_recs else 0.0
        errs = Counter(r.error for r in recs if not r.ok and r.error != "NONE")
        err_str = ", ".join(f"{k}({v})" for k, v in errs.most_common(2)) or "-"
        summary_json["discover_apis"][f"{platform}:{api}"] = {
            "total": len(recs),
            "ok": len(ok_recs),
            "p50_ms": percentile(valid_ms, 50),
            "p90_ms": percentile(valid_ms, 90),
            "avg_count": round(avg_cnt, 1),
        }
        lines.append(
            f"| {platform} | {api} | {fmt_pct(len(ok_recs), len(recs))} | "
            f"{fmt_ms(percentile(valid_ms, 50))} | {fmt_ms(percentile(valid_ms, 90))} | "
            f"{avg_cnt:.1f} | {err_str} |"
        )

    return "\n".join(lines) + "\n", summary_json


class AdbDevice:
    def __init__(self, serial: str | None, package: str):
        self.serial = serial
        self.package = package

    def _base(self) -> list[str]:
        cmd = ["adb"]
        if self.serial:
            cmd.extend(["-s", self.serial])
        return cmd

    def run(self, args: list[str], check: bool = True, timeout: int = 20) -> subprocess.CompletedProcess:
        return subprocess.run(
            self._base() + args,
            capture_output=True,
            text=True,
            encoding="utf-8",
            errors="replace",
            check=check,
            timeout=timeout,
        )

    def shell(self, cmd: str, check: bool = True, timeout: int = 20) -> str:
        res = self.run(["shell", cmd], check=check, timeout=timeout)
        return res.stdout

    def log_marker(self, text: str) -> None:
        safe = text.replace('"', "").replace("'", "").replace("(", "_").replace(")", "")
        self.run(["shell", f'log -t XMusicBench "{safe}"'], check=False, timeout=5)

    def keyevent(self, code: int | str) -> None:
        self.shell(f"input keyevent {code}", check=False)

    def tap(self, x: int, y: int) -> None:
        self.shell(f"input tap {x} {y}", check=False)

    def swipe(self, x1: int, y1: int, x2: int, y2: int, duration_ms: int = 300) -> None:
        self.shell(f"input swipe {x1} {y1} {x2} {y2} {duration_ms}", check=False)

    def dump_ui_xml(self) -> ET.Element | None:
        for _ in range(3):
            self.shell("uiautomator dump /sdcard/xmusic_ui.xml", check=False, timeout=15)
            xml_text = self.shell("cat /sdcard/xmusic_ui.xml", check=False, timeout=10)
            idx = xml_text.find("<?xml")
            if idx >= 0:
                try:
                    return ET.fromstring(xml_text[idx:])
                except ET.ParseError:
                    pass
            time.sleep(0.5)
        return None


def parse_bounds(bounds_str: str) -> tuple[int, int, int, int] | None:
    m = BOUNDS_RE.match(bounds_str or "")
    if not m:
        return None
    return tuple(int(m.group(i)) for i in range(1, 5))  # type: ignore[return-value]


def node_center(node: ET.Element) -> tuple[int, int] | None:
    b = parse_bounds(node.attrib.get("bounds", ""))
    if not b:
        return None
    return ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)


def find_nodes(
    root: ET.Element,
    *,
    texts: list[str] | None = None,
    contains: list[str] | None = None,
    clickable_only: bool = False,
) -> list[ET.Element]:
    matches: list[ET.Element] = []
    for elem in root.iter("node"):
        if clickable_only and elem.attrib.get("clickable") != "true":
            continue
        t = (elem.attrib.get("text") or "").strip()
        d = (elem.attrib.get("content-desc") or "").strip()
        if texts is not None:
            if t in texts or d in texts:
                matches.append(elem)
        elif contains is not None:
            if any(sub in t or sub in d for sub in contains):
                matches.append(elem)
    return matches


def click_text(
    dev: AdbDevice,
    texts: list[str],
    *,
    contains: bool = False,
    pick_last: bool = False,
    retries: int = 3,
) -> bool:
    for _ in range(retries):
        root = dev.dump_ui_xml()
        if root is None:
            time.sleep(0.5)
            continue
        nodes = find_nodes(root, contains=texts) if contains else find_nodes(root, texts=texts)
        if nodes:
            target = nodes[-1] if pick_last else nodes[0]
            center = node_center(target)
            if center:
                dev.tap(*center)
                return True
        time.sleep(0.5)
    return False


class LogcatCollector:
    def __init__(self, dev: AdbDevice, out_log_path: Path):
        self.dev = dev
        self.out_log_path = out_log_path
        self.lines: list[str] = []
        self._lock = threading.Lock()
        self._stop = threading.Event()
        self._proc: subprocess.Popen | None = None
        self._thread: threading.Thread | None = None

    def start(self) -> None:
        self.dev.run(["logcat", "-c"], check=False)
        self.out_log_path.parent.mkdir(parents=True, exist_ok=True)
        cmd = self.dev._base() + [
            "logcat", "-v", "time",
            "XMusicBench:I",
            "TrackResolver:D",
            "DefaultAudioPlayerCtrl:D",
            "ScriptPlayUrlResolver:D",
            "DefaultMusicSourceRepo:D",
            "Media3AudioPlayerEngine:D",
            "*:S",
        ]
        self._proc = subprocess.Popen(
            cmd,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf-8",
            errors="replace",
        )
        self._thread = threading.Thread(target=self._reader, daemon=True)
        self._thread.start()

    def _reader(self) -> None:
        assert self._proc is not None and self._proc.stdout is not None
        with self.out_log_path.open("w", encoding="utf-8") as fh:
            for line in self._proc.stdout:
                if self._stop.is_set():
                    break
                fh.write(line)
                fh.flush()
                with self._lock:
                    self.lines.append(line)

    def cursor(self) -> int:
        with self._lock:
            return len(self.lines)

    def slice_from(self, idx: int) -> list[str]:
        with self._lock:
            return list(self.lines[idx:])

    def all_lines(self) -> list[str]:
        with self._lock:
            return list(self.lines)

    def stop(self) -> None:
        self._stop.set()
        if self._proc is not None:
            self._proc.terminate()
            try:
                self._proc.wait(timeout=3)
            except subprocess.TimeoutExpired:
                self._proc.kill()
        if self._thread is not None:
            self._thread.join(timeout=2)


def read_device_prefs(dev: AdbDevice) -> dict:
    info = {
        "autoSwitchSourceMode": "PLAYABLE_FIRST",
        "preferredQuality": "FLAC",
        "hasScript": False,
        "mediaVolume": None,
    }
    xml_raw = dev.shell(f"run-as {dev.package} cat shared_prefs/xmusic_user_prefs.xml", check=False)
    for key in ("playback_preferences", "playback_snapshot"):
        m = re.search(rf'<string name="{key}">(.*?)</string>', xml_raw, re.DOTALL)
        if m:
            try:
                data = json.loads(html.unescape(m.group(1)))
                if key == "playback_preferences" and "autoSwitchSourceMode" in data:
                    info["autoSwitchSourceMode"] = data["autoSwitchSourceMode"]
                if key == "playback_snapshot" and "preferredQuality" in data:
                    info["preferredQuality"] = data["preferredQuality"]
            except json.JSONDecodeError:
                pass
    scripts_ls = dev.shell(f"run-as {dev.package} ls files/xmusic_scripts", check=False)
    info["hasScript"] = "scripts.json" in scripts_ls

    vol_out = dev.shell("cmd media_session volume --stream 3 --get", check=False)
    vm = re.search(r"volume is (\d+)", vol_out)
    if vm:
        info["mediaVolume"] = int(vm.group(1))
    return info


def set_media_volume(dev: AdbDevice, volume: int) -> None:
    dev.shell(f"cmd media_session volume --stream 3 --set {volume}", check=False)


def wait_for_playback_ready(
    collector: LogcatCollector,
    dev: AdbDevice,
    cursor: int,
    timeout_s: float = 28.0,
) -> tuple[bool, str]:
    deadline = time.monotonic() + timeout_s
    seen_req_id: str | None = None
    while time.monotonic() < deadline:
        chunk = collector.slice_from(cursor)
        for line in chunk:
            m = PERF_PLAYBACK_RE.search(line)
            if not m:
                continue
            kv = parse_kv(m.group(1))
            ev = kv.get("event")
            if ev == "LOAD_START":
                seen_req_id = kv.get("reqId")
            elif ev == "PLAYING_READY":
                if seen_req_id is None or kv.get("reqId") == seen_req_id:
                    return True, kv.get("totalMs", "?")
            elif ev == "RESOLVE_DONE" and kv.get("ok") == "false":
                # 若失败且 1.5s 内无新 LOAD_START（无自动重试），提前结束等待
                time.sleep(1.5)
                tail = collector.slice_from(cursor)
                restarted = any(
                    PERF_PLAYBACK_RE.search(l) and "event=LOAD_START" in l and f"reqId={seen_req_id}" not in l
                    for l in tail
                )
                if not restarted:
                    return False, kv.get("errorKind", "FAILED")
        time.sleep(0.25)
    dev.log_marker("event=STEP_TIMEOUT")
    return False, "TIMEOUT"


def select_platform_in_tab(dev: AdbDevice, platform: str) -> bool:
    all_labels = [lbl for lbls in PLATFORM_LABELS.values() for lbl in lbls]
    target_labels = PLATFORM_LABELS[platform]
    root = dev.dump_ui_xml()
    if root is None:
        return False
    # 顶部平台胶囊（y < 450）
    candidates = []
    for elem in find_nodes(root, texts=all_labels):
        b = parse_bounds(elem.attrib.get("bounds", ""))
        if b and b[1] < 450:
            candidates.append(elem)
    if not candidates:
        return False
    # 若当前已经是目标平台，无需打开弹窗
    current_text = (candidates[0].attrib.get("text") or "").strip()
    if current_text in target_labels:
        return True
    center = node_center(candidates[0])
    if not center:
        return False
    dev.tap(*center)
    time.sleep(0.8)
    if click_text(dev, target_labels, retries=3):
        time.sleep(1.2)
        return True
    dev.keyevent(4)  # BACK
    return False


def open_first_songlist_detail(dev: AdbDevice) -> bool:
    for _ in range(8):
        root = dev.dump_ui_xml()
        if root is not None:
            # 找「更多歌单」或「推荐歌单」等标题下的第一个大尺寸可点击卡片，或位于 y in [380, 1400] 的歌单卡片
            best_center: tuple[int, int] | None = None
            best_area = 0
            for elem in root.iter("node"):
                if elem.attrib.get("clickable") != "true":
                    continue
                b = parse_bounds(elem.attrib.get("bounds", ""))
                if not b:
                    continue
                w = b[2] - b[0]
                h = b[3] - b[1]
                # 排除顶栏和底栏，找歌单卡片区域
                if b[1] >= 420 and b[3] <= 2100 and w >= 220 and h >= 220:
                    area = w * h
                    if area > best_area:
                        best_area = area
                        best_center = ((b[0] + b[2]) // 2, (b[1] + b[3]) // 2)
                        break
            if best_center:
                dev.tap(*best_center)
                time.sleep(1.0)
                if click_text(dev, ["播放全部"], retries=5):
                    return True
                # 若已经进入详情但没点到播放全部，再试一次或返回
                dev.keyevent(4)
                time.sleep(0.6)
        time.sleep(1.0)
    return False


def switch_auto_mode_via_ui(dev: AdbDevice, target_mode: str) -> bool:
    mode_label = MODE_LABELS[target_mode]
    if not click_text(dev, ["我的"], pick_last=True, retries=3):
        return False
    time.sleep(0.8)
    # 设置入口可能为 text="设置" 或 content-desc="设置"
    if not click_text(dev, ["设置"], retries=3):
        return False
    time.sleep(0.8)
    # 向下滚动查找「自动换源播放」
    found = False
    for _ in range(4):
        if click_text(dev, ["自动换源播放"], retries=1):
            found = True
            break
        dev.swipe(540, 1600, 540, 900, 300)
        time.sleep(0.5)
    if not found:
        dev.keyevent(4)
        return False
    time.sleep(0.6)
    if not click_text(dev, [mode_label], retries=3):
        dev.keyevent(4)
        time.sleep(0.4)
        dev.keyevent(4)
        return False
    time.sleep(0.5)
    dev.keyevent(4)  # 退出设置回到「我的」
    time.sleep(0.6)
    return True


def run_sequence_4(
    dev: AdbDevice,
    collector: LogcatCollector,
    platform: str,
    scene: str,
    play_all_started_cursor: int,
) -> None:
    # 1. 点播第 1 首（刚点击播放全部）
    ok1, info1 = wait_for_playback_ready(collector, dev, play_all_started_cursor)
    print(f"    [{platform}/{scene}] PLAY  -> {'OK' if ok1 else 'FAIL'} ({info1})")
    time.sleep(2.0)

    # 2. 下一曲（第 2 首）
    c2 = collector.cursor()
    dev.keyevent(87)  # KEYCODE_MEDIA_NEXT
    ok2, info2 = wait_for_playback_ready(collector, dev, c2)
    print(f"    [{platform}/{scene}] NEXT1 -> {'OK' if ok2 else 'FAIL'} ({info2})")
    time.sleep(2.0)

    # 3. 下一曲（第 3 首）
    c3 = collector.cursor()
    dev.keyevent(87)
    ok3, info3 = wait_for_playback_ready(collector, dev, c3)
    print(f"    [{platform}/{scene}] NEXT2 -> {'OK' if ok3 else 'FAIL'} ({info3})")
    time.sleep(2.0)

    # 4. 上一曲（回第 2 首，验证本地缓存命中）
    c4 = collector.cursor()
    dev.keyevent(88)  # KEYCODE_MEDIA_PREVIOUS
    ok4, info4 = wait_for_playback_ready(collector, dev, c4)
    print(f"    [{platform}/{scene}] PREV  -> {'OK' if ok4 else 'FAIL'} ({info4})")
    time.sleep(1.5)


def run_device_benchmark(args: argparse.Namespace) -> int:
    dev = AdbDevice(args.serial, args.package)
    out_dir = Path(args.out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    log_path = out_dir / "latest.logcat"

    prefs = read_device_prefs(dev)
    if not prefs["hasScript"]:
        print("[警告] 未在应用私有目录检测到 scripts.json，请确认已导入并启用自定义音源脚本。")
    orig_mode = prefs["autoSwitchSourceMode"]
    orig_quality = prefs["preferredQuality"]
    orig_vol = prefs["mediaVolume"]
    print(f"当前真机基线设置: mode={orig_mode}, quality={orig_quality}, volume={orig_vol}")

    if args.groups == "auto":
        all_modes = ["PLAYABLE_FIRST", "QUALITY_FIRST", "DISABLED"]
        groups = [orig_mode] + [m for m in all_modes if m != orig_mode]
    else:
        groups = [g.strip().upper() for g in args.groups.split(",") if g.strip()]

    platforms = [p.strip().lower() for p in args.platforms.split(",") if p.strip()]
    collector = LogcatCollector(dev, log_path)

    try:
        if orig_vol is not None and orig_vol > 0:
            set_media_volume(dev, 0)
        # 唤醒并启动应用
        dev.shell(f"monkey -p {args.package} -c android.intent.category.LAUNCHER 1", check=False)
        time.sleep(2.0)
        collector.start()

        for idx, mode in enumerate(groups):
            mode_cn = MODE_LABELS.get(mode, mode)
            label = f"{mode_cn}({orig_quality})"
            if idx > 0 or mode != orig_mode:
                print(f"\n==> 切换设置组: {label}")
                if not switch_auto_mode_via_ui(dev, mode):
                    print(f"[警告] UI 切换至 {mode} 失败，跳过该组。")
                    continue
            else:
                print(f"\n==> 开始基线组: {label}")

            dev.log_marker(f"event=GROUP_START group={mode} label={mode_cn}_{orig_quality} quality={orig_quality}")
            for p in platforms:
                # 场景 1：歌单
                print(f"  -> 平台 {p} / 歌单场景")
                dev.log_marker(f"event=SCENARIO_START platform={p} scene=songlist")
                click_text(dev, ["发现"], pick_last=True, retries=3)
                time.sleep(0.6)
                select_platform_in_tab(dev, p)
                c_play = collector.cursor()
                if open_first_songlist_detail(dev):
                    run_sequence_4(dev, collector, p, "songlist", c_play)
                    dev.keyevent(4)  # 退出歌单详情
                    time.sleep(0.6)
                else:
                    print(f"    [{p}/songlist] 未能打开歌单详情或点击播放全部")

                # 场景 2：排行榜
                print(f"  -> 平台 {p} / 排行榜场景")
                dev.log_marker(f"event=SCENARIO_START platform={p} scene=leaderboard")
                click_text(dev, ["排行榜"], pick_last=True, retries=3)
                time.sleep(0.6)
                select_platform_in_tab(dev, p)
                time.sleep(1.5)
                c_lb = collector.cursor()
                if click_text(dev, ["播放全部"], retries=5):
                    run_sequence_4(dev, collector, p, "leaderboard", c_lb)
                else:
                    print(f"    [{p}/leaderboard] 未能点击排行榜播放全部")

            dev.keyevent(127)  # KEYCODE_MEDIA_PAUSE
    finally:
        # 恢复原始模式与音量
        dev.keyevent(127)
        if groups and groups[-1] != orig_mode:
            print(f"\n==> 恢复原始自动换源策略: {orig_mode}")
            switch_auto_mode_via_ui(dev, orig_mode)
        if orig_vol is not None:
            set_media_volume(dev, orig_vol)
        collector.stop()

    parsed = parse_logcat_lines(collector.all_lines())
    report_md, summary_json = render_markdown_report(parsed)
    (out_dir / "latest-report.md").write_text(report_md, encoding="utf-8")
    (out_dir / "latest-summary.json").write_text(
        json.dumps(summary_json, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(f"\n已完成采样并覆盖输出至:\n- {out_dir / 'latest-report.md'}\n- {out_dir / 'latest-summary.json'}\n- {log_path}")
    return 0


def self_test() -> int:
    sample_log = [
        "12-29 23:55:00.000 I/XMusicBench( 1234): event=GROUP_START group=PLAYABLE_FIRST label=能播优先(FLAC) quality=FLAC",
        "12-29 23:55:00.100 I/XMusicBench( 1234): event=SCENARIO_START platform=wy scene=songlist",
        "12-29 23:55:00.200 D/MusicSourceRepo( 1234): [DiscoverPerf] event=DISCOVER_API api=song_lists platform=wy ms=420 ok=true count=20 error=NONE",
        "12-29 23:55:01.000 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=LOAD_START scope=FRONT reqId=1 attempt=1 action=PLAY platform=wy reqQuality=flac autoMode=PLAYABLE_FIRST prefetchClaimed=false",
        "12-29 23:55:01.005 D/TrackResolver( 1234): [PlaybackPerf] event=CANDIDATE_START scope=FRONT reqId=1 platform=wy primary=true elapsedMs=1",
        "12-29 23:55:01.008 D/TrackResolver( 1234): [PlaybackPerf] event=CANDIDATE_START scope=FRONT reqId=1 platform=kw primary=false elapsedMs=10",
        "12-29 23:55:01.010 D/TrackResolver( 1234): [PlaybackPerf] event=CACHE_CHECK scope=FRONT reqId=1 layer=MISS platform=wy srcPlatform=none quality=flac score=-1 ms=8",
        "12-29 23:55:01.500 D/ScriptPlayUrlResolver( 1234): [PlaybackPerf] event=URL_RESOLVE scope=FRONT reqId=1 platform=wy reqQuality=flac actualQuality=flac cacheHit=false aggregate=true stepMs=480 totalMs=480 ok=true error=NONE",
        "12-29 23:55:01.600 D/ScriptPlayUrlResolver( 1234): [PlaybackPerf] event=URL_RESOLVE scope=PREFETCH prefetchId=9 platform=tx reqQuality=flac actualQuality=flac cacheHit=false aggregate=true stepMs=100 totalMs=100 ok=false errorKind=COOLDOWN",
        "12-29 23:55:01.900 D/TrackResolver( 1234): [PlaybackPerf] event=PROBE scope=FRONT reqId=1 platform=wy quality=flac ms=390 outcome=DURATION source=HEADER",
        "12-29 23:55:01.910 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=RESOLVE_DONE scope=FRONT reqId=1 attempt=1 ok=true resolveMs=910 targetType=STREAM switched=false srcPlatform=wy actualQuality=flac durationVerified=true errorKind=NONE error=NONE",
        "12-29 23:55:02.300 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=PLAYING_READY scope=FRONT reqId=1 attempt=1 action=PLAY platform=wy srcPlatform=wy switched=false reqQuality=flac actualQuality=flac targetType=STREAM prefetchHit=false durationVerified=true resolveMs=910 engineMs=390 totalMs=1300",
        "12-29 23:55:02.500 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=PREFETCH_DONE scope=PREFETCH prefetchId=9 platform=wy reqQuality=flac ok=true ms=520 targetType=STREAM switched=true srcPlatform=kw actualQuality=320k",
        "12-29 23:55:04.500 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=LOAD_START scope=FRONT reqId=2 attempt=1 action=NEXT platform=wy reqQuality=flac autoMode=PLAYABLE_FIRST prefetchClaimed=true",
        "12-29 23:55:04.650 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=PLAYING_READY scope=FRONT reqId=2 attempt=1 action=NEXT platform=wy srcPlatform=kw switched=true reqQuality=flac actualQuality=320k targetType=STREAM prefetchHit=true durationVerified=true resolveMs=0 engineMs=150 totalMs=150",
        "12-29 23:55:06.500 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=LOAD_START scope=FRONT reqId=3 attempt=1 action=PREV platform=wy reqQuality=flac autoMode=PLAYABLE_FIRST prefetchClaimed=false",
        "12-29 23:55:06.510 D/TrackResolver( 1234): [PlaybackPerf] event=CACHE_CHECK scope=FRONT reqId=3 layer=L1_LOCAL platform=wy srcPlatform=wy quality=flac score=-1 ms=6",
        "12-29 23:55:06.515 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=RESOLVE_DONE scope=FRONT reqId=3 attempt=1 ok=true resolveMs=15 targetType=CACHED switched=false srcPlatform=wy actualQuality=flac durationVerified=true errorKind=NONE error=NONE",
        "12-29 23:55:06.620 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=PLAYING_READY scope=FRONT reqId=3 attempt=1 action=PREV platform=wy srcPlatform=wy switched=false reqQuality=flac actualQuality=flac targetType=CACHED prefetchHit=false durationVerified=true resolveMs=15 engineMs=105 totalMs=120",
        "12-29 23:55:08.000 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=LOAD_START scope=FRONT reqId=4 attempt=1 action=PLAY platform=kw reqQuality=flac autoMode=PLAYABLE_FIRST prefetchClaimed=false",
        "12-29 23:55:09.000 D/ScriptPlayUrlResolver( 1234): [PlaybackPerf] event=URL_RESOLVE scope=FRONT reqId=4 platform=kw reqQuality=flac actualQuality=flac cacheHit=false aggregate=true stepMs=900 totalMs=900 ok=false errorKind=COOLDOWN",
        "12-29 23:55:09.100 D/TrackResolver( 1234): [PlaybackPerf] event=RACE_STAGE scope=FRONT reqId=4 stage=EARLY_TIMEOUT emptyVersions=2 timeouts=1",
        "12-29 23:55:09.200 D/DefaultAudioPlayerCtrl( 1234): [PlaybackPerf] event=LOAD_END scope=FRONT reqId=4 attempt=1 platform=kw outcome=FAILED totalMs=1200",
    ]
    parsed = parse_logcat_lines(sample_log)
    report, summary = render_markdown_report(parsed)
    g = summary["groups"]["PLAYABLE_FIRST"]["overall"]
    assert g["total"] == 4 and g["ok"] == 3 and g["failed"] == 1
    assert g["switched"] == 1
    assert g["prefetch_hits"] == 1
    assert g["prev_cache_hits"] == 1
    assert g["cached"] == 1
    assert g["early_timeouts"] == 1
    assert g["cooldown_errors"] == 1
    assert g["candidate_max"] == 2
    assert g["probe_sources"] == {"HEADER": 1}
    assert g["load_end_outcomes"] == {"FAILED": 1}
    assert summary["discover_apis"]["wy:song_lists"]["ok"] == 1
    assert "能播优先(FLAC)" in report
    print("playback_benchmark.py 自测通过。")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", help="ADB 目标设备序列号")
    parser.add_argument("--package", default=DEFAULT_PACKAGE, help="Android 应用包名")
    parser.add_argument("--platforms", default=",".join(DEFAULT_PLATFORMS), help="逗号分隔平台列表")
    parser.add_argument("--groups", default="auto", help="配置组列表，如 auto 或 playable_first,quality_first,disabled")
    parser.add_argument("--out-dir", default=str(DEFAULT_OUT_DIR), help="报告输出目录（默认覆盖写入）")
    parser.add_argument("--analyze-only", type=Path, help="仅解析已有 logcat 文件并生成报告")
    parser.add_argument("--self-test", action="store_true", help="运行离线解析与统计自测")
    args = parser.parse_args()

    if args.self_test:
        return self_test()
    if args.analyze_only:
        lines = args.analyze_only.read_text(encoding="utf-8", errors="replace").splitlines()
        parsed = parse_logcat_lines(lines)
        report_md, summary_json = render_markdown_report(parsed)
        out_dir = Path(args.out_dir)
        out_dir.mkdir(parents=True, exist_ok=True)
        (out_dir / "latest-report.md").write_text(report_md, encoding="utf-8")
        (out_dir / "latest-summary.json").write_text(
            json.dumps(summary_json, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        print(f"离线分析完成，输出至 {out_dir}")
        return 0
    return run_device_benchmark(args)


if __name__ == "__main__":
    sys.exit(main())
