#!/usr/bin/env python3
"""layer 1 diff-scope sweep for lingering planning-note references in added Kotlin lines.

This script does not own its own copy of the residue pattern family. It extracts the
``ID_RESIDUE_FAMILY`` raw-string constant straight out of the Kotlin JUnit source gate
(``app/src/test/java/com/starpiece/docunote/DecisionIdResidueSourceGateTest.kt``) and
compiles that extracted text with ``re``. There is exactly one place that owns the family
definition; this script only borrows it, so the two layers can never drift apart silently
(a compile failure or an extraction miss surfaces immediately as a non-zero exit code).

Two independent checks run over the *added* lines of a ``git diff`` between two commits,
restricted to ``app/src/*.kt``:

  axis 1 (residue)   -- the extracted family, applied after stripping literals whose inner
                        text has no whitespace and no Hangul syllable (a "token-like"
                        literal, e.g. a short fixture label). Prose literals are scanned.
  axis 2 (section)   -- a citation of the shape "<module> Spec §N(.M)*" is resolved against
                        the heading set of that module's spec file under
                        <wiki>/Docs/Specs/<module>/*.md; a missing heading is reported, and a
                        module slug outside the known set is reported as
                        "[module-unknown]". A chained follow-up reference -- "§M(.K)*" linked
                        to that citation by a bare "·", "," or "/" or by whitespace alone
                        (optionally carrying a "참고:" annotation, e.g. "Spec §9.4 ·
                        참고: §23.5" or "Spec §9.4 §23.5") with nothing else in between --
                        resolves against the same module. Resolution is line-local: the
                        module word and "Spec §N" must sit on the same added line -- a
                        citation folded across a KDoc line break (module word at one line's
                        tail, "Spec §N" at the next line's head) does not resolve, and its
                        "§N" is then reported as a bare, unqualified citation. A bare "§N"
                        that is not attached to any module citation this way is reported.
  axis 3 (grade)     -- a citation whose resolved heading carries the "[목표 설계]" grade is
                        expected to also carry a "참고" token on the same line.

Usage:
    python3 tools/decision_id_sweep.py --base <sha> [--head <sha>] [--repo <path>] \
        [--wiki <wiki tree path>] [--self-test] [--broad]

    --wiki defaults to <repo>/docs (the wiki tree lives inside the code repository).

Exit codes:
    0  no findings (or --self-test / --broad completed without a hard failure)
    1  findings present
    2  the family could not be extracted or compiled, or --self-test detected a
       parity/detection failure
"""
from __future__ import annotations

import argparse
import re
import subprocess
import sys
from pathlib import Path
from typing import Iterator, Pattern

FAMILY_CONST_NAME = "ID_RESIDUE_FAMILY"
FAMILY_SOURCE_RELPATH = "app/src/test/java/com/starpiece/docunote/DecisionIdResidueSourceGateTest.kt"

LITERAL_RE = re.compile(r'"(?:[^"\\]|\\.)*"')

MODULE_SPEC_RELPATHS = {
    "dnote": "dnote/dnote-format-spec.md",
    "domain-model": "domain-model/docunote-domain-model-spec.md",
    "editor": "editor/docunote-editor-spec.md",
    "export": "export/docunote-export-spec.md",
    "foundation": "foundation/docunote-foundation-spec.md",
    "gesture": "gesture/docunote-gesture-spec.md",
    "handwriting": "handwriting/docunote-handwriting-spec.md",
    "image": "image/docunote-image-spec.md",
    "layout-engine": "layout-engine/docunote-layout-engine-spec.md",
    "library": "library/docunote-library-spec.md",
    "preferences": "preferences/docunote-preferences-spec.md",
    "renderer": "renderer/docunote-renderer-spec.md",
    "shape": "shape/docunote-shape-spec.md",
    "storage": "storage/docunote-storage-spec.md",
    "ui-assembly": "ui-assembly/docunote-ui-assembly-spec.md",
}

HEADING_RE = re.compile(
    r'^#{2,5}\s+([0-9]+(?:\.[0-9]+)*)\.?\s+.*\[(계약|목표 설계|위임)\]\s*$',
    re.MULTILINE,
)
SECTION_CITATION_RE = re.compile(r'([A-Za-z][A-Za-z0-9_-]*)\s+[Ss]pec\s+§([0-9]+(?:\.[0-9]+)*)')
CHAIN_LINK_RE = re.compile(r'(?:\s*[·,/]\s*|\s+)(?:참고\s*[:：]\s*)?§([0-9]+(?:\.[0-9]+)*)')

BROAD_ID_RE = re.compile(r'[A-Z]{1,3}-?[0-9]{1,3}')
BROAD_WORD_RE = re.compile(r'(?i)(work ?log|planning|investigation|udq)')


class SweepError(RuntimeError):
    """Raised when the family cannot be resolved from its owning source."""


def strip_token_like(text: str) -> str:
    """Remove quoted literals whose inner text has no whitespace and no Hangul syllable."""

    def repl(match: "re.Match[str]") -> str:
        inner = match.group(0)[1:-1]
        if any(ch.isspace() or "가" <= ch <= "힣" for ch in inner):
            return match.group(0)
        return ""

    return LITERAL_RE.sub(repl, text)


def extract_family(repo: Path) -> Pattern[str]:
    gate_path = repo / FAMILY_SOURCE_RELPATH
    if not gate_path.exists():
        raise SweepError(f"gate source not found: {gate_path}")
    source = gate_path.read_text(encoding="utf-8")
    match = re.search(FAMILY_CONST_NAME + r'\s*=\s*"""(.*?)"""', source, re.DOTALL)
    if not match:
        raise SweepError(
            f"could not extract {FAMILY_CONST_NAME} from {gate_path} "
            "-- constant name or raw-string (\"\"\"...\"\"\") shape may have changed"
        )
    family = match.group(1)
    try:
        return re.compile(family)
    except re.error as exc:
        raise SweepError(f"could not compile {FAMILY_CONST_NAME}: {exc}") from exc


def load_spec_headings(wiki: Path) -> dict[str, dict[str, str]]:
    result: dict[str, dict[str, str]] = {}
    for module, relpath in MODULE_SPEC_RELPATHS.items():
        path = wiki / "Docs" / "Specs" / relpath
        headings: dict[str, str] = {}
        if path.exists():
            text = path.read_text(encoding="utf-8")
            for heading_match in HEADING_RE.finditer(text):
                headings[heading_match.group(1)] = heading_match.group(2)
        result[module] = headings
    return result


def iter_added_lines(repo: Path, base: str, head: str) -> Iterator[tuple[str, int, str]]:
    diff = subprocess.run(
        ["git", "-C", str(repo), "diff", "-U0", f"{base}..{head}", "--", "app/src/*.kt"],
        capture_output=True, text=True, check=True,
    ).stdout
    current_file: str | None = None
    current_line: int | None = None
    for raw in diff.splitlines():
        if raw.startswith("+++ "):
            path = raw[4:]
            current_file = path[2:] if path.startswith("b/") else path
            current_line = None
            continue
        if raw.startswith("@@"):
            hunk_match = re.search(r'\+([0-9]+)', raw)
            current_line = int(hunk_match.group(1)) if hunk_match else None
            continue
        if raw.startswith("+") and not raw.startswith("+++"):
            if current_file is not None and current_line is not None:
                yield current_file, current_line, raw[1:]
                current_line += 1


def resolve_line(
    path: str,
    lineno: int,
    content: str,
    headings: dict[str, dict[str, str]],
    family: Pattern[str],
) -> list[str]:
    """Resolve every check for one added line. Line-local: nothing here reaches into a
    neighboring line, so a citation folded across a KDoc line break is never resolved."""
    findings: list[str] = []

    stripped = strip_token_like(content)
    id_matches = [m.group(0) for m in family.finditer(stripped)]
    if id_matches:
        findings.append(f"{path}:{lineno} [id] {id_matches} | {content.strip()}")

    qualified_spans: list[tuple[int, int]] = []

    def evaluate_section(module: str, section: str, span: tuple[int, int]) -> None:
        qualified_spans.append(span)
        module_headings = headings.get(module)
        if module_headings is None:
            findings.append(f"{path}:{lineno} [module-unknown] {module} §{section} | {content.strip()}")
            return
        grade = module_headings.get(section)
        if grade is None:
            findings.append(f"{path}:{lineno} [section-missing] {module} §{section} | {content.strip()}")
            return
        if grade == "목표 설계" and "참고" not in content:
            findings.append(f"{path}:{lineno} [grade-unmarked] {module} §{section} | {content.strip()}")

    for citation in SECTION_CITATION_RE.finditer(content):
        module = citation.group(1).lower()
        evaluate_section(module, citation.group(2), citation.span())

        # A directly-chained follow-up reference ("Spec §A·§B", "Spec §A §B", optionally
        # "Spec §A · 참고: §B") resolves against the same module -- it is not a
        # second, independent bare citation.
        pos = citation.end()
        while True:
            link = CHAIN_LINK_RE.match(content, pos)
            if link is None:
                break
            evaluate_section(module, link.group(1), (link.start(1) - 1, link.end()))
            pos = link.end()

    for bare in re.finditer(r'§([0-9]+(?:\.[0-9]+)*)', content):
        if any(start <= bare.start() < end for start, end in qualified_spans):
            continue
        findings.append(f"{path}:{lineno} [section-unqualified] §{bare.group(1)} | {content.strip()}")

    return findings


def scan(repo: Path, wiki: Path, base: str, head: str, family: Pattern[str]) -> list[str]:
    findings: list[str] = []
    headings = load_spec_headings(wiki)
    for path, lineno, content in iter_added_lines(repo, base, head):
        findings.extend(resolve_line(path, lineno, content, headings, family))
    return findings


def broad_scan(repo: Path, base: str, head: str) -> None:
    axis_id = 0
    axis_word = 0
    for path, lineno, content in iter_added_lines(repo, base, head):
        id_hits = BROAD_ID_RE.findall(content)
        word_hits = BROAD_WORD_RE.findall(content)
        if id_hits:
            axis_id += len(id_hits)
            print(f"{path}:{lineno} [broad-id] {id_hits} | {content.strip()}")
        if word_hits:
            axis_word += len(word_hits)
            print(f"{path}:{lineno} [broad-word] {word_hits} | {content.strip()}")
    print(f"broad summary: axis_id={axis_id} axis_word={axis_word}")


_SELF_TEST_POSITIVE = ["P" + "5", "R" + "C2", "C-" + "242" + "-3", "M" + "26", "work" + "log", "WORK" + "LOG"]
_SELF_TEST_NEGATIVE = ["I-" + "D5", "I-" + "P3", "EMU" + "12", "T-" + "D2"]
_SELF_TEST_TOKEN_LITERALS = ['"' + "P1~P4" + '"', '"' + "P5" + "\\n" + "P6" + '"']
_SELF_TEST_PROSE_LITERAL = '"' + "한다(" + "P" + "38" + ")" + '"'

# In-memory heading fixture for resolve_line() -- exercises the section/grade/module-unknown
# axis end to end (headings lookup, chaining, grading) without touching the real Spec files.
_SELF_TEST_HEADINGS: dict[str, dict[str, str]] = {
    "editor": {
        "24.4": "계약",
        "24.8": "계약",
        "11.2": "목표 설계",
        "8.7.4": "목표 설계",
    },
}

_RESOLVE_LINE_TAGS = (
    "[id]", "[section-missing]", "[section-unqualified]", "[grade-unmarked]", "[module-unknown]",
)

# (line content, expected tag -> count; a tag absent from the mapping is expected 0 times)
_SELF_TEST_RESOLVE_LINE_CASES: tuple[tuple[str, dict[str, int]], ...] = (
    ("editor Spec §24.4·§24.8", {}),
    ("editor Spec §24.4 §24.8", {}),
    ("editor Spec §24.4 · 참고: §999.9", {"[section-missing]": 1}),
    ("editor Spec §24.4 그리고 §24.8", {"[section-unqualified]": 1}),
    ("(spec §8.7.4)", {"[section-unqualified]": 1}),
    ("editor Spec §11.2 derived state", {"[grade-unmarked]": 1}),
    ("참고: editor Spec §11.2", {}),
    ("domain Spec §3", {"[module-unknown]": 1}),
)


def self_test(family: Pattern[str]) -> bool:
    ok = True

    for token in _SELF_TEST_POSITIVE:
        if not family.search(token):
            print(f"self-test FAIL: family missed a positive axis token: {token}")
            ok = False

    for token in _SELF_TEST_NEGATIVE:
        if family.search(token):
            print(f"self-test FAIL: family false-positived on a prefixed token: {token}")
            ok = False

    for literal in _SELF_TEST_TOKEN_LITERALS:
        stripped = strip_token_like(literal)
        if stripped != "":
            print(f"self-test FAIL: token-like literal was not stripped: {literal!r} -> {stripped!r}")
            ok = False

    stripped_prose = strip_token_like(_SELF_TEST_PROSE_LITERAL)
    if stripped_prose != _SELF_TEST_PROSE_LITERAL:
        print(f"self-test FAIL: prose literal was wrongly stripped: {_SELF_TEST_PROSE_LITERAL!r}")
        ok = False
    if not family.search(stripped_prose):
        print("self-test FAIL: id residue inside a prose literal was not detected")
        ok = False

    section_fixture = "editor Spec §999.9 does not exist"
    if not SECTION_CITATION_RE.search(section_fixture):
        print("self-test FAIL: section-citation fixture pattern was not recognized")
        ok = False

    grade_fixture = "editor Spec §11.2 derived state"
    if not SECTION_CITATION_RE.search(grade_fixture):
        print("self-test FAIL: grade fixture citation pattern was not recognized")
        ok = False

    # resolve_line() end-to-end against the in-memory heading fixture -- exercises the
    # whitespace-only chain link, line-local resolution, and module-unknown reporting that
    # a bare SECTION_CITATION_RE.search() above cannot exercise on its own.
    for content, expected in _SELF_TEST_RESOLVE_LINE_CASES:
        lines = resolve_line("fixture.kt", 1, content, _SELF_TEST_HEADINGS, family)
        actual: dict[str, int] = {}
        for line in lines:
            for tag in _RESOLVE_LINE_TAGS:
                if f" {tag} " in line:
                    actual[tag] = actual.get(tag, 0) + 1
        for tag in _RESOLVE_LINE_TAGS:
            want = expected.get(tag, 0)
            got = actual.get(tag, 0)
            if got != want:
                print(
                    f"self-test FAIL: resolve_line({content!r}) expected {want} {tag}, "
                    f"got {got} (findings={lines})"
                )
                ok = False

    print(f"self-test: {'PASS' if ok else 'FAIL'} (family extraction + compilation already succeeded -- parity holds)")
    return ok


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--base", help="base commit/ref for the diff range")
    parser.add_argument("--head", default="HEAD", help="head commit/ref for the diff range (default HEAD)")
    parser.add_argument("--repo", help="code repository root (default: this script's parent directory)")
    parser.add_argument("--wiki", help="wiki tree root (default: <repo>/docs)")
    parser.add_argument("--self-test", action="store_true", dest="self_test", help="run built-in detection-power fixtures and exit")
    parser.add_argument("--broad", action="store_true", help="pattern-independent broad rescan (two axes, no verdict)")
    args = parser.parse_args(argv)

    script_dir = Path(__file__).resolve().parent
    repo = Path(args.repo).resolve() if args.repo else script_dir.parent

    try:
        family = extract_family(repo)
    except SweepError as exc:
        print(f"error: {exc}")
        return 2

    if args.self_test:
        return 0 if self_test(family) else 2

    if args.base is None:
        print("error: --base is required outside --self-test")
        return 2

    wiki = Path(args.wiki).resolve() if args.wiki else repo / "docs"

    if args.broad:
        broad_scan(repo, args.base, args.head)
        return 0

    findings = scan(repo, wiki, args.base, args.head, family)
    axis_counts = {"id": 0, "section": 0, "grade": 0}
    for line in findings:
        print(line)
        if " [id] " in line:
            axis_counts["id"] += 1
        elif (
            " [section-missing] " in line
            or " [section-unqualified] " in line
            or " [module-unknown] " in line
        ):
            axis_counts["section"] += 1
        elif " [grade-unmarked] " in line:
            axis_counts["grade"] += 1
    print(f"summary: lines={len(findings)} axis={axis_counts}")
    return 1 if findings else 0


if __name__ == "__main__":
    sys.exit(main())
