#!/usr/bin/env python3
"""JVM 단위 테스트의 결과 XML 을 집계하고, 컴파일된 테스트 클래스가 빠짐없이 돌았는지 판정한다.

빌드 도구의 성공만으로는 실행 0건이나 결과가 없는 클래스를 알 수 없다. 완주의 정의는 QA 문서 "테스트 실행 정책"
(docs/QA/테스트실행정책.md) §3 이고, 판정의 실행 정본은 이 파일의 verdict() 다. 테스트는 돌리지 않는다 — 먼저
`./gradlew test` 를 돌린 트리에서 부른다.

사용:
  python3 tools/unit_test_report.py                         모든 모듈 (목록은 settings.gradle.kts 의 include)
  python3 tools/unit_test_report.py <모듈 디렉터리>...      그 모듈만 (예: app)
  python3 tools/unit_test_report.py --tasks                 단위 테스트가 있는 모듈의 테스트 작업 이름을 한 줄에 하나씩
  python3 tools/unit_test_report.py --self-test

단위 테스트가 있는 모듈은 `src/test` 아래에 Kotlin · Java 파일이 있는 모듈이다. 그런 모듈에 컴파일 결과나 결과 XML 이 없으면
통과가 아니라 판정 불가(종료 코드 2)다 — 빌드 명령이 모듈 하나를 빠뜨린 것이다.

입력 (모듈 디렉터리 기준 — 빌드 파일이 Android 플러그인을 쓰면 Android 모듈, 아니면 순수 Kotlin 모듈):
  선언 집합  상수 풀에 org.junit.Test 애너테이션이 있는 클래스
             Android  build/tmp/kotlin-classes/debugUnitTest (옛 Kotlin 플러그인)
                      · build/intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes (AGP 내장 Kotlin)
                      · build/intermediates/javac/debugUnitTest/classes
             Kotlin   build/classes/kotlin/test · build/classes/java/test
  결과 집합  결과 XML 의 testsuite 이름
             Android  build/test-results/testDebugUnitTest · Kotlin  build/test-results/test

출력:
  MODULE <디렉터리> suites <n> · tests <n> · …              모듈이 둘 이상일 때 모듈마다 한 줄
  TOTAL suites <n> · tests <n> · passed <n> · failures <n> · errors <n> · skipped <n>
  DECLARED <n> / RESULTS <n> / MISSING <n> / EXTRA <n> / SKIPPED-ONLY <n>   (한 줄에 하나)
  이어서 목록 — "MISSING <클래스>" · "EXTRA <클래스>" · "SKIPPED-ONLY <클래스>" · "FAILED <클래스> > <테스트>"
  VERDICT PASS | FAIL (<사유>)
    MISSING       컴파일됐는데 결과가 없는 클래스
    EXTRA         결과는 있는데 컴파일된 클래스에 없는 이름
    SKIPPED-ONLY  모든 테스트가 skipped 인 클래스 — 첫 테스트가 끝나기 전에 테스트 JVM 이 죽은 경우다

선언 집합은 @Test 를 직접 선언한 클래스만 센다. 테스트를 추상 클래스에 두고 상속만 하면 추상 클래스는 MISSING, 하위
클래스는 EXTRA 로 실패한다 — 테스트 메서드는 실행되는 클래스에 선언한다.

종료 코드: 0 통과 · 1 실행 0건(모듈이 여럿이면 하나라도)이거나 실패 · 오류 · MISSING · EXTRA · SKIPPED-ONLY 가 있음(자기 검사 실패 포함)
          · 2 인자 오류, 입력 디렉터리 없음, 읽을 수 없는 결과 XML · include, 단위 테스트가 있는 모듈을 하나도 찾지 못함
"""

from __future__ import annotations

import argparse
import re
import sys
import tempfile
import xml.etree.ElementTree as ET
from dataclasses import dataclass, field
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SETTINGS = "settings.gradle.kts"
INCLUDE = re.compile(r'\binclude\((.*?)\)', re.DOTALL)
MODULE_PATH = re.compile(r'"([^"$]+)"')


@dataclass(frozen=True)
class Layout:
    """모듈 종류마다 다른 산출물 자리와 테스트 작업 이름. 테스트는 Kotlin 이라 kotlin_classes 의 자리 가운데 하나는 있어야 한다."""
    kotlin_classes: tuple[Path, ...]
    java_classes: Path
    results: Path
    task: str


ANDROID = Layout(
    (
        Path("build/tmp/kotlin-classes/debugUnitTest"),
        Path("build/intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes"),
    ),
    Path("build/intermediates/javac/debugUnitTest/classes"),
    Path("build/test-results/testDebugUnitTest"),
    "testDebugUnitTest",
)
KOTLIN = Layout(
    (Path("build/classes/kotlin/test"),),
    Path("build/classes/java/test"),
    Path("build/test-results/test"),
    "test",
)
TEST_ANNOTATION = b"Lorg/junit/Test;"
BUILD_SCRIPT = "build.gradle.kts"
# 빌드 파일이 Android 모듈임을 알리는 플러그인 선언 — 카탈로그 별칭과 공통 설정
ANDROID_PLUGIN = re.compile(r'alias\(libs\.plugins\.android\.|id\("(?:typen\.android-library|com\.android\.)')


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


def layout_of(module: Path) -> Layout:
    script = module / BUILD_SCRIPT
    if not script.is_file():
        raise InputError(f"모듈의 종류를 읽을 빌드 파일이 없다: {script}")
    text = re.sub(r"//[^\n]*", "", script.read_text(encoding="utf-8"))
    return ANDROID if ANDROID_PLUGIN.search(text) else KOTLIN


def included_modules(root: Path) -> list[str]:
    """settings.gradle.kts 가 include 하는 Gradle 경로(`:core:document`). 앞의 `:` 은 Gradle 처럼 없어도 된다.

    문자열로 적지 않은 include 는 모듈을 조용히 빠뜨리지 않게 InputError 로 알린다.
    """
    settings = root / SETTINGS
    if not settings.is_file():
        raise InputError(f"모듈 목록을 읽을 파일이 없다: {settings}")
    text = re.sub(r"//[^\n]*", "", settings.read_text(encoding="utf-8"))
    modules = []
    for call in INCLUDE.findall(text):
        paths = MODULE_PATH.findall(call)
        if not paths:
            raise InputError(f"include 의 모듈 경로를 읽지 못했다: include({call})")
        modules += [f":{path.lstrip(':')}" for path in paths]
    return modules


def directory_of(gradle_path: str) -> Path:
    return Path(*gradle_path.strip(":").split(":"))


def has_unit_tests(module: Path) -> bool:
    return any(path.suffix in (".kt", ".java") for path in (module / "src/test").rglob("*"))


def tested_modules(root: Path) -> list[str]:
    paths = [path for path in included_modules(root) if has_unit_tests(root / directory_of(path))]
    if not paths:
        raise InputError(f"단위 테스트가 있는 모듈을 {root / SETTINGS} 에서 찾지 못했다")
    return paths


def declared_classes(module: Path, layout: Layout) -> set[str]:
    if not any((module / classes).is_dir() for classes in layout.kotlin_classes):
        places = " · ".join(str(module / classes) for classes in layout.kotlin_classes)
        raise InputError(f"컴파일된 테스트 클래스 디렉터리가 없다: {places}")
    names = set()
    for root in (module / classes for classes in (*layout.kotlin_classes, layout.java_classes)):
        for path in root.rglob("*.class"):
            if TEST_ANNOTATION in path.read_bytes():
                names.add(".".join(path.relative_to(root).with_suffix("").parts))
    return names


def collect(module: Path) -> Report:
    layout = layout_of(module)
    report = Report(declared_classes(module, layout))
    if not (module / layout.results).is_dir():
        raise InputError(f"결과 XML 디렉터리가 없다: {module / layout.results}")
    for path in sorted((module / layout.results).glob("*.xml")):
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


def merge(reports: list[Report]) -> Report:
    """모듈 보고서를 하나로 합친다. 클래스의 전체 이름은 저장소에서 유일하다(패키지 하나는 모듈 하나에만 있다)."""
    total = Report(set())
    for report in reports:
        total.declared |= report.declared
        total.results |= report.results
        total.skipped_only += report.skipped_only
        total.failed += report.failed
        total.tests += report.tests
        total.failures += report.failures
        total.errors += report.errors
        total.skipped += report.skipped
    return total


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


def counts(report: Report) -> str:
    return (f"suites {len(report.results)} · tests {report.tests} · passed {report.passed}"
            f" · failures {report.failures} · errors {report.errors} · skipped {report.skipped}")


def render(report: Report, reasons: list[str]) -> str:
    return "\n".join([
        f"TOTAL {counts(report)}",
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


def run(modules: list[Path]) -> tuple[int, str]:
    try:
        reports = [(module, collect(module)) for module in modules]
    except InputError as ex:
        return 2, str(ex)
    total = merge([report for _, report in reports])
    reasons = verdict(total)
    # 다른 모듈의 합계에 가려지지 않게, 테스트를 하나도 돌리지 않은 모듈을 따로 본다
    reasons += [f"{module} 실행 0건" for module, report in reports if report.tests == 0 and total.tests > 0]
    lines = [f"MODULE {module} {counts(report)}" for module, report in reports] if len(reports) > 1 else []
    return (1 if reasons else 0), "\n".join([*lines, render(total, reasons)])


def run_repository(root: Path) -> tuple[int, str]:
    try:
        paths = tested_modules(root)
    except InputError as ex:
        return 2, str(ex)
    return run([root / directory_of(path) for path in paths])


def list_tasks(root: Path) -> tuple[int, str]:
    try:
        return 0, "\n".join(f"{path}:{layout_of(root / directory_of(path)).task}" for path in tested_modules(root))
    except InputError as ex:
        return 2, str(ex)


# ── 자기 검사 ────────────────────────────────────────────────────────────────

def _suite(name: str, body: str, tests: int, failures: int = 0, errors: int = 0, skipped: int = 0) -> str:
    return (f'<testsuite name="{name}" tests="{tests}" skipped="{skipped}" failures="{failures}"'
            f' errors="{errors}">{body}</testsuite>')


OLD_ANDROID_SCRIPT = "plugins {\n    alias(libs.plugins.android.application)\n}\n"
ANDROID_LIBRARY_SCRIPT = 'plugins {\n    id("typen.android-library")\n}\n'
KOTLIN_SCRIPT = '// android 를 쓰지 않는다 — id("typen.android-library") 가 아니다\nplugins {\n    id("typen.kotlin-module")\n}\n'


# 가짜 산출물을 놓는 자리(클래스, 결과 XML) — 위 Layout 에서 읽지 않고 따로 적는다. 읽어 오면 Layout 의 경로가 틀려도 통과한다
SAMPLE_PLACES = {
    OLD_ANDROID_SCRIPT: ("build/tmp/kotlin-classes/debugUnitTest", "build/test-results/testDebugUnitTest"),
    ANDROID_LIBRARY_SCRIPT: ("build/intermediates/built_in_kotlinc/debugUnitTest/compileDebugUnitTestKotlin/classes",
                             "build/test-results/testDebugUnitTest"),
    KOTLIN_SCRIPT: ("build/classes/kotlin/test", "build/test-results/test"),
}


def _write_module(module: Path, script: str, classes: list[str] | None, results: list[str] | None) -> None:
    """가짜 모듈과 빌드 산출물을 쓴다. classes · results 가 None 이면 그 디렉터리를 만들지 않는다."""
    module.mkdir(parents=True, exist_ok=True)
    (module / BUILD_SCRIPT).write_text(script, encoding="utf-8")
    class_place, result_place = SAMPLE_PLACES[script]
    if classes is not None:
        package = module / class_place / "p"
        package.mkdir(parents=True)
        for name in classes:
            (package / f"{name}.class").write_bytes(b"\xca\xfe" + TEST_ANNOTATION)
        # 테스트가 아닌 클래스는 선언 집합에 들지 않아야 한다
        (package / "Helper.class").write_bytes(b"\xca\xfe")
    if results is not None:
        (module / result_place).mkdir(parents=True)
        for i, text in enumerate(results):
            (module / result_place / f"TEST-{i}.xml").write_text(text, encoding="utf-8")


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
    total = 0

    def check(title: str, code: int, out: str, want_code: int, want_lines: list[str]) -> None:
        nonlocal bad, total
        total += 1
        absent = [line for line in want_lines if line not in out.splitlines()]
        if code == want_code and not absent:
            print(f"  ok   {title}")
        else:
            bad += 1
            print(f"  FAIL {title} — 종료 코드 {code}(기대 {want_code}), 없는 줄 {absent}\n{out}")

    for title, classes, results, want_code, want_lines in cases:
        for kind, script in (("앱", OLD_ANDROID_SCRIPT), ("Android 라이브러리", ANDROID_LIBRARY_SCRIPT), ("Kotlin", KOTLIN_SCRIPT)):
            with tempfile.TemporaryDirectory() as tmp:
                module = Path(tmp)
                _write_module(module, script, classes, results)
                check(f"{title} ({kind})", *run([module]), want_code, want_lines)
    for kind, script, java_place in (
            ("Android 라이브러리", ANDROID_LIBRARY_SCRIPT, "build/intermediates/javac/debugUnitTest/classes"),
            ("Kotlin", KOTLIN_SCRIPT, "build/classes/java/test")):
        with tempfile.TemporaryDirectory() as tmp:
            _write_module(Path(tmp), script, None, [ok_a])
            (Path(tmp) / java_place).mkdir(parents=True)
            check(f"Java 클래스 자리만 있음 ({kind})", *run([Path(tmp)]), 2, [])
    with tempfile.TemporaryDirectory() as tmp:
        check("빌드 파일 없음", *run([Path(tmp)]), 2, [])

    # 저장소 단위 — 모듈 목록은 settings.gradle.kts 에서 온다. (이름, 모듈별 (빌드 파일, 클래스, 결과), 종료 코드, 있어야 할 줄)
    settings = ('pluginManagement { includeBuild("build-logic") }\ninclude(":app")\ninclude("core:document", ":bench")\n'
                'include(":platform:logging:android")\n'
                '// include(":gone")\n')
    both = {"app": (OLD_ANDROID_SCRIPT, ["ATest"], [ok_a]), "core/document": (KOTLIN_SCRIPT, ["BTest"], [ok_b])}
    ok_c = _suite("p.CTest", '<testcase name="c" classname="p.CTest"/>', 1)
    nested = {**both, "platform/logging/android": (ANDROID_LIBRARY_SCRIPT, ["CTest"], [ok_c])}
    repository_cases = [
        ("두 모듈 모두 통과 · 테스트 없는 모듈은 세지 않음", both, 0,
         ["TOTAL suites 2 · tests 2 · passed 2 · failures 0 · errors 0 · skipped 0", "DECLARED 2", "VERDICT PASS"]),
        ("세 단계 경로의 라이브러리 모듈도 셈", nested, 0,
         ["TOTAL suites 3 · tests 3 · passed 3 · failures 0 · errors 0 · skipped 0", "DECLARED 3", "VERDICT PASS"]),
        ("모듈 하나의 결과가 통째로 없음", {**both, "core/document": (KOTLIN_SCRIPT, ["BTest"], None)}, 2, []),
        ("모듈 하나가 컴파일되지 않음", {**both, "core/document": (KOTLIN_SCRIPT, None, None)}, 2, []),
        ("모듈 하나의 실패가 합계에 드러남",
         {**both, "core/document": (KOTLIN_SCRIPT, ["BTest"], [
             _suite("p.BTest", '<testcase name="b" classname="p.BTest"><failure/></testcase>', 1, failures=1)])}, 1,
         ["FAILED p.BTest > b", "VERDICT FAIL (failures 1)"]),
        ("모듈 하나만 실행 0건", {**both, "core/document": (KOTLIN_SCRIPT, [], [])}, 1, ["TOTAL suites 1 · tests 1 · passed 1"
         " · failures 0 · errors 0 · skipped 0", "MISSING 0"]),
        ("단위 테스트가 있는 모듈이 없음", {}, 2, []),
    ]
    for title, modules, want_code, want_lines in repository_cases:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root / SETTINGS).write_text(settings, encoding="utf-8")
            (root / "bench/src/main").mkdir(parents=True)
            for directory, (script, classes, results) in modules.items():
                (root / directory / "src/test").mkdir(parents=True)
                (root / directory / "src/test/Sample.kt").write_text("", encoding="utf-8")
                _write_module(root / directory, script, classes, results)
            check(title, *run_repository(root), want_code, want_lines)
            if modules is nested:
                check("테스트 작업 목록 — 세 단계 경로", *list_tasks(root), 0,
                      [":app:testDebugUnitTest", ":core:document:test", ":platform:logging:android:testDebugUnitTest"])
            if modules is both:
                check("테스트 작업 목록", *list_tasks(root), 0, [":app:testDebugUnitTest", ":core:document:test"])
                (root / SETTINGS).write_text(settings + "include(extraModule)\n", encoding="utf-8")
                check("문자열이 아닌 include", *list_tasks(root), 2, [])

    print(f"자기 검사: {total - bad}/{total}")
    return 1 if bad else 0


def main() -> int:
    parser = argparse.ArgumentParser(description="JVM 단위 테스트 결과 집계 · 완주 판정")
    parser.add_argument("modules", nargs="*", type=Path, help="모듈 디렉터리 (예: app). 없으면 모든 모듈")
    parser.add_argument("--tasks", action="store_true", help="단위 테스트가 있는 모듈의 테스트 작업 이름을 낸다")
    parser.add_argument("--self-test", action="store_true", help="이 도구의 판정을 가짜 입력으로 검사한다")
    args = parser.parse_args()
    if args.self_test:
        return self_test()
    if args.tasks:
        code, out = list_tasks(ROOT)
    elif args.modules:
        code, out = run(args.modules)
    else:
        code, out = run_repository(ROOT)
    print(out, file=sys.stderr if code == 2 else sys.stdout)
    return code


if __name__ == "__main__":
    sys.exit(main())
