#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Typen 문서 게이트 — 현행 설계·정의 문서(Wiki 트리 = 코드 저장소 `docs/`)의 구조 검사기.

표준 라이브러리만 사용한다 (게이트 자신이 의존성으로 부패하지 않도록).

검사 항목
---------
  G1  링크 무결성        현행 문서의 내부 링크가 문서 기준 상대 경로이고 실존 파일(확장자까지)을 가리키는가
                         — `/` 로 시작하는 절대 경로 링크는 대상과 무관하게 위반이다
  G2  도달성             진입점(README)에서 링크로 집합 S 전량에 닿는가
  G3  없는 심볼 지목     문서의 코드 앵커(경로 · 경로:심볼 · 패키지 경로)가 코드에 실존하는가
                         — Gradle 모듈 아래의 경로와 `…/src/…` 꼴의 경로를 앵커로 본다. 뒤의 꼴은 모듈 목록에
                         없어도 보므로, 없어진 모듈을 가리키는 앵커도 부재로 잡힌다
  G4  버전 파일명 금지   `Specs/` 아래 버전 파일명(-v0.0) 잔존·신규 생성 금지
  G5  버전 직링크 금지   현행 문서가 동결 버전 파일을 직접 링크하지 않는가
  G6  등급 무표기 검출   `§0 표기 규약` 보유 Spec 의 모든 절이 등급을 표기하는가
  G7  인덱스 등재 정합   `README.md` 현행 문서 표 ↔ 집합 S 양방향 대조
  G8  라벨 버전 자칭 금지 상호참조 링크 라벨(및 `Specs/` H1·`Version` 행)이 버전을 자칭하지 않는가
  G9  ADR 원장 정합      `Decisions.md` 원장 ↔ ADR 파일 정합 — (구조) · ① 행 대응 · ② 머리 표 ·
                         ③ 주제 · ④ 생성 영역 최신성 · ⑤ 관계 대칭. 검사 본체는 `tools/adr_ledger.py` 의
                         `check()` 다 (생성기와 같은 파서를 공유한다)

검사 대상 집합 S — 파일시스템 유래
----------------------------------
  Wiki 트리의 `**.md` 전부(루트 문서 · 하위 디렉터리)에서
    (a) `Archives/**` 제외 (동결 사료)
    (b) 템플릿 2종 제외 (`Specs/spec-template.md` · `Decisions/adr-template.md`)
  하위 디렉터리를 이름으로 고르지 않는다 — 문서 체계 밖 디렉터리가 들어오면 G1 · G2 · G7 위반으로 드러난다
  S 는 어떤 인덱스 문서와도 무관하게 파일시스템에서 산출된다. 진입점 문서가 스스로
  검사 범위를 정의하면 인덱스에서 누락된 문서가 정의상 검출 불가가 되기 때문이다
  (그 실패 형태를 `--self-test` 픽스처가 재현한다).

legacy 면제와 baseline
----------------------
  * legacy 판정: `§0 표기 규약` 절을 보유하지 않는 문서 = 미개정 legacy.
    legacy 문서는 G3·G5 가 warning 으로 강등되고 G6 은 면제된다.
    G1 · G2 · G4 · G7 · G8 은 문서 내용과 무관한 구조 검사이므로 전 문서에 강제된다.
    G9 도 legacy 강등이 없다 — ADR 파일은 `§0` 을 두지 않지만 원장 정합 위반은 그대로 error 다.
    예외: `Overview.md` 는 `§0` 을 두지 않지만 §4 패키지 경로 열과 §5 코드 대응 열이
    강제 검사 대상으로 지정되어 있어 legacy 로 판정하지 않는다.
  * baseline: `tools/docs_gate_baseline.json` 에 동결된 잔여 위반은 KNOWN 으로 표시하고,
    **baseline 에 없는 신규 error 위반이 있을 때만 exit 1** 로 FAIL 한다.
    warning 은 어떤 경우에도 exit code 를 바꾸지 않는다.

알려진 검출 한계 (게이트를 GREEN 으로 오해하지 않기 위한 명시)
--------------------------------------------------------------
  * G3 의 강제 검사력은 **문서가 심볼 기반 앵커(`경로.kt:심볼`)를 채택한 만큼만** 생긴다.
    심볼을 산문에만 적은 문서는 (c) PascalCase warning 으로만 걸리고, camelCase 메서드명
    (`reflowPermanentPage` 류)은 걸리지 않는다. 실측: 개정 전 layout-engine Spec 은
    `§0` 미보유 legacy 라 G3 검출이 아예 0건이고, `§0`·`[계약]` 을 합성 주입해 error
    판정 경로로 태워도 검출은 PascalCase warning 4건뿐이며 부재 transaction API 는
    잡히지 않는다. 같은 부재 심볼이 앵커로 적혀 있으면 error 로 잡힌다 (`--self-test` 픽스처가 증명).
    즉 검출력은 Spec 개정(앵커 도입 + `[계약]` 승격)과 함께 자란다.
  * 문서 사이의 **의미 모순**(같은 사실을 두 문서가 다르게 서술)은 어떤 게이트도 잡지 못한다.
  * 검사 범위는 Wiki 트리(`docs/**`, Archives 제외)다. 비공개 설정 저장소(`.claude/*.md`)는 사각이다.
  * G8 은 링크 라벨(+`Specs/` H1·`Version` 행)만 본다 — 평문 버전 지목·표 셀·의사코드
    문자열 안 자칭은 잡지 않는다.
  * G9 ⑤ 관계 대칭은 **구 ADR 상태 행 → 신 ADR 대체 행** 단방향이다. 신 ADR 이 부분 대체를
    주장하면서 구 ADR 상태 행을 갱신하지 않은 누락은 잡지 않는다 — 대체 행이 산문이라
    (`—` 로 시작해도 부분 대체를 뜻하는 행, 대체가 아닌 문맥 참조가 섞인 행) 기계 판정이 안 된다.
  * G9 는 Spec "관련 ADR" 절을 검사하지 않는다 — ADR 이 어느 Spec 의 관련 ADR 표에도 없거나
    그 표의 제목 칸이 ADR H1 과 달라도 잡지 않는다.
  * G9 ③ 은 주제 값이 어휘 표에 있는지만 본다 — 배정의 적절성은 판정하지 않는다.

사용법
------
  (코드 저장소 루트 기준. 이 스크립트는 tools/ 에 있고, 코드 저장소 루트는 그 부모, Wiki 트리는
   루트의 docs/ 라 --wiki-root · --code-root 를 생략한다)
  python3 tools/docs_gate.py
  python3 tools/docs_gate.py --only G1,G7
  python3 tools/docs_gate.py --write-baseline      # 잔여 위반 동결
  python3 tools/docs_gate.py --self-test           # 게이트 자신의 검출력 검증
"""

from __future__ import annotations

import argparse
import json
import os
import re
import subprocess
import sys
import tempfile
import time
from pathlib import Path
from urllib.parse import unquote

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import adr_ledger  # noqa: E402 — 같은 디렉토리의 원장 생성기 (G9 검사 본체)
import unit_test_report  # noqa: E402 — Gradle 모듈 목록(settings.gradle.kts)을 읽는 함수의 정본

# ---------------------------------------------------------------------------
# 상수
# ---------------------------------------------------------------------------

ALL_GATES = ["G1", "G2", "G3", "G4", "G5", "G6", "G7", "G8", "G9"]

GATE_TITLES = {
    "G1": "링크 무결성",
    "G2": "도달성",
    "G3": "없는 심볼 지목",
    "G4": "버전 파일명 잔존 금지",
    "G5": "버전 파일 직링크 금지",
    "G6": "등급 무표기 검출",
    "G7": "인덱스 등재 정합",
    "G8": "라벨 버전 자칭 금지",
    "G9": "ADR 원장 정합",
}

# Wiki 트리 상대 경로 — Specs · Decisions 는 원장 생성기의 상수가 정본이다
SPECS_DIR = adr_ledger.SPECS_DIR
DECISIONS_DIR = adr_ledger.DECISIONS_DIR
OVERVIEW = "Overview.md"
ARCHIVES_DIR = "Archives"
ARCHIVES_INDEX = "Archives.md"
# 현행 문서 전량 표(G7)를 가진 인덱스 문서
INDEX_DOC = "README.md"

ENTRY_POINTS = [INDEX_DOC]

# 집합 S 에서 제외하는 템플릿 (규약 문서이지 현행 대상 문서가 아니다)
TEMPLATES = [SPECS_DIR + "/" + adr_ledger.SPEC_TEMPLATE, DECISIONS_DIR + "/adr-template.md"]

# `§0` 미보유이지만 legacy 로 보지 않는 문서 (강제 검사 대상 열을 명시적으로 보유)
NON_LEGACY_FORCED = {OVERVIEW}

# G7 의 의도적 비등재 allowlist — 항목 수를 출력에 수치로 남긴다
G7_ALLOW_PATTERNS = [r"^" + re.escape(e) + r"$" for e in ENTRY_POINTS] + [
    r"^" + re.escape(DECISIONS_DIR) + r"/ADR-\d{4}-.+\.md$",
]

VERSION_PAT = re.compile(r"-v\d+\.\d+")
# 모듈 안에서 앱 패키지(com.starpiece.typen)가 시작하는 자리 — Android 모듈은 java, 순수 Kotlin 모듈은 kotlin 폴더다
PACKAGE_ROOTS = ("src/main/java/com/starpiece/typen/", "src/main/kotlin/com/starpiece/typen/")

HEADING_RE = re.compile(r"^(#{1,6})\s+(.*?)\s*$")
GRADE_RE = re.compile(r"\[(계약|목표 설계|위임)\]")
TOC0_RE = re.compile(r"^0\.\s*표기\s*규약")
# 내부 링크 = scheme(`https:` 등)도 같은 문서 앵커(`#…`)도 아닌 링크 대상
LINK_RE = re.compile(r"\[[^\]\n]*\]\(((?![A-Za-z][A-Za-z0-9+.-]*:|#)[^)\s]+)\)")
LABEL_LINK_RE = re.compile(r"\[([^\]\n]*)\]\(((?![A-Za-z][A-Za-z0-9+.-]*:|#)[^)\s]+)\)")
LABEL_VERSION_RE = re.compile(r"(?<![A-Za-z0-9])v\d+\.(?:\d+|x)")
META_VERSION_ROW_RE = re.compile(r"^\| *Version *\|")
META_VERSION_BOLD_RE = re.compile(r"^\*\*Version\*\*")
CODESPAN_RE = re.compile(r"`([^`\n]+)`")
FENCE_RE = re.compile(r"^(`{3,}|~{3,})(.*)$")

# 코드 앵커 형태 — 경로가 코드를 가리키는지는 Ctx.is_code_path 가 가른다
ANCHOR_FILE_RE = re.compile(r"^([A-Za-z][^\s:/]*/[^\s:]+\.[A-Za-z0-9]+)(?::([A-Za-z_][A-Za-z0-9_]*))?$")
ANCHOR_DIR_RE = re.compile(r"^([A-Za-z][^\s:/]*/(?:[^\s:]+/)?)$")
ANCHOR_TAIL_SYMBOL_RE = re.compile(r"^:([A-Za-z_][A-Za-z0-9_]*)$")
PACKAGE_PATH_RE = re.compile(r"^[a-z][a-z0-9]*(?:/[a-zA-Z][a-zA-Z0-9]*)*$")
PASCAL_RE = re.compile(r"^[A-Z][a-z0-9]+(?:[A-Z][A-Za-z0-9]*)+$")

DECL_RE_TMPL = (
    r"(?:^|[\s({<])"
    r"(?:(?:public|private|internal|protected|abstract|open|override|final|inline|suspend|"
    r"operator|infix|external|const|lateinit|sealed|data|value|annotation|enum|companion|"
    r"expect|actual|tailrec|inner|vararg)\s+)*"
    r"(?:class|interface|object|fun|val|var|typealias)\s+"
    r"(?:<[^>\n]{0,160}>\s*)?"
    r"(?:[A-Za-z_][A-Za-z0-9_.<>?, ]{0,80}\.)?"
    r"@SYM@\b"
)


# ---------------------------------------------------------------------------
# 자료 구조
# ---------------------------------------------------------------------------

class Violation:
    """위반 1건. `key` 는 baseline 대조용 안정 식별자 (라인 번호를 쓰지 않는다)."""

    __slots__ = ("gate", "file", "line", "key", "msg", "sev")

    def __init__(self, gate, file, line, key, msg, sev="error"):
        self.gate = gate
        self.file = file
        self.line = line
        self.key = key
        self.msg = msg
        self.sev = sev

    @property
    def ident(self):
        return (self.gate, self.file, self.key)

    @property
    def baseline_ident(self):
        # 동결 식별자에는 sev 를 포함한다 — legacy 문서가 개정되어 §0·등급을 갖추면
        # 같은 위반이 warning 에서 error 로 승격되는데(2층 확산에서 실제로 일어나는
        # 경로다), sev 가 빠지면 그 승격이 KNOWN 으로 흡수되어 게이트에 보이지 않는다.
        return (self.gate, self.file, self.key, self.sev)

    def render(self):
        where = "%s:%s" % (self.file, self.line) if self.line else self.file
        return "%s  %s" % (where, self.msg)


class Doc:
    """현행 문서 1개. 코드펜스를 마스킹한 라인과 절 등급 배열을 보유한다."""

    def __init__(self, root, rel):
        self.rel = rel
        with open(os.path.join(root, rel), encoding="utf-8") as f:
            self.raw = f.read().split("\n")
        self.lines = mask_fences(self.raw)
        self.headings = []           # (lineno, level, text, grade)
        self.grades = [None] * len(self.lines)
        cur = None
        for i, ln in enumerate(self.lines):
            m = HEADING_RE.match(ln)
            if m:
                text = m.group(2)
                g = GRADE_RE.search(text)
                cur = g.group(1) if g else None
                self.headings.append((i + 1, len(m.group(1)), text, cur))
            self.grades[i] = cur
        self.has_toc0 = any(TOC0_RE.match(t) for (_, _, t, _) in self.headings)

    def is_legacy(self):
        if self.rel in NON_LEGACY_FORCED:
            return False
        return not self.has_toc0

    def section_range(self, number):
        """`## {number}.` 로 시작하는 절의 (시작줄, 끝줄) 1-based 범위."""
        start = None
        for (lineno, level, text, _g) in self.headings:
            if start is None:
                if level == 2 and re.match(r"^%s\.\s" % re.escape(number), text):
                    start = lineno
            elif level <= 2:
                return (start, lineno - 1)
        if start is not None:
            return (start, len(self.lines))
        return None


class Ctx:
    """실행 컨텍스트 — 루트 경로, 문서 집합, 코드 저장소 인덱스."""

    def __init__(self, wiki_root, code_root):
        self.wiki_root = os.path.abspath(wiki_root)
        self.code_root = os.path.abspath(code_root) if code_root else None
        self.docs = {}
        for rel in compute_set_s(self.wiki_root):
            self.docs[rel] = Doc(self.wiki_root, rel)
        self.set_s = set(self.docs)
        self._code_files = None
        self._module_dirs = None
        self._file_text = {}
        self._declared = None

    # -- 코드 저장소 ------------------------------------------------------
    @property
    def code_files(self):
        if self._code_files is None:
            files = set()
            if self.code_root and os.path.isdir(self.code_root):
                out = run_git(self.code_root, ["ls-files"])
                if out is not None:
                    files = set(out.split("\n")) - {""}
                else:  # git 이 아닌 픽스처 — 파일시스템 순회로 대체
                    for dp, _dn, fn in os.walk(self.code_root):
                        for f in fn:
                            rel = os.path.relpath(os.path.join(dp, f), self.code_root)
                            files.add(rel.replace(os.sep, "/"))
            self._code_files = files
        return self._code_files

    @property
    def module_dirs(self):
        """Gradle 모듈의 디렉토리 (루트 기준 `/` 구분). 목록을 읽지 못하면 unit_test_report.InputError 다."""
        if self._module_dirs is None:
            self._module_dirs = [unit_test_report.directory_of(m).as_posix()
                                 for m in unit_test_report.included_modules(Path(self.code_root))]
        return self._module_dirs

    def is_code_path(self, path):
        return "/src/" in path or any(path.startswith(m + "/") for m in self.module_dirs)

    def has_package(self, package):
        """어느 모듈의 main 소스에든 이 패키지(앱 패키지 아래 경로)가 있는가."""
        return any(os.path.isdir(os.path.join(self.code_root, m, root + package))
                   for m in self.module_dirs for root in PACKAGE_ROOTS)

    def code_text(self, rel):
        if rel not in self._file_text:
            p = os.path.join(self.code_root, rel)
            try:
                with open(p, encoding="utf-8", errors="replace") as f:
                    self._file_text[rel] = f.read()
            except OSError:
                self._file_text[rel] = ""
        return self._file_text[rel]

    @property
    def declared_symbols(self):
        """코드 저장소 전역의 선언 심볼 집합 (G3(c) warning 용)."""
        if self._declared is None:
            syms = set()
            decl = re.compile(
                r"(?:^|[\s({<])(?:fun\s+interface|class|interface|object|fun|val|var|typealias)\s+"
                r"(?:<[^>\n]{0,160}>\s*)?(?:[A-Za-z_][A-Za-z0-9_.<>?, ]{0,80}\.)?"
                r"([A-Za-z_][A-Za-z0-9_]*)"
            )
            for rel in self.code_files:
                if not rel.endswith(".kt"):
                    continue
                for m in decl.finditer(self.code_text(rel)):
                    syms.add(m.group(1))
            self._declared = syms
        return self._declared

    def code_package_dirs(self):
        """모든 모듈의 main 소스에서 실제 .kt 를 담는 패키지 디렉토리.

        앞 2단계로 줄인다. 모듈 경로가 더 깊으면(`platform/logging/api`) 그 깊이까지 둔다 — 모듈 지도는 모듈을 경로 전체로 적는다.
        """
        prefixes = {"%s/%s" % (m, root): max(2, m.count("/") + 1) for m in self.module_dirs for root in PACKAGE_ROOTS}
        dirs = set()
        for rel in self.code_files:
            prefix = next((x for x in prefixes if rel.startswith(x)), None)
            if prefix is None or not rel.endswith(".kt"):
                continue
            parts = rel[len(prefix):].split("/")[:-1]
            if not parts:
                continue
            dirs.add("/".join(parts[:prefixes[prefix]]))
        return dirs


# ---------------------------------------------------------------------------
# 유틸
# ---------------------------------------------------------------------------

def run_git(root, args):
    try:
        r = subprocess.run(["git", "-C", root] + args, capture_output=True, text=True)
    except (OSError, ValueError):
        return None
    if r.returncode != 0:
        return None
    return r.stdout.strip()


def mask_fences(lines):
    """코드펜스 내부를 빈 줄로 치환 (라인 번호 보존). 펜스 안의 예시 링크·경로는 검사 대상이 아니다."""
    out = []
    fence = None
    for ln in lines:
        m = FENCE_RE.match(ln.lstrip())
        if fence is None:
            if m:
                fence = m.group(1)
                out.append("")
                continue
            out.append(ln)
        else:
            if m and m.group(1)[0] == fence[0] and len(m.group(1)) >= len(fence) \
                    and not m.group(2).strip():
                fence = None
            out.append("")
    return out


def compute_set_s(wiki_root):
    """집합 S 산출 — 파일시스템 유래. 인덱스 문서를 참조하지 않는다."""
    rels = []
    for dp, dn, fn in os.walk(wiki_root):
        dn.sort()
        rel_dir = os.path.relpath(dp, wiki_root).replace(os.sep, "/")
        if rel_dir == ARCHIVES_DIR or rel_dir.startswith(ARCHIVES_DIR + "/"):
            dn[:] = []
            continue
        for f in sorted(fn):
            if not f.endswith(".md"):
                continue
            rel = ("%s/%s" % (rel_dir, f)) if rel_dir != "." else f
            if rel in TEMPLATES:
                continue
            rels.append(rel)
    return sorted(set(rels))


def is_absolute_link(target):
    """`/` 로 시작하는 링크 — 저장소 화면(GitHub · GitLab)은 저장소 루트 기준으로 풀어 `docs/` 를 벗어난다."""
    return target.startswith("/")


def resolve_link(wiki_root, src_rel, target):
    """문서 `src_rel` 기준 상대 링크 → Wiki 트리 상대 파일 경로(트리 밖이면 `../` 로 시작).

    절대 경로 링크이거나, 확장자까지 적은 그 경로에 파일이 없으면 None — 저장소 화면은 확장자를 보충하지 않는다.
    """
    if is_absolute_link(target):
        return None
    t = unquote(target.split("#")[0].strip())
    if not t:
        return None
    p = os.path.normpath(os.path.join(wiki_root, os.path.dirname(src_rel), t))
    if not os.path.isfile(p):
        return None
    return os.path.relpath(p, wiki_root).replace(os.sep, "/")


def doc_links(doc):
    """(lineno, target) 목록 — 코드펜스 밖의 내부 링크만."""
    out = []
    for i, ln in enumerate(doc.lines):
        for m in LINK_RE.finditer(ln):
            out.append((i + 1, m.group(1)))
    return out


def doc_links_labeled(doc):
    """(lineno, label, target) 목록 — 코드펜스 밖의 내부 링크, 라벨 포함."""
    out = []
    for i, ln in enumerate(doc.lines):
        for m in LABEL_LINK_RE.finditer(ln):
            out.append((i + 1, m.group(1), m.group(2)))
    return out


def doc_code_spans(doc):
    """(lineno, grade, span) 목록 — 코드펜스 밖의 backtick 코드 스팬."""
    out = []
    for i, ln in enumerate(doc.lines):
        for m in CODESPAN_RE.finditer(ln):
            out.append((i + 1, doc.grades[i], m.group(1).strip()))
    return out


_DECL_CACHE = {}


def symbol_declared(text, symbol):
    pat = _DECL_CACHE.get(symbol)
    if pat is None:
        pat = re.compile(DECL_RE_TMPL.replace("@SYM@", re.escape(symbol)), re.M)
        _DECL_CACHE[symbol] = pat
    return pat.search(text) is not None


def first_table_rows(doc, line_range):
    """주어진 줄 범위 안 첫 마크다운 표의 데이터 행 목록 [(lineno, cells)]."""
    start, end = line_range
    rows = []
    in_table = False
    seen_sep = False
    for i in range(start - 1, min(end, len(doc.lines))):
        ln = doc.lines[i].strip()
        if ln.startswith("|"):
            in_table = True
            cells = [c.strip() for c in ln.strip("|").split("|")]
            if not seen_sep:
                if all(re.match(r"^:?-{2,}:?$", c) for c in cells if c):
                    seen_sep = True
                continue
            rows.append((i + 1, cells))
        elif in_table and seen_sep and not ln:
            break
        elif in_table and not ln.startswith("|") and ln:
            break
    return rows


# ---------------------------------------------------------------------------
# 게이트
# ---------------------------------------------------------------------------

def gate_g1(ctx):
    """링크 무결성 — 전 문서 강제."""
    vs = []
    for rel in sorted(ctx.docs):
        doc = ctx.docs[rel]
        for (lineno, target) in doc_links(doc):
            if is_absolute_link(target):
                vs.append(Violation("G1", rel, lineno, target,
                                    "절대 경로 링크 (문서 기준 상대 경로로): %s" % target))
            elif resolve_link(ctx.wiki_root, rel, target) is None:
                vs.append(Violation("G1", rel, lineno, target,
                                    "링크 대상 부재: %s" % target))
    return vs


def gate_g2(ctx):
    """도달성 — 진입점에서 BFS. 확장은 집합 S 안에서만 한다.

    사료(Archives)를 경유해야만 닿는 문서는 내비게이션상 도달이 아니므로
    확장 노드를 S 로 제한한다 (도달 집합에는 기록하되 그 문서에서 더 뻗지 않는다).
    """
    vs = []
    seeds = [e for e in ENTRY_POINTS if e in ctx.docs]
    if not seeds:
        return [Violation("G2", "-", None, "no-entry-point", "진입점 문서가 하나도 없다")]
    reached = set(seeds)
    queue = list(seeds)
    while queue:
        rel = queue.pop()
        doc = ctx.docs.get(rel)
        if doc is None:
            continue
        for (_lineno, target) in doc_links(doc):
            tgt = resolve_link(ctx.wiki_root, rel, target)
            if tgt is None or tgt in reached:
                continue
            reached.add(tgt)
            if tgt in ctx.set_s:
                queue.append(tgt)
    for rel in sorted(ctx.set_s - reached):
        vs.append(Violation("G2", rel, None, "orphan",
                            "진입점에서 도달 불가 (orphan)"))
    return vs


def gate_g3(ctx):
    """없는 심볼 지목 — 코드 앵커 실존 검사.

    코드 저장소 루트가 있어야 실행된다 — `main()` 이 G3 실행 전에 확인하고 없으면 exit 2 로 멈춘다.
    건너뛰는 경로는 두지 않는다 (건너뛰면 G3 없이 신규 error 0 이 나온다).
    """
    vs = []
    if not ctx.code_root or not os.path.isdir(ctx.code_root):
        raise ValueError("G3 는 코드 저장소 루트가 필요하다: %r" % ctx.code_root)
    code_files = ctx.code_files

    def sev_for(doc, grade):
        if doc.is_legacy():
            return "warning"
        if grade in ("목표 설계", "위임"):
            return "warning"
        return "error"

    for rel in sorted(ctx.docs):
        doc = ctx.docs[rel]
        pkg_range = doc.section_range("4") if rel == OVERVIEW else None
        last_path_on_line = {}
        for (lineno, grade, span) in doc_code_spans(doc):
            sev = sev_for(doc, grade)

            # (a)(b) 파일 경로 / 파일 경로 + 심볼
            m = ANCHOR_FILE_RE.match(span)
            if m and ctx.is_code_path(m.group(1)):
                path, sym = m.group(1), m.group(2)
                last_path_on_line[lineno] = path
                if path not in code_files:
                    vs.append(Violation("G3", rel, lineno, "path:" + path,
                                        "코드 파일 부재: %s" % path, sev))
                elif sym and path.endswith(".kt") and \
                        not symbol_declared(ctx.code_text(path), sym):
                    vs.append(Violation("G3", rel, lineno, "sym:%s:%s" % (path, sym),
                                        "심볼 선언 부재: %s 안에 %s" % (path, sym), sev))
                continue

            # 같은 줄 직전 경로를 이어받는 `:심볼` 표기
            m = ANCHOR_TAIL_SYMBOL_RE.match(span)
            if m and lineno in last_path_on_line:
                path, sym = last_path_on_line[lineno], m.group(1)
                if path in code_files and not symbol_declared(ctx.code_text(path), sym):
                    vs.append(Violation("G3", rel, lineno, "sym:%s:%s" % (path, sym),
                                        "심볼 선언 부재: %s 안에 %s" % (path, sym), sev))
                continue

            # 디렉토리 앵커
            m = ANCHOR_DIR_RE.match(span)
            if m and ctx.is_code_path(m.group(1)):
                d = m.group(1).rstrip("/")
                if not os.path.isdir(os.path.join(ctx.code_root, d)):
                    vs.append(Violation("G3", rel, lineno, "dir:" + d,
                                        "코드 디렉토리 부재: %s" % d, sev))
                continue

            # Overview §4 모듈 표의 패키지 경로 열
            if pkg_range and pkg_range[0] <= lineno <= pkg_range[1] \
                    and PACKAGE_PATH_RE.match(span) and "/" in span:
                if not ctx.has_package(span):
                    vs.append(Violation("G3", rel, lineno, "pkg:" + span,
                                        "패키지 디렉토리 부재: %s" % span, sev))
                continue

            # (c) [계약] 절의 PascalCase 심볼 — warning 등급 (오탐 허용)
            if grade == "계약" and not doc.is_legacy() and PASCAL_RE.match(span):
                if span not in ctx.declared_symbols:
                    vs.append(Violation("G3", rel, lineno, "pascal:" + span,
                                        "선언 미확인 심볼: %s" % span, "warning"))

    # (d) 모듈 지도 노드 집합 ⊇ 코드 패키지 디렉토리 집합
    ov = ctx.docs.get(OVERVIEW)
    if ov is not None:
        rng = ov.section_range("4")
        listed = set()
        if rng:
            # 노드 수집 조건은 위반 판정 분기(위 "패키지 경로 열")와 같아야 한다.
            # 조건을 넓히면 §4 산문의 소문자 단어 코드스팬(`domain` 등)이 노드로 들어오고,
            # 아래 상위 패키지 면제와 맞물려 해당 계열 전체의 미등재 검출이 사라진다.
            for (lineno, grade, span) in doc_code_spans(ov):
                if rng[0] <= lineno <= rng[1] and PACKAGE_PATH_RE.match(span) \
                        and ("/" in span or ov.lines[lineno - 1].lstrip().startswith("|")):
                    listed.add(span)
        for d in sorted(ctx.code_package_dirs()):
            if d in listed:
                continue
            if d.split("/")[0] in listed:
                continue
            vs.append(Violation("G3", OVERVIEW, rng[0] if rng else None,
                                "map:" + d,
                                "모듈 지도 미등재 코드 패키지: %s" % d, "warning"))
    return vs


def gate_g4(ctx):
    """`Specs/` 아래 버전 파일명 잔존·신규 생성 금지 (무버전 단일 파일 체제)."""
    vs = []
    base = os.path.join(ctx.wiki_root, SPECS_DIR)
    if not os.path.isdir(base):
        return vs
    for dp, dn, fn in os.walk(base):
        dn.sort()
        for f in sorted(fn):
            if not f.endswith(".md"):
                continue
            if VERSION_PAT.search(f):
                rel = os.path.relpath(os.path.join(dp, f), ctx.wiki_root).replace(os.sep, "/")
                vs.append(Violation("G4", rel, None, "versioned-file",
                                    "버전 파일명 잔존: %s" % f))
    return vs


def gate_g5(ctx):
    """현행 문서에서 동결 버전 파일로의 직링크 검출.

    허용: 대상 자신이 집합 S 의 현행 문서(버전 형태의 이름을 가진 현행 QA 매트릭스 등). 사료 목록 문서(Archives 계열)는
    버전 파일 링크가 존재 이유이므로 검사 대상에서 제외한다.
    """
    vs = []
    for rel in sorted(ctx.docs):
        if rel == ARCHIVES_INDEX or rel.startswith(ARCHIVES_DIR + "/"):
            continue
        doc = ctx.docs[rel]
        sev = "warning" if doc.is_legacy() else "error"
        for (lineno, target) in doc_links(doc):
            path = unquote(target.split("#")[0])
            if not VERSION_PAT.search(os.path.basename(path)):
                continue
            resolved = resolve_link(ctx.wiki_root, rel, target)
            if resolved is not None and resolved in ctx.set_s:
                continue
            vs.append(Violation("G5", rel, lineno, target,
                                "버전 파일 직링크: %s" % target, sev))
    return vs


def gate_g6(ctx):
    """`§0 표기 규약` 보유 Spec 의 등급 무표기 절 검출. 예외는 메타데이터 표와 §0 자신."""
    vs = []
    for rel in sorted(ctx.docs):
        if not rel.startswith(SPECS_DIR + "/"):
            continue
        doc = ctx.docs[rel]
        if not doc.has_toc0:
            continue  # legacy 면제
        for (lineno, level, text, grade) in doc.headings:
            if level < 2:
                continue
            if TOC0_RE.match(text) or re.match(r"^메타데이터\b", text):
                continue
            if grade is None:
                vs.append(Violation("G6", rel, lineno, "heading:" + text,
                                    "등급 무표기 절: %s" % text))
    return vs


def gate_g7(ctx):
    """`README.md` 현행 문서 표(`## 3.` 절의 첫 표) ↔ 집합 S 양방향 대조."""
    vs = []
    docs_md = ctx.docs.get(INDEX_DOC)
    if docs_md is None:
        return [Violation("G7", INDEX_DOC, None, "missing", "`%s` 부재" % INDEX_DOC)]
    rng = docs_md.section_range("3")
    if rng is None:
        return [Violation("G7", INDEX_DOC, None, "no-section",
                          "현행 문서 전량 절(`## 3.`)을 찾지 못했다")]
    rows = first_table_rows(docs_md, rng)
    if not rows:
        return [Violation("G7", INDEX_DOC, rng[0], "no-table",
                          "현행 문서 전량 표를 찾지 못했다")]

    listed = {}
    for (lineno, cells) in rows:
        m = LINK_RE.search("|".join(cells))
        if not m:
            continue
        tgt = resolve_link(ctx.wiki_root, INDEX_DOC, m.group(1))
        listed[m.group(1)] = (lineno, tgt)

    allow_re = [re.compile(p) for p in G7_ALLOW_PATTERNS]
    allowed = {r for r in ctx.set_s if any(a.match(r) for a in allow_re)}

    listed_rels = {t for (_l, t) in listed.values() if t}
    for rel in sorted(ctx.set_s - listed_rels - allowed):
        vs.append(Violation("G7", INDEX_DOC, rng[0], "missing-row:" + rel,
                            "인덱스 표 누락: %s" % rel))
    for target, (lineno, tgt) in sorted(listed.items()):
        if tgt is None:
            vs.append(Violation("G7", INDEX_DOC, lineno, "phantom-row:" + target,
                                "인덱스 표가 부재 문서를 지목: %s" % target))
        elif tgt not in ctx.set_s:
            vs.append(Violation("G7", INDEX_DOC, lineno, "outside-row:" + target,
                                "인덱스 표가 집합 S 밖 문서를 지목: %s" % target))
    ctx.g7_allow_count = len(allowed)
    return vs


def gate_g8(ctx):
    """상호참조 링크 라벨(+ `Specs/` H1·`Version` 행)의 버전 자칭 검출.

    legacy 강등 없음 — 내용 무관 구조 검사(G1·G2·G4·G7 계열)라 항상 error.
    면제: `Archives.md`·`Archives/**` 문서 자신.
    """
    vs = []
    for rel in sorted(ctx.docs):
        doc = ctx.docs[rel]
        if not (rel == ARCHIVES_INDEX or rel.startswith(ARCHIVES_DIR + "/")):
            for (lineno, label, target) in doc_links_labeled(doc):
                if LABEL_VERSION_RE.search(label):
                    vs.append(Violation("G8", rel, lineno, "label:" + label,
                                        "링크 라벨 버전 자칭: %s" % label))
        if rel.startswith(SPECS_DIR + "/"):
            for (lineno, level, text, _g) in doc.headings:
                if level == 1 and LABEL_VERSION_RE.search(text):
                    vs.append(Violation("G8", rel, lineno, "h1:" + text,
                                        "H1 제목 버전 자칭: %s" % text))
            for i, ln in enumerate(doc.lines):
                if META_VERSION_ROW_RE.match(ln) or META_VERSION_BOLD_RE.match(ln):
                    vs.append(Violation("G8", rel, i + 1, "meta:Version",
                                        "메타데이터 Version 행 잔존: %s" % ln.strip()))
    return vs


def gate_g9(ctx):
    """ADR 원장 정합 — `adr_ledger.check()` 의 Problem 을 Violation 으로 옮긴다.

    (구조) 위반이 있으면 ① · ③ · ④ 는 평가되지 않는다 (파싱 결과가 없으므로 — 연쇄 오검출 방지).
    내용 무관 구조 검사라 legacy 강등이 없다. 코드 저장소를 쓰지 않는다.
    """
    return [Violation("G9", p.file, p.line, p.key, "(%s) %s" % (p.item, p.msg), p.sev)
            for p in adr_ledger.check(ctx.wiki_root)]


GATE_FUNCS = {
    "G1": gate_g1, "G2": gate_g2, "G3": gate_g3, "G4": gate_g4,
    "G5": gate_g5, "G6": gate_g6, "G7": gate_g7, "G8": gate_g8,
    "G9": gate_g9,
}


# ---------------------------------------------------------------------------
# baseline
# ---------------------------------------------------------------------------

def load_baseline(path):
    if not os.path.isfile(path):
        return None
    with open(path, encoding="utf-8") as f:
        data = json.load(f)
    return {tuple(x) for x in data.get("violations", [])}


def write_baseline(path, results, wiki_root, code_root, revision):
    items = []
    counts = {}
    idents = {}
    for gate in ALL_GATES:
        vs = results.get(gate)
        if vs is None:
            continue
        counts[gate] = len(vs)
        idents[gate] = len({v.baseline_ident for v in vs})
        for v in vs:
            items.append([v.gate, v.file, v.key, v.sev])
    payload = {
        "generated_at": time.strftime("%Y-%m-%d %H:%M:%S %z"),
        "wiki_head": run_git(wiki_root, ["rev-parse", "HEAD"]) or "",
        "code_revision": revision,
        "note": ("최초 실행 시점의 잔여 위반 동결. 게이트는 이 목록에 없는 신규 error "
                 "위반만 FAIL 로 판정한다. 항목 해소는 2층 확산 백로그 소관. "
                 "동결 단위는 (게이트, 파일, 안정 식별자, 심각도) 이며 라인 번호를 쓰지 않는다 — "
                 "문서를 고칠 때마다 baseline 이 통째로 무효가 되는 것을 막기 위함이고, "
                 "대신 같은 식별자의 출현 횟수 증가는 신규로 잡히지 않는다."),
        "counts": counts,
        "identity_counts": idents,
        "violations": sorted({tuple(x) for x in items}),
    }
    with open(path, "w", encoding="utf-8") as f:
        json.dump(payload, f, ensure_ascii=False, indent=1)
        f.write("\n")
    return payload


# ---------------------------------------------------------------------------
# 실행
# ---------------------------------------------------------------------------

def code_revision(code_root):
    if not code_root or not os.path.isdir(code_root):
        return "(코드 저장소 미지정)"
    branch = run_git(code_root, ["rev-parse", "--abbrev-ref", "HEAD"]) or "?"
    sha = run_git(code_root, ["rev-parse", "HEAD"]) or "?"
    return "%s @ %s" % (branch, sha)


def run_gates(ctx, gates):
    results = {}
    for g in gates:
        results[g] = GATE_FUNCS[g](ctx)
    return results


def report(ctx, results, baseline, revision, verbose_limit):
    print("Typen 문서 게이트")
    print("  Wiki 루트    : %s" % ctx.wiki_root)
    print("  코드 리비전  : %s" % revision)
    print("  실행 시각    : %s" % time.strftime("%Y-%m-%d %H:%M:%S %z"))
    n_entry = len([r for r in ctx.set_s if r in ENTRY_POINTS])
    print("  검사 대상 S  : %d 문서 (진입점 %d + 그 밖 %d)"
          % (len(ctx.set_s), n_entry, len(ctx.set_s) - n_entry))
    print("  baseline     : %s" % ("동결 식별자 %d" % len(baseline) if baseline is not None
                                   else "없음 (전 위반이 신규로 계산된다)"))
    print("")

    new_errors = 0
    new_warnings = 0
    known_total = 0
    for gate in ALL_GATES:
        if gate not in results:
            continue
        vs = results[gate]
        new = [v for v in vs if baseline is None or v.baseline_ident not in baseline]
        known = [v for v in vs if baseline is not None and v.baseline_ident in baseline]
        ne = [v for v in new if v.sev == "error"]
        nw = [v for v in new if v.sev == "warning"]
        new_errors += len(ne)
        new_warnings += len(nw)
        known_total += len(known)
        status = "FAIL" if ne else "PASS"
        extra = ""
        if gate == "G7":
            extra = "  [allowlist %d 항목]" % getattr(ctx, "g7_allow_count", 0)
        print("[%s] %-16s %s  신규 %d (error %d / warning %d) · 기존 %d%s"
              % (gate, GATE_TITLES[gate], status, len(new), len(ne), len(nw),
                 len(known), extra))
        shown = 0
        for v in new:
            print("      NEW   (%s) %s" % (v.sev, v.render()))
            shown += 1
            if shown >= verbose_limit:
                print("      ... 신규 %d 건 중 %d 건만 표시" % (len(new), shown))
                break
    print("")
    print("결과: 신규 error %d · 신규 warning %d · baseline 기존 %d"
          % (new_errors, new_warnings, known_total))
    return 1 if new_errors else 0


# ---------------------------------------------------------------------------
# self-test — 게이트 자신의 검출력 검증
# ---------------------------------------------------------------------------

SELF_TEST_FILES = {
    # 진입점 -----------------------------------------------------------------
    "README.md": """# 문서

- [Overview](Overview.md)

## 3. 현행 문서 전량

| 문서 | 층 | 역할 |
|---|---|---|
| [Overview](Overview.md) | 1층 | 조망 |
| [Alpha Spec](Specs/alpha/alpha-spec.md) | 2층 | 계약 |
| [Beta Spec](Specs/beta/beta-spec-v0.3.md) | 2층 | legacy |
| [Ghost](Ghost.md) | ? | 표 과잉 (부재 문서 지목) |
| [Archives](Archives.md) | 사료 | 색인 |
| [Decisions](Decisions.md) | 원장 | ADR 원장 |

**이 표에 없는 현행 문서**

| 대상 | 등재처 |
|---|---|
| 템플릿 | §1 |

원장 행이 없는 ADR (G9 ① 픽스처 — 도달성은 여기서 보장): [ADR-0004](Decisions/ADR-0004-라.md)
""",
    # 1층 --------------------------------------------------------------------
    "Overview.md": """# Overview

## 4. 모듈 지도

| 모듈 | 코드 패키지 경로 |
|---|---|
| Alpha | `domain/alpha` |
| Delta | `core/delta`, `core/delta/inner` |
| Zeta | `platform/zeta/api` |
| Ghost | `domain/ghost` |

버전 라벨(비-`Specs/` 문서에서도 검출 — G8 검사 범위는 집합 S 전역):
[Alpha Spec v1.2](Specs/alpha/alpha-spec.md).
""",
    # 2층 — 신 템플릿 적용 (비-legacy) ---------------------------------------
    "Specs/alpha/alpha-spec.md": """# Alpha Spec

| Version | 0.1 |
|---|---|

## 0. 표기 규약

- 등급 표기 규약.

## 1. 계약 [계약]

코드 대응: `app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:Alpha`.
실재 심볼: `app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:computeAlpha`.
부재 파일: `app/src/main/java/com/starpiece/typen/domain/alpha/Missing.kt`.
부재 심볼: `app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:reflowPermanentPage`.
부재 심볼 2: `app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:beginTransaction`.
다른 모듈의 실재 파일: `core/delta/src/main/kotlin/com/starpiece/typen/core/delta/inner/Delta.kt:Delta`.
다른 모듈의 부재 파일: `core/delta/src/main/kotlin/com/starpiece/typen/core/delta/Missing.kt`.
다른 모듈의 부재 심볼: `core/delta/src/main/kotlin/com/starpiece/typen/core/delta/inner/Delta.kt:notInDelta`.
다른 모듈의 부재 빌드 파일: `core/delta/missing.gradle.kts`.
다른 모듈의 부재 디렉토리: `core/delta/src/main/kotlin/com/starpiece/typen/core/delta/gone/`.
세 단계 경로 모듈의 실재 파일: `platform/zeta/api/src/main/kotlin/com/starpiece/typen/platform/zeta/api/Zeta.kt:Zeta`.
세 단계 경로 모듈의 부재 파일: `platform/zeta/api/src/main/kotlin/com/starpiece/typen/platform/zeta/api/Missing.kt`.
없어진 모듈의 파일: `core/gone/src/main/kotlin/com/starpiece/typen/core/gone/Gone.kt`.
코드가 아닌 경로는 검사 밖: `media/img-1.png` · `docs/NoSuch.md` · `pages/`.
부재 타입: `DefaultLineBreaker`.
fun interface 타입: `AlphaEncoder` · `app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:AlphaEncoder`.
깨진 링크: [없음](../../NoSuchDoc.md).
동결 직링크: [구판](../../Archives/Specs/alpha/alpha-spec-v0.1.md).
버전 라벨: [Overview v1.2](../../Overview.md).
wire 세대 라벨: [wire v2.6 형상](../../Overview.md).
wire 세대 라벨 x 변종: [wire v2.x 형상](../../Overview.md).
식별자 내부 오탐 금지: [Nav0.8 화면](../../Overview.md).
평탄화 전 형식 링크: [옛 Overview](/Docs/Overview).
대상이 있어도 절대 경로는 위반: [Overview](/Overview).
확장자 생략은 위반: [Overview](../../Overview).
외부 링크는 검사 밖: [저장소](https://example.com/typen).
같은 문서 앵커는 검사 밖: [정상 절](#4-정상-절-계약).

## 2. 목표 [목표 설계]

부재 심볼(강등 대상): `app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:notThere`.

## 3. 무표기 절

등급이 없다.

## 4. 정상 절 [계약]

```
이 펜스 안의 [링크](/NoSuchDocInFence) 와 `app/nope/Fake.kt` 와 [Ghost v9.9](../../Overview.md) 는 검사 대상이 아니다.
```

작업 기록 링크는 위반: [Planning Worklog v0.1](../../Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-01-문서체계재설계-v0.1.md).
""",
    # 2층 — legacy (§0 미보유) + 버전 파일명 -----------------------------------
    "Specs/beta/beta-spec-v0.3.md": """# Beta Spec v0.3

## 1. 계약

부재 파일(legacy 강등): `app/src/main/java/com/starpiece/typen/domain/beta/Missing.kt`.
동결 직링크(legacy 강등): [구판](../../Archives/Specs/alpha/alpha-spec-v0.1.md).
버전 라벨(legacy 도 검출): [Overview v1.2](../../Overview.md).
""",
    # 템플릿 (집합 S 제외) -----------------------------------------------------
    "Specs/spec-template.md": "# 템플릿\n\n[치환자]({도메인}/{파일명}.md)\n",
    "Decisions/adr-template.md": "# ADR 템플릿\n\n[치환자](ADR-{NNNN}-{요약}.md)\n",
    # ADR 원장 (G9 위반 루트 A) ---------------------------------------------
    "Decisions.md": """# Decisions

## 주제

| 주제 | 범위 |
|---|---|
| 아키텍처 · 기반 기술 | 구조 |
| 커서 | 커서 |
| 갑 | 갑 |
| 을 | 을 |
| 빈 주제 | 아무도 없다 |

## 모듈별 경로

<!-- ADR-LEDGER MODULES BEGIN -->
<!-- ADR-LEDGER MODULES END -->

## 주제별 결정

<!-- ADR-LEDGER TOPICS BEGIN -->
<!-- ADR-LEDGER TOPICS END -->

## 원장

| 번호 | 제목 | 상태 | 결정일 | 주제 | 등재 사유 |
|---|---|---|---|---|---|
| [ADR-0001](Decisions/ADR-0001-가.md) | 손으로 바꾼 제목 | Accepted | 2026-01-01 | 아키텍처 · 기반 기술 | 사유 |
| [ADR-0002](Decisions/ADR-0002-나.md) | 나 | Accepted | 2026-01-01 | 커서, 미등록 | 사유 |
| [ADR-0003](Decisions/ADR-0003-다.md) | 다 | Accepted | 2026-01-01 | 커서 | 사유 |
| [ADR-0005](Decisions/ADR-0005-마.md) | 마 | Accepted | 2026-01-01 | 커서 | 사유 |
| [ADR-0006](Decisions/ADR-0006-바.md) | 바 | Accepted | 2026-01-01 | 커서, 갑, 을, 아키텍처 · 기반 기술 | 사유 |
| [ADR-0007](Decisions/ADR-0007-사.md) | 사 | Proposed | 2026-01-01 |  | 사유 |
| [ADR-0008](Decisions/ADR-0008-아.md) | 아 | Accepted | 2026-01-01 | 커서, 커서 | 사유 |
| [ADR-0009](Decisions/ADR-0009-자.md) | 자 | Accepted | 2026-01-01 | 갑 | 사유 |
| [ADR-0010](Decisions/ADR-0010-차.md) | 차 | x | x | 커서 | 사유 |
""",
    "Decisions/ADR-0001-가.md": """# ADR-0001: 가

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (2항 — [ADR-0003](ADR-0003-다.md) 로 부분 대체) |
| 결정일 | 2026-01-01 |
| 이슈 | — |
| 관련 모듈 | Layout |
| 대체 | — |
""",
    "Decisions/ADR-0002-나.md": "# ADR-0002: 나\n\n| 항목 | 내용 |\n|---|---|\n| 상태 | Accepted |\n"
                                     "| 결정일 | 2026-01-01 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0003-다.md": "# ADR-0003: 다\n\n| 항목 | 내용 |\n|---|---|\n| 상태 | Accepted |\n"
                                     "| 결정일 | 2026-01-01 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0004-라.md": "# ADR-0004: 라\n\n| 항목 | 내용 |\n|---|---|\n| 상태 | Accepted |\n"
                                     "| 결정일 | 2026-01-01 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0005-마.md": "# ADR-0050: 번호가 파일명과 다르다\n\n| 항목 | 내용 |\n|---|---|\n"
                                     "| 상태 | Accepted |\n| 결정일 | 2026-01-01 |\n| 이슈 | — |\n"
                                     "| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0006-바.md": "# ADR-0006: 바\n\n| 항목 | 내용 |\n|---|---|\n| 상태 | Accepted |\n"
                                     "| 결정일 | 2026-01-01 |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0007-사.md": "# ADR-0007: 사\n\n| 항목 | 내용 |\n|---|---|\n| 상태 | Proposed |\n"
                                     "| 결정일 | 2026-01-01 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0008-아.md": "# ADR-0008: 아\n\n| 항목 | 내용 |\n|---|---|\n| 상태 | Accepted (근거 없음) |\n"
                                     "| 결정일 | 2026-01-01 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0009-자.md": "# ADR-0009: 자\n\n| 항목 | 내용 |\n|---|---|\n"
                                     "| 상태 | Accepted (1항 — ADR-0099 로 부분 대체) |\n"
                                     "| 결정일 | 2026-01-01 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0010-차.md": "# ADR 0010 차\n\n| 항목 | 내용 |\n|---|---|\n"
                                     "| 상태 | Superseded by [ADR-0002](ADR-0002-나.md) · "
                                     "[ADR-0003](ADR-0003-다.md) |\n"
                                     "| 결정일 | 미상 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    # 인덱스에서 누락된 현행 문서 (R9 의 실패 형태) -----------------------------
    "Orphan.md": "# 고아 문서\n\n어느 진입점에서도 링크되지 않고 인덱스 표에도 없다.\n",
    # 사료 -------------------------------------------------------------------
    "Archives.md": "# Archives\n\n- [사료 v0.1](Archives/Specs/alpha/alpha-spec-v0.1.md)\n",
    "Archives/Specs/alpha/alpha-spec-v0.1.md": "# Alpha Spec v0.1 (동결)\n",
    # 어디서도 링크되지 않는 사료 — 집합 S 에 새어 들면 G2 orphan · G7 누락으로 드러난다
    "Archives/Plan/옛계획.md": "# 옛 계획 (동결)\n",
}

SELF_TEST_CODE = {
    "settings.gradle.kts": 'include(":app")\ninclude(":core:delta")\ninclude(":platform:zeta:api")\n'
                           'include(":platform:eta:api")\n',
    "platform/zeta/api/src/main/kotlin/com/starpiece/typen/platform/zeta/api/Zeta.kt":
        "package com.starpiece.typen.platform.zeta.api\n\nclass Zeta\n",
    "platform/eta/api/src/main/kotlin/com/starpiece/typen/platform/eta/api/Eta.kt":
        "package com.starpiece.typen.platform.eta.api\n\nclass Eta\n",
    "core/delta/src/main/kotlin/com/starpiece/typen/core/delta/inner/Delta.kt":
        "package com.starpiece.typen.core.delta.inner\n\nclass Delta\n",
    "core/delta/src/main/kotlin/com/starpiece/typen/core/epsilon/Epsilon.kt":
        "package com.starpiece.typen.core.epsilon\n\nclass Epsilon\n",
    "app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt":
        "package com.starpiece.typen.domain.alpha\n\n"
        "class Alpha {\n    fun computeAlpha(): Int = 0\n}\n\n"
        "fun interface AlphaEncoder {\n    fun encode(): Int\n}\n",
    "app/src/main/java/com/starpiece/typen/domain/beta/Beta.kt":
        "package com.starpiece.typen.domain.beta\n\nclass Beta\n",
}

# 픽스처가 반드시 검출되어야 하는 위반 (gate, file, key)
SELF_TEST_EXPECT = {
    ("G1", "Specs/alpha/alpha-spec.md", "../../NoSuchDoc.md"),
    ("G1", "Specs/alpha/alpha-spec.md", "../../Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-01-문서체계재설계-v0.1.md"),  # 작업 기록 링크는 대상이 없다
    ("G1", "Specs/alpha/alpha-spec.md", "/Docs/Overview"),                   # 평탄화 전 형식 링크
    ("G1", "Specs/alpha/alpha-spec.md", "/Overview"),                        # 대상이 있어도 절대 경로
    ("G1", "Specs/alpha/alpha-spec.md", "../../Overview"),                   # 확장자 생략 — 저장소 화면은 보충하지 않는다
    ("G5", "Specs/alpha/alpha-spec.md", "../../Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Planning-01-문서체계재설계-v0.1.md"),  # 작업 기록 대상 허용 없음
    ("G8", "Specs/alpha/alpha-spec.md", "label:Planning Worklog v0.1"),      # ⑥ 작업 기록 대상 면제 없음
    ("G2", "Orphan.md", "orphan"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "path:app/src/main/java/com/starpiece/typen/domain/alpha/Missing.kt"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:reflowPermanentPage"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:beginTransaction"),
    ("G3", "Specs/alpha/alpha-spec.md", "pascal:DefaultLineBreaker"),
    ("G3", "Overview.md", "pkg:domain/ghost"),
    ("G3", "Overview.md", "map:domain/beta"),
    ("G3", "Overview.md", "map:core/epsilon"),                               # app 밖 모듈의 패키지도 지도에 있어야 한다
    ("G3", "Overview.md", "map:platform/eta/api"),                           # 세 단계 경로 모듈은 모듈 경로로 찾는다
    ("G3", "Specs/alpha/alpha-spec.md",
     "path:core/delta/src/main/kotlin/com/starpiece/typen/core/delta/Missing.kt"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:core/delta/src/main/kotlin/com/starpiece/typen/core/delta/inner/Delta.kt:notInDelta"),
    ("G3", "Specs/alpha/alpha-spec.md", "path:core/delta/missing.gradle.kts"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "path:platform/zeta/api/src/main/kotlin/com/starpiece/typen/platform/zeta/api/Missing.kt"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "dir:core/delta/src/main/kotlin/com/starpiece/typen/core/delta/gone"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "path:core/gone/src/main/kotlin/com/starpiece/typen/core/gone/Gone.kt"),  # 모듈 목록에 없는 모듈
    ("G4", "Specs/beta/beta-spec-v0.3.md", "versioned-file"),
    ("G5", "Specs/alpha/alpha-spec.md", "../../Archives/Specs/alpha/alpha-spec-v0.1.md"),
    ("G6", "Specs/alpha/alpha-spec.md", "heading:3. 무표기 절"),
    ("G7", "README.md", "missing-row:Orphan.md"),
    ("G7", "README.md", "phantom-row:Ghost.md"),
    ("G8", "Specs/alpha/alpha-spec.md", "label:Overview v1.2"),          # ① 비-legacy
    ("G8", "Specs/beta/beta-spec-v0.3.md", "label:Overview v1.2"),       # ② legacy 도 검출
    ("G8", "Specs/alpha/alpha-spec.md", "label:wire v2.6 형상"),         # ⑤ wire 세대는 라벨 밖에서만 보존
    ("G8", "Specs/alpha/alpha-spec.md", "label:wire v2.x 형상"),         # ⑤′ x 변종 — LABEL_VERSION_RE 의 (?:\d+|x) 분기 가드
    ("G8", "Specs/beta/beta-spec-v0.3.md", "h1:Beta Spec v0.3"),         # ⑧ D8 H1
    ("G8", "Specs/alpha/alpha-spec.md", "meta:Version"),                 # ⑧ D8 메타 행
    ("G8", "Overview.md", "label:Alpha Spec v1.2"),                      # 검사 범위 = 집합 S 전역
    # G9 위반 루트 A — render 가 중단되지 않는 위반
    ("G9", "Decisions.md", "row-missing:ADR-0004"),                      # ① 누락 행
    ("G9", "Decisions/ADR-0005-마.md", "h1-number"),                     # ② H1 번호 불일치
    ("G9", "Decisions/ADR-0006-바.md", "head-row:이슈"),                 # ② 필수 행 누락
    ("G9", "Decisions/ADR-0007-사.md", "status-prefix"),                 # ② 상태 접두
    ("G9", "Decisions/ADR-0008-아.md", "partial-refs"),                  # ② `Accepted (` 무참조
    ("G9", "Decisions/ADR-0010-차.md", "h1-format"),                     # ② H1 형식
    ("G9", "Decisions/ADR-0010-차.md", "superseded-refs"),               # ② `Superseded by` 참조 2개
    ("G9", "Decisions/ADR-0010-차.md", "date"),                          # ② 결정일 형식
    ("G9", "Decisions.md", "topic:ADR-0002:미등록"),                     # ③ 어휘 밖 값
    ("G9", "Decisions.md", "topic-count:ADR-0006"),                      # ③ 4개
    ("G9", "Decisions.md", "topic-empty:ADR-0007"),                      # ③ 빈 칸
    ("G9", "Decisions.md", "topic-dup:ADR-0008:커서"),                   # ③ 중복
    ("G9", "Decisions.md", "stale"),                                     # ④ (행 누락 · 빈 생성 영역과 겹침 — 생성 칸 단독은 루트 C2)
    ("G9", "Decisions/ADR-0001-가.md", "rel:0001->0003"),                # ⑤ 신 ADR 대체 행 무지목
    ("G9", "Decisions/ADR-0009-자.md", "rel-target:0009->0099"),         # ⑤ 지목 대상 부재
}

# 픽스처에서 절대 검출되면 안 되는 것 (과검출 방지 — 게이트 정직성의 반대편)
SELF_TEST_FORBID = {
    ("G1", "Specs/alpha/alpha-spec.md", "/NoSuchDocInFence"),  # 코드펜스 내부
    ("G1", "Specs/alpha/alpha-spec.md", "https://example.com/typen"),  # 외부 링크
    ("G1", "Specs/alpha/alpha-spec.md", "#4-정상-절-계약"),               # 같은 문서 앵커
    ("G6", "Specs/alpha/alpha-spec.md", "heading:1. 계약 [계약]"),
    ("G6", "Specs/beta/beta-spec-v0.3.md", "heading:1. 계약"),        # legacy 면제
    ("G7", "README.md", "missing-row:Specs/spec-template.md"),          # 템플릿은 S 밖
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:computeAlpha"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:core/delta/src/main/kotlin/com/starpiece/typen/core/delta/inner/Delta.kt:Delta"),
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:platform/zeta/api/src/main/kotlin/com/starpiece/typen/platform/zeta/api/Zeta.kt:Zeta"),
    ("G3", "Overview.md", "pkg:platform/zeta/api"),
    ("G3", "Overview.md", "map:platform/zeta/api"),
    ("G3", "Overview.md", "map:platform/zeta"),                              # 세 단계 경로 모듈을 두 단계로 줄여 찾지 않는다
    ("G3", "Overview.md", "pkg:core/delta"),
    ("G3", "Overview.md", "pkg:core/delta/inner"),
    ("G3", "Overview.md", "map:core/delta"),
    ("G3", "Specs/alpha/alpha-spec.md", "path:media/img-1.png"),         # 모듈 밖 · src 없는 경로
    ("G3", "Specs/alpha/alpha-spec.md", "path:docs/NoSuch.md"),
    ("G3", "Specs/alpha/alpha-spec.md", "dir:pages"),
    ("G3", "Specs/alpha/alpha-spec.md", "pascal:AlphaEncoder"),          # fun interface 선언 인식(전역 선언 집합)
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:AlphaEncoder"),
    ("G8", "Specs/alpha/alpha-spec.md", "label:없음"),                   # ③ 무버전
    ("G8", "Specs/alpha/alpha-spec.md", "label:Ghost v9.9"),             # ④ 코드펜스 내부
    ("G8", "Archives.md", "label:사료 v0.1"),                            # ⑦ Archives 문서 자체 면제
    ("G8", "Specs/alpha/alpha-spec.md", "h1:Alpha Spec"),                # ⑧ 무버전 H1 은 미검출
    ("G8", "Specs/alpha/alpha-spec.md", "label:Nav0.8 화면"),            # 식별자 내부 오탐 차단(lookbehind)
    ("G9", "Decisions.md", "row-missing:ADR-0003"),                      # 행 있는 ADR
    ("G9", "Decisions/ADR-0009-자.md", "partial-refs"),                  # 참조가 있으면 무참조 아님
    ("G9", "Decisions.md", "topic:ADR-0001:아키텍처 · 기반 기술"),       # 이름 안 ` · ` 는 구분자가 아니다
    ("G2", "Decisions/ADR-0004-라.md", "orphan"),                        # 원장 밖 링크로 도달
    ("G7", "README.md", "missing-row:Decisions/ADR-0001-가.md"),           # ADR 파일은 G7 allowlist
    ("G7", "README.md", "missing-row:Archives/Specs/alpha/alpha-spec-v0.1.md"),  # Archives 는 S 밖
    ("G2", "Archives/Plan/옛계획.md", "orphan"),                          # Archives 는 S 밖 (링크 없는 사료)
    ("G7", "README.md", "missing-row:Archives/Plan/옛계획.md"),             # Archives 는 S 밖 (링크 없는 사료)
    ("G5", "Archives.md", "Archives/Specs/alpha/alpha-spec-v0.1.md"),     # Archives 색인 문서 면제
}

# 강등되면 안 되는 항목 (warning 으로 내려오면 실패) — Overview 의 비-legacy 강제(NON_LEGACY_FORCED)가
#   경로 상수 불일치로 풀리면 존재만 보는 검출 필수는 통과하므로 등급까지 본다
SELF_TEST_ERROR_ONLY = {
    ("G3", "Overview.md", "pkg:domain/ghost"),
}

# 등급 강등이 실제로 일어나야 하는 항목 (error 로 올라오면 실패)
SELF_TEST_WARNING_ONLY = {
    ("G3", "Specs/alpha/alpha-spec.md",
     "sym:app/src/main/java/com/starpiece/typen/domain/alpha/Alpha.kt:notThere"),   # [목표 설계]
    ("G3", "Specs/beta/beta-spec-v0.3.md",
     "path:app/src/main/java/com/starpiece/typen/domain/beta/Missing.kt"),          # legacy
    ("G5", "Specs/beta/beta-spec-v0.3.md",
     "../../Archives/Specs/alpha/alpha-spec-v0.1.md"),                            # legacy
    ("G9", "Decisions.md", "vocab-unused:빈 주제"),                               # 소속 0건 어휘
}

# G9 정상 루트 C — 위반 없는 원장 (다중 주제 · 부분 대체 · Superseded · 모듈별 경로). 손으로 쓴 리터럴이다
G9_ADR_HEAD = "\n\n| 항목 | 내용 |\n|---|---|\n"
G9_CLEAN_FILES = {
    "Decisions/ADR-0001-첫결정.md":
        "# ADR-0001: 첫 결정 — 부제" + G9_ADR_HEAD +
        "| 상태 | Accepted (2항 — [ADR-0003](ADR-0003-셋째.md) 로 부분 대체) |\n"
        "| 결정일 | 2026-01-02 (주석) |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0002-둘째.md":
        "# ADR-0002: 둘째 결정" + G9_ADR_HEAD +
        "| 상태 | Superseded by [ADR-0003](ADR-0003-셋째.md) |\n"
        "| 결정일 | 2026-01-03 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
    "Decisions/ADR-0003-셋째.md":
        "# ADR-0003: 셋째 결정" + G9_ADR_HEAD +
        "| 상태 | Accepted |\n| 결정일 | 2026-01-04 |\n| 이슈 | — |\n| 관련 모듈 | Layout |\n"
        "| 대체 | Supersedes [ADR-0002](ADR-0002-둘째.md) · [ADR-0001](ADR-0001-첫결정.md) 2항 부분 대체 |\n",
    "Specs/alpha/alpha-spec.md": "# Alpha Spec\n\n## 3. 관련 ADR [위임]\n",
    "Specs/spec-template.md": "# 템플릿\n\n## 9. 관련 ADR [위임]\n",
    "Decisions.md": """# Decisions

## 주제

| 주제 | 범위 |
|---|---|
| 아키텍처 · 기반 기술 | 구조 |
| 커서 | 커서 |

## 모듈별 경로

<!-- ADR-LEDGER MODULES BEGIN -->
| 모듈 Spec | 관련 ADR 절 |
|---|---|
| [Alpha Spec](Specs/alpha/alpha-spec.md) | §3 관련 ADR |
<!-- ADR-LEDGER MODULES END -->

## 주제별 결정

<!-- ADR-LEDGER TOPICS BEGIN -->
### 아키텍처 · 기반 기술

3건 (주 2 · 보조 1)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0001](Decisions/ADR-0001-첫결정.md) | 첫 결정 | Accepted · 부분 대체 → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-02 | 주 |
| [ADR-0002](Decisions/ADR-0002-둘째.md) | 둘째 결정 | Superseded → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-03 | 주 |
| [ADR-0003](Decisions/ADR-0003-셋째.md) | 셋째 결정 | Accepted | 2026-01-04 | 보조 |

### 커서

1건 (주 1 · 보조 0)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0003](Decisions/ADR-0003-셋째.md) | 셋째 결정 | Accepted | 2026-01-04 | 주 |
<!-- ADR-LEDGER TOPICS END -->

## 원장

| 번호 | 제목 | 상태 | 결정일 | 주제 | 등재 사유 |
|---|---|---|---|---|---|
| [ADR-0001](Decisions/ADR-0001-첫결정.md) | 첫 결정 | Accepted · 부분 대체 → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-02 | 아키텍처 · 기반 기술 | 사유 1 |
| [ADR-0002](Decisions/ADR-0002-둘째.md) | 둘째 결정 | Superseded → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-03 | 아키텍처 · 기반 기술 | 사유 2 |
| [ADR-0003](Decisions/ADR-0003-셋째.md) | 셋째 결정 | Accepted | 2026-01-04 | 커서, 아키텍처 · 기반 기술 | 사유 `a \\| b` |
""",
}

_G9_LEDGER_C = G9_CLEAN_FILES["Decisions.md"]


def _sub1(text, old, new):
    """픽스처 변형 — 대상 문자열이 정확히 한 번 있어야 한다 (치환 빗나감으로 정상 원장이 되는 공허 픽스처 차단)."""
    assert text.count(old) == 1, old
    return text.replace(old, new)


# G9 루트 B · C — G9 만 실행. (이름, 파일, 검출 필수, 검출 금지 — None 이면 위반 집합 = 검출 필수 집합)
G9_ROOTS = [
    ("B1 유령 행 (render 중단 — ④ 미평가)",
     dict(G9_CLEAN_FILES, **{"Decisions.md": _sub1(
         _G9_LEDGER_C, "| 사유 2 |\n", "| 사유 2 |\n| ADR-0007 |  |  |  | 커서 | 유령 |\n")}),
     {("G9", "Decisions.md", "row-phantom:ADR-0007")},
     {("G9", "Decisions.md", "stale")}),
    ("B2 구형식 헤더 (구조 — ① · ③ · ④ 미평가, 다섯째 칸의 모듈 값이 주제로 읽히지 않음)",
     dict(G9_CLEAN_FILES, **{"Decisions.md": _sub1(_sub1(
         _G9_LEDGER_C, "| 번호 | 제목 | 상태 | 결정일 | 주제 | 등재 사유 |",
         "| 번호 | 제목 | 상태 | 결정일 | 모듈 | 등재 사유 |"),
         "| 2026-01-02 | 아키텍처 · 기반 기술 | 사유 1 |", "| 2026-01-02 | Layout | 사유 1 |")}),
     {("G9", "Decisions.md", "ledger-header")},
     {("G9", "Decisions.md", "stale"),
      ("G9", "Decisions.md", "topic:ADR-0001:Layout")}),
    ("B3 입력 ADR 0건 (구조 — 원장 행이 유령 행으로 새지 않음)",
     {rel: body for rel, body in G9_CLEAN_FILES.items() if not rel.startswith("Decisions/")},
     {("G9", "Decisions.md", "no-input")},
     None),
    ("C 정상 원장 (위반 0)", G9_CLEAN_FILES, set(), None),
    ("C2 원장 표 생성 칸만 손으로 바꿈 (④ 단독)",
     dict(G9_CLEAN_FILES, **{"Decisions.md": _sub1(
         _G9_LEDGER_C, "| 둘째 결정 | Superseded → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-03 | "
                       "아키텍처 · 기반 기술 | 사유 2 |",
         "| 손으로 바꾼 제목 | Superseded → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-03 | "
         "아키텍처 · 기반 기술 | 사유 2 |")}),
     {("G9", "Decisions.md", "stale")},
     None),
]


def _g9_root_run(tmp, name, files):
    root = os.path.join(tmp, "g9-" + re.sub(r"\W", "", name.split(" ")[0]))
    for rel, body in files.items():
        p = os.path.join(root, rel)
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "w", encoding="utf-8") as f:
            f.write(body)

    class _C:
        wiki_root = root
    return {v.ident: v for v in gate_g9(_C())}


def _default_code_root_run(tmp, name, with_app, with_settings=True):
    """코드 저장소 배치(`<repo>/tools/` 의 이 스크립트 사본, `<repo>/docs/` Wiki 트리)로 `--wiki-root` · `--code-root` 없이 실행한다.

    `with_app` 이 거짓이면 `<repo>/app/` 을 만들지 않는다 — 기본 code-root 가 코드 저장소가 아닌 경우. `with_settings` 가
    거짓이면 모듈 목록(`settings.gradle.kts`)을 만들지 않는다.
    반환: (exit code, 표준 출력)
    """
    repo = os.path.join(tmp, name)
    tools_dir = os.path.join(repo, "tools")
    os.makedirs(tools_dir)
    os.makedirs(os.path.join(repo, "docs"))
    here = os.path.dirname(os.path.abspath(__file__))
    for script in ("docs_gate.py", "adr_ledger.py", "unit_test_report.py"):
        with open(os.path.join(here, script), encoding="utf-8") as src, \
                open(os.path.join(tools_dir, script), "w", encoding="utf-8") as dst:
            dst.write(src.read())
    with open(os.path.join(repo, "docs", "README.md"), "w", encoding="utf-8") as f:
        f.write("# 문서\n")
    if with_app:
        os.makedirs(os.path.join(repo, "app", "src"))
    if with_settings:
        with open(os.path.join(repo, "settings.gradle.kts"), "w", encoding="utf-8") as f:
            f.write('include(":app")\n')
    r = subprocess.run([sys.executable, os.path.join(tools_dir, "docs_gate.py"), "--no-baseline"],
                       capture_output=True, text=True)
    return r.returncode, r.stdout


def self_test():
    with tempfile.TemporaryDirectory() as tmp:
        wiki = os.path.join(tmp, "wiki")
        code = os.path.join(tmp, "code")
        for rel, body in SELF_TEST_FILES.items():
            p = os.path.join(wiki, rel)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, "w", encoding="utf-8") as f:
                f.write(body)
        for rel, body in SELF_TEST_CODE.items():
            p = os.path.join(code, rel)
            os.makedirs(os.path.dirname(p), exist_ok=True)
            with open(p, "w", encoding="utf-8") as f:
                f.write(body)

        ctx = Ctx(wiki, code)
        results = run_gates(ctx, ALL_GATES)
        found = {}
        for gate, vs in results.items():
            for v in (vs or []):
                found[v.ident] = v

        print("게이트 self-test — 픽스처 검출력 검증")
        print("  픽스처 문서 %d · 코드 %d · 검출 위반 %d"
              % (len(SELF_TEST_FILES), len(SELF_TEST_CODE), len(found)))
        ok = True

        print("\n  [검출 필수]")
        for ident in sorted(SELF_TEST_EXPECT):
            hit = ident in found
            ok &= hit
            print("    %s %s | %s | %s" % ("OK " if hit else "MISS", *ident))

        print("\n  [검출 금지 — 과검출 방지]")
        for ident in sorted(SELF_TEST_FORBID):
            hit = ident not in found
            ok &= hit
            print("    %s %s | %s | %s" % ("OK " if hit else "FALSE+", *ident))

        print("\n  [warning 강등 확인]")
        for ident in sorted(SELF_TEST_WARNING_ONLY):
            v = found.get(ident)
            hit = v is not None and v.sev == "warning"
            ok &= hit
            state = "OK " if hit else ("MISS" if v is None else "SEV=" + v.sev)
            print("    %s %s | %s | %s" % (state, *ident))

        print("\n  [error 등급 유지 확인]")
        for ident in sorted(SELF_TEST_ERROR_ONLY):
            v = found.get(ident)
            hit = v is not None and v.sev == "error"
            ok &= hit
            state = "OK " if hit else ("MISS" if v is None else "SEV=" + v.sev)
            print("    %s %s | %s | %s" % (state, *ident))

        print("\n  [G9 루트 B · C — G9 만 실행]")
        for (name, files, expect, forbid) in G9_ROOTS:
            got = _g9_root_run(tmp, name, files)
            print("    %s" % name)
            for ident in sorted(expect):
                hit = ident in got
                ok &= hit
                print("      %s %s | %s | %s" % ("OK " if hit else "MISS", *ident))
            if forbid is None:  # 위반 집합 = 검출 필수 집합 (정상 루트는 위반 0건)
                extra = sorted(set(got) - set(expect))
                hit = not extra
                ok &= hit
                print("      %s 그 밖의 위반 0건%s" % ("OK " if hit else "FALSE+",
                                                   "" if hit else " — " + ", ".join(
                                                       "%s|%s" % (k[1], k[2]) for k in extra)))
            else:
                for ident in sorted(forbid):
                    hit = ident not in got
                    ok &= hit
                    print("      %s %s | %s | %s" % ("OK " if hit else "FALSE+", *ident))

        print("\n  [기본 루트 — tools/ 배치, --wiki-root · --code-root 생략]")
        # SKIP 행 부재만 보면 실행이 멈춰 출력이 비어도 통과한다 — G3 결과 행(PASS/FAIL)의 존재를 함께 본다
        rc, out = _default_code_root_run(tmp, "repo-with-app", True)
        hit = (re.search(r"^\[G3\] .* (PASS|FAIL)  신규 \d", out, re.M) is not None
               and "SKIP  (--code-root 미지정)" not in out)
        ok &= hit
        print("    %s app/ 있음 → G3 실행 (결과 행 PASS/FAIL · SKIP 행 없음, 실제 exit %d)"
              % ("OK " if hit else "MISS", rc))
        rc, out = _default_code_root_run(tmp, "repo-without-app", False)
        hit = rc == 2 and "G3 를 실행할 수 없다" in out
        ok &= hit
        print("    %s app/ 없음 → exit 2 + 사유 행 (실제 %d)" % ("OK " if hit else "MISS", rc))
        rc, out = _default_code_root_run(tmp, "repo-without-settings", True, with_settings=False)
        hit = rc == 2 and "모듈 목록을 읽지 못했다" in out
        ok &= hit
        print("    %s settings.gradle.kts 없음 → exit 2 + 사유 행 (실제 %d)" % ("OK " if hit else "MISS", rc))

        print("\nself-test: %s" % ("PASS" if ok else "FAIL"))
        return 0 if ok else 1


# ---------------------------------------------------------------------------
# main
# ---------------------------------------------------------------------------

def main(argv=None):
    here = os.path.dirname(os.path.abspath(__file__))
    # 이 스크립트는 코드 저장소의 tools/ 에 있다 — 그 부모가 코드 저장소 루트, Wiki 트리는 루트의 docs/
    default_code = os.path.dirname(here)
    default_wiki = os.path.join(default_code, "docs")

    ap = argparse.ArgumentParser(
        description="Typen 문서 게이트 (G1~G9)",
        formatter_class=argparse.RawDescriptionHelpFormatter)
    ap.add_argument("--wiki-root", default=default_wiki, help="Wiki 트리 루트 (코드 저장소의 docs/)")
    ap.add_argument("--code-root", default=default_code,
                    help="코드 저장소 루트 (G3 대조 대상, 기본: 이 스크립트가 있는 tools/ 의 부모). "
                         "G3 를 실행하는데 app/ 이 없거나 모듈 목록을 읽지 못하면 exit 2")
    ap.add_argument("--baseline", default=None,
                    help="baseline 파일 경로 (기본: 이 스크립트 옆의 docs_gate_baseline.json)")
    ap.add_argument("--only", default=None, help="부분 실행 (예: --only G1,G3)")
    ap.add_argument("--write-baseline", action="store_true",
                    help="현재 위반 전량을 baseline 으로 동결한다")
    ap.add_argument("--no-baseline", action="store_true",
                    help="baseline 을 무시하고 전 위반을 신규로 계산한다")
    ap.add_argument("--limit", type=int, default=40, help="게이트별 신규 위반 출력 상한")
    ap.add_argument("--self-test", action="store_true",
                    help="픽스처로 게이트 자신의 검출력을 검증한다")
    args = ap.parse_args(argv)

    if args.self_test:
        return self_test()

    gates = ALL_GATES
    if args.only:
        gates = [g.strip().upper() for g in args.only.split(",") if g.strip()]
        bad = [g for g in gates if g not in GATE_FUNCS]
        if bad:
            ap.error("알 수 없는 게이트: %s" % ", ".join(bad))

    code_root = args.code_root if args.code_root and os.path.isdir(args.code_root) else None
    if "G3" in gates and (code_root is None or not os.path.isdir(os.path.join(code_root, "app"))):
        # G3 를 조용히 건너뛰면 신규 error 0 이 G3 없이 나온다 — 판정하지 않고 멈춘다
        print("G3 를 실행할 수 없다: 코드 저장소 루트가 아니다 (app/ 없음): %s" % args.code_root)
        print("  --code-root <코드 저장소 루트> 를 주거나, G3 를 빼려면 --only 로 게이트를 고른다")
        return 2
    ctx = Ctx(args.wiki_root, code_root)
    if "G3" in gates:
        try:
            ctx.module_dirs
        except unit_test_report.InputError as ex:
            print("G3 를 실행할 수 없다: 모듈 목록을 읽지 못했다 — %s" % ex)
            return 2
    revision = code_revision(code_root)
    baseline_path = args.baseline or os.path.join(here, "docs_gate_baseline.json")

    results = run_gates(ctx, gates)

    if args.write_baseline:
        if gates != ALL_GATES:
            ap.error("--write-baseline 은 전 게이트 실행에서만 허용된다 (--only 와 병용 불가)")
        payload = write_baseline(baseline_path, results, ctx.wiki_root, code_root, revision)
        print("baseline 동결: %s" % baseline_path)
        for g in ALL_GATES:
            print("  %s %d 건 (식별자 %d)"
                  % (g, payload["counts"].get(g, 0), payload["identity_counts"].get(g, 0)))
        print("  합계 위반 %d 건 → 동결 식별자 %d · 코드 리비전 %s"
              % (sum(payload["counts"].values()), len(payload["violations"]), revision))
        return 0

    baseline = None if args.no_baseline else load_baseline(baseline_path)
    return report(ctx, results, baseline, revision, args.limit)


if __name__ == "__main__":
    sys.exit(main())
