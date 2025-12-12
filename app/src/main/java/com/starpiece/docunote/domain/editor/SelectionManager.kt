package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.Selection as SelectionModel

/**
 * 선택 영역 관리자
 *
 * 책임:
 * - 선택 영역 생성/해제
 * - 선택 영역 편집 연산 (삭제, 복사, 붙여넣기, 서식 적용)
 * - 선택 영역 상태 조회
 *
 * Phase 2 MVP:
 * - 단일 Paragraph 선택만 지원
 * - 기본 편집 연산 구현
 *
 * Phase 3+ 확장:
 * - 멀티 Paragraph 선택
 * - 고급 편집 연산 (검색/바꾸기, 정렬)
 * - Undo/Redo 통합
 *
 * 설계 문서: DOCUNOTE-33 선택 영역 구현 계획 Section 2.1.2
 *
 * 사용 예시:
 * ```kotlin
 * val selectionManager = SelectionManagerImpl(textEditorEngine)
 *
 * // 선택 영역 설정
 * selectionManager.setSelection(paragraph, startOffset = 0, endOffset = 5)
 *
 * // 선택 영역 삭제
 * selectionManager.deleteSelection()
 *
 * // 선택 영역 복사
 * val copiedText = selectionManager.copySelection()
 *
 * // 선택 영역에 서식 적용
 * selectionManager.applyFormatToSelection(TextFormat(bold = true))
 * ```
 */
interface SelectionManager {

    /**
     * 현재 선택 영역 조회
     *
     * @return 현재 SelectionModel (Selection.Single 또는 Selection.Multi) 또는 null (선택 없음)
     *
     * 예시:
     * ```kotlin
     * val selection = selectionManager.getSelection()
     * when (selection) {
     *     is Selection.Single -> println("Single: ${selection.getSelectedText()}")
     *     is Selection.Multi -> println("Multi: ${selection.getSelectedText()}")
     *     null -> println("No selection")
     * }
     * ```
     */
    fun getSelection(): SelectionModel?

    /**
     * 선택 영역 설정
     *
     * @deprecated State Machine transition을 사용하세요. transitionToRange(paragraph, start, end, bounds)를 호출하세요.
     *
     * DOCUNOTE-90 Stage 25: 이 메서드는 deprecated되었습니다.
     * - Placeholder bounds (0, 0, 100, 20) 하드코딩 문제
     * - 추후 ViewModel 리팩토링 시 transitionToRange()로 완전 교체 예정
     *
     * Phase 2 MVP: 단일 Paragraph만 지원
     * Phase 3+: 멀티 Paragraph 선택 지원
     *
     * 역방향 선택 (startOffset > endOffset)은 자동으로 정규화됩니다.
     *
     * @param paragraph 대상 Paragraph
     * @param startOffset 시작 offset (0-based)
     * @param endOffset 종료 offset (0-based, exclusive)
     * @throws IllegalArgumentException offset이 유효하지 않은 경우
     *
     * 예시:
     * ```kotlin
     * // 정방향 선택
     * selectionManager.setSelection(paragraph, 0, 5)
     *
     * // 역방향 선택 (자동 정규화)
     * selectionManager.setSelection(paragraph, 5, 0) // → [0, 5)
     * ```
     */
    @Deprecated(
        message = "Use State Machine transitions: transitionToRange(paragraph, start, end, bounds) with actual bounds",
        replaceWith = ReplaceWith("transitionToRange(paragraph, startOffset, endOffset, bounds)"),
        level = DeprecationLevel.WARNING
    )
    fun setSelection(paragraph: Paragraph, startOffset: Int, endOffset: Int)

    /**
     * 선택 영역 해제
     *
     * 현재 선택 영역을 제거합니다.
     * 커서는 유지되며, 선택만 해제됩니다.
     *
     * 예시:
     * ```kotlin
     * selectionManager.clearSelection()
     * ```
     */
    fun clearSelection()

    /**
     * 선택 영역이 있는지 확인
     *
     * Selection이 있고 비어있지 않으면 true를 반환합니다.
     *
     * @return Selection이 있고 비어있지 않으면 true
     *
     * 예시:
     * ```kotlin
     * if (selectionManager.hasSelection()) {
     *     // 선택 영역이 있을 때만 편집 연산 수행
     *     selectionManager.deleteSelection()
     * }
     * ```
     */
    fun hasSelection(): Boolean

    /**
     * 선택 영역 삭제
     *
     * 선택된 텍스트를 삭제하고 선택을 해제합니다.
     * 커서는 선택 시작 위치로 이동합니다.
     *
     * TextEditorEngine.deleteRange()를 호출하여 실제 삭제를 수행합니다.
     * Run 분할/병합은 TextEditorEngine이 담당합니다.
     *
     * @return 삭제 성공 여부 (선택 영역이 없으면 false)
     *
     * 예시:
     * ```kotlin
     * // "Hello World"에서 [0, 5) 선택 후 삭제 → " World"
     * selectionManager.setSelection(paragraph, 0, 5)
     * val success = selectionManager.deleteSelection()
     * println(paragraph.getText()) // " World"
     * ```
     */
    fun deleteSelection(): Boolean

    /**
     * 선택 영역 복사
     *
     * 선택된 텍스트를 추출하여 반환합니다.
     * 클립보드 관리는 호출자(ViewModel)가 담당합니다.
     *
     * @return 복사된 텍스트 또는 null (선택 영역이 없음)
     *
     * 예시:
     * ```kotlin
     * // "Hello World"에서 [6, 11) 선택 후 복사
     * selectionManager.setSelection(paragraph, 6, 11)
     * val copied = selectionManager.copySelection()
     * println(copied) // "World"
     * ```
     */
    fun copySelection(): String?

    /**
     * 선택 영역에 붙여넣기
     *
     * 선택된 텍스트를 삭제하고 새 텍스트를 삽입합니다.
     * 선택 영역이 없으면 현재 커서 위치에 삽입합니다.
     *
     * @param text 붙여넣을 텍스트
     *
     * 예시:
     * ```kotlin
     * // "Hello World"에서 [0, 5) 선택 후 "Hi" 붙여넣기 → "Hi World"
     * selectionManager.setSelection(paragraph, 0, 5)
     * selectionManager.pasteAtSelection("Hi")
     * println(paragraph.getText()) // "Hi World"
     * ```
     */
    fun pasteAtSelection(text: String)

    /**
     * 선택 영역에 서식 적용
     *
     * 선택된 텍스트의 서식을 변경합니다.
     * Run 분할/병합이 발생할 수 있습니다.
     *
     * TextEditorEngine.applyFormatToRange()를 호출하여 실제 서식 적용을 수행합니다.
     *
     * @param format 적용할 서식
     * @return 서식 적용 성공 여부 (선택 영역이 없으면 false)
     *
     * 예시:
     * ```kotlin
     * // "Hello World"에서 [0, 5) 선택 후 Bold 적용
     * selectionManager.setSelection(paragraph, 0, 5)
     * selectionManager.applyFormatToSelection(TextFormat(bold = true))
     * // → Run 분할: "Hello" (Bold) + " World" (Normal)
     * ```
     */
    fun applyFormatToSelection(format: TextFormat): Boolean

    /**
     * 현재 선택 영역의 화면 좌표 bounds 반환 (DOCUNOTE-33 Phase 2)
     *
     * 선택 영역의 문서 좌표(EMU) bounds를 반환합니다.
     * Context Menu 표시 위치 계산에 사용됩니다.
     *
     * Phase 2 MVP:
     * - 단일 Paragraph 선택만 지원
     * - Paragraph 전체 bounds 반환 (정확한 Run 레벨 bounds 아님)
     *
     * Phase 3+ 확장:
     * - 멀티 Paragraph 선택 지원
     * - Run 레벨 정밀 bounds 계산
     *
     * @return 선택 영역의 문서 좌표 bounds (EMU), 선택이 없으면 null
     *
     * 예시:
     * ```kotlin
     * // 선택 영역이 있을 때
     * selectionManager.setSelection(paragraph, 0, 5)
     * val bounds = selectionManager.getSelectionBounds()
     * // → RectEMU(left=..., top=..., right=..., bottom=...)
     *
     * // 선택 영역이 없을 때
     * val bounds = selectionManager.getSelectionBounds()
     * // → null
     * ```
     */
    fun getSelectionBounds(): com.starpiece.docunote.domain.layout.model.RectEMU?

    /**
     * 현재 선택 영역을 Selection 모델로 반환 (DOCUNOTE-35 Stage 5)
     *
     * Single 또는 Multi Selection을 반환합니다.
     * getSelection()과는 다르게 다중 Paragraph 선택도 지원합니다.
     *
     * @return 현재 Selection (Single 또는 Multi) 또는 null (선택 없음)
     *
     * Phase 3+에서는 Multi Selection도 반환할 수 있습니다.
     *
     * 예시:
     * ```kotlin
     * val selection = selectionManager.getSelectionV2()
     * when (selection) {
     *     is Selection.Single -> println("Single paragraph selection")
     *     is Selection.Multi -> println("Multi paragraph selection")
     *     null -> println("No selection")
     * }
     * ```
     */
    fun getSelectionV2(): SelectionModel?

    /**
     * 멀티 Paragraph 선택 설정 (DOCUNOTE-35 Stage 5)
     *
     * startParagraph의 startOffset에서 endParagraph의 endOffset까지
     * 여러 Paragraph에 걸친 선택을 설정합니다.
     *
     * Phase 3+ 확장 기능입니다.
     *
     * DOCUNOTE-35 Stage 12: positionCalculator 파라미터 추가
     * - calculateMultiRangeBounds()에서 viewport offset 적용 필요
     * - 기본값 null로 기존 호출부 호환성 유지
     *
     * @param startParagraph 선택 시작 Paragraph
     * @param startOffset 선택 시작 offset (startParagraph 기준)
     * @param endParagraph 선택 종료 Paragraph
     * @param endOffset 선택 종료 offset (endParagraph 기준)
     * @param documentParagraphs 문서의 모든 Paragraph 목록 (순서 확인용)
     * @param positionCalculator 좌표 변환기 (viewport offset 적용용, null이면 기본 변환만 수행)
     *
     * 예시:
     * ```kotlin
     * val para1 = document.sections[0].paragraphs[0]
     * val para2 = document.sections[0].paragraphs[1]
     * val allParagraphs = document.getAllParagraphs()
     *
     * // para1의 offset 5부터 para2의 offset 10까지 선택
     * selectionManager.setSelectionMulti(para1, 5, para2, 10, allParagraphs, positionCalculator)
     * ```
     */
    fun setSelectionMulti(
        startParagraph: Paragraph,
        startOffset: Int,
        endParagraph: Paragraph,
        endOffset: Int,
        documentParagraphs: List<Paragraph>,
        positionCalculator: com.starpiece.docunote.domain.layout.PositionCalculator? = null
    )

    /**
     * 멀티 Paragraph 선택 여부 확인 (DOCUNOTE-35 Stage 5)
     *
     * 현재 선택이 여러 Paragraph에 걸쳐있는지 확인합니다.
     *
     * @return 멀티 Paragraph 선택이 활성화되어 있으면 true
     *
     * 예시:
     * ```kotlin
     * if (selectionManager.isMultiParagraphSelection()) {
     *     println("Multiple paragraphs are selected")
     * }
     * ```
     */
    fun isMultiParagraphSelection(): Boolean

    /**
     * 선택된 Paragraph 목록 반환 (DOCUNOTE-35 Stage 5)
     *
     * 멀티 Paragraph 선택 시, 선택된 모든 Paragraph를 반환합니다.
     * 단일 선택 시, 선택된 Paragraph를 포함한 리스트를 반환합니다.
     *
     * @return 선택된 Paragraph 목록, 선택이 없으면 빈 리스트
     *
     * 예시:
     * ```kotlin
     * val selectedParagraphs = selectionManager.getSelectedParagraphs()
     * println("Selected ${selectedParagraphs.size} paragraphs")
     * ```
     */
    fun getSelectedParagraphs(): List<Paragraph>

    // ========== DOCUNOTE-35 Stage 6: 멀티 Paragraph 선택 편집 연산 ==========

    /**
     * 멀티 Paragraph 선택 삭제 (DOCUNOTE-35 Stage 6)
     *
     * 선택된 여러 Paragraph의 텍스트를 삭제하고 Paragraph를 병합합니다.
     *
     * 알고리즘:
     * 1. 시작 Paragraph: startOffset부터 끝까지 삭제
     * 2. 중간 Paragraphs: 전체 삭제 및 문서에서 제거
     * 3. 끝 Paragraph: 처음부터 endOffset까지 삭제
     * 4. 시작/끝 Paragraph 텍스트 병합
     *
     * 예시:
     * ```kotlin
     * // paragraph1: "Hello World", paragraph2: "Kotlin Test", paragraph3: "Android"
     * // 선택: paragraph1[5] ~ paragraph2[6]
     * selectionManager.setSelectionMulti(paragraph1, 5, paragraph2, 6, allParagraphs)
     * selectionManager.deleteMultiSelection()
     * // 결과: paragraph1만 남음 "HelloKotli", paragraph2/3 삭제
     * ```
     *
     * @return 삭제 성공 여부 (멀티 선택이 없으면 false)
     */
    fun deleteMultiSelection(): Boolean

    /**
     * 멀티 Paragraph 선택 복사 (DOCUNOTE-35 Stage 6)
     *
     * 선택된 여러 Paragraph의 텍스트를 추출하여 반환합니다.
     * 클립보드 관리는 호출자(ViewModel)가 담당합니다.
     *
     * 텍스트 형식:
     * - 각 Paragraph는 줄바꿈(\n)으로 구분됩니다
     * - 시작 Paragraph: startOffset부터 끝까지
     * - 중간 Paragraphs: 전체 텍스트
     * - 끝 Paragraph: 처음부터 endOffset까지
     *
     * 예시:
     * ```kotlin
     * // paragraph1: "Hello World", paragraph2: "Kotlin Test"
     * // 선택: paragraph1[6] ~ paragraph2[6]
     * selectionManager.setSelectionMulti(paragraph1, 6, paragraph2, 6, allParagraphs)
     * val copied = selectionManager.copyMultiSelection()
     * println(copied) // "World\nKotli"
     * ```
     *
     * @return 복사된 텍스트 또는 null (멀티 선택이 없음)
     */
    fun copyMultiSelection(): String?

    /**
     * 멀티 Paragraph 선택에 서식 적용 (DOCUNOTE-35 Stage 6)
     *
     * 선택된 모든 Paragraph의 선택 범위에 서식을 적용합니다.
     * Run 분할 및 병합이 자동으로 처리됩니다.
     *
     * 적용 범위:
     * - 시작 Paragraph: startOffset ~ 끝
     * - 중간 Paragraphs: 전체 (0 ~ end)
     * - 끝 Paragraph: 처음 ~ endOffset
     *
     * 예시:
     * ```kotlin
     * // paragraph1: "Hello World", paragraph2: "Kotlin Test"
     * // 선택: paragraph1[0] ~ paragraph2[11]
     * selectionManager.setSelectionMulti(paragraph1, 0, paragraph2, 11, allParagraphs)
     * selectionManager.applyFormatToMultiSelection(TextFormat(bold = true))
     * // 결과: 두 Paragraph 모두 Bold 적용
     * ```
     *
     * @param format 적용할 서식
     * @return 서식 적용 성공 여부 (멀티 선택이 없으면 false)
     */
    fun applyFormatToMultiSelection(format: TextFormat): Boolean

    /**
     * Single/Multi 통합 텍스트 추출 (DOCUNOTE-35 Stage 6)
     *
     * 현재 선택(Single 또는 Multi)의 텍스트를 반환합니다.
     * 단일 선택이면 copySelection()과 동일하고,
     * 멀티 선택이면 copyMultiSelection()과 동일합니다.
     *
     * @return 선택된 텍스트 또는 null (선택이 없음)
     */
    fun getSelectedTextV2(): String?
}
