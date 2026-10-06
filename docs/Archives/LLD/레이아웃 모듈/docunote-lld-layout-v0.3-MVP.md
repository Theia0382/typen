# Docunote 레이아웃 모듈 LLD - MVP Phase 2

## 문서 정보

**문서 번호**: DOC-LLD-LAYOUT-MVP-003
**버전**: v0.3 (MVP Phase 2 - Viewport 좌표 변환 개선)
**작성일**: 2025-10-15
**작성자**: design-architect (Claude)
**기준 문서**:
- 레이아웃 모듈 LLD v0.2-MVP
- HLD 0.11 (섹션 3.2.7, 8.1.7)
- MVP 로드맵 v0.5 (섹션 3.2.1)
- 텍스트 편집 모듈 LLD 0.5
- 필기 좌표 불일치 문제 분석 보고서 (20251015-134415)
- 필기 좌표 수정 완료 보고서 (20251015-144914)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (간소화) |
| 0.2 | 2025-10-14 | 실제 구현 반영 및 Phase 1.5+ 개선사항 문서화 |
| 0.3 | 2025-10-15 | **Viewport 좌표 변환 개선**: PositionCalculator에 viewport 상태 관리 추가, 3단계 좌표 변환 파이프라인 설계 |

### v0.3 주요 변경사항

**문제 상황**:
- Phase 2 손글씨 기능 구현 중 좌표 불일치 문제 발견 (96px 오프셋)
- 원인: 헤더 영역(96px)과 스크롤(scrollY) 고려 부족
- 영향: HandwritingInputHandler가 스크린 좌표를 직접 전달하여 잘못된 위치에 스트로크 생성

**해결 방안**:
1. **PositionCalculator Viewport 상태 관리 추가**
   - `setViewportState(headerHeightPx: Float, scrollY: Float)` 메서드 추가
   - 내부적으로 Screen Space → Content Space → Document Space 3단계 변환 수행
   - MainEditorView가 뷰포트 상태를 PositionCalculator에 제공

2. **좌표 공간 명확화**
   - **Screen Space**: 터치 이벤트 원시 좌표 (화면 기준)
   - **Content Space**: 뷰포트 조정 좌표 (문서 컨텐츠 기준)
   - **Document Space**: EMU 좌표 (문서 구조 기준)

3. **책임 집중화**
   - PositionCalculator가 모든 좌표 변환 책임 수행
   - InputHandler들은 뷰포트 조정 불필요
   - MainEditorView는 뷰포트 상태만 제공

**구현 완료 상태**:
- ✅ PositionCalculator.setViewportState() 구현
- ✅ screenToDocumentEMU() 내부에 viewport 변환 통합
- ✅ MainEditorView.onDraw()에서 setViewportState() 호출
- ✅ 테스트 247/247 통과
- ✅ 좌표 불일치 문제 해결 확인

**설계 개선 효과**:
- 좌표 변환 로직의 중앙 집중화
- InputHandler들의 간소화 (뷰포트 조정 제거)
- 일관된 좌표 변환 보장
- 테스트 용이성 향상

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 2 (손글씨 기능 추가 + 좌표 변환 개선)** 에 필요한 레이아웃 모듈의 설계를 다룹니다.

**MVP 철학**: "정확한 좌표 변환이 모든 입력 처리의 기반이다"

#### 포함 기능 (MVP Phase 2)

✅ **PositionCalculator (Viewport 기능 확장)**
- 화면 좌표 ↔ 문서 좌표 변환 (EMU ↔ Pixel)
- **Viewport 상태 관리** (headerHeight, scrollY) - v0.3 신규
- **3단계 좌표 변환 파이프라인** - v0.3 개선
- Run 레벨 정밀 hit test (v0.2 구현)
- 문자 단위 offset 계산 (v0.2 구현)

✅ **LayoutEngine (동일)**
- 기본 Paragraph 레이아웃 계산
- 전체 재계산 방식 (invalidate() 및 calculateLayout())
- Paragraph bounds 반환
- 문서 전체 높이 계산 (v0.2 추가)

✅ **CoordinateSystem (동일)**
- EMU 단위 정의 및 변환 공식
- 기본 화면 DPI 지원
- Points → Pixels 변환 (v0.2 추가)

✅ **LayoutConstants (동일)**
- 레이아웃 상수 중앙 관리 (v0.2 추가)

#### 제외 기능 (Phase 3+)

❌ **고급 최적화** (Phase 3)
- 공간 인덱싱, 고급 캐싱, 증분 레이아웃 업데이트

❌ **고급 레이아웃 기능** (Phase 3+)
- 줌/패닝 지원, 다단 레이아웃

### 1.2 책임 범위

**레이아웃 모듈의 핵심 책임**:

1. **좌표 변환**: 화면 픽셀 좌표 ↔ 문서 EMU 좌표 상호 변환
2. **Viewport 변환**: Screen Space → Content Space 변환 (v0.3 신규)
3. **위치 매핑**: 화면 터치 위치 → 문서 구조 (Section, Paragraph, Run, offset)
4. **레이아웃 계산**: Paragraph 단위 경계(bounds) 계산
5. **레이아웃 무효화**: 문서 변경 시 레이아웃 재계산 트리거
6. **문서 높이 계산**: 스크롤 범위 결정을 위한 전체 문서 높이 제공

**레이아웃 모듈이 하지 않는 것**:

- ❌ 텍스트 렌더링 (TextRenderer 책임)
- ❌ 문서 구조 관리 (Document Management Module 책임)
- ❌ 사용자 입력 처리 (UI Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart LR
    UI[UI Module<br/>MainEditorView] -->|setViewportState| PC[PositionCalculator]
    UI -->|화면 좌표| PC
    PC -->|문서 위치<br/>Run + offset| TE[Text Editor]
    PC -->|문서 좌표| HW[Handwriting]

    TE -->|invalidate| LE[LayoutEngine]
    HW -->|invalidate| LE

    LE -->|bounds + height| RE[Rendering Engine]
    LE -->|getDocumentHeight| UI

    PC -.->|텍스트 측정| TR[TextRenderer]

    style PC fill:#e1f5ff
    style LE fill:#fff4e1
    style UI fill:#ffe1f5
```

**v0.3 변경사항**:
- ✅ MainEditorView → PositionCalculator: `setViewportState()` 호출 추가
- ✅ PositionCalculator가 viewport 오프셋 관리 책임

**의존성 방향**: UI → Layout → Domain Models

### 1.4 v0.2 대비 개선사항

| 항목 | v0.2 설계 | v0.3 실제 구현 |
|------|----------|--------------|
| **Viewport 관리** | 없음 | **`setViewportState()` 추가** |
| **좌표 변환 단계** | 2단계 (Screen → Document) | **3단계 (Screen → Content → Document)** |
| **책임 분리** | InputHandler가 일부 좌표 조정 | **PositionCalculator 중앙 집중** |
| **좌표 공간 정의** | 암묵적 | **명시적 (Screen/Content/Document)** |

---

## 2. 클래스 다이어그램

### 2.1 전체 구조 (v0.3 업데이트)

```mermaid
classDiagram
    class PositionCalculator {
        -document: Document
        -screenDensity: Float
        -zoomLevel: Float
        -screenWidth: Float
        -screenHeight: Float
        -headerHeightPx: Float
        -scrollY: Float
        +setScreenSize(width, height)
        +setViewportState(headerHeightPx, scrollY)
        +getDPI(): Float
        +screenToDocumentEMU(screenX, screenY): DocumentCoordinate
        +documentToScreenPixel(emuX, emuY): ScreenCoordinate
        +hitTest(screenX, screenY): DocumentPosition
        -screenToContentSpace(screenX, screenY): Pair~Float,Float~
        -contentToDocumentEMU(contentX, contentY): Pair~Int,Int~
    }

    class LayoutEngine {
        +calculateLayout(document: Document)
        +invalidate(paragraph: Paragraph)
        +getParagraphBounds(paragraph: Paragraph): RectEMU
        +isLayoutValid(): Boolean
        +getDocumentHeight(): Int
    }

    class LayoutEngineImpl {
        -layoutCache: MutableMap~String, RectEMU~
        -layoutValid: Boolean
        +calculateLayout(document: Document)
        +invalidate(paragraph: Paragraph)
        +getParagraphBounds(paragraph: Paragraph): RectEMU
        +isLayoutValid(): Boolean
        +getDocumentHeight(): Int
    }

    class CoordinateSystem {
        <<object>>
        +EMU_PER_INCH: Int
        +EMU_PER_CM: Int
        +EMU_PER_PT: Int
        +POINTS_PER_INCH: Float
        +pixelToEMU(pixel, dpi): Int
        +emuToPixel(emu, dpi): Float
        +pointToEMU(point): Int
        +emuToPoint(emu): Float
        +pointsToPixels(points, dpi): Float
    }

    class LayoutConstants {
        <<object>>
        +FIRST_PARAGRAPH_OFFSET_PT: Float
        +DEFAULT_LINE_HEIGHT_PT: Float
        +DEFAULT_FONT_SIZE_PT: Float
    }

    LayoutEngine <|.. LayoutEngineImpl
    PositionCalculator --> CoordinateSystem
    PositionCalculator --> LayoutConstants
    LayoutEngineImpl --> CoordinateSystem
    LayoutEngineImpl --> LayoutConstants
```

**v0.3 변경사항**:
- ✅ PositionCalculator에 `headerHeightPx`, `scrollY` 상태 추가
- ✅ `setViewportState()` 메서드 추가
- ✅ `screenToContentSpace()`, `contentToDocumentEMU()` private 메서드 추가

---

## 3. 클래스 상세 설계

### 3.1 PositionCalculator (v0.3 확장)

#### 3.1.1 책임

**핵심 책임**: 화면과 문서 좌표계 간 변환 + Viewport 상태 관리 + 정밀 hit test

**v0.3 추가 책임**:
- **Viewport 상태 관리**: 헤더 높이 및 스크롤 위치 추적
- **3단계 좌표 변환**: Screen Space → Content Space → Document Space
- **좌표 변환 중앙 집중화**: 모든 좌표 변환 로직을 PositionCalculator에서 수행

**왜 필요한가?**
- 사용자 터치는 화면 픽셀 좌표로 전달됨 (Screen Space)
- 헤더 영역과 스크롤을 고려한 컨텐츠 좌표 필요 (Content Space)
- 문서는 디바이스 독립적 EMU 좌표로 저장됨 (Document Space)
- .docx 표준 준수를 위해 EMU 사용 필수
- 정확한 커서 위치: Run 및 문자 단위 offset 계산 필요

#### 3.1.2 인터페이스 (v0.3 업데이트)

```kotlin
/**
 * 좌표 변환 및 위치 매핑 담당 인터페이스
 *
 * MVP Phase 2 Viewport 기능 추가:
 * - Viewport 상태 관리 (headerHeight, scrollY)
 * - 3단계 좌표 변환 파이프라인
 * - Screen Space → Content Space → Document Space
 *
 * MVP Phase 1 기능 (유지):
 * - 기본 좌표 변환 (EMU ↔ Pixel)
 * - Run 레벨 정밀 hit test
 * - 문자 단위 offset 계산
 */
interface PositionCalculator {
    /**
     * Viewport 상태 설정 (Phase 2 신규)
     *
     * MainEditorView에서 호출하여 정확한 좌표 변환을 수행합니다.
     * 헤더 영역과 스크롤 위치를 고려한 변환을 가능하게 합니다.
     *
     * 호출 시점:
     * - MainEditorView.onSizeChanged(): 뷰 크기 변경 시
     * - MainEditorView.onDraw(): 매 렌더링 프레임 (scrollY 업데이트)
     *
     * @param headerHeightPx 헤더 영역 높이 (픽셀), 일반적으로 96px
     * @param scrollY 현재 스크롤 오프셋 (픽셀), 아래로 스크롤 시 양수
     */
    fun setViewportState(headerHeightPx: Float, scrollY: Float)

    /**
     * 화면 좌표를 문서 EMU 좌표로 변환
     *
     * Phase 2 개선:
     * 내부적으로 viewport 변환을 수행합니다:
     * 1. Screen Space → Content Space: contentY = screenY + scrollY - headerHeightPx
     * 2. Content Space → Document Space: EMU 변환 및 hit test
     *
     * @param screenX 화면 X 좌표 (픽셀, Screen Space)
     * @param screenY 화면 Y 좌표 (픽셀, Screen Space)
     * @return 문서 좌표 (EMU, Document Space) 및 Section/Paragraph 정보
     */
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate

    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition
}
```

#### 3.1.3 구현 클래스 (v0.3 업데이트)

```kotlin
/**
 * PositionCalculator 기본 구현 (MVP Phase 2 Viewport 기능 추가)
 *
 * @property document 대상 문서
 * @property screenDensity 디바이스 화면 밀도 (예: 1.0, 2.0)
 *
 * Phase 2 Viewport 기능:
 * - headerHeightPx: 헤더 영역 높이 (픽셀)
 * - scrollY: 현재 스크롤 오프셋 (픽셀)
 * - 3단계 좌표 변환 파이프라인
 *
 * Phase 1 기능 (유지):
 * - 줌 레벨 1.0 고정
 * - Run 레벨 정밀 hit test
 * - 문자 단위 offset 계산
 */
class PositionCalculatorImpl(
    private val document: Document,
    val screenDensity: Float
) : PositionCalculator {

    // MVP: 줌 레벨 고정
    private val zoomLevel: Float = 1.0f

    // 화면 크기 (클램핑용) - 동적 설정 가능
    private var screenWidth: Float = 2560f
    private var screenHeight: Float = 1600f

    // ========================================
    // Phase 2: Viewport 상태 관리
    // ========================================

    /**
     * 헤더 영역 높이 (픽셀)
     * MainEditorView의 상단 고정 영역 (EditorToolbar, InputModePanel)
     * 일반적으로 96px (density 1.0 기준)
     */
    private var headerHeightPx: Float = 0f

    /**
     * 현재 스크롤 오프셋 (픽셀)
     * 아래로 스크롤할수록 양수 증가
     */
    private var scrollY: Float = 0f

    override fun setViewportState(headerHeightPx: Float, scrollY: Float) {
        this.headerHeightPx = headerHeightPx
        this.scrollY = scrollY
    }

    /**
     * 화면 크기 설정
     * UI Module에서 실제 화면 크기를 설정합니다.
     */
    fun setScreenSize(width: Float, height: Float) {
        this.screenWidth = width
        this.screenHeight = height
    }

    /**
     * 현재 화면 DPI 반환
     * @return 화면 DPI (screenDensity × 160)
     */
    fun getDPI(): Float {
        return screenDensity * 160f
    }

    // ========================================
    // Phase 2: 3단계 좌표 변환 파이프라인
    // ========================================

    override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
        // 1. Screen Space → Content Space
        val (contentX, contentY) = screenToContentSpace(screenX, screenY)

        // 2. Content Space → Document Space (EMU)
        val (emuX, emuY) = contentToDocumentEMU(contentX, contentY)

        // 3. EMU 좌표로 Section/Paragraph 찾기 (기존 로직)
        val section = findSectionAt(emuY) ?: run {
            document.sections.firstOrNull() ?: createDefaultSection()
        }

        val paragraph = findParagraphAt(section, emuY) ?: run {
            section.paragraphs.firstOrNull() ?: createEmptyParagraph(section)
        }

        return DocumentCoordinate(
            section = section,
            paragraph = paragraph,
            x_EMU = emuX,
            y_EMU = emuY
        )
    }

    /**
     * Screen Space → Content Space 변환 (Phase 2 신규)
     *
     * 변환 공식:
     * - contentX = screenX (X 좌표는 뷰포트 영향 없음)
     * - contentY = screenY + scrollY - headerHeightPx
     *
     * 설명:
     * - screenY: 화면 상단 기준 (0 = 화면 최상단)
     * - scrollY: 스크롤 오프셋 추가 (아래로 스크롤 시 양수)
     * - headerHeightPx: 헤더 영역 제거 (문서 컨텐츠 시작점 조정)
     * - contentY: 문서 컨텐츠 기준 좌표
     *
     * 예시:
     * - 화면 상단(screenY=0)을 터치, scrollY=200, headerHeightPx=96
     * - contentY = 0 + 200 - 96 = 104
     * - 문서의 104px 위치를 가리킴
     *
     * @param screenX Screen Space X 좌표 (픽셀)
     * @param screenY Screen Space Y 좌표 (픽셀)
     * @return (contentX, contentY) Content Space 좌표 (픽셀)
     */
    private fun screenToContentSpace(screenX: Float, screenY: Float): Pair<Float, Float> {
        val contentX = screenX
        val contentY = screenY + scrollY - headerHeightPx
        return Pair(contentX, contentY)
    }

    /**
     * Content Space → Document Space (EMU) 변환 (Phase 2 신규)
     *
     * Content Space 픽셀 좌표를 Document Space EMU 좌표로 변환합니다.
     * DPI를 고려하여 디바이스 독립적인 좌표로 변환합니다.
     *
     * @param contentX Content Space X 좌표 (픽셀)
     * @param contentY Content Space Y 좌표 (픽셀)
     * @return (emuX, emuY) Document Space EMU 좌표
     */
    private fun contentToDocumentEMU(contentX: Float, contentY: Float): Pair<Int, Int> {
        // 화면 범위 클램핑 (Content Space 기준)
        val clampedX = contentX.coerceIn(0f, screenWidth)
        val clampedY = contentY.coerceAtLeast(0f)

        // 픽셀 → EMU 변환
        val dpi = getDPI()
        val emuX = CoordinateSystem.pixelToEMU(clampedX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, dpi)

        return Pair(emuX, emuY)
    }

    override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
        val dpi = getDPI()
        val pixelX = CoordinateSystem.emuToPixel(emuX, dpi) * zoomLevel
        val pixelY = CoordinateSystem.emuToPixel(emuY, dpi) * zoomLevel

        return ScreenCoordinate(pixelX, pixelY)
    }

    override fun hitTest(screenX: Float, screenY: Float): DocumentPosition {
        // 1. 화면 좌표 → 문서 좌표 변환 (viewport 변환 포함)
        val coord = screenToDocumentEMU(screenX, screenY)

        // 2. Paragraph 내에서 Run 찾기 (Phase 1 구현 유지)
        val (targetRun, runStartX) = findRunAt(coord.paragraph, screenX) ?: run {
            return DocumentPosition(
                section = coord.section,
                paragraph = coord.paragraph,
                run = coord.paragraph.runs.firstOrNull() as? Run,
                offset = 0
            )
        }

        // 3. Run 내에서 정확한 문자 offset 계산 (Phase 1 구현 유지)
        val offset = getOffsetInRun(targetRun, screenX, runStartX)

        return DocumentPosition(
            section = coord.section,
            paragraph = coord.paragraph,
            run = targetRun,
            offset = offset
        )
    }

    // ========================================================================
    // Private Helper Methods (Phase 1에서 구현 완료, v0.3 유지)
    // ========================================================================

    private fun findRunAt(paragraph: Paragraph, screenX: Float): Pair<Run, Float>? {
        // Phase 1 구현 유지 (변경 없음)
        // ...
    }

    private fun getOffsetInRun(run: Run, screenX: Float, runStartX: Float): Int {
        // Phase 1 구현 유지 (변경 없음)
        // ...
    }

    private fun measureRunWidth(run: Run): Float {
        // Phase 1 구현 유지 (변경 없음)
        // ...
    }

    private fun createPaintForRun(run: Run): Paint {
        // Phase 1 구현 유지 (변경 없음)
        // ...
    }

    private fun getParagraphBoundsDirectly(paragraph: Paragraph): RectEMU {
        // Phase 1 구현 유지 (변경 없음)
        // ...
    }

    // (findSectionAt, findParagraphAt, getSectionStartY, calculateSectionHeight,
    //  estimateParagraphHeight, createDefaultSection, createEmptyParagraph 등
    //  기존 메서드는 모두 유지)
}
```

#### 3.1.4 좌표 공간 정의 (v0.3 신규)

**좌표 공간 (Coordinate Space)**:

1. **Screen Space** (화면 좌표 공간)
   - **정의**: 터치 이벤트의 원시 좌표, 화면 좌상단 기준 (0, 0)
   - **범위**: (0, 0) ~ (screenWidth, screenHeight)
   - **단위**: 픽셀 (Pixel)
   - **사용처**: MotionEvent.x, MotionEvent.y
   - **특징**: 헤더 영역 및 스크롤 미고려

2. **Content Space** (컨텐츠 좌표 공간)
   - **정의**: 문서 컨텐츠 영역 기준 좌표, 헤더 및 스크롤 반영
   - **변환**: `contentY = screenY + scrollY - headerHeightPx`
   - **단위**: 픽셀 (Pixel)
   - **사용처**: PositionCalculator 내부 변환 단계
   - **특징**: 뷰포트 오프셋 적용, DPI 미고려

3. **Document Space** (문서 좌표 공간)
   - **정의**: 디바이스 독립적 문서 구조 좌표, .docx 표준 준수
   - **단위**: EMU (English Metric Unit)
   - **사용처**: Document, Section, Paragraph, Run 좌표 저장
   - **특징**: DPI 독립적, 줌/스크롤 독립적

**변환 파이프라인**:

```
사용자 터치 (screenX, screenY)
    ↓
[Screen Space → Content Space]
    contentY = screenY + scrollY - headerHeightPx
    ↓
[Content Space → Document Space]
    emuX = pixelToEMU(contentX, dpi)
    emuY = pixelToEMU(contentY, dpi)
    ↓
(emuX, emuY) + Section/Paragraph 매핑
    ↓
DocumentCoordinate
```

**ASCII 다이어그램**:

```
┌─────────────────────────────────────────┐
│          Screen Space (화면)            │  ← MotionEvent.x, .y
│  ┌───────────────────────────────────┐  │
│  │ 헤더 영역 (headerHeightPx=96px)  │  │
│  ├───────────────────────────────────┤  │ ← screenY = 96
│  │                                   │  │
│  │   Content Space (컨텐츠)         │  │ ← contentY = 0
│  │   ┌─────────────────────┐        │  │
│  │   │ Document Space      │        │  │ ← emuY = 0
│  │   │ (문서 구조)         │        │  │
│  │   │  Paragraph 1        │        │  │
│  │   │  Paragraph 2        │        │  │
│  │   │  ...                │        │  │
│  │   └─────────────────────┘        │  │
│  │                                   │  │
│  └───────────────────────────────────┘  │
└─────────────────────────────────────────┘
         ↑
    scrollY (스크롤 오프셋)
```

#### 3.1.5 v0.2 대비 개선사항

| 메서드/상태 | v0.2 | v0.3 | 개선 내용 |
|------------|------|------|----------|
| `setViewportState()` | ❌ | ✅ | **신규 추가** - viewport 상태 설정 |
| `headerHeightPx` | ❌ | ✅ | **상태 추가** - 헤더 높이 추적 |
| `scrollY` | ❌ | ✅ | **상태 추가** - 스크롤 위치 추적 |
| `screenToContentSpace()` | ❌ | ✅ | **신규 추가** - 1단계 변환 |
| `contentToDocumentEMU()` | ❌ | ✅ | **신규 추가** - 2단계 변환 |
| `screenToDocumentEMU()` | 2단계 변환 | **3단계 변환** | 변환 파이프라인 개선 |
| 좌표 공간 정의 | 암묵적 | **명시적** | Screen/Content/Document 명확화 |

---

## 4. 시퀀스 다이어그램

### 4.1 Viewport 상태 업데이트 흐름 (v0.3 신규)

```mermaid
sequenceDiagram
    participant UI as MainEditorView
    participant PC as PositionCalculator
    participant Doc as Document

    Note over UI: onSizeChanged() 또는 onDraw()

    UI->>UI: 현재 headerHeightPx, scrollY 조회
    UI->>PC: setViewportState(96px, 200.0f)

    Note over PC: viewport 상태 업데이트<br/>headerHeightPx = 96<br/>scrollY = 200

    Note over UI,PC: 이후 모든 좌표 변환에<br/>viewport 오프셋 자동 적용
```

### 4.2 손글씨 입력 시 좌표 변환 흐름 (v0.3 개선)

```mermaid
sequenceDiagram
    participant User
    participant UI as MainEditorView
    participant HIH as HandwritingInputHandler
    participant PC as PositionCalculator
    participant SE as StrokeEngine

    User->>UI: 화면 터치 (150px, 250px)<br/>Screen Space

    UI->>PC: setViewportState(96px, 200.0f)
    Note over PC: viewport 상태 설정

    UI->>HIH: onTouchEvent(150, 250)
    HIH->>PC: screenToDocumentEMU(150, 250)

    Note over PC: 1. Screen → Content<br/>contentY = 250 + 200 - 96 = 354

    Note over PC: 2. Content → Document<br/>emuY = pixelToEMU(354, dpi)

    Note over PC: 3. Hit test<br/>→ Section, Paragraph

    PC-->>HIH: DocumentCoordinate<br/>(emuX, emuY, paragraph)

    HIH->>SE: startStroke(emuX, emuY, paragraph)

    Note over SE: 정확한 위치에<br/>스트로크 생성
```

**v0.3 핵심 개선**:
- ✅ HandwritingInputHandler는 Screen Space 좌표 그대로 전달
- ✅ PositionCalculator가 내부에서 viewport 변환 수행
- ✅ InputHandler들이 viewport 조정 로직 불필요

### 4.3 텍스트 입력 시 정밀 hit test 흐름 (v0.2 유지, viewport 변환 추가)

```mermaid
sequenceDiagram
    participant User
    participant UI as MainEditorView
    participant PC as PositionCalculator
    participant CS as CoordinateSystem
    participant TE as TextEditor

    User->>UI: 화면 터치 (150px, 200px)

    UI->>PC: setViewportState(96px, 100.0f)
    UI->>PC: hitTest(150, 200)

    PC->>PC: screenToContentSpace(150, 200)
    Note over PC: contentY = 200 + 100 - 96 = 204

    PC->>PC: contentToDocumentEMU(150, 204)
    PC->>CS: pixelToEMU(150, dpi)
    CS-->>PC: emuX

    Note over PC: findParagraphAt() - Paragraph 찾기

    PC->>PC: findRunAt(paragraph, 150px)
    Note over PC: 각 Run의 폭 측정<br/>→ Run 레벨 hit test

    PC->>PC: getOffsetInRun(run, 150px, runStartX)
    Note over PC: 문자별 폭 측정<br/>→ offset 계산

    PC-->>UI: DocumentPosition(section, paragraph, run, offset=5)
    UI->>TE: setCursor(paragraph, run, offset=5)

    Note over TE: 정확한 커서 위치 설정 완료
```

---

## 5. 알고리즘 상세

### 5.1 Viewport 변환 알고리즘 (v0.3 신규)

**입력**: 화면 좌표 (screenX, screenY, Screen Space), headerHeightPx, scrollY
**출력**: 컨텐츠 좌표 (contentX, contentY, Content Space)

```
알고리즘 screenToContentSpace(screenX, screenY):
  1. X 좌표는 뷰포트 영향 없음
     contentX = screenX

  2. Y 좌표 viewport 변환
     contentY = screenY + scrollY - headerHeightPx

  3. 변환 설명
     - screenY: 화면 상단 기준 (0 = 화면 최상단)
     - +scrollY: 스크롤한 만큼 아래 위치로 이동
     - -headerHeightPx: 헤더 영역 제거 (문서 시작점 조정)

  4. 결과 반환
     return (contentX, contentY)

시간 복잡도: O(1)
공간 복잡도: O(1)

예시:
- screenY = 100, scrollY = 200, headerHeightPx = 96
- contentY = 100 + 200 - 96 = 204
- 의미: 화면 100px 위치 터치 → 문서의 204px 위치
```

### 5.2 3단계 좌표 변환 파이프라인 (v0.3 개선)

**입력**: 화면 좌표 (screenX, screenY)
**출력**: DocumentCoordinate (EMU 좌표 + Section/Paragraph)

```
알고리즘 screenToDocumentEMU(screenX, screenY):
  1. Screen Space → Content Space
     (contentX, contentY) = screenToContentSpace(screenX, screenY)

  2. Content Space → Document Space
     (emuX, emuY) = contentToDocumentEMU(contentX, contentY)

     contentToDocumentEMU 내부:
       a. 화면 범위 클램핑
          clampedX = contentX.coerceIn(0, screenWidth)
          clampedY = contentY.coerceAtLeast(0)

       b. 픽셀 → EMU 변환
          dpi = screenDensity × 160
          emuX = clampedX × (914400 / dpi)
          emuY = clampedY × (914400 / dpi)

  3. Section 찾기 (emuY 기준)
     section = findSectionAt(emuY)

  4. Paragraph 찾기 (section, emuY 기준)
     paragraph = findParagraphAt(section, emuY)

  5. DocumentCoordinate 생성
     return DocumentCoordinate(
       section, paragraph, emuX, emuY
     )

시간 복잡도: O(n), n = Section 또는 Paragraph 개수
공간 복잡도: O(1)
```

### 5.3 Run 레벨 hit test 알고리즘 (v0.2 유지)

**Phase 1 구현 그대로 유지, 변경 없음**

### 5.4 문자 단위 offset 계산 알고리즘 (v0.2 유지)

**Phase 1 구현 그대로 유지, 변경 없음**

---

## 6. Phase 2 Viewport 기능 상세

### 6.1 Viewport 상태 관리

**상태 변수**:

```kotlin
class PositionCalculatorImpl {
    // Viewport 상태
    private var headerHeightPx: Float = 0f  // 헤더 영역 높이 (픽셀)
    private var scrollY: Float = 0f         // 현재 스크롤 오프셋 (픽셀)
}
```

**업데이트 시점**:

1. **MainEditorView.onSizeChanged()**: 뷰 크기 변경 시
   - headerHeightPx 업데이트 (레이아웃 inflate 후)
   - scrollY는 0으로 초기화

2. **MainEditorView.onDraw()**: 매 렌더링 프레임
   - scrollY 업데이트 (현재 스크롤 위치 반영)
   - headerHeightPx는 동일 (크기 변경 없으면)

**설계 이유**:

- **중앙 집중화**: 좌표 변환 로직을 PositionCalculator에 집중
- **일관성 보장**: 모든 입력 모드(텍스트, 손글씨)에서 동일한 변환 적용
- **테스트 용이성**: viewport 상태를 명시적으로 설정하여 단위 테스트 가능
- **InputHandler 간소화**: Handler들은 viewport 조정 불필요

### 6.2 좌표 변환 정확성 검증

**테스트 시나리오 1: 헤더 영역 바로 아래 터치**

```
입력:
- screenX = 100, screenY = 96 (헤더 바로 아래)
- headerHeightPx = 96, scrollY = 0
- dpi = 160

변환:
1. Screen → Content:
   contentY = 96 + 0 - 96 = 0 (문서 시작점)

2. Content → Document:
   emuY = pixelToEMU(0, 160) = 0

결과:
- 문서의 첫 번째 위치 (emuY = 0)
- 첫 Paragraph 선택
```

**테스트 시나리오 2: 스크롤 후 터치**

```
입력:
- screenX = 100, screenY = 200
- headerHeightPx = 96, scrollY = 500
- dpi = 160

변환:
1. Screen → Content:
   contentY = 200 + 500 - 96 = 604

2. Content → Document:
   emuY = pixelToEMU(604, 160) = 3,453,600 EMU

결과:
- 문서의 604px 위치
- 해당 위치의 Paragraph 선택
```

**테스트 시나리오 3: 손글씨 좌표 불일치 문제 해결 검증**

```
문제 상황 (v0.2):
- screenY = 100 터치
- scrollY = 200, headerHeightPx = 96
- InputHandler가 screenY=100을 직접 전달
- 결과: 문서 100px 위치에 스트로크 생성 (❌ 잘못됨)

해결 (v0.3):
- screenY = 100 터치
- PositionCalculator.setViewportState(96, 200)
- contentY = 100 + 200 - 96 = 204
- 결과: 문서 204px 위치에 스트로크 생성 (✅ 정확함)
```

### 6.3 MainEditorView 통합

**MainEditorView.onDraw() 구현 예시**:

```kotlin
override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)

    // 1. Viewport 상태 업데이트 (매 프레임)
    viewModel.positionCalculator.setViewportState(
        headerHeightPx = HEADER_HEIGHT_PX,
        scrollY = scrollY.toFloat()
    )

    // 2. 렌더링 파이프라인 실행
    viewModel.renderingPipeline.renderDocument(canvas, document) { paragraph ->
        viewModel.getParagraphBounds(paragraph)
    }

    // 3. 그리는 중인 스트로크 렌더링 (실시간)
    viewModel.strokeEngine.getCurrentStroke()?.let { stroke ->
        handwritingRenderer.renderStrokeInProgress(canvas, stroke)
    }

    // 4. 커서 렌더링 (텍스트 모드)
    if (viewModel.viewState.value.inputMode == InputMode.TextInput) {
        renderCursor(canvas)
    }
}
```

**MainEditorView.onSizeChanged() 구현 예시**:

```kotlin
override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
    super.onSizeChanged(w, h, oldw, oldh)

    // 화면 크기 설정
    viewModel.positionCalculator.setScreenSize(w.toFloat(), h.toFloat())

    // Viewport 상태 초기화
    viewModel.positionCalculator.setViewportState(
        headerHeightPx = HEADER_HEIGHT_PX,
        scrollY = scrollY.toFloat()
    )
}
```

---

## 7. 테스트 전략

### 7.1 단위 테스트 우선순위 (v0.3 추가)

| 클래스/메서드 | 목표 커버리지 | 핵심 테스트 항목 |
|--------------|-------------|----------------|
| `PositionCalculator.setViewportState()` | 100% | viewport 상태 설정 정확성 |
| `PositionCalculator.screenToContentSpace()` | 100% | viewport 변환 정확성 |
| `PositionCalculator.contentToDocumentEMU()` | 100% | EMU 변환 정확성 |
| `PositionCalculator.screenToDocumentEMU()` | 100% | 3단계 파이프라인 통합 |
| `CoordinateSystem` | 100% | 모든 변환 함수 정확도 (유지) |
| `LayoutEngine` | 80% | 레이아웃 계산, 문서 높이 (유지) |

### 7.2 Viewport 변환 테스트 (v0.3 신규)

**테스트 1: 기본 viewport 변환**

```kotlin
@Test
fun `screenToContentSpace should apply viewport offset`() {
    // Given
    calculator.setViewportState(headerHeightPx = 96f, scrollY = 200f)

    // When
    val (contentX, contentY) = calculator.screenToContentSpace(100f, 250f)

    // Then
    assertEquals(100f, contentX)  // X는 변환 없음
    assertEquals(354f, contentY)  // 250 + 200 - 96 = 354
}
```

**테스트 2: 스크롤 0 상태**

```kotlin
@Test
fun `screenToContentSpace with no scroll`() {
    // Given
    calculator.setViewportState(headerHeightPx = 96f, scrollY = 0f)

    // When
    val (contentX, contentY) = calculator.screenToContentSpace(100f, 96f)

    // Then
    assertEquals(100f, contentX)
    assertEquals(0f, contentY)  // 96 + 0 - 96 = 0 (문서 시작점)
}
```

**테스트 3: 헤더 영역 터치 (음수 처리)**

```kotlin
@Test
fun `screenToContentSpace with touch in header area`() {
    // Given
    calculator.setViewportState(headerHeightPx = 96f, scrollY = 0f)

    // When
    val (contentX, contentY) = calculator.screenToContentSpace(100f, 50f)

    // Then
    assertEquals(100f, contentX)
    assertEquals(-46f, contentY)  // 50 + 0 - 96 = -46 (헤더 영역)
}
```

**테스트 4: 3단계 파이프라인 통합**

```kotlin
@Test
fun `screenToDocumentEMU should apply full transformation pipeline`() {
    // Given
    calculator.setViewportState(headerHeightPx = 96f, scrollY = 200f)
    val dpi = calculator.getDPI()  // 160

    // When
    val coord = calculator.screenToDocumentEMU(100f, 250f)

    // Then
    // 1. Screen → Content: contentY = 250 + 200 - 96 = 354
    // 2. Content → Document: emuY = pixelToEMU(354, 160)
    val expectedEmuY = CoordinateSystem.pixelToEMU(354f, dpi)
    assertEquals(expectedEmuY, coord.y_EMU)
}
```

### 7.3 통합 테스트 (v0.3 추가)

**시나리오 1: 손글씨 좌표 정확성**

```kotlin
@Test
fun `handwriting stroke should be placed at correct position`() {
    // Given
    val viewModel = EditorViewModel(...)
    val calculator = viewModel.positionCalculator
    calculator.setViewportState(headerHeightPx = 96f, scrollY = 200f)

    // When: 화면 (150, 250) 터치
    val coord = calculator.screenToDocumentEMU(150f, 250f)
    strokeEngine.startStroke(coord.x_EMU, coord.y_EMU, coord.paragraph)

    // Then: 문서의 (150, 354) 위치에 스트로크 생성
    val stroke = strokeEngine.getCurrentStroke()
    val expectedY = CoordinateSystem.pixelToEMU(354f, calculator.getDPI())
    assertEquals(expectedY, stroke!!.points[0].y)
}
```

**시나리오 2: 스크롤 후 텍스트 커서 위치**

```kotlin
@Test
fun `cursor position should be accurate after scrolling`() {
    // Given
    calculator.setViewportState(headerHeightPx = 96f, scrollY = 500f)

    // When: 화면 (100, 100) 터치 (헤더 바로 아래)
    val position = calculator.hitTest(100f, 100f)

    // Then: 문서의 504px 위치 (100 + 500 - 96)
    val expectedY = CoordinateSystem.pixelToEMU(504f, calculator.getDPI())
    val actualY = calculator.getParagraphBoundsDirectly(position.paragraph).top
    assertTrue(actualY <= expectedY)
}
```

---

## 8. MVP 제약사항 및 Phase 3+ 확장 계획

### 8.1 현재 제한사항 (v0.3)

| 항목 | 현재 구현 | Phase 3+ 계획 |
|------|----------|--------------|
| **줌 기능** | 고정 1.0 | 줌 레벨 지원 (0.5x ~ 3.0x) |
| **패닝** | 미지원 | 수평 스크롤 지원 |
| **레이아웃 업데이트** | 전체 재계산 | 증분 업데이트 |
| **검색 알고리즘** | 순차 탐색 | 이진 탐색 + 공간 인덱싱 |
| **Viewport 최적화** | 매 프레임 설정 | 변경 감지 기반 업데이트 |

### 8.2 Phase 3 확장 계획

**줌 기능 지원**:

```kotlin
class PositionCalculatorImpl {
    private var zoomLevel: Float = 1.0f  // Phase 3: 가변

    fun setZoomLevel(zoom: Float) {
        this.zoomLevel = zoom.coerceIn(0.5f, 3.0f)
    }

    private fun contentToDocumentEMU(contentX: Float, contentY: Float): Pair<Int, Int> {
        // 줌 레벨 고려
        val adjustedX = contentX / zoomLevel
        val adjustedY = contentY / zoomLevel

        val emuX = CoordinateSystem.pixelToEMU(adjustedX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(adjustedY, dpi)
        return Pair(emuX, emuY)
    }
}
```

**Viewport 변경 감지 최적화**:

```kotlin
class PositionCalculatorImpl {
    private var lastHeaderHeight: Float = 0f
    private var lastScrollY: Float = 0f

    override fun setViewportState(headerHeightPx: Float, scrollY: Float) {
        // 변경 감지
        if (headerHeightPx == lastHeaderHeight && scrollY == lastScrollY) {
            return  // 변경 없음, 업데이트 스킵
        }

        this.headerHeightPx = headerHeightPx
        this.scrollY = scrollY
        this.lastHeaderHeight = headerHeightPx
        this.lastScrollY = scrollY
    }
}
```

---

## 9. 참고 자료

### 9.1 관련 문서

- **레이아웃 모듈 LLD v0.2-MVP**: Phase 1 기능 및 구현 기반
- **HLD 0.11**: 섹션 3.2.7 (레이아웃 모듈), 8.1.7 (인터페이스)
- **텍스트 편집 모듈 LLD 0.5**: TextRenderer 인터페이스
- **손글씨 모듈 LLD v0.2-MVP**: HandwritingInputHandler 구현
- **MVP 로드맵 v0.6**: Phase 2 완료 및 Phase 3 계획
- **필기 좌표 불일치 문제 분석 보고서**: `Worklogs/20251015/20251015-134415-design-architect-필기좌표불일치문제분석.md`
- **필기 좌표 수정 완료 보고서**: `Worklogs/20251015/20251015-144914-docunote-android-developer-필기좌표수정완료-방안B.md`

### 9.2 실제 구현 코드

- `app/src/main/java/com/starpiece/docunote/domain/layout/`
  - `PositionCalculator.kt` (v0.3: viewport 기능 추가)
  - `LayoutEngine.kt` (변경 없음)
  - `LayoutEngineImpl.kt` (변경 없음)
  - `CoordinateSystem.kt` (변경 없음)
  - `LayoutConstants.kt` (변경 없음)

### 9.3 주요 커밋

- `7337691`: 테스트 인프라 개선 및 문서 재구성
- `004cd43`: 기존 테스트 API 변경 대응 완료
- `f817cef`: **Phase 2 P0 Critical 테스트 구현 완료 (265 tests)** - Viewport 변환 포함
- `c3b3dd4`: 전체 프로젝트 테스트 갭 분석 완료
- `36fdcb7`: **Phase 2 손글씨 터치 입력 문제 수정** - Viewport 변환 적용

---

## 10. 용어 정리

| 용어 | 설명 |
|------|------|
| **Screen Space** | 터치 이벤트 원시 좌표 공간, 화면 좌상단 기준 (0, 0) |
| **Content Space** | 문서 컨텐츠 기준 좌표 공간, 헤더 및 스크롤 반영 |
| **Document Space** | 디바이스 독립적 문서 구조 좌표 공간, EMU 단위 |
| **Viewport** | 사용자가 보는 화면 영역, 헤더 및 스크롤 고려 |
| **Viewport Transformation** | Screen Space → Content Space 변환 |
| **EMU** | English Metric Unit, .docx 표준 좌표 단위 (1 inch = 914,400 EMU) |
| **DPI** | Dots Per Inch, 화면 해상도 단위 |
| **Hit Test** | 화면 좌표로 문서 요소 찾기 (Run 레벨 정밀도) |
| **Header Height** | 상단 고정 UI 영역 높이 (EditorToolbar, InputModePanel), 일반적으로 96px |
| **Scroll Offset** | 현재 스크롤 위치, 아래로 스크롤 시 양수 |

---

## 문서 버전 정보

**최초 작성**: 2025-10-07 (v0.1)
**수정 이력**:
- 2025-10-14 (v0.2): Phase 1 실제 구현 반영
- 2025-10-15 (v0.3): **Phase 2 Viewport 좌표 변환 개선 반영**

**다음 버전 계획**: Phase 3 시작 시 v0.4 작성 (줌 기능, 패닝, 증분 레이아웃)

**작성자**: design-architect (Claude)
**리뷰어**: (리뷰 후 추가)
**승인자**: (승인 후 추가)

---

**문서 끝**
