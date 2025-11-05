# Docunote 텍스트 편집 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-TEXT-MVP-001
**버전**: v0.1 (MVP Phase 1 간소화 버전)
**작성일**: 2025-10-07
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.2, 8.1.2)
- MVP 로드맵 v0.1 (섹션 3.2.3)
- 레이아웃 모듈 LLD v0.1-MVP
- 문서 관리 모듈 LLD v0.1-MVP

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (기본 텍스트 입력/편집만) |

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 텍스트 편집 모듈의 간소화된 설계를 다룹니다.

**MVP 철학**: "복잡한 고급 편집 기능보다 기본 텍스트 입력이 정확하게 동작하는 것이 먼저다"

#### 포함 기능 (MVP Phase 1)

✅ **기본 텍스트 입력**
- 키보드 입력 처리
- IME (Input Method Editor) 연동 (한글, 영어)
- 기본 텍스트 삽입

✅ **커서 관리**
- 커서 위치 표시
- 커서 이동 (좌, 우, 위, 아래)
- 커서 깜빡임 애니메이션

✅ **기본 편집**
- 텍스트 삽입 (커서 위치)
- 텍스트 삭제 (Backspace, Delete)
- Enter 키 (새 단락 생성)

✅ **간단한 서식 (3가지 속성만)**
- Bold (굵게)
- Italic (기울임)
- Font Size (폰트 크기: Small 12pt, Normal 14pt, Large 18pt)

✅ **기본 정렬 (3가지만)**
- Left (왼쪽 정렬)
- Center (가운데 정렬)
- Right (오른쪽 정렬)

✅ **Document 모델 연동**
- Paragraph 생성/수정
- Run 생성/수정
- 서식 정보 동기화

#### 제외 기능 (Phase 2-3에서 추가)

❌ **고급 서식**
- 밑줄, 취소선
- 텍스트 색상, 하이라이트
- 폰트 패밀리 선택
- 위첨자/아래첨자

❌ **고급 편집**
- 텍스트 선택 (드래그)
- 복사/붙여넣기
- 실행 취소/다시 실행
- 찾기/바꾸기

❌ **고급 단락 서식**
- 줄 간격 조절
- 들여쓰기 (왼쪽, 오른쪽, 첫 줄)
- 글머리 기호, 번호 매기기
- 양쪽 정렬

❌ **기타**
- 맞춤법 검사
- 자동 완성
- 텍스트 예측

### 1.2 책임 범위

**텍스트 편집 모듈의 핵심 책임**:

1. **텍스트 입력 처리**: 키보드 입력을 Document 모델에 반영
2. **커서 관리**: 커서 위치 추적 및 표시
3. **기본 편집 작업**: 삽입, 삭제, 새 단락 생성
4. **간단한 서식 적용**: Bold, Italic, Font Size 변경
5. **Document 업데이트**: Paragraph 및 Run 생성/수정

**텍스트 편집 모듈이 하지 않는 것**:

- ❌ 파일 저장/로드 (Document Management Module 책임)
- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 텍스트 렌더링 (Rendering Module 책임)
- ❌ UI 표시 (UI Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    UI[UI Module] -->|키 이벤트| TE[Text Editor Module]
    UI -->|화면 터치| PC[PositionCalculator<br/>Layout Module]

    PC -->|문서 위치| TE

    TE -->|Document 수정| DOC[Document 객체<br/>Document Management]

    DOC -->|레이아웃 무효화| LE[LayoutEngine<br/>Layout Module]

    LE -->|렌더링 요청| RE[Rendering Module]

    style TE fill:#e1f5ff
    style DOC fill:#fff4e1
```

**의존성 방향**: UI → Text Editor → Document → Layout → Rendering

### 1.4 확장 계획

**Phase 2에서 추가될 기능**:
- 텍스트 선택 (드래그)
- 복사/붙여넣기
- 실행 취소/다시 실행 (Command Pattern)
- 추가 서식 (밑줄, 색상)

**Phase 3에서 추가될 기능**:
- 고급 단락 서식 (줄 간격, 들여쓰기)
- 글머리 기호, 번호 매기기
- 찾기/바꾸기
- 맞춤법 검사

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    class TextEditorEngine {
        -document: Document
        -positionCalculator: PositionCalculator
        -layoutEngine: LayoutEngine
        -cursorPosition: CursorPosition
        -currentFormat: SimpleTextFormat
        +insertText(text: String)
        +deleteText(direction: DeleteDirection)
        +handleKeyEvent(keyCode: Int): Boolean
        +moveCursor(direction: CursorDirection)
        +setCursorPosition(position: DocumentPosition)
        +getCursorPosition(): CursorPosition
        +applyFormat(format: SimpleTextFormat)
        +applyAlignment(alignment: TextAlignment)
        +createNewParagraph()
        -getCurrentParagraph(): Paragraph
        -getCurrentRun(): Run
        -splitRun(run: Run, offset: Int): Pair~Run, Run~
    }

    class CursorManager {
        -cursorPosition: CursorPosition
        -isVisible: Boolean
        -blinkJob: Job?
        +showCursor()
        +hideCursor()
        +updatePosition(position: CursorPosition)
        +startBlinking()
        +stopBlinking()
        +getCursorRect(): RectF
    }

    class InputHandler {
        -textEditorEngine: TextEditorEngine
        -imeComposingText: String
        +handleKeyEvent(event: KeyEvent): Boolean
        +handleCharacterInput(char: Char)
        +handleIMEInput(text: String)
        +handleBackspace()
        +handleDelete()
        +handleEnter()
        +handleArrowKeys(direction: CursorDirection)
    }

    class SimpleTextFormat {
        +isBold: Boolean
        +isItalic: Boolean
        +fontSize: FontSize
    }

    class FontSize {
        <<enumeration>>
        SMALL
        NORMAL
        LARGE
        +toPoints(): Float
    }

    class TextAlignment {
        <<enumeration>>
        LEFT
        CENTER
        RIGHT
    }

    class CursorPosition {
        +section: Section
        +paragraph: Paragraph
        +run: Run?
        +offset: Int
    }

    class DeleteDirection {
        <<enumeration>>
        BACKWARD
        FORWARD
    }

    class CursorDirection {
        <<enumeration>>
        LEFT
        RIGHT
        UP
        DOWN
    }

    %% Relationships
    TextEditorEngine --> CursorManager
    TextEditorEngine --> SimpleTextFormat
    TextEditorEngine --> CursorPosition
    InputHandler --> TextEditorEngine

    CursorManager --> CursorPosition

    SimpleTextFormat --> FontSize
    TextEditorEngine ..> TextAlignment
    TextEditorEngine ..> DeleteDirection
    TextEditorEngine ..> CursorDirection
```

### 2.2 주요 클래스 관계

**TextEditorEngine**:
- 핵심 책임: 텍스트 편집 로직의 중심
- 상태: 현재 Document, 커서 위치, 현재 서식
- 의존성: PositionCalculator (좌표 변환), LayoutEngine (레이아웃 무효화)

**CursorManager**:
- 핵심 책임: 커서 표시 및 깜빡임 관리
- 상태: 커서 위치, 가시성, 깜빡임 상태
- 독립성: 커서 표시만 담당, 편집 로직에는 관여하지 않음

**InputHandler**:
- 핵심 책임: 키보드/IME 입력을 TextEditorEngine으로 전달
- 상태: IME 조합 중인 텍스트
- 역할: UI Layer와 편집 로직 사이의 어댑터

---

## 3. 클래스 상세 설계

### 3.1 TextEditorEngine

#### 3.1.1 책임

**핵심 책임**: 텍스트 편집의 모든 로직을 담당하는 중심 엔진

**왜 필요한가?**
- 키보드 입력을 Document 구조 변경으로 변환
- 커서 위치를 추적하고 편집 작업에 반영
- Run 단위 서식을 관리하고 적용
- Document 변경 시 레이아웃 무효화 트리거

#### 3.1.2 인터페이스

```kotlin
/**
 * 텍스트 편집 엔진 (MVP Phase 1)
 * MVP: 기본 입력/편집, 간단한 서식만 지원
 * Phase 2: 선택, 복사/붙여넣기, Undo/Redo 추가
 */
interface TextEditorEngine {
    /**
     * 현재 커서 위치에 텍스트 삽입
     *
     * 용도: 키보드 입력 처리
     *
     * @param text 삽입할 텍스트 (단일 문자 또는 여러 문자)
     *
     * MVP 동작:
     * 1. 현재 커서 위치의 Run 가져오기
     * 2. Run에 텍스트 삽입
     * 3. 커서 위치를 삽입된 텍스트 뒤로 이동
     * 4. 레이아웃 무효화
     *
     * Phase 2+: 선택 영역이 있으면 대체
     */
    fun insertText(text: String)

    /**
     * 텍스트 삭제
     *
     * 용도: Backspace/Delete 키 처리
     *
     * @param direction 삭제 방향 (BACKWARD: Backspace, FORWARD: Delete)
     *
     * MVP 동작:
     * 1. 방향에 따라 삭제할 문자 위치 결정
     * 2. Run에서 해당 문자 삭제
     * 3. Run이 비면 Run 제거
     * 4. Paragraph가 비면 빈 Run 생성 (최소 1개 유지)
     * 5. 레이아웃 무효화
     *
     * Phase 2+: 선택 영역이 있으면 전체 삭제
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD)

    /**
     * 키 이벤트 처리
     *
     * 용도: 특수 키 (Enter, Backspace, 화살표) 처리
     *
     * @param keyCode Android KeyEvent 코드
     * @return true: 처리됨, false: 처리 안 됨
     *
     * 처리하는 키:
     * - KEYCODE_ENTER: 새 단락 생성
     * - KEYCODE_DEL (Backspace): deleteText(BACKWARD)
     * - KEYCODE_FORWARD_DEL (Delete): deleteText(FORWARD)
     * - 화살표 키: 커서 이동
     */
    fun handleKeyEvent(keyCode: Int): Boolean

    /**
     * 커서 이동
     *
     * 용도: 화살표 키, 마우스 클릭 시 커서 위치 변경
     *
     * @param direction 이동 방향
     *
     * MVP: 좌/우만 지원 (문자 단위)
     * Phase 2: 위/아래 지원 (줄 단위), 단어 단위 점프
     */
    fun moveCursor(direction: CursorDirection)

    /**
     * 커서 위치 직접 설정
     *
     * 용도: 화면 터치 시 PositionCalculator.hitTest() 결과로 설정
     *
     * @param position PositionCalculator가 반환한 문서 위치
     *
     * MVP: Paragraph 시작점으로만 설정 가능
     * Phase 2: Run, offset 정밀도 지원
     */
    fun setCursorPosition(position: DocumentPosition)

    /**
     * 현재 커서 위치 조회
     *
     * 용도: UI에서 커서 표시 위치 계산
     *
     * @return 현재 커서 위치 (Section, Paragraph, Run, offset)
     */
    fun getCursorPosition(): CursorPosition

    /**
     * 서식 적용
     *
     * 용도: 사용자가 Bold/Italic/FontSize 버튼 클릭
     *
     * @param format 적용할 서식
     *
     * MVP 동작:
     * 1. 선택 영역 없음: 다음 입력에 적용될 서식으로 저장
     * 2. Phase 2: 선택 영역 있음: 해당 Run들의 서식 변경
     *
     * Phase 2+: 선택 영역에 서식 적용, Run 분할
     */
    fun applyFormat(format: SimpleTextFormat)

    /**
     * 단락 정렬 변경
     *
     * 용도: 사용자가 정렬 버튼 (좌/중/우) 클릭
     *
     * @param alignment 정렬 방식
     *
     * MVP 동작:
     * 1. 현재 커서가 있는 Paragraph의 ParagraphFormat 수정
     * 2. 레이아웃 무효화
     *
     * Phase 2: 선택된 여러 Paragraph에 일괄 적용
     */
    fun applyAlignment(alignment: TextAlignment)

    /**
     * 새 단락 생성
     *
     * 용도: Enter 키 처리
     *
     * MVP 동작:
     * 1. 현재 Paragraph를 커서 위치에서 분할
     * 2. 새 Paragraph 생성
     * 3. 분할된 내용을 새 Paragraph로 이동
     * 4. Section에 새 Paragraph 추가
     * 5. 커서를 새 Paragraph 시작으로 이동
     * 6. 레이아웃 무효화
     *
     * Phase 2+: 서식 상속, 글머리 기호 자동 추가
     */
    fun createNewParagraph()
}
```

#### 3.1.3 구현 클래스

```kotlin
/**
 * TextEditorEngine 기본 구현 (MVP Phase 1)
 */
class TextEditorEngineImpl(
    private val document: Document,
    private val positionCalculator: PositionCalculator,
    private val layoutEngine: LayoutEngine
) : TextEditorEngine {

    // 현재 커서 위치
    private var cursorPosition: CursorPosition = CursorPosition(
        section = document.sections.first(),
        paragraph = document.sections.first().paragraphs.first(),
        run = document.sections.first().paragraphs.first().runs.firstOrNull(),
        offset = 0
    )

    // 다음 입력에 적용될 서식 (MVP: 선택 영역 없으므로 이것만 사용)
    private var currentFormat: SimpleTextFormat = SimpleTextFormat()

    override fun insertText(text: String) {
        // 1. 현재 Run 가져오기
        val currentRun = getCurrentRun()

        // 2. Run에 텍스트 삽입
        currentRun.insertText(cursorPosition.offset, text)

        // 3. 커서 위치 갱신 (삽입된 텍스트 뒤로)
        cursorPosition = cursorPosition.copy(
            offset = cursorPosition.offset + text.length
        )

        // 4. 레이아웃 무효화
        layoutEngine.invalidate(cursorPosition.paragraph)
    }

    override fun deleteText(direction: DeleteDirection) {
        when (direction) {
            DeleteDirection.BACKWARD -> deleteBackward()
            DeleteDirection.FORWARD -> deleteForward()
        }
    }

    private fun deleteBackward() {
        // Backspace 동작
        if (cursorPosition.offset == 0) {
            // 단락 시작: 이전 단락과 병합 (MVP에서는 미구현)
            // Phase 2에서 구현
            return
        }

        val currentRun = getCurrentRun()

        // 1문자 삭제
        currentRun.deleteText(cursorPosition.offset - 1, cursorPosition.offset)

        // 커서 위치 갱신
        cursorPosition = cursorPosition.copy(
            offset = cursorPosition.offset - 1
        )

        // 레이아웃 무효화
        layoutEngine.invalidate(cursorPosition.paragraph)
    }

    private fun deleteForward() {
        // Delete 키 동작
        val currentRun = getCurrentRun()

        if (cursorPosition.offset >= currentRun.text.length) {
            // 단락 끝: 다음 단락과 병합 (MVP에서는 미구현)
            return
        }

        // 1문자 삭제
        currentRun.deleteText(cursorPosition.offset, cursorPosition.offset + 1)

        // 커서 위치는 그대로 (offset 변경 없음)

        // 레이아웃 무효화
        layoutEngine.invalidate(cursorPosition.paragraph)
    }

    override fun handleKeyEvent(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_ENTER -> {
                createNewParagraph()
                true
            }
            KeyEvent.KEYCODE_DEL -> {
                deleteText(DeleteDirection.BACKWARD)
                true
            }
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                deleteText(DeleteDirection.FORWARD)
                true
            }
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                moveCursor(CursorDirection.LEFT)
                true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                moveCursor(CursorDirection.RIGHT)
                true
            }
            // MVP: UP/DOWN은 Phase 2에서 구현
            else -> false
        }
    }

    override fun moveCursor(direction: CursorDirection) {
        when (direction) {
            CursorDirection.LEFT -> moveCursorLeft()
            CursorDirection.RIGHT -> moveCursorRight()
            // MVP: UP/DOWN은 Phase 2에서
            else -> { /* 미구현 */ }
        }
    }

    private fun moveCursorLeft() {
        if (cursorPosition.offset > 0) {
            // 현재 Run 내에서 왼쪽으로
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset - 1
            )
        } else {
            // Run 시작: 이전 Run으로 이동 (MVP: 미구현)
            // Phase 2에서 구현
        }
    }

    private fun moveCursorRight() {
        val currentRun = getCurrentRun()

        if (cursorPosition.offset < currentRun.text.length) {
            // 현재 Run 내에서 오른쪽으로
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset + 1
            )
        } else {
            // Run 끝: 다음 Run으로 이동 (MVP: 미구현)
            // Phase 2에서 구현
        }
    }

    override fun setCursorPosition(position: DocumentPosition) {
        // PositionCalculator.hitTest() 결과를 커서 위치로 설정
        cursorPosition = CursorPosition(
            section = position.section,
            paragraph = position.paragraph,
            run = position.run,
            offset = position.offset
        )
    }

    override fun getCursorPosition(): CursorPosition {
        return cursorPosition
    }

    override fun applyFormat(format: SimpleTextFormat) {
        // MVP: 다음 입력에 적용될 서식만 변경
        currentFormat = format

        // Phase 2: 선택 영역이 있으면 해당 Run들의 서식 변경
        //   - Run 분할 (서식이 다른 부분)
        //   - 새 Run 생성 또는 기존 Run 서식 수정
    }

    override fun applyAlignment(alignment: TextAlignment) {
        // 현재 Paragraph의 정렬 변경
        val currentParagraph = cursorPosition.paragraph

        currentParagraph.format = currentParagraph.format.copy(
            alignment = alignment
        )

        // 레이아웃 무효화
        layoutEngine.invalidate(currentParagraph)
    }

    override fun createNewParagraph() {
        val currentParagraph = cursorPosition.paragraph
        val currentRun = getCurrentRun()
        val currentSection = cursorPosition.section

        // 1. 현재 Run을 커서 위치에서 분할
        val (leftRun, rightRun) = if (cursorPosition.offset > 0 &&
                                      cursorPosition.offset < currentRun.text.length) {
            // 중간에서 분할
            val left = Run(
                text = currentRun.text.substring(0, cursorPosition.offset),
                format = currentRun.format.copy()
            )
            val right = Run(
                text = currentRun.text.substring(cursorPosition.offset),
                format = currentRun.format.copy()
            )
            Pair(left, right)
        } else if (cursorPosition.offset == 0) {
            // 시작점: 오른쪽만
            Pair(Run(text = ""), currentRun)
        } else {
            // 끝점: 왼쪽만
            Pair(currentRun, Run(text = ""))
        }

        // 2. 새 Paragraph 생성
        val newParagraph = Paragraph(
            format = currentParagraph.format.copy() // 서식 상속
        )
        newParagraph.addElement(rightRun)

        // 3. 현재 Paragraph를 leftRun으로 업데이트
        currentParagraph.removeElement(currentRun)
        currentParagraph.addElement(leftRun)

        // 4. Section에 새 Paragraph 추가
        val currentIndex = currentSection.paragraphs.indexOf(currentParagraph)
        currentSection.addParagraph(newParagraph, currentIndex + 1)

        // 5. 커서를 새 Paragraph 시작으로 이동
        cursorPosition = CursorPosition(
            section = currentSection,
            paragraph = newParagraph,
            run = rightRun,
            offset = 0
        )

        // 6. 레이아웃 무효화 (두 Paragraph 모두)
        layoutEngine.invalidate(currentParagraph)
        layoutEngine.invalidate(newParagraph)
    }

    // --- Private Helper Methods ---

    /**
     * 현재 커서 위치의 Paragraph 반환
     */
    private fun getCurrentParagraph(): Paragraph {
        return cursorPosition.paragraph
    }

    /**
     * 현재 커서 위치의 Run 반환
     */
    private fun getCurrentRun(): Run {
        return cursorPosition.run ?: run {
            // Run이 없으면 새로 생성
            val newRun = Run(text = "", format = convertToTextFormat(currentFormat))
            cursorPosition.paragraph.addElement(newRun)
            cursorPosition = cursorPosition.copy(run = newRun)
            newRun
        }
    }

    /**
     * SimpleTextFormat을 TextFormat으로 변환
     */
    private fun convertToTextFormat(simpleFormat: SimpleTextFormat): TextFormat {
        return TextFormat(
            bold = simpleFormat.isBold,
            italic = simpleFormat.isItalic,
            fontSize = (simpleFormat.fontSize.toPoints() * 2).toInt() // half-points
        )
    }
}
```

---

### 3.2 CursorManager

#### 3.2.1 책임

**핵심 책임**: 커서 표시 및 깜빡임 애니메이션 관리

**왜 필요한가?**
- 사용자에게 현재 입력 위치를 명확히 보여줌
- 커서 깜빡임으로 입력 가능 상태임을 표시
- 편집 로직과 UI 표시 로직을 분리

#### 3.2.2 인터페이스 및 구현

```kotlin
/**
 * 커서 표시 및 애니메이션 관리
 * MVP: 기본 깜빡임만
 * Phase 2: 선택 영역 핸들 표시 추가
 */
class CursorManager {

    // 현재 커서 위치
    private var cursorPosition: CursorPosition? = null

    // 커서 가시성
    private var isVisible: Boolean = true

    // 깜빡임 애니메이션 Job
    private var blinkJob: Job? = null

    // 깜빡임 주기 (밀리초)
    private val blinkIntervalMs: Long = 500L

    /**
     * 커서 표시
     */
    fun showCursor() {
        isVisible = true
        startBlinking()
    }

    /**
     * 커서 숨김
     */
    fun hideCursor() {
        isVisible = false
        stopBlinking()
    }

    /**
     * 커서 위치 업데이트
     *
     * @param position 새 커서 위치
     */
    fun updatePosition(position: CursorPosition) {
        cursorPosition = position
        isVisible = true // 위치 변경 시 즉시 표시
        restartBlinking()
    }

    /**
     * 깜빡임 시작
     */
    fun startBlinking() {
        stopBlinking() // 기존 Job 정리

        blinkJob = CoroutineScope(Dispatchers.Main).launch {
            while (isActive) {
                delay(blinkIntervalMs)
                isVisible = !isVisible
                // 렌더링 트리거 (UI Module에 알림)
                notifyRenderNeeded()
            }
        }
    }

    /**
     * 깜빡임 중지
     */
    fun stopBlinking() {
        blinkJob?.cancel()
        blinkJob = null
    }

    /**
     * 깜빡임 재시작 (위치 변경 시)
     */
    private fun restartBlinking() {
        stopBlinking()
        isVisible = true
        startBlinking()
    }

    /**
     * 커서 렌더링을 위한 화면 좌표 사각형 반환
     *
     * @return 커서 표시 위치 (화면 좌표)
     */
    fun getCursorRect(
        positionCalculator: PositionCalculator,
        layoutEngine: LayoutEngine
    ): RectF? {
        val pos = cursorPosition ?: return null

        // 1. Paragraph 경계 가져오기
        val paragraphBounds = layoutEngine.getParagraphBounds(pos.paragraph)

        // 2. MVP: Paragraph 시작점에 커서 표시
        //    Phase 2: Run 및 offset 정밀도 지원
        val cursorX_EMU = paragraphBounds.left
        val cursorY_EMU = paragraphBounds.top

        // 3. EMU → 화면 픽셀 변환
        val screenCoord = positionCalculator.documentToScreenPixel(cursorX_EMU, cursorY_EMU)

        // 4. 커서 사각형 반환 (1px 너비, 줄 높이)
        val cursorHeight = CoordinateSystem.emuToPixel(
            paragraphBounds.height,
            positionCalculator.screenDensity
        )

        return RectF(
            screenCoord.x,
            screenCoord.y,
            screenCoord.x + 2f, // 2px 너비
            screenCoord.y + cursorHeight
        )
    }

    /**
     * 커서가 현재 표시 상태인지 확인
     */
    fun isCurrentlyVisible(): Boolean = isVisible

    /**
     * 렌더링 필요 알림 (UI Module에 콜백)
     */
    private fun notifyRenderNeeded() {
        // UI Module에 렌더링 요청
        // MVP: 전체 화면 다시 그리기
        // Phase 3: 커서 영역만 부분 갱신
    }
}
```

---

### 3.3 InputHandler

#### 3.3.1 책임

**핵심 책임**: 키보드 및 IME 입력을 TextEditorEngine으로 전달

**왜 필요한가?**
- Android 입력 시스템(KeyEvent, IME)과 편집 로직 분리
- IME 조합 중인 텍스트 처리 (한글 입력)
- 입력 이벤트를 적절한 편집 작업으로 매핑

#### 3.3.2 구현

```kotlin
/**
 * 키보드 및 IME 입력 처리기
 * MVP: 기본 키 입력만
 * Phase 2: Ctrl+C/V, Shift+화살표 (선택) 추가
 */
class InputHandler(
    private val textEditorEngine: TextEditorEngine
) {

    // IME 조합 중인 텍스트 (한글 입력 시)
    private var imeComposingText: String = ""

    /**
     * KeyEvent 처리
     *
     * @param event Android KeyEvent
     * @return true: 처리됨, false: 처리 안 됨
     */
    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) {
            return false // UP 이벤트는 무시
        }

        // 특수 키 처리
        if (textEditorEngine.handleKeyEvent(event.keyCode)) {
            return true
        }

        // 일반 문자 입력
        val unicodeChar = event.unicodeChar
        if (unicodeChar != 0) {
            val char = unicodeChar.toChar()
            handleCharacterInput(char)
            return true
        }

        return false
    }

    /**
     * 단일 문자 입력
     *
     * @param char 입력할 문자
     */
    fun handleCharacterInput(char: Char) {
        textEditorEngine.insertText(char.toString())
    }

    /**
     * IME 입력 (한글, 중국어 등)
     *
     * @param text IME에서 확정된 텍스트
     *
     * Android InputConnection.commitText() 호출 시
     */
    fun handleIMEInput(text: String) {
        // IME 조합 완료 → 확정된 텍스트 삽입
        imeComposingText = ""
        textEditorEngine.insertText(text)
    }

    /**
     * IME 조합 중인 텍스트 업데이트
     *
     * @param composing 조합 중인 텍스트 (예: "ㄱ", "가")
     *
     * Android InputConnection.setComposingText() 호출 시
     *
     * MVP: 조합 텍스트 표시 미구현 (확정된 텍스트만 삽입)
     * Phase 2: 조합 중인 텍스트 미리보기 표시
     */
    fun handleIMEComposing(composing: String) {
        imeComposingText = composing
        // MVP: 아무 동작 안 함 (확정 시에만 삽입)
        // Phase 2: 미리보기 표시 (회색 텍스트)
    }

    /**
     * Backspace 키 처리
     */
    fun handleBackspace() {
        textEditorEngine.deleteText(DeleteDirection.BACKWARD)
    }

    /**
     * Delete 키 처리
     */
    fun handleDelete() {
        textEditorEngine.deleteText(DeleteDirection.FORWARD)
    }

    /**
     * Enter 키 처리
     */
    fun handleEnter() {
        textEditorEngine.createNewParagraph()
    }

    /**
     * 화살표 키 처리
     *
     * @param direction 이동 방향
     */
    fun handleArrowKeys(direction: CursorDirection) {
        textEditorEngine.moveCursor(direction)
    }
}
```

---

### 3.4 SimpleTextFormat (간소화된 서식)

#### 3.4.1 데이터 구조

```kotlin
/**
 * 간소화된 텍스트 서식 (MVP Phase 1)
 * Phase 2: 색상, 밑줄 스타일 추가
 */
data class SimpleTextFormat(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val fontSize: FontSize = FontSize.NORMAL
) {
    /**
     * 서식 병합 (새 서식으로 일부 속성 덮어쓰기)
     */
    fun merge(other: SimpleTextFormat): SimpleTextFormat {
        return SimpleTextFormat(
            isBold = other.isBold,
            isItalic = other.isItalic,
            fontSize = other.fontSize
        )
    }
}

/**
 * 폰트 크기 (MVP: 3가지만)
 * Phase 2: 더 많은 크기 옵션 추가
 */
enum class FontSize {
    SMALL,   // 12pt
    NORMAL,  // 14pt
    LARGE;   // 18pt

    /**
     * 포인트 단위 크기 반환
     */
    fun toPoints(): Float {
        return when (this) {
            SMALL -> 12f
            NORMAL -> 14f
            LARGE -> 18f
        }
    }

    companion object {
        /**
         * 포인트 값으로 가장 가까운 FontSize 찾기
         */
        fun fromPoints(points: Float): FontSize {
            return when {
                points <= 13f -> SMALL
                points <= 16f -> NORMAL
                else -> LARGE
            }
        }
    }
}

/**
 * 텍스트 정렬 (MVP: 3가지만)
 * Phase 2: JUSTIFY (양쪽 정렬) 추가
 */
enum class TextAlignment {
    LEFT,       // 왼쪽 정렬
    CENTER,     // 가운데 정렬
    RIGHT       // 오른쪽 정렬
}
```

---

### 3.5 기타 데이터 클래스

```kotlin
/**
 * 커서 위치 정보
 */
data class CursorPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,
    val offset: Int  // Run 내 문자 오프셋 (0-based)
)

/**
 * 삭제 방향
 */
enum class DeleteDirection {
    BACKWARD,  // Backspace (이전 문자 삭제)
    FORWARD    // Delete (다음 문자 삭제)
}

/**
 * 커서 이동 방향
 */
enum class CursorDirection {
    LEFT,   // 왼쪽 (이전 문자)
    RIGHT,  // 오른쪽 (다음 문자)
    UP,     // 위 (이전 줄) - MVP: 미구현
    DOWN    // 아래 (다음 줄) - MVP: 미구현
}
```

---

## 4. 시퀀스 다이어그램

### 4.1 텍스트 입력 플로우

```mermaid
sequenceDiagram
    participant User
    participant UI as UI Module
    participant IH as InputHandler
    participant TE as TextEditorEngine
    participant DOC as Document
    participant LE as LayoutEngine

    User->>UI: 키보드 입력 "H"
    UI->>IH: handleKeyEvent(KeyEvent)
    IH->>IH: unicodeChar = 'H'
    IH->>TE: insertText("H")
    activate TE

    TE->>TE: getCurrentRun()
    TE->>DOC: run.insertText(offset, "H")
    DOC->>DOC: text = "...H..."

    TE->>TE: cursorPosition.offset++
    TE->>LE: invalidate(paragraph)
    Note over LE: layoutValid = false

    deactivate TE
    TE-->>UI: 렌더링 요청
    UI->>UI: redraw()
```

### 4.2 서식 적용 플로우

```mermaid
sequenceDiagram
    participant User
    participant UI as UI Module
    participant TE as TextEditorEngine
    participant CM as CursorManager

    User->>UI: Bold 버튼 클릭
    UI->>TE: applyFormat(SimpleTextFormat(isBold=true))
    activate TE

    Note over TE: MVP: 다음 입력에만 적용<br/>(선택 영역 없음)

    TE->>TE: currentFormat = SimpleTextFormat(isBold=true)

    deactivate TE
    TE-->>UI: 서식 변경 완료

    User->>UI: 텍스트 입력 "World"
    UI->>TE: insertText("World")
    activate TE

    TE->>TE: getCurrentRun()
    Note over TE: 현재 Run의 서식이<br/>currentFormat과 다름

    TE->>TE: splitRun() 또는 새 Run 생성
    TE->>TE: 새 Run에 "World" 삽입
    TE->>TE: 새 Run의 format = currentFormat

    deactivate TE
```

### 4.3 Enter 키 (새 단락 생성) 플로우

```mermaid
sequenceDiagram
    participant User
    participant UI as UI Module
    participant IH as InputHandler
    participant TE as TextEditorEngine
    participant DOC as Document
    participant LE as LayoutEngine

    User->>UI: Enter 키 입력
    UI->>IH: handleKeyEvent(KEYCODE_ENTER)
    IH->>TE: createNewParagraph()
    activate TE

    TE->>TE: getCurrentRun()
    TE->>TE: splitRun(offset)
    Note over TE: 현재 Run을<br/>커서 위치에서 분할

    TE->>DOC: newParagraph = Paragraph()
    TE->>DOC: newParagraph.addElement(rightRun)

    TE->>DOC: currentParagraph.removeElement(oldRun)
    TE->>DOC: currentParagraph.addElement(leftRun)

    TE->>DOC: section.addParagraph(newParagraph)

    TE->>TE: cursorPosition = CursorPosition(newParagraph, ...)

    TE->>LE: invalidate(currentParagraph)
    TE->>LE: invalidate(newParagraph)

    deactivate TE
    TE-->>UI: 렌더링 요청
```

### 4.4 커서 표시 및 깜빡임 플로우

```mermaid
sequenceDiagram
    participant TE as TextEditorEngine
    participant CM as CursorManager
    participant UI as UI Module

    TE->>CM: updatePosition(newPosition)
    activate CM

    CM->>CM: cursorPosition = newPosition
    CM->>CM: isVisible = true
    CM->>CM: restartBlinking()

    loop 깜빡임 (500ms 주기)
        CM->>CM: isVisible = !isVisible
        CM->>UI: notifyRenderNeeded()
        UI->>UI: redraw()
        Note over UI: 커서 영역만 다시 그리기<br/>(Phase 3 최적화)
    end

    deactivate CM
```

---

## 5. 상호작용 시나리오

### 5.1 시나리오 1: 기본 텍스트 입력

**사용자 동작**:
```
1. 화면을 터치하여 커서 위치 설정
2. 키보드로 "Hello"를 입력
```

**시스템 동작**:

1. **터치 처리** (UI Module → PositionCalculator):
   ```kotlin
   val screenX = 150f, screenY = 200f
   val position = positionCalculator.hitTest(screenX, screenY)
   // position = DocumentPosition(section1, paragraph1, run1, offset=0)
   ```

2. **커서 위치 설정** (UI → TextEditorEngine):
   ```kotlin
   textEditorEngine.setCursorPosition(position)
   cursorManager.updatePosition(cursorPosition)
   ```

3. **텍스트 입력** (각 문자마다):
   ```kotlin
   // "H"
   textEditorEngine.insertText("H")
   // run1.text = "H", cursorPosition.offset = 1

   // "e"
   textEditorEngine.insertText("e")
   // run1.text = "He", cursorPosition.offset = 2

   // ... (반복)

   // 최종: run1.text = "Hello", cursorPosition.offset = 5
   ```

4. **레이아웃 재계산** (각 입력마다):
   ```kotlin
   layoutEngine.invalidate(paragraph1)
   layoutEngine.calculateLayout(document)
   ```

5. **렌더링**:
   ```
   UI Module이 TextRenderer를 호출하여 화면 갱신
   ```

---

### 5.2 시나리오 2: 서식 변경 (Bold 적용)

**사용자 동작**:
```
1. "Hello" 입력 후 커서는 "Hello|" 위치
2. Bold 버튼 클릭
3. " World"를 입력
```

**시스템 동작**:

1. **서식 적용** (UI → TextEditorEngine):
   ```kotlin
   val boldFormat = SimpleTextFormat(isBold = true, fontSize = FontSize.NORMAL)
   textEditorEngine.applyFormat(boldFormat)
   // currentFormat = boldFormat
   ```

2. **공백 입력**:
   ```kotlin
   textEditorEngine.insertText(" ")
   // run1.text = "Hello "
   // currentFormat이 isBold=true이지만 run1은 isBold=false
   // → 서식이 다르므로 새 Run 필요 (Phase 2에서 자동 분할)
   // MVP: 간단하게 처리 (새 Run 생성 안 함)
   ```

3. **"World" 입력**:
   ```kotlin
   // MVP 간소화: 동일 Run에 계속 추가
   // Phase 2: 새 Run(isBold=true) 생성하여 "World" 추가
   textEditorEngine.insertText("World")
   ```

**MVP 제약**:
- 선택 영역이 없으므로 기존 텍스트 서식 변경 불가
- 다음 입력에만 서식 적용 (하지만 Run 분할 미구현)
- **Phase 2에서 개선**: Run 자동 분할, 선택 영역 서식 적용

---

### 5.3 시나리오 3: Enter 키로 새 단락 생성

**사용자 동작**:
```
1. "Hello World"가 입력된 상태
2. "Hello" 뒤에 커서 위치 ("Hello| World")
3. Enter 키 입력
```

**시스템 동작**:

1. **현재 상태**:
   ```
   Paragraph1:
     Run1: "Hello World" (offset = 5)
   ```

2. **Enter 키 처리**:
   ```kotlin
   textEditorEngine.createNewParagraph()
   ```

3. **Run 분할**:
   ```kotlin
   // Run1을 offset=5에서 분할
   leftRun = Run(text = "Hello")
   rightRun = Run(text = " World")
   ```

4. **새 Paragraph 생성**:
   ```kotlin
   newParagraph = Paragraph()
   newParagraph.addElement(rightRun)
   ```

5. **현재 Paragraph 업데이트**:
   ```kotlin
   paragraph1.removeElement(run1)
   paragraph1.addElement(leftRun)
   ```

6. **Section에 추가**:
   ```kotlin
   section.addParagraph(newParagraph, index=1)
   ```

7. **결과 구조**:
   ```
   Section:
     Paragraph1:
       Run: "Hello"
     Paragraph2:
       Run: " World"

   커서 위치: Paragraph2, offset=0
   ```

---

## 6. ViewModel 통합

### 6.1 TextEditorViewModel

**역할**: UI와 TextEditorEngine 사이의 중개자

```kotlin
/**
 * 텍스트 편집 ViewModel (MVP Phase 1)
 */
class TextEditorViewModel(
    private val document: Document,
    private val textEditorEngine: TextEditorEngine,
    private val cursorManager: CursorManager
) : ViewModel() {

    // 현재 커서 위치 (UI 표시용)
    private val _cursorPosition = MutableStateFlow<CursorPosition?>(null)
    val cursorPosition: StateFlow<CursorPosition?> = _cursorPosition.asStateFlow()

    // 현재 서식 (도구 모음 UI 업데이트용)
    private val _currentFormat = MutableStateFlow(SimpleTextFormat())
    val currentFormat: StateFlow<SimpleTextFormat> = _currentFormat.asStateFlow()

    // 렌더링 필요 트리거
    private val _renderTrigger = MutableSharedFlow<Unit>()
    val renderTrigger: SharedFlow<Unit> = _renderTrigger.asSharedFlow()

    init {
        // 커서 깜빡임 시작
        cursorManager.showCursor()
    }

    /**
     * 텍스트 입력
     */
    fun insertText(text: String) {
        viewModelScope.launch {
            textEditorEngine.insertText(text)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 텍스트 삭제
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD) {
        viewModelScope.launch {
            textEditorEngine.deleteText(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 키 이벤트 처리
     */
    fun handleKeyEvent(keyCode: Int): Boolean {
        return textEditorEngine.handleKeyEvent(keyCode).also { handled ->
            if (handled) {
                viewModelScope.launch {
                    updateCursorPosition()
                    triggerRender()
                }
            }
        }
    }

    /**
     * 커서 이동
     */
    fun moveCursor(direction: CursorDirection) {
        viewModelScope.launch {
            textEditorEngine.moveCursor(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 화면 터치로 커서 위치 설정
     */
    fun setCursorByScreenTouch(screenX: Float, screenY: Float, positionCalculator: PositionCalculator) {
        viewModelScope.launch {
            val position = positionCalculator.hitTest(screenX, screenY)
            textEditorEngine.setCursorPosition(position)
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 서식 적용
     */
    fun applyFormat(format: SimpleTextFormat) {
        viewModelScope.launch {
            textEditorEngine.applyFormat(format)
            _currentFormat.value = format
            // MVP: 다음 입력에만 적용되므로 렌더링 불필요
        }
    }

    /**
     * 정렬 변경
     */
    fun applyAlignment(alignment: TextAlignment) {
        viewModelScope.launch {
            textEditorEngine.applyAlignment(alignment)
            triggerRender()
        }
    }

    /**
     * 새 단락 생성
     */
    fun createNewParagraph() {
        viewModelScope.launch {
            textEditorEngine.createNewParagraph()
            updateCursorPosition()
            triggerRender()
        }
    }

    /**
     * 현재 커서 위치 업데이트
     */
    private fun updateCursorPosition() {
        val position = textEditorEngine.getCursorPosition()
        _cursorPosition.value = position
        cursorManager.updatePosition(position)
    }

    /**
     * 렌더링 트리거
     */
    private suspend fun triggerRender() {
        _renderTrigger.emit(Unit)
    }

    override fun onCleared() {
        super.onCleared()
        cursorManager.stopBlinking()
    }
}
```

---

## 7. 테스트 계획

### 7.1 단위 테스트

#### 7.1.1 TextEditorEngine 테스트

```kotlin
class TextEditorEngineTest {

    private lateinit var document: Document
    private lateinit var textEditorEngine: TextEditorEngine
    private lateinit var layoutEngine: LayoutEngine
    private lateinit var positionCalculator: PositionCalculator

    @Before
    fun setup() {
        document = createTestDocument()
        layoutEngine = mockk<LayoutEngine>(relaxed = true)
        positionCalculator = mockk<PositionCalculator>()
        textEditorEngine = TextEditorEngineImpl(document, positionCalculator, layoutEngine)
    }

    @Test
    fun `insertText should add text to current run`() {
        // Given
        val initialText = "Hello"
        val paragraph = document.sections.first().paragraphs.first()
        val run = paragraph.runs.first()
        run.text = initialText

        // When
        textEditorEngine.insertText(" World")

        // Then
        assertEquals("Hello World", run.text)
        verify { layoutEngine.invalidate(paragraph) }
    }

    @Test
    fun `deleteText backward should remove previous character`() {
        // Given
        val run = getCurrentRun()
        run.text = "Hello"
        setCursorOffset(5) // 끝에 커서

        // When
        textEditorEngine.deleteText(DeleteDirection.BACKWARD)

        // Then
        assertEquals("Hell", run.text)
    }

    @Test
    fun `createNewParagraph should split paragraph at cursor`() {
        // Given
        val section = document.sections.first()
        val paragraph1 = section.paragraphs.first()
        val run = paragraph1.runs.first()
        run.text = "HelloWorld"
        setCursorOffset(5) // "Hello|World"

        // When
        textEditorEngine.createNewParagraph()

        // Then
        assertEquals(2, section.paragraphs.size)
        assertEquals("Hello", section.paragraphs[0].runs.first().text)
        assertEquals("World", section.paragraphs[1].runs.first().text)
    }

    @Test
    fun `applyFormat should update currentFormat`() {
        // Given
        val boldFormat = SimpleTextFormat(isBold = true)

        // When
        textEditorEngine.applyFormat(boldFormat)

        // Then
        // MVP: 다음 입력에 적용될 서식만 변경
        // Phase 2: 실제 Run 서식 변경 테스트
    }

    @Test
    fun `applyAlignment should update paragraph format`() {
        // Given
        val paragraph = document.sections.first().paragraphs.first()

        // When
        textEditorEngine.applyAlignment(TextAlignment.CENTER)

        // Then
        assertEquals(TextAlignment.CENTER, paragraph.format.alignment)
        verify { layoutEngine.invalidate(paragraph) }
    }

    private fun createTestDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        return document
    }

    private fun getCurrentRun(): Run {
        return document.sections.first().paragraphs.first().runs.first()
    }

    private fun setCursorOffset(offset: Int) {
        val position = CursorPosition(
            section = document.sections.first(),
            paragraph = document.sections.first().paragraphs.first(),
            run = getCurrentRun(),
            offset = offset
        )
        textEditorEngine.setCursorPosition(DocumentPosition(
            position.section, position.paragraph, position.run, position.offset
        ))
    }
}
```

#### 7.1.2 CursorManager 테스트

```kotlin
class CursorManagerTest {

    private lateinit var cursorManager: CursorManager

    @Before
    fun setup() {
        cursorManager = CursorManager()
    }

    @Test
    fun `showCursor should start blinking`() = runTest {
        // When
        cursorManager.showCursor()

        // Then
        assertTrue(cursorManager.isCurrentlyVisible())
    }

    @Test
    fun `hideCursor should stop blinking`() {
        // Given
        cursorManager.showCursor()

        // When
        cursorManager.hideCursor()

        // Then
        assertFalse(cursorManager.isCurrentlyVisible())
    }

    @Test
    fun `updatePosition should reset visibility`() {
        // Given
        cursorManager.showCursor()
        // 깜빡임으로 숨겨진 상태라고 가정

        // When
        val position = CursorPosition(mockk(), mockk(), mockk(), 0)
        cursorManager.updatePosition(position)

        // Then
        assertTrue(cursorManager.isCurrentlyVisible())
    }
}
```

### 7.2 통합 테스트

```kotlin
class TextEditorIntegrationTest {

    @Test
    fun `full text editing workflow`() {
        // Given: 문서 및 모듈 초기화
        val document = createTestDocument()
        val layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        val positionCalculator = PositionCalculatorImpl(
            document = document,
            layoutEngine = layoutEngine,
            screenDensity = 320f
        )

        val textEditorEngine = TextEditorEngineImpl(
            document, positionCalculator, layoutEngine
        )

        // When: 텍스트 입력 시퀀스
        textEditorEngine.insertText("Hello")
        textEditorEngine.insertText(" ")
        textEditorEngine.insertText("World")

        // Then: Document 구조 확인
        val paragraph = document.sections.first().paragraphs.first()
        assertEquals("Hello World", paragraph.getText())

        // When: Enter로 새 단락
        textEditorEngine.createNewParagraph()

        // Then: 2개 단락 생성
        assertEquals(2, document.sections.first().paragraphs.size)
    }
}
```

### 7.3 테스트 커버리지 목표

**MVP Phase 1 목표**: 70% 이상

| 클래스 | 목표 커버리지 | 우선순위 |
|--------|-------------|---------|
| `TextEditorEngine` | 80% | 최고 |
| `CursorManager` | 75% | 높음 |
| `InputHandler` | 70% | 높음 |
| `SimpleTextFormat` | 90% | 중간 |
| 데이터 클래스 | 50% | 낮음 |

**Phase 2-3 목표**: 85% 이상

---

## 8. MVP 제약사항 및 향후 확장

### 8.1 현재 제외된 기능

#### 8.1.1 텍스트 선택

**제외 내용**:
- 드래그로 텍스트 선택
- 선택 영역 표시 (하이라이트)
- 선택 핸들 (시작/끝)

**MVP 동작**:
- 선택 기능 없음
- 커서만 표시

**Phase 2 추가 계획**:
```kotlin
// Phase 2: 선택 영역 지원
data class TextSelection(
    val start: CursorPosition,
    val end: CursorPosition
) {
    fun isEmpty(): Boolean = start == end
    fun getRuns(): List<Run> { /* ... */ }
}

interface TextEditorEngine {
    fun setSelection(start: DocumentPosition, end: DocumentPosition)
    fun getSelection(): TextSelection?
    fun clearSelection()
}
```

#### 8.1.2 복사/붙여넣기

**제외 내용**:
- Ctrl+C (복사)
- Ctrl+V (붙여넣기)
- Ctrl+X (잘라내기)
- 클립보드 관리

**MVP 동작**:
- 복사/붙여넣기 미지원

**Phase 2 추가 계획**:
```kotlin
// Phase 2: 클립보드 지원
interface TextEditorEngine {
    fun copyToClipboard()
    fun pasteFromClipboard()
    fun cutToClipboard()
}
```

#### 8.1.3 실행 취소/다시 실행

**제외 내용**:
- Undo (Ctrl+Z)
- Redo (Ctrl+Shift+Z)
- 변경 히스토리 관리

**MVP 동작**:
- Undo/Redo 미지원

**Phase 2 추가 계획**:
```kotlin
// Phase 2: Command Pattern 기반 Undo/Redo
sealed interface TextEditCommand {
    fun execute()
    fun undo()
}

class InsertTextCommand(
    val position: CursorPosition,
    val text: String
) : TextEditCommand {
    override fun execute() { /* ... */ }
    override fun undo() { /* ... */ }
}

interface TextEditorEngine {
    fun undo()
    fun redo()
    fun canUndo(): Boolean
    fun canRedo(): Boolean
}
```

### 8.2 리팩토링 예상 부분

#### 8.2.1 Run 자동 분할

**현재 (MVP)**:
```kotlin
// 서식이 다른 텍스트를 동일 Run에 추가
fun insertText(text: String) {
    currentRun.insertText(offset, text)
    // 서식 차이 무시
}
```

**Phase 2 리팩토링**:
```kotlin
// 서식이 다르면 Run 자동 분할
fun insertText(text: String) {
    val currentRun = getCurrentRun()

    if (currentRun.format != currentFormat) {
        // Run 분할
        val (leftRun, rightRun) = currentRun.split(cursorPosition.offset)

        // 새 Run 생성 (currentFormat 적용)
        val newRun = Run(text = text, format = currentFormat)

        // Paragraph에 추가
        paragraph.replaceRun(currentRun, listOf(leftRun, newRun, rightRun))
    } else {
        currentRun.insertText(offset, text)
    }
}
```

#### 8.2.2 인터페이스 확장

**현재 (MVP)**:
```kotlin
interface TextEditorEngine {
    fun insertText(text: String)
    fun deleteText(direction: DeleteDirection)
    fun handleKeyEvent(keyCode: Int): Boolean
    // ... (기본 메서드만)
}
```

**Phase 2-3 확장**:
```kotlin
interface TextEditorEngine {
    // 기존 메서드
    fun insertText(text: String)
    fun deleteText(direction: DeleteDirection)
    fun handleKeyEvent(keyCode: Int): Boolean

    // Phase 2 추가
    fun setSelection(start: DocumentPosition, end: DocumentPosition)
    fun getSelection(): TextSelection?
    fun clearSelection()
    fun copyToClipboard()
    fun pasteFromClipboard()
    fun cutToClipboard()
    fun undo()
    fun redo()

    // Phase 3 추가
    fun findText(query: String): List<TextRange>
    fun replaceText(query: String, replacement: String)
    fun applyStyle(style: ParagraphStyle)  // 글머리 기호, 들여쓰기 등
}
```

### 8.3 확장 우선순위

**Phase 2 (손글씨 추가 시)**:
1. ✅ 텍스트 선택 (드래그)
2. ✅ 복사/붙여넣기
3. ✅ 실행 취소/다시 실행
4. ✅ Run 자동 분할 (서식 변경 시)

**Phase 3 (전체 기능 완성)**:
1. ✅ 고급 단락 서식 (줄 간격, 들여쓰기)
2. ✅ 글머리 기호, 번호 매기기
3. ✅ 찾기/바꾸기
4. ✅ 맞춤법 검사
5. ✅ 120Hz 최적화

---

## 9. 구현 가이드

### 9.1 구현 순서 (Day 2-5)

#### Day 2: 핵심 클래스 구현
- [ ] `SimpleTextFormat`, `FontSize`, `TextAlignment` 데이터 클래스
- [ ] `CursorPosition`, `DeleteDirection`, `CursorDirection` 데이터 클래스
- [ ] `TextEditorEngine` 인터페이스 정의
- [ ] `TextEditorEngineImpl` 기본 골격

#### Day 3: 기본 편집 기능
- [ ] `insertText()` 구현
- [ ] `deleteText()` 구현 (BACKWARD, FORWARD)
- [ ] `handleKeyEvent()` 구현 (Enter, Backspace, Delete, 화살표)
- [ ] `getCurrentRun()`, `getCurrentParagraph()` 헬퍼 메서드

#### Day 4: 커서 및 서식
- [ ] `CursorManager` 구현 (깜빡임 애니메이션)
- [ ] `moveCursor()` 구현 (LEFT, RIGHT)
- [ ] `applyFormat()` 구현
- [ ] `applyAlignment()` 구현
- [ ] `createNewParagraph()` 구현

#### Day 5: 통합 및 테스트
- [ ] `InputHandler` 구현
- [ ] `TextEditorViewModel` 구현
- [ ] UI 연동 테스트
- [ ] 단위 테스트 작성 (70% 커버리지 달성)

### 9.2 주요 구현 주의사항

#### 9.2.1 커서 위치 추적

**주의점**: 커서 위치는 항상 유효한 상태를 유지해야 함

```kotlin
// ✅ 올바른 방법: 커서 위치 검증
private fun validateCursorPosition() {
    val run = cursorPosition.run ?: return

    // offset이 범위를 벗어나지 않도록
    if (cursorPosition.offset < 0) {
        cursorPosition = cursorPosition.copy(offset = 0)
    }
    if (cursorPosition.offset > run.text.length) {
        cursorPosition = cursorPosition.copy(offset = run.text.length)
    }
}
```

#### 9.2.2 레이아웃 무효화 타이밍

**주의점**: Document 변경 후 즉시 레이아웃 무효화

```kotlin
// ✅ 올바른 순서
fun insertText(text: String) {
    // 1. Document 수정
    currentRun.insertText(offset, text)

    // 2. 커서 위치 갱신
    cursorPosition = cursorPosition.copy(offset = offset + text.length)

    // 3. 레이아웃 무효화 (중요!)
    layoutEngine.invalidate(cursorPosition.paragraph)
}

// ❌ 잘못된 방법: 레이아웃 무효화 누락
fun insertText(text: String) {
    currentRun.insertText(offset, text)
    cursorPosition = cursorPosition.copy(offset = offset + text.length)
    // layoutEngine.invalidate() 호출 없음 → 화면이 갱신되지 않음
}
```

#### 9.2.3 빈 Run/Paragraph 처리

**주의점**: Paragraph는 최소 1개의 Run을 가져야 함

```kotlin
// ✅ 올바른 방법: 빈 Run 생성
private fun ensureRunExists(paragraph: Paragraph) {
    if (paragraph.runs.isEmpty()) {
        val emptyRun = Run(text = "", format = TextFormat())
        paragraph.addElement(emptyRun)
    }
}
```

### 9.3 Kotlin 코드 예시

#### 9.3.1 TextEditorEngine 사용 예시

```kotlin
// UI Module에서 사용
class DocumentEditorView(
    private val textEditorEngine: TextEditorEngine,
    private val inputHandler: InputHandler
) : View(context) {

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // 특수 키 처리
        if (inputHandler.handleKeyEvent(event)) {
            invalidate() // 화면 다시 그리기
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // 화면 터치로 커서 위치 설정
                val position = positionCalculator.hitTest(event.x, event.y)
                textEditorEngine.setCursorPosition(position)
                invalidate()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
```

---

## 10. 부록

### 10.1 용어 정리

| 용어 | 정의 |
|------|------|
| **Run** | 동일한 서식을 가진 텍스트 조각 (.docx의 `<w:r>`) |
| **Paragraph** | 단락 단위 (.docx의 `<w:p>`) |
| **Section** | 페이지 설정 단위 (.docx의 `<w:sect>`) |
| **Cursor** | 현재 입력 위치를 나타내는 표시 |
| **IME** | Input Method Editor (한글, 중국어 등 입력기) |
| **Offset** | Run 내 문자 위치 (0-based index) |
| **Hit Test** | 화면 좌표로 문서 요소 찾기 |

### 10.2 참고 문서

- **HLD 0.11 섹션 3.2.2**: 텍스트 편집 모듈 개요
- **HLD 0.11 섹션 8.1.2**: TextEditorEngine 인터페이스
- **MVP 로드맵 v0.1 섹션 3.2.3**: 텍스트 편집 모듈 MVP 범위
- **레이아웃 모듈 LLD v0.1-MVP**: PositionCalculator 인터페이스
- **문서 관리 모듈 LLD v0.1-MVP**: Document, Paragraph, Run 도메인 모델

---

## 부록 B: MVP vs 완전 버전 비교

| 기능 | MVP Phase 1 | Phase 2 | Phase 3 (완전 버전) |
|------|-----------|---------|------------------|
| **텍스트 입력** | 기본 입력 | 동일 | IME 최적화 |
| **커서 관리** | 기본 커서 | 동일 | 애니메이션 개선 |
| **편집 기능** | 삽입, 삭제 | 선택, 복사/붙여넣기 | 찾기/바꾸기 |
| **서식** | Bold, Italic, FontSize | 색상, 밑줄 | 전체 서식 |
| **정렬** | 좌/중/우 | 동일 | 양쪽 정렬 |
| **Undo/Redo** | 미지원 | 지원 | 지원 |
| **Run 분할** | 미지원 | 자동 분할 | 자동 분할 |
| **성능** | 작은 문서 (<100 단락) | 중간 문서 (<500 단락) | 대형 문서 (1000+ 단락) |

---

**문서 종료**
