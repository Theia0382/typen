#!/usr/bin/env python3
"""수식 엔진 Rust 크레이트 고지 생성기.

`core/formula/src/main/rust/typen-formula` 의 `cargo metadata`(잠금 파일 기준, 대상 aarch64-linux-android)에서 Android
라이브러리에 링크되는 크레이트를 골라 번들 고지 `app/src/main/assets/LICENSE.txt` 의 PART 4 를 만들고, 고지에서 뺀 잠금
파일 패키지를 사유와 함께 `notice-excluded.txt` 에 적는다. 두 파일은 손으로 고치지 않는다 — 잠금 파일이 바뀌면 다시 만든다
(단위 테스트 BundledLicenseNoticeGuardTest 가 잠금 파일 sha256 · 패키지 집합으로 대조한다).

- 링크 대상 = 크레이트에서 normal 의존만 따라간 폐포 가운데 cargo 가 대상 플랫폼 빌드에서 실제로 컴파일하는 것
  (`cargo tree` — 빌드와 같은 기능 해석). proc-macro 크레이트와 그 의존은 빌드 시점에만 쓰여 빠지고, `cargo metadata` 의
  resolve 에 남아도 기능이 켜지지 않은 선택 의존은 컴파일되지 않아 빠진다.
- 선택 라이선스(`A OR B`)는 Apache-2.0 → MIT → 첫 선택지 순으로 고른다(Apache-2.0 전문은 PART 2 에 있다).
- 크레이트마다 레지스트리 소스의 라이선스 파일에서 저작권 줄을 뽑고, 없으면 Cargo authors 를 적는다.
- 라이선스 전문은 종류마다 한 번, 실제 크레이트가 배포하는 파일에서 가져온다. 고지 의무가 없는 라이선스(0BSD · CC0-1.0 ·
  Unlicense)는 파일이 없으면 이름과 SPDX 주소만 적는다.
- NOTICE 파일이 있는 크레이트는 그 전문을 싣는다(Apache License 2.0 4 항 d).

사용:
  python3 tools/rust_crate_notice.py --write   고지 PART 4 · 제외 목록을 다시 쓴다
  python3 tools/rust_crate_notice.py --check   다시 만든 결과가 파일과 다르면 종료 코드 1

레지스트리 위치는 cargo 와 같이 CARGO_HOME(기본 ~/.cargo)을 따른다. 레지스트리에 소스가 없으면 먼저 크레이트를 빌드한다.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CRATE = ROOT / "core/formula/src/main/rust/typen-formula"
LOCK = CRATE / "Cargo.lock"
EXCLUDED = CRATE / "notice-excluded.txt"
NOTICE = ROOT / "app/src/main/assets/LICENSE.txt"
TARGET = "aarch64-linux-android"

RULE = "-" * 64
PART4_TITLE = "PART 4 — Formula Engine (Rust crates)"
PART4_HEADER = f"{RULE}\n{PART4_TITLE}\n{RULE}\n"

PREFERRED = ["Apache-2.0", "MIT"]
NO_ATTRIBUTION = {"0BSD", "CC0-1.0", "Unlicense"}

# 라이선스 파일의 종류 판별 — 전문을 가져올 때만 쓴다. 순서대로 처음 맞는 것.
TEXT_MARKERS = [
    ("Unicode-3.0", lambda t: "UNICODE LICENSE V3" in t),
    ("MIT", lambda t: "Permission is hereby granted, free of charge" in t),
    ("Zlib", lambda t: "Permission is granted to anyone to use this software for any purpose" in t),
    ("BSD-3-Clause", lambda t: "Redistribution and use in source and binary forms" in t
        and ("Neither the name" in t or "endorse or promote" in t)),
    ("BSD-2-Clause", lambda t: "Redistribution and use in source and binary forms" in t
        and "Neither the name" not in t and "endorse or promote" not in t),
    ("0BSD", lambda t: "with or without fee is hereby granted" in t and "appear in all copies" not in t),
]

COPYRIGHT_LINE = re.compile(r"^\s*(copyright\b|©)", re.IGNORECASE)
NOT_A_HOLDER = re.compile(
    r"copyright\s+(notice|notices|holder|holders|owner|owners|license|statement|and|law|\[|<|\{)", re.IGNORECASE)


def cargo_metadata() -> dict:
    out = subprocess.run(
        ["cargo", "metadata", "--format-version", "1", "--locked", "--offline", "--filter-platform", TARGET],
        cwd=CRATE, check=True, capture_output=True, text=True,
    )
    return json.loads(out.stdout)


def built_packages() -> set[tuple[str, str]]:
    """대상 플랫폼 빌드가 컴파일하는 크레이트(이름, 판) — proc-macro 와 그 의존을 뺀 normal 의존, 크레이트 자신 포함."""
    out = subprocess.run(
        ["cargo", "tree", "-e", "normal,no-proc-macro", "--target", TARGET, "--prefix", "none", "--format", "{p}",
         "--locked", "--offline"],
        cwd=CRATE, check=True, capture_output=True, text=True,
    )
    built: set[tuple[str, str]] = set()
    for line in out.stdout.splitlines():
        parts = line.split()
        if len(parts) >= 2 and parts[1].startswith("v"):
            built.add((parts[0], parts[1][1:]))
    if not built:
        raise SystemExit("cargo tree printed no packages")
    return built


def lock_packages(lock_text: str) -> list[tuple[str, str]]:
    names = re.findall(r'^\[\[package\]\]\nname = "([^"]+)"\nversion = "([^"]+)"', lock_text, re.MULTILINE)
    return sorted(set(names))


# ── 라이선스 표현 ────────────────────────────────────────────────────────────────────────────────────

def _tokens(expr: str) -> list[str]:
    return re.findall(r"\(|\)|[^\s()]+", expr.replace("/", " OR "))


def _parse(tokens: list[str]):
    """or_expr := and_expr (OR and_expr)* ; and_expr := atom (AND atom)* ; atom := ID [WITH ID] | ( or_expr )"""
    pos = 0

    def atom():
        nonlocal pos
        if tokens[pos] == "(":
            pos += 1
            node = or_expr()
            pos += 1  # ")"
            return node
        ident = tokens[pos]
        pos += 1
        if pos < len(tokens) and tokens[pos] == "WITH":
            ident = f"{ident} WITH {tokens[pos + 1]}"
            pos += 2
        return ident

    def and_expr():
        nonlocal pos
        parts = [atom()]
        while pos < len(tokens) and tokens[pos] == "AND":
            pos += 1
            parts.append(atom())
        return parts[0] if len(parts) == 1 else ("AND", parts)

    def or_expr():
        nonlocal pos
        parts = [and_expr()]
        while pos < len(tokens) and tokens[pos] == "OR":
            pos += 1
            parts.append(and_expr())
        return parts[0] if len(parts) == 1 else ("OR", parts)

    return or_expr()


def _choose(node) -> list[str]:
    """고른 라이선스 id 목록(AND 이면 여럿)."""
    if isinstance(node, str):
        return [node]
    kind, parts = node
    if kind == "AND":
        return [i for p in parts for i in _choose(p)]
    for preferred in PREFERRED:
        if preferred in parts:
            return [preferred]
    return _choose(parts[0])


def chosen_license(expr: str) -> list[str]:
    return _choose(_parse(_tokens(expr)))


# ── 크레이트 정보 ───────────────────────────────────────────────────────────────────────────────────

def license_files(pkg: dict) -> list[Path]:
    root = Path(pkg["manifest_path"]).parent
    return sorted(p for p in root.iterdir() if p.is_file()
                  and p.name.upper().startswith(("LICENSE", "LICENCE", "COPYING", "COPYRIGHT")))


def notice_file(pkg: dict) -> Path | None:
    root = Path(pkg["manifest_path"]).parent
    found = sorted(p for p in root.iterdir() if p.is_file() and p.name.upper().startswith("NOTICE"))
    return found[0] if found else None


def copyright_lines(pkg: dict) -> list[str]:
    lines: list[str] = []
    for f in license_files(pkg):
        for raw in f.read_text(encoding="utf-8", errors="replace").splitlines():
            line = " ".join(raw.split())
            if COPYRIGHT_LINE.match(line) and not NOT_A_HOLDER.search(line) and line not in lines:
                lines.append(line)
    if lines:
        return lines
    authors = [re.sub(r"\s*<[^>]*>", "", a).strip() for a in pkg.get("authors") or []]
    authors = [a for a in authors if a]
    if authors:
        return ["Authors: " + ", ".join(authors)]
    return [f"Copyright the {pkg['name']} contributors"]


def classify(packages: dict, resolve: dict, root_id: str, built: set[tuple[str, str]]):
    """(고지 대상 패키지 id 목록, 링크되지 않는 패키지 id → 사유). [built] 는 [built_packages] 의 결과."""
    nodes = {n["id"]: n for n in resolve["nodes"]}

    def is_proc_macro(pid: str) -> bool:
        return any("proc-macro" in t["kind"] for t in packages[pid]["targets"])

    def normal_deps(pid: str) -> list[str]:
        return [d["pkg"] for d in nodes[pid]["deps"] if any(k["kind"] is None for k in d["dep_kinds"])]

    linked: set[str] = set()
    stack = [root_id]
    while stack:
        pid = stack.pop()
        for dep in normal_deps(pid):
            if dep in linked or is_proc_macro(dep):
                continue
            linked.add(dep)
            stack.append(dep)

    def key(pid: str) -> tuple[str, str]:
        return packages[pid]["name"], packages[pid]["version"]

    unexpected = built - {key(p) for p in linked} - {key(root_id)}
    if unexpected:
        raise SystemExit(f"cargo tree builds packages outside the normal dependency closure: {sorted(unexpected)}")
    not_built = {p for p in linked if key(p) not in built}
    linked -= not_built

    reasons: dict[str, str] = {}
    for pid in packages:
        if pid in linked:
            continue
        if pid in not_built:
            reasons[pid] = f"optional dependency whose feature is not enabled, not compiled for {TARGET}"
        elif pid == root_id:
            reasons[pid] = "this crate itself (Typen)"
        elif pid not in nodes:
            reasons[pid] = f"not used on {TARGET}"
        elif is_proc_macro(pid):
            reasons[pid] = "procedural macro, runs at build time only"
        else:
            reasons[pid] = "build-time dependency only, not linked into the library"
    return sorted(linked, key=lambda p: (packages[p]["name"], packages[p]["version"])), reasons


def license_text(kind: str, crates: list[dict]) -> tuple[str, str] | None:
    """(전문, 가져온 크레이트 이름 판). 고지 의무 없는 라이선스는 파일이 없으면 None."""
    for pkg in crates:
        for f in license_files(pkg):
            text = f.read_text(encoding="utf-8", errors="replace")
            detected = next((k for k, test in TEXT_MARKERS if test(text)), None)
            if detected == kind:
                return text.strip("\n"), f"{pkg['name']} {pkg['version']} ({f.name})"
    if kind in NO_ATTRIBUTION:
        return None
    raise SystemExit(f"license text for {kind} not found in any linked crate")


# ── 생성 ────────────────────────────────────────────────────────────────────────────────────────────

def generate() -> tuple[str, str]:
    lock_text = LOCK.read_text(encoding="utf-8")
    lock_sha = hashlib.sha256(LOCK.read_bytes()).hexdigest()
    meta = cargo_metadata()
    packages = {p["id"]: p for p in meta["packages"]}
    linked_ids, reasons = classify(packages, meta["resolve"], meta["resolve"]["root"], built_packages())
    linked = [packages[i] for i in linked_ids]

    entries = []
    kinds: list[str] = []
    for n, pkg in enumerate(linked, 1):
        chosen = chosen_license(pkg.get("license") or "NOASSERTION")
        for k in chosen:
            if k not in kinds:
                kinds.append(k)
        source = pkg.get("repository") or pkg.get("homepage") or f"https://crates.io/crates/{pkg['name']}"
        lines = [f"{n}. {pkg['name']} {pkg['version']} [{' AND '.join(chosen)}]",
                 f"   License: {pkg.get('license') or 'see source'}"]
        lines += [f"   {c}" for c in copyright_lines(pkg)]
        lines.append(f"   Source: {source}")
        entries.append("\n".join(lines))

    texts = []
    for kind in sorted(k for k in kinds if k != "Apache-2.0"):
        found = license_text(kind, linked)
        if found is None:
            texts.append(f"{kind}\n   No attribution required. Text: https://spdx.org/licenses/{kind}.html")
        else:
            text, origin = found
            texts.append(f"{kind} — text as distributed with {origin}\n\n{text}")

    notices = []
    for pkg in linked:
        f = notice_file(pkg)
        if f is not None:
            notices.append(f"{pkg['name']} {pkg['version']} — {f.name}\n\n"
                           f"{f.read_text(encoding='utf-8', errors='replace').strip(chr(10))}")

    part4 = (
        f"{PART4_HEADER}\n"
        "The formula engine (lib/arm64-v8a/libtypen_formula.so) is built\n"
        "from the Rust crates listed below, unmodified. Where a crate is\n"
        "offered under a choice of licenses, it is used under the license\n"
        "shown in brackets. The Apache License, Version 2.0 text is copied\n"
        "in PART 2 above; the other license texts and the NOTICE files of\n"
        "these crates follow the list.\n\n"
        f"Generated by tools/rust_crate_notice.py from Cargo.lock sha256: {lock_sha}\n\n"
        f"{RULE}\n" + "\n\n".join(entries) + "\n\n"
        f"{RULE}\nLicense texts\n{RULE}\n\n" + f"\n\n{RULE}\n\n".join(texts) + "\n\n"
        f"{RULE}\nNOTICE files\n{RULE}\n\n" + f"\n\n{RULE}\n\n".join(notices) + "\n"
    )

    lock_set = lock_packages(lock_text)
    linked_set = {(p["name"], p["version"]) for p in linked}
    reason_of = {(packages[i]["name"], packages[i]["version"]): r for i, r in reasons.items()}
    excluded_lines = []
    for name, version in lock_set:
        if (name, version) in linked_set:
            continue
        reason = reason_of.get((name, version), f"not used on {TARGET}")
        excluded_lines.append(f"{name} {version} — {reason}")
    excluded = (
        "# 번들 고지(LICENSE.txt PART 4)에서 뺀 Cargo.lock 패키지 — tools/rust_crate_notice.py 가 만든다. 손으로 고치지 않는다.\n"
        f"# Cargo.lock sha256: {lock_sha}\n" + "\n".join(excluded_lines) + "\n"
    )
    return part4, excluded


def notice_with(part4: str) -> str:
    text = NOTICE.read_text(encoding="utf-8")
    index = text.find(PART4_HEADER)
    head = text if index < 0 else text[:index]
    return head.rstrip("\n") + "\n\n\n\n" + part4


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--write", action="store_true")
    mode.add_argument("--check", action="store_true")
    args = parser.parse_args()

    part4, excluded = generate()
    notice = notice_with(part4)
    if args.write:
        NOTICE.write_text(notice, encoding="utf-8")
        EXCLUDED.write_text(excluded, encoding="utf-8")
        print(f"wrote {NOTICE.relative_to(ROOT)} PART 4 and {EXCLUDED.relative_to(ROOT)}")
        return 0
    stale = [p.relative_to(ROOT) for p, want in ((NOTICE, notice), (EXCLUDED, excluded))
             if not p.exists() or p.read_text(encoding="utf-8") != want]
    if stale:
        print("stale: " + ", ".join(map(str, stale)) + " — run tools/rust_crate_notice.py --write", file=sys.stderr)
        return 1
    print("up to date")
    return 0


if __name__ == "__main__":
    sys.exit(main())
