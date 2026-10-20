package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run

/**
 * [Paragraph] 의 Run-level lookup·문단 텍스트 확장 함수 — SSoT 유틸리티.
 *
 * # 배경 (DRY 추출)
 *
 * Paragraph 안 charOffset 위치의 [Run] 을 검색하는 로직은 EditorEngineImpl (Domain),
 * domain/editor SelectionFormat (Domain), EditorScreen (Presentation) 등 여러 레이어에서
 * 동일하게 필요합니다. 레이어 간 중복을 제거하기 위해 Domain Layer 의 공용 확장 함수로
 * 추출합니다.
 *
 * # 사용처 (findRunIndexAtOffset)
 *
 * - **ParagraphRunEdits.insert** (Case 2B): 착지 Run 을 index 로 산출 — Run 경계
 *   정책의 유일 정의처(editor Spec §20.6).
 *
 * # 사용처 (findRunAtOffset)
 *
 * - **SelectionFormat.insertionBase**: 선택 대체 시 삽입 base 서식 결정
 * - **EditorScreen.deriveFormattingViewState**: toolbar 서식 상태 표시 — 선택이 없을 때(커서 서식).
 *   선택이 있으면 SelectionFormat.summarize 의 범위 요약을 쓴다
 * - 편집 엔진의 zero-length carrier 시드 3곳: 새 페이지 첫 문단 생성(carrier 시드 —
 *   `PageStructureEditing.insertNewPageAfter`), Enter 분할 지점의 문자 서식 승계(carrier 시드 —
 *   `TextEditing.insertParagraphBreak`), flow 범위 삭제 접합점의 문자 서식 승계(`deleteFlowCharRange`)
 * - **TextEditing.insertText**: 착지 서식 계측(관측 로그) — 삽입 직후 착지 Run
 *   조회를 [findRunIndexAtOffset] 기반 착지 산출과 동일한 조회로 재사용
 *
 * plainText() 의 사용처는 텍스트 단위 경계 탐색(TextBoundaryResolver)과 hit 기준 문서 대조(TextHitResolution)다. 선택 조각 추출
 * (SelectionFragment)은 수식 Run 을 구분해야 해 이 평문 대신 Run 을 직접 순회한다.
 *
 * # invariant 가정
 *
 * - **I-PA2** (RunId 유일): Paragraph.runs 안 RunId 유일성은 [Paragraph] init 에서 검증.
 * - **I-TF4** (Paragraph 단일 등장): 본 확장 함수는 단일 Paragraph 인스턴스에서 동작.
 */

/**
 * [charOffset] 위치의 Run **index** — 경계 정책의 유일 정의처(editor Spec §20.6).
 *
 * Run 의 누적 char offset 범위에 [charOffset] 이 속하는 Run 의 index 를 반환한다.
 * [charOffset] 이 정확히 Run 경계 (runEnd) 인 경우 그 Run(직전 Run)의 index 가 반환된다.
 *
 * # 경계 케이스
 *
 * - `paragraph.runs.isEmpty()` → `null` 반환.
 * - `charOffset == 0` → 첫 번째 Run 의 index(0) 반환.
 * - `charOffset == paragraphLength` → 마지막 Run 의 index 반환 (안전 fallback).
 * - `charOffset > paragraphLength` → 마지막 Run 의 index 반환 (방어적 처리).
 *
 * @param charOffset paragraph 안의 문자 offset (0-based).
 * @return [charOffset] 위치의 Run index. paragraph.runs 가 비어 있으면 null.
 */
fun Paragraph.findRunIndexAtOffset(charOffset: Int): Int? {
    if (runs.isEmpty()) return null
    var cumulative = 0
    for ((index, run) in runs.withIndex()) {
        val runEnd = cumulative + run.text.length
        if (charOffset <= runEnd) return index
        cumulative = runEnd
    }
    // charOffset 이 paragraphLength 를 초과하는 경우 마지막 Run index 반환 (안전 fallback).
    return runs.lastIndex
}

/**
 * [charOffset] 위치에 해당하는 [Run] 을 검색합니다.
 *
 * [findRunIndexAtOffset] 의 경계 정책(직전 Run) 위에서 그 index 의 Run 을 돌려주는 형제
 * 함수다 — 경계 규칙 자체는 [findRunIndexAtOffset] 가 유일하게 정의한다.
 *
 * @param charOffset paragraph 안의 문자 offset (0-based).
 * @return [charOffset] 위치의 [Run]. paragraph.runs 가 비어 있으면 null.
 */
fun Paragraph.findRunAtOffset(charOffset: Int): Run? =
    findRunIndexAtOffset(charOffset)?.let(runs::get)

/**
 * [Paragraph] 의 전체 plain text — `runs` 를 순서대로 이어붙인 문자열.
 *
 * Run 경계를 넘는 char offset 산식(단어 경계 탐색, hit 기준 문서 대조)의 공용 입력이다.
 * 빈 `runs` 또는 모든 Run 이 빈 문자열이면 `""` 를 반환한다.
 */
fun Paragraph.plainText(): String = runs.joinToString("") { it.text }

/**
 * [charOffset] 의 글자(`[charOffset, charOffset + 1)`)가 수식 Run 인가 — 수식인지는 Run 의 수식 조각이 정한다(U+FFFC
 * 글자만으로는 수식이 아니다). 범위 밖이면 false.
 */
fun Paragraph.isFormulaCharAt(charOffset: Int): Boolean = formulaRunAt(charOffset) != null

/**
 * [charOffset] 의 글자(`[charOffset, charOffset + 1)`)를 담은 수식 Run — 그 글자가 수식이 아니거나 범위 밖이면 null.
 *
 * 수식 Run 은 언제나 1 자라 그 Run 의 시작이 곧 [charOffset] 이다.
 */
fun Paragraph.formulaRunAt(charOffset: Int): Run? {
    var runStart = 0
    for (run in runs) {
        val runEnd = runStart + run.text.length
        if (charOffset in runStart until runEnd) return run.takeIf { it.isFormula }
        runStart = runEnd
    }
    return null
}
