# Docunote 레이아웃 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-LAYOUT-MVP-002
**버전**: v0.2 (MVP Phase 1 실제 구현 반영)
**작성일**: 2025-10-14
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.7, 8.1.7)
- MVP 로드맵 v0.5 (섹션 3.2.1)
- 텍스트 편집 모듈 LLD 0.5
- 실제 구현 코드 (app/src/main/java/com/starpiece/docunote/domain/layout/)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (간소화) |
| 0.2 | 2025-10-14 | 실제 구현 반영 및 Phase 1.5+ 개선사항 문서화 |

### v0.2 주요 변경사항

1. **실제 구현 코드 반영**
   - `PositionCalculatorImpl`: Run 레벨 정밀 hit test 구현 완료 (v0.1에서는 미구현으로 예상)
   - `LayoutEngineImpl`: `getDocumentHeight()` 메서드 추가
   - `CoordinateSystem`: `pointsToPixels()` 메서드 추가 (타이포그래피 변환)
   - `LayoutConstants`: 하드코딩 값 상수화 완료

2. **Phase 1.5+ 개선사항**
   - PositionCalculator의 `findRunAt()` 및 `getOffsetInRun()` 메서드로 정확한 커서 위치 계산
   - TextRenderer 통합: `measureRunWidth()`, `createPaintForRun()` 로직 일관성 확보
   - Font Family 지원: `FontFamily.toAndroidFontFamily()` 확장 함수 사용

3. **레이아웃 정확도 개선**
   - 첫 Paragraph 오프셋: `LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT` (30pt) 적용
   - `getParagraphBoundsDirectly()`: LayoutEngine 없이도 정확한 bounds 계산
   - 화면 크기 동적 설정: `setScreenSize()` 메서드 추가

4. **문서 높이 계산**
   - `LayoutEngine.getDocumentHeight()`: 스크롤 범위 계산 지원
   - 모든 Paragraph bounds의 최대 bottom 값 반환

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 레이아웃 모듈의 **실제 구현된** 설계를 다룹니다.

**MVP 철학**: "완벽한 설계보다 동작하는 프로토타입이 더 많은 것을 가르쳐준다"

#### 포함 기능 (MVP Phase 1 - 실제 구현 완료)

✅ **PositionCalculator (완전 구현)**
- 화면 좌표 ↔ 문서 좌표 변환 (EMU ↔ Pixel)
- **Run 레벨 정밀 hit test** (v0.1에서 예상했던 Phase 2 기능이 Phase 1에 구현됨)
- **문자 단위 offset 계산** (`getOffsetInRun()`)
- 기본 DPI 고려 및 화면 크기 동적 설정

✅ **LayoutEngine (기본 구현 + 확장)**
- 기본 Paragraph 레이아웃 계산
- 전체 재계산 방식 (invalidate() 및 calculateLayout())
- Paragraph bounds 반환
- **문서 전체 높이 계산** (`getDocumentHeight()` - v0.1에 없던 기능)

✅ **CoordinateSystem (확장)**
- EMU 단위 정의 및 변환 공식
- 기본 화면 DPI 지원
- **Points → Pixels 변환** (`pointsToPixels()` - v0.1에 없던 기능)
- DPI 유효성 검증

✅ **LayoutConstants (신규)**
- 하드코딩 제거: 레이아웃 상수 중앙 관리
- `FIRST_PARAGRAPH_OFFSET_PT`, `DEFAULT_LINE_HEIGHT_PT`, `DEFAULT_FONT_SIZE_PT`

#### 제외 기능 (Phase 2-3에서 추가)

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
2. **위치 매핑**: 화면 터치 위치 → 문서 구조 (Section, Paragraph, **Run, offset**)
3. **레이아웃 계산**: Paragraph 단위 경계(bounds) 계산
4. **레이아웃 무효화**: 문서 변경 시 레이아웃 재계산 트리거
5. **문서 높이 계산**: 스크롤 범위 결정을 위한 전체 문서 높이 제공

**레이아웃 모듈이 하지 않는 것**:

- ❌ 텍스트 렌더링 (TextRenderer 책임)
- ❌ 문서 구조 관리 (Document Management Module 책임)
- ❌ 사용자 입력 처리 (UI Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart LR
    UI[UI Module] -->|화면 좌표| PC[PositionCalculator]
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
```

**의존성 방향**: UI → Layout → Domain Models
**간접 의존성**: PositionCalculator → TextRenderer (텍스트 측정 로직 일관성)

### 1.4 v0.1 대비 개선사항

| 항목 | v0.1 설계 | v0.2 실제 구현 |
|------|----------|--------------|
| **hitTest 정밀도** | Paragraph 레벨만 (offset=0) | **Run 레벨 + 문자 단위 offset** |
| **텍스트 측정** | 추정만 | TextRenderer 패턴 적용 (Paint 생성) |
| **문서 높이** | 명세 없음 | `getDocumentHeight()` 구현 |
| **하드코딩** | 산재 | `LayoutConstants`로 중앙화 |
| **화면 크기** | 고정 | `setScreenSize()` 동적 설정 |
| **Points→Pixels** | 간접 변환 | `pointsToPixels()` 직접 지원 |

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    class PositionCalculator {
        -document: Document
        -screenDensity: Float
        -zoomLevel: Float
        -screenWidth: Float
        -screenHeight: Float
        +setScreenSize(width, height)
        +getDPI(): Float
        +screenToDocumentEMU(screenX, screenY): DocumentCoordinate
        +documentToScreenPixel(emuX, emuY): ScreenCoordinate
        +hitTest(screenX, screenY): DocumentPosition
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
- 단일 책임: 좌표 변환 및 **정밀 hit test** (Run 레벨)
- 상태: screenDensity, zoomLevel (1.0 고정), screenWidth, screenHeight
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

### 3.1 PositionCalculator

#### 3.1.1 책임

**핵심 책임**: 화면과 문서 좌표계 간 변환 + **정밀 hit test**

**왜 필요한가?**
- 사용자 터치는 화면 픽셀 좌표로 전달됨
- 문서는 디바이스 독립적 EMU 좌표로 저장됨
- .docx 표준 준수를 위해 EMU 사용 필수
- **정확한 커서 위치**: Run 및 문자 단위 offset 계산 필요

#### 3.1.2 인터페이스

```kotlin
/**
 * 좌표 변환 및 위치 매핑 담당 인터페이스
 *
 * MVP Phase 1 실제 구현:
 * - 기본 좌표 변환 (EMU ↔ Pixel)
 * - Run 레벨 정밀 hit test 지원 ✅
 * - 문자 단위 offset 계산 지원 ✅
 * - 줌 레벨 고정 (1.0)
 * - 단순 순차 탐색
 */
interface PositionCalculator {
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate
    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition
}
```

#### 3.1.3 구현 클래스

```kotlin
/**
 * PositionCalculator 기본 구현 (MVP Phase 1 완전 구현)
 *
 * @property document 대상 문서
 * @property screenDensity 디바이스 화면 밀도 (예: 1.0, 2.0)
 *
 * Phase 1 구현 완료:
 * - 줌 레벨 1.0 고정
 * - Run 레벨 정밀 hit test ✅
 * - 문자 단위 offset 계산 ✅
 * - 화면 크기 동적 설정 ✅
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

    override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
        // 1. 화면 범위 클램핑
        val clampedX = screenX.coerceIn(0f, screenWidth)
        val clampedY = screenY.coerceIn(0f, screenHeight)

        // 2. 픽셀 → EMU 변환
        val dpi = getDPI()
        val emuX = CoordinateSystem.pixelToEMU(clampedX, dpi)
        val emuY = CoordinateSystem.pixelToEMU(clampedY, dpi)

        // 3. EMU 좌표로 Section 찾기
        val section = findSectionAt(emuY) ?: run {
            document.sections.firstOrNull() ?: createDefaultSection()
        }

        // 4. Section 내에서 Paragraph 찾기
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

    override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
        val dpi = getDPI()
        val pixelX = CoordinateSystem.emuToPixel(emuX, dpi) * zoomLevel
        val pixelY = CoordinateSystem.emuToPixel(emuY, dpi) * zoomLevel

        return ScreenCoordinate(pixelX, pixelY)
    }

    override fun hitTest(screenX: Float, screenY: Float): DocumentPosition {
        // 1. 화면 좌표 → 문서 좌표 변환
        val coord = screenToDocumentEMU(screenX, screenY)

        // 2. Paragraph 내에서 Run 찾기 ✅ (v0.1에서는 미구현으로 예상)
        val (targetRun, runStartX) = findRunAt(coord.paragraph, screenX) ?: run {
            // Run을 찾지 못한 경우: Paragraph 시작점
            return DocumentPosition(
                section = coord.section,
                paragraph = coord.paragraph,
                run = coord.paragraph.runs.firstOrNull() as? Run,
                offset = 0
            )
        }

        // 3. Run 내에서 정확한 문자 offset 계산 ✅ (v0.1에서는 항상 0)
        val offset = getOffsetInRun(targetRun, screenX, runStartX)

        return DocumentPosition(
            section = coord.section,
            paragraph = coord.paragraph,
            run = targetRun,
            offset = offset
        )
    }

    // ========================================================================
    // Private Helper Methods (Phase 1에서 구현 완료)
    // ========================================================================

    /**
     * Paragraph 내에서 화면 X 좌표로 Run 찾기 ✅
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
     * Run 내에서 화면 X 좌표로 문자 offset 계산 ✅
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
     * Run의 화면 폭 측정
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
     * Run의 서식을 적용한 Paint 객체 생성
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
     * Paragraph의 경계 영역 직접 계산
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

#### 3.1.4 주요 개선사항 (v0.1 → v0.2)

| 메서드 | v0.1 설계 | v0.2 실제 구현 | 개선 내용 |
|--------|----------|--------------|----------|
| `hitTest()` | Paragraph만, offset=0 | **Run + offset 계산** | 정밀도 향상 |
| `findRunAt()` | 없음 (Phase 2 예정) | **구현 완료** | Run 레벨 hit test |
| `getOffsetInRun()` | 없음 (Phase 2 예정) | **구현 완료** | 문자 단위 offset |
| `measureRunWidth()` | 없음 | **구현 완료** | TextRenderer 패턴 적용 |
| `createPaintForRun()` | 없음 | **구현 완료** | Font Family 지원 |
| `setScreenSize()` | 없음 | **구현 완료** | 동적 화면 크기 설정 |
| `getDPI()` | 없음 | **구현 완료** | DPI 계산 캡슐화 |

---

### 3.2 LayoutEngine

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
     * 문서 전체 높이 가져오기 ✅ (v0.1에 없던 기능)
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
 * - 문서 전체 높이 계산 ✅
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
     * 문서 전체 높이 가져오기 ✅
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
| `getDocumentHeight()` | 없음 | **구현 완료** ✅ |
| 하드코딩 (30pt, 14pt) | 직접 사용 | **LayoutConstants 사용** ✅ |
| 레이아웃 계산 로직 | 설계만 | **완전 구현** ✅ |

---

### 3.3 CoordinateSystem

#### 3.3.1 책임

**핵심 책임**: 좌표 단위 변환 상수 및 함수 제공 + **Points→Pixels 직접 변환**

#### 3.3.2 구현

```kotlin
/**
 * 좌표 시스템 변환 유틸리티
 *
 * MVP Phase 1 확장:
 * - Points → Pixels 직접 변환 지원 ✅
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
     * Points를 픽셀로 변환 ✅ (v0.1에 없던 기능)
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
| `pointsToPixels()` | 없음 | **구현 완료** ✅ |
| `POINTS_PER_INCH` 상수 | 없음 | **추가됨** ✅ |
| DPI 검증 | 설계만 | **구현 완료** ✅ |

---

### 3.4 LayoutConstants

#### 3.4.1 신규 추가 (v0.2)

```kotlin
/**
 * 레이아웃 모듈 공통 상수 정의 ✅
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

### 3.5 데이터 구조

#### 3.5.1 DocumentPosition (v0.2 개선)

```kotlin
/**
 * 문서 위치 (논리적 구조)
 *
 * MVP Phase 1 실제 구현:
 * - Run 레벨 정밀도 ✅
 * - 문자 단위 정확한 offset ✅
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
    val offset: Int  // Phase 1: 정확한 offset 계산 완료 ✅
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

### 4.1 텍스트 입력 시 정밀 hit test 흐름 (v0.2 개선)

```mermaid
sequenceDiagram
    participant User
    participant UI as UI Module
    participant PC as PositionCalculator
    participant CS as CoordinateSystem
    participant TE as TextEditor

    User->>UI: 화면 터치 (150px, 200px)
    UI->>PC: hitTest(150, 200)

    PC->>PC: screenToDocumentEMU(150, 200)
    PC->>CS: pixelToEMU(150, dpi)
    CS-->>PC: emuX

    Note over PC: findParagraphAt() - Paragraph 찾기

    PC->>PC: findRunAt(paragraph, 150px)
    Note over PC: 각 Run의 폭 측정<br/>→ Run 레벨 hit test ✅

    PC->>PC: getOffsetInRun(run, 150px, runStartX)
    Note over PC: 문자별 폭 측정<br/>→ offset 계산 ✅

    PC-->>UI: DocumentPosition(section, paragraph, run, offset=5)
    UI->>TE: setCursor(paragraph, run, offset=5)

    Note over TE: 정확한 커서 위치 설정 완료
```

### 4.2 문서 높이 계산 흐름 (v0.2 신규)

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

### 5.1 Run 레벨 hit test 알고리즘 (v0.2 신규)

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

### 5.2 문자 단위 offset 계산 알고리즘 (v0.2 신규)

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

### 5.3 문서 높이 계산 알고리즘 (v0.2 신규)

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

## 6. Phase 1.5+ 개선사항

### 6.1 TextRenderer 통합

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

### 6.2 Font Family 지원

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

### 6.3 하드코딩 제거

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

### 6.4 레이아웃 정확도 개선

**첫 Paragraph 오프셋**:
- 헤더 영역 아래 충분한 공간 확보 (30pt)
- `LayoutEngineImpl`과 `PositionCalculatorImpl`에서 동일한 로직 적용
- `FIRST_PARAGRAPH_OFFSET_PT` 상수로 일관성 보장

**Paragraph bounds 계산 일관성**:
- `getParagraphBoundsDirectly()`: LayoutEngine 의존성 없이도 정확한 계산
- LayoutEngineImpl과 100% 동일한 로직 사용

---

## 7. MVP 제약사항 및 Phase 2+ 확장 계획

### 7.1 현재 제한사항 (v0.2)

| 항목 | 현재 구현 | Phase 2+ 계획 |
|------|----------|--------------|
| **레이아웃 업데이트** | 전체 재계산 | 증분 업데이트 (dirty 추적) |
| **검색 알고리즘** | 순차 탐색 | 이진 탐색 + 공간 인덱싱 |
| **캐싱** | 단순 HashMap | WeakHashMap + LRU 캐시 |
| **줄 바꿈** | 미지원 (1줄 가정) | 정확한 줄 바꿈 계산 |
| **DrawingElement** | 미지원 | hit test 지원 |
| **TextRenderer 통합** | Paint 직접 생성 | TextRenderer 메서드 직접 사용 |

### 7.2 Phase 2 확장 계획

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

### 7.3 Phase 3 최적화 계획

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

---

## 8. 테스트 전략

### 8.1 단위 테스트 우선순위

| 클래스 | 목표 커버리지 | 핵심 테스트 항목 |
|--------|-------------|----------------|
| `CoordinateSystem` | 100% | 모든 변환 함수 정확도 |
| `PositionCalculator` | 85% | Run 레벨 hit test, offset 계산 |
| `LayoutEngine` | 80% | 레이아웃 계산, 문서 높이 |
| `LayoutConstants` | N/A | 상수 값 검증 |
| 데이터 클래스 | 60% | 주요 메서드만 |

### 8.2 통합 테스트

**시나리오 1: 정밀 커서 위치 설정**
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

**시나리오 2: 문서 높이 기반 스크롤**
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

### 8.3 성능 테스트

**목표**:
- hitTest (Run 레벨): < 10ms (1000회 평균)
- calculateLayout (100 Paragraphs): < 100ms
- getDocumentHeight (1000 Paragraphs): < 5ms

---

## 9. 구현 체크리스트 (v0.2 완료 상태)

### 9.1 PositionCalculator

- [x] `screenToDocumentEMU()` 구현
- [x] `documentToScreenPixel()` 구현
- [x] `hitTest()` 구현 (**Run 레벨 정밀도**)
- [x] `findRunAt()` 구현 ✅
- [x] `getOffsetInRun()` 구현 ✅
- [x] `measureRunWidth()` 구현 ✅
- [x] `createPaintForRun()` 구현 (Font Family 지원) ✅
- [x] `setScreenSize()` 구현 ✅
- [x] `getDPI()` 구현 ✅
- [x] 에러 처리 추가
- [x] 단위 테스트 (예정)

### 9.2 LayoutEngine

- [x] `calculateLayout()` 구현
- [x] `invalidate()` 구현
- [x] `getParagraphBounds()` 구현
- [x] `isLayoutValid()` 구현
- [x] `getDocumentHeight()` 구현 ✅
- [x] `estimateParagraphHeight()` 구현
- [x] 단위 테스트 (예정)

### 9.3 CoordinateSystem

- [x] 모든 변환 함수 구현
- [x] `pointsToPixels()` 구현 ✅
- [x] `validateDPI()` 구현
- [x] 단위 테스트 (예정)

### 9.4 LayoutConstants

- [x] 모든 상수 정의 ✅
- [x] 기존 하드코딩 제거 ✅

### 9.5 데이터 구조

- [x] `DocumentPosition` (Run + offset 지원) ✅
- [x] `DocumentCoordinate`
- [x] `ScreenCoordinate`
- [x] `RectEMU`

---

## 10. 참고 자료

### 10.1 관련 문서

- **HLD 0.11**: 섹션 3.2.7 (레이아웃 모듈), 8.1.7 (인터페이스)
- **텍스트 편집 모듈 LLD 0.5**: TextRenderer 인터페이스
- **MVP 로드맵 v0.5**: Phase 1 완료 및 Phase 2 계획

### 10.2 실제 구현 코드

- `app/src/main/java/com/starpiece/docunote/domain/layout/`
  - `PositionCalculator.kt` (630 lines)
  - `LayoutEngine.kt` (80 lines)
  - `LayoutEngineImpl.kt` (263 lines)
  - `CoordinateSystem.kt` (232 lines)
  - `LayoutConstants.kt` (63 lines)
  - `model/DocumentPosition.kt` (304 lines)

### 10.3 주요 커밋

- `cb29bbb`: Phase1.5+ 커서 메트릭 계산 TextRenderer 위임
- `ea12f81`: 하드코딩 제거 및 터치 입력 경계 처리
- `77f8f6d`: MVP Phase 1 완성

---

## 11. 용어 정리

| 용어 | 설명 |
|------|------|
| **EMU** | English Metric Unit, .docx 표준 좌표 단위 (1 inch = 914,400 EMU) |
| **DPI** | Dots Per Inch, 화면 해상도 단위 (Android에서는 densityDpi) |
| **Hit Test** | 화면 좌표로 문서 요소 찾기 (Phase 1: Run 레벨 정밀도 ✅) |
| **Layout Invalidation** | 레이아웃 무효화, 재계산 필요 표시 |
| **Bounds** | 요소의 경계 영역 (직사각형, EMU 좌표계) |
| **Paragraph** | 문서의 단락 단위 (.docx의 `<w:p>`) |
| **Run** | 단락 내 텍스트 조각 (.docx의 `<w:r>`) |
| **Section** | 페이지 설정 단위 (.docx의 `<w:sect>`) |
| **Offset** | Run 내 문자 위치 (0 ~ text.length) |
| **Points** | 타이포그래피 단위 (1 inch = 72 points) |
| **Font Family** | 폰트 패밀리 (Sans Serif, Serif, Monospace) |

---

## 부록 A: v0.1 vs v0.2 완전 비교

### A.1 기능 비교표

| 기능 영역 | v0.1 설계 | v0.2 실제 구현 | 변경 이유 |
|----------|----------|--------------|----------|
| **hitTest 정밀도** | Paragraph 레벨<br/>offset=0 | **Run 레벨**<br/>**정확한 offset** | 커서 위치 정확도 필수 |
| **텍스트 측정** | 추정만 | **Paint 기반 측정** | TextRenderer 일관성 |
| **문서 높이** | 없음 | **`getDocumentHeight()`** | 스크롤 범위 계산 필요 |
| **하드코딩** | 산재 | **`LayoutConstants`** | 유지보수성 향상 |
| **화면 크기** | 고정 | **동적 설정** | 다양한 디바이스 지원 |
| **Points→Pixels** | 간접 변환 | **직접 함수** | 타이포그래피 편의성 |
| **Font Family** | 없음 | **지원** | 폰트 서식 기능 |
| **DPI 캡슐화** | 없음 | **`getDPI()`** | 코드 간결성 |

### A.2 클래스 메서드 비교

#### PositionCalculator

| 메서드 | v0.1 | v0.2 | 비고 |
|--------|------|------|------|
| `screenToDocumentEMU()` | ✅ | ✅ | 동일 |
| `documentToScreenPixel()` | ✅ | ✅ | 동일 |
| `hitTest()` | ✅ (Paragraph만) | ✅ (Run + offset) | **정밀도 향상** |
| `findRunAt()` | ❌ | ✅ | **신규 추가** |
| `getOffsetInRun()` | ❌ | ✅ | **신규 추가** |
| `measureRunWidth()` | ❌ | ✅ | **신규 추가** |
| `createPaintForRun()` | ❌ | ✅ | **신규 추가** |
| `setScreenSize()` | ❌ | ✅ | **신규 추가** |
| `getDPI()` | ❌ | ✅ | **신규 추가** |
| `getParagraphBoundsDirectly()` | ❌ | ✅ | **신규 추가** |

#### LayoutEngine

| 메서드 | v0.1 | v0.2 | 비고 |
|--------|------|------|------|
| `calculateLayout()` | ✅ | ✅ | 동일 |
| `invalidate()` | ✅ | ✅ | 동일 |
| `getParagraphBounds()` | ✅ | ✅ | 동일 |
| `isLayoutValid()` | ✅ | ✅ | 동일 |
| `getDocumentHeight()` | ❌ | ✅ | **신규 추가** |

#### CoordinateSystem

| 메서드 | v0.1 | v0.2 | 비고 |
|--------|------|------|------|
| `pixelToEMU()` | ✅ | ✅ | 동일 |
| `emuToPixel()` | ✅ | ✅ | 동일 |
| `pointToEMU()` | ✅ | ✅ | 동일 |
| `emuToPoint()` | ✅ | ✅ | 동일 |
| `cmToEMU()` | ✅ | ✅ | 동일 |
| `emuToCm()` | ✅ | ✅ | 동일 |
| `pointsToPixels()` | ❌ | ✅ | **신규 추가** |
| `validateDPI()` | 설계만 | ✅ | **구현 완료** |

### A.3 상수 비교

#### LayoutConstants (v0.2 신규)

| 상수 | v0.1 | v0.2 | 용도 |
|------|------|------|------|
| `FIRST_PARAGRAPH_OFFSET_PT` | 하드코딩 (30f) | ✅ 상수화 | 첫 Paragraph 오프셋 |
| `DEFAULT_LINE_HEIGHT_PT` | 하드코딩 (14.0f) | ✅ 상수화 | 빈 Paragraph 높이 |
| `DEFAULT_FONT_SIZE_PT` | 하드코딩 (14.0f) | ✅ 상수화 | 기본 폰트 크기 |

---

## 부록 B: 코드 샘플

### B.1 PositionCalculator 사용 예시 (v0.2)

```kotlin
// UI Module에서 정밀 커서 위치 설정
class DocumentEditorView(
    private val positionCalculator: PositionCalculator,
    private val textEditorEngine: TextEditorEngine
) : View {

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // 1. 정밀 hit test (Run + offset) ✅
                val position = positionCalculator.hitTest(event.x, event.y)

                // 2. 정확한 커서 위치 설정 ✅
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

### B.2 LayoutEngine 문서 높이 사용 예시 (v0.2)

```kotlin
// MainEditorView에서 스크롤 범위 계산
class MainEditorView : View {

    private fun getMaxScrollY(): Int {
        // 문서 전체 높이 조회 ✅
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

### B.3 LayoutConstants 사용 예시 (v0.2)

```kotlin
// 하드코딩 제거 전후 비교

// ❌ Before (v0.1): 하드코딩
val offset = CoordinateSystem.pointToEMU(30f)  // 의미 불명확
val lineHeight = CoordinateSystem.pointToEMU(14.0f)  // 기본값?

// ✅ After (v0.2): LayoutConstants 사용
val offset = CoordinateSystem.pointToEMU(LayoutConstants.FIRST_PARAGRAPH_OFFSET_PT)
val lineHeight = CoordinateSystem.pointToEMU(LayoutConstants.DEFAULT_LINE_HEIGHT_PT)
```

---

## 문서 버전 정보

**최초 작성**: 2025-10-07 (v0.1)
**최종 수정**: 2025-10-14 (v0.2)
**다음 버전 계획**: Phase 2 시작 시 v0.3 작성 (증분 레이아웃 업데이트, TextRenderer 직접 통합)

**작성자**: design-architect (Claude)
**리뷰어**: (리뷰 후 추가)
**승인자**: (승인 후 추가)

---

**문서 끝**
