#!/usr/bin/env python3
"""JVM 단위 테스트의 결과 XML 을 집계하고, 컴파일된 테스트 클래스가 빠짐없이 돌았는지 판정한다.

빌드 도구의 성공만으로는 실행 0건이나 결과가 없는 클래스를 알 수 없다. 완주의 정의는 QA 문서 "테스트 실행 정책"
(docs/QA/테스트실행정책.md) §3 이고, 판정의 실행 정본은 이 파일의 verdict() 다. 테스트는 돌리지 않는다 — 먼저
`./gradlew testDebugUnitTest` 를 돌린 트리에서 부른다.

사용:
  python3 tools/unit_test_report.py <모듈 디렉터리>      (예: app)
  python3 tools/unit_test_report.py --self-test

입력 (모듈 디렉터리 기준):
  선언 집합  build/tmp/kotlin-classes/debugUnitTest 와 (있으면) build/intermediates/javac/debugUnitTest/classes 에서
             상수 풀에 org.junit.Test 애너테이션이 있는 클래스
  결과 집합  build/test-results/testDebugUnitTest/*.xml 의 testsuite 이름

출력:
  TOTAL suites <n> · tests <n> · passed <n> · failures <n> · errors <n> · skipped <n>
  DECLARED <n> / RESULTS <n> / MISSING <n> / EXTRA <n> / SKIPPED-ONLY <n>   (한 줄에 하나)
  이어서 목록 — "MISSING <클래스>" · "EXTRA <클래스>" · "SKIPPED-ONLY <클래스>" · "FAILED <클래스> > <테스트>"
  VERDICT PASS | FAIL (<사유>)
    MISSING       컴파일됐는데 결과가 없는 클래스
    EXTRA         결과는 있는데 컴파일된 클래스에 없는 이름
    SKIPPED-ONLY  모든 테스트가 skipped 인 클래스 — 첫 테스트가 끝나기 전에 테스트 JVM 이 죽은 경우다

선언 집합은 @Test 를 직접 선언한 클래스만 센다. 테스트를 추상 클래스에 두고 상속만 하면 추상 클래스는 MISSING, 하위
클래스는 EXTRA 로 실패한다 — 테스트 메서드는 실행되는 클래스에 선언한다.

종료 코드: 0 통과 · 1 실행 0건이거나 실패 · 오류 · MISSING · EXTRA · SKIPPED-ONLY 가 있음(자기 검사 실패 포함)
          · 2 인자 오류, 입력 디렉터리 없음, 읽을 수 없는 결과 XML
"""

from __future__ import annotations

import argparse
import sys
import tempfile
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path

KOTLIN_CLASSES = Path("build/tmp/kotlin-classes/debugUnitTest")
JAVAC_CLASSES = Path("build/intermediates/javac/debugUnitTest/classes")
RESULTS = Path("build/test-results/testDebugUnitTest")
TEST_ANNOTATION = b"Lorg/junit/Test;"


class InputError(Exception):
    """판정할 입력이 없거나 읽을 수 없다."""


@dataclass
class Report:
    declared: set[str]
    results: set[str] = field(default_factory=set)
    skipped_only: list[str] = field(default_factory=list)
    failed: list[str] = field(default_factory=list)
    tests: int = 0
    failures: int = 0
    errors: int = 0
    skipped: int = 0

    @property
    def missing(self) -> list[str]:
        return sorted(self.declared - self.results)

    @property
    def extra(self) -> list[str]:
        return sorted(self.results - self.declared)

    @property
    def passed(self) -> int:
        return self.tests - self.failures - self.errors - self.skipped


def declared_classes(module: Path) -> set[str]:
    if not (module / KOTLIN_CLASSES).is_dir():
        raise InputError(f"컴파일된 테스트 클래스 디렉터리가 없다: {module / KOTLIN_CLASSES}")
    names = set()
    for root in (module / KOTLIN_CLASSES, module / JAVAC_CLASSES):
        for path in root.rglob("*.class"):
            if TEST_ANNOTATION in path.read_bytes():
                names.add(".".join(path.relative_to(root).with_suffix("").parts))
    return names


def collect(module: Path) -> Report:
    report = Report(declared_classes(module))
    if not (module / RESULTS).is_dir():
        raise InputError(f"결과 XML 디렉터리가 없다: {module / RESULTS}")
    for path in sorted((module / RESULTS).glob("*.xml")):
        try:
            suite = ET.parse(path).getroot()
            name = suite.attrib["name"]
            tests, failures, errors, skipped = (
                int(suite.attrib[key]) for key in ("tests", "failures", "errors", "skipped")
            )
        except (ET.ParseError, KeyError, ValueError) as ex:
            raise InputError(f"결과 XML 을 읽을 수 없다: {path} ({type(ex).__name__}: {ex})") from ex
        report.results.add(name)
        report.tests += tests
        report.failures += failures
        report.errors += errors
        report.skipped += skipped
        if tests > 0 and skipped == tests:
            report.skipped_only.append(name)
        for case in suite.iter("testcase"):
            if case.find("failure") is not None or case.find("error") is not None:
                report.failed.append(f"{case.get('classname', name)} > {case.get('name')}")
    return report


def verdict(report: Report) -> list[str]:
    """통과가 아닌 사유. 비어 있으면 통과다."""
    reasons = []
    if report.tests == 0:
        reasons.append("실행 0건")
    for label, count in (
        ("failures", report.failures),
        ("errors", report.errors),
        ("MISSING", len(report.missing)),
        ("EXTRA", len(report.extra)),
        ("SKIPPED-ONLY", len(report.skipped_only)),
    ):
        if count:
            reasons.append(f"{label} {count}")
    return reasons


def render(report: Report) -> str:
    reasons = verdict(report)
    return "\n".join([
        f"TOTAL suites {len(report.results)} · tests {report.tests} · passed {report.passed}"
        f" · failures {report.failures} · errors {report.errors} · skipped {report.skipped}",
        f"DECLARED {len(report.declared)}",
        f"RESULTS {len(report.results)}",
        f"MISSING {len(report.missing)}",
        f"EXTRA {len(report.extra)}",
        f"SKIPPED-ONLY {len(report.skipped_only)}",
        *(f"MISSING {name}" for name in report.missing),
        *(f"EXTRA {name}" for name in report.extra),
        *(f"SKIPPED-ONLY {name}" for name in report.skipped_only),
        *(f"FAILED {name}" for name in report.failed),
        f"VERDICT FAIL ({', '.join(reasons)})" if reasons else "VERDICT PASS",
    ])


def run(module: Path) -> tuple[int, str]:
    try:
        report = collect(module)
    except InputError as ex:
        return 2, str(ex)
    return (1 if verdict(report) else 0), render(report)


# ── 자기 검사 ────────────────────────────────────────────────────────────────

def _suite(name: str, body: str, tests: int, failures: int = 0, errors: int = 0, skipped: int = 0) -> str:
    return (f'<testsuite name="{name}" tests="{tests}" skipped="{skipped}" failures="{failures}"'
            f' errors="{errors}">{body}</testsuite>')


def self_test() -> int:
    ok_a = _suite("p.ATest", '<testcase name="a" classname="p.ATest"/>', 1)
    ok_b = _suite("p.BTest", '<testcase name="b" classname="p.BTest"/>', 1)
    # (이름, 컴파일된 클래스, 결과 XML — None 이면 디렉터리 없음, 종료 코드, 출력에 있어야 할 줄)
    cases = [
        ("전부 통과", ["ATest", "BTest"], [ok_a, ok_b], 0,
         ["TOTAL suites 2 · tests 2 · passed 2 · failures 0 · errors 0 · skipped 0", "DECLARED 2", "MISSING 0",
          "EXTRA 0", "SKIPPED-ONLY 0", "VERDICT PASS"]),
        ("일부 skipped 는 통과", ["ATest"],
         [_suite("p.ATest", '<testcase name="a" classname="p.ATest"/>'
                            '<testcase name="s" classname="p.ATest"><skipped/></testcase>', 2, skipped=1)], 0,
         ["TOTAL suites 1 · tests 2 · passed 1 · failures 0 · errors 0 · skipped 1", "VERDICT PASS"]),
        ("결과 0개", ["ATest"], [], 1, ["RESULTS 0", "MISSING p.ATest", "VERDICT FAIL (실행 0건, MISSING 1)"]),
        ("결과 없는 클래스", ["ATest", "BTest"], [ok_a], 1, ["MISSING 1", "MISSING p.BTest", "VERDICT FAIL (MISSING 1)"]),
        ("선언에 없는 결과", ["ATest"], [ok_a, ok_b], 1, ["EXTRA 1", "EXTRA p.BTest", "VERDICT FAIL (EXTRA 1)"]),
        ("전부 skipped", ["ATest", "BTest"],
         [ok_a, _suite("p.BTest", '<testcase name="b" classname="p.BTest"><skipped/></testcase>', 1, skipped=1)], 1,
         ["SKIPPED-ONLY 1", "SKIPPED-ONLY p.BTest", "VERDICT FAIL (SKIPPED-ONLY 1)"]),
        ("실패 1건", ["ATest", "BTest"],
         [ok_a, _suite("p.BTest", '<testcase name="b" classname="p.BTest"><failure/></testcase>', 1, failures=1)], 1,
         ["FAILED p.BTest > b", "VERDICT FAIL (failures 1)"]),
        ("오류 1건", ["ATest", "BTest"],
         [ok_a, _suite("p.BTest", '<testcase name="b" classname="p.BTest"><error/></testcase>', 1, errors=1)], 1,
         ["FAILED p.BTest > b", "VERDICT FAIL (errors 1)"]),
        ("결과 디렉터리 없음", ["ATest"], None, 2, []),
        ("깨진 결과 XML", ["ATest"], ["<testsuite"], 2, []),
    ]
    bad = 0
    for title, classes, results, want_code, want_lines in cases:
        with tempfile.TemporaryDirectory() as tmp:
            module = Path(tmp)
            package = module / KOTLIN_CLASSES / "p"
            package.mkdir(parents=True)
            for name in classes:
                (package / f"{name}.class").write_bytes(b"\xca\xfe" + TEST_ANNOTATION)
            # 테스트가 아닌 클래스는 선언 집합에 들지 않아야 한다
            (package / "Helper.class").write_bytes(b"\xca\xfe")
            if results is not None:
                (module / RESULTS).mkdir(parents=True)
                for i, text in enumerate(results):
                    (module / RESULTS / f"TEST-{i}.xml").write_text(text, encoding="utf-8")
            code, out = run(module)
        absent = [line for line in want_lines if line not in out.splitlines()]
        if code == want_code and not absent:
            print(f"  ok   {title}")
        else:
            bad += 1
            print(f"  FAIL {title} — 종료 코드 {code}(기대 {want_code}), 없는 줄 {absent}\n{out}")
    print(f"자기 검사: {len(cases) - bad}/{len(cases)}")
    return 1 if bad else 0


def main() -> int:
    parser = argparse.ArgumentParser(description="JVM 단위 테스트 결과 집계 · 완주 판정")
    parser.add_argument("module", nargs="?", type=Path, help="모듈 디렉터리 (예: app)")
    parser.add_argument("--self-test", action="store_true", help="이 도구의 판정을 가짜 입력으로 검사한다")
    args = parser.parse_args()
    if args.self_test:
        return self_test()
    if args.module is None:
        parser.error("모듈 디렉터리를 준다 (예: app)")
    code, out = run(args.module)
    print(out, file=sys.stderr if code == 2 else sys.stdout)
    return code


if __name__ == "__main__":
    sys.exit(main())
