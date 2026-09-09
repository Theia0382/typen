package com.starpiece.docunote

import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import java.io.File

/**
 * 이 이슈가 신설한 소스 파일 전량에서 Planning/Investigation 결정·방침 ID("D3=A", "P54",
 * "AC2", "R18" 등)와 작업 기록 경로 인용이 남아 있지 않은지를 구조적 정규식으로 검사한다.
 *
 * # 오라클 성격 — denylist 가 아니라 구조적 정규식 family
 *
 * 특정 ID 문자열을 나열해 막는 denylist 는 새 ID 가 추가될 때마다 누수된다. 대신 ID *형태*
 * (`D숫자=문자`, `P숫자`, `AC숫자`, `R숫자`, `UDQ-숫자`, `Planning-숫자`, `Investigation-숫자`,
 * "Worklog", "/Worklogs/") 를 구조적으로 매칭해 앞으로 신설될 ID 도 자동으로 걸린다.
 *
 * # 검사 범위 — 신설 파일 전체(diff-scope 가 아니다)
 *
 * 이 목록의 파일들은 이 이슈가 **신설**한 파일이라 legacy 잔여가 있을 수 없다 — 그래서
 * diff 의 추가 라인만이 아니라 파일 **전체** 내용에 정규식을 돌려도 과잉 검출이 없다(선례
 * `TextClipboardWiringSourceGateTest` 의 `File(path).readText()` 패턴). 목록은 코드 수정 시점의
 * `git diff --name-status --diff-filter=A <기점>..HEAD -- app/src` 재실행 결과를 그대로 옮긴
 * 것이며, 새 파일이 신설될 때마다 이 목록도 함께 갱신해야 한다 — 이 게이트 자신의 경로도
 * 예외 없이 등재한다(자기 검사 회피 금지).
 *
 * # 문자열 리터럴은 검사 대상에서 제외 — 그리고 그 한계
 *
 * 테스트 fixture 문단 라벨(`"P5"` 등 큰따옴표로 감싼 리터럴)은 검사 전에 제거한다 — ID 형태와
 * 우연히 같은 리터럴 값까지 걸리면 판별력 없는 오탐이 된다. 리터럴 안의 이스케이프(역슬래시 뒤 따옴표)는
 * 리터럴의 일부로 소비한다 — 이스케이프를 모르는 짝맞춤은 그 지점부터 파일 나머지의
 * 리터럴/비리터럴 판정을 뒤집는다(이 게이트 자신의 정규식 정의가 바로 그 형태다). 다만 이
 * 제거는 코드 리터럴과 주석 산문을 구분하지 않는다 — 주석 안에서 ID 를 따옴표로 감싸기만
 * 해도 검사를 우회한다.
 * 그 우회를 통과 수단으로 쓰지 말 것: 산문 안에 결정·방침 ID 를 적어야 할 상황이면 따옴표로
 * 가리는 대신 ID 자체를 규칙 서술로 치환해야 한다.
 */
class DecisionIdResidueSourceGateTest {

    @Test
    fun newlyCreatedFilesCarryNoDecisionIdResidue() {
        for (path in NEWLY_CREATED_FILES) {
            val file = File(path)
            assertWithMessage("신설 파일이 존재하지 않는다 — 목록이 낡았을 수 있다: $path")
                .that(file.exists())
                .isTrue()
            val withoutStringLiterals = file.readText().replace(STRING_LITERAL_REGEX, "")
            val matches = ID_RESIDUE_REGEX.findAll(withoutStringLiterals)
                .map { it.value }
                .toList()
            assertWithMessage(
                "$path 에 Planning/Investigation 결정·방침 ID 또는 작업 기록 경로 인용이 남아 있다" +
                    "(Spec 절·ADR 지목으로 치환해야 한다) — 매치: $matches"
            ).that(matches).isEmpty()
        }
    }

    /**
     * 리터럴 제거가 이스케이프된 따옴표를 리터럴 내부로 소비하는지 — 여기서 짝맞춤이 뒤집히면
     * 그 뒤 파일 전체의 판정이 반전되어 리터럴 텍스트가 산문으로 스캔된다.
     */
    @Test
    fun stringLiteralStrippingConsumesEscapedQuotesInsideLiterals() {
        val source = "a\"x\\\"y\"b \"P5\" c"
        assertWithMessage("이스케이프된 따옴표가 리터럴을 조기 종료시켰다")
            .that(source.replace(STRING_LITERAL_REGEX, ""))
            .isEqualTo("ab  c")
    }

    private companion object {
        /** `git diff --name-status --diff-filter=A b464d1ba..HEAD -- app/src` 재실행 결과(신설 파일 전량, 이 게이트 자신 포함). */
        private val NEWLY_CREATED_FILES = listOf(
            "src/main/java/com/starpiece/docunote/domain/editor/PageTextSelection.kt",
            "src/main/java/com/starpiece/docunote/domain/editor/SelectionFormat.kt",
            "src/main/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizer.kt",
            "src/test/java/com/starpiece/docunote/DecisionIdResidueSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/application/viewmodel/EditorViewModelPendingFormatContinuationTest.kt",
            "src/test/java/com/starpiece/docunote/application/viewmodel/EditorViewModelSelectionPendingFormatTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplDeleteSelectionTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplParagraphMergeNormalizationTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplRunBoundaryLandingTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplSelectPageTextTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/EditorEngineImplSelectionReplacementTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/PageTextSelectionTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/SelectionFormatTest.kt",
            "src/test/java/com/starpiece/docunote/domain/editor/integration/EditorEngineImplRealLayoutEngineSelectionDeleteIntegrationTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/TextClipboardWiringSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/compose/screens/editor/TextSelectionImeBufferWiringSourceGateTest.kt",
            "src/test/java/com/starpiece/docunote/presentation/util/ClipboardTextNormalizerTest.kt",
        )

        private val STRING_LITERAL_REGEX = Regex("\"(?:[^\"\\\\]|\\\\.)*\"")
        private val ID_RESIDUE_REGEX = Regex(
            "\\bD[0-9]+ ?= ?[A-Za-z]" +
                "|\\bP[0-9]+\\b" +
                "|UDQ-[0-9]+" +
                "|\\bAC[0-9]+\\b" +
                "|\\bR[0-9]+\\b" +
                "|Planning-[0-9]" +
                "|Investigation-[0-9]" +
                "|Worklog" +
                "|/Worklogs/"
        )
    }
}
