#!/usr/bin/env python3
"""메모리 측정 보고 도구 — `dumpsys meminfo` 원문을 해석해 증분 표를 만들고, 힙 덤프 두 개로 누수를 판정한다.

지표 · 측정 조건 · 시나리오 · 판정 정의의 정본은 QA 문서 "메모리 측정"(docs/QA/메모리측정.md)이고, 이 도구는 그 실행 정본이다
(세션 클래스 목록 · 파일명 규약 · 산식).

사용:
  python3 tools/memory_report.py meminfo <파일>...
      `adb shell dumpsys meminfo <패키지>` 원문 → 파일마다 한 줄 JSON(행 값, KiB)
  python3 tools/memory_report.py table --dir <측정 디렉터리> [--heap-limit-mib N]
      파일명 규약으로 회차 · 시점을 묶어 증분 · 중앙값 표(Markdown)
        {문서}-{시점}-r{회차}.txt — 시점 idle 이 그 회차의 기준점(Library 유휴), 그 밖의 시점은 같은 회차 idle 대비 증분
        cycle-{주기:02d}.txt     — 장시간 주기 끝의 Library 유휴
  python3 tools/memory_report.py heap-diff <첫.hprof> <끝.hprof> --cycles N [--package com.starpiece.typen]
      `hprof-conv` 로 바꾼 표준 HPROF 두 개(첫 = 1 주기 뒤, 끝 = N 주기 뒤 — 둘 다 Library 유휴)의 앱 클래스 인스턴스 수 비교
  python3 tools/memory_report.py --self-test

heap-diff 판정 (어느 하나라도 걸리면 종료 3):
  1. 세션 클래스 잔존 — 끝 덤프에 SESSION_CLASSES 의 인스턴스가 있다(Library 유휴에는 열린 문서가 하나도 남지 않아야 한다)
  2. 주기 비례 증가 — 앱 패키지 클래스 중 (끝 − 첫) ≥ cycles − 1 인 것(주기마다 하나씩 남는 클래스). 누수 후보이며, 덤프를
     열어 참조 경로를 본 뒤 누수 여부를 판정한다

세션 클래스는 문서를 한 번이라도 열었으면 적재돼 있다. 끝 덤프에 적재된 클래스로 없으면 이름이 낡았거나 문서를 열지 않은 측정이라
"인스턴스 0" 이 통과를 뜻하지 않는다 — 해석 실패로 끝낸다.

종료 코드: 0 성공 · 1 해석 실패(찾을 행 · 열 · 세션 클래스가 없음, 모르는 HPROF 하위 태그) · 2 인자 오류 · 3 heap-diff 판정 걸림
"""

from __future__ import annotations

import argparse
import json
import os
import re
import statistics
import struct
import sys
import tempfile

# 문서를 열 때마다 생기고 문서가 닫히면 사라져야 하는 클래스 — 편집 세션(앞의 둘)과 3.0 컨테이너 열기(뒤의 둘 — 썸네일 · PDF
# 같은 일회 읽기도 만든다)
SESSION_CLASSES = (
    "com.starpiece.typen.application.viewmodel.EditorViewModel",
    "com.starpiece.typen.application.residency.ResidencyController",
    "com.starpiece.typen.document.storage.adapter.typen.session.SessionBodyStore",
    "com.starpiece.typen.document.storage.adapter.typen.session.ContainerSession",
)
DEFAULT_PACKAGE = "com.starpiece.typen"

FILE_PATTERN = re.compile(r"^(?P<doc>.+)-(?P<point>[a-z]+)-r(?P<round>\d+)\.txt$")
CYCLE_PATTERN = re.compile(r"^cycle-(?P<cycle>\d+)\.txt$")
IDLE_POINT = "idle"


class ParseError(Exception):
    """원문 해석 실패 — 추정 값을 내지 않는다."""


# ---------------------------------------------------------------------------
# meminfo
# ---------------------------------------------------------------------------

SUMMARY_KEYS = {
    "Java Heap": "javaHeap",
    "Native Heap": "nativeHeap",
    "Code": "code",
    "Stack": "stack",
    "Graphics": "graphics",
    "Private Other": "privateOther",
    "System": "system",
}
GRAPHICS_ROWS = {"EGL mtrack": "eglMtrack", "GL mtrack": "glMtrack", "Gfx dev": "gfxDev"}
HEAP_ROWS = {"Native Heap": "nativeHeapRow", "Dalvik Heap": "dalvikHeapRow"}


def _header_columns(line1: str, line2: str) -> list[tuple[int, str]]:
    """두 줄 머리 — 낱말이 오른쪽 정렬이라 두 줄의 같은 끝 위치 낱말을 합쳐 열 이름을 만든다. (끝 위치, 이름) 목록."""
    tops = {m.end(): m.group() for m in re.finditer(r"\S+", line1)}
    columns = []
    for m in re.finditer(r"\S+", line2):
        top = tops.get(m.end())
        if top is None:
            raise ParseError(f"머리 두 줄의 열 끝이 맞지 않는다: {m.group()!r}")
        columns.append((m.end(), f"{top} {m.group()}"))
    return columns


def _row_values(line: str, columns: list[tuple[int, str]]) -> tuple[str, dict[str, int]]:
    """행 → (이름, {열 이름: 값}). 값은 끝 위치가 열 끝과 같은 숫자만 받는다."""
    first = re.search(r"\s\d+(\s|$)", line)
    if first is None:
        raise ParseError(f"숫자 없는 행: {line!r}")
    label = line[:first.start()].strip()
    by_end = dict(columns)
    values = {}
    for m in re.finditer(r"\d+", line[first.start():]):
        end = first.start() + m.end()
        name = by_end.get(end)
        if name is None:
            raise ParseError(f"열에 맞지 않는 값: {label!r} {m.group()} (끝 {end})")
        values[name] = int(m.group())
    return label, values


def parse_meminfo(text: str) -> dict:
    """`dumpsys meminfo <패키지>` 원문 → 행 값(KiB). 필수 값(TOTAL PSS · 두 힙 행 · App Summary)이 없으면 ParseError."""
    lines = text.splitlines()
    header = next((i for i, line in enumerate(lines) if re.match(r"^\s+Pss\s+Private", line)), None)
    if header is None:
        raise ParseError("행 표 머리(Pss Private …)가 없다")
    columns = _header_columns(lines[header], lines[header + 1])
    rows: dict[str, dict[str, int]] = {}
    for line in lines[header + 3:]:
        if not line.strip():
            break
        label, values = _row_values(line, columns)
        rows[label] = values

    result: dict = {}
    for label, key in HEAP_ROWS.items():
        row = rows.get(label)
        if row is None or "Pss Total" not in row or "Heap Alloc" not in row:
            raise ParseError(f"{label} 행 또는 Pss Total · Heap Alloc 열이 없다")
        result[key] = {"pssTotal": row["Pss Total"], "heapSize": row.get("Heap Size"),
                       "heapAlloc": row["Heap Alloc"], "heapFree": row.get("Heap Free")}
    result["graphicsRows"] = {key: rows[label]["Pss Total"] if label in rows else None
                              for label, key in GRAPHICS_ROWS.items()}

    summary = {}
    for label, key in SUMMARY_KEYS.items():
        m = re.search(rf"^\s*{re.escape(label)}:\s+(\d+)", text, re.MULTILINE)
        if m is None:
            raise ParseError(f"App Summary 의 {label} 이 없다")
        summary[key] = int(m.group(1))
    result["summary"] = summary
    m = re.search(r"TOTAL PSS:\s+(\d+)", text)
    if m is None:
        raise ParseError("TOTAL PSS 가 없다")
    result["totalPss"] = int(m.group(1))
    m = re.search(r"TOTAL RSS:\s+(\d+)", text)
    result["totalRss"] = int(m.group(1)) if m else None

    bitmaps = {}
    for label, key in (("Bitmap (malloced)", "malloced"), ("Bitmap (nonmalloced)", "nonmalloced")):
        m = re.search(rf"^\s*{re.escape(label)}:\s+(\d+)\s+(\d+)", text, re.MULTILINE)
        bitmaps[key] = {"count": int(m.group(1)), "totalKb": int(m.group(2))} if m else None
    result["bitmaps"] = bitmaps
    return result


def read_meminfo(path: str) -> dict:
    with open(path, encoding="utf-8", errors="replace") as f:
        try:
            return parse_meminfo(f.read())
        except ParseError as e:
            raise ParseError(f"{path}: {e}") from None


# ---------------------------------------------------------------------------
# table
# ---------------------------------------------------------------------------


def _mib(kib: float) -> str:
    return f"{kib / 1024:.1f}"


def _spread(values: list[int]) -> str:
    return f"{min(values):,} ~ {max(values):,}" if len(values) > 1 else "—"


def build_table(directory: str, heap_limit_mib: float | None) -> str:
    """측정 디렉터리 → Markdown 표. 증분 = 시점 TOTAL PSS − 같은 회차 idle TOTAL PSS, 회차 중앙값."""
    samples: dict[tuple[str, str, int], dict] = {}
    cycles: dict[int, dict] = {}
    for name in sorted(os.listdir(directory)):
        path = os.path.join(directory, name)
        if m := CYCLE_PATTERN.match(name):
            cycles[int(m.group("cycle"))] = read_meminfo(path)
        elif m := FILE_PATTERN.match(name):
            samples[(m.group("doc"), m.group("point"), int(m.group("round")))] = read_meminfo(path)
        elif name.endswith(".txt"):
            print(f"규약 밖 파일 — 표에 넣지 않는다: {name}", file=sys.stderr)
    if not samples and not cycles:
        raise ParseError(f"규약에 맞는 측정 파일이 없다: {directory}")

    out = []
    if samples:
        out.append("| 문서 | 시점 | 회차 | 증분 PSS 중앙값 KiB (MiB) | 회차 범위 | idle PSS 중앙값 | Dalvik Heap Alloc 중앙값 "
                   "| Dalvik Heap Alloc 증분 중앙값 | Graphics 증분 중앙값 | Native Heap Alloc 중앙값 |"
                   + (" Dalvik ÷ 힙 상한 |" if heap_limit_mib else ""))
        out.append("|---|---|---|---|---|---|---|---|---|---|" + ("---|" if heap_limit_mib else ""))
        docs = sorted({d for d, _, _ in samples})
        for doc in docs:
            points = sorted({p for d, p, _ in samples if d == doc and p != IDLE_POINT})
            for point in points:
                rounds = sorted(r for d, p, r in samples if d == doc and p == point)
                increments, idles, dalvik, dalvik_increments, graphics, native = [], [], [], [], [], []
                for r in rounds:
                    idle = samples.get((doc, IDLE_POINT, r))
                    if idle is None:
                        raise ParseError(f"기준점 없음: {doc}-{IDLE_POINT}-r{r}.txt")
                    sample = samples[(doc, point, r)]
                    increments.append(sample["totalPss"] - idle["totalPss"])
                    idles.append(idle["totalPss"])
                    dalvik.append(sample["dalvikHeapRow"]["heapAlloc"])
                    dalvik_increments.append(sample["dalvikHeapRow"]["heapAlloc"] - idle["dalvikHeapRow"]["heapAlloc"])
                    graphics.append(sample["summary"]["graphics"] - idle["summary"]["graphics"])
                    native.append(sample["nativeHeapRow"]["heapAlloc"])
                inc = statistics.median(increments)
                row = (f"| {doc} | {point} | {len(rounds)} | {inc:,.0f} ({_mib(inc)}) | {_spread(increments)} "
                       f"| {statistics.median(idles):,.0f} | {statistics.median(dalvik):,.0f} "
                       f"| {statistics.median(dalvik_increments):,.0f} "
                       f"| {statistics.median(graphics):,.0f} | {statistics.median(native):,.0f} |")
                if heap_limit_mib:
                    row += f" {statistics.median(dalvik) / (heap_limit_mib * 1024) * 100:.1f} % |"
                out.append(row)
    if cycles:
        if out:
            out.append("")
        first_cycle, last_cycle = min(cycles), max(cycles)
        first, last = cycles[first_cycle]["totalPss"], cycles[last_cycle]["totalPss"]
        out.append("| 주기 | TOTAL PSS KiB | Dalvik Heap Alloc | Graphics |")
        out.append("|---|---|---|---|")
        for c in sorted(cycles):
            s = cycles[c]
            out.append(f"| {c} | {s['totalPss']:,} | {s['dalvikHeapRow']['heapAlloc']:,} | {s['summary']['graphics']:,} |")
        out.append("")
        out.append(f"장시간 증가율 (주기 {first_cycle} → {last_cycle}): {(last - first) / first * 100:+.2f} % "
                   f"({first:,} → {last:,} KiB)")
    return "\n".join(out)


# ---------------------------------------------------------------------------
# HPROF
# ---------------------------------------------------------------------------

BASIC_SIZES = {4: 1, 5: 2, 6: 4, 7: 8, 8: 1, 9: 2, 10: 4, 11: 8}  # 2 (object) 는 id 크기


class HprofHistogram:
    """표준 HPROF 의 클래스별 INSTANCE DUMP 수 · 얕은 바이트와, 인스턴스가 없어도 남는 적재된 클래스(LOAD CLASS)의 이름."""

    def __init__(self, counts: dict[str, int], shallow: dict[str, int], loaded: set[str]):
        self.counts = counts
        self.shallow = shallow
        self.loaded = loaded


def parse_hprof(data: bytes) -> HprofHistogram:
    nul = data.find(b"\0")
    if nul < 0 or not data.startswith(b"JAVA PROFILE"):
        raise ParseError("HPROF 머리가 아니다")
    pos = nul + 1
    (id_size,) = struct.unpack_from(">I", data, pos)
    if id_size not in (4, 8):
        raise ParseError(f"id 크기 {id_size}")
    pos += 4 + 8
    id_fmt = ">I" if id_size == 4 else ">Q"
    end_all = len(data)

    def read_id(p: int) -> int:
        return struct.unpack_from(id_fmt, data, p)[0]

    strings: dict[int, str] = {}
    class_names: dict[int, int] = {}
    counts: dict[int, int] = {}
    shallow: dict[int, int] = {}

    def type_size(t: int) -> int:
        if t == 2:
            return id_size
        if t not in BASIC_SIZES:
            raise ParseError(f"모르는 기본형 {t}")
        return BASIC_SIZES[t]

    def heap_dump(p: int, end: int) -> None:
        I = id_size
        while p < end:
            sub = data[p]
            p += 1
            if sub in (0xFF, 0x05, 0x07, 0x89, 0x8A, 0x8B, 0x8C, 0x8D, 0x90):
                p += I
            elif sub == 0x01:
                p += 2 * I
            elif sub in (0x02, 0x03, 0x08, 0x8E):
                p += I + 8
            elif sub in (0x04, 0x06):
                p += I + 4
            elif sub == 0x20:  # CLASS DUMP
                p += I + 4 + 6 * I + 4
                (n,) = struct.unpack_from(">H", data, p)
                p += 2
                for _ in range(n):
                    t = data[p + 2]
                    p += 3 + type_size(t)
                (n,) = struct.unpack_from(">H", data, p)
                p += 2
                for _ in range(n):
                    t = data[p + I]
                    p += I + 1 + type_size(t)
                (n,) = struct.unpack_from(">H", data, p)
                p += 2 + n * (I + 1)
            elif sub == 0x21:  # INSTANCE DUMP
                class_id = read_id(p + I + 4)
                (length,) = struct.unpack_from(">I", data, p + 2 * I + 4)
                counts[class_id] = counts.get(class_id, 0) + 1
                shallow[class_id] = shallow.get(class_id, 0) + length
                p += 2 * I + 8 + length
            elif sub == 0x22:  # OBJ ARRAY
                (n,) = struct.unpack_from(">I", data, p + I + 4)
                p += 2 * I + 8 + n * I
            elif sub == 0x23:  # PRIM ARRAY
                (n,) = struct.unpack_from(">I", data, p + I + 4)
                t = data[p + I + 8]
                p += I + 9 + n * type_size(t)
            elif sub == 0xC3:  # PRIMITIVE ARRAY NODATA (안드로이드)
                p += I + 9
            elif sub == 0xFE:  # HEAP DUMP INFO (안드로이드)
                p += 4 + I
            else:
                raise ParseError(f"모르는 HEAP DUMP 하위 태그 0x{sub:02X} (위치 {p - 1})")
        if p != end:
            raise ParseError(f"HEAP DUMP 레코드 끝 불일치 ({p} ≠ {end})")

    while pos < end_all:
        tag = data[pos]
        (length,) = struct.unpack_from(">I", data, pos + 5)
        body = pos + 9
        end = body + length
        if end > end_all:
            raise ParseError(f"레코드 길이가 파일을 넘는다 (태그 0x{tag:02X})")
        if tag == 0x01:
            strings[read_id(body)] = data[body + id_size:end].decode("utf-8", errors="replace")
        elif tag == 0x02:
            class_names[read_id(body + 4)] = read_id(body + 8 + id_size)
        elif tag in (0x0C, 0x1C):
            heap_dump(body, end)
        pos = end

    def name_of(class_id: int) -> str:
        name_id = class_names.get(class_id)
        if name_id is None or name_id not in strings:
            return f"<class 0x{class_id:x}>"
        return strings[name_id].replace("/", ".")

    named_counts: dict[str, int] = {}
    named_shallow: dict[str, int] = {}
    for class_id, n in counts.items():
        name = name_of(class_id)
        named_counts[name] = named_counts.get(name, 0) + n
        named_shallow[name] = named_shallow.get(name, 0) + shallow[class_id]
    return HprofHistogram(named_counts, named_shallow, {name_of(class_id) for class_id in class_names})


def read_hprof(path: str) -> HprofHistogram:
    with open(path, "rb") as f:
        try:
            return parse_hprof(f.read())
        except (ParseError, struct.error, IndexError) as e:
            raise ParseError(f"{path}: {e}") from None


def heap_diff(first: HprofHistogram, last: HprofHistogram, cycles: int, package: str) -> tuple[str, bool]:
    """(보고 Markdown, 판정 걸림 여부)."""
    missing = [c for c in SESSION_CLASSES if c not in last.loaded]
    if missing:
        raise ParseError("끝 덤프에 적재되지 않은 세션 클래스 — SESSION_CLASSES 의 이름이 코드와 다르거나 문서를 열지 않았다: "
                         + ", ".join(missing))
    lines = []
    hit = False
    remaining = [(c, last.counts.get(c, 0)) for c in SESSION_CLASSES]
    lines.append("규칙 1 — 세션 클래스 잔존 (끝 덤프):")
    for name, n in remaining:
        lines.append(f"  {'걸림' if n else '통과'}  {name}: {n}")
        hit |= n > 0

    prefix = package + "."
    threshold = cycles - 1
    grown = sorted(((name, first.counts.get(name, 0), n) for name, n in last.counts.items()
                    if name.startswith(prefix) and n - first.counts.get(name, 0) >= threshold),
                   key=lambda t: t[1] - t[2])
    lines.append(f"규칙 2 — 주기 비례 증가 (끝 − 첫 ≥ {threshold}, 패키지 {package}): 후보 {len(grown)}")
    for name, a, b in grown:
        lines.append(f"  후보  {name}: {a} → {b} (+{b - a})")
    hit |= bool(grown) and threshold > 0

    app = sorted(((name, first.counts.get(name, 0), n) for name, n in last.counts.items() if name.startswith(prefix)),
                 key=lambda t: -(t[2] - t[1]))[:20]
    lines.append("앱 클래스 증가 상위 20 (첫 → 끝):")
    for name, a, b in app:
        lines.append(f"  {name}: {a} → {b} ({b - a:+d})")
    return "\n".join(lines), hit


# ---------------------------------------------------------------------------
# --self-test
# ---------------------------------------------------------------------------

SELF_TEST_MEMINFO = """\
Applications Memory Usage (in Kilobytes):
Uptime: 1 Realtime: 2

** MEMINFO in pid 123 [com.starpiece.typen] **
                   Pss  Private  Private  SwapPss      Rss     Heap     Heap     Heap
                 Total    Dirty    Clean    Dirty    Total     Size    Alloc     Free
                ------   ------   ------   ------   ------   ------   ------   ------
  Native Heap    22217    22100      100        0    24000    40000    30123     9877
  Dalvik Heap     9904     9800      100        0    11000    20000    12213     7787
 Dalvik Other     3000     2900        0        0     3500
   EGL mtrack    97072    97072        0        0    97072
    GL mtrack    34016    34016        0        0    34016
        TOTAL   341344   300000    10000        0   400000    60000    42336    17664

 App Summary
                       Pss(KB)                        Rss(KB)
                        ------                         ------
           Java Heap:    15000                          16000
         Native Heap:    22100                          24000
                Code:    40000                          90000
               Stack:     1000                           1100
            Graphics:   142460                         142460
       Private Other:     5000
              System:   115784
             Unknown:                                    1000

           TOTAL PSS:   341344            TOTAL RSS:   400000       TOTAL SWAP PSS:        0

 Native Allocations
                         Count                       Total(kB)
                        ------                         ------
   Bitmap (malloced):        3                           4096
Bitmap (nonmalloced):        2                           1024
"""


def _hprof_bytes(classes: dict[str, int], extra_skips: bool = True) -> bytes:
    """작은 HPROF — STRING · LOAD CLASS · HEAP DUMP SEGMENT(CLASS DUMP · INSTANCE DUMP, 건너뛸 루트 · 배열)."""
    id_fmt = ">I"
    out = bytearray(b"JAVA PROFILE 1.0.3\0") + struct.pack(">IQ", 4, 0)

    def record(tag: int, body: bytes) -> None:
        out.extend(struct.pack(">BII", tag, 0, len(body)) + body)

    seg = bytearray()
    next_id = 0x100
    for index, (name, n) in enumerate(classes.items()):
        string_id, class_id = next_id, next_id + 1
        next_id += 2
        record(0x01, struct.pack(id_fmt, string_id) + name.replace(".", "/").encode())
        record(0x02, struct.pack(">I", index + 1) + struct.pack(id_fmt, class_id) + struct.pack(">I", 0)
               + struct.pack(id_fmt, string_id))
        # CLASS DUMP — 상수 풀 1(int) · 정적 필드 1(object) · 인스턴스 필드 1
        seg += bytes([0x20]) + struct.pack(id_fmt, class_id) + struct.pack(">I", 0) + struct.pack(">6I", *[0] * 6)
        seg += struct.pack(">I", 8) + struct.pack(">H", 1) + struct.pack(">HB", 0, 10) + struct.pack(">i", 7)
        seg += struct.pack(">H", 1) + struct.pack(id_fmt, string_id) + bytes([2]) + struct.pack(id_fmt, 0)
        seg += struct.pack(">H", 1) + struct.pack(id_fmt, string_id) + bytes([10])
        for _ in range(n):
            obj = next_id
            next_id += 1
            seg += bytes([0x21]) + struct.pack(id_fmt, obj) + struct.pack(">I", 0) + struct.pack(id_fmt, class_id)
            seg += struct.pack(">I", 8) + bytes(8)
    if extra_skips:
        seg += bytes([0xFF]) + struct.pack(id_fmt, 1)  # ROOT UNKNOWN
        seg += bytes([0x08]) + struct.pack(id_fmt, 1) + struct.pack(">II", 0, 0)  # ROOT THREAD OBJECT
        seg += bytes([0x8E]) + struct.pack(id_fmt, 1) + struct.pack(">II", 0, 0)  # ROOT JNI MONITOR (안드로이드)
        seg += bytes([0xFE]) + struct.pack(">I", 1) + struct.pack(id_fmt, 0)  # HEAP DUMP INFO (안드로이드)
        seg += bytes([0x22]) + struct.pack(id_fmt, 2) + struct.pack(">I", 0) + struct.pack(">I", 2) \
            + struct.pack(id_fmt, 0) + struct.pack(">2I", 0, 0)  # OBJ ARRAY 2
        seg += bytes([0x23]) + struct.pack(id_fmt, 3) + struct.pack(">I", 0) + struct.pack(">I", 3) + bytes([5]) \
            + bytes(6)  # PRIM ARRAY char × 3
        seg += bytes([0xC3]) + struct.pack(id_fmt, 4) + struct.pack(">I", 0) + struct.pack(">I", 9) + bytes([8])
    record(0x1C, bytes(seg))
    record(0x2C, b"")
    return bytes(out)


def run_self_test() -> int:
    def check(cond: bool, message: str) -> None:
        if not cond:
            raise ParseError(f"self-test: {message}")

    m = parse_meminfo(SELF_TEST_MEMINFO)
    check(m["totalPss"] == 341344 and m["totalRss"] == 400000, f"TOTAL: {m['totalPss']} {m['totalRss']}")
    check(m["dalvikHeapRow"] == {"pssTotal": 9904, "heapSize": 20000, "heapAlloc": 12213, "heapFree": 7787},
          f"Dalvik 행: {m['dalvikHeapRow']}")
    check(m["nativeHeapRow"] == {"pssTotal": 22217, "heapSize": 40000, "heapAlloc": 30123, "heapFree": 9877},
          f"Native 행: {m['nativeHeapRow']}")
    check(m["summary"] == {"javaHeap": 15000, "nativeHeap": 22100, "code": 40000, "stack": 1000, "graphics": 142460,
                           "privateOther": 5000, "system": 115784}, f"App Summary: {m['summary']}")
    check(m["graphicsRows"] == {"eglMtrack": 97072, "glMtrack": 34016, "gfxDev": None}, f"Graphics 행: {m['graphicsRows']}")
    check(m["bitmaps"] == {"malloced": {"count": 3, "totalKb": 4096}, "nonmalloced": {"count": 2, "totalKb": 1024}},
          f"Bitmap: {m['bitmaps']}")
    try:
        parse_meminfo(SELF_TEST_MEMINFO.replace("  Dalvik Heap", "  Dalvik Heep"))
        check(False, "Dalvik Heap 행이 없는데 해석했다")
    except ParseError as e:
        check("Dalvik Heap" in str(e), str(e))
    try:
        parse_meminfo(SELF_TEST_MEMINFO.replace("    12213", "   12213 "))
        check(False, "열 끝이 어긋난 값을 받았다")
    except ParseError as e:
        check("열에 맞지 않는 값" in str(e), str(e))

    # table — 회차 3 · 시점 open, 증분 중앙값 = 중앙(100, 300, 200) = 200, Dalvik Heap Alloc 증분 = 중앙(300, 100, 200) = 200
    with tempfile.TemporaryDirectory() as d:
        def put(name: str, total: int, graphics: int = 142460, dalvik_alloc: int = 12213) -> None:
            text = SELF_TEST_MEMINFO.replace("341344", f"{total:>6}").replace("   142460", f"{graphics:>9}") \
                .replace(" 12213 ", f" {dalvik_alloc:>5} ")
            with open(os.path.join(d, name), "w", encoding="utf-8") as f:
                f.write(text)
        for r, (idle, opened, alloc) in enumerate(((1000, 1100, 12513), (1010, 1310, 12313), (990, 1190, 12413)), 1):
            put(f"scale-text-idle-r{r}.txt", idle)
            put(f"scale-text-open-r{r}.txt", opened, graphics=142460 + 10 * r, dalvik_alloc=alloc)
        put("cycle-01.txt", 2000)
        put("cycle-20.txt", 2100)
        table = build_table(d, heap_limit_mib=512)
        check("| scale-text | open | 3 | 200 (0.2) | 100 ~ 300 | 1,000 | 12,413 | 200 | 20 | 30,123 | 2.4 % |" in table,
              f"table 행:\n{table}")
        check("장시간 증가율 (주기 1 → 20): +5.00 % (2,000 → 2,100 KiB)" in table, f"장시간 줄:\n{table}")
        os.remove(os.path.join(d, "scale-text-idle-r2.txt"))
        try:
            build_table(d, None)
            check(False, "기준점 없는 회차를 받았다")
        except ParseError as e:
            check("기준점 없음" in str(e), str(e))

    # HPROF — 클래스별 수 {A: 3, B: 2}, 건너뛰는 루트 · 배열 · 안드로이드 확장 레코드
    h = parse_hprof(_hprof_bytes({"com.starpiece.typen.A": 3, "com.starpiece.typen.B": 2}))
    check(h.counts == {"com.starpiece.typen.A": 3, "com.starpiece.typen.B": 2}, f"HPROF 수: {h.counts}")
    check(h.shallow == {"com.starpiece.typen.A": 24, "com.starpiece.typen.B": 16}, f"HPROF 얕은 바이트: {h.shallow}")
    bad = bytearray(_hprof_bytes({"com.starpiece.typen.A": 1}, extra_skips=False))
    seg_tag = bad.index(bytes([0x1C, 0, 0, 0, 0]))
    bad[seg_tag + 9] = 0x77  # 첫 하위 태그를 모르는 값으로
    try:
        parse_hprof(bytes(bad))
        check(False, "모르는 하위 태그를 건너뛰었다")
    except ParseError as e:
        check("0x77" in str(e), str(e))

    # heap-diff 규칙 1 · 2 — 걸리는 쌍 · 안 걸리는 쌍
    base = {"com.starpiece.typen.A": 3, "com.starpiece.typen.Leaky": 1, "java.lang.String": 10,
            **{name: 0 for name in SESSION_CLASSES}}
    first = parse_hprof(_hprof_bytes(base))
    _, hit = heap_diff(first, parse_hprof(_hprof_bytes({**base, "com.starpiece.typen.Leaky": 1})), 20, DEFAULT_PACKAGE)
    check(not hit, "변화 없는 쌍이 걸렸다")
    report, hit = heap_diff(first, parse_hprof(_hprof_bytes({**base, "com.starpiece.typen.Leaky": 20})), 20,
                            DEFAULT_PACKAGE)
    check(hit and "후보  com.starpiece.typen.Leaky: 1 → 20 (+19)" in report, f"규칙 2 미검출:\n{report}")
    _, hit = heap_diff(first, parse_hprof(_hprof_bytes({**base, "com.starpiece.typen.Leaky": 19})), 20, DEFAULT_PACKAGE)
    check(not hit, "규칙 2 문턱(+18 < 19)에서 걸렸다")
    _, hit = heap_diff(first, parse_hprof(_hprof_bytes({**base, "java.lang.String": 100})), 20, DEFAULT_PACKAGE)
    check(not hit, "패키지 밖 클래스가 규칙 2 에 걸렸다")
    report, hit = heap_diff(first, parse_hprof(_hprof_bytes({**base, SESSION_CLASSES[0]: 1})), 20, DEFAULT_PACKAGE)
    check(hit and f"걸림  {SESSION_CLASSES[0]}: 1" in report, f"규칙 1 미검출:\n{report}")
    try:
        heap_diff(first, parse_hprof(_hprof_bytes({k: v for k, v in base.items() if k != SESSION_CLASSES[-1]})), 20,
                  DEFAULT_PACKAGE)
        check(False, "적재되지 않은 세션 클래스를 인스턴스 0 으로 통과시켰다")
    except ParseError as e:
        check(SESSION_CLASSES[-1] in str(e) and SESSION_CLASSES[0] not in str(e), str(e))

    print("self-test: OK")
    return 0


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="메모리 측정 보고 도구 (meminfo 해석 · 증분 표 · 힙 덤프 비교)")
    parser.add_argument("--self-test", action="store_true")
    sub = parser.add_subparsers(dest="command")
    p_meminfo = sub.add_parser("meminfo")
    p_meminfo.add_argument("files", nargs="+")
    p_table = sub.add_parser("table")
    p_table.add_argument("--dir", required=True)
    p_table.add_argument("--heap-limit-mib", type=float)
    p_diff = sub.add_parser("heap-diff")
    p_diff.add_argument("first")
    p_diff.add_argument("last")
    p_diff.add_argument("--cycles", type=int, required=True)
    p_diff.add_argument("--package", default=DEFAULT_PACKAGE)
    try:
        args = parser.parse_args(argv)
    except SystemExit as e:
        return 2 if e.code else 0
    try:
        if args.self_test:
            return run_self_test()
        if args.command == "meminfo":
            for path in args.files:
                print(json.dumps({"file": path, **read_meminfo(path)}, ensure_ascii=False))
            return 0
        if args.command == "table":
            print(build_table(args.dir, args.heap_limit_mib))
            return 0
        if args.command == "heap-diff":
            if args.cycles < 2:
                print("--cycles 는 2 이상", file=sys.stderr)
                return 2
            report, hit = heap_diff(read_hprof(args.first), read_hprof(args.last), args.cycles, args.package)
            print(report)
            return 3 if hit else 0
        parser.print_usage(sys.stderr)
        return 2
    except ParseError as e:
        print(f"해석 실패: {e}", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
