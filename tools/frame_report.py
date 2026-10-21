#!/usr/bin/env python3
"""프레임 측정 결과(Macrobenchmark benchmarkData.json)를 시나리오별 판정 표로 바꾼다.

측정은 측정 모듈 `benchmark/` 의 FrameTimingBenchmark 가 하고, 실행 · 회수 절차는 testing skill 이 소유한다. 판정 정의 ·
시나리오 정의 · 결과 해석의 사람용 문면은 QA 문서 "프레임 성능 측정"(docs/QA/프레임성능측정.md)이고, 판정 규칙의 실행 정본은
이 파일의 상수 · verdict() 다.

사용:
  python3 tools/frame_report.py --json <…benchmarkData.json> [--out <보고.md>]
  python3 tools/frame_report.py --self-test

판정 (앞이 우선):
  무효               필수 구간 횟수(회차 중앙값)가 0 이거나 금지 구간 횟수가 0 보다 크다 — 의도한 경로를 구동하지 않았거나 다른 경로로 샜다
  프레임 없음        프레임 수(회차 중앙값)가 0 이거나 없다 — 판정할 프레임이 없다(정지 유휴의 정상 결과)
  판정 불가(프레임 지표 없음)  프레임은 있는데 frameOverrunMs 가 없다 — 프레임 수만 재는 시나리오(정지 유휴)에서 화면이 무효화됐다
  판정 불가(주사율)  기대 프레임 길이(회차별 P95 의 회차 최댓값)가 없거나 [8.0, 8.7] ms 밖 — 측정 중 120 Hz 가 유지되지 않았다.
                     최댓값인 이유: 판정 표본은 전 회차 프레임이라, 한 회차라도 120 Hz 가 아니면 그 회차 프레임이 120 Hz 아닌
                     데드라인으로 판정에 섞인다(회차 중앙값은 5 회차 중 2 회차가 60 Hz 여도 8.33 이다)
  달성               frameOverrunMs P95 ≤ 0 (전 회차 프레임 표본)
  미달               그 밖

결과에 있는 시나리오가 구간 표에 없으면 입력 오류다(시나리오 이름이 바뀌었는데 표가 그대로인 누락). 구간 표의 시나리오가
결과에 없으면 "미측정" 행으로 보고한다(일부 시나리오만 잰 실행).

종료 코드: 0 보고 생성 · 1 자기 검사 실패 · 2 인자 · 입력 형식 · 출력 오류
"""

from __future__ import annotations

import argparse
import contextlib
import io
import json
import os
import sys
import tempfile

# 앱 trace 구간 이름 — 앱 domain/common/tracing/TraceSectionNames 의 독립 사본(측정 모듈 TraceSections 도 같은 문자열)
RENDER_VIEWPORT = "Docunote:renderViewport"
PAGE_VIEWPORTS = "Docunote:pageViewports"
INK_PREVIEW = "Docunote:inkPreview"
DISPATCH = "Docunote:dispatch"
# 재구성 구간 — 재구성 스코프 본문이 실행된 횟수. 기록용이라 유효성 판정(SCENARIO_SECTIONS)에 쓰지 않는다
COMPOSE_EDITOR_SCREEN = "Docunote:composeEditorScreen"
COMPOSE_EDITOR_SCREEN_CONTENT = "Docunote:composeEditorScreenContent"
COMPOSE_EDITOR_CANVAS = "Docunote:composeEditorCanvas"
COMPOSE_EDITOR_CONTENT_LAYERS = "Docunote:composeEditorContentLayers"
# Compose 런타임 1.7.3 이 찍는 구간 — 앱 사본이 아니다. composition 하나를 구성 · 재구성할 때마다(새 composition 의 첫 구성,
# 파생 상태 값만 다시 셈해 스코프를 다시 실행하지 않는 처리 포함) 하나 — 스코프의 재실행은 앱 재구성 구간으로 읽는다
COMPOSITION_RECOMPOSE = "Compose:recompose"
# 프레임마다 그 프레임의 재구성 처리 전체를 감싸는 구간 — 횟수가 아니라 프레임당 시간으로 적는다
RECOMPOSER_RECOMPOSE = "Recomposer:recompose"
SECTIONS = [RENDER_VIEWPORT, PAGE_VIEWPORTS, INK_PREVIEW, DISPATCH]
RECOMPOSITION_SECTIONS = [
    COMPOSE_EDITOR_SCREEN, COMPOSE_EDITOR_SCREEN_CONTENT, COMPOSE_EDITOR_CANVAS, COMPOSE_EDITOR_CONTENT_LAYERS, COMPOSITION_RECOMPOSE
]

# 시나리오별 유효성 구간 — (필수: 횟수 중앙값 ≥ 1, 금지: 횟수 중앙값 = 0). 키는 측정 메서드 이름이다.
SCENARIO_SECTIONS: dict[str, tuple[list[str], list[str]]] = {
    "s1Pan": ([PAGE_VIEWPORTS], [DISPATCH]),
    "s2PenStroke": ([INK_PREVIEW, RENDER_VIEWPORT], []),
    "s3ElementDrag": ([DISPATCH], []),
    "s4TextSelectionEdgeScroll": ([DISPATCH, PAGE_VIEWPORTS], []),
    "s5PinchZoom": ([PAGE_VIEWPORTS], [DISPATCH]),
    "s6KeyTyping": ([DISPATCH], []),
    "s7Idle": ([], [DISPATCH]),
    # 묶음 문서 — 손가락이 묶음 · 사각형을 잡아 놓기 커밋(dispatch)까지 가야 유효(빗나가 올가미 · pan 이 되면 0)
    "s8BundleDrag": ([DISPATCH], []),
    "s9BundleDocElementDrag": ([DISPATCH], []),
}

# 120 Hz 유지 판정 구간(ms) — 8.33 의 약 ±4 %. 90 Hz 는 11.1, 60 Hz 는 16.7 이라 확실히 갈린다
EXPECTED_FRAME_MS_RANGE = (8.0, 8.7)

EXPECTED_FRAME_METRIC = "expectedFrameDurationMs"

INVALID, NO_FRAMES, NO_FRAME_METRIC, UNJUDGEABLE, PASS, FAIL, NOT_MEASURED = (
    "무효", "프레임 없음", "판정 불가(프레임 지표 없음)", "판정 불가(주사율)", "달성", "미달", "미측정")


class InputError(Exception):
    """결과 JSON 의 형식 · 시나리오 이름 오류."""


def median_of(metrics: dict, name: str) -> float | None:
    """회차 값 지표의 회차 중앙값 — 지표가 없으면 None."""
    metric = metrics.get(name)
    return None if metric is None else float(metric["median"])


def section_count(metrics: dict, section: str) -> float:
    """구간 횟수의 회차 중앙값 — 지표가 없으면 0(구간이 한 번도 열리지 않은 것과 같다)."""
    return median_of(metrics, section + "Count") or 0.0


def per_frame_ms(metrics: dict, section: str) -> float | None:
    """구간 합계 시간 ÷ 프레임 수의 회차 중앙값 — 구간 · 프레임 지표가 없거나 프레임이 0 인 회차뿐이면 None."""
    sums, frames = metrics.get(section + "SumMs"), metrics.get("frameCount")
    if sums is None or frames is None or "runs" not in sums or "runs" not in frames:
        return None
    values = sorted(float(s) / float(f) for s, f in zip(sums["runs"], frames["runs"]) if float(f) > 0)
    if not values:
        return None
    mid = len(values) // 2
    return values[mid] if len(values) % 2 else (values[mid - 1] + values[mid]) / 2


def expected_frame_ms(metrics: dict) -> float | None:
    """기대 프레임 길이(회차별 P95)의 회차 최댓값 — 지표가 없으면 None."""
    metric = metrics.get(EXPECTED_FRAME_METRIC)
    return None if metric is None else max(float(v) for v in metric["runs"])


def verdict(name: str, metrics: dict, sampled: dict) -> str:
    required, forbidden = SCENARIO_SECTIONS[name]
    if any(section_count(metrics, s) < 1 for s in required) or any(section_count(metrics, s) > 0 for s in forbidden):
        return INVALID
    frames = median_of(metrics, "frameCount")
    if not frames:
        return NO_FRAMES
    if "frameOverrunMs" not in sampled:
        return NO_FRAME_METRIC
    expected = expected_frame_ms(metrics)
    low, high = EXPECTED_FRAME_MS_RANGE
    if expected is None or not low <= expected <= high:
        return UNJUDGEABLE
    return PASS if float(sampled["frameOverrunMs"]["P95"]) <= 0 else FAIL


def rows(data: dict) -> list[dict]:
    try:
        benchmarks = data["benchmarks"]
    except (KeyError, TypeError) as e:
        raise InputError(f"benchmarks 배열이 없다: {e}") from e
    measured = {}
    for b in benchmarks:
        name = b.get("name")
        if name not in SCENARIO_SECTIONS:
            raise InputError(f"구간 표에 없는 시나리오: {name!r} — 측정 메서드 이름과 SCENARIO_SECTIONS 를 맞춘다")
        measured[name] = b
    out = []
    for name in SCENARIO_SECTIONS:
        b = measured.get(name)
        if b is None:
            out.append({"name": name, "verdict": NOT_MEASURED})
            continue
        metrics, sampled = b.get("metrics", {}), b.get("sampledMetrics", {})
        out.append({
            "name": name,
            "iterations": b.get("repeatIterations"),
            "frames": median_of(metrics, "frameCount"),
            "overrun": sampled.get("frameOverrunMs"),
            "cpu": sampled.get("frameDurationCpuMs"),
            "expected": expected_frame_ms(metrics),
            "sections": {s: section_count(metrics, s) for s in SECTIONS},
            "recompositions": {s: section_count(metrics, s) for s in RECOMPOSITION_SECTIONS},
            "recomposeMsPerFrame": per_frame_ms(metrics, RECOMPOSER_RECOMPOSE),
            "verdict": verdict(name, metrics, sampled),
        })
    return out


def fmt(value) -> str:
    return "—" if value is None else f"{value:.1f}"


def fmt2(value) -> str:
    return "—" if value is None else f"{value:.2f}"


def percentiles(sample: dict | None, keys: list[str]) -> str:
    return "—" if sample is None else " · ".join(f"{float(sample[k]):.1f}" for k in keys)


def render(data: dict, source: str) -> str:
    build = data.get("context", {}).get("build", {})
    lines = [
        "# 프레임 측정 결과",
        "",
        f"- 입력: `{source}`",
        f"- 기기: {build.get('model', '?')} · SDK {build.get('version', {}).get('sdk', '?')} · `{build.get('fingerprint', '?')}`",
        f"- 판정: frameOverrunMs P95 ≤ 0 (기대 프레임 길이가 모든 회차에서 {EXPECTED_FRAME_MS_RANGE[0]} ~ "
        f"{EXPECTED_FRAME_MS_RANGE[1]} ms 일 때)",
        "",
        "| 시나리오 | 회차 | 프레임 | overrun P50 · P90 · P95 · P99 (ms) | CPU P50 · P95 · P99 (ms) | 기대 프레임 회차 최대 (ms) "
        "| renderViewport · pageViewports · inkPreview · dispatch (횟수) "
        "| composeEditorScreen · composeEditorScreenContent · composeEditorCanvas · composeEditorContentLayers · Compose:recompose (횟수) "
        "| Recomposer:recompose (ms/프레임) | 판정 |",
        "|---|---|---|---|---|---|---|---|---|---|",
    ]
    for r in rows(data):
        if r["verdict"] == NOT_MEASURED:
            lines.append(f"| {r['name']} | — | — | — | — | — | — | — | — | {NOT_MEASURED} |")
            continue
        counts = " · ".join(f"{r['sections'][s]:.0f}" for s in SECTIONS)
        recompositions = " · ".join(f"{r['recompositions'][s]:.0f}" for s in RECOMPOSITION_SECTIONS)
        lines.append(
            f"| {r['name']} | {r['iterations']} | {fmt(r['frames'])} | {percentiles(r['overrun'], ['P50', 'P90', 'P95', 'P99'])} "
            f"| {percentiles(r['cpu'], ['P50', 'P95', 'P99'])} | {fmt(r['expected'])} | {counts} | {recompositions} "
            f"| {fmt2(r['recomposeMsPerFrame'])} | {r['verdict']} |")
    return "\n".join(lines) + "\n"


# ---------------------------------------------------------------------------
# --self-test
# ---------------------------------------------------------------------------


def _bench(name: str, frames: float = 600, p95: float = -1.0, expected: float | list[float] | None = 8.33,
           counts: dict | None = None, with_overrun: bool = True) -> dict:
    """손으로 쓴 결과 항목 — expected 가 목록이면 회차별 값(runs), 수 하나면 1 회차다."""
    metrics = {"frameCount": {"median": frames}}
    if expected is not None:
        runs = expected if isinstance(expected, list) else [expected]
        metrics[EXPECTED_FRAME_METRIC] = {"median": sorted(runs)[len(runs) // 2], "runs": runs}
    for section, count in (counts or {}).items():
        metrics[section + "Count"] = {"median": count}
    sampled = {"frameDurationCpuMs": {"P50": 4.0, "P90": 5.0, "P95": 6.0, "P99": 7.0}}
    if with_overrun:
        sampled["frameOverrunMs"] = {"P50": -4.0, "P90": -2.0, "P95": p95, "P99": 1.0}
    return {"name": name, "repeatIterations": 5, "metrics": metrics, "sampledMetrics": sampled}


def run_self_test() -> int:
    def check(cond: bool, message: str) -> None:
        if not cond:
            raise AssertionError(message)

    pan = {PAGE_VIEWPORTS: 30}
    cases = [
        # (설명, 결과 항목, 기대 판정)
        ("P95 = 0 은 달성", _bench("s1Pan", p95=0.0, counts=pan), PASS),
        ("P95 = 0.1 은 미달", _bench("s1Pan", p95=0.1, counts=pan), FAIL),
        ("필수 구간 0 은 무효", _bench("s1Pan", counts={PAGE_VIEWPORTS: 0}), INVALID),
        ("금지 구간 1 은 무효", _bench("s1Pan", counts={PAGE_VIEWPORTS: 30, DISPATCH: 1}), INVALID),
        ("구간 지표가 없으면 0 — 필수 구간 무효", _bench("s1Pan"), INVALID),
        ("기대 프레임 8.71 은 판정 불가", _bench("s1Pan", expected=8.71, counts=pan), UNJUDGEABLE),
        ("기대 프레임 8.0 은 경계 안", _bench("s1Pan", expected=8.0, counts=pan), PASS),
        ("기대 프레임 8.70 은 경계 안", _bench("s1Pan", expected=8.70, counts=pan), PASS),
        ("기대 프레임 7.99 는 판정 불가", _bench("s1Pan", expected=7.99, counts=pan), UNJUDGEABLE),
        ("5 회차 중 2 회차가 60 Hz 면 판정 불가(회차 중앙값 8.33 이어도)",
         _bench("s1Pan", expected=[8.33, 16.67, 8.33, 16.67, 8.33], counts=pan), UNJUDGEABLE),
        ("기대 프레임 없음은 판정 불가", _bench("s1Pan", expected=None, counts=pan), UNJUDGEABLE),
        ("프레임 0 은 프레임 없음", _bench("s7Idle", frames=0), NO_FRAMES),
        ("프레임 0 · overrun 없음은 프레임 없음", _bench("s7Idle", frames=0, with_overrun=False), NO_FRAMES),
        ("프레임은 있는데 overrun 없음은 지표 없음", _bench("s7Idle", with_overrun=False), NO_FRAME_METRIC),
        ("무효가 프레임 없음보다 앞선다", _bench("s7Idle", frames=0, counts={DISPATCH: 1}), INVALID),
        ("무효가 판정 불가보다 앞선다", _bench("s1Pan", expected=16.7, counts={PAGE_VIEWPORTS: 0}), INVALID),
        ("프레임 없음이 판정 불가보다 앞선다", _bench("s7Idle", frames=0, expected=16.7), NO_FRAMES),
        ("필수 구간이 둘이면 둘 다 있어야 한다",
         _bench("s2PenStroke", counts={INK_PREVIEW: 40, RENDER_VIEWPORT: 0}), INVALID),
        ("필수 구간 둘이 다 있으면 판정까지 간다",
         _bench("s2PenStroke", counts={INK_PREVIEW: 40, RENDER_VIEWPORT: 3}), PASS),
        ("묶음 끌기가 놓기 커밋에 닿지 않으면 무효", _bench("s8BundleDrag", counts={DISPATCH: 0}), INVALID),
        ("묶음 끌기가 놓기 커밋까지 가면 판정까지 간다", _bench("s8BundleDrag", p95=3.0, counts={DISPATCH: 2}), FAIL),
        ("묶음 문서 단일 끌기가 놓기 커밋까지 가면 판정까지 간다",
         _bench("s9BundleDocElementDrag", p95=0.0, counts={DISPATCH: 2}), PASS),
    ]
    for description, bench, expected in cases:
        got = rows({"benchmarks": [bench]})
        actual = next(r for r in got if r["name"] == bench["name"])["verdict"]
        check(actual == expected, f"{description}: 기대 {expected} · 실제 {actual}")

    # 일부만 잰 실행 — 나머지 시나리오는 미측정 행
    got = rows({"benchmarks": [_bench("s1Pan", counts=pan)]})
    check([r["name"] for r in got] == list(SCENARIO_SECTIONS), "행 순서가 구간 표 순서가 아니다")
    check(sum(r["verdict"] == NOT_MEASURED for r in got) == len(SCENARIO_SECTIONS) - 1, "미측정 행 수")

    # 구간 표에 없는 시나리오는 입력 오류
    try:
        rows({"benchmarks": [_bench("s1PanRenamed", counts=pan)]})
        check(False, "구간 표에 없는 시나리오를 거부하지 않았다")
    except InputError:
        pass

    # 같은 입력을 명령행으로 넣으면 종료 코드 2
    with tempfile.TemporaryDirectory() as tmp:
        path = os.path.join(tmp, "renamed.json")
        with open(path, "w", encoding="utf-8") as f:
            json.dump({"benchmarks": [_bench("s1PanRenamed", counts=pan)]}, f)
        with contextlib.redirect_stderr(io.StringIO()):
            code = main(["--json", path])
        check(code == 2, f"구간 표에 없는 시나리오의 종료 코드: 기대 2 · 실제 {code}")

    # 보고 표 — 판정 문자열과 경계 수치가 그대로 실린다
    text = render({"context": {"build": {"model": "SM-X910", "version": {"sdk": 36}, "fingerprint": "f"}},
                   "benchmarks": [_bench("s1Pan", p95=0.0, counts=pan)]}, "self-test.json")
    check("| s1Pan | 5 | 600.0 | -4.0 · -2.0 · 0.0 · 1.0 | 4.0 · 6.0 · 7.0 | 8.3 | 0 · 30 · 0 · 0 | 0 · 0 · 0 · 0 · 0 | — | 달성 |"
          in text, f"보고 표 행:\n{text}")
    check("| s7Idle | — | — | — | — | — | — | — | — | 미측정 |" in text, "미측정 행")

    # 재구성 구간 — 횟수 열과 프레임당 시간(회차별 합계 ÷ 프레임 수의 중앙값). 기록용이라 판정을 바꾸지 않는다
    recompose = _bench("s1Pan", p95=0.0, counts={PAGE_VIEWPORTS: 30, COMPOSE_EDITOR_CANVAS: 7, COMPOSITION_RECOMPOSE: 12})
    recompose["metrics"]["frameCount"]["runs"] = [600, 400, 300]
    recompose["metrics"][RECOMPOSER_RECOMPOSE + "SumMs"] = {"median": 12.0, "runs": [12.0, 20.0, 9.0]}
    text = render({"benchmarks": [recompose]}, "self-test.json")
    # 회차별 0.02 · 0.05 · 0.03 → 중앙값 0.03
    check("| 0 · 30 · 0 · 0 | 0 · 0 · 7 · 0 · 12 | 0.03 | 달성 |" in text, f"재구성 열:\n{text}")
    even = {"frameCount": {"median": 1, "runs": [100, 100]}, RECOMPOSER_RECOMPOSE + "SumMs": {"median": 0, "runs": [10.0, 30.0]}}
    check(per_frame_ms(even, RECOMPOSER_RECOMPOSE) == 0.2, "짝수 회차 중앙값은 가운데 둘의 평균(0.1 · 0.3 → 0.2)")
    check(per_frame_ms({"frameCount": {"median": 0, "runs": [0, 0]},
                        RECOMPOSER_RECOMPOSE + "SumMs": {"median": 0, "runs": [0.0, 0.0]}}, RECOMPOSER_RECOMPOSE) is None,
          "프레임 0 회차뿐이면 None")

    print("self-test: OK")
    return 0


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="프레임 측정 결과 판정 표")
    parser.add_argument("--json", help="Macrobenchmark 결과 JSON (…benchmarkData.json)")
    parser.add_argument("--out", help="보고 표를 쓸 Markdown 파일 (없으면 표준 출력만)")
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args(argv)
    if args.self_test:
        try:
            return run_self_test()
        except AssertionError as e:
            print(f"자기 검사 실패: {e}", file=sys.stderr)
            return 1
    if not args.json:
        parser.print_usage(sys.stderr)
        return 2
    try:
        with open(args.json, encoding="utf-8") as f:
            data = json.load(f)
        text = render(data, args.json)
    except (OSError, json.JSONDecodeError, InputError, KeyError, TypeError, ValueError) as e:
        print(f"입력 오류: {e}", file=sys.stderr)
        return 2
    print(text, end="")
    if args.out:
        try:
            with open(args.out, "w", encoding="utf-8") as f:
                f.write(text)
        except OSError as e:
            print(f"출력 오류: {e}", file=sys.stderr)
            return 2
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
