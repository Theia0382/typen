# Text Editor Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **버전** | v1.0 |
| **작성일** | 2025-11-22 |
| **작성자** | design-architect Agent |
| **상태** | 역설계 기반 초안 |
| **기반** | 실제 코드베이스 분석 |

### 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|----------|
| v1.0 | 2025-11-22 | 실제 코드 기반 역설계 초안 작성 |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Text Editor Module은 Docunote의 핵심 편집 기능을 담당하는 모듈입니다.

**핵심 책임**:
- **Document 계층 구조 관리**: Document -> Section -> Paragraph -> Run 계층 유지
- **텍스트 편집 로직**: 삽입, 삭제, 서식 적용의 핵심 비즈니스 로직
- **커서/선택 영역 관리**: 편집 위치 및 선택 상태 관리
- **서식 적용**: Bold, Italic, Underline, FontSize, FontFamily, Alignment

**SOLID 원칙 적용**:
- **SRP**: TextEditorEngine은 편집 로직만, TextFormatter는 서식만, CursorManager는 커서만 담당
- **OCP**: ParagraphElement sealed interface를 통해 새 요소 타입(DrawingElement, MathElement) 확장 가능
- **DIP**: 모든 핵심 클래스는 인터페이스(TextEditorEngine, SelectionManager)에 의존

### 2.2 범위

**포함 기능 (In Scope)**:
- Document, Section, Paragraph, Run 도메인 모델
- 텍스트 삽입/삭제 (단일 문자, 여러 문자)
- 커서 이동 (LEFT, RIGHT, Paragraph 간 이동)
- 서식 적용 (Run 레벨, Paragraph 레벨)
- 선택 영역 관리 (단일 Paragraph)
- Run 분할/병합 자동화
- 새 단락 생성 (Enter 키)

**제외 기능 (Out of Scope)**:
- 파일 I/O (Document Management Module 담당)
- 레이아웃 계산 (Layout Module 담당)
- 화면 렌더링 (Rendering Module 담당)
- 손글씨 처리 (Handwriting Module 담당)

---

## 3. 아키텍처

### 3.1 컴포넌트 구조

```mermaid
graph TB
    subgraph "Presentation Layer"
        VM[TextEditorViewModel]
        CM[CursorManager]
    end

    subgraph "Domain Layer - Text Editor Module"
        TEE[TextEditorEngine<br/>Interface]
        TEEI[TextEditorEngineImpl]
        TF[TextFormatter]
        SM[SelectionManager<br/>Interface]
        SMI[SelectionManagerImpl]

        subgraph "Domain Models"
            DOC[Document]
            SEC[Section]
            PARA[Paragraph]
            RUN[Run]
            PE[ParagraphElement<br/>sealed interface]
            DE[DrawingElement]
        end

        subgraph "Editor Models"
            CP[CursorPosition]
            ES[EditorState]
            SEL[Selection]
            STF[SimpleTextFormat]
        end
    end

    subgraph "External Dependencies"
        LE[LayoutEngine]
        PC[PositionCalculator]
    end

    VM --> TEE
    VM --> CM
    VM --> SM
    TEE --> TEEI
    TEEI --> TF
    TEEI --> DOC
    TEEI --> LE
    SMI --> TEEI
    CM --> CP

    DOC --> SEC
    SEC --> PARA
    PARA --> PE
    PE --> RUN
    PE --> DE

    RUN --> TF
    PARA --> TF
```

### 3.2 핵심 클래스/인터페이스

| 클래스/인터페이스 | 위치 | 책임 |
|-----------------|------|------|
| **TextEditorEngine** | `domain/editor` | 텍스트 편집 핵심 인터페이스 |
| **TextEditorEngineImpl** | `domain/editor` | TextEditorEngine 구현체 |
| **TextFormatter** | `domain/editor` | Run/Paragraph 서식 적용 유틸리티 |
| **SelectionManager** | `domain/editor` | 선택 영역 관리 인터페이스 |
| **SelectionManagerImpl** | `domain/editor` | SelectionManager 구현체, State Machine SSoT |
| **CursorManager** | `domain/editor` | 커서 표시 및 깜빡임 애니메이션 |
| **Document** | `domain/document/model` | 문서 최상위 엔티티 |
| **Section** | `domain/document/model` | 페이지 설정 단위 |
| **Paragraph** | `domain/document/model` | 단락, ParagraphElement 컬렉션 |
| **Run** | `domain/document/model` | 동일 서식 텍스트 조각 |
| **CursorPosition** | `domain/editor/model` | Paragraph 기반 커서 위치 |
| **Selection** | `domain/editor/model` | Paragraph offset 기반 선택 영역 |
| **SimpleTextFormat** | `domain/editor/model` | UI용 간소화 서식 |
| **TextEditorViewModel** | `application/viewmodel` | UI-Domain 중개자 |

### 3.3 클래스 다이어그램

```mermaid
classDiagram
    class TextEditorEngine {
        <<interface>>
        +insertText(text: String)
        +deleteText(direction: DeleteDirection)
        +handleKeyInput(keyInput: KeyInput): Boolean
        +moveCursor(direction: CursorDirection)
        +setCursorPosition(position: DocumentPosition)
        +getCursorPosition(): CursorPosition
        +applyFormat(format: SimpleTextFormat)
        +applyAlignment(alignment: TextAlignment)
        +createNewParagraph()
        +getDocument(): Document
        +deleteRange(paragraph, startOffset, endOffset)
        +applyFormatToRange(paragraph, startOffset, endOffset, format)
    }

    class TextEditorEngineImpl {
        -document: Document
        -positionCalculator: PositionCalculator
        -layoutEngine: LayoutEngine
        -logger: Logger
        -cursorPosition: CursorPosition
        -currentFormat: SimpleTextFormat
        +setDocument(newDocument: Document)
        -deleteBackward()
        -deleteForward()
        -moveCursorLeft()
        -moveCursorRight()
        -mergeAdjacentRunsWithSameFormat(paragraph)
        -getCurrentRun(): Run
        -splitRunAndApplyFormat()
    }

    class SelectionManager {
        <<interface>>
        +getSelection(): Selection?
        +setSelection(paragraph, startOffset, endOffset)
        +clearSelection()
        +hasSelection(): Boolean
        +deleteSelection(): Boolean
        +copySelection(): String?
        +pasteAtSelection(text: String)
        +applyFormatToSelection(format: TextFormat): Boolean
        +getSelectionBounds(): RectEMU?
    }

    class SelectionManagerImpl {
        -textEditorEngine: TextEditorEngine
        -layoutEngine: LayoutEngine?
        -logger: Logger
        -currentParagraph: Paragraph?
        -_selectionState: MutableStateFlow~SelectionState~
        +selectionState: StateFlow~SelectionState~
        +transitionToRange(paragraph, start, end, bounds)
        +transitionToHidden(preserveRange?)
        +transitionToNone(reason)
        +transitionFromHidden(paragraph, finalStart, finalEnd, bounds)
        +shouldShowContextMenu(): Boolean
        +shouldShowSelectionHighlight(): Boolean
        +shouldShowSelectionHandles(): Boolean
        +getActiveRange(): SelectionState.Range?
        +isEmptyParagraphSelected(): Boolean
    }

    class Document {
        +id: String
        -_sections: MutableList~Section~
        +sections: List~Section~
        +addSection(section, index?)
        +removeSection(section): Boolean
        +getSectionAt(index): Section?
        +validate(): Boolean
        +isEmpty(): Boolean
        +getTotalTextLength(): Int
        +getText(): String
        +createEmpty(): Document$
    }

    class Section {
        +id: String
        +pageSettings: PageSettings
        -_paragraphs: MutableList~Paragraph~
        +parentDocument: Document?
        +paragraphs: List~Paragraph~
        +addParagraph(paragraph, index?)
        +removeParagraph(paragraph): Boolean
        +getParagraphAt(index): Paragraph?
        +validate(): Boolean
        +isEmpty(): Boolean
    }

    class Paragraph {
        +id: String
        +format: ParagraphFormat
        -_elements: MutableList~ParagraphElement~
        +parentSection: Section?
        +elements: List~ParagraphElement~
        +runs: List~Run~
        +addElement(element, index?)
        +removeElement(element): Boolean
        +getText(): String
        +isEmpty(): Boolean
        +getTextLength(): Int
        +mapToRun(paragraphOffset): Pair~Run?, Int~
        +mapFromRun(run, runOffset): Int
    }

    class ParagraphElement {
        <<sealed interface>>
        +id: String
        +validate(): Boolean
    }

    class Run {
        +id: String
        +text: String
        +format: TextFormat
        +parentParagraph: Paragraph?
        +insertText(offset, newText)
        +deleteText(start, end)
        +split(offset): Run
        +canMergeWith(other): Boolean
        +mergeWith(other)
        +validate(): Boolean
    }

    class CursorPosition {
        +section: Section
        +paragraph: Paragraph
        +offset: Int
        +isValid(): Boolean
        +isAtParagraphStart(): Boolean
        +isAtParagraphEnd(): Boolean
    }

    class Selection {
        +paragraph: Paragraph
        +startOffset: Int
        +endOffset: Int
        +getSelectedText(): String
        +isEmpty(): Boolean
        +length(): Int
        +contains(offset): Boolean
        +normalize(): Selection
    }

    TextEditorEngine <|.. TextEditorEngineImpl
    SelectionManager <|.. SelectionManagerImpl
    ParagraphElement <|.. Run
    ParagraphElement <|.. DrawingElement

    Document "1" *-- "*" Section
    Section "1" *-- "*" Paragraph
    Paragraph "1" *-- "*" ParagraphElement

    TextEditorEngineImpl --> Document
    TextEditorEngineImpl --> CursorPosition
    SelectionManagerImpl --> TextEditorEngine
    SelectionManagerImpl --> Selection
    CursorPosition --> Section
    CursorPosition --> Paragraph
    Selection --> Paragraph
```

---

## 4. 도메인 모델

### 4.1 Document 계층 구조

```mermaid
graph TB
    DOC[Document] --> |"1:N"| SEC[Section]
    SEC --> |"1:N"| PARA[Paragraph]
    PARA --> |"1:N"| PE[ParagraphElement]
    PE --> |"구현"| RUN[Run]
    PE --> |"구현"| DE[DrawingElement]
    PE --> |"계획"| ME[MathElement]
    PE --> |"계획"| IE[ImageElement]

    DOC --- |"id: UUID"| DOC_ID[문서 고유 ID]
    SEC --- |"pageSettings"| SEC_PS[페이지 설정<br/>A4 기본]
    PARA --- |"format"| PARA_FMT[단락 서식<br/>정렬, 들여쓰기]
    RUN --- |"text, format"| RUN_DATA[텍스트 + 서식]
```

**ISO/IEC 29500 (.docx) 매핑**:

| Docunote 엔티티 | .docx 요소 | 설명 |
|----------------|-----------|------|
| Document | w:document | 문서 최상위 |
| Section | w:sectPr | 섹션 속성 |
| Paragraph | w:p | 단락 |
| Run | w:r | 텍스트 런 |
| TextFormat | w:rPr | 런 속성 |
| ParagraphFormat | w:pPr | 단락 속성 |
| DrawingElement | w:drawing | 그리기 요소 |

### 4.2 핵심 엔티티 설명

#### Document
- **역할**: 문서 최상위 컨테이너
- **불변 조건**: 최소 1개 Section 필요
- **주요 메서드**: `addSection()`, `validate()`, `createEmpty()`

#### Section
- **역할**: 페이지 설정 단위 (용지 크기, 여백, 방향)
- **불변 조건**: 최소 1개 Paragraph 필요
- **양방향 참조**: `parentDocument` (직렬화 제외)

#### Paragraph
- **역할**: 단락, 동일 서식 텍스트 집합
- **핵심 기능**: offset <-> Run 매핑 (`mapToRun`, `mapFromRun`)
- **복합 요소 지원**: Run, DrawingElement 혼합 가능

#### Run
- **역할**: 동일 서식 텍스트 조각
- **핵심 기능**: 분할(`split`), 병합(`mergeWith`)
- **불변 조건**: 빈 텍스트 허용 (편집 중 임시 상태)

---

## 5. 데이터 흐름

### 5.1 텍스트 삽입 흐름

```mermaid
sequenceDiagram
    participant UI as UI Layer
    participant VM as TextEditorViewModel
    participant TEE as TextEditorEngineImpl
    participant PARA as Paragraph
    participant RUN as Run
    participant LE as LayoutEngine

    UI->>VM: insertText("A")
    VM->>TEE: insertText("A")

    TEE->>TEE: Get cursorPosition.offset
    TEE->>PARA: mapToRun(paragraphOffset)
    PARA-->>TEE: (targetRun, runOffset)

    alt Format Mismatch
        TEE->>RUN: split(runOffset) [if needed]
        TEE->>TEE: Create new Run with desired format
        TEE->>PARA: addElement(newRun, index)
    else Format Match
        TEE->>RUN: insertText(runOffset, "A")
    end

    TEE->>TEE: Update cursorPosition
    TEE->>LE: invalidate(paragraph)
    TEE->>TEE: mergeAdjacentRunsWithSameFormat(paragraph)

    TEE-->>VM: return
    VM->>VM: updateCursorPosition()
    VM->>UI: triggerRender()
```

**핵심 로직**:
1. Paragraph offset -> Run 매핑 (내부 처리)
2. 서식 비교 후 분할 또는 직접 삽입
3. 커서 위치 업데이트 (Paragraph offset 기준)
4. 레이아웃 무효화
5. 인접 Run 자동 병합 (메모리 최적화)

### 5.2 서식 적용 흐름 (선택 영역)

```mermaid
sequenceDiagram
    participant VM as TextEditorViewModel
    participant SM as SelectionManagerImpl
    participant TEE as TextEditorEngineImpl
    participant PARA as Paragraph
    participant RUN as Run

    VM->>SM: applyFormatToSelection(format)
    SM->>SM: Get Range from State Machine
    SM->>SM: Get currentParagraph
    SM->>TEE: applyFormatToRange(paragraph, start, end, format)

    TEE->>PARA: mapToRun(startOffset)
    TEE->>PARA: mapToRun(endOffset)

    alt Same Run
        alt Full Run
            TEE->>RUN: format = newFormat
        else Partial Run
            TEE->>TEE: splitRunAndApplyFormat()
        end
    else Multi Run
        TEE->>RUN: Split start Run [if needed]
        TEE->>RUN: Split end Run [if needed]
        loop Middle Runs
            TEE->>RUN: format = newFormat
        end
    end

    TEE->>TEE: mergeAdjacentRunsWithSameFormat()
    TEE->>LE: invalidate(paragraph)
```

### 5.3 선택 영역 처리

**State Machine (SSoT)**:

```mermaid
stateDiagram-v2
    [*] --> None

    None --> Range: Long Press / Handle Drag End<br/>(start != end)
    Range --> Hidden: Handle Drag Start / Scroll Start
    Hidden --> Range: Handle Drag End<br/>(start != end)
    Range --> None: Tap outside / Text Change
    Hidden --> None: Tap outside<br/>(start == end)

    note right of Range
        Context Menu 표시
        Selection Highlight 표시
        Selection Handles 표시
    end note

    note right of Hidden
        Range 정보 보존
        Menu만 숨김
    end note
```

**SelectionState 정의**:
- `None`: 선택 없음
- `Range(start, end, bounds)`: 활성 선택
- `Hidden(previousRange)`: Drag/Scroll 중 임시 숨김

---

## 6. 핵심 인터페이스

### 6.1 주요 public 메서드

#### TextEditorEngine

| 메서드 | 파라미터 | 반환 | 설명 |
|--------|---------|------|------|
| `insertText` | text: String | void | 커서 위치에 텍스트 삽입 |
| `deleteText` | direction: DeleteDirection | void | 텍스트 삭제 (Backspace/Delete) |
| `handleKeyInput` | keyInput: KeyInput | Boolean | 키 입력 처리 (Enter, 화살표 등) |
| `moveCursor` | direction: CursorDirection | void | 커서 이동 (LEFT/RIGHT) |
| `setCursorPosition` | position: DocumentPosition | void | 커서 위치 직접 설정 (터치) |
| `getCursorPosition` | - | CursorPosition | 현재 커서 위치 반환 |
| `applyFormat` | format: SimpleTextFormat | void | 다음 입력에 적용할 서식 설정 |
| `applyAlignment` | alignment: TextAlignment | void | Paragraph 정렬 변경 |
| `createNewParagraph` | - | void | 새 단락 생성 (Enter) |
| `getDocument` | - | Document | 현재 Document 반환 |
| `deleteRange` | paragraph, start, end | void | 선택 영역 삭제 |
| `applyFormatToRange` | paragraph, start, end, format | void | 선택 영역 서식 적용 |

#### SelectionManager

| 메서드 | 파라미터 | 반환 | 설명 |
|--------|---------|------|------|
| `hasSelection` | - | Boolean | 선택 영역 존재 여부 |
| `clearSelection` | - | void | 선택 해제 (None 전이) |
| `deleteSelection` | - | Boolean | 선택 텍스트 삭제 |
| `copySelection` | - | String? | 선택 텍스트 복사 |
| `pasteAtSelection` | text: String | void | 선택 위치에 붙여넣기 |
| `applyFormatToSelection` | format: TextFormat | Boolean | 선택 영역 서식 적용 |
| `getSelectionBounds` | - | RectEMU? | 선택 영역 bounds (EMU) |

#### SelectionManagerImpl (State Machine API)

| 메서드 | 파라미터 | 반환 | 설명 |
|--------|---------|------|------|
| `transitionToRange` | paragraph, start, end, bounds | void | None/Hidden -> Range 전이 |
| `transitionToHidden` | preserveRange? | void | Range -> Hidden 전이 |
| `transitionToNone` | reason: String | void | Any -> None 전이 |
| `transitionFromHidden` | paragraph, start, end, bounds | void | Hidden -> Range/None 전이 |
| `shouldShowContextMenu` | - | Boolean | Context Menu 표시 여부 |
| `shouldShowSelectionHighlight` | - | Boolean | Highlight 표시 여부 |
| `shouldShowSelectionHandles` | - | Boolean | Handles 표시 여부 |

### 6.2 이벤트/콜백

**TextEditorViewModel 이벤트**:

| StateFlow | 타입 | 용도 |
|-----------|------|------|
| `cursorPosition` | `StateFlow<CursorPosition?>` | 커서 위치 변경 알림 |
| `currentFormat` | `StateFlow<SimpleTextFormat>` | 현재 서식 상태 |
| `selectionState` | `StateFlow<Selection?>` | 선택 영역 상태 |
| `renderTrigger` | `SharedFlow<Unit>` | 렌더링 요청 |

**CursorManager 콜백**:
- `setRenderCallback(callback: () -> Unit)`: 커서 깜빡임 시 렌더링 트리거

---

## 7. 의존성

### 7.1 내부 의존성 (다른 모듈)

```mermaid
graph LR
    TEM[Text Editor Module] --> LM[Layout Module]
    TEM --> DM[Document Management Module]
    RM[Rendering Module] --> TEM
    UM[UI Module] --> TEM

    TEM --> |"LayoutEngine<br/>PositionCalculator"| LM
    TEM --> |"DocumentRepository<br/>Interface"| DM
    RM --> |"Document<br/>CursorPosition"| TEM
    UM --> |"TextEditorViewModel"| TEM
```

| 의존 모듈 | 의존하는 컴포넌트 | 용도 |
|----------|-----------------|------|
| Layout Module | LayoutEngine, PositionCalculator | 레이아웃 무효화, 좌표 변환 |
| Document Management | DocumentRepository (Interface) | 문서 저장/로드 (인터페이스만) |

### 7.2 외부 의존성 (라이브러리)

| 라이브러리 | 버전 | 용도 |
|-----------|------|------|
| kotlinx-coroutines | 1.9.0 | StateFlow, Coroutine |
| kotlinx-serialization | 1.7.3 | Document 직렬화 |
| androidx.lifecycle | 2.8.7 | ViewModel, viewModelScope |

---

## 8. 설계 결정

### 8.1 주요 결정 및 근거

#### Decision 1: Paragraph Offset 기반 커서/선택 (vs Run 기반)

**결정**: CursorPosition은 Paragraph 전체 텍스트의 offset을 사용

**근거**:
- **업계 표준 부합**: MS Word (Character Position), Google Docs (Absolute Index)
- **단순성**: Run 경계 처리 로직 제거 (52-53% 코드 감소)
- **일관성**: 사용자 관점과 내부 구현 일치

**Trade-off**:
- Paragraph -> Run 매핑 오버헤드 (O(n), n = Run 개수, 무시 가능)

#### Decision 2: State Machine SSoT for Selection

**결정**: SelectionManagerImpl에서 SelectionState State Machine을 SSoT로 사용

**근거**:
- **명시적 상태 관리**: None, Range, Hidden 상태 명확
- **UI 일관성**: Context Menu, Highlight, Handles 표시 여부 자동 결정
- **디버깅 용이**: 상태 전이 로깅

**구현**:
```kotlin
sealed class SelectionState {
    object None : SelectionState()
    data class Range(val start: Int, val end: Int, val bounds: RectF) : SelectionState()
    data class Hidden(val previousRange: Range) : SelectionState()
}
```

#### Decision 3: Run 자동 분할/병합

**결정**: 서식 변경 시 Run 자동 분할, 편집 후 동일 서식 Run 자동 병합

**근거**:
- **메모리 최적화**: 불필요한 Run 파편화 방지
- **직관적 동작**: 사용자 입력과 일치하는 Run 구조
- **.docx 호환성**: 최적화된 Run 구조로 파일 크기 감소

**구현**: `mergeAdjacentRunsWithSameFormat(paragraph)`

#### Decision 4: 양방향 참조 (Bidirectional Reference)

**결정**: Document <-> Section, Section <-> Paragraph, Paragraph <-> Run 양방향 참조

**근거**:
- **탐색 효율성**: 상위 노드 접근 O(1)
- **편집 작업 단순화**: Run에서 Paragraph 직접 접근 가능

**Trade-off**:
- 직렬화 복잡도: `@Transient`로 순환 참조 방지
- 메모리 사용량: 미미 (참조만 저장)

#### Decision 5: SimpleTextFormat vs TextFormat

**결정**: UI 레이어는 SimpleTextFormat, Domain 레이어는 TextFormat 사용

**근거**:
- **관심사 분리**: UI는 간소화된 3단계 FontSize, Domain은 half-points
- **타입 안전성**: 레이어 간 명확한 데이터 변환
- **확장성**: Phase별 서식 추가 용이

**변환**: `SimpleTextFormat.toTextFormat()`, `SimpleTextFormat.fromTextFormat()`

---

## 9. 현재 상태 및 제약사항

### 9.1 구현 완료 기능 (Phase 1-2.5)

**Phase 1 완료**:
- [x] Document, Section, Paragraph, Run 도메인 모델
- [x] 기본 텍스트 삽입/삭제
- [x] 커서 이동 (LEFT, RIGHT)
- [x] 기본 서식 적용 (Bold, Italic, Underline, FontSize, FontFamily)
- [x] Paragraph 정렬 (LEFT, CENTER, RIGHT, JUSTIFY)
- [x] 새 단락 생성 (Enter)
- [x] Run 자동 분할/병합

**Phase 2 완료**:
- [x] 선택 영역 관리 (단일 Paragraph)
- [x] 선택 영역 삭제/복사/붙여넣기
- [x] 선택 영역 서식 적용
- [x] State Machine SSoT (SelectionState)
- [x] Context Menu 통합

### 9.2 알려진 제약사항

| 제약사항 | 현재 상태 | 계획 |
|---------|----------|------|
| 멀티 Paragraph 선택 | 미지원 | Phase 3+ |
| 커서 UP/DOWN 이동 | 미구현 | Phase 2+ |
| Undo/Redo | 미구현 | Phase 3 |
| 찾기/바꾸기 | 미구현 | Phase 3 |
| 글머리 기호/번호 매기기 | 미구현 | Phase 3 |
| 줄 간격 세밀 조정 | 제한적 | Phase 2.5+ |

### 9.3 성능 특성

| 메트릭 | 현재 | 목표 |
|--------|------|------|
| 텍스트 삽입 | O(n), n = Run 개수 | O(1) 평균 |
| Run 병합 | O(n) | O(n) |
| 선택 영역 삭제 | O(m), m = 선택 Run 개수 | O(m) |

---

## 10. 관련 문서

### 상위 문서
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0): 전체 시스템 아키텍처

### 관련 Module HLD
- [Layout Module HLD v1.0](/Docs/HLD/Modules/Layout/layout-module-hld-v1.0): 레이아웃 계산, 좌표 변환
- [Rendering Module HLD v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0): 렌더링 파이프라인
- [Document Management Module HLD v1.0](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.0): 파일 I/O, 직렬화
- [Handwriting Module HLD v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0): 손글씨 입력
- [UI Module HLD v1.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.0): 사용자 인터페이스

### 참조 표준
- ISO/IEC 29500 (Office Open XML)

### Jira 이슈
- DOCUNOTE-33: 선택 영역 구현
- DOCUNOTE-58: SelectionState State Machine
- DOCUNOTE-62: State Machine SSoT 마이그레이션
- DOCUNOTE-90: 서식 관련 버그 수정

---

## 부록

### A. KeyCode Mapping

| KeyCode | 처리 | Phase |
|---------|------|-------|
| ENTER | createNewParagraph() | Phase 1 |
| BACKSPACE | deleteText(BACKWARD) | Phase 1 |
| DELETE | deleteText(FORWARD) | Phase 1 |
| ARROW_LEFT | moveCursor(LEFT) | Phase 1 |
| ARROW_RIGHT | moveCursor(RIGHT) | Phase 1 |
| ARROW_UP | - | Phase 2 |
| ARROW_DOWN | - | Phase 2 |

### B. FontSize 매핑

| FontSize enum | Points | Half-points |
|---------------|--------|-------------|
| SMALL | 12 | 24 |
| NORMAL | 14 | 28 |
| LARGE | 18 | 36 |

### C. TextAlignment 매핑

| TextAlignment | .docx w:jc |
|---------------|-----------|
| LEFT | left |
| CENTER | center |
| RIGHT | right |
| JUSTIFY | both |
