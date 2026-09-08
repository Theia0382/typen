package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Run

/**
 * [Paragraph] 의 Run-level lookup·문단 텍스트 확장 함수 — SSoT 유틸리티.
 *
 * # 배경 (DRY 추출)
 *
 * Paragraph 안 charOffset 위치의 [Run] 을 검색하는 로직은 EditorEngineImpl (Domain),
 * EditorViewModel (Application), EditorScreen (Presentation) 등 여러 레이어에서 동일하게
 * 필요합니다. 레이어 간 중복을 제거하기 위해 Domain Layer 의 공용 확장 함수로 추출합니다.
 *
 * # 사용처 (findRunAtOffset)
 *
 * - **EditorEngineImpl.insertIntoParagraph**: cursor 위치의 Run 검색 (overrideFormat 분기 시)
 * - **EditorViewModel.consumePendingFormat**: base format 결정 (pending format 소비 시)
 * - **EditorScreen.deriveFormattingViewState**: toolbar 서식 상태 표시
 *
 * plainText() 의 사용처는 단어 경계 탐색(WordBoundaryResolver)과 선택 텍스트 추출(SelectionText)이다.
 *
 * # invariant 가정
 *
 * - **I-PA2** (RunId 유일): Paragraph.runs 안 RunId 유일성은 [Paragraph] init 에서 검증.
 * - **I-TF4** (Paragraph 단일 등장): 본 확장 함수는 단일 Paragraph 인스턴스에서 동작.
 */

/**
 * [charOffset] 위치에 해당하는 [Run] 을 검색합니다.
 *
 * Run 의 누적 char offset 범위에 [charOffset] 이 속하는 Run 을 반환합니다.
 * [charOffset] 이 정확히 Run 경계 (runEnd) 인 경우 해당 Run 이 반환됩니다 (boundary 정책:
 * 경계에서는 직전 Run 의 format 을 사용).
 *
 * # 경계 케이스
 *
 * - `paragraph.runs.isEmpty()` → `null` 반환.
 * - `charOffset == 0` → 첫 번째 Run 반환.
 * - `charOffset == paragraphLength` → 마지막 Run 반환 (안전 fallback).
 * - `charOffset > paragraphLength` → 마지막 Run 반환 (방어적 처리).
 *
 * @param charOffset paragraph 안의 문자 offset (0-based).
 * @return [charOffset] 위치의 [Run]. paragraph.runs 가 비어 있으면 null.
 */
fun Paragraph.findRunAtOffset(charOffset: Int): Run? {
    if (runs.isEmpty()) return null
    var cumulative = 0
    for (run in runs) {
        val runEnd = cumulative + run.text.length
        if (charOffset <= runEnd) return run
        cumulative = runEnd
    }
    // charOffset 이 paragraphLength 를 초과하는 경우 마지막 Run 반환 (안전 fallback).
    return runs.last()
}

/**
 * [Paragraph] 의 전체 plain text — `runs` 를 순서대로 이어붙인 문자열.
 *
 * Run 경계를 넘는 char offset 산식(단어 경계 탐색, 선택 텍스트 추출)의 공용 입력이다.
 * 빈 `runs` 또는 모든 Run 이 빈 문자열이면 `""` 를 반환한다.
 */
fun Paragraph.plainText(): String = runs.joinToString("") { it.text }
