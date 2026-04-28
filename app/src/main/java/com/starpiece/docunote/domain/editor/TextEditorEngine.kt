package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.common.input.KeyInput
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.TextAlignment
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.model.CursorDirection
import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.editor.model.DeleteDirection
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import kotlinx.coroutines.flow.StateFlow

/**
 * 텍스트 편집 엔진 인터페이스 (MVP Phase 1)
 *
 * 텍스트 편집의 핵심 로직을 담당하는 인터페이스입니다.
 * 키보드 입력을 Document 구조 변경으로 변환하고, 커서 위치를 관리합니다.
 *
 * MVP Phase 1 기능:
 * - 기본 텍스트 입력/삭제
 * - 커서 관리 (좌/우 이동)
 * - 간단한 서식 적용 (Bold, Italic, FontSize)
 * - 정렬 변경 (Left, Center, Right)
 * - 새 단락 생성 (Enter 키)
 *
 * Phase 2 추가:
 * - 텍스트 선택 (드래그, Shift+화살표)
 * - 복사/붙여넣기
 * - Undo/Redo (Command 패턴)
 * - Run 자동 분할 (서식 변경 시)
 * - 커서 위/아래 이동 (줄 단위)
 *
 * Phase 3 추가:
 * - 찾기/바꾸기
 * - 고급 단락 서식 (줄 간격, 들여쓰기)
 * - 글머리 기호, 번호 매기기
 *
 * 사용 예시:
 * ```kotlin
 * val textEditor = TextEditorEngineImpl(document, positionCalculator, layoutEngine)
 * textEditor.insertText("Hello")
 * textEditor.applyFormat(SimpleTextFormat(isBold = true))
 * textEditor.insertText(" World")
 * ```
 *
 * @see TextEditorEngineImpl
 * @see CursorManager
 * @see InputHandler
 */
interface TextEditorEngine {

    /**
     * 문서 mutation 발생 시점마다 1씩 증가하는 SSoT 버전 카운터 (DOCUNOTE-138, Planning P2).
     *
     * # 용도
     *
     * 자동 저장 트리거 — `EditorScreenHost` 가 본 [StateFlow] 를 collect 하여
     * 변경 감지 후 debounce 기반 저장 흐름을 구동한다.
     *
     * # SSoT 부착 근거
     *
     * 모든 텍스트 편집 mutation 이 [TextEditorEngine] 단일 진입점을 통과하므로
     * 단일 `bump()` hook 으로 모든 변경을 포착할 수 있다 (DRY).
     *
     * # 라이프사이클
     *
     * - [setDocument] (load 흐름) 호출 시 `0L` 로 초기화 → load 직후 자동 저장 회피
     * - 외부 모듈 (StrokeEngine 등) 이 Document 를 직접 수정한 후 [markModified] 호출 시 증가
     *
     * # 호환성
     *
     * 본 필드는 자동 저장 외 다른 용도로 의존하지 않을 것 — 의미는 "변경되었다" 만 표현하며
     * 절대값에 의미를 두지 않는다 (예: 마지막 저장 시점의 값과 비교하는 것은 비권장).
     */
    val documentVersion: StateFlow<Long>

    /**
     * 외부 모듈 (StrokeEngine, ShapeEngine, ImageEngine) 이 Document 를 직접 수정한 후
     * 자동 저장 트리거를 위해 호출 (DOCUNOTE-138, Planning P2).
     *
     * 본 메서드는 [documentVersion] 을 1 증가시키는 역할만 수행한다 (idempotent 아님).
     *
     * # 호출 위치 (현재 / 미래)
     *
     * - **현재**: 미사용 (텍스트 mutation 만 자동 저장 대상)
     * - **미래**: 손글씨 / 도형 / 이미지 mutation 후 호출 — 후속 이슈에서 부착 예정
     *
     * # SRP
     *
     * 외부 호출자는 자신이 Document 를 변경했음만 알린다. 어떤 변경인지 / 어디인지는
     * 본 메서드의 관심사가 아니다.
     */
    fun markModified()

    /**
     * 현재 커서 위치에 텍스트 삽입
     *
     * MVP Phase 1: 기본 삽입만 지원
     * - 현재 커서 위치의 Run에 텍스트 추가
     * - 커서를 삽입된 텍스트 뒤로 이동
     * - 레이아웃 무효화
     *
     * Phase 2 개선:
     * - 선택 영역이 있으면 선택 영역 삭제 후 삽입
     * - 서식이 다르면 Run 자동 분할
     *
     * @param text 삽입할 텍스트 (단일 문자 또는 여러 문자)
     *
     * 사용 예시:
     * ```kotlin
     * textEditor.insertText("Hello") // 5문자 삽입
     * textEditor.insertText("!")     // 1문자 추가
     * ```
     */
    fun insertText(text: String)

    /**
     * 텍스트 삭제
     *
     * MVP Phase 1: 단일 문자 삭제만 지원
     * - BACKWARD: 커서 앞 문자 삭제 (Backspace)
     * - FORWARD: 커서 뒤 문자 삭제 (Delete)
     *
     * Phase 2 개선:
     * - 선택 영역이 있으면 선택 영역 전체 삭제
     * - Paragraph 경계에서 이전/다음 Paragraph와 병합
     *
     * @param direction 삭제 방향 (기본값: BACKWARD)
     *
     * 사용 예시:
     * ```kotlin
     * textEditor.deleteText(DeleteDirection.BACKWARD) // Backspace
     * textEditor.deleteText(DeleteDirection.FORWARD)  // Delete
     * ```
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD)

    /**
     * 키 이벤트 처리 (Platform-independent)
     *
     * Domain layer에서 platform-independent [KeyInput]을 처리합니다.
     * Android KeyEvent → KeyInput 변환은 presentation layer에서 수행합니다.
     *
     * 처리하는 키 (MVP):
     * - ENTER: 새 단락 생성
     * - BACKSPACE: deleteText(BACKWARD)
     * - DELETE: deleteText(FORWARD)
     * - ARROW_LEFT: 커서 왼쪽 이동
     * - ARROW_RIGHT: 커서 오른쪽 이동
     *
     * Phase 2 추가:
     * - ARROW_UP/DOWN: 커서 위/아래 이동
     * - Modifier keys (Shift, Ctrl, Alt) 지원
     *
     * @param keyInput Domain-level key input (no Android Framework dependencies)
     * @return true: 처리됨, false: 처리 안 됨
     *
     * 사용 예시:
     * ```kotlin
     * override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
     *     val keyInput = event.toKeyInput()  // Presentation layer conversion
     *     if (textEditor.handleKeyInput(keyInput)) {
     *         return true
     *     }
     *     return super.onKeyDown(keyCode, event)
     * }
     * ```
     */
    fun handleKeyInput(keyInput: KeyInput): Boolean

    /**
     * Legacy key event handler (deprecated)
     *
     * @deprecated Use [handleKeyInput] instead
     * @param keyCode Android KeyEvent code
     * @return false (no direct mapping possible)
     */
    @Deprecated("Use handleKeyInput(KeyInput) instead")
    fun handleKeyEvent(keyCode: Int): Boolean

    /**
     * 커서 이동
     *
     * MVP Phase 1: LEFT/RIGHT만 지원 (문자 단위)
     * Phase 2: UP/DOWN 추가 (줄 단위), 단어 단위 점프
     *
     * @param direction 이동 방향
     *
     * 사용 예시:
     * ```kotlin
     * textEditor.moveCursor(CursorDirection.LEFT)  // 한 문자 왼쪽
     * textEditor.moveCursor(CursorDirection.RIGHT) // 한 문자 오른쪽
     * ```
     */
    fun moveCursor(direction: CursorDirection)

    /**
     * 커서 위치 직접 설정
     *
     * 화면 터치 시 PositionCalculator.hitTest() 결과로 커서 위치를 설정합니다.
     *
     * MVP Phase 1: Paragraph 시작점으로만 설정
     * Phase 2: Run 및 offset 정밀도 지원
     *
     * @param position PositionCalculator가 반환한 문서 위치
     *
     * 사용 예시:
     * ```kotlin
     * override fun onTouchEvent(event: MotionEvent): Boolean {
     *     val position = positionCalculator.hitTest(event.x, event.y)
     *     textEditor.setCursorPosition(position)
     *     return true
     * }
     * ```
     */
    fun setCursorPosition(position: DocumentPosition)

    /**
     * 현재 커서 위치 조회
     *
     * UI에서 커서를 렌더링하기 위해 현재 위치를 가져옵니다.
     *
     * @return 현재 커서 위치
     *
     * 사용 예시:
     * ```kotlin
     * val cursorPos = textEditor.getCursorPosition()
     * val cursorRect = cursorManager.getCursorRect(cursorPos)
     * canvas.drawRect(cursorRect, cursorPaint)
     * ```
     */
    fun getCursorPosition(): CursorPosition

    /**
     * 서식 적용
     *
     * MVP Phase 1: 다음 입력에만 적용
     * - 선택 영역 없음
     * - currentFormat만 변경
     *
     * Phase 2 개선:
     * - 선택 영역이 있으면 선택된 텍스트의 서식 변경
     * - Run 자동 분할
     *
     * @param format 적용할 서식
     *
     * 사용 예시:
     * ```kotlin
     * // Bold 적용
     * textEditor.applyFormat(SimpleTextFormat(isBold = true))
     *
     * // Bold + Large 적용
     * textEditor.applyFormat(SimpleTextFormat(
     *     isBold = true,
     *     fontSize = FontSize.LARGE
     * ))
     * ```
     */
    fun applyFormat(format: SimpleTextFormat)

    /**
     * 단락 정렬 변경
     *
     * MVP Phase 1: 현재 커서가 있는 Paragraph의 정렬만 변경
     * Phase 2: 선택된 여러 Paragraph에 일괄 적용
     *
     * @param alignment 정렬 방식
     *
     * 사용 예시:
     * ```kotlin
     * textEditor.applyAlignment(TextAlignment.CENTER) // 가운데 정렬
     * textEditor.applyAlignment(TextAlignment.RIGHT)  // 오른쪽 정렬
     * ```
     */
    fun applyAlignment(alignment: TextAlignment)

    /**
     * 새 단락 생성 (Enter 키 처리)
     *
     * MVP Phase 1: 기본 단락 분할
     * - 현재 Paragraph를 커서 위치에서 분할
     * - 새 Paragraph 생성 및 Section에 추가
     * - 커서를 새 Paragraph 시작으로 이동
     *
     * Phase 2 개선:
     * - 서식 상속 (ParagraphFormat 복사)
     * - 글머리 기호 자동 추가
     *
     * 사용 예시:
     * ```kotlin
     * // Enter 키 입력 시
     * textEditor.createNewParagraph()
     * ```
     */
    fun createNewParagraph()

    /**
     * 현재 커서 위치에 수동 Page Break 삽입 (DOCUNOTE-119)
     *
     * Paragraph 구조를 조작하여 "여기서부터 새 페이지"를 표현한다.
     * 레이아웃 상의 페이지 전환은 LayoutEngine의 pageBreakBefore 해석으로 이루어진다.
     *
     * 동작 시나리오:
     *  - 커서가 Paragraph 중간/끝: createNewParagraph() 후 새 Paragraph의
     *    format.pageBreakBefore를 true로 설정. 커서는 새 Paragraph 시작.
     *  - 커서가 Paragraph 맨 앞(offset == 0): 분할 없이 현재 Paragraph의
     *    pageBreakBefore만 true로 토글. 커서 위치 불변.
     *  - 빈 문서 (Section에 단일 빈 Paragraph): 아무 작업 없이 반환.
     *
     * **선택 영역 삭제는 호출자(ParagraphViewModel) 책임이다.**
     * 이 메서드는 현재 커서만을 사용한다.
     *
     * 레이아웃 무효화: 영향받는 모든 Paragraph에 대해 invalidate 호출.
     * 실제 페이지 재계산은 호출자가 layoutEngine.calculateLayout(document)으로 수행.
     *
     * @see com.starpiece.docunote.domain.document.model.ParagraphFormat.pageBreakBefore
     * @see createNewParagraph
     */
    fun insertPageBreak()

    /**
     * 현재 Document 반환
     *
     * EditorViewModel이 최신 Document 상태를 가져오기 위해 사용합니다.
     * TextEditorEngine이 Document를 수정한 후, ViewModel은 이 메서드를 호출하여
     * 최신 Document 객체를 가져와 StateFlow를 업데이트합니다.
     *
     * MVP Phase 1: Document 동기화를 위한 기본 구현
     * Phase 2: Callback 기반 변경 알림 시스템으로 개선
     *
     * @return 현재 편집 중인 Document 객체
     *
     * 사용 예시:
     * ```kotlin
     * // ViewModel에서 Document 동기화
     * textEditorEngine.insertText("Hello")
     * _document.value = textEditorEngine.getDocument()
     * layoutEngine.calculateLayout(_document.value)
     * ```
     */
    fun getDocument(): Document

    /**
     * 선택 영역 삭제
     *
     * Phase 2 추가 기능:
     * Paragraph offset 기반으로 지정된 범위의 텍스트를 삭제합니다.
     * Run 분할 및 병합이 자동으로 처리됩니다.
     *
     * 알고리즘:
     * 1. Paragraph offset → (Run, Run offset) 매핑
     * 2. Run 분할 (필요 시)
     * 3. 텍스트 삭제
     * 4. Run 병합 (서식 동일 시)
     *
     * @param paragraph 대상 Paragraph
     * @param startOffset 시작 offset (0-based, inclusive)
     * @param endOffset 종료 offset (0-based, exclusive)
     *
     * 사용 예시:
     * ```kotlin
     * // "Hello World"에서 [0, 5) 삭제 → " World"
     * textEditorEngine.deleteRange(paragraph, 0, 5)
     * ```
     */
    fun deleteRange(paragraph: Paragraph, startOffset: Int, endOffset: Int)

    /**
     * 선택 영역에 서식 적용
     *
     * Phase 2 추가 기능:
     * Paragraph offset 기반으로 지정된 범위에 서식을 적용합니다.
     * Run 분할 및 병합이 자동으로 처리됩니다.
     *
     * 알고리즘:
     * 1. Paragraph offset → (Run, Run offset) 매핑
     * 2. Run 분할 (시작/종료 경계)
     * 3. 서식 적용
     * 4. Run 병합 (서식 동일 시)
     *
     * @param paragraph 대상 Paragraph
     * @param startOffset 시작 offset (0-based, inclusive)
     * @param endOffset 종료 offset (0-based, exclusive)
     * @param format 적용할 서식
     *
     * 사용 예시:
     * ```kotlin
     * // "Hello World"에서 [0, 5)에 Bold 적용
     * textEditorEngine.applyFormatToRange(
     *     paragraph, 0, 5,
     *     TextFormat(bold = true)
     * )
     * // → Run 분할: "Hello" (Bold) + " World" (Normal)
     * ```
     */
    fun applyFormatToRange(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int,
        format: TextFormat
    )
}
