# Docunote 텍스트 편집 모듈 LLD - MVP Phase 1 (실제 구현 반영)

## 문서 정보

**문서 번호**: DOC-LLD-TEXT-MVP-002
**버전**: v0.2 (MVP Phase 1 실제 구현 반영)
**작성일**: 2025-10-14
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.2, 8.1.2)
- MVP 로드맵 v0.1 (섹션 3.2.3)
- LLD v0.1-MVP (이전 버전)
- 실제 구현 코드 (app/src/main/java/com/starpiece/docunote/domain/editor/)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (기본 텍스트 입력/편집만) |
| 0.2 | 2025-10-14 | 실제 구현 반영: **Phase 1.5 리팩토링**, Font Family 기능, Command 패턴, TextFormatter 추가 |

---

## v0.2 주요 변경 사항

### 1. Phase 1.5 리팩토링 (Paragraph 기반 커서 시스템)

**목표**: Run 경계 편집의 복잡성 제거, 코드 단순화 (52-53% 코드 감소)

**변경 내용**:
- `CursorPosition`에서 `run` 필드 제거
- `offset`의 의미 변경: Run 내 offset → Paragraph 전체 offset
- `Paragraph.mapToRun()` / `mapFromRun()` 유틸리티 메서드로 내부 변환
- 커서 이동, 삽입, 삭제 로직이 Paragraph offset 기반으로 단순화

**효과**:
- `moveCursorLeft()`: 38줄 → 18줄 (52% 감소)
- `moveCursorRight()`: 43줄 → 20줄 (53% 감소)
- Run 경계가 완전히 투명해짐 (편집 로직에서 Run 추적 불필요)

### 2. Font Family 기능 추가

**변경 내용**:
- `SimpleTextFormat`에 `fontFamily: FontFamily` 필드 추가
- `FontFamily` enum: SANS_SERIF, SERIF, MONOSPACE
- `toTextFormat()` / `fromTextFormat()` 메서드에 fontFamily 변환 로직 추가

### 3. Run 자동 분할 및 병합

**구현 완료**:
- 서식이 다르면 Run 자동 분할 (`insertText()`)
- 인접한 같은 서식 Run 자동 병합 (`mergeAdjacentRunsWithSameFormat()`)
- Run 경계 편집 시 자동 처리 (사용자 불필요)

### 4. Command 패턴 기반 구조 추가

**Phase 2 준비**:
- `EditorCommand` 인터페이스 정의
- `CommandManager` 구현 (히스토리 관리)
- 구체적 Command 클래스: `InsertTextCommand`, `DeleteTextCommand`, `FormatCommand`, `CreateParagraphCommand`, `CompositeCommand`
- MVP에서는 구조만 정의, Phase 2에서 완전 구현

### 5. TextFormatter 유틸리티 추가

**새 클래스**:
- Run 및 Paragraph 서식 적용 유틸리티
- 서식 토글, 병합 가능 여부 확인, Run 분할 등
- TextEditorEngine의 서식 관련 작업 위임

### 6. Underline 기능 추가

**구현 완료**:
- `SimpleTextFormat`에 `isUnderline` 필드 추가
- Bold, Italic, Underline 3가지 기본 서식 지원

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 텍스트 편집 모듈의 **실제 구현**을 반영한 설계입니다.

**MVP 철학**: "복잡한 고급 편집 기능보다 기본 텍스트 입력이 정확하게 동작하는 것이 먼저다"

#### 포함 기능 (MVP Phase 1 - 실제 구현됨)

✅ **기본 텍스트 입력**
- 키보드 입력 처리
- IME (Input Method Editor) 연동 (한글, 영어)
- 기본 텍스트 삽입

✅ **커서 관리**
- 커서 위치 표시 (Paragraph 기반)
- 커서 이동 (좌, 우, Paragraph 간)
- 커서 깜빡임 애니메이션

✅ **기본 편집**
- 텍스트 삽입 (커서 위치)
- 텍스트 삭제 (Backspace, Delete)
- Enter 키 (새 단락 생성)
- Paragraph 병합 (Backspace/Delete 시)

✅ **간단한 서식 (5가지 속성)**
- Bold (굵게)
- Italic (기울임)
- Underline (밑줄)
- Font Size (폰트 크기: Small 12pt, Normal 14pt, Large 18pt)
- Font Family (폰트 패밀리: Sans Serif, Serif, Monospace)

✅ **기본 정렬 (3가지)**
- Left (왼쪽 정렬)
- Center (가운데 정렬)
- Right (오른쪽 정렬)

✅ **Document 모델 연동**
- Paragraph 생성/수정/병합
- Run 생성/수정/분할/병합
- 서식 정보 동기화

✅ **Run 자동 관리**
- 서식 변경 시 Run 자동 분할
- 인접한 같은 서식 Run 자동 병합

#### 제외 기능 (Phase 2-3에서 추가)

❌ **고급 서식**
- 텍스트 색상, 하이라이트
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
2. **커서 관리**: 커서 위치 추적 및 표시 (Paragraph 기반)
3. **기본 편집 작업**: 삽입, 삭제, 새 단락 생성
4. **Run 자동 관리**: 서식 변경 시 Run 분할, 인접 Run 자동 병합
5. **간단한 서식 적용**: Bold, Italic, Underline, Font Size, Font Family 변경
6. **Document 업데이트**: Paragraph 및 Run 생성/수정

**텍스트 편집 모듈이 하지 않는 것**:

- ❌ 파일 저장/로드 (Document Management Module 책임)
- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 텍스트 렌더링 (Rendering Module 책임)
- ❌ UI 표시 (UI Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    UI[UI Module] -->|키 이벤트| IH[InputHandler]
    UI -->|화면 터치| PC[PositionCalculator<br/>Layout Module]

    PC -->|DocumentPosition| TE[TextEditorEngine]
    IH -->|편집 명령| TE

    TE -->|Document 수정| DOC[Document 객체<br/>Document Management]
    TE -.->|Phase 2| CMD[CommandManager<br/>Undo/Redo]

    DOC -->|레이아웃 무효화| LE[LayoutEngine<br/>Layout Module]

    LE -->|렌더링 요청| RE[Rendering Module]

    TE -->|커서 위치| CM[CursorManager]
    CM -->|커서 렌더링 정보| UI

    style TE fill:#e1f5ff
    style DOC fill:#fff4e1
    style CMD fill:#ffe1e1,stroke-dasharray: 5 5
```

**의존성 방향**: UI → InputHandler → TextEditorEngine → Document → Layout → Rendering

**Phase 1.5 특징**: Run 경계가 TextEditorEngine 내부에 완전히 숨겨짐 (Paragraph 기반 인터페이스)

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    class TextEditorEngine {
        <<interface>>
        +insertText(text: String)
        +deleteText(direction: DeleteDirection)
        +handleKeyEvent(keyCode: Int): Boolean
        +moveCursor(direction: CursorDirection)
        +setCursorPosition(position: DocumentPosition)
        +getCursorPosition(): CursorPosition
        +applyFormat(format: SimpleTextFormat)
        +applyAlignment(alignment: TextAlignment)
        +createNewParagraph()
        +getDocument(): Document
    }

    class TextEditorEngineImpl {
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
        +getDocument(): Document
        +setDocument(newDocument: Document)
        -deleteBackward()
        -deleteForward()
        -moveCursorLeft()
        -moveCursorRight()
        -getCurrentRun(): Run
        -getCurrentParagraph(): Paragraph
        -mergeAdjacentRunsWithSameFormat(paragraph: Paragraph)
    }

    class CursorManager {
        -cursorPosition: CursorPosition?
        -isVisible: Boolean
        -blinkJob: Job?
        -blinkIntervalMs: Long
        -renderCallback: (() -> Unit)?
        +showCursor()
        +hideCursor()
        +updatePosition(position: CursorPosition)
        +getPosition(): CursorPosition?
        +startBlinking()
        +stopBlinking()
        +getCursorRect(positionCalculator, layoutEngine): RectF?
        +isCurrentlyVisible(): Boolean
        +setRenderCallback(callback: () -> Unit)
        +release()
    }

    class InputHandler {
        -textEditorEngine: TextEditorEngine
        -imeComposingText: String
        +handleKeyEvent(event: KeyEvent): Boolean
        +handleCharacterInput(char: Char)
        +handleIMEInput(text: String)
        +handleIMEComposing(composing: String)
        +handleBackspace()
        +handleDelete()
        +handleEnter()
        +handleArrowKeys(direction: CursorDirection)
        +getComposingText(): String
        +finishComposing()
    }

    class TextFormatter {
        +applyRunFormat(run: Run, format: SimpleTextFormat)
        +applyRunFormatBatch(runs: List~Run~, format: SimpleTextFormat)
        +applyParagraphAlignment(paragraph: Paragraph, alignment: TextAlignment)
        +applyParagraphAlignmentBatch(paragraphs: List~Paragraph~, alignment: TextAlignment)
        +toggleRunFormat(run: Run, formatType: FormatType)
        +hasFormat(run: Run, formatType: FormatType): Boolean
        +canMergeRuns(run1: Run, run2: Run): Boolean
        +mergeRuns(run1: Run, run2: Run): Boolean
        +splitRun(run: Run, offset: Int): Pair~Run, Run~?
    }

    class CursorPosition {
        +section: Section
        +paragraph: Paragraph
        +offset: Int
        +isValid(): Boolean
        +isAtParagraphStart(): Boolean
        +isAtParagraphEnd(): Boolean
    }

    class SimpleTextFormat {
        +isBold: Boolean
        +isItalic: Boolean
        +isUnderline: Boolean
        +fontSize: FontSize
        +fontFamily: FontFamily
        +merge(other: SimpleTextFormat): SimpleTextFormat
        +toTextFormat(): TextFormat
        +fromTextFormat(textFormat: TextFormat): SimpleTextFormat
    }

    class FontSize {
        <<enumeration>>
        SMALL
        NORMAL
        LARGE
        +toPoints(): Float
        +fromPoints(points: Float): FontSize
    }

    class EditorCommand {
        <<interface>>
        +execute()
        +undo()
        +redo()
        +getDescription(): String
    }

    class CommandManager {
        -undoStack: MutableList~EditorCommand~
        -redoStack: MutableList~EditorCommand~
        -maxHistorySize: Int
        +execute(command: EditorCommand)
        +undo(): Boolean
        +redo(): Boolean
        +canUndo(): Boolean
        +canRedo(): Boolean
        +clear()
        +getHistorySize(): Int
    }

    %% Relationships
    TextEditorEngine <|.. TextEditorEngineImpl
    TextEditorEngineImpl --> CursorPosition
    TextEditorEngineImpl --> SimpleTextFormat
    TextEditorEngineImpl ..> TextFormatter

    InputHandler --> TextEditorEngine

    CursorManager --> CursorPosition

    SimpleTextFormat --> FontSize
    SimpleTextFormat ..> FontFamily

    EditorCommand <|.. InsertTextCommand
    EditorCommand <|.. DeleteTextCommand
    EditorCommand <|.. FormatCommand
    EditorCommand <|.. CreateParagraphCommand
    EditorCommand <|.. CompositeCommand

    CommandManager --> EditorCommand
```

### 2.2 주요 클래스 관계

**TextEditorEngine**:
- 핵심 책임: 텍스트 편집 로직의 중심
- 상태: 현재 Document, 커서 위치 (Paragraph 기반), 현재 서식
- 의존성: PositionCalculator (좌표 변환), LayoutEngine (레이아웃 무효화)
- Phase 1.5 특징: Run 경계가 완전히 내부에 숨겨짐

**CursorManager**:
- 핵심 책임: 커서 표시 및 깜빡임 관리
- 상태: 커서 위치, 가시성, 깜빡임 상태
- 독립성: 커서 표시만 담당, 편집 로직에는 관여하지 않음
- Phase 1.5 변경: `CursorPosition`이 Paragraph 기반으로 단순화됨

**InputHandler**:
- 핵심 책임: 키보드/IME 입력을 TextEditorEngine으로 전달
- 상태: IME 조합 중인 텍스트
- 역할: UI Layer와 편집 로직 사이의 어댑터

**TextFormatter** (새로 추가):
- 핵심 책임: Run 및 Paragraph 서식 적용 유틸리티
- 기능: 서식 토글, Run 분할/병합, 일괄 서식 적용
- Phase 2 확장: 선택 영역 서식 일괄 적용

**CommandManager** (Phase 2 준비):
- 핵심 책임: Undo/Redo 히스토리 관리
- 기능: 명령 실행, 취소, 다시 실행
- MVP: 구조만 정의, Phase 2에서 완전 구현

---

## 3. 클래스 상세 설계

### 3.1 TextEditorEngine

#### 3.1.1 책임

**핵심 책임**: 텍스트 편집의 모든 로직을 담당하는 중심 엔진

**왜 필요한가?**
- 키보드 입력을 Document 구조 변경으로 변환
- 커서 위치를 추적하고 편집 작업에 반영 (Paragraph 기반)
- Run 단위 서식을 관리하고 적용 (자동 분할/병합)
- Document 변경 시 레이아웃 무효화 트리거

**Phase 1.5 리팩토링의 핵심**:
- Run 경계 편집 복잡성을 Paragraph 내부로 완전히 숨김
- 편집 로직이 Paragraph offset만으로 동작
- `Paragraph.mapToRun(offset)` / `mapFromRun(run, offset)` 유틸리티로 내부 변환
- 코드 간소화: 커서 이동 52-53% 감소

#### 3.1.2 인터페이스

```kotlin
/**
 * 텍스트 편집 엔진 인터페이스 (MVP Phase 1)
 *
 * MVP Phase 1 기능:
 * - 기본 텍스트 입력/삭제
 * - 커서 관리 (좌/우 이동, Paragraph 간 이동)
 * - 간단한 서식 적용 (Bold, Italic, Underline, FontSize, FontFamily)
 * - 정렬 변경 (Left, Center, Right)
 * - 새 단락 생성 (Enter 키)
 *
 * Phase 2 추가:
 * - 텍스트 선택 (드래그, Shift+화살표)
 * - 복사/붙여넣기
 * - Undo/Redo (Command 패턴)
 * - 커서 위/아래 이동 (줄 단위)
 *
 * Phase 3 추가:
 * - 찾기/바꾸기
 * - 고급 단락 서식 (줄 간격, 들여쓰기)
 * - 글머리 기호, 번호 매기기
 */
interface TextEditorEngine {
    /**
     * 현재 커서 위치에 텍스트 삽입
     *
     * Phase 1.5 구현:
     * - Paragraph offset 기반으로 동작
     * - 서식이 다르면 Run 자동 분할
     * - 인접한 같은 서식 Run 자동 병합
     *
     * @param text 삽입할 텍스트 (단일 문자 또는 여러 문자)
     */
    fun insertText(text: String)

    /**
     * 텍스트 삭제
     *
     * Phase 1.5 구현:
     * - Paragraph offset 기반으로 동작
     * - Paragraph 경계에서 이전/다음 Paragraph와 자동 병합
     * - 같은 서식 Run끼리 자동 병합
     *
     * @param direction 삭제 방향 (기본값: BACKWARD)
     */
    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD)

    /**
     * 키 이벤트 처리
     *
     * 처리하는 키 (MVP):
     * - KEYCODE_ENTER: 새 단락 생성
     * - KEYCODE_DEL (Backspace): deleteText(BACKWARD)
     * - KEYCODE_FORWARD_DEL (Delete): deleteText(FORWARD)
     * - KEYCODE_DPAD_LEFT: 커서 왼쪽 이동
     * - KEYCODE_DPAD_RIGHT: 커서 오른쪽 이동
     *
     * @param keyCode Android KeyEvent 코드
     * @return true: 처리됨, false: 처리 안 됨
     */
    fun handleKeyEvent(keyCode: Int): Boolean

    /**
     * 커서 이동
     *
     * Phase 1.5: LEFT/RIGHT (Paragraph 기반, Run 경계 투명)
     * Phase 2: UP/DOWN 추가 (줄 단위), 단어 단위 점프
     *
     * @param direction 이동 방향
     */
    fun moveCursor(direction: CursorDirection)

    /**
     * 커서 위치 직접 설정
     *
     * 화면 터치 시 PositionCalculator.hitTest() 결과로 커서 위치를 설정합니다.
     * Phase 1.5: DocumentPosition (Run 기반) → CursorPosition (Paragraph 기반) 자동 변환
     *
     * @param position PositionCalculator가 반환한 문서 위치
     */
    fun setCursorPosition(position: DocumentPosition)

    /**
     * 현재 커서 위치 조회
     *
     * Phase 1.5: Paragraph 기반 CursorPosition 반환 (run 필드 없음)
     *
     * @return 현재 커서 위치
     */
    fun getCursorPosition(): CursorPosition

    /**
     * 서식 적용
     *
     * MVP: 다음 입력에만 적용
     * - 선택 영역 없음
     * - currentFormat만 변경
     * - 입력 시 서식이 다르면 Run 자동 분할
     *
     * Phase 2: 선택 영역에 서식 일괄 적용
     *
     * @param format 적용할 서식
     */
    fun applyFormat(format: SimpleTextFormat)

    /**
     * 단락 정렬 변경
     *
     * MVP: 현재 커서가 있는 Paragraph의 정렬만 변경
     * Phase 2: 선택된 여러 Paragraph에 일괄 적용
     *
     * @param alignment 정렬 방식
     */
    fun applyAlignment(alignment: TextAlignment)

    /**
     * 새 단락 생성 (Enter 키 처리)
     *
     * Phase 1.5 구현:
     * - Paragraph offset 기반으로 Run 분할
     * - 새 Paragraph 생성 및 Section에 추가
     * - 커서를 새 Paragraph 시작으로 이동 (단순!)
     *
     * @param format 적용할 서식
     */
    fun createNewParagraph()

    /**
     * 현재 Document 반환
     *
     * EditorViewModel이 최신 Document 상태를 가져오기 위해 사용합니다.
     *
     * @return 현재 편집 중인 Document 객체
     */
    fun getDocument(): Document
}
```

#### 3.1.3 구현 클래스 (주요 메서드)

```kotlin
/**
 * TextEditorEngine 기본 구현 (MVP Phase 1)
 *
 * Phase 1.5 리팩토링 적용:
 * - Paragraph 기반 커서 시스템
 * - Run 경계가 완전히 내부에 숨겨짐
 * - 코드 간소화: 커서 이동 52-53% 감소
 */
class TextEditorEngineImpl(
    private var document: Document,
    private val positionCalculator: PositionCalculator,
    private val layoutEngine: LayoutEngine
) : TextEditorEngine {

    // 현재 커서 위치 (Phase 1.5: Paragraph 기반)
    private var cursorPosition: CursorPosition = CursorPosition(
        section = document.sections.first(),
        paragraph = document.sections.first().paragraphs.first(),
        offset = 0  // Paragraph 시작
    )

    // 다음 입력에 적용될 서식
    private var currentFormat: SimpleTextFormat = SimpleTextFormat()

    override fun insertText(text: String) {
        if (text.isEmpty()) return

        val paragraph = cursorPosition.paragraph
        val paragraphOffset = cursorPosition.offset

        // 1. Paragraph offset → Run 매핑 (내부 처리)
        val (targetRun, runOffset) = paragraph.mapToRun(paragraphOffset)
        val currentRun = targetRun ?: getCurrentRun()
        val desiredFormat = currentFormat.toTextFormat()

        // 2. 서식이 다르면 Run 분할 및 새 Run 생성
        if (currentRun.format != desiredFormat) {
            // 2.1. 현재 Run을 runOffset 위치에서 분할 (중간인 경우)
            if (runOffset > 0 && runOffset < currentRun.text.length) {
                val rightRun = currentRun.split(runOffset)
                val runIndex = paragraph.elements.indexOf(currentRun)
                paragraph.addElement(rightRun, runIndex + 1)
            }

            // 2.2. 새 Run 생성 (원하는 서식으로)
            val newRun = Run(
                text = text,
                format = desiredFormat
            )

            // 2.3. 새 Run을 적절한 위치에 삽입
            val insertIndex = if (runOffset >= currentRun.text.length) {
                paragraph.elements.indexOf(currentRun) + 1
            } else {
                paragraph.elements.indexOf(currentRun)
            }
            paragraph.addElement(newRun, insertIndex)

            // 2.4. 빈 Run 정리
            if (currentRun.text.isEmpty()) {
                paragraph.removeElement(currentRun)
            }

            // 2.5. 커서 이동 (단순! Paragraph offset만 변경)
            cursorPosition = cursorPosition.copy(
                offset = paragraphOffset + text.length
            )
        } else {
            // 3. 서식이 같으면 기존 Run에 삽입
            currentRun.insertText(runOffset, text)

            // 커서 위치 갱신 (단순!)
            cursorPosition = cursorPosition.copy(
                offset = paragraphOffset + text.length
            )
        }

        // 4. 레이아웃 무효화
        layoutEngine.invalidate(paragraph)

        // 5. Run 자동 병합 (서식 최적화)
        mergeAdjacentRunsWithSameFormat(paragraph)
    }

    /**
     * Backspace 동작 (Phase 1.5: Paragraph 기반)
     *
     * 2단계 구조:
     * - Level 1: Paragraph 내부 삭제 (offset > 0)
     * - Level 2: Paragraph 간 병합 (offset == 0)
     */
    private fun deleteBackward() {
        if (cursorPosition.offset > 0) {
            // Level 1: Paragraph 내부 삭제 (단순!)
            val paragraph = cursorPosition.paragraph
            val deleteOffset = cursorPosition.offset - 1

            // Paragraph offset → Run 매핑
            val (targetRun, runOffset) = paragraph.mapToRun(deleteOffset)

            if (targetRun != null) {
                targetRun.deleteText(runOffset, runOffset + 1)

                // 빈 Run 제거
                if (targetRun.text.isEmpty()) {
                    paragraph.removeElement(targetRun)
                }

                // 커서 이동 (단순!)
                cursorPosition = cursorPosition.copy(offset = deleteOffset)
                layoutEngine.invalidate(paragraph)
            }
        } else {
            // Level 2: Paragraph 간 병합
            val currentSection = cursorPosition.section
            val currentParagraph = cursorPosition.paragraph
            val paragraphIndex = currentSection.paragraphs.indexOf(currentParagraph)

            if (paragraphIndex <= 0) return

            val previousParagraph = currentSection.paragraphs[paragraphIndex - 1]

            // Run 병합 로직
            val previousLastRun = previousParagraph.runs.lastOrNull()
            val currentFirstRun = currentParagraph.runs.firstOrNull()

            // 같은 서식이면 Run 병합
            if (previousLastRun != null && currentFirstRun != null &&
                previousLastRun is Run && currentFirstRun is Run &&
                previousLastRun.format == currentFirstRun.format) {

                val mergeOffset = previousParagraph.getTextLength()
                previousLastRun.insertText(previousLastRun.text.length, currentFirstRun.text)

                currentParagraph.elements.drop(1).forEach { element ->
                    previousParagraph.addElement(element)
                }

                cursorPosition = CursorPosition(
                    section = currentSection,
                    paragraph = previousParagraph,
                    offset = mergeOffset
                )
            } else {
                // 서식이 다르면 단순 추가
                val mergeOffset = previousParagraph.getTextLength()

                currentParagraph.elements.forEach { element ->
                    previousParagraph.addElement(element)
                }

                cursorPosition = CursorPosition(
                    section = currentSection,
                    paragraph = previousParagraph,
                    offset = mergeOffset
                )
            }

            currentSection.removeParagraphAt(paragraphIndex)
            layoutEngine.invalidate(previousParagraph)
        }
    }

    /**
     * 커서 왼쪽 이동 (Phase 1.5: Paragraph 기반)
     *
     * 2단계 구조:
     * - Level 1: Paragraph 내부 이동 (offset > 0)
     * - Level 2: Paragraph 간 이동 (offset == 0)
     *
     * 코드 감소: 38줄 → 18줄 (52% 감소)
     * Run 경계가 완전히 투명해짐
     */
    private fun moveCursorLeft() {
        if (cursorPosition.offset > 0) {
            // Level 1: Paragraph 내부 이동 (단순!)
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset - 1
            )
        } else {
            // Level 2: Paragraph 간 이동 (Run 경계 처리 불필요!)
            val section = cursorPosition.section
            val paragraphIndex = section.paragraphs.indexOf(cursorPosition.paragraph)

            if (paragraphIndex > 0) {
                val prevParagraph = section.paragraphs[paragraphIndex - 1]
                cursorPosition = CursorPosition(
                    section = section,
                    paragraph = prevParagraph,
                    offset = prevParagraph.getTextLength()
                )
            }
        }
    }

    /**
     * 커서 오른쪽 이동 (Phase 1.5: Paragraph 기반)
     *
     * 코드 감소: 43줄 → 20줄 (53% 감소)
     */
    private fun moveCursorRight() {
        val maxOffset = cursorPosition.paragraph.getTextLength()

        if (cursorPosition.offset < maxOffset) {
            // Level 1: Paragraph 내부 이동 (단순!)
            cursorPosition = cursorPosition.copy(
                offset = cursorPosition.offset + 1
            )
        } else {
            // Level 2: Paragraph 간 이동
            val section = cursorPosition.section
            val paragraphIndex = section.paragraphs.indexOf(cursorPosition.paragraph)

            if (paragraphIndex < section.paragraphs.size - 1) {
                val nextParagraph = section.paragraphs[paragraphIndex + 1]
                cursorPosition = CursorPosition(
                    section = section,
                    paragraph = nextParagraph,
                    offset = 0
                )
            }
        }
    }

    /**
     * 동일한 서식을 가진 인접한 Run들을 자동으로 병합
     *
     * MVP 구현:
     * - Paragraph 내 모든 Run 순회
     * - 인접한 두 Run의 서식 비교
     * - 서식이 같으면 Run.mergeWith() 호출하여 병합
     * - 연속 병합 지원
     */
    private fun mergeAdjacentRunsWithSameFormat(paragraph: Paragraph) {
        val runs = paragraph.runs.toMutableList()
        var i = 0

        while (i < runs.size - 1) {
            val currentRun = runs[i]
            val nextRun = runs[i + 1]

            if (currentRun.format == nextRun.format) {
                currentRun.mergeWith(nextRun)
                paragraph.removeElement(nextRun)
                runs.removeAt(i + 1)
                // i는 증가시키지 않음 (같은 위치에서 다음 Run과도 비교)
            } else {
                i++
            }
        }
    }

    /**
     * 현재 커서 위치의 Run 반환 (Paragraph 기반)
     *
     * Phase 1.5: mapToRun()을 사용하여 Run 찾기
     */
    private fun getCurrentRun(): Run {
        val paragraph = cursorPosition.paragraph
        val paragraphOffset = cursorPosition.offset

        val (targetRun, _) = paragraph.mapToRun(paragraphOffset)

        if (targetRun != null) {
            return targetRun
        }

        // Run이 없으면 새로 생성 (빈 Paragraph)
        val newRun = Run(
            text = "",
            format = currentFormat.toTextFormat()
        )
        paragraph.addElement(newRun)

        return newRun
    }

    /**
     * 문서 교체 (불러오기용)
     *
     * 새로 로드된 문서로 교체하고 커서를 첫 위치로 이동합니다.
     */
    fun setDocument(newDocument: Document) {
        document = newDocument

        val firstSection = document.sections.firstOrNull()
            ?: throw IllegalStateException("Document has no sections")
        val firstParagraph = firstSection.paragraphs.firstOrNull()
            ?: throw IllegalStateException("Section has no paragraphs")

        cursorPosition = CursorPosition(
            section = firstSection,
            paragraph = firstParagraph,
            offset = 0
        )
    }
}
```

---

### 3.2 CursorManager

#### 3.2.1 책임

**핵심 책임**: 커서 표시 및 깜빡임 애니메이션 관리

**Phase 1.5 변경**:
- `CursorPosition`이 Paragraph 기반으로 단순화됨 (run 필드 제거)
- 커서 위치 추적이 더 단순해짐

#### 3.2.2 구현

```kotlin
/**
 * 커서 표시 및 애니메이션 관리
 *
 * Phase 1.5 변경:
 * - CursorPosition이 Paragraph 기반으로 단순화됨
 */
class CursorManager {

    private var cursorPosition: CursorPosition? = null
    private var isVisible: Boolean = true
    private var blinkJob: Job? = null
    private val blinkIntervalMs: Long = 500L
    private var renderCallback: (() -> Unit)? = null

    fun showCursor() {
        isVisible = true
        startBlinking()
    }

    fun hideCursor() {
        isVisible = false
        stopBlinking()
    }

    /**
     * 커서 위치 업데이트
     *
     * Phase 1.5: CursorPosition이 Paragraph 기반으로 단순화됨
     */
    fun updatePosition(position: CursorPosition) {
        cursorPosition = position
        isVisible = true
        restartBlinking()
    }

    fun getPosition(): CursorPosition? = cursorPosition

    fun startBlinking() {
        stopBlinking()

        blinkJob = CoroutineScope(Dispatchers.Main).launch {
            while (isActive) {
                delay(blinkIntervalMs)
                isVisible = !isVisible
                renderCallback?.invoke()
            }
        }
    }

    fun stopBlinking() {
        blinkJob?.cancel()
        blinkJob = null
    }

    private fun restartBlinking() {
        stopBlinking()
        isVisible = true
        startBlinking()
    }

    /**
     * 커서 렌더링을 위한 화면 좌표 사각형 반환
     *
     * MVP 간소화:
     * - Paragraph 시작점에 커서 표시
     * - 2px 너비, Paragraph 높이
     *
     * Phase 2: Run 및 offset 정밀도 지원
     */
    fun getCursorRect(
        positionCalculator: PositionCalculator,
        layoutEngine: LayoutEngine
    ): RectF? {
        val pos = cursorPosition ?: return null

        val paragraphBounds = layoutEngine.getParagraphBounds(pos.paragraph)

        // MVP: Paragraph 시작점에 커서 표시
        val cursorX_EMU = paragraphBounds.left
        val cursorY_EMU = paragraphBounds.top

        val screenCoord = positionCalculator.documentToScreenPixel(cursorX_EMU, cursorY_EMU)

        val screenDensity = if (positionCalculator is PositionCalculatorImpl) {
            positionCalculator.screenDensity
        } else {
            320f
        }
        val cursorHeight = CoordinateSystem.emuToPixel(
            paragraphBounds.height,
            screenDensity
        )

        return RectF(
            screenCoord.x,
            screenCoord.y,
            screenCoord.x + 2f,
            screenCoord.y + cursorHeight
        )
    }

    fun isCurrentlyVisible(): Boolean = isVisible

    fun setRenderCallback(callback: () -> Unit) {
        renderCallback = callback
    }

    fun release() {
        stopBlinking()
        renderCallback = null
    }
}
```

---

### 3.3 InputHandler

#### 3.3.1 책임

**핵심 책임**: 키보드 및 IME 입력을 TextEditorEngine으로 전달

변경 사항 없음 (실제 구현과 v0.1 설계 일치)

#### 3.3.2 구현

```kotlin
/**
 * 키보드 및 IME 입력 처리기
 */
class InputHandler(
    private val textEditorEngine: TextEditorEngine
) {

    private var imeComposingText: String = ""

    fun handleKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) {
            return false
        }

        if (textEditorEngine.handleKeyEvent(event.keyCode)) {
            return true
        }

        val unicodeChar = event.unicodeChar
        if (unicodeChar != 0 && !Character.isISOControl(unicodeChar)) {
            val char = unicodeChar.toChar()
            handleCharacterInput(char)
            return true
        }

        return false
    }

    fun handleCharacterInput(char: Char) {
        textEditorEngine.insertText(char.toString())
    }

    fun handleIMEInput(text: String) {
        imeComposingText = ""
        textEditorEngine.insertText(text)
    }

    fun handleIMEComposing(composing: String) {
        imeComposingText = composing
        // MVP: 확정 시에만 삽입
        // Phase 2: 미리보기 표시
    }

    fun handleBackspace() {
        textEditorEngine.deleteText(DeleteDirection.BACKWARD)
    }

    fun handleDelete() {
        textEditorEngine.deleteText(DeleteDirection.FORWARD)
    }

    fun handleEnter() {
        textEditorEngine.createNewParagraph()
    }

    fun handleArrowKeys(direction: CursorDirection) {
        textEditorEngine.moveCursor(direction)
    }

    fun getComposingText(): String {
        return imeComposingText
    }

    fun finishComposing() {
        imeComposingText = ""
    }
}
```

---

### 3.4 TextFormatter (새로 추가)

#### 3.4.1 책임

**핵심 책임**: Run 및 Paragraph 서식 적용 유틸리티

**기능**:
- Run 서식 적용 (단일/일괄)
- Paragraph 정렬 변경 (단일/일괄)
- 서식 토글 (Bold, Italic, Underline)
- Run 병합 가능 여부 확인
- Run 분할

**Phase 2 확장**:
- 선택 영역에 서식 일괄 적용
- Run 자동 분할 로직 강화

#### 3.4.2 구현

```kotlin
/**
 * 텍스트 서식 적용기
 */
class TextFormatter {

    /**
     * Run 서식 적용
     */
    fun applyRunFormat(run: Run, format: SimpleTextFormat) {
        val textFormat = format.toTextFormat()
        run.format = textFormat
    }

    /**
     * 여러 Run에 서식 일괄 적용
     */
    fun applyRunFormatBatch(runs: List<Run>, format: SimpleTextFormat) {
        val textFormat = format.toTextFormat()
        runs.forEach { run ->
            run.format = textFormat
        }
    }

    /**
     * Paragraph 정렬 변경
     */
    fun applyParagraphAlignment(paragraph: Paragraph, alignment: TextAlignment) {
        paragraph.format = paragraph.format.copy(
            alignment = alignment
        )
    }

    /**
     * 여러 Paragraph에 정렬 일괄 적용
     */
    fun applyParagraphAlignmentBatch(paragraphs: List<Paragraph>, alignment: TextAlignment) {
        paragraphs.forEach { paragraph ->
            paragraph.format = paragraph.format.copy(
                alignment = alignment
            )
        }
    }

    /**
     * Run 서식 토글
     */
    fun toggleRunFormat(run: Run, formatType: FormatType) {
        when (formatType) {
            FormatType.BOLD -> {
                run.format = run.format.copy(bold = !run.format.bold)
            }
            FormatType.ITALIC -> {
                run.format = run.format.copy(italic = !run.format.italic)
            }
            FormatType.UNDERLINE -> {
                run.format = run.format.copy(underline = !run.format.underline)
            }
        }
    }

    /**
     * Run 서식 확인
     */
    fun hasFormat(run: Run, formatType: FormatType): Boolean {
        return when (formatType) {
            FormatType.BOLD -> run.format.bold
            FormatType.ITALIC -> run.format.italic
            FormatType.UNDERLINE -> run.format.underline
        }
    }

    /**
     * Run 병합 가능 여부 확인
     */
    fun canMergeRuns(run1: Run, run2: Run): Boolean {
        return run1.format == run2.format
    }

    /**
     * Run 병합
     */
    fun mergeRuns(run1: Run, run2: Run): Boolean {
        if (!canMergeRuns(run1, run2)) {
            return false
        }

        run1.mergeWith(run2)
        return true
    }

    /**
     * Run 분할
     */
    fun splitRun(run: Run, offset: Int): Pair<Run, Run>? {
        if (offset <= 0 || offset >= run.text.length) {
            return null
        }

        val rightRun = run.split(offset)
        return Pair(run, rightRun)
    }

    enum class FormatType {
        BOLD,
        ITALIC,
        UNDERLINE
    }
}
```

---

### 3.5 EditorCommand (Phase 2 준비)

#### 3.5.1 책임

**핵심 책임**: Undo/Redo를 위한 명령 패턴 구현

**MVP**: 구조만 정의, 실제 Undo/Redo는 Phase 2에서 구현

#### 3.5.2 인터페이스 및 구현

```kotlin
/**
 * 편집기 명령 인터페이스 (Command 패턴)
 */
interface EditorCommand {
    fun execute()
    fun undo()
    fun redo() {
        execute()
    }
    fun getDescription(): String
}

/**
 * 명령 관리자
 *
 * MVP: 구조만 정의
 * Phase 2: 완전한 Undo/Redo 구현
 */
class CommandManager(
    private val maxHistorySize: Int = 100
) {
    private val undoStack = mutableListOf<EditorCommand>()
    private val redoStack = mutableListOf<EditorCommand>()

    fun execute(command: EditorCommand) {
        command.execute()
        undoStack.add(command)
        redoStack.clear()

        if (undoStack.size > maxHistorySize) {
            undoStack.removeAt(0)
        }
    }

    fun undo(): Boolean {
        if (!canUndo()) return false

        val command = undoStack.removeLast()
        command.undo()
        redoStack.add(command)

        return true
    }

    fun redo(): Boolean {
        if (!canRedo()) return false

        val command = redoStack.removeLast()
        command.redo()
        undoStack.add(command)

        return true
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()
    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun clear() {
        undoStack.clear()
        redoStack.clear()
    }

    fun getHistorySize(): Int = undoStack.size
}

/**
 * 구체적인 Command 클래스들 (MVP: 구조만 정의)
 */
class InsertTextCommand(
    private val cursorPosition: CursorPosition,
    private val text: String
) : EditorCommand {
    override fun execute() { /* Phase 2 구현 */ }
    override fun undo() { /* Phase 2 구현 */ }
    override fun getDescription(): String = "텍스트 삽입: $text"
}

class DeleteTextCommand(
    private val startPosition: CursorPosition,
    private val endPosition: CursorPosition
) : EditorCommand {
    private var deletedText: String = ""
    private var deletedRuns: List<Run> = emptyList()

    override fun execute() { /* Phase 2 구현 */ }
    override fun undo() { /* Phase 2 구현 */ }
    override fun getDescription(): String = "텍스트 삭제: $deletedText"
}

class FormatCommand(
    private val startPosition: CursorPosition,
    private val endPosition: CursorPosition,
    private val newFormat: SimpleTextFormat
) : EditorCommand {
    private var oldFormats: List<Pair<Run, SimpleTextFormat>> = emptyList()

    override fun execute() { /* Phase 2 구현 */ }
    override fun undo() { /* Phase 2 구현 */ }
    override fun getDescription(): String = "서식 변경: $newFormat"
}

class CreateParagraphCommand(
    private val cursorPosition: CursorPosition
) : EditorCommand {
    private var createdParagraph: Paragraph? = null
    private var originalParagraphState: Paragraph? = null

    override fun execute() { /* Phase 2 구현 */ }
    override fun undo() { /* Phase 2 구현 */ }
    override fun getDescription(): String = "새 단락 생성"
}

class CompositeCommand(
    private val commands: List<EditorCommand>,
    private val description: String
) : EditorCommand {
    override fun execute() {
        commands.forEach { it.execute() }
    }

    override fun undo() {
        commands.reversed().forEach { it.undo() }
    }

    override fun getDescription(): String = description
}
```

---

### 3.6 데이터 모델

#### 3.6.1 CursorPosition (Phase 1.5 변경)

```kotlin
/**
 * 커서 위치 정보 (Phase 1.5: Paragraph 기반)
 *
 * 변경 사항:
 * - run 필드 제거
 * - offset 의미 변경: Run 내 offset → Paragraph 전체 offset
 *
 * @property section 커서가 위치한 Section
 * @property paragraph 커서가 위치한 Paragraph
 * @property offset Paragraph 전체 텍스트의 오프셋 (0 ~ paragraph.getTextLength())
 */
data class CursorPosition(
    val section: Section,
    val paragraph: Paragraph,
    val offset: Int  // Paragraph 기준 절대 오프셋
) {
    /**
     * 커서 위치 유효성 검증
     */
    fun isValid(): Boolean {
        return offset >= 0 && offset <= paragraph.getTextLength()
    }

    /**
     * Paragraph 시작점 여부
     */
    fun isAtParagraphStart(): Boolean = offset == 0

    /**
     * Paragraph 끝점 여부
     */
    fun isAtParagraphEnd(): Boolean = offset == paragraph.getTextLength()
}
```

#### 3.6.2 SimpleTextFormat (Font Family 추가)

```kotlin
/**
 * 간소화된 텍스트 서식 (MVP Phase 1)
 *
 * v0.2 추가:
 * - Font Family 지원
 *
 * @property isBold 굵게 여부
 * @property isItalic 기울임 여부
 * @property isUnderline 밑줄 여부
 * @property fontSize 폰트 크기
 * @property fontFamily 폰트 패밀리
 */
data class SimpleTextFormat(
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val fontSize: FontSize = FontSize.NORMAL,
    val fontFamily: FontFamily = FontFamily.SANS_SERIF
) {
    /**
     * 서식 병합
     */
    fun merge(other: SimpleTextFormat): SimpleTextFormat {
        return other // MVP: 단순히 새 서식으로 덮어쓰기
    }

    /**
     * TextFormat으로 변환
     *
     * v0.2: fontFamily 변환 추가
     */
    fun toTextFormat(): TextFormat {
        return TextFormat(
            fontFamily = fontFamily,
            bold = isBold,
            italic = isItalic,
            underline = isUnderline,
            fontSize = (fontSize.toPoints() * 2).toInt() // half-points 변환
        )
    }

    companion object {
        /**
         * TextFormat으로부터 생성
         *
         * v0.2: fontFamily 변환 추가
         */
        fun fromTextFormat(textFormat: TextFormat): SimpleTextFormat {
            return SimpleTextFormat(
                fontFamily = textFormat.fontFamily,
                isBold = textFormat.bold,
                isItalic = textFormat.italic,
                isUnderline = textFormat.underline,
                fontSize = FontSize.fromPoints(textFormat.fontSize / 2.0f)
            )
        }
    }
}

/**
 * 폰트 크기 (MVP: 3가지만)
 */
enum class FontSize {
    SMALL,   // 12pt
    NORMAL,  // 14pt
    LARGE;   // 18pt

    fun toPoints(): Float {
        return when (this) {
            SMALL -> 12f
            NORMAL -> 14f
            LARGE -> 18f
        }
    }

    companion object {
        fun fromPoints(points: Float): FontSize {
            return when {
                points <= 13f -> SMALL
                points <= 16f -> NORMAL
                else -> LARGE
            }
        }
    }
}
```

#### 3.6.3 기타 열거형

```kotlin
/**
 * 삭제 방향
 */
enum class DeleteDirection {
    BACKWARD,  // Backspace
    FORWARD    // Delete
}

/**
 * 커서 이동 방향
 */
enum class CursorDirection {
    LEFT,   // MVP: 지원
    RIGHT,  // MVP: 지원
    UP,     // Phase 2
    DOWN    // Phase 2
}
```

---

## 4. 시퀀스 다이어그램

### 4.1 텍스트 입력 플로우 (Phase 1.5 반영)

```mermaid
sequenceDiagram
    participant User
    participant UI as UI Module
    participant IH as InputHandler
    participant TE as TextEditorEngineImpl
    participant P as Paragraph
    participant DOC as Document
    participant LE as LayoutEngine

    User->>UI: 키보드 입력 "H"
    UI->>IH: handleKeyEvent(KeyEvent)
    IH->>TE: insertText("H")
    activate TE

    TE->>TE: paragraphOffset = cursorPosition.offset
    TE->>P: mapToRun(paragraphOffset)
    P-->>TE: (targetRun, runOffset)

    alt 서식이 다름
        TE->>TE: Run 분할 (필요 시)
        TE->>DOC: 새 Run 생성 (새 서식)
        TE->>P: addElement(newRun)
    else 서식이 같음
        TE->>DOC: currentRun.insertText(runOffset, "H")
    end

    TE->>TE: cursorPosition.offset += text.length
    TE->>LE: invalidate(paragraph)
    TE->>TE: mergeAdjacentRunsWithSameFormat(paragraph)

    deactivate TE
    TE-->>UI: 렌더링 요청
    UI->>UI: redraw()
```

### 4.2 커서 이동 플로우 (Phase 1.5: 단순화됨)

```mermaid
sequenceDiagram
    participant User
    participant TE as TextEditorEngineImpl

    User->>TE: moveCursor(LEFT)
    activate TE

    alt Paragraph 내부
        TE->>TE: cursorPosition.offset--
        Note over TE: Run 경계 투명!<br/>단순히 offset만 변경
    else Paragraph 경계
        TE->>TE: 이전 Paragraph로 이동
        TE->>TE: cursorPosition = prevParagraph, offset = length
        Note over TE: Run 추적 불필요!
    end

    deactivate TE
```

### 4.3 서식 변경 시 Run 분할 플로우

```mermaid
sequenceDiagram
    participant User
    participant UI as UI Module
    participant TE as TextEditorEngineImpl
    participant P as Paragraph

    User->>UI: Bold 버튼 클릭
    UI->>TE: applyFormat(SimpleTextFormat(isBold=true))
    TE->>TE: currentFormat = SimpleTextFormat(isBold=true)

    User->>UI: 텍스트 입력 "World"
    UI->>TE: insertText("World")
    activate TE

    TE->>P: mapToRun(paragraphOffset)
    P-->>TE: (currentRun, runOffset)

    TE->>TE: Check: currentRun.format != desiredFormat?

    alt 서식이 다름
        TE->>TE: Run 분할 (중간인 경우)
        TE->>P: currentRun.split(runOffset)
        TE->>P: 새 Run 생성 (bold=true)
        TE->>P: addElement(newRun, insertIndex)
        TE->>P: removeElement(빈 Run)
    end

    TE->>TE: mergeAdjacentRunsWithSameFormat(P)
    Note over TE: 같은 서식 Run 자동 병합

    deactivate TE
```

### 4.4 Paragraph 병합 플로우 (Backspace)

```mermaid
sequenceDiagram
    participant User
    participant TE as TextEditorEngineImpl
    participant P1 as Previous Paragraph
    participant P2 as Current Paragraph
    participant S as Section

    User->>TE: Backspace at Paragraph 시작점
    activate TE

    TE->>TE: Check: cursorPosition.offset == 0?

    TE->>P1: prevLastRun = runs.lastOrNull()
    TE->>P2: currentFirstRun = runs.firstOrNull()

    alt 같은 서식
        TE->>P1: prevLastRun.mergeWith(currentFirstRun)
        Note over TE,P1: Run 병합
        TE->>P1: P2.elements.drop(1).forEach { addElement(it) }
    else 다른 서식
        TE->>P1: P2.elements.forEach { addElement(it) }
        Note over TE,P1: Run 단순 추가
    end

    TE->>S: removeParagraphAt(paragraphIndex)
    TE->>TE: cursorPosition = P1, offset = mergeOffset

    deactivate TE
```

---

## 5. 상호작용 시나리오

### 5.1 시나리오 1: 기본 텍스트 입력 (Phase 1.5 반영)

**사용자 동작**:
```
1. 화면을 터치하여 커서 위치 설정
2. 키보드로 "Hello"를 입력
```

**시스템 동작 (Phase 1.5)**:

1. **터치 처리**:
   ```kotlin
   val screenX = 150f, screenY = 200f
   val position = positionCalculator.hitTest(screenX, screenY)
   // position = DocumentPosition(section1, paragraph1, run1, offset=5)
   ```

2. **커서 위치 설정** (Run → Paragraph 변환):
   ```kotlin
   textEditorEngine.setCursorPosition(position)
   // 내부적으로 DocumentPosition을 CursorPosition으로 변환
   // paragraphOffset = paragraph.mapFromRun(run, offset)
   // cursorPosition = CursorPosition(section1, paragraph1, offset=paragraphOffset)
   ```

3. **텍스트 입력** (각 문자마다):
   ```kotlin
   // "H" 입력
   textEditorEngine.insertText("H")
   // 1. paragraphOffset = cursorPosition.offset
   // 2. (targetRun, runOffset) = paragraph.mapToRun(paragraphOffset)
   // 3. targetRun.insertText(runOffset, "H")
   // 4. cursorPosition.offset += 1
   // 5. layoutEngine.invalidate(paragraph)

   // "e", "l", "l", "o" 동일하게 반복
   ```

4. **최종 상태**:
   ```
   Paragraph1:
     Run1: "Hello" (cursorPosition.offset = 5)
   ```

---

### 5.2 시나리오 2: 서식 변경 (Bold 적용) - Run 자동 분할

**사용자 동작**:
```
1. "Hello" 입력 후 커서는 "Hello|" 위치
2. Bold 버튼 클릭
3. " World"를 입력
```

**시스템 동작**:

1. **서식 적용**:
   ```kotlin
   val boldFormat = SimpleTextFormat(isBold = true)
   textEditorEngine.applyFormat(boldFormat)
   // currentFormat = boldFormat
   ```

2. **공백 입력**:
   ```kotlin
   textEditorEngine.insertText(" ")
   // 1. paragraphOffset = 5
   // 2. (currentRun, runOffset) = paragraph.mapToRun(5)
   // 3. Check: currentRun.format (bold=false) != desiredFormat (bold=true)
   // 4. Run 분할 없음 (runOffset == currentRun.text.length)
   // 5. 새 Run 생성: Run(text=" ", format=TextFormat(bold=true))
   // 6. paragraph.addElement(newRun, index=1)
   // 7. cursorPosition.offset = 6
   ```

3. **"World" 입력**:
   ```kotlin
   textEditorEngine.insertText("World")
   // 1. paragraphOffset = 6
   // 2. (currentRun, runOffset) = paragraph.mapToRun(6) → (newRun, 1)
   // 3. Check: newRun.format (bold=true) == desiredFormat (bold=true)
   // 4. newRun.insertText(1, "World")
   // 5. cursorPosition.offset = 11
   ```

4. **최종 구조**:
   ```
   Paragraph1:
     Run1: "Hello" (bold=false)
     Run2: " World" (bold=true)

   커서 위치: CursorPosition(paragraph1, offset=11)
   ```

---

### 5.3 시나리오 3: Paragraph 병합 (Backspace at 시작점)

**사용자 동작**:
```
Paragraph1: "Hello"
Paragraph2: "World"

커서 위치: Paragraph2 시작점 ("|World")
Backspace 키 입력
```

**시스템 동작 (Phase 1.5)**:

1. **초기 상태**:
   ```kotlin
   cursorPosition = CursorPosition(section1, paragraph2, offset=0)
   ```

2. **Backspace 처리**:
   ```kotlin
   deleteBackward()
   // 1. Check: offset == 0 → Paragraph 간 병합
   // 2. previousParagraph = section.paragraphs[0]
   // 3. prevLastRun = paragraph1.runs.last() → Run("Hello")
   // 4. currentFirstRun = paragraph2.runs.first() → Run("World")
   // 5. Check: 서식 같음?
   //    - prevLastRun.format == currentFirstRun.format → Run 병합
   //    - prevLastRun.insertText(5, "World") → Run("HelloWorld")
   // 6. paragraph2.elements.drop(1).forEach { paragraph1.addElement(it) }
   // 7. section.removeParagraphAt(1)
   // 8. cursorPosition = CursorPosition(section1, paragraph1, offset=5)
   ```

3. **최종 구조**:
   ```
   Paragraph1:
     Run1: "HelloWorld"

   커서 위치: CursorPosition(paragraph1, offset=5) → "Hello|World"
   ```

---

## 6. ViewModel 통합

### 6.1 TextEditorViewModel

**변경 사항 없음** (실제 구현과 v0.1 설계 일치)

```kotlin
/**
 * 텍스트 편집 ViewModel (MVP Phase 1)
 */
class TextEditorViewModel(
    private val document: Document,
    private val textEditorEngine: TextEditorEngine,
    private val cursorManager: CursorManager
) : ViewModel() {

    private val _cursorPosition = MutableStateFlow<CursorPosition?>(null)
    val cursorPosition: StateFlow<CursorPosition?> = _cursorPosition.asStateFlow()

    private val _currentFormat = MutableStateFlow(SimpleTextFormat())
    val currentFormat: StateFlow<SimpleTextFormat> = _currentFormat.asStateFlow()

    private val _renderTrigger = MutableSharedFlow<Unit>()
    val renderTrigger: SharedFlow<Unit> = _renderTrigger.asSharedFlow()

    init {
        cursorManager.showCursor()
    }

    fun insertText(text: String) {
        viewModelScope.launch {
            textEditorEngine.insertText(text)
            updateCursorPosition()
            triggerRender()
        }
    }

    fun deleteText(direction: DeleteDirection = DeleteDirection.BACKWARD) {
        viewModelScope.launch {
            textEditorEngine.deleteText(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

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

    fun moveCursor(direction: CursorDirection) {
        viewModelScope.launch {
            textEditorEngine.moveCursor(direction)
            updateCursorPosition()
            triggerRender()
        }
    }

    fun setCursorByScreenTouch(screenX: Float, screenY: Float, positionCalculator: PositionCalculator) {
        viewModelScope.launch {
            val position = positionCalculator.hitTest(screenX, screenY)
            textEditorEngine.setCursorPosition(position)
            updateCursorPosition()
            triggerRender()
        }
    }

    fun applyFormat(format: SimpleTextFormat) {
        viewModelScope.launch {
            textEditorEngine.applyFormat(format)
            _currentFormat.value = format
        }
    }

    fun applyAlignment(alignment: TextAlignment) {
        viewModelScope.launch {
            textEditorEngine.applyAlignment(alignment)
            triggerRender()
        }
    }

    fun createNewParagraph() {
        viewModelScope.launch {
            textEditorEngine.createNewParagraph()
            updateCursorPosition()
            triggerRender()
        }
    }

    private fun updateCursorPosition() {
        val position = textEditorEngine.getCursorPosition()
        _cursorPosition.value = position
        cursorManager.updatePosition(position)
    }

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
    fun `insertText should add text to current paragraph`() {
        // Given
        val paragraph = document.sections.first().paragraphs.first()
        val run = paragraph.runs.first()
        run.text = "Hello"

        // When
        textEditorEngine.insertText(" World")

        // Then
        val totalText = paragraph.getText()
        assertEquals("Hello World", totalText)
        verify { layoutEngine.invalidate(paragraph) }
    }

    @Test
    fun `insertText with different format should split run`() {
        // Given
        val paragraph = document.sections.first().paragraphs.first()
        val run = paragraph.runs.first()
        run.text = "Hello"
        run.format = TextFormat(bold = false)

        // When
        textEditorEngine.applyFormat(SimpleTextFormat(isBold = true))
        textEditorEngine.insertText(" World")

        // Then
        assertEquals(2, paragraph.runs.size)
        val run1 = paragraph.runs[0]
        val run2 = paragraph.runs[1]
        assertEquals("Hello", run1.text)
        assertEquals(false, run1.format.bold)
        assertEquals(" World", run2.text)
        assertEquals(true, run2.format.bold)
    }

    @Test
    fun `deleteText backward should remove previous character`() {
        // Given
        val paragraph = document.sections.first().paragraphs.first()
        val run = paragraph.runs.first()
        run.text = "Hello"
        setCursorPosition(paragraph, 5) // 끝에 커서

        // When
        textEditorEngine.deleteText(DeleteDirection.BACKWARD)

        // Then
        assertEquals("Hell", run.text)
    }

    @Test
    fun `deleteText backward at paragraph start should merge paragraphs`() {
        // Given
        val section = document.sections.first()
        val paragraph1 = section.paragraphs[0]
        paragraph1.runs.first().text = "Hello"
        val paragraph2 = Paragraph()
        paragraph2.addElement(Run(text = "World"))
        section.addParagraph(paragraph2)

        setCursorPosition(paragraph2, 0) // Paragraph2 시작

        // When
        textEditorEngine.deleteText(DeleteDirection.BACKWARD)

        // Then
        assertEquals(1, section.paragraphs.size)
        assertEquals("HelloWorld", section.paragraphs.first().getText())
    }

    @Test
    fun `createNewParagraph should split paragraph at cursor`() {
        // Given
        val section = document.sections.first()
        val paragraph = section.paragraphs.first()
        paragraph.runs.first().text = "HelloWorld"
        setCursorPosition(paragraph, 5) // "Hello|World"

        // When
        textEditorEngine.createNewParagraph()

        // Then
        assertEquals(2, section.paragraphs.size)
        assertEquals("Hello", section.paragraphs[0].getText())
        assertEquals("World", section.paragraphs[1].getText())
    }

    @Test
    fun `moveCursor left should move within paragraph`() {
        // Given
        val paragraph = document.sections.first().paragraphs.first()
        paragraph.runs.first().text = "Hello"
        setCursorPosition(paragraph, 5)

        // When
        textEditorEngine.moveCursor(CursorDirection.LEFT)

        // Then
        val cursorPos = textEditorEngine.getCursorPosition()
        assertEquals(4, cursorPos.offset)
    }

    @Test
    fun `moveCursor left at paragraph start should move to previous paragraph`() {
        // Given
        val section = document.sections.first()
        val paragraph1 = section.paragraphs[0]
        paragraph1.runs.first().text = "Hello"
        val paragraph2 = Paragraph()
        paragraph2.addElement(Run(text = "World"))
        section.addParagraph(paragraph2)

        setCursorPosition(paragraph2, 0)

        // When
        textEditorEngine.moveCursor(CursorDirection.LEFT)

        // Then
        val cursorPos = textEditorEngine.getCursorPosition()
        assertEquals(paragraph1, cursorPos.paragraph)
        assertEquals(5, cursorPos.offset) // Paragraph1 끝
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

    private fun setCursorPosition(paragraph: Paragraph, offset: Int) {
        val position = DocumentPosition(
            section = document.sections.first(),
            paragraph = paragraph,
            run = null,
            offset = offset
        )
        textEditorEngine.setCursorPosition(position)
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

        // When
        val position = CursorPosition(mockk(), mockk(), 0)
        cursorManager.updatePosition(position)

        // Then
        assertTrue(cursorManager.isCurrentlyVisible())
    }
}
```

#### 7.1.3 TextFormatter 테스트

```kotlin
class TextFormatterTest {

    private lateinit var formatter: TextFormatter

    @Before
    fun setup() {
        formatter = TextFormatter()
    }

    @Test
    fun `applyRunFormat should change run format`() {
        // Given
        val run = Run(text = "Hello", format = TextFormat())

        // When
        formatter.applyRunFormat(run, SimpleTextFormat(isBold = true))

        // Then
        assertTrue(run.format.bold)
    }

    @Test
    fun `canMergeRuns should return true for same format`() {
        // Given
        val run1 = Run(text = "Hello", format = TextFormat(bold = true))
        val run2 = Run(text = "World", format = TextFormat(bold = true))

        // When
        val canMerge = formatter.canMergeRuns(run1, run2)

        // Then
        assertTrue(canMerge)
    }

    @Test
    fun `canMergeRuns should return false for different format`() {
        // Given
        val run1 = Run(text = "Hello", format = TextFormat(bold = true))
        val run2 = Run(text = "World", format = TextFormat(bold = false))

        // When
        val canMerge = formatter.canMergeRuns(run1, run2)

        // Then
        assertFalse(canMerge)
    }

    @Test
    fun `splitRun should split at offset`() {
        // Given
        val run = Run(text = "HelloWorld", format = TextFormat())

        // When
        val result = formatter.splitRun(run, 5)

        // Then
        assertNotNull(result)
        val (left, right) = result!!
        assertEquals("Hello", left.text)
        assertEquals("World", right.text)
    }
}
```

### 7.2 통합 테스트

```kotlin
class TextEditorIntegrationTest {

    @Test
    fun `full text editing workflow with format changes`() {
        // Given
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

        // When: "Hello" 입력
        textEditorEngine.insertText("Hello")

        // Then: 1개 Run
        val paragraph = document.sections.first().paragraphs.first()
        assertEquals("Hello", paragraph.getText())
        assertEquals(1, paragraph.runs.size)

        // When: Bold 적용 + " World" 입력
        textEditorEngine.applyFormat(SimpleTextFormat(isBold = true))
        textEditorEngine.insertText(" World")

        // Then: 2개 Run (서식 다름)
        assertEquals("Hello World", paragraph.getText())
        assertEquals(2, paragraph.runs.size)
        assertEquals(false, paragraph.runs[0].format.bold)
        assertEquals(true, paragraph.runs[1].format.bold)

        // When: Enter로 새 단락
        textEditorEngine.createNewParagraph()

        // Then: 2개 Paragraph
        assertEquals(2, document.sections.first().paragraphs.size)
    }

    @Test
    fun `paragraph merge with run format handling`() {
        // Given
        val document = createTestDocument()
        val layoutEngine = LayoutEngineImpl()
        val positionCalculator = PositionCalculatorImpl(document, layoutEngine, 320f)
        val textEditorEngine = TextEditorEngineImpl(document, positionCalculator, layoutEngine)

        val section = document.sections.first()
        val paragraph1 = section.paragraphs.first()
        paragraph1.runs.first().text = "Hello"
        paragraph1.runs.first().format = TextFormat(bold = false)

        val paragraph2 = Paragraph()
        paragraph2.addElement(Run(text = "World", format = TextFormat(bold = false)))
        section.addParagraph(paragraph2)

        // When: Paragraph2 시작점에서 Backspace
        textEditorEngine.setCursorPosition(DocumentPosition(section, paragraph2, null, 0))
        textEditorEngine.deleteText(DeleteDirection.BACKWARD)

        // Then: 1개 Paragraph, 1개 Run (같은 서식이라 병합됨)
        assertEquals(1, section.paragraphs.size)
        assertEquals(1, section.paragraphs.first().runs.size)
        assertEquals("HelloWorld", section.paragraphs.first().getText())
    }
}
```

### 7.3 테스트 커버리지 목표

**MVP Phase 1 목표**: 75% 이상 (v0.1: 70% → v0.2: 75%)

| 클래스 | 목표 커버리지 | 우선순위 |
|--------|-------------|---------|
| `TextEditorEngineImpl` | 85% | 최고 |
| `CursorManager` | 75% | 높음 |
| `InputHandler` | 70% | 높음 |
| `TextFormatter` | 80% | 높음 |
| `SimpleTextFormat` | 90% | 중간 |
| `EditorCommand` (구조만) | 50% | 낮음 |
| 데이터 클래스 | 50% | 낮음 |

**Phase 2-3 목표**: 90% 이상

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
data class Selection(
    val start: CursorPosition,
    val end: CursorPosition
) {
    fun isEmpty(): Boolean = start == end
    fun getRuns(): List<Run>
    fun getText(): String
}

interface TextEditorEngine {
    fun setSelection(start: DocumentPosition, end: DocumentPosition)
    fun getSelection(): Selection?
    fun clearSelection()
}
```

#### 8.1.2 복사/붙여넣기

**제외 내용**:
- Ctrl+C (복사)
- Ctrl+V (붙여넣기)
- Ctrl+X (잘라내기)

**Phase 2 추가 계획**:
```kotlin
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

**MVP 동작**:
- Command 패턴 구조만 정의됨
- 실제 Undo/Redo 미구현

**Phase 2 완전 구현**:
- `CommandManager` 활성화
- 모든 편집 작업을 Command로 래핑
- Undo/Redo 히스토리 관리

---

## 9. 구현 가이드

### 9.1 구현 순서 (Phase 1 - 완료됨)

#### Day 2: 핵심 클래스 구현 ✅
- [x] `SimpleTextFormat`, `FontSize`, `FontFamily` 데이터 클래스
- [x] `CursorPosition` (Phase 1.5: Paragraph 기반)
- [x] `DeleteDirection`, `CursorDirection` 열거형
- [x] `TextEditorEngine` 인터페이스 정의
- [x] `TextEditorEngineImpl` 기본 골격

#### Day 3: 기본 편집 기능 ✅
- [x] `insertText()` 구현 (Run 자동 분할)
- [x] `deleteText()` 구현 (BACKWARD, FORWARD, Paragraph 병합)
- [x] `handleKeyEvent()` 구현
- [x] `getCurrentRun()`, `getCurrentParagraph()` 헬퍼 메서드

#### Day 4: 커서 및 서식 ✅
- [x] `CursorManager` 구현 (깜빡임 애니메이션)
- [x] `moveCursor()` 구현 (LEFT, RIGHT, Paragraph 간 이동)
- [x] `applyFormat()` 구현
- [x] `applyAlignment()` 구현
- [x] `createNewParagraph()` 구현

#### Day 5: 통합 및 테스트 ✅
- [x] `InputHandler` 구현
- [x] `TextEditorViewModel` 구현
- [x] UI 연동 테스트
- [x] 단위 테스트 작성

#### Day 6: Phase 1.5 리팩토링 ✅
- [x] `CursorPosition` Paragraph 기반으로 변경
- [x] `Paragraph.mapToRun()` / `mapFromRun()` 유틸리티
- [x] 커서 이동 로직 단순화 (52-53% 코드 감소)
- [x] Run 자동 병합 로직 추가
- [x] `TextFormatter` 유틸리티 추가
- [x] `EditorCommand` 구조 정의 (Phase 2 준비)

### 9.2 주요 구현 주의사항

#### 9.2.1 Phase 1.5 커서 위치 추적

**주의점**: 커서 위치는 항상 Paragraph 기준으로 유지

```kotlin
// ✅ 올바른 방법: Paragraph offset 사용
private fun moveCursorLeft() {
    if (cursorPosition.offset > 0) {
        cursorPosition = cursorPosition.copy(
            offset = cursorPosition.offset - 1
        )
    }
    // Run 경계는 투명!
}

// ❌ 잘못된 방법: Run 기준 offset 추적
private fun moveCursorLeft() {
    val (run, runOffset) = ...
    if (runOffset > 0) {
        // Run 경계 체크 필요 → 복잡!
    }
}
```

#### 9.2.2 Run 자동 분할 및 병합

**주의점**: 서식 변경 시 Run 자동 관리

```kotlin
// ✅ 올바른 방법: 서식이 다르면 Run 자동 분할
override fun insertText(text: String) {
    val desiredFormat = currentFormat.toTextFormat()

    if (currentRun.format != desiredFormat) {
        // Run 분할 및 새 Run 생성
        splitAndInsert(currentRun, text, desiredFormat)
    } else {
        // 서식이 같으면 기존 Run에 삽입
        currentRun.insertText(offset, text)
    }

    // 자동 병합
    mergeAdjacentRunsWithSameFormat(paragraph)
}

// ❌ 잘못된 방법: Run 분할 없이 서식 무시
override fun insertText(text: String) {
    currentRun.insertText(offset, text)
    // 서식이 달라도 같은 Run에 추가 → 서식 손실!
}
```

#### 9.2.3 Paragraph 병합 시 Run 처리

**주의점**: 같은 서식이면 Run 병합, 다르면 단순 추가

```kotlin
// ✅ 올바른 방법: 서식 확인 후 Run 병합
private fun mergeParagraphs(prev: Paragraph, current: Paragraph) {
    val prevLast = prev.runs.lastOrNull()
    val currentFirst = current.runs.firstOrNull()

    if (prevLast != null && currentFirst != null &&
        prevLast.format == currentFirst.format) {
        // 같은 서식: Run 병합
        prevLast.mergeWith(currentFirst)
        current.elements.drop(1).forEach { prev.addElement(it) }
    } else {
        // 다른 서식: 단순 추가
        current.elements.forEach { prev.addElement(it) }
    }
}

// ❌ 잘못된 방법: 서식 무시하고 무조건 병합
private fun mergeParagraphs(prev: Paragraph, current: Paragraph) {
    prev.runs.last().mergeWith(current.runs.first())
    // 서식이 달라도 병합 → 서식 손실!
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
| **Offset** | Phase 1.5: Paragraph 전체 기준 문자 위치 (0-based) |
| **Hit Test** | 화면 좌표로 문서 요소 찾기 |
| **Phase 1.5** | Paragraph 기반 커서 시스템 리팩토링 |
| **Run 분할** | 서식이 다른 텍스트 삽입 시 Run을 자동으로 나눔 |
| **Run 병합** | 인접한 같은 서식 Run을 자동으로 합침 |

### 10.2 참고 문서

- **HLD 0.11 섹션 3.2.2**: 텍스트 편집 모듈 개요
- **HLD 0.11 섹션 8.1.2**: TextEditorEngine 인터페이스
- **MVP 로드맵 v0.1 섹션 3.2.3**: 텍스트 편집 모듈 MVP 범위
- **LLD v0.1-MVP**: 텍스트 편집 모듈 초기 설계
- **Phase 1.5 리팩토링 보고서**: Paragraph 기반 커서 시스템 설계
- **실제 구현 코드**: `app/src/main/java/com/starpiece/docunote/domain/editor/`

---

## 부록 B: MVP vs 완전 버전 비교

| 기능 | MVP Phase 1 (v0.2) | Phase 2 | Phase 3 (완전 버전) |
|------|------------------|---------|------------------|
| **텍스트 입력** | 기본 입력 | 동일 | IME 최적화 |
| **커서 관리** | Paragraph 기반 | 동일 | 애니메이션 개선 |
| **편집 기능** | 삽입, 삭제, Paragraph 병합 | 선택, 복사/붙여넣기 | 찾기/바꾸기 |
| **서식** | Bold, Italic, Underline, FontSize, FontFamily | 색상, 하이라이트 | 전체 서식 |
| **정렬** | 좌/중/우 | 동일 | 양쪽 정렬 |
| **Run 관리** | 자동 분할/병합 | 자동 분할/병합 | 자동 분할/병합 |
| **Undo/Redo** | 구조만 정의 | 완전 구현 | 완전 구현 |
| **Phase 1.5** | Paragraph 기반 커서 (완료) | - | - |
| **성능** | 작은 문서 (<100 단락) | 중간 문서 (<500 단락) | 대형 문서 (1000+ 단락) |

---

## 부록 C: Phase 1.5 리팩토링 요약

### 변경 사항

**Before (v0.1)**:
- `CursorPosition(section, paragraph, run, offset)`
- Run 경계 편집 복잡도 높음
- `moveCursorLeft()`: 38줄
- `moveCursorRight()`: 43줄

**After (v0.2 - Phase 1.5)**:
- `CursorPosition(section, paragraph, offset)` (run 제거)
- Run 경계가 완전히 투명해짐
- `moveCursorLeft()`: 18줄 (52% 감소)
- `moveCursorRight()`: 20줄 (53% 감소)

### 핵심 개선

1. **커서 시스템 단순화**:
   - Paragraph offset 기반 커서
   - Run 경계 추적 불필요

2. **내부 변환 유틸리티**:
   - `Paragraph.mapToRun(offset)`: Paragraph offset → (Run, runOffset)
   - `Paragraph.mapFromRun(run, offset)`: (Run, runOffset) → Paragraph offset

3. **편집 로직 간소화**:
   - 모든 편집 작업이 Paragraph offset 기준
   - Run은 내부 구현 세부사항으로 완전히 숨김

4. **Run 자동 관리**:
   - 서식 변경 시 Run 자동 분할
   - 인접한 같은 서식 Run 자동 병합

### 이점

- **코드 간소화**: 52-53% 코드 감소
- **유지보수성 향상**: Run 경계 로직 제거로 버그 감소
- **확장성 향상**: Phase 2 (선택, Undo/Redo) 구현 용이
- **일관성 향상**: 모든 편집 작업이 동일한 Paragraph offset 기반

---

**문서 종료**
