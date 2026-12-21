#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Docunote ADR 원장 인덱스 생성기 — `Decisions.md` 의 생성 영역을 ADR 파일에서 다시 쓴다.

표준 라이브러리만 사용한다 (문서 게이트 `tools/docs_gate.py` 와 같은 원칙). 경로는 Wiki 트리
(코드 저장소의 `docs/`) 기준이고, 문서 게이트도 이 모듈의 경로 상수를 쓴다.

정본 분담
---------
  ADR 파일 (H1 · 머리 표)      제목 · 상태(대체 범위 상세) · 결정일 — 정본
  원장 표의 수기 칸            주제 · 등재 사유 — 인덱스가 정본 (사람이 기입)
  주제 어휘 표 (`## 주제`)     주제 이름 · 범위 — 인덱스가 정본 (사람이 기입)
  생성 영역                    원장 표의 번호 · 제목 · 상태 · 결정일 칸,
                               주제별 절 (TOPICS 마커), 모듈별 경로 표 (MODULES 마커)

생성 규칙
---------
  번호     `[ADR-NNNN](Decisions/{파일 이름})` — `Decisions.md` 기준 상대 경로, 확장자까지
  제목     H1 `# ADR-NNNN: {제목}` 의 첫 " — " 앞 본제목 (없으면 전체), `|` 는 `\\|`
  상태     `Accepted` / `Accepted · 부분 대체 → {대체한 ADR}` / `Superseded → {ADR}` / `Deprecated`
           — 상태 행이 참조한 ADR 링크는 파일 stem 에서 다시 만들고, 파일이 없으면 글자로 쓴다
  결정일   머리 표 결정일 행의 첫 YYYY-MM-DD (괄호 주석은 싣지 않는다)
  주제 칸  `주제A` 또는 `주제A, 주제B, 주제C` — 구분자 ", ", 1~3개, 첫째 = 주 주제

입력 ADR 집합
-------------
  git 추적 ADR 파일 ∪ 원장 표에 이미 행이 있는 미추적 ADR 파일.
  추적 목록은 `git ls-files -z` 로 얻는다 (`-z` 없이는 한글 파일명이 8진 이스케이프로 나온다).
  git 이 아닌 루트는 파일시스템 목록으로 대체한다. 입력이 0건이면 구조 오류다.

사용법 (코드 저장소 루트 기준 — Wiki 트리는 docs/)
------
  python3 tools/adr_ledger.py --next        # 다음 ADR 번호 (작업 트리 ∪ 로컬 모든 브랜치의 최대 + 1)
  python3 tools/adr_ledger.py --write       # Decisions.md 생성 영역 갱신
  python3 tools/adr_ledger.py --check       # 생성 영역이 최신인지 확인 (다르면 exit 1)
  python3 tools/adr_ledger.py --self-test   # 픽스처로 생성 규칙 검증

등재 절차: 번호는 등재 직전 `--next` 로 정한다 — 병행 이슈의 ADR 은 merge 전까지 각자의 topic
브랜치에만 있어 작업 트리만 보면 같은 번호를 잡는다. 문서 트리를 평탄화하기 전에 갈라진 브랜치는
ADR 을 옛 배치(`docs/Docs/Decisions/`)에 두므로 `--next` 는 두 배치를 모두 본다. ADR 파일을 만들고 원장 표에 행(번호 칸 + 주제 ·
등재 사유 칸)을 쓴 뒤 `--write`.
또는 ADR 파일을 `git add` 하고 `--write` 로 빈 행을 받은 뒤 수기 칸을 채워 다시 `--write`.
원장 정합 검사는 문서 게이트 G9 가 `check()` 로 수행한다.
"""

from __future__ import annotations

import argparse
import difflib
import os
import re
import subprocess
import sys
import tempfile

# ---------------------------------------------------------------------------
# 상수
# ---------------------------------------------------------------------------

DECISIONS_REL = "Decisions.md"
DECISIONS_DIR = "Decisions"
SPECS_DIR = "Specs"
# 문서 트리 평탄화 전의 ADR 배치 — 평탄화 전에 갈라진 브랜치의 번호를 `--next` 가 놓치지 않게 함께 본다
LEGACY_DECISIONS_DIR = "Docs/Decisions"
SPEC_TEMPLATE = "spec-template.md"

ADR_FILE_RE = re.compile(r"^ADR-(\d{4})-.+\.md$")
ADR_REF_RE = re.compile(r"ADR-(\d{4})")
H1_RE = re.compile(r"^# ADR-(\d{4}): (.*\S)\s*$")
HEAD_ROW_RE = re.compile(r"^\| (상태|결정일|이슈|관련 모듈|대체) \| (.*) \|\s*$")
HEAD_ROWS = ("상태", "결정일", "이슈", "관련 모듈", "대체")
DATE_RE = re.compile(r"^(\d{4}-\d{2}-\d{2})")
ROW_NUM_RE = re.compile(r"^(?:\[ADR-(\d{4})\]\([^)]*\)|ADR-(\d{4}))$")
SPEC_ADR_SECTION_RE = re.compile(r"^## (\d+)\. 관련 ADR")

VOCAB_HEADING = "## 주제"
LEDGER_HEADING = "## 원장"
# 공개 원장에서 뺀 ADR 번호(작업 절차 결정의 비공개 이전 등) — 파일은 없고 번호는 재사용하지 않는다
RETIRED_HEADING = "## 결번"
RETIRED_HEADER = ["번호", "제목", "사유"]
VOCAB_HEADER = ["주제", "범위"]
LEDGER_HEADER = ["번호", "제목", "상태", "결정일", "주제", "등재 사유"]
TOPIC_TABLE_HEADER = "| 번호 | 제목 | 상태 | 결정일 | 소속 |"
MODULE_TABLE_HEADER = "| 모듈 Spec | 관련 ADR 절 |"

MARKERS = {
    "TOPICS": ("<!-- ADR-LEDGER TOPICS BEGIN -->", "<!-- ADR-LEDGER TOPICS END -->"),
    "MODULES": ("<!-- ADR-LEDGER MODULES BEGIN -->", "<!-- ADR-LEDGER MODULES END -->"),
}

TOPIC_SEP = ", "
MAX_TOPICS = 3
TITLE_SEP = " — "
FIX_HINT = "python3 tools/adr_ledger.py --write"


# ---------------------------------------------------------------------------
# 자료 구조
# ---------------------------------------------------------------------------

class Problem:
    """원장 정합 위반 1건. 문서 게이트 G9 가 Violation 으로 옮긴다.

    `item` 은 Planning 의 검사 항목 이름(구조 · ① ~ ⑤), `key` 는 라인 번호 없는 안정 식별자다.
    """

    __slots__ = ("item", "file", "line", "key", "msg", "sev")

    def __init__(self, item, file, line, key, msg, sev="error"):
        self.item = item
        self.file = file
        self.line = line
        self.key = key
        self.msg = msg
        self.sev = sev

    def render(self):
        where = "%s:%s" % (self.file, self.line) if self.line else self.file
        return "[%s] %s  %s" % (self.item, where, self.msg)


class LedgerError(Exception):
    """render 를 중단해야 하는 오류 — 파일을 쓰지 않는다 (수기 칸 손실 방지)."""

    def __init__(self, problems):
        super().__init__("; ".join(p.msg for p in problems))
        self.problems = problems


class Adr:
    """ADR 파일 1개 — H1 과 머리 표 행."""

    def __init__(self, num, rel, text):
        self.num = num
        self.rel = rel
        self.stem = os.path.splitext(os.path.basename(rel))[0]
        lines = text.split("\n")
        self.h1 = lines[0] if lines else ""
        m = H1_RE.match(self.h1)
        self.h1_num = int(m.group(1)) if m else None
        self.title = m.group(2) if m else ""
        self.rows = {}
        for ln in lines[1:]:
            if ln.startswith("## "):
                break  # 머리 표는 첫 절 앞에만 있다 — 본문 표를 읽지 않는다
            hm = HEAD_ROW_RE.match(ln)
            if hm and hm.group(1) not in self.rows:
                self.rows[hm.group(1)] = hm.group(2).strip()

    @property
    def link_path(self):
        """`Decisions.md`(Wiki 트리 루트) 기준 상대 링크 경로."""
        return "%s/%s.md" % (DECISIONS_DIR, self.stem)

    def status_refs(self):
        return sorted(set(int(x) for x in ADR_REF_RE.findall(self.rows.get("상태", ""))) - {self.num})

    def replaces_refs(self):
        return set(int(x) for x in ADR_REF_RE.findall(self.rows.get("대체", ""))) - {self.num}


class Ledger:
    """`Decisions.md` 파싱 결과."""

    def __init__(self):
        self.lines = []
        self.vocab = []            # [(name, scope, lineno)]
        self.rows = []             # [(lineno, num, cells)] — lineno 는 1-based
        self.ledger_body = None    # (start_idx, end_idx) — 데이터 행의 0-based 반열린 구간
        self.markers = {}          # name -> (begin_idx, end_idx)
        self.retired = {}          # num -> lineno — 결번 절의 번호(파일 없음 · 재사용 금지)


# ---------------------------------------------------------------------------
# 표 유틸
# ---------------------------------------------------------------------------

def split_row(line):
    """`| a | b |` → ['a', 'b']. 이스케이프된 `\\|` 는 칸 구분자가 아니다."""
    s = line.strip()
    if not (s.startswith("|") and s.endswith("|")) or len(s) < 2:
        return None
    inner = s[1:-1]
    if inner.endswith("\\"):  # 마지막 칸이 `\|` 로 끝나 닫는 파이프를 삼킨 형태
        return None
    return [c.strip() for c in re.split(r"(?<!\\)\|", inner)]


def join_row(cells):
    return "| " + " | ".join(cells) + " |"


def is_separator(cells):
    return cells is not None and all(re.match(r"^:?-{3,}:?$", c) for c in cells)


def escape_cell(text):
    return re.sub(r"(?<!\\)\|", r"\\|", text)


def section_index(lines, heading):
    for i, ln in enumerate(lines):
        if ln.rstrip() == heading:
            return i
    return None


def first_table_after(lines, start):
    """start 다음 줄부터 다음 `## ` 전까지에서 첫 표의 (헤더 idx, 데이터 시작 idx, 데이터 끝 idx)."""
    i = start + 1
    while i < len(lines) and not lines[i].startswith("## "):
        if lines[i].startswith("|"):
            hdr = i
            j = hdr + 2
            while j < len(lines) and lines[j].startswith("|"):
                j += 1
            return hdr, hdr + 2, j
        i += 1
    return None


def topics_of(cell):
    """주제 칸 → 값 목록. 빈 칸은 빈 목록."""
    if not cell.strip():
        return []
    return [t.strip() for t in cell.split(TOPIC_SEP.strip())]


# ---------------------------------------------------------------------------
# 파싱
# ---------------------------------------------------------------------------

def parse_ledger(text, rel=DECISIONS_REL):
    """Decisions.md → (Ledger, 구조 problems). 구조 problem 이 있으면 Ledger 는 부분 결과다."""
    lg = Ledger()
    lg.lines = text.split("\n")
    lines = lg.lines
    probs = []

    def struct(key, msg, line=None):
        probs.append(Problem("구조", rel, line, key, msg))

    # 주제 어휘 표
    vi = section_index(lines, VOCAB_HEADING)
    if vi is None:
        struct("no-vocab-section", "주제 어휘 절(`%s`)이 없다" % VOCAB_HEADING)
    else:
        t = first_table_after(lines, vi)
        if t is None or split_row(lines[t[0]]) != VOCAB_HEADER:
            struct("vocab-header", "주제 어휘 표 헤더가 `| 주제 | 범위 |` 가 아니다", vi + 1)
        else:
            for k in range(t[1], t[2]):
                cells = split_row(lines[k])
                if cells is None or len(cells) != 2:
                    struct("vocab-cells:%d" % (k + 1), "주제 어휘 표 행의 칸 수가 2 가 아니다", k + 1)
                    continue
                lg.vocab.append((cells[0], cells[1], k + 1))

    # 원장 표
    li = section_index(lines, LEDGER_HEADING)
    if li is None:
        struct("no-ledger-section", "원장 절(`%s`)이 없다" % LEDGER_HEADING)
    else:
        t = first_table_after(lines, li)
        hdr = split_row(lines[t[0]]) if t else None
        if hdr != LEDGER_HEADER:
            struct("ledger-header",
                   "원장 표 헤더가 `%s` 가 아니다 (현재: %s)"
                   % (join_row(LEDGER_HEADER), join_row(hdr) if hdr else "표 없음"),
                   (t[0] + 1) if t else li + 1)
        elif t[0] + 1 >= len(lines) or not is_separator(split_row(lines[t[0] + 1])):
            struct("ledger-separator", "원장 표 구분 행이 없다", t[0] + 2)
        else:
            lg.ledger_body = (t[1], t[2])
            for k in range(t[1], t[2]):
                cells = split_row(lines[k])
                if cells is None or len(cells) != len(LEDGER_HEADER):
                    struct("ledger-cells:%d" % (k + 1),
                           "원장 표 행의 칸 수가 %d 이 아니다" % len(LEDGER_HEADER), k + 1)
                    continue
                m = ROW_NUM_RE.match(cells[0])
                if not m:
                    struct("ledger-num:%d" % (k + 1), "원장 표 행의 번호 칸을 읽지 못했다: %s" % cells[0], k + 1)
                    continue
                lg.rows.append((k + 1, int(m.group(1) or m.group(2)), cells))
            seen = {}
            for (ln, num, _c) in lg.rows:
                if num in seen:
                    struct("ledger-dup:ADR-%04d" % num, "원장 표에 ADR-%04d 행이 두 번 있다" % num, ln)
                seen[num] = ln

    # 결번 표 (선택 — 절이 없으면 결번 없음)
    ri = section_index(lines, RETIRED_HEADING)
    if ri is not None:
        t = first_table_after(lines, ri)
        if t is None or split_row(lines[t[0]]) != RETIRED_HEADER:
            struct("retired-header", "결번 표 헤더가 `%s` 가 아니다" % join_row(RETIRED_HEADER), ri + 1)
        else:
            for k in range(t[1], t[2]):
                cells = split_row(lines[k])
                m = ROW_NUM_RE.match(cells[0]) if cells and len(cells) == len(RETIRED_HEADER) else None
                if not m:
                    struct("retired-cells:%d" % (k + 1), "결번 표 행을 읽지 못했다", k + 1)
                    continue
                lg.retired[int(m.group(1) or m.group(2))] = k + 1

    # 생성 마커
    for name, (b, e) in MARKERS.items():
        bi = [i for i, ln in enumerate(lines) if ln.strip() == b]
        ei = [i for i, ln in enumerate(lines) if ln.strip() == e]
        if len(bi) != 1 or len(ei) != 1 or bi[0] > ei[0]:
            struct("marker:%s" % name, "생성 마커 `%s` … `%s` 가 정확히 한 쌍이 아니다" % (b, e))
        else:
            lg.markers[name] = (bi[0], ei[0])

    return lg, probs


def load_specs(wiki_root):
    """`Specs/*/*.md` (템플릿 제외) → [(rel, 이름, 관련 ADR 절 번호 또는 None)] 경로순."""
    out = []
    base = os.path.join(wiki_root, SPECS_DIR)
    if not os.path.isdir(base):
        return out
    for dom in sorted(os.listdir(base)):
        d = os.path.join(base, dom)
        if not os.path.isdir(d):
            continue
        for fn in sorted(os.listdir(d)):
            if not fn.endswith(".md") or fn == SPEC_TEMPLATE:
                continue
            rel = "%s/%s/%s" % (SPECS_DIR, dom, fn)
            with open(os.path.join(d, fn), encoding="utf-8") as f:
                lines = f.read().split("\n")
            name = lines[0][2:].strip() if lines and lines[0].startswith("# ") else fn
            if name.startswith("Docunote "):
                name = name[len("Docunote "):]
            sec = None
            for ln in lines:
                m = SPEC_ADR_SECTION_RE.match(ln)
                if m:
                    sec = m.group(1)
                    break
            out.append((rel, name, sec))
    return out


def _git_tracked_adrs(wiki_root):
    """git 추적 ADR 파일명 집합. git 이 아닌 루트면 None."""
    try:
        r = subprocess.run(["git", "-C", wiki_root, "ls-files", "-z", "--", DECISIONS_DIR],
                           capture_output=True)
    except (OSError, ValueError):
        return None
    if r.returncode != 0:
        return None
    names = set()
    for p in r.stdout.decode("utf-8", errors="replace").split("\0"):
        if p.startswith(DECISIONS_DIR + "/") and "/" not in p[len(DECISIONS_DIR) + 1:]:
            names.add(p[len(DECISIONS_DIR) + 1:])
    return names


def next_number(wiki_root):
    """다음 ADR 번호 = 작업 트리와 로컬 모든 브랜치(`refs/heads/*`)의 ADR 최대 번호 + 1.

    병행 이슈의 ADR 은 merge 전까지 각자의 topic 브랜치에만 있다 — 작업 트리만 보면 같은 번호를
    잡는다. 작업 트리와 브랜치마다 현 배치(`Decisions/`)와 평탄화 전 배치(`Docs/Decisions/`)를 함께
    본다. git 이 아니거나 git 이 실패하면 작업 트리만으로 계산하고 경고를 붙인다.
    반환: (번호, 근거 문자열, 경고 목록)
    """
    best, basis, warnings = 0, "없음", []
    ledger_path = os.path.join(wiki_root, DECISIONS_REL)
    if os.path.isfile(ledger_path):
        with open(ledger_path, encoding="utf-8") as f:
            lg_retired = parse_ledger(f.read())[0].retired
        for n in lg_retired:
            if n > best:
                best, basis = n, "결번 — ADR-%04d (%s)" % (n, DECISIONS_REL)
    for rel_dir in (DECISIONS_DIR, LEGACY_DECISIONS_DIR):
        d = os.path.join(wiki_root, rel_dir)
        for fn in (os.listdir(d) if os.path.isdir(d) else []):
            m = ADR_FILE_RE.match(fn)
            if m and int(m.group(1)) > best:
                best, basis = int(m.group(1)), "작업 트리 — %s/%s" % (rel_dir, fn)
    try:
        r = subprocess.run(["git", "-C", wiki_root, "for-each-ref", "--format=%(refname)", "refs/heads"],
                           capture_output=True)
        refs = r.stdout.decode("utf-8", errors="replace").split() if r.returncode == 0 else None
    except (OSError, ValueError):
        refs = None
    if refs is None:
        warnings.append("경고: git 저장소가 아니거나 git 을 실행할 수 없다 — 작업 트리만 보고 정했다")
        return best + 1, basis, warnings
    for ref in refs:
        r = subprocess.run(["git", "-C", wiki_root, "ls-tree", "-z", "--name-only", ref, "--",
                            DECISIONS_DIR + "/", LEGACY_DECISIONS_DIR + "/"],
                           capture_output=True)
        if r.returncode != 0:
            warnings.append("경고: %s 를 읽지 못했다 — 이 브랜치는 빼고 정했다" % ref)
            continue
        for p in r.stdout.decode("utf-8", errors="replace").split("\0"):
            m = ADR_FILE_RE.match(os.path.basename(p))
            if m and int(m.group(1)) > best:
                best, basis = int(m.group(1)), "%s — %s" % (ref, p)
    return best + 1, basis, warnings


def load_adrs(wiki_root, row_nums=frozenset(), notices=None):
    """입력 ADR 집합 → {번호: Adr}. 추적 ∪ 원장 행이 있는 미추적. 행 없는 미추적은 notices 로 알린다."""
    d = os.path.join(wiki_root, DECISIONS_DIR)
    on_disk = sorted(fn for fn in os.listdir(d) if ADR_FILE_RE.match(fn)) if os.path.isdir(d) else []
    tracked = _git_tracked_adrs(wiki_root)
    adrs = {}
    for fn in on_disk:
        num = int(ADR_FILE_RE.match(fn).group(1))
        if tracked is not None and fn not in tracked and num not in row_nums:
            if notices is not None:
                notices.append("원장 행 없는 미추적 ADR 은 입력에서 뺐다: %s/%s" % (DECISIONS_DIR, fn))
            continue
        with open(os.path.join(d, fn), encoding="utf-8") as f:
            adrs[num] = Adr(num, "%s/%s" % (DECISIONS_DIR, fn), f.read())
    return adrs


# ---------------------------------------------------------------------------
# 생성 칸
# ---------------------------------------------------------------------------

def adr_link(num, adrs):
    a = adrs.get(num)
    return "[ADR-%04d](%s)" % (num, a.link_path) if a else "ADR-%04d" % num


def gen_title(adr):
    return escape_cell(adr.title.split(TITLE_SEP, 1)[0].strip())


def gen_status(adr, adrs):
    raw = adr.rows.get("상태", "")
    refs = " · ".join(adr_link(n, adrs) for n in adr.status_refs())
    if raw.startswith("Superseded by"):
        return "Superseded → " + refs
    if raw.startswith("Accepted ("):
        return "Accepted · 부분 대체 → " + refs
    if raw.startswith("Accepted"):
        return "Accepted"
    if raw.startswith("Deprecated"):
        return "Deprecated"
    return escape_cell(raw.split(" ", 1)[0]) if raw else ""


def gen_date(adr):
    raw = adr.rows.get("결정일", "")
    m = DATE_RE.match(raw)
    return m.group(1) if m else escape_cell(raw)


def gen_cells(adr, adrs):
    return [adr_link(adr.num, adrs), gen_title(adr), gen_status(adr, adrs), gen_date(adr)]


# ---------------------------------------------------------------------------
# render
# ---------------------------------------------------------------------------

def render(text, adrs, specs, notices=None):
    """현재 Decisions.md 전문 → 생성 영역을 갈아 끼운 전문. 구조 오류 · 유령 행이면 LedgerError."""
    lg, probs = parse_ledger(text)
    if not adrs:
        probs.append(Problem("구조", DECISIONS_REL, None, "no-input",
                             "입력 ADR 이 0건이다 (Decisions/ADR-NNNN-*.md)"))
    if probs:
        raise LedgerError(probs)
    phantom = [(ln, num) for (ln, num, _c) in lg.rows if num not in adrs]
    if phantom:
        raise LedgerError([Problem("①", DECISIONS_REL, ln, "row-phantom:ADR-%04d" % num,
                                   "원장 행 ADR-%04d 의 파일이 없다 (행 삭제 여부는 사람이 판단)" % num)
                           for (ln, num) in phantom])

    manual = {num: (cells[4], cells[5]) for (_ln, num, cells) in lg.rows}
    for num in sorted(set(adrs) - set(manual)):
        manual[num] = ("", "")
        if notices is not None:
            notices.append("ADR-%04d 행을 추가했다 — 주제 · 등재 사유 기입 필요" % num)

    rows = {}
    for num in sorted(manual):
        topic, reason = manual[num]
        rows[num] = gen_cells(adrs[num], adrs) + [topic, reason]

    # 주제별 절
    blocks = []
    for (name, _scope, _ln) in lg.vocab:
        prim, sec = [], []
        for num in sorted(rows):
            ts = topics_of(rows[num][4])
            if name in ts:
                (prim if ts[0] == name else sec).append(num)
        if not prim and not sec:
            continue
        b = ["### %s" % name, "",
             "%d건 (주 %d · 보조 %d)" % (len(prim) + len(sec), len(prim), len(sec)), "",
             TOPIC_TABLE_HEADER, "|---|---|---|---|---|"]
        for num in prim:
            b.append(join_row(rows[num][:4] + ["주"]))
        for num in sec:
            b.append(join_row(rows[num][:4] + ["보조"]))
        blocks.append("\n".join(b))
    topics_body = "\n\n".join(blocks)

    # 모듈별 경로
    mod = [MODULE_TABLE_HEADER, "|---|---|"]
    for (rel, name, sec) in specs:
        link = "[%s](%s)" % (escape_cell(name), rel)
        mod.append(join_row([link, "§%s 관련 ADR" % sec if sec else "—"]))
    modules_body = "\n".join(mod)

    # 조립 — 뒤쪽 영역부터 갈아 끼워 앞쪽 인덱스를 보존한다
    lines = list(lg.lines)
    edits = [(lg.ledger_body[0], lg.ledger_body[1], [join_row(rows[n]) for n in sorted(rows)])]
    for name, body in (("TOPICS", topics_body), ("MODULES", modules_body)):
        b, e = lg.markers[name]
        edits.append((b + 1, e, body.split("\n") if body else []))
    for (s, e, new) in sorted(edits, key=lambda x: -x[0]):
        lines[s:e] = new
    return "\n".join(lines)


def read_inputs(wiki_root, notices=None):
    """(Decisions.md 전문, adrs, specs). 원장 행 번호를 먼저 읽어 미추적 입력 판정에 쓴다."""
    path = os.path.join(wiki_root, DECISIONS_REL)
    with open(path, encoding="utf-8") as f:
        text = f.read()
    lg, _p = parse_ledger(text)
    row_nums = frozenset(num for (_ln, num, _c) in lg.rows)
    return text, load_adrs(wiki_root, row_nums, notices), load_specs(wiki_root)


# ---------------------------------------------------------------------------
# check — 문서 게이트 G9 의 검사 본체
# ---------------------------------------------------------------------------

def check(wiki_root):
    """원장 정합 검사 → [Problem]. (구조) 가 있으면 ① · ③ · ④ 는 평가하지 않는다."""
    path = os.path.join(wiki_root, DECISIONS_REL)
    if not os.path.isfile(path):
        return [Problem("구조", DECISIONS_REL, None, "missing", "`%s` 가 없다" % DECISIONS_REL)]
    text, adrs, specs = read_inputs(wiki_root)
    lg, probs = parse_ledger(text)
    if not adrs:
        probs.append(Problem("구조", DECISIONS_REL, None, "no-input",
                             "입력 ADR 이 0건이다 (Decisions/ADR-NNNN-*.md)"))
    structural = bool(probs)

    # ② 머리 표 — 원장 파싱과 무관
    for num in sorted(adrs):
        a = adrs[num]
        if a.h1_num is None:
            probs.append(Problem("②", a.rel, 1, "h1-format", "H1 이 `# ADR-NNNN: 제목` 형식이 아니다"))
        elif a.h1_num != num:
            probs.append(Problem("②", a.rel, 1, "h1-number",
                                 "H1 번호 ADR-%04d 가 파일명 번호와 다르다" % a.h1_num))
        for r in HEAD_ROWS:
            if r not in a.rows:
                probs.append(Problem("②", a.rel, None, "head-row:" + r, "머리 표에 `%s` 행이 없다" % r))
        st = a.rows.get("상태", "")
        if st and not st.startswith(("Accepted", "Superseded by", "Deprecated")):
            probs.append(Problem("②", a.rel, None, "status-prefix",
                                 "상태 행 접두가 Accepted / Superseded by / Deprecated 가 아니다"))
        elif st.startswith("Superseded by") and len(a.status_refs()) != 1:
            probs.append(Problem("②", a.rel, None, "superseded-refs",
                                 "`Superseded by` 상태 행의 대체 ADR 참조가 정확히 1개가 아니다"))
        elif st.startswith("Accepted (") and not a.status_refs():
            probs.append(Problem("②", a.rel, None, "partial-refs",
                                 "`Accepted (…)` 상태 행에 대체한 ADR 참조가 없다"))
        dt = a.rows.get("결정일")
        if dt is not None and not DATE_RE.match(dt):
            probs.append(Problem("②", a.rel, None, "date", "결정일 행이 YYYY-MM-DD 로 시작하지 않는다"))

    # ⑤ 관계 대칭 (구 ADR 상태 행 → 신 ADR 대체 행, 단방향). 결번 번호는 실재했던 대상이라 지목해도 된다
    for num in sorted(adrs):
        a = adrs[num]
        for y in a.status_refs():
            if y in lg.retired:
                continue
            if y not in adrs:
                probs.append(Problem("⑤", a.rel, None, "rel-target:%04d->%04d" % (num, y),
                                     "상태 행이 지목한 ADR-%04d 가 없다" % y))
            elif num not in adrs[y].replaces_refs():
                probs.append(Problem("⑤", a.rel, None, "rel:%04d->%04d" % (num, y),
                                     "상태 행이 ADR-%04d 를 대체자로 지목하는데, ADR-%04d 의 대체 행이 "
                                     "ADR-%04d 를 참조하지 않는다" % (y, y, num)))

    if structural:
        return probs

    # ① 행 대응
    row_nums = {num for (_ln, num, _c) in lg.rows}
    phantom = False
    for num in sorted(set(adrs) - row_nums):
        probs.append(Problem("①", DECISIONS_REL, None, "row-missing:ADR-%04d" % num,
                             "ADR-%04d 의 원장 행이 없다 — 행을 쓰거나 `%s` 로 빈 행을 받아 "
                             "주제 · 등재 사유를 기입한다" % (num, FIX_HINT)))
    for num in sorted(lg.retired):
        if num in adrs:
            probs.append(Problem("①", DECISIONS_REL, lg.retired[num], "retired-has-file:ADR-%04d" % num,
                                 "결번 ADR-%04d 의 파일이 Decisions/ 에 있다" % num))
        if num in row_nums:
            probs.append(Problem("①", DECISIONS_REL, lg.retired[num], "retired-in-ledger:ADR-%04d" % num,
                                 "결번 ADR-%04d 가 원장 표에도 있다" % num))
    for (ln, num, _c) in lg.rows:
        if num not in adrs:
            phantom = True
            probs.append(Problem("①", DECISIONS_REL, ln, "row-phantom:ADR-%04d" % num,
                                 "원장 행 ADR-%04d 의 파일이 없다" % num))

    # ③ 주제
    names = [n for (n, _s, _l) in lg.vocab]
    for (n, _s, ln) in lg.vocab:
        if names.count(n) > 1:
            probs.append(Problem("③", DECISIONS_REL, ln, "vocab-dup:" + n, "주제 어휘 `%s` 가 중복이다" % n))
        if "," in n:
            probs.append(Problem("③", DECISIONS_REL, ln, "vocab-comma:" + n,
                                 "주제 어휘 이름 `%s` 에 구분자 `,` 가 있다" % n))
    used = set()
    for (ln, num, cells) in lg.rows:
        ts = topics_of(cells[4])
        used.update(ts)
        if not ts:
            probs.append(Problem("③", DECISIONS_REL, ln, "topic-empty:ADR-%04d" % num,
                                 "ADR-%04d 의 주제 칸이 비었다 — 주제 어휘에서 1~3개를 기입한다" % num))
            continue
        if len(ts) > MAX_TOPICS:
            probs.append(Problem("③", DECISIONS_REL, ln, "topic-count:ADR-%04d" % num,
                                 "ADR-%04d 의 주제가 %d개다 (1~%d)" % (num, len(ts), MAX_TOPICS)))
        for t in sorted(set(ts)):
            if ts.count(t) > 1:
                probs.append(Problem("③", DECISIONS_REL, ln, "topic-dup:ADR-%04d:%s" % (num, t),
                                     "ADR-%04d 의 주제 `%s` 가 중복이다" % (num, t)))
            if t not in names:
                probs.append(Problem("③", DECISIONS_REL, ln, "topic:ADR-%04d:%s" % (num, t),
                                     "ADR-%04d 의 주제 `%s` 가 어휘 표에 없다" % (num, t)))
    for (n, _s, ln) in lg.vocab:
        if n not in used:
            probs.append(Problem("③", DECISIONS_REL, ln, "vocab-unused:" + n,
                                 "주제 어휘 `%s` 에 속한 ADR 이 없다" % n, sev="warning"))

    # ④ 최신성
    if not phantom:
        if render(text, adrs, specs) != text:
            probs.append(Problem("④", DECISIONS_REL, None, "stale",
                                 "생성 영역(원장 표 생성 칸 · 주제별 절 · 모듈별 경로)이 최신이 아니다 — `%s`"
                                 % FIX_HINT))
    return probs


# ---------------------------------------------------------------------------
# CLI 동작
# ---------------------------------------------------------------------------

def write_ledger(wiki_root, out=sys.stdout, err=sys.stderr):
    notices = []
    text, adrs, specs = read_inputs(wiki_root, notices)
    try:
        new = render(text, adrs, specs, notices)
    except LedgerError as e:
        for p in e.problems:
            print("오류 " + p.render(), file=err)
        print("쓰지 않았다: %s" % DECISIONS_REL, file=err)
        return 2
    for n in notices:
        print(n, file=err)
    if new == text:
        print("변경 없음: %s (ADR %d건)" % (DECISIONS_REL, len(adrs)), file=out)
        return 0
    with open(os.path.join(wiki_root, DECISIONS_REL), "w", encoding="utf-8") as f:
        f.write(new)
    print("갱신: %s (ADR %d건)" % (DECISIONS_REL, len(adrs)), file=out)
    return 0


def check_ledger(wiki_root, out=sys.stdout, err=sys.stderr, diff_limit=40):
    notices = []
    text, adrs, specs = read_inputs(wiki_root, notices)
    for n in notices:
        print(n, file=err)
    try:
        new = render(text, adrs, specs)
    except LedgerError as e:
        for p in e.problems:
            print("오류 " + p.render(), file=err)
        return 2
    if new == text:
        print("최신: %s (ADR %d건)" % (DECISIONS_REL, len(adrs)), file=out)
        return 0
    diff = list(difflib.unified_diff(text.split("\n"), new.split("\n"),
                                     "현재", "생성 결과", lineterm="", n=0))
    print("최신 아님: %s — `%s` 로 갱신한다" % (DECISIONS_REL, FIX_HINT), file=out)
    for ln in diff[:diff_limit]:
        print("  " + ln, file=out)
    if len(diff) > diff_limit:
        print("  ... diff %d 줄 중 %d 줄만 표시" % (len(diff), diff_limit), file=out)
    return 1


# ---------------------------------------------------------------------------
# self-test — 생성 규칙의 리터럴 오라클 검증
# ---------------------------------------------------------------------------

ST_ADRS = {
    "ADR-0001-첫결정.md": """# ADR-0001: 첫 결정 — 부제는 인덱스에 싣지 않는다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 2항 — [ADR-0003](옛-링크-문면.md) 로 부분 대체) |
| 결정일 | 2026-01-02 (확인 가능한 최초 기록일) |
| 이슈 | — |
| 관련 모듈 | 전 모듈 |
| 대체 | — |

## Context

| 상태 | 본문 표는 머리 표가 아니다 |
""",
    "ADR-0002-둘째.md": """# ADR-0002: A|B 비교

| 항목 | 내용 |
|---|---|
| 상태 | Superseded by [ADR-0003](ADR-0003-셋째.md) |
| 결정일 | 2026-01-03 |
| 이슈 | DOCUNOTE-1 |
| 관련 모듈 | Layout |
| 대체 | — |
""",
    "ADR-0003-셋째.md": """# ADR-0003: 셋째 결정

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-01-04 |
| 이슈 | DOCUNOTE-2 |
| 관련 모듈 | Layout |
| 대체 | Supersedes [ADR-0002](ADR-0002-둘째.md) · [ADR-0001](ADR-0001-첫결정.md) 2항 부분 대체 |
""",
    "ADR-0004-넷째.md": """# ADR-0004: 넷째 — 원장 행이 아직 없다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (1항 — ADR-0009 로 부분 대체) |
| 결정일 | 2026-01-05 |
| 이슈 | DOCUNOTE-3 |
| 관련 모듈 | Layout |
| 대체 | — |
""",
}

ST_SPECS = {
    "Specs/alpha/alpha-spec.md": "# Docunote Alpha Spec\n\n## 3. 관련 ADR [위임]\n\n표.\n",
    "Specs/beta/beta-spec.md": "# Beta Spec\n\n## 1. 계약\n",
    "Specs/spec-template.md": "# 템플릿\n\n## 9. 관련 ADR [위임]\n",
}

ST_LEDGER = """# Decisions

서문.

## 주제

| 주제 | 범위 |
|---|---|
| 아키텍처 · 기반 기술 | 구조와 채택 |
| 커서 | 커서 |
| 빈 주제 | 아무도 없다 |

## 모듈별 경로

<!-- ADR-LEDGER MODULES BEGIN -->
낡은 내용
<!-- ADR-LEDGER MODULES END -->

## 주제별 결정

<!-- ADR-LEDGER TOPICS BEGIN -->
<!-- ADR-LEDGER TOPICS END -->

## 원장

| 번호 | 제목 | 상태 | 결정일 | 주제 | 등재 사유 |
|---|---|---|---|---|---|
| [ADR-0003](Decisions/ADR-0003-셋째.md) | 낡은 제목 | 낡은 상태 | 2000-01-01 | 커서, 아키텍처 · 기반 기술 | 사유 `a \\| b` 와 [링크](Overview.md) |
| [ADR-0001](엉뚱한-링크.md) | x | x | x | 아키텍처 · 기반 기술 | 소급 — 사유 1 |
| ADR-0002 |  |  |  | 아키텍처 · 기반 기술, 미등록 | 사유 2 |

## 번호 부여에 관한 기록

끝.
"""

ST_EXPECTED = """# Decisions

서문.

## 주제

| 주제 | 범위 |
|---|---|
| 아키텍처 · 기반 기술 | 구조와 채택 |
| 커서 | 커서 |
| 빈 주제 | 아무도 없다 |

## 모듈별 경로

<!-- ADR-LEDGER MODULES BEGIN -->
| 모듈 Spec | 관련 ADR 절 |
|---|---|
| [Alpha Spec](Specs/alpha/alpha-spec.md) | §3 관련 ADR |
| [Beta Spec](Specs/beta/beta-spec.md) | — |
<!-- ADR-LEDGER MODULES END -->

## 주제별 결정

<!-- ADR-LEDGER TOPICS BEGIN -->
### 아키텍처 · 기반 기술

3건 (주 2 · 보조 1)

| 번호 | 제목 | 상태 | 결정일 | 소속 |
|---|---|---|---|---|
| [ADR-0001](Decisions/ADR-0001-첫결정.md) | 첫 결정 | Accepted · 부분 대체 → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-02 | 주 |
| [ADR-0002](Decisions/ADR-0002-둘째.md) | A\\|B 비교 | Superseded → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-03 | 주 |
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
| [ADR-0001](Decisions/ADR-0001-첫결정.md) | 첫 결정 | Accepted · 부분 대체 → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-02 | 아키텍처 · 기반 기술 | 소급 — 사유 1 |
| [ADR-0002](Decisions/ADR-0002-둘째.md) | A\\|B 비교 | Superseded → [ADR-0003](Decisions/ADR-0003-셋째.md) | 2026-01-03 | 아키텍처 · 기반 기술, 미등록 | 사유 2 |
| [ADR-0003](Decisions/ADR-0003-셋째.md) | 셋째 결정 | Accepted | 2026-01-04 | 커서, 아키텍처 · 기반 기술 | 사유 `a \\| b` 와 [링크](Overview.md) |
| [ADR-0004](Decisions/ADR-0004-넷째.md) | 넷째 | Accepted · 부분 대체 → ADR-0009 | 2026-01-05 |  |  |

## 번호 부여에 관한 기록

끝.
"""


def _materialize(root, ledger_text, adrs=ST_ADRS, specs=ST_SPECS):
    for fn, body in adrs.items():
        p = os.path.join(root, DECISIONS_DIR, fn)
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "w", encoding="utf-8") as f:
            f.write(body)
    for rel, body in specs.items():
        p = os.path.join(root, rel)
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "w", encoding="utf-8") as f:
            f.write(body)
    p = os.path.join(root, DECISIONS_REL)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    with open(p, "w", encoding="utf-8") as f:
        f.write(ledger_text)


def _read(root, rel=DECISIONS_REL):
    with open(os.path.join(root, rel), encoding="utf-8") as f:
        return f.read()


def _cells(text, num):
    for ln in text.split("\n"):
        c = split_row(ln)
        if c and len(c) == 6 and ROW_NUM_RE.match(c[0]) and int(ROW_NUM_RE.match(c[0]).group(1)
                                                                or ROW_NUM_RE.match(c[0]).group(2)) == num:
            return c
    return None


class _Sink:
    def __init__(self):
        self.text = ""

    def write(self, s):
        self.text += s


def _git_fixture_commit(repo, branch, files):
    """self-test 픽스처: `repo` 에 `branch` 를 만들거나 checkout 하고 `files` 를 써서 커밋한다."""
    if not os.path.isdir(os.path.join(repo, ".git")):
        subprocess.run(["git", "init", "-q", "-b", branch, repo], capture_output=True)
    else:
        subprocess.run(["git", "-C", repo, "checkout", "-q", "-b", branch], capture_output=True)
    for rel, body in files.items():
        p = os.path.join(repo, rel)
        os.makedirs(os.path.dirname(p), exist_ok=True)
        with open(p, "w", encoding="utf-8") as f:
            f.write(body)
        subprocess.run(["git", "-C", repo, "add", "--", rel], capture_output=True)
    subprocess.run(["git", "-C", repo, "-c", "user.name=fixture", "-c", "user.email=fixture@example.com",
                    "-c", "commit.gpgsign=false", "commit", "-q", "-m", branch], capture_output=True)


def _main_run(argv):
    """self-test: main(argv) 를 실행해 (exit code, 표준 출력) 을 돌려준다. argparse 오류도 exit code 로."""
    import contextlib
    import io
    buf = io.StringIO()
    try:
        with contextlib.redirect_stdout(buf), contextlib.redirect_stderr(io.StringIO()):
            rc = main(argv)
    except SystemExit as e:
        rc = e.code if isinstance(e.code, int) else 2
    return rc, buf.getvalue()


def self_test():
    results = []

    def case(name, ok, detail=""):
        results.append(ok)
        print("  %s %s%s" % ("OK  " if ok else "FAIL", name, (" — " + detail) if detail and not ok else ""))

    print("원장 생성기 self-test — 생성 규칙 리터럴 오라클")
    with tempfile.TemporaryDirectory() as tmp:
        root = os.path.join(tmp, "wiki")
        _materialize(root, ST_LEDGER)
        sink, esink = _Sink(), _Sink()
        rc = write_ledger(root, sink, esink)
        got = _read(root)

        # ⑨ · ⑩ 포함 전문 대조 — 생성 규칙 전체의 리터럴 오라클
        case("전문 일치 (주제별 절 · 모듈별 경로 · 원장 표)", rc == 0 and got == ST_EXPECTED,
             "\n" + "\n".join(difflib.unified_diff(ST_EXPECTED.split("\n"), got.split("\n"),
                                                    "기대", "결과", lineterm="", n=1)))
        # ① 수기 칸 보존 (바이트 동일)
        c3 = _cells(got, 3)
        case("수기 칸 보존 — 이스케이프 · 백틱 · 링크", c3 is not None and
             c3[5] == "사유 `a \\| b` 와 [링크](Overview.md)" and c3[4] == "커서, 아키텍처 · 기반 기술")
        case("수기 칸 보존 — 어휘 밖 값도 그대로", (_cells(got, 2) or [""] * 6)[4] == "아키텍처 · 기반 기술, 미등록")
        # ② 본제목
        case("본제목 — ' — ' 앞만", (_cells(got, 1) or [""] * 6)[1] == "첫 결정")
        case("본제목 — 부제 없으면 전체 · `|` 이스케이프", (_cells(got, 2) or [""] * 6)[1] == "A\\|B 비교")
        # ③ 상태 요약 · 링크 재생성 · 파일 없는 참조
        case("상태 — 부분 대체 · 링크는 stem 에서 재생성",
             (_cells(got, 1) or [""] * 6)[2] == "Accepted · 부분 대체 → [ADR-0003](Decisions/ADR-0003-셋째.md)")
        case("상태 — Superseded", (_cells(got, 2) or [""] * 6)[2].startswith("Superseded → [ADR-0003]"))
        case("상태 — 파일 없는 참조는 글자", (_cells(got, 4) or [""] * 6)[2] == "Accepted · 부분 대체 → ADR-0009")
        # ④ 결정일
        case("결정일 — 괄호 주석 제거", (_cells(got, 1) or [""] * 6)[3] == "2026-01-02")
        # ⑤ 행 추가 · 정렬
        lg_got, _p = parse_ledger(got)
        case("행 추가 · 번호순 정렬", "ADR-0004 행을 추가했다" in esink.text and
             [num for (_l, num, _c) in lg_got.rows] == [1, 2, 3, 4])
        # ⑧ 멱등
        sink2 = _Sink()
        rc2 = write_ledger(root, sink2, _Sink())
        case("멱등 — 두 번째 실행 변경 없음", rc2 == 0 and _read(root) == got and "변경 없음" in sink2.text)
        case("check — 최신이면 0", check_ledger(root, _Sink(), _Sink()) == 0)

        # ⑥ 구조 이상 중단 — 파일 바이트 무변경
        broken = [
            ("칸 5개 행",
             ST_LEDGER.replace("| ADR-0002 |  |  |  | 아키텍처 · 기반 기술, 미등록 | 사유 2 |",
                               "| ADR-0002 |  |  | 아키텍처 · 기반 기술 | 사유 2 |"),
             "칸 수가 6"),
            ("구형식 헤더(모듈 열)",
             ST_LEDGER.replace("| 번호 | 제목 | 상태 | 결정일 | 주제 | 등재 사유 |",
                               "| 번호 | 제목 | 상태 | 결정일 | 모듈 | 등재 사유 |"),
             "원장 표 헤더가"),
            ("마커 짝 불일치", ST_LEDGER.replace("<!-- ADR-LEDGER TOPICS END -->\n", ""), "TOPICS"),
            ("유령 행",
             ST_LEDGER.replace("| ADR-0002 |", "| ADR-0007 |  |  |  | 커서 | 유령 |\n| ADR-0002 |", 1),
             "ADR-0007 의 파일이 없다"),
        ]
        for idx, (label, body, key) in enumerate(broken):
            r2 = os.path.join(tmp, "broken-%d" % idx)
            _materialize(r2, body)
            before = _read(r2)
            es = _Sink()
            rc3 = write_ledger(r2, _Sink(), es)
            case("구조 이상 중단 — %s" % label, rc3 == 2 and _read(r2) == before and key in es.text,
                 "rc=%s, stderr=%s" % (rc3, es.text))
        r3 = os.path.join(tmp, "empty")
        _materialize(r3, ST_LEDGER, adrs={})
        before = _read(r3)
        case("구조 이상 중단 — 입력 ADR 0건", write_ledger(r3, _Sink(), _Sink()) == 2 and _read(r3) == before)

        # ⑦ 입력 집합 — git 추적 ∪ 행 있는 미추적, 한글 파일명 (-z 회귀 차단)
        #   0004 는 추적 · 원장 행 없음 — 추적 판정으로만 입력에 들어온다. `-z` 없이 읽으면
        #   한글 파일명이 8진 이스케이프로 나와 미추적으로 오판되고 입력에서 빠진다
        r4 = os.path.join(tmp, "git")
        adrs4 = {"ADR-0001-첫결정.md": ST_ADRS["ADR-0001-첫결정.md"],
                 "ADR-0002-둘째.md": ST_ADRS["ADR-0002-둘째.md"],
                 "ADR-0004-넷째.md": ST_ADRS["ADR-0004-넷째.md"],
                 "ADR-0005-행없는미추적.md": ST_ADRS["ADR-0003-셋째.md"].replace("0003", "0005")}
        _materialize(r4, ST_LEDGER, adrs=adrs4)
        try:
            ok_git = subprocess.run(["git", "init", "-q", r4], capture_output=True).returncode == 0
        except OSError:
            ok_git = False
        if not ok_git:
            print("  SKIP 입력 집합 — git 을 실행할 수 없다")
        else:
            for fn in ("ADR-0001-첫결정.md", "ADR-0004-넷째.md"):
                subprocess.run(["git", "-C", r4, "add", "--", DECISIONS_DIR + "/" + fn], capture_output=True)
            notes = []
            _t, adrs_in, _s = read_inputs(r4, notes)
            case("입력 집합 — 추적(0001 행 있음 · 0004 행 없음) · 행 있는 미추적(0002) 포함, "
                 "행 없는 미추적(0005) 제외 (0003 은 행만 있고 파일 없음)",
                 sorted(adrs_in) == [1, 2, 4] and any("ADR-0005" in n for n in notes)
                 and not any("ADR-0004" in n for n in notes),
                 "입력 %s" % sorted(adrs_in))
            case("입력 집합 — 한글 파일명 추적 인식 (행 없는 추적 0004)",
                 4 in adrs_in and adrs_in[4].stem == "ADR-0004-넷째")

        # ⑪ 다음 번호 (--next) — 로컬 모든 브랜치 ∪ 작업 트리의 최대 + 1.
        #   Wiki 트리는 코드 저장소의 docs/ 다. 작업 트리는 dev(현 배치 Decisions/, 최대 0010)이고 topic 에만
        #   평탄화 전 배치(Docs/Decisions/)의 0012 가 있다 — 작업 트리만 보거나 현 배치만 보면 0011 이 나와 판별된다
        repo = os.path.join(tmp, "next-repo")
        wroot = os.path.join(repo, "docs")
        if not ok_git:
            print("  SKIP 다음 번호 — git 을 실행할 수 없다")
        else:
            _git_fixture_commit(repo, "dev", {"docs/Decisions/ADR-0010-열.md": "# ADR-0010: 열\n"})
            _git_fixture_commit(repo, "topic", {"docs/Docs/Decisions/ADR-0012-열둘.md": "# ADR-0012: 열둘\n"})
            subprocess.run(["git", "-C", repo, "checkout", "-q", "dev"], capture_output=True)
            # 픽스처 전제: 0012 는 topic 커밋에만 있고 작업 트리에는 없다 — 커밋 · checkout 이 조용히
            #   실패해 0012 가 작업 트리(평탄화 전 배치)에 남으면 작업 트리만 보는 구현도 0013 을 내 판별력이 사라진다
            fixture_ok = (not os.path.exists(os.path.join(wroot, LEGACY_DECISIONS_DIR, "ADR-0012-열둘.md"))
                          and os.path.exists(os.path.join(wroot, DECISIONS_DIR, "ADR-0010-열.md")))
            rc_n, out_n = _main_run(["--wiki-root", wroot, "--next"])
            case("다음 번호 — 다른 브랜치의 평탄화 전 배치 0012 를 넘는다",
                 fixture_ok and rc_n == 0 and out_n.split("\n")[0] == "0013",
                 "픽스처 전제(작업 트리 0010 만)=%s, rc=%s, 출력=%r" % (fixture_ok, rc_n, out_n))
            # 반대 배치 — 작업 트리(dev)는 평탄화 전 배치(0007), 다른 브랜치는 현 배치(0009) → 0010.
            #   브랜치 스캔이 평탄화 전 배치만 보면 0008 이 나와 판별된다 (0007 은 dev 커밋에도 있어 작업 트리
            #   스캔의 판별은 아래 git 밖 평탄화 전 배치 견본이 맡는다)
            rev = os.path.join(tmp, "next-rev")
            _git_fixture_commit(rev, "dev", {"docs/Docs/Decisions/ADR-0007-일곱.md": "# ADR-0007: 일곱\n"})
            _git_fixture_commit(rev, "topic", {"docs/Decisions/ADR-0009-아홉.md": "# ADR-0009: 아홉\n"})
            subprocess.run(["git", "-C", rev, "checkout", "-q", "dev"], capture_output=True)
            rev_ok = (not os.path.exists(os.path.join(rev, "docs", DECISIONS_DIR, "ADR-0009-아홉.md"))
                      and os.path.exists(os.path.join(rev, "docs", LEGACY_DECISIONS_DIR, "ADR-0007-일곱.md")))
            rc_r, out_r = _main_run(["--wiki-root", os.path.join(rev, "docs"), "--next"])
            case("다음 번호 — 다른 브랜치의 현 배치 0009 를 넘는다 (작업 트리는 평탄화 전 배치 0007)",
                 rev_ok and rc_r == 0 and out_r.split("\n")[0] == "0010",
                 "픽스처 전제(작업 트리 평탄화 전 배치 0007 만)=%s, rc=%s, 출력=%r" % (rev_ok, rc_r, out_r))
            solo = os.path.join(tmp, "next-solo")
            _git_fixture_commit(solo, "dev", {"docs/Decisions/ADR-0007-일곱.md": "# ADR-0007: 일곱\n"})
            rc_s, out_s = _main_run(["--wiki-root", os.path.join(solo, "docs"), "--next"])
            case("다음 번호 — 브랜치 하나면 작업 트리 최대 + 1", rc_s == 0 and out_s.split("\n")[0] == "0008",
                 "rc=%s, 출력=%r" % (rc_s, out_s))
        plain = os.path.join(tmp, "next-plain")
        os.makedirs(os.path.join(plain, DECISIONS_DIR))
        with open(os.path.join(plain, DECISIONS_DIR, "ADR-0003-셋.md"), "w", encoding="utf-8") as f:
            f.write("# ADR-0003: 셋\n")
        rc_p, out_p = _main_run(["--wiki-root", plain, "--next"])
        case("다음 번호 — git 이 아니면 경고 + 작업 트리 최대 + 1",
             rc_p == 0 and out_p.split("\n")[0] == "0004" and "경고" in out_p,
             "rc=%s, 출력=%r" % (rc_p, out_p))
        # 작업 트리 스캔의 평탄화 전 배치 — 브랜치 스캔이 없는 git 밖 트리라 작업 트리 스캔만 판별한다
        plain_old = os.path.join(tmp, "next-plain-legacy")
        os.makedirs(os.path.join(plain_old, LEGACY_DECISIONS_DIR))
        with open(os.path.join(plain_old, LEGACY_DECISIONS_DIR, "ADR-0005-다섯.md"), "w", encoding="utf-8") as f:
            f.write("# ADR-0005: 다섯\n")
        rc_o, out_o = _main_run(["--wiki-root", plain_old, "--next"])
        case("다음 번호 — git 이 아니면 작업 트리의 평탄화 전 배치도 본다",
             rc_o == 0 and out_o.split("\n")[0] == "0006" and "경고" in out_o,
             "rc=%s, 출력=%r" % (rc_o, out_o))

    # ⑫ 결번 절 — 지목 허용 · 파일 공존 금지 · 다음 번호 산정
    with tempfile.TemporaryDirectory() as tmp:
        rroot = os.path.join(tmp, "retired")
        ret_adrs = {
            "ADR-0001-첫결정.md": "# ADR-0001: 첫 결정\n\n| 항목 | 내용 |\n|---|---|\n"
                                "| 상태 | Accepted (2항 — ADR-0007 로 부분 대체) |\n| 결정일 | 2026-01-02 |\n"
                                "| 이슈 | — |\n| 관련 모듈 | Layout |\n| 대체 | — |\n",
        }
        ret_ledger = ("# Decisions\n\n## 주제\n\n| 주제 | 범위 |\n|---|---|\n| 갑 | 갑 |\n\n"
                      "## 모듈별 경로\n\n<!-- ADR-LEDGER MODULES BEGIN -->\n<!-- ADR-LEDGER MODULES END -->\n\n"
                      "## 주제별 결정\n\n<!-- ADR-LEDGER TOPICS BEGIN -->\n<!-- ADR-LEDGER TOPICS END -->\n\n"
                      "## 원장\n\n| 번호 | 제목 | 상태 | 결정일 | 주제 | 등재 사유 |\n|---|---|---|---|---|---|\n"
                      "| ADR-0001 |  |  |  | 갑 | 사유 |\n\n"
                      "## 결번\n\n| 번호 | 제목 | 사유 |\n|---|---|---|\n| ADR-0007 | 일곱 | 이전 |\n")
        _materialize(rroot, ret_ledger, adrs=ret_adrs, specs={})
        keys = {p.key for p in check(rroot)}
        case("결번 — 상태 행이 결번 번호를 지목해도 rel-target 아님", "rel-target:0001->0007" not in keys,
             "검출 %s" % sorted(keys))
        rc_r, out_r = _main_run(["--wiki-root", rroot, "--next"])
        case("결번 — 다음 번호는 결번 최대 + 1", rc_r == 0 and out_r.split("\n")[0] == "0008",
             "rc=%s, 출력=%r" % (rc_r, out_r))
        with open(os.path.join(rroot, DECISIONS_DIR, "ADR-0007-일곱.md"), "w", encoding="utf-8") as f:
            f.write("# ADR-0007: 일곱\n")
        keys2 = {p.key for p in check(rroot)}
        case("결번 — 결번 번호의 파일이 있으면 error", "retired-has-file:ADR-0007" in keys2,
             "검출 %s" % sorted(keys2))

    ok = all(results)
    print("\nself-test: %s (%d/%d)" % ("PASS" if ok else "FAIL", sum(results), len(results)))
    return 0 if ok else 1


# ---------------------------------------------------------------------------
# main
# ---------------------------------------------------------------------------

def main(argv=None):
    here = os.path.dirname(os.path.abspath(__file__))
    ap = argparse.ArgumentParser(description="Docunote ADR 원장 인덱스 생성기")
    ap.add_argument("--wiki-root", default=os.path.join(os.path.dirname(here), "docs"),
                    help="Wiki 트리 루트 (코드 저장소의 docs/ — 기본값은 이 스크립트가 있는 tools/ 옆의 docs/)")
    g = ap.add_mutually_exclusive_group(required=True)
    g.add_argument("--write", action="store_true", help="Decisions.md 생성 영역을 갱신한다")
    g.add_argument("--check", action="store_true", help="생성 영역이 최신인지 확인한다 (다르면 exit 1)")
    g.add_argument("--next", action="store_true",
                   help="다음 ADR 번호를 출력한다 (작업 트리 ∪ 로컬 모든 브랜치의 최대 + 1)")
    g.add_argument("--self-test", action="store_true", help="픽스처로 생성 규칙을 검증한다")
    args = ap.parse_args(argv)
    if args.self_test:
        return self_test()
    if args.next:
        num, basis, warnings = next_number(args.wiki_root)
        print("%04d" % num)
        print("근거: 최대 번호 — %s" % basis)
        for w in warnings:
            print(w)
        return 0
    if args.write:
        return write_ledger(args.wiki_root)
    return check_ledger(args.wiki_root)


if __name__ == "__main__":
    sys.exit(main())
