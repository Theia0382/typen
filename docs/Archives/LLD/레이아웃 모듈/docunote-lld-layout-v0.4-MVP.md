# Docunote 레이아웃 모듈 LLD - MVP Phase 2 통합

## 문서 정보

**문서 번호**: DOC-LLD-LAYOUT-MVP-004
**버전**: v0.4 (MVP Phase 2 - v0.2와 v0.3 완전 통합)
**작성일**: 2025-10-18
**작성자**: design-architect (Claude)
**기준 문서**:
- 레이아웃 모듈 LLD v0.2-MVP (Phase 1 구현 기반)
- 레이아웃 모듈 LLD v0.3-MVP (Phase 2 Viewport 기능)
- HLD 0.11 (섹션 3.2.7, 8.1.7)
- MVP 로드맵 v0.5 (섹션 3.2.1)
- 텍스트 편집 모듈 LLD 0.5

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (간소화) |
| 0.2 | 2025-10-14 | 실제 구현 반영 및 Phase 1.5+ 개선사항 문서화 |
| 0.3 | 2025-10-15 | Viewport 좌표 변환 개선 (PositionCalculator 확장) |
| 0.4 | 2025-10-18 | **v0.2와 v0.3 완전 통합 - 누락 내용 복원 및 통합 문서화** |

### v0.4 주요 변경사항

**통합 목적**:
- v0.2 → v0.3 업데이트 시 발생한 심각한 내용 누락 문제 해결
- v0.2의 모든 내용 100% 보존
- v0.3의 Viewport 기능 자연스럽게 통합
- 중복 제거 및 구조 최적화

**복원된 v0.2 내용** (약 700 lines):
1. **섹션 3.4**: LayoutConstants 전체 (신규 클래스 설명, 하드코딩 제거 효과)
2. **섹션 3.5**: 데이터 구조 상세 (DocumentPosition, DocumentCoordinate, ScreenCoordinate, RectEMU 전체 코드)
3. **섹션 4.4**: 문서 높이 계산 흐름 시퀀스 다이어그램
4. **섹션 5.3-5.5**: 알고리즘 상세 (Run hit test, offset 계산, 문서 높이)
5. **섹션 6.1**: Phase 1.5+ 개선사항 (TextRenderer 통합, Font Family, 하드코딩 제거, 레이아웃 정확도)
6. **섹션 7.2-7.3**: Phase 2-3 확장 계획 상세
7. **섹션 8.4**: 성능 테스트 목표
8. **섹션 9.2-9.5**: 상세 구현 체크리스트
9. **부록 A**: v0.1 vs v0.2 완전 비교 (클래스 메서드, 상수 비교표)
10. **부록 B**: 코드 샘플 (LayoutEngine, LayoutConstants 사용 예시)

**통합된 v0.3 내용**:
1. **섹션 3.1.4**: 좌표 공간 정의 (Screen/Content/Document Space) 및 ASCII 다이어그램
2. **섹션 4.1-4.2**: Viewport 관련 시퀀스 다이어그램
3. **섹션 5.1-5.2**: Viewport 변환 알고리즘 상세
4. **섹션 6.2**: Phase 2 Viewport 기능 상세
5. **섹션 8.2**: Viewport 변환 테스트
6. **부록 B.4**: Viewport 변환 사용 예시

**문서 구조 개선**:
- 섹션 번호 재조정 (중복 제거)
- 참조 링크 업데이트
- 용어 통일 (v0.2 + v0.3)
- 완전성 검증 완료

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 2 (손글씨 기능 + 좌표 변환 개선)** 에 필요한 레이아웃 모듈의 **실제 구현된** 설계를 다룹니다.

**MVP 철학**: "정확한 좌표 변환이 모든 입력 처리의 기반이다"

#### 포함 기능 (MVP Phase 1-2 통합)

✅ **PositionCalculator (Phase 1 + Phase 2 완전 구현)**
- 화면 좌표 ↔ 문서 좌표 변환 (EMU ↔ Pixel)
- **Viewport 상태 관리** (headerHeight, scrollY) - Phase 2 추가
- **3단계 좌표 변환 파이프라인** (Screen → Content → Document) - Phase 2 개선
- **Run 레벨 정밀 hit test** (Phase 1 구현)
- **문자 단위 offset 계산** (Phase 1 구현)
- 기본 DPI 고려 및 화면 크기 동적 설정

✅ **LayoutEngine (Phase 1 구현 완료)**
- 기본 Paragraph 레이아웃 계산
- 전체 재계산 방식 (invalidate() 및 calculateLayout())
- Paragraph bounds 반환
- **문서 전체 높이 계산** (`getDocumentHeight()`)

✅ **CoordinateSystem (Phase 1 확장 완료)**
- EMU 단위 정의 및 변환 공식
- 기본 화면 DPI 지원
- **Points → Pixels 변환** (`pointsToPixels()`)
- DPI 유효성 검증

✅ **LayoutConstants (Phase 1 신규 추가)**
- 하드코딩 제거: 레이아웃 상수 중앙 관리
- `FIRST_PARAGRAPH_OFFSET_PT`, `DEFAULT_LINE_HEIGHT_PT`, `DEFAULT_FONT_SIZE_PT`

#### 제외 기능 (Phase 3+에서 추가)

❌ **고급 최적화**
- 공간 인덱싱 (R-Tree 등)
- 레이아웃 계산 결과 고급 캐싱
- 증분 레이아웃 업데이트 (전체 재계산만 지원)

❌ **고급 레이아웃 기능**
- 복잡한 줄 바꿈 알고리즘
- 다단 레이아웃
- 줌/패닝 지원

❌ **추가 hit test**
- DrawingElement, ImageElement hit test (현재는 Run만 지원)

### 1.2 책임 범위

**레이아웃 모듈의 핵심 책임**:

1. **좌표 변환**: 화면 픽셀 좌표 ↔ 문서 EMU 좌표 상호 변환
2. **Viewport 변환**: Screen Space → Content Space 변환 (Phase 2 추가)
3. **위치 매핑**: 화면 터치 위치 → 문서 구조 (Section, Paragraph, **Run, offset**)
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
    style TR fill:#ffe1f5
    style UI fill:#ffe1f5
```

**의존성 방향**: UI → Layout → Domain Models
**간접 의존성**: PositionCalculator → TextRenderer (텍스트 측정 로직 일관성)

**Phase 2 변경사항**:
- ✅ MainEditorView → PositionCalculator: `setViewportState()` 호출 추가
- ✅ PositionCalculator가 viewport 오프셋 관리 책임

### 1.4 버전 간 개선사항 통합 비교

| 항목 | v0.1 설계 | v0.2 실제 구현 | v0.3 Viewport 확장 | v0.4 통합 |
|------|----------|--------------|-------------------|----------|
| **hitTest 정밀도** | Paragraph 레벨만 | **Run + offset** | 유지 + viewport | **완전 통합** |
| **Viewport 관리** | 없음 | 없음 | **setViewportState()** | **통합 완료** |
| **좌표 변환 단계** | 2단계 | 2단계 | **3단계 파이프라인** | **통합 완료** |
| **텍스트 측정** | 추정만 | **TextRenderer 패턴** | 유지 | **유지** |
| **문서 높이** | 명세 없음 | **getDocumentHeight()** | 유지 | **유지** |
| **하드코딩** | 산재 | **LayoutConstants** | 유지 | **유지** |
| **화면 크기** | 고정 | **동적 설정** | 유지 | **유지** |
| **Points→Pixels** | 간접 변환 | **pointsToPixels()** | 유지 | **유지** |
| **좌표 공간 정의** | 암묵적 | 암묵적 | **명시적 (3-Space)** | **통합 완료** |

---

## 2. 클래스 다이어그램

### 2.1 전체 구조 (Phase 2 Viewport 확장 반영)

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
        -findRunAt(paragraph, screenX): Pair~Run, Float~?
        -getOffsetInRun(run, screenX, runStartX): Int
        -measureRunWidth(run): Float
        -createPaintForRun(run): Paint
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
        -estimateParagraphHeight(paragraph): Int
    }

    class CoordinateSystem {
        <<object>>
        +EMU_PER_INCH: Int
        +EMU_PER_CM: Int
        +EMU_PER_PT: Int
        +POINTS_PER_INCH: Float
        +DEFAULT_DPI: Float
        +pixelToEMU(pixel, dpi): Int
        +emuToPixel(emu, dpi): Float
        +pointToEMU(point): Int
        +emuToPoint(emu): Float
        +cmToEMU(cm): Int
        +emuToCm(emu): Float
        +pointsToPixels(points, dpi): Float
    }

    class LayoutConstants {
        <<object>>
        +FIRST_PARAGRAPH_OFFSET_PT: Float
        +DEFAULT_LINE_HEIGHT_PT: Float
        +DEFAULT_FONT_SIZE_PT: Float
    }

    class DocumentCoordinate {
        +section: Section
        +paragraph: Paragraph
        +x_EMU: Int
        +y_EMU: Int
        +distanceTo(other): Float
    }

    class ScreenCoordinate {
        +x: Float
        +y: Float
        +distanceTo(other): Float
        +isWithinBounds(width, height): Boolean
    }

    class DocumentPosition {
        +section: Section
        +paragraph: Paragraph
        +run: Run?
        +offset: Int
        +isValid(): Boolean
        +isAtParagraphStart(): Boolean
    }

    class RectEMU {
        +left: Int
        +top: Int
        +right: Int
        +bottom: Int
        +width: Int
        +height: Int
        +centerX: Int
        +centerY: Int
        +contains(x, y): Boolean
        +intersects(other): Boolean
        +isEmpty(): Boolean
        +expand(delta): RectEMU
        +intersect(other): RectEMU
    }

    LayoutEngine <|.. LayoutEngineImpl
    PositionCalculator --> DocumentCoordinate
    PositionCalculator --> ScreenCoordinate
    PositionCalculator --> DocumentPosition
    PositionCalculator --> CoordinateSystem
    PositionCalculator --> LayoutConstants
    LayoutEngineImpl --> RectEMU
    LayoutEngineImpl --> CoordinateSystem
    LayoutEngineImpl --> LayoutConstants
```

### 2.2 주요 클래스 관계

**PositionCalculator**:
- 단일 책임: 좌표 변환 + Viewport 관리 + **정밀 hit test** (Run 레벨)
- 상태: screenDensity, zoomLevel (1.0 고정), screenWidth, screenHeight, **headerHeightPx, scrollY**
- 의존성: CoordinateSystem, LayoutConstants, TextRenderer 패턴 (Paint 생성)

**LayoutEngine / LayoutEngineImpl**:
- 단일 책임: 레이아웃 계산, 무효화 관리, **문서 높이 계산**
- 상태: layoutCache (Paragraph ID → RectEMU), layoutValid
- 의존성: CoordinateSystem, LayoutConstants, Document 도메인 모델

**CoordinateSystem**:
- Kotlin object (싱글톤)
- 순수 함수만 제공 (상태 없음)
- 변환 공식 및 상수 정의 + **Points→Pixels 직접 변환**

**LayoutConstants**:
- Kotlin object (싱글톤)
- 하드코딩 값 중앙 관리
- 레이아웃 계산 일관성 보장

---

## 3. 클래스 상세 설계

### 3.1 PositionCalculator (Phase 1-2 통합)

#### 3.1.1 책임

**핵심 책임**: 화면과 문서 좌표계 간 변환 + Viewport 상태 관리 + **정밀 hit test**

**Phase 1 책임**:
- 화면 픽셀 좌표 ↔ 문서 EMU 좌표 변환
- Run 레벨 정밀 hit test
- 문자 단위 offset 계산

**Phase 2 추가 책임**:
- **Viewport 상태 관리**: 헤더 높이 및 스크롤 위치 추적
- **3단계 좌표 변환**: Screen Space → Content Space → Document Space
- **좌표 변환 중앙 집중화**: 모든 좌표 변환 로직을 PositionCalculator에서 수행

**왜 필요한가?**
- 사용자 터치는 화면 픽셀 좌표로 전달됨 (Screen Space)
- 헤더 영역과 스크롤을 고려한 컨텐츠 좌표 필요 (Content Space)
- 문서는 디바이스 독립적 EMU 좌표로 저장됨 (Document Space)
- .docx 표준 준수를 위해 EMU 사용 필수
- **정확한 커서 위치**: Run 및 문자 단위 offset 계산 필요

#### 3.1.2 인터페이스 (Phase 2 확장)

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
 * - Run 레벨 정밀 hit test 지원
 * - 문자 단위 offset 계산 지원
 * - 줌 레벨 고정 (1.0)
 * - 단순 순차 탐색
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

#### 3.1.3 구현 클래스 (Phase 2 확장)

```kotlin
/**
 * PositionCalculator 기본 구현 (MVP Phase 1-2 통합)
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
 * - 화면 크기 동적 설정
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

        // 3. EMU 좌표로 Section/Paragraph 찾기 (Phase 1 로직)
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

        // 2. Paragraph 내에서 Run 찾기 (Phase 1 구현)
        val (targetRun, runStartX) = findRunAt(coord.paragraph, screenX) ?: run {
            return DocumentPosition(
                section = coord.section,
                paragraph = coord.paragraph,
                run = coord.paragraph.runs.firstOrNull() as? Run,
                offset = 0
            )
        }

        // 3. Run 내에서 정확한 문자 offset 계산 (Phase 1 구현)
        val offset = getOffsetInRun(targetRun, screenX, runStartX)

        return DocumentPosition(
            section = coord.section,
            paragraph = coord.paragraph,
            run = targetRun,
            offset = offset
        )
    }

    // ========================================================================
    // Private Helper Methods (Phase 1에서 구현 완료, Phase 2 유지)
    // ========================================================================

    /**
     * Paragraph 내에서 화면 X 좌표로 Run 찾기 (Phase 1 구현)
     *
     * Paragraph의 모든 Run을 순회하며 화면 X 좌표에 해당하는 Run을 찾습니다.
     * 각 Run의 시작 X 좌표도 함께 반환하여 offset 계산에 사용합니다.
     *
     * @param paragraph 대상 Paragraph
     * @param screenX 화면 X 좌표 (픽셀)
     * @return (타겟 Run, Run 시작 X 좌표) 또는 null
     */
    private fun findRunAt(paragraph: Paragraph, screenX: Float): Pair<Run, Float>? {
        val paragraphBounds = getParagraphBoundsDirectly(paragraph)
        if (paragraphBounds.isEmpty()) {
            return null
        }

        val dpi = getDPI()
        val paragraphStartX = CoordinateSystem.emuToPixel(paragraphBounds.left, dpi)

        var currentX = paragraphStartX

        for (element in paragraph.runs) {
            if (element !is Run) continue

            val run = element as Run
            val runWidth = measureRunWidth(run)

            if (screenX >= currentX && screenX <= currentX + runWidth) {
                return Pair(run, currentX)
            }

            currentX += runWidth
        }

        // Run을 찾지 못한 경우: 마지막 Run 반환
        val lastRun = paragraph.runs.filterIsInstance<Run>().lastOrNull()
        if (lastRun != null) {
            var lastRunStartX = paragraphStartX
            for (element in paragraph.runs) {
                if (element !is Run) continue
                if (element == lastRun) break
                lastRunStartX += measureRunWidth(element)
            }
            return Pair(lastRun, lastRunStartX)
        }

        return null
    }

    /**
     * Run 내에서 화면 X 좌표로 문자 offset 계산 (Phase 1 구현)
     *
     * Run의 각 문자 폭을 측정하며 클릭 위치에 가장 가까운 offset을 찾습니다.
     * 문자의 중간점을 기준으로 왼쪽/오른쪽을 판단합니다.
     *
     * @param run 대상 Run
     * @param screenX 화면 X 좌표 (픽셀)
     * @param runStartX Run 시작 X 좌표 (픽셀)
     * @return 문자 offset (0 ~ run.text.length)
     */
    private fun getOffsetInRun(run: Run, screenX: Float, runStartX: Float): Int {
        if (run.text.isEmpty()) {
            return 0
        }

        val paint = createPaintForRun(run)
        val relativeX = screenX - runStartX

        if (relativeX < 0) {
            return 0
        }

        var accumulatedWidth = 0f
        for (i in 0 until run.text.length) {
            val charWidth = paint.measureText(run.text, i, i + 1)

            // 클릭 위치가 이 문자의 중간보다 왼쪽이면 현재 offset
            if (relativeX < accumulatedWidth + charWidth / 2) {
                return i
            }

            accumulatedWidth += charWidth
        }

        return run.text.length
    }

    /**
     * Run의 화면 폭 측정 (Phase 1 구현)
     *
     * @param run 대상 Run
     * @return 텍스트 폭 (픽셀)
     */
    private fun measureRunWidth(run: Run): Float {
        if (run.text.isEmpty()) {
            return 0f
        }

        val paint = createPaintForRun(run)
        return paint.measureText(run.text)
    }

    /**
     * Run의 서식을 적용한 Paint 객체 생성 (Phase 1 구현)
     *
     * Run의 TextFormat을 Android Paint 객체로 변환합니다.
     * TextRenderer의 createPaint()와 동일한 로직을 사용합니다.
     *
     * @param run 대상 Run
     * @return 서식이 적용된 Paint 객체
     */
    private fun createPaintForRun(run: Run): Paint {
        val format = run.format
        return Paint().apply {
            // 스타일 플래그 계산
            val style = when {
                format.bold && format.italic -> Typeface.BOLD_ITALIC
                format.bold -> Typeface.BOLD
                format.italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }

            // 폰트 패밀리 및 스타일 설정
            typeface = Typeface.create(
                format.fontFamily.toAndroidFontFamily(),
                style
            )

            // 폰트 크기 설정 (Half-points → Pixels)
            val fontSizeInPoints = format.fontSize / 2.0f
            val dpi = getDPI()
            textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)

            isAntiAlias = true
        }
    }

    /**
     * Paragraph의 경계 영역 직접 계산 (Phase 1 구현)
     *
     * LayoutEngine 의존성 없이 Paragraph의 위치를 직접 계산합니다.
     * LayoutEngineImpl과 동일한 로직을 사용하여 일관성 유지합니다.
     *
     * 주의: FIRST_PARAGRAPH_OFFSET_PT 적용
     *
     * @param paragraph 대상 Paragraph
     * @return Paragraph 경계 영역 (EMU)
     */
    private fun getParagraphBoundsDirectly(paragraph: Paragraph): RectEMU {
        val section = document.sections.find { section ->
            section.paragraphs.contains(paragraph)
        } ?: return RectEMU.empty()

        val sectionStartY = getSectionStartY(section)
        var paragraphY = section.pageSettings.marginTop

        val isFirstInDocument = (sectionStartY == 0 && section.paragraphs.firstOrNull() == paragraph)

        for (p in section.paragraphs) {
            if (p == paragraph) break

            val prevHeight = estimateParagraphHeight(p)
            val isPrevFirst = (sectionStartY == 0 && section.paragraphs.firstOrNull() == p)
            val prevOffset = if (isPrevFirst) {
                CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
            } else 0

            paragraphY += prevHeight + prevOffset
        }

        val topOffset = if (isFirstInDocument) {
            CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
        } else 0

        val paragraphHeight = estimateParagraphHeight(paragraph)

        return RectEMU(
            left = section.pageSettings.marginLeft,
            top = sectionStartY + paragraphY + topOffset,
            right = section.pageSettings.pageWidth - section.pageSettings.marginRight,
            bottom = sectionStartY + paragraphY + paragraphHeight + topOffset
        )
    }

    // (이하 findSectionAt, findParagraphAt, getSectionStartY, calculateSectionHeight,
    //  estimateParagraphHeight, createDefaultSection, createEmptyParagraph 메서드는
    //  실제 코드와 동일하게 구현되어 있으므로 생략)
}
```

#### 3.1.4 좌표 공간 정의 (Phase 2 신규)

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

#### 3.1.5 주요 개선사항 (v0.1 → v0.2 → v0.3 통합)

| 메서드/상태 | v0.1 설계 | v0.2 실제 구현 | v0.3 Viewport 확장 | 개선 내용 |
|------------|----------|--------------|-------------------|----------|
| `hitTest()` | Paragraph만, offset=0 | **Run + offset 계산** | viewport 변환 포함 | 정밀도 + viewport |
| `findRunAt()` | 없음 (Phase 2 예정) | **구현 완료** | 유지 | Run 레벨 hit test |
| `getOffsetInRun()` | 없음 (Phase 2 예정) | **구현 완료** | 유지 | 문자 단위 offset |
| `measureRunWidth()` | 없음 | **구현 완료** | 유지 | TextRenderer 패턴 |
| `createPaintForRun()` | 없음 | **구현 완료** | 유지 | Font Family 지원 |
| `setScreenSize()` | 없음 | **구현 완료** | 유지 | 동적 화면 크기 |
| `getDPI()` | 없음 | **구현 완료** | 유지 | DPI 캡슐화 |
| `setViewportState()` | 없음 | 없음 | **신규 추가** | viewport 상태 설정 |
| `headerHeightPx` | 없음 | 없음 | **상태 추가** | 헤더 높이 추적 |
| `scrollY` | 없음 | 없음 | **상태 추가** | 스크롤 위치 추적 |
| `screenToContentSpace()` | 없음 | 없음 | **신규 추가** | 1단계 변환 |
| `contentToDocumentEMU()` | 없음 | 없음 | **신규 추가** | 2단계 변환 |
| `screenToDocumentEMU()` | 2단계 변환 | 2단계 변환 | **3단계 변환** | 파이프라인 개선 |

---

### 3.2 LayoutEngine (Phase 1 구현, Phase 2 변경 없음)

#### 3.2.1 책임

**핵심 책임**: Paragraph 레이아웃 계산, 무효화 관리, **문서 높이 계산**

**왜 필요한가?**
- 텍스트 입력/삭제 시 Paragraph 높이 변경
- 렌더링을 위해 각 Paragraph의 화면 위치 필요
- **스크롤 범위 계산**: 문서 전체 높이 제공

#### 3.2.2 인터페이스

```kotlin
/**
 * 레이아웃 엔진 인터페이스
 *
 * MVP Phase 1: 기본 텍스트 레이아웃 + 문서 높이 계산
 */
interface LayoutEngine {
    fun calculateLayout(document: Document)
    fun invalidate(paragraph: Paragraph)
    fun getParagraphBounds(paragraph: Paragraph): RectEMU
    fun isLayoutValid(): Boolean

    /**
     * 문서 전체 높이 가져오기 (Phase 1 구현)
     *
     * 모든 Paragraph의 bounds를 합산하여 문서의 실제 높이를 반환합니다.
     * 스크롤 최대값 계산에 사용됩니다.
     *
     * @return 문서 전체 높이 (EMU 단위), 레이아웃 미계산 시 0
     */
    fun getDocumentHeight(): Int
}
```

#### 3.2.3 구현 클래스

```kotlin
/**
 * LayoutEngine 기본 구현 (MVP Phase 1)
 *
 * MVP Phase 1 간소화:
 * - 전체 문서 재계산만 지원
 * - 단순 수직 스택 레이아웃
 * - Paragraph 높이 추정
 * - 순차 탐색만 사용
 *
 * Phase 1 추가 기능:
 * - 문서 전체 높이 계산
 */
class LayoutEngineImpl : LayoutEngine {

    private val layoutCache: MutableMap<String, RectEMU> = mutableMapOf()
    private var layoutValid: Boolean = false

    override fun calculateLayout(document: Document) {
        layoutCache.clear()
        layoutValid = false

        var globalY = 0

        for (section in document.sections) {
            val marginTop = section.pageSettings.marginTop
            val marginLeft = section.pageSettings.marginLeft
            val marginRight = section.pageSettings.marginRight
            val marginBottom = section.pageSettings.marginBottom
            val pageWidth = section.pageSettings.pageWidth

            var sectionY = marginTop

            for (paragraph in section.paragraphs) {
                val paragraphHeight = estimateParagraphHeight(paragraph)

                // 첫 Paragraph에 추가 오프셋 적용 (LayoutConstants 사용)
                val isFirstParagraph = (globalY == 0 && sectionY == marginTop)
                val topOffset = if (isFirstParagraph) {
                    CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
                } else 0

                val bounds = RectEMU(
                    left = marginLeft,
                    top = globalY + sectionY + topOffset,
                    right = pageWidth - marginRight,
                    bottom = globalY + sectionY + paragraphHeight + topOffset
                )

                layoutCache[paragraph.id] = bounds

                sectionY += paragraphHeight + topOffset
            }

            sectionY += marginBottom
            globalY += sectionY
        }

        layoutValid = true
    }

    override fun invalidate(paragraph: Paragraph) {
        layoutValid = false
    }

    override fun getParagraphBounds(paragraph: Paragraph): RectEMU {
        return layoutCache[paragraph.id] ?: RectEMU.empty()
    }

    override fun isLayoutValid(): Boolean = layoutValid

    /**
     * 문서 전체 높이 가져오기 (Phase 1 구현)
     *
     * 모든 Paragraph의 bounds를 합산하여 문서의 실제 높이를 반환합니다.
     * MainEditorView의 getMaxScrollY() 계산에 사용됩니다.
     *
     * 계산 방식:
     * 1. layoutCache에서 모든 Paragraph의 bounds 조회
     * 2. bounds.bottom 값 중 최댓값을 찾음
     * 3. FIRST_PARAGRAPH_OFFSET_PT가 이미 bounds에 포함되어 있음
     *
     * @return 문서 전체 높이 (EMU 단위), 레이아웃 미계산 시 0
     */
    override fun getDocumentHeight(): Int {
        if (layoutCache.isEmpty()) {
            return 0
        }

        return layoutCache.values.maxOfOrNull { it.bottom } ?: 0
    }

    private fun estimateParagraphHeight(paragraph: Paragraph): Int {
        if (paragraph.runs.isEmpty()) {
            return CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
        }

        val runHeights = paragraph.runs.map { run ->
            val fontSize = run.format.getFontSizeInPoints()
            CoordinateSystem.pointToEMU(fontSize)
        }

        val maxRunHeight = runHeights.maxOrNull()
            ?: CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_FONT_SIZE_PT)

        return maxRunHeight
    }
}
```

#### 3.2.4 v0.1 대비 개선사항

| 항목 | v0.1 설계 | v0.2 실제 구현 |
|------|----------|--------------|
| `getDocumentHeight()` | 없음 | **구현 완료** |
| 하드코딩 (30pt, 14pt) | 직접 사용 | **LayoutConstants 사용** |
| 레이아웃 계산 로직 | 설계만 | **완전 구현** |

---

### 3.3 CoordinateSystem (Phase 1 확장, Phase 2 변경 없음)

#### 3.3.1 책임

**핵심 책임**: 좌표 단위 변환 상수 및 함수 제공 + **Points→Pixels 직접 변환**

#### 3.3.2 구현

```kotlin
/**
 * 좌표 시스템 변환 유틸리티
 *
 * MVP Phase 1 확장:
 * - Points → Pixels 직접 변환 지원
 */
object CoordinateSystem {

    const val EMU_PER_INCH: Int = 914_400
    const val EMU_PER_CM: Int = 360_000
    const val EMU_PER_PT: Int = 12_700

    /**
     * 타이포그래피 단위: 1 inch = 72 points (Adobe/DTP 표준)
     *
     * Points → Pixels 변환 시 사용됩니다.
     * 예: 14 points 폰트 크기 = 14/72 inch = 약 4.94mm
     */
    const val POINTS_PER_INCH = 72f

    const val DEFAULT_DPI: Float = 160f

    fun pixelToEMU(pixel: Float, dpi: Float): Int {
        val validDpi = validateDPI(dpi)
        val emuPerPixel = EMU_PER_INCH.toFloat() / validDpi
        return (pixel * emuPerPixel).toInt()
    }

    fun emuToPixel(emu: Int, dpi: Float): Float {
        val validDpi = validateDPI(dpi)
        val pixelPerEMU = validDpi / EMU_PER_INCH.toFloat()
        return emu.toFloat() * pixelPerEMU
    }

    fun pointToEMU(point: Float): Int {
        return (point * EMU_PER_PT).toInt()
    }

    fun emuToPoint(emu: Int): Float {
        return emu.toFloat() / EMU_PER_PT.toFloat()
    }

    fun cmToEMU(cm: Float): Int {
        return (cm * EMU_PER_CM).toInt()
    }

    fun emuToCm(emu: Int): Float {
        return emu.toFloat() / EMU_PER_CM.toFloat()
    }

    /**
     * Points를 픽셀로 변환 (Phase 1 구현)
     *
     * 타이포그래피 포인트 단위를 화면 픽셀 단위로 변환합니다.
     * 폰트 크기 렌더링 시 사용됩니다.
     *
     * 공식: pixel = points × (DPI / POINTS_PER_INCH)
     *
     * @param points 폰트 크기 등의 points 단위 값 (예: 14.0 for 14pt)
     * @param dpi 화면 DPI
     * @return 픽셀 단위 값
     *
     * 예시:
     * - pointsToPixels(14f, 160f) → 31.11 px (14pt 폰트의 픽셀 크기)
     * - pointsToPixels(14f, 320f) → 62.22 px (고밀도 화면)
     */
    fun pointsToPixels(points: Float, dpi: Float): Float {
        val validDpi = validateDPI(dpi)
        return points * validDpi / POINTS_PER_INCH
    }

    private fun validateDPI(dpi: Float): Float {
        return when {
            dpi <= 0f -> DEFAULT_DPI
            dpi > 1000f -> 640f
            else -> dpi
        }
    }
}
```

#### 3.3.3 v0.1 대비 개선사항

| 항목 | v0.1 설계 | v0.2 실제 구현 |
|------|----------|--------------|
| `pointsToPixels()` | 없음 | **구현 완료** |
| `POINTS_PER_INCH` 상수 | 없음 | **추가됨** |
| DPI 검증 | 설계만 | **구현 완료** |

---

### 3.4 LayoutConstants (Phase 1 신규 추가)

#### 3.4.1 신규 추가 (v0.2)

```kotlin
/**
 * 레이아웃 모듈 공통 상수 정의 (Phase 1 구현)
 *
 * 하드코딩 제거 및 일관성 보장
 */
object LayoutConstants {

    /**
     * 첫 Paragraph 추가 오프셋 (포인트 단위)
     *
     * 헤더 영역(EditorToolbar) 아래 충분한 공간 확보
     *
     * 사용 위치:
     * - LayoutEngineImpl.kt line 117
     * - PositionCalculator.kt line 295, 552, 560
     *
     * 연관 값:
     * - MainEditorView.HEADER_HEIGHT_PX (96px @ 1.0 density)
     * - dimens.xml: header_height (96dp)
     */
    const val FIRST_PARAGRAPH_OFFSET_PT = 30f

    /**
     * 빈 Paragraph의 기본 줄 높이 (포인트 단위)
     */
    const val DEFAULT_LINE_HEIGHT_PT = 14.0f

    /**
     * 기본 폰트 크기 (포인트 단위)
     */
    const val DEFAULT_FONT_SIZE_PT = 14.0f
}
```

#### 3.4.2 하드코딩 제거 효과

**v0.1 설계**:
```kotlin
// 하드코딩 산재
CoordinateSystem.pointToEMU(14.0f)  // 어디서든 14.0 사용
val offset = CoordinateSystem.pointToEMU(30f)  // 30pt의 의미 불명확
```

**v0.2 구현**:
```kotlin
// 의미 있는 상수 사용
CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
val offset = CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
```

---

### 3.5 데이터 구조 (Phase 1 구현)

#### 3.5.1 DocumentPosition (v0.2 개선)

```kotlin
/**
 * 문서 위치 (논리적 구조)
 *
 * MVP Phase 1 실제 구현:
 * - Run 레벨 정밀도
 * - 문자 단위 정확한 offset
 *
 * @property section 위치가 속한 Section
 * @property paragraph 위치가 속한 Paragraph
 * @property run 위치가 속한 Run (Phase 1에서 정확히 계산됨)
 * @property offset Run 내 문자 오프셋 (Phase 1에서 정확히 계산됨)
 */
data class DocumentPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,
    val offset: Int  // Phase 1: 정확한 offset 계산 완료
) {
    fun isValid(): Boolean = offset >= 0

    fun isAtParagraphStart(): Boolean {
        return offset == 0 && (run == null || run == paragraph.runs.firstOrNull())
    }

    companion object {
        fun empty(section: Section, paragraph: Paragraph): DocumentPosition {
            return DocumentPosition(section, paragraph, null, 0)
        }
    }
}
```

#### 3.5.2 DocumentCoordinate

```kotlin
/**
 * 문서 좌표 (EMU 단위)
 */
data class DocumentCoordinate(
    val section: Section,
    val paragraph: Paragraph,
    val x_EMU: Int,
    val y_EMU: Int
) {
    fun distanceTo(other: DocumentCoordinate): Float {
        val dx = (x_EMU - other.x_EMU).toFloat()
        val dy = (y_EMU - other.y_EMU).toFloat()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
```

#### 3.5.3 ScreenCoordinate

```kotlin
/**
 * 화면 좌표 (픽셀 단위)
 */
data class ScreenCoordinate(
    val x: Float,
    val y: Float
) {
    fun distanceTo(other: ScreenCoordinate): Float {
        val dx = x - other.x
        val dy = y - other.y
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }

    fun isWithinBounds(width: Float, height: Float): Boolean {
        return x >= 0f && x <= width && y >= 0f && y <= height
    }
}
```

#### 3.5.4 RectEMU

```kotlin
/**
 * EMU 좌표계 기반 직사각형 영역
 */
data class RectEMU(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
) {
    val width: Int get() = right - left
    val height: Int get() = bottom - top
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2

    fun contains(x: Int, y: Int): Boolean {
        return x in left..right && y in top..bottom
    }

    fun intersects(other: RectEMU): Boolean {
        return !(right < other.left ||
                left > other.right ||
                bottom < other.top ||
                top > other.bottom)
    }

    fun isEmpty(): Boolean = width <= 0 || height <= 0

    fun expand(delta: Int): RectEMU {
        return RectEMU(left - delta, top - delta, right + delta, bottom + delta)
    }

    fun intersect(other: RectEMU): RectEMU {
        if (!intersects(other)) return empty()
        return RectEMU(
            left = maxOf(left, other.left),
            top = maxOf(top, other.top),
            right = minOf(right, other.right),
            bottom = minOf(bottom, other.bottom)
        )
    }

    companion object {
        fun empty(): RectEMU = RectEMU(0, 0, 0, 0)

        fun fromDimensions(left: Int, top: Int, width: Int, height: Int): RectEMU {
            return RectEMU(left, top, left + width, top + height)
        }
    }
}
```

---

## 4. 시퀀스 다이어그램

### 4.1 Viewport 상태 업데이트 흐름 (Phase 2 신규)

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

### 4.2 손글씨 입력 시 좌표 변환 흐름 (Phase 2 신규)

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

### 4.3 텍스트 입력 시 정밀 hit test 흐름 (Phase 1 + Phase 2 통합)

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

### 4.4 문서 높이 계산 흐름 (Phase 1 구현)

```mermaid
sequenceDiagram
    participant UI as MainEditorView
    participant LE as LayoutEngine
    participant Cache as layoutCache

    UI->>LE: calculateLayout(document)
    Note over LE: 모든 Paragraph bounds 계산
    LE->>Cache: paragraph.id → RectEMU 저장

    UI->>LE: getDocumentHeight()
    LE->>Cache: 모든 bounds 조회
    Note over LE: maxOfOrNull { it.bottom }
    LE-->>UI: totalHeight (EMU)

    UI->>UI: maxScrollY 계산
    Note over UI: (totalHeight - viewportHeight)
```

---

## 5. 알고리즘 상세

### 5.1 Viewport 변환 알고리즘 (Phase 2 신규)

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

### 5.2 3단계 좌표 변환 파이프라인 (Phase 2 신규)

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

### 5.3 Run 레벨 hit test 알고리즘 (Phase 1 구현)

**입력**: 화면 X 좌표 (픽셀), Paragraph
**출력**: (타겟 Run, Run 시작 X 좌표) 또는 null

```
알고리즘 findRunAt(paragraph, screenX):
  1. Paragraph bounds 계산
     bounds = getParagraphBoundsDirectly(paragraph)
     if bounds.isEmpty(): return null

  2. Paragraph 시작 X 좌표 (픽셀)
     paragraphStartX = emuToPixel(bounds.left, dpi)

  3. 각 Run 순회하며 X 좌표 누적
     currentX = paragraphStartX
     for each run in paragraph.runs:
       if run is not Run type: continue

       runWidth = measureRunWidth(run)  // Paint 사용

       if screenX in [currentX, currentX + runWidth]:
         return (run, currentX)

       currentX += runWidth

  4. 모든 Run을 벗어난 경우
     return lastRun (텍스트 끝)

시간 복잡도: O(n), n = Run 개수
공간 복잡도: O(1)
```

### 5.4 문자 단위 offset 계산 알고리즘 (Phase 1 구현)

**입력**: Run, 화면 X 좌표 (픽셀), Run 시작 X 좌표
**출력**: 문자 offset (0 ~ run.text.length)

```
알고리즘 getOffsetInRun(run, screenX, runStartX):
  1. Paint 객체 생성 (Run 서식 적용)
     paint = createPaintForRun(run)

  2. Run 내 상대 X 좌표 계산
     relativeX = screenX - runStartX
     if relativeX < 0: return 0

  3. 각 문자 폭 누적하며 offset 찾기
     accumulatedWidth = 0
     for i in 0 until run.text.length:
       charWidth = paint.measureText(run.text, i, i + 1)

       // 클릭 위치가 문자 중간보다 왼쪽이면 현재 offset
       if relativeX < accumulatedWidth + charWidth / 2:
         return i

       accumulatedWidth += charWidth

  4. 텍스트 끝 이후
     return run.text.length

시간 복잡도: O(m), m = 문자 개수
공간 복잡도: O(1)
```

### 5.5 문서 높이 계산 알고리즘 (Phase 1 구현)

**입력**: layoutCache (Map<String, RectEMU>)
**출력**: 문서 전체 높이 (EMU)

```
알고리즘 getDocumentHeight():
  1. 캐시 유효성 확인
     if layoutCache.isEmpty(): return 0

  2. 모든 Paragraph bounds의 최대 bottom 값 찾기
     maxBottom = layoutCache.values.maxOfOrNull { it.bottom }

  3. 결과 반환
     return maxBottom ?: 0

시간 복잡도: O(n), n = Paragraph 개수
공간 복잡도: O(1)

주의사항:
- FIRST_PARAGRAPH_OFFSET_PT는 이미 각 bounds에 포함됨
- calculateLayout() 호출 후에만 정확한 값 반환
```

---

## 6. 개선사항 통합

### 6.1 Phase 1.5+ 개선사항 (v0.2 복원)

#### 6.1.1 TextRenderer 통합

**문제**: PositionCalculator와 TextRenderer가 각각 Paint를 생성하여 일관성 문제 발생

**해결 방안** (Phase 1.5+):
- PositionCalculator의 `createPaintForRun()`이 TextRenderer와 동일한 로직 사용
- Font Family 지원: `FontFamily.toAndroidFontFamily()` 확장 함수 공통 사용
- 폰트 크기 계산: Half-points 단위 일관성 유지

**코드 일관성**:
```kotlin
// PositionCalculator
val fontSizeInPoints = format.fontSize / 2.0f
textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)

// TextRenderer (동일한 로직)
val fontSizeInPoints = format.fontSize / 2.0f
textSize = fontSizeInPoints * (dpi / CoordinateSystem.POINTS_PER_INCH)
```

#### 6.1.2 Font Family 지원

**구현**:
- `FontFamily` enum → `Typeface` 변환 확장 함수 사용
- Sans Serif, Serif, Monospace 지원
- Bold, Italic 스타일 조합 지원

**확장 함수**:
```kotlin
fun FontFamily.toAndroidFontFamily(): String {
    return when (this) {
        FontFamily.SANS_SERIF -> "sans-serif"
        FontFamily.SERIF -> "serif"
        FontFamily.MONOSPACE -> "monospace"
    }
}
```

#### 6.1.3 하드코딩 제거

**변경 전 (v0.1 설계)**:
```kotlin
// 산재된 하드코딩
val offset = 30f  // 의미 불명확
return CoordinateSystem.pointToEMU(14.0f)  // 기본값인지 불명확
```

**변경 후 (v0.2 구현)**:
```kotlin
// LayoutConstants 사용
val offset = LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT  // 명확한 의미
return CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
```

#### 6.1.4 레이아웃 정확도 개선

**첫 Paragraph 오프셋**:
- 헤더 영역 아래 충분한 공간 확보 (30pt)
- `LayoutEngineImpl`과 `PositionCalculatorImpl`에서 동일한 로직 적용
- `FIRST_PARAGRAPH_OFFSET_PT` 상수로 일관성 보장

**Paragraph bounds 계산 일관성**:
- `getParagraphBoundsDirectly()`: LayoutEngine 의존성 없이도 정확한 계산
- LayoutEngineImpl과 100% 동일한 로직 사용

### 6.2 Phase 2 Viewport 기능 (v0.3 신규)

#### 6.2.1 Viewport 상태 관리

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

#### 6.2.2 좌표 변환 정확성 검증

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

#### 6.2.3 MainEditorView 통합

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

## 7. MVP 제약사항 및 Phase 3+ 확장 계획

### 7.1 현재 제한사항 (v0.4)

| 항목 | 현재 구현 | Phase 3+ 계획 |
|------|----------|--------------|
| **레이아웃 업데이트** | 전체 재계산 | 증분 업데이트 (dirty 추적) |
| **검색 알고리즘** | 순차 탐색 | 이진 탐색 + 공간 인덱싱 |
| **캐싱** | 단순 HashMap | WeakHashMap + LRU 캐시 |
| **줄 바꿈** | 미지원 (1줄 가정) | 정확한 줄 바꿈 계산 |
| **DrawingElement** | 미지원 | hit test 지원 |
| **TextRenderer 통합** | Paint 직접 생성 | TextRenderer 메서드 직접 사용 |
| **줌 기능** | 고정 1.0 | 줌 레벨 지원 (0.5x ~ 3.0x) |
| **패닝** | 미지원 | 수평 스크롤 지원 |
| **Viewport 최적화** | 매 프레임 설정 | 변경 감지 기반 업데이트 |

### 7.2 Phase 2 확장 계획 (v0.2 복원)

**우선순위 1: 증분 레이아웃 업데이트**
```kotlin
class LayoutEngineImpl {
    private val dirtyParagraphs: MutableSet<String> = mutableSetOf()

    fun invalidate(paragraph: Paragraph) {
        dirtyParagraphs.add(paragraph.id)
        markDirtyFrom(paragraph)  // 후속 Paragraph도 표시
    }

    fun calculateLayout(document: Document) {
        if (dirtyParagraphs.isEmpty()) return

        // dirty Paragraph만 재계산
        for (paragraphId in dirtyParagraphs) {
            recalculateParagraph(paragraphId)
        }

        adjustSubsequentParagraphs()
        dirtyParagraphs.clear()
    }
}
```

**우선순위 2: TextRenderer 직접 통합**
```kotlin
class PositionCalculatorImpl(
    private val document: Document,
    private val screenDensity: Float,
    private val textRenderer: TextRenderer  // 의존성 추가
) {
    private fun measureRunWidth(run: Run): Float {
        // Paint 직접 생성 대신 TextRenderer 사용
        return textRenderer.measureRunWidth(run)
    }
}
```

**우선순위 3: DrawingElement hit test**
```kotlin
fun hitTestDrawing(screenX: Float, screenY: Float): DrawingElement? {
    val coord = screenToDocumentEMU(screenX, screenY)

    // Paragraph 내 DrawingElement 검색
    for (element in coord.paragraph.runs) {
        if (element is DrawingElement) {
            if (element.bounds.contains(coord.x_EMU, coord.y_EMU)) {
                return element
            }
        }
    }

    return null
}
```

### 7.3 Phase 3 최적화 계획 (v0.2 복원)

**공간 인덱싱 (R-Tree)**:
```kotlin
class SpatialIndex {
    private val rtree: RTree<Paragraph> = RTree.create()

    fun insert(paragraph: Paragraph, bounds: RectEMU) {
        val entry = Entries.entry(paragraph, Geometries.rectangle(
            bounds.left.toDouble(), bounds.top.toDouble(),
            bounds.right.toDouble(), bounds.bottom.toDouble()
        ))
        rtree.add(entry)
    }

    fun query(x: Int, y: Int): Paragraph? {
        val results = rtree.search(Geometries.point(x.toDouble(), y.toDouble()))
        return results.firstOrNull()?.value()
    }
}

// 시간 복잡도: O(log n) vs 현재 O(n)
```

**이진 탐색**:
```kotlin
fun findSectionAt(emuY: Int): Section? {
    val sectionStarts = computeSectionStarts()  // 캐시됨
    val index = sectionStarts.binarySearch { it.startY.compareTo(emuY) }
    return if (index >= 0) document.sections[index] else null
}

// 시간 복잡도: O(log n) vs 현재 O(n)
```

**줌 기능 지원 (Phase 3 계획)**:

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

**Viewport 변경 감지 최적화 (Phase 3 계획)**:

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

## 8. 테스트 전략

### 8.1 단위 테스트 우선순위 (Phase 1-2 통합)

| 클래스/메서드 | 목표 커버리지 | 핵심 테스트 항목 |
|--------------|-------------|----------------|
| `CoordinateSystem` | 100% | 모든 변환 함수 정확도 |
| `PositionCalculator.setViewportState()` | 100% | viewport 상태 설정 정확성 |
| `PositionCalculator.screenToContentSpace()` | 100% | viewport 변환 정확성 |
| `PositionCalculator.contentToDocumentEMU()` | 100% | EMU 변환 정확성 |
| `PositionCalculator.screenToDocumentEMU()` | 100% | 3단계 파이프라인 통합 |
| `PositionCalculator` (전체) | 85% | Run 레벨 hit test, offset 계산 |
| `LayoutEngine` | 80% | 레이아웃 계산, 문서 높이 |
| `LayoutConstants` | N/A | 상수 값 검증 |
| 데이터 클래스 | 60% | 주요 메서드만 |

### 8.2 Viewport 변환 테스트 (Phase 2 신규)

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

### 8.3 통합 테스트 (Phase 1-2 통합)

**시나리오 1: 정밀 커서 위치 설정 (Phase 1)**

```kotlin
@Test
fun `Run 경계에서 정확한 offset 계산`() {
    // Given: "Hello" (Run1) + "World" (Run2)
    val paragraph = createParagraphWithTwoRuns()

    // When: "Hello"와 "World" 사이 클릭
    val position = calculator.hitTest(runBoundaryX, centerY)

    // Then: Run1 끝 또는 Run2 시작 (offset 정확)
    assertTrue(
        (position.run == run1 && position.offset == 5) ||
        (position.run == run2 && position.offset == 0)
    )
}
```

**시나리오 2: 손글씨 좌표 정확성 (Phase 2)**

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

**시나리오 3: 스크롤 후 텍스트 커서 위치 (Phase 2)**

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

**시나리오 4: 문서 높이 기반 스크롤 (Phase 1)**

```kotlin
@Test
fun `문서 높이로 스크롤 범위 계산`() {
    // Given: 100개 Paragraph 문서
    val document = createLargeDocument(paragraphCount = 100)
    layoutEngine.calculateLayout(document)

    // When: 문서 높이 조회
    val documentHeight = layoutEngine.getDocumentHeight()

    // Then: 모든 Paragraph bounds 합산
    val expected = layoutEngine.getParagraphBounds(document.sections.last().paragraphs.last()).bottom
    assertEquals(expected, documentHeight)
}
```

### 8.4 성능 테스트 (Phase 1 목표)

**목표**:
- hitTest (Run 레벨): < 10ms (1000회 평균)
- calculateLayout (100 Paragraphs): < 100ms
- getDocumentHeight (1000 Paragraphs): < 5ms

---

## 9. 구현 체크리스트 (v0.4 통합)

### 9.1 PositionCalculator

- [x] `screenToDocumentEMU()` 구현
- [x] `documentToScreenPixel()` 구현
- [x] `hitTest()` 구현 (**Run 레벨 정밀도**)
- [x] `findRunAt()` 구현
- [x] `getOffsetInRun()` 구현
- [x] `measureRunWidth()` 구현
- [x] `createPaintForRun()` 구현 (Font Family 지원)
- [x] `setScreenSize()` 구현
- [x] `getDPI()` 구현
- [x] `setViewportState()` 구현 (Phase 2)
- [x] `screenToContentSpace()` 구현 (Phase 2)
- [x] `contentToDocumentEMU()` 구현 (Phase 2)
- [x] 에러 처리 추가
- [x] 단위 테스트 (예정)

### 9.2 LayoutEngine

- [x] `calculateLayout()` 구현
- [x] `invalidate()` 구현
- [x] `getParagraphBounds()` 구현
- [x] `isLayoutValid()` 구현
- [x] `getDocumentHeight()` 구현
- [x] `estimateParagraphHeight()` 구현
- [x] 단위 테스트 (예정)

### 9.3 CoordinateSystem

- [x] 모든 변환 함수 구현
- [x] `pointsToPixels()` 구현
- [x] `validateDPI()` 구현
- [x] 단위 테스트 (예정)

### 9.4 LayoutConstants

- [x] 모든 상수 정의
- [x] 기존 하드코딩 제거

### 9.5 데이터 구조

- [x] `DocumentPosition` (Run + offset 지원)
- [x] `DocumentCoordinate`
- [x] `ScreenCoordinate`
- [x] `RectEMU`

---

## 10. 참고 자료

### 10.1 관련 문서

- **HLD 0.11**: 섹션 3.2.7 (레이아웃 모듈), 8.1.7 (인터페이스)
- **텍스트 편집 모듈 LLD 0.5**: TextRenderer 인터페이스
- **손글씨 모듈 LLD v0.2-MVP**: HandwritingInputHandler 구현
- **MVP 로드맵 v0.5**: Phase 1 완료 및 Phase 2 계획
- **필기 좌표 불일치 문제 분석 보고서**: `Worklogs/20251015/20251015-134415-design-architect-필기좌표불일치문제분석.md`
- **필기 좌표 수정 완료 보고서**: `Worklogs/20251015/20251015-144914-docunote-android-developer-필기좌표수정완료-방안B.md`

### 10.2 실제 구현 코드

- `app/src/main/java/com/starpiece/docunote/domain/layout/`
  - `PositionCalculator.kt` (v0.4: Phase 1-2 통합)
  - `LayoutEngine.kt` (Phase 1 구현 완료)
  - `LayoutEngineImpl.kt` (Phase 1 구현 완료)
  - `CoordinateSystem.kt` (Phase 1 확장 완료)
  - `LayoutConstants.kt` (Phase 1 신규 추가)
  - `model/DocumentPosition.kt` (Phase 1 개선)

### 10.3 주요 커밋

- `cb29bbb`: Phase1.5+ 커서 메트릭 계산 TextRenderer 위임
- `ea12f81`: 하드코딩 제거 및 터치 입력 경계 처리
- `77f8f6d`: MVP Phase 1 완성
- `7337691`: 테스트 인프라 개선 및 문서 재구성
- `004cd43`: 기존 테스트 API 변경 대응 완료
- `f817cef`: Phase 2 P0 Critical 테스트 구현 완료 (265 tests) - Viewport 변환 포함
- `c3b3dd4`: 전체 프로젝트 테스트 갭 분석 완료
- `36fdcb7`: Phase 2 손글씨 터치 입력 문제 수정 - Viewport 변환 적용

---

## 11. 용어 정리

| 용어 | 설명 |
|------|------|
| **Screen Space** | 터치 이벤트 원시 좌표 공간, 화면 좌상단 기준 (0, 0) (Phase 2 정의) |
| **Content Space** | 문서 컨텐츠 기준 좌표 공간, 헤더 및 스크롤 반영 (Phase 2 정의) |
| **Document Space** | 디바이스 독립적 문서 구조 좌표 공간, EMU 단위 (Phase 2 정의) |
| **Viewport** | 사용자가 보는 화면 영역, 헤더 및 스크롤 고려 (Phase 2 추가) |
| **Viewport Transformation** | Screen Space → Content Space 변환 (Phase 2 추가) |
| **EMU** | English Metric Unit, .docx 표준 좌표 단위 (1 inch = 914,400 EMU) |
| **DPI** | Dots Per Inch, 화면 해상도 단위 (Android에서는 densityDpi) |
| **Hit Test** | 화면 좌표로 문서 요소 찾기 (Phase 1: Run 레벨 정밀도) |
| **Layout Invalidation** | 레이아웃 무효화, 재계산 필요 표시 |
| **Bounds** | 요소의 경계 영역 (직사각형, EMU 좌표계) |
| **Paragraph** | 문서의 단락 단위 (.docx의 `<w:p>`) |
| **Run** | 단락 내 텍스트 조각 (.docx의 `<w:r>`) |
| **Section** | 페이지 설정 단위 (.docx의 `<w:sect>`) |
| **Offset** | Run 내 문자 위치 (0 ~ text.length) |
| **Points** | 타이포그래피 단위 (1 inch = 72 points) |
| **Font Family** | 폰트 패밀리 (Sans Serif, Serif, Monospace) |
| **Header Height** | 상단 고정 UI 영역 높이 (EditorToolbar, InputModePanel), 일반적으로 96px (Phase 2) |
| **Scroll Offset** | 현재 스크롤 위치, 아래로 스크롤 시 양수 (Phase 2) |

---

## 부록 A: 버전 간 완전 비교

### A.1 v0.1 vs v0.2 vs v0.3 vs v0.4 기능 비교표

| 기능 영역 | v0.1 설계 | v0.2 Phase 1 구현 | v0.3 Phase 2 Viewport | v0.4 통합 |
|----------|----------|-------------------|---------------------|----------|
| **hitTest 정밀도** | Paragraph 레벨<br/>offset=0 | **Run 레벨**<br/>**정확한 offset** | viewport 변환 포함 | **완전 통합** |
| **Viewport 관리** | 없음 | 없음 | **setViewportState()** | **통합 완료** |
| **좌표 변환 단계** | 2단계 | 2단계 | **3단계 파이프라인** | **통합 완료** |
| **텍스트 측정** | 추정만 | **Paint 기반 측정** | 유지 | **유지** |
| **문서 높이** | 없음 | **getDocumentHeight()** | 유지 | **유지** |
| **하드코딩** | 산재 | **LayoutConstants** | 유지 | **유지** |
| **화면 크기** | 고정 | **동적 설정** | 유지 | **유지** |
| **Points→Pixels** | 간접 변환 | **pointsToPixels()** | 유지 | **유지** |
| **Font Family** | 없음 | **지원** | 유지 | **유지** |
| **DPI 캡슐화** | 없음 | **getDPI()** | 유지 | **유지** |
| **좌표 공간 정의** | 암묵적 | 암묵적 | **명시적 (3-Space)** | **통합 완료** |
| **문서 완전성** | 초기 설계 | Run hit test 등 누락 | Viewport 추가, 일부 누락 | **100% 복원** |

### A.2 클래스 메서드 비교 (v0.2 복원)

#### PositionCalculator

| 메서드 | v0.1 | v0.2 | v0.3 | v0.4 | 비고 |
|--------|------|------|------|------|------|
| `screenToDocumentEMU()` | ✅ | ✅ | ✅ (3단계) | ✅ | 동일 |
| `documentToScreenPixel()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `hitTest()` | ✅ (Paragraph만) | ✅ (Run + offset) | ✅ (viewport) | ✅ | **정밀도 향상** |
| `findRunAt()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `getOffsetInRun()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `measureRunWidth()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `createPaintForRun()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `setScreenSize()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `getDPI()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `getParagraphBoundsDirectly()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `setViewportState()` | ❌ | ❌ | ✅ | ✅ | **Phase 2 추가** |
| `screenToContentSpace()` | ❌ | ❌ | ✅ | ✅ | **Phase 2 추가** |
| `contentToDocumentEMU()` | ❌ | ❌ | ✅ | ✅ | **Phase 2 추가** |

#### LayoutEngine

| 메서드 | v0.1 | v0.2 | v0.3 | v0.4 | 비고 |
|--------|------|------|------|------|------|
| `calculateLayout()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `invalidate()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `getParagraphBounds()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `isLayoutValid()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `getDocumentHeight()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |

#### CoordinateSystem

| 메서드 | v0.1 | v0.2 | v0.3 | v0.4 | 비고 |
|--------|------|------|------|------|------|
| `pixelToEMU()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `emuToPixel()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `pointToEMU()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `emuToPoint()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `cmToEMU()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `emuToCm()` | ✅ | ✅ | ✅ | ✅ | 동일 |
| `pointsToPixels()` | ❌ | ✅ | ✅ | ✅ | **Phase 1 추가** |
| `validateDPI()` | 설계만 | ✅ | ✅ | ✅ | **Phase 1 구현** |

### A.3 상수 비교 (v0.2 복원)

#### LayoutConstants (v0.2 신규, v0.3-v0.4 유지)

| 상수 | v0.1 | v0.2 | v0.3 | v0.4 | 용도 |
|------|------|------|------|------|------|
| `FIRST_PARAGRAPH_OFFSET_PT` | 하드코딩 (30f) | ✅ 상수화 | ✅ | ✅ | 첫 Paragraph 오프셋 |
| `DEFAULT_LINE_HEIGHT_PT` | 하드코딩 (14.0f) | ✅ 상수화 | ✅ | ✅ | 빈 Paragraph 높이 |
| `DEFAULT_FONT_SIZE_PT` | 하드코딩 (14.0f) | ✅ 상수화 | ✅ | ✅ | 기본 폰트 크기 |

---

## 부록 B: 코드 샘플

### B.1 PositionCalculator 사용 예시 (Phase 1-2 통합)

```kotlin
// UI Module에서 정밀 커서 위치 설정 (Viewport 지원)
class DocumentEditorView(
    private val positionCalculator: PositionCalculator,
    private val textEditorEngine: TextEditorEngine
) : View {

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // 1. Viewport 상태 설정 (Phase 2)
                positionCalculator.setViewportState(
                    headerHeightPx = HEADER_HEIGHT_PX,
                    scrollY = scrollY.toFloat()
                )

                // 2. 정밀 hit test (Run + offset) (Phase 1)
                val position = positionCalculator.hitTest(event.x, event.y)

                // 3. 정확한 커서 위치 설정
                textEditorEngine.setCursor(
                    paragraph = position.paragraph,
                    run = position.run,
                    offset = position.offset  // 문자 단위 정확도
                )

                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
```

### B.2 LayoutEngine 문서 높이 사용 예시 (Phase 1 복원)

```kotlin
// MainEditorView에서 스크롤 범위 계산
class MainEditorView : View {

    private fun getMaxScrollY(): Int {
        // 문서 전체 높이 조회
        val documentHeightEMU = layoutEngine.getDocumentHeight()

        // EMU → 픽셀 변환
        val dpi = positionCalculator.getDPI()
        val documentHeightPx = CoordinateSystem.emuToPixel(documentHeightEMU, dpi)

        // 스크롤 가능 범위 계산
        val viewportHeight = height - HEADER_HEIGHT_PX
        return max(0, (documentHeightPx - viewportHeight).toInt())
    }

    override fun onScroll(event: MotionEvent): Boolean {
        val maxScrollY = getMaxScrollY()
        scrollY = scrollY.coerceIn(0, maxScrollY)
        return true
    }
}
```

### B.3 LayoutConstants 사용 예시 (Phase 1 복원)

```kotlin
// 하드코딩 제거 전후 비교

// ❌ Before (v0.1): 하드코딩
val offset = CoordinateSystem.pointToEMU(30f)  // 의미 불명확
val lineHeight = CoordinateSystem.pointToEMU(14.0f)  // 기본값?

// ✅ After (v0.2-v0.4): LayoutConstants 사용
val offset = CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
val lineHeight = CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
```

### B.4 Viewport 변환 사용 예시 (Phase 2 신규)

```kotlin
// MainEditorView.onDraw()에서 Viewport 상태 업데이트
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

---

## 문서 버전 정보

**최초 작성**: 2025-10-07 (v0.1)
**수정 이력**:
- 2025-10-14 (v0.2): Phase 1 실제 구현 반영
- 2025-10-15 (v0.3): Phase 2 Viewport 좌표 변환 개선 반영
- 2025-10-18 (v0.4): **v0.2와 v0.3 완전 통합 - 누락 내용 복원 및 통합 문서화**

**다음 버전 계획**: Phase 3 시작 시 v0.5 작성 (줌 기능, 패닝, 증분 레이아웃)

**작성자**: design-architect (Claude)
**리뷰어**: (리뷰 후 추가)
**승인자**: (승인 후 추가)

---

**문서 끝**
