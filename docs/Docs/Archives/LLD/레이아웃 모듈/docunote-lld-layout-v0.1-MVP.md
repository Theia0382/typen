# Docunote 레이아웃 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-LAYOUT-MVP-001
**버전**: v0.1 (MVP Phase 1 간소화 버전)
**작성일**: 2025-10-07
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.7, 8.1.7)
- MVP 로드맵 v0.1 (섹션 3.2.1)
- 텍스트 편집 모듈 LLD 0.5

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (간소화) |

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 레이아웃 모듈의 간소화된 설계를 다룹니다.

**MVP 철학**: "완벽한 설계보다 동작하는 프로토타입이 더 많은 것을 가르쳐준다"

#### 포함 기능 (MVP Phase 1)

✅ **PositionCalculator (기본 구조)**
- 화면 좌표 ↔ 문서 좌표 변환 (EMU ↔ Pixel)
- 간단한 hitTest() (Paragraph 레벨만)
- 기본 DPI 고려

✅ **LayoutEngine (단순 레이아웃)**
- 기본 Paragraph 레이아웃 계산
- 단순 invalidate() 및 전체 재계산
- Paragraph bounds 반환

✅ **CoordinateSystem (좌표 시스템)**
- EMU 단위 정의 및 변환 공식
- 기본 화면 DPI 지원

#### 제외 기능 (Phase 2-3에서 추가)

❌ **고급 최적화**
- 공간 인덱싱 (R-Tree 등)
- 레이아웃 계산 결과 캐싱
- 증분 레이아웃 업데이트 (전체 재계산만 지원)

❌ **고급 hitTest**
- Run 레벨 정밀도 (Paragraph만 지원)
- DrawingElement, ImageElement hit test
- 복잡한 경계 충돌 계산

❌ **고급 레이아웃 기능**
- 복잡한 줄 바꿈 알고리즘
- 다단 레이아웃
- 줌/패닝 지원

### 1.2 책임 범위

**레이아웃 모듈의 핵심 책임**:

1. **좌표 변환**: 화면 픽셀 좌표 ↔ 문서 EMU 좌표 상호 변환
2. **위치 매핑**: 화면 터치 위치 → 문서 구조 (Section, Paragraph) 매핑
3. **레이아웃 계산**: Paragraph 단위 경계(bounds) 계산
4. **레이아웃 무효화**: 문서 변경 시 레이아웃 재계산 트리거

**레이아웃 모듈이 하지 않는 것**:

- ❌ 텍스트 렌더링 (TextRenderer 책임)
- ❌ 문서 구조 관리 (Document Management Module 책임)
- ❌ 사용자 입력 처리 (UI Module 책임)
- ❌ 파일 I/O (Document Management Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart LR
    UI[UI Module] -->|화면 좌표| PC[PositionCalculator]
    PC -->|문서 위치| TE[Text Editor]
    PC -->|문서 좌표| HW[Handwriting]

    TE -->|invalidate| LE[LayoutEngine]
    HW -->|invalidate| LE

    LE -->|bounds| RE[Rendering Engine]

    style PC fill:#e1f5ff
    style LE fill:#fff4e1
```

**의존성 방향**: UI → Layout → Domain Models

### 1.4 확장 계획

**Phase 2에서 추가될 기능**:
- 손글씨/도형 요소 hit test
- Run 레벨 정밀 hit test
- 기본 캐싱 전략

**Phase 3에서 추가될 기능**:
- 증분 레이아웃 업데이트
- 공간 인덱싱 최적화
- 줌/패닝 지원
- 복잡한 줄 바꿈 알고리즘
- 120Hz 최적화

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    class PositionCalculator {
        -screenDensity: Float
        -zoomLevel: Float
        +screenToDocumentEMU(screenX, screenY): DocumentCoordinate
        +documentToScreenPixel(emuX, emuY): ScreenCoordinate
        +hitTest(screenX, screenY): DocumentPosition
    }

    class LayoutEngine {
        -document: Document
        -layoutCache: MutableMap~Paragraph, RectEMU~
        +calculateLayout(document: Document)
        +invalidate(paragraph: Paragraph)
        +getParagraphBounds(paragraph: Paragraph): RectEMU
        +isLayoutValid(): Boolean
    }

    class CoordinateSystem {
        <<object>>
        +EMU_PER_INCH: Int
        +pixelToEMU(pixel, dpi): Int
        +emuToPixel(emu, dpi): Float
    }

    class DocumentCoordinate {
        +section: Section
        +paragraph: Paragraph
        +x_EMU: Int
        +y_EMU: Int
    }

    class ScreenCoordinate {
        +x: Float
        +y: Float
    }

    class DocumentPosition {
        +section: Section
        +paragraph: Paragraph
        +run: Run?
        +offset: Int
    }

    class RectEMU {
        +left: Int
        +top: Int
        +right: Int
        +bottom: Int
        +width: Int
        +height: Int
    }

    PositionCalculator --> DocumentCoordinate
    PositionCalculator --> ScreenCoordinate
    PositionCalculator --> DocumentPosition
    PositionCalculator --> CoordinateSystem
    LayoutEngine --> RectEMU
    LayoutEngine --> CoordinateSystem
```

### 2.2 주요 클래스 관계

**PositionCalculator**:
- 단일 책임: 좌표 변환 및 hit test
- 상태: screenDensity, zoomLevel (MVP에서는 1.0 고정)
- 의존성: CoordinateSystem (상수만 사용)

**LayoutEngine**:
- 단일 책임: 레이아웃 계산 및 무효화 관리
- 상태: 현재 Document, layoutCache (간단한 Map)
- 의존성: CoordinateSystem, Document 도메인 모델

**CoordinateSystem**:
- Kotlin object (싱글톤)
- 순수 함수만 제공 (상태 없음)
- 변환 공식 및 상수 정의

---

## 3. 클래스 상세 설계

### 3.1 PositionCalculator

#### 3.1.1 책임

**핵심 책임**: 화면과 문서 좌표계 간 변환

**왜 필요한가?**
- 사용자 터치는 화면 픽셀 좌표로 전달됨
- 문서는 디바이스 독립적 EMU 좌표로 저장됨
- .docx 표준 준수를 위해 EMU 사용 필수

#### 3.1.2 인터페이스

```kotlin
/**
 * 좌표 변환 및 위치 매핑 담당
 * MVP Phase 1: 기본 변환 및 Paragraph 레벨 hit test만 지원
 */
interface PositionCalculator {
    /**
     * 화면 픽셀 좌표를 문서 EMU 좌표로 변환
     *
     * 용도: 손글씨/도형 입력 시 터치 좌표를 문서 좌표로 변환
     *
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @return 문서 EMU 좌표 + 소속 Section/Paragraph
     *
     * MVP 간소화:
     * - zoomLevel = 1.0 (고정)
     * - Section 단순 순차 탐색
     */
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate

    /**
     * 문서 EMU 좌표를 화면 픽셀 좌표로 변환
     *
     * 용도: 렌더링 시 문서 요소의 화면 위치 계산
     *
     * @param emuX 문서 EMU X 좌표
     * @param emuY 문서 EMU Y 좌표
     * @return 화면 픽셀 좌표
     *
     * MVP 간소화:
     * - 단순 공식 적용 (DPI 고려만)
     * - 캐싱 없음
     */
    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate

    /**
     * 화면 터치 좌표로 문서 위치 찾기 (Hit Test)
     *
     * 용도: 텍스트 입력 시 커서 위치 설정
     *
     * @param screenX 화면 픽셀 X 좌표
     * @param screenY 화면 픽셀 Y 좌표
     * @return 문서 위치 (Section, Paragraph, Run, offset)
     *
     * MVP 간소화:
     * - Paragraph 레벨까지만 정확
     * - Run/offset은 Paragraph 시작점으로 근사
     * - DrawingElement는 무시
     *
     * Phase 2+: Run 레벨 정밀도, DrawingElement 지원
     */
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition
}
```

#### 3.1.3 구현 클래스

```kotlin
/**
 * PositionCalculator 기본 구현 (MVP Phase 1)
 */
class PositionCalculatorImpl(
    private val document: Document,
    private val layoutEngine: LayoutEngine,
    private val screenDensity: Float  // 디바이스 DPI (예: 320.0)
) : PositionCalculator {

    // MVP: 줌 레벨 고정 (Phase 3에서 가변으로)
    private val zoomLevel: Float = 1.0f

    override fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
        // 1. 화면 픽셀 → EMU 변환
        val emuX = CoordinateSystem.pixelToEMU(screenX, screenDensity)
        val emuY = CoordinateSystem.pixelToEMU(screenY, screenDensity)

        // 2. EMU 좌표로 Section 찾기
        val section = findSectionAt(emuY) ?: document.sections.first()

        // 3. Section 내에서 Paragraph 찾기
        val paragraph = findParagraphAt(section, emuY) ?: section.paragraphs.first()

        return DocumentCoordinate(
            section = section,
            paragraph = paragraph,
            x_EMU = emuX,
            y_EMU = emuY
        )
    }

    override fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate {
        // EMU → 픽셀 변환 (단순 공식)
        val pixelX = CoordinateSystem.emuToPixel(emuX, screenDensity) * zoomLevel
        val pixelY = CoordinateSystem.emuToPixel(emuY, screenDensity) * zoomLevel

        return ScreenCoordinate(pixelX, pixelY)
    }

    override fun hitTest(screenX: Float, screenY: Float): DocumentPosition {
        // 1. 화면 좌표 → 문서 좌표 변환
        val coord = screenToDocumentEMU(screenX, screenY)

        // 2. Paragraph 경계 확인
        val bounds = layoutEngine.getParagraphBounds(coord.paragraph)

        // 3. MVP: Paragraph 시작점 반환 (Run 레벨 정밀도 없음)
        // Phase 2+: Run 및 offset 정확히 계산
        return DocumentPosition(
            section = coord.section,
            paragraph = coord.paragraph,
            run = coord.paragraph.runs.firstOrNull() as? Run,
            offset = 0  // MVP: 항상 시작점
        )
    }

    // --- Private Helper Methods ---

    /**
     * Y 좌표로 Section 찾기
     * MVP: 순차 탐색 (Phase 3: 이진 탐색)
     */
    private fun findSectionAt(emuY: Int): Section? {
        var currentY = 0
        for (section in document.sections) {
            val sectionHeight = calculateSectionHeight(section)
            if (emuY < currentY + sectionHeight) {
                return section
            }
            currentY += sectionHeight
        }
        return null
    }

    /**
     * Section 내에서 Y 좌표로 Paragraph 찾기
     * MVP: 순차 탐색
     */
    private fun findParagraphAt(section: Section, globalEmuY: Int): Paragraph? {
        val sectionStartY = getSectionStartY(section)
        val relativeY = globalEmuY - sectionStartY

        var currentY = section.pageSettings.marginTop
        for (paragraph in section.paragraphs) {
            val paragraphBounds = layoutEngine.getParagraphBounds(paragraph)
            if (relativeY < currentY + paragraphBounds.height) {
                return paragraph
            }
            currentY += paragraphBounds.height
        }
        return null
    }

    /**
     * Section의 시작 Y 좌표 계산
     */
    private fun getSectionStartY(targetSection: Section): Int {
        var y = 0
        for (section in document.sections) {
            if (section == targetSection) break
            y += calculateSectionHeight(section)
        }
        return y
    }

    /**
     * Section 전체 높이 계산
     */
    private fun calculateSectionHeight(section: Section): Int {
        val contentHeight = section.paragraphs.sumOf { paragraph ->
            layoutEngine.getParagraphBounds(paragraph).height
        }
        return section.pageSettings.marginTop +
               contentHeight +
               section.pageSettings.marginBottom
    }
}
```

#### 3.1.4 데이터 구조

```kotlin
/**
 * 문서 좌표 (EMU 단위)
 */
data class DocumentCoordinate(
    val section: Section,
    val paragraph: Paragraph,
    val x_EMU: Int,
    val y_EMU: Int
)

/**
 * 화면 좌표 (픽셀 단위)
 */
data class ScreenCoordinate(
    val x: Float,
    val y: Float
)

/**
 * 문서 위치 (논리적 구조)
 */
data class DocumentPosition(
    val section: Section,
    val paragraph: Paragraph,
    val run: Run?,      // MVP: Paragraph의 첫 Run 또는 null
    val offset: Int     // MVP: 항상 0 (Phase 2+: 정확한 offset)
)
```

---

### 3.2 LayoutEngine

#### 3.2.1 책임

**핵심 책임**: Paragraph 레이아웃 계산 및 무효화 관리

**왜 필요한가?**
- 텍스트 입력/삭제 시 Paragraph 높이 변경
- 렌더링을 위해 각 Paragraph의 화면 위치 필요
- 레이아웃 변경 시 영향받는 Paragraph만 재계산 (MVP: 전체 재계산)

#### 3.2.2 인터페이스

```kotlin
/**
 * 레이아웃 계산 및 무효화 관리
 * MVP Phase 1: 단순 전체 재계산만 지원
 */
interface LayoutEngine {
    /**
     * 전체 문서 레이아웃 계산
     *
     * 용도: 문서 로드 시 또는 invalidate() 후 전체 재계산
     *
     * @param document 계산할 문서
     *
     * MVP 간소화:
     * - 모든 Paragraph 순차 계산
     * - 증분 업데이트 없음 (전체 재계산)
     * - 단순 수직 스택 레이아웃
     *
     * Phase 2+: 영향받는 Paragraph만 재계산
     */
    fun calculateLayout(document: Document)

    /**
     * 특정 Paragraph 레이아웃 무효화
     *
     * 용도: 텍스트/손글씨 추가/삭제 시 레이아웃 재계산 트리거
     *
     * @param paragraph 변경된 Paragraph
     *
     * MVP 간소화:
     * - 플래그만 설정, 실제 재계산은 명시적 calculateLayout() 호출 필요
     * - 모든 Paragraph 재계산 (특정 Paragraph만 재계산 없음)
     *
     * Phase 2+: 자동 재계산, 영향받는 Paragraph만
     */
    fun invalidate(paragraph: Paragraph)

    /**
     * 특정 Paragraph의 경계 영역 반환
     *
     * 용도: 렌더링 시 Paragraph 화면 위치 조회
     *
     * @param paragraph 조회할 Paragraph
     * @return 문서 좌표계 기준 경계 (EMU)
     *
     * MVP: 캐시에서 조회만 (계산은 calculateLayout()에서)
     */
    fun getParagraphBounds(paragraph: Paragraph): RectEMU

    /**
     * 레이아웃 계산 완료 여부 확인
     *
     * @return true: 레이아웃 유효, false: 재계산 필요
     *
     * MVP: 단순 플래그 체크
     */
    fun isLayoutValid(): Boolean
}
```

#### 3.2.3 구현 클래스

```kotlin
/**
 * LayoutEngine 기본 구현 (MVP Phase 1)
 */
class LayoutEngineImpl : LayoutEngine {

    // 레이아웃 계산 결과 캐시 (Paragraph → 경계 영역)
    private val layoutCache: MutableMap<String, RectEMU> = mutableMapOf()

    // 레이아웃 유효성 플래그
    private var layoutValid: Boolean = false

    override fun calculateLayout(document: Document) {
        layoutCache.clear()

        var globalY = 0  // 문서 전체 기준 Y 좌표

        for (section in document.sections) {
            // Section 시작: 상단 여백
            var sectionY = section.pageSettings.marginTop

            for (paragraph in section.paragraphs) {
                // Paragraph 높이 계산 (간단한 추정)
                val paragraphHeight = estimateParagraphHeight(paragraph, section.pageSettings)

                // Paragraph 경계 계산
                val bounds = RectEMU(
                    left = section.pageSettings.marginLeft,
                    top = globalY + sectionY,
                    right = section.pageSettings.pageWidth - section.pageSettings.marginRight,
                    bottom = globalY + sectionY + paragraphHeight
                )

                // 캐시에 저장 (Paragraph ID를 키로 사용)
                layoutCache[paragraph.id] = bounds

                // 다음 Paragraph 위치로 이동
                sectionY += paragraphHeight
            }

            // Section 끝: 하단 여백 추가
            sectionY += section.pageSettings.marginBottom
            globalY += sectionY
        }

        layoutValid = true
    }

    override fun invalidate(paragraph: Paragraph) {
        // MVP: 플래그만 설정 (전체 재계산 필요 표시)
        layoutValid = false

        // Phase 2+: 영향받는 Paragraph 식별 및 재계산
    }

    override fun getParagraphBounds(paragraph: Paragraph): RectEMU {
        // 캐시에서 조회
        return layoutCache[paragraph.id]
            ?: RectEMU(0, 0, 0, 0)  // 레이아웃 미계산 시 빈 영역
    }

    override fun isLayoutValid(): Boolean = layoutValid

    // --- Private Helper Methods ---

    /**
     * Paragraph 높이 추정
     * MVP: 단순 추정 (Run 개수 기반)
     * Phase 2+: TextRenderer를 이용한 정확한 측정
     */
    private fun estimateParagraphHeight(
        paragraph: Paragraph,
        pageSettings: PageSettings
    ): Int {
        if (paragraph.runs.isEmpty()) {
            // 빈 Paragraph: 기본 줄 높이
            return CoordinateSystem.pointToEMU(14.0f)  // 14pt 기본 폰트
        }

        // Run별 추정 높이 계산
        val runHeights = paragraph.runs.filterIsInstance<Run>().map { run ->
            val fontSize = run.textFormat.fontSize  // 포인트 단위
            CoordinateSystem.pointToEMU(fontSize)
        }

        // MVP: 가장 큰 Run 높이 사용 (줄 바꿈 무시)
        val maxRunHeight = runHeights.maxOrNull() ?: CoordinateSystem.pointToEMU(14.0f)

        // 간단한 추정: Run 개수로 줄 수 추정 (매우 단순화)
        val estimatedLines = 1  // MVP: 항상 1줄로 가정

        return maxRunHeight * estimatedLines
    }
}
```

#### 3.2.4 레이아웃 계산 알고리즘

**MVP 단순화 전략**:

```
입력: Document
출력: layoutCache (Paragraph ID → RectEMU)

알고리즘:
1. globalY = 0 (문서 전체 Y 좌표)
2. for each section in document:
     a. sectionY = marginTop
     b. for each paragraph in section:
          i.   height = estimateParagraphHeight(paragraph)
          ii.  bounds = RectEMU(marginLeft, globalY+sectionY, pageWidth-marginRight, globalY+sectionY+height)
          iii. layoutCache[paragraph.id] = bounds
          iv.  sectionY += height
     c. globalY += sectionY + marginBottom

시간 복잡도: O(n), n = Paragraph 개수
공간 복잡도: O(n), layoutCache 크기
```

**Phase 2+ 개선 방향**:
- TextRenderer를 이용한 정확한 높이 측정
- 줄 바꿈 계산
- 증분 업데이트 (변경된 Paragraph만 재계산)
- 이진 탐색을 이용한 빠른 조회

---

### 3.3 CoordinateSystem

#### 3.3.1 책임

**핵심 책임**: 좌표 단위 변환 상수 및 함수 제공

**왜 필요한가?**
- .docx 표준은 EMU (English Metric Unit) 사용
- 화면은 픽셀 단위 사용
- 변환 공식을 중앙화하여 일관성 보장

#### 3.3.2 구현

```kotlin
/**
 * 좌표 시스템 변환 유틸리티
 * Kotlin object (싱글톤, 상태 없음)
 */
object CoordinateSystem {

    // EMU 상수
    const val EMU_PER_INCH: Int = 914_400  // 1 inch = 914,400 EMU
    const val EMU_PER_CM: Int = 360_000     // 1 cm = 360,000 EMU
    const val EMU_PER_PT: Int = 12_700      // 1 point = 12,700 EMU

    /**
     * 픽셀을 EMU로 변환
     *
     * @param pixel 픽셀 값
     * @param dpi 화면 DPI (예: 320.0)
     * @return EMU 값
     *
     * 공식: EMU = pixel * (EMU_PER_INCH / DPI)
     */
    fun pixelToEMU(pixel: Float, dpi: Float): Int {
        return (pixel * (EMU_PER_INCH.toFloat() / dpi)).toInt()
    }

    /**
     * EMU를 픽셀로 변환
     *
     * @param emu EMU 값
     * @param dpi 화면 DPI
     * @return 픽셀 값
     *
     * 공식: pixel = EMU * (DPI / EMU_PER_INCH)
     */
    fun emuToPixel(emu: Int, dpi: Float): Float {
        return emu.toFloat() * (dpi / EMU_PER_INCH.toFloat())
    }

    /**
     * 포인트를 EMU로 변환
     *
     * @param point 포인트 값 (예: 14.0 for 14pt 폰트)
     * @return EMU 값
     *
     * 공식: EMU = point * EMU_PER_PT
     */
    fun pointToEMU(point: Float): Int {
        return (point * EMU_PER_PT).toInt()
    }

    /**
     * EMU를 포인트로 변환
     *
     * @param emu EMU 값
     * @return 포인트 값
     */
    fun emuToPoint(emu: Int): Float {
        return emu.toFloat() / EMU_PER_PT.toFloat()
    }

    /**
     * 센티미터를 EMU로 변환
     *
     * @param cm 센티미터 값
     * @return EMU 값
     */
    fun cmToEMU(cm: Float): Int {
        return (cm * EMU_PER_CM).toInt()
    }

    /**
     * EMU를 센티미터로 변환
     *
     * @param emu EMU 값
     * @return 센티미터 값
     */
    fun emuToCm(emu: Int): Float {
        return emu.toFloat() / EMU_PER_CM.toFloat()
    }
}
```

#### 3.3.3 변환 공식 상세

**EMU (English Metric Unit)**:
- ISO/IEC 29500 표준에서 정의
- 1 inch = 914,400 EMU
- 매우 정밀한 단위 (1 EMU ≈ 2.78 × 10⁻⁸ m)

**변환 공식**:

```
픽셀 → EMU:
  EMU = pixel × (914,400 / DPI)

  예시 (DPI = 320):
  100px = 100 × (914,400 / 320) = 285,750 EMU

EMU → 픽셀:
  pixel = EMU × (DPI / 914,400)

  예시 (DPI = 320):
  285,750 EMU = 285,750 × (320 / 914,400) = 100px

포인트 → EMU:
  EMU = point × 12,700

  예시:
  14pt = 14 × 12,700 = 177,800 EMU

EMU → 포인트:
  point = EMU / 12,700

  예시:
  177,800 EMU = 177,800 / 12,700 = 14pt
```

**DPI 고려 사항**:
- Android 디바이스 DPI는 `Resources.getDisplayMetrics().densityDpi` 로 얻음
- 일반적인 태블릿 DPI: 240~320 범위
- MVP에서는 디바이스 DPI를 그대로 사용 (줌 레벨 1.0 고정)

---

### 3.4 RectEMU

#### 3.4.1 데이터 구조

```kotlin
/**
 * EMU 좌표계 기반 직사각형 영역
 * 문서 요소의 경계를 표현
 */
data class RectEMU(
    val left: Int,    // 좌측 경계 (EMU)
    val top: Int,     // 상단 경계 (EMU)
    val right: Int,   // 우측 경계 (EMU)
    val bottom: Int   // 하단 경계 (EMU)
) {
    /**
     * 영역 너비 (EMU)
     */
    val width: Int
        get() = right - left

    /**
     * 영역 높이 (EMU)
     */
    val height: Int
        get() = bottom - top

    /**
     * 중심점 X 좌표 (EMU)
     */
    val centerX: Int
        get() = (left + right) / 2

    /**
     * 중심점 Y 좌표 (EMU)
     */
    val centerY: Int
        get() = (top + bottom) / 2

    /**
     * 특정 점이 영역 내부에 있는지 확인
     *
     * @param x X 좌표 (EMU)
     * @param y Y 좌표 (EMU)
     * @return true: 내부, false: 외부
     */
    fun contains(x: Int, y: Int): Boolean {
        return x in left..right && y in top..bottom
    }

    /**
     * 다른 영역과 교차하는지 확인
     *
     * @param other 비교할 영역
     * @return true: 교차함, false: 교차하지 않음
     */
    fun intersects(other: RectEMU): Boolean {
        return !(right < other.left ||
                 left > other.right ||
                 bottom < other.top ||
                 top > other.bottom)
    }

    /**
     * 빈 영역인지 확인
     *
     * @return true: 너비 또는 높이가 0, false: 정상 영역
     */
    fun isEmpty(): Boolean {
        return width <= 0 || height <= 0
    }

    companion object {
        /**
         * 빈 영역 생성
         */
        fun empty() = RectEMU(0, 0, 0, 0)
    }
}
```

---

## 4. 시퀀스 다이어그램

### 4.1 텍스트 입력 시 좌표 변환 흐름

```mermaid
sequenceDiagram
    participant User
    participant UI as UI Module
    participant PC as PositionCalculator
    participant CS as CoordinateSystem
    participant LE as LayoutEngine
    participant TE as TextEditor

    User->>UI: 화면 터치 (150px, 200px)
    UI->>PC: hitTest(150, 200)
    PC->>CS: pixelToEMU(150, 320dpi)
    CS-->>PC: 428,625 EMU
    PC->>CS: pixelToEMU(200, 320dpi)
    CS-->>PC: 571,500 EMU

    PC->>LE: getParagraphBounds(paragraph1)
    LE-->>PC: RectEMU(144000, 500000, ...)

    Note over PC: Paragraph1이 터치 위치에 있음

    PC-->>UI: DocumentPosition(section1, paragraph1, run1, offset=0)
    UI->>TE: setCursor(paragraph1, run1, 0)

    User->>UI: 텍스트 입력 "H"
    UI->>TE: insertText("H")
    TE->>LE: invalidate(paragraph1)
    Note over LE: layoutValid = false

    LE->>LE: calculateLayout(document)
    Note over LE: 전체 Paragraph 재계산

    LE-->>TE: 레이아웃 완료
    TE-->>UI: 렌더링 요청
```

### 4.2 레이아웃 재계산 흐름

```mermaid
sequenceDiagram
    participant TE as TextEditor
    participant LE as LayoutEngine
    participant CS as CoordinateSystem
    participant Doc as Document

    TE->>LE: insertText("Hello")
    TE->>LE: invalidate(paragraph)
    Note over LE: layoutValid = false

    TE->>LE: calculateLayout(document)

    loop For each Section
        LE->>Doc: sections.forEach
        loop For each Paragraph
            LE->>LE: estimateParagraphHeight(paragraph)
            LE->>CS: pointToEMU(fontSize)
            CS-->>LE: heightInEMU

            LE->>LE: bounds = RectEMU(...)
            LE->>LE: layoutCache[paragraph.id] = bounds
        end
    end

    Note over LE: layoutValid = true
    LE-->>TE: 레이아웃 완료
```

---

## 5. 알고리즘 상세

### 5.1 EMU ↔ Pixel 변환

**픽셀 → EMU 변환**:

```kotlin
// 입력: pixel (Float), dpi (Float)
// 출력: emu (Int)

fun pixelToEMU(pixel: Float, dpi: Float): Int {
    val emuPerPixel = EMU_PER_INCH.toFloat() / dpi
    val emu = pixel * emuPerPixel
    return emu.toInt()
}

// 예시:
// pixel = 100.0, dpi = 320.0
// emuPerPixel = 914,400 / 320 = 2,857.5
// emu = 100 * 2,857.5 = 285,750
```

**EMU → 픽셀 변환**:

```kotlin
// 입력: emu (Int), dpi (Float)
// 출력: pixel (Float)

fun emuToPixel(emu: Int, dpi: Float): Float {
    val pixelPerEMU = dpi / EMU_PER_INCH.toFloat()
    val pixel = emu.toFloat() * pixelPerEMU
    return pixel
}

// 예시:
// emu = 285,750, dpi = 320.0
// pixelPerEMU = 320 / 914,400 = 0.00035
// pixel = 285,750 * 0.00035 = 100.0
```

**정확도 고려 사항**:
- Float → Int 변환 시 반올림 오류 가능
- MVP: 단순 `toInt()` 사용 (버림)
- Phase 3: `roundToInt()` 사용하여 정확도 개선

### 5.2 hitTest() 알고리즘

**입력**: 화면 픽셀 좌표 (screenX, screenY)
**출력**: DocumentPosition (section, paragraph, run, offset)

```
알고리즘 hitTest(screenX, screenY):
  1. 화면 좌표 → EMU 변환
     emuX = pixelToEMU(screenX, dpi)
     emuY = pixelToEMU(screenY, dpi)

  2. Section 찾기 (순차 탐색)
     currentY = 0
     for each section in document.sections:
       sectionHeight = calculateSectionHeight(section)
       if emuY < currentY + sectionHeight:
         targetSection = section
         break
       currentY += sectionHeight

  3. Paragraph 찾기 (순차 탐색)
     sectionStartY = currentY
     relativeY = emuY - sectionStartY

     currentY = section.marginTop
     for each paragraph in section.paragraphs:
       paragraphBounds = layoutEngine.getParagraphBounds(paragraph)
       if relativeY < currentY + paragraphBounds.height:
         targetParagraph = paragraph
         break
       currentY += paragraphBounds.height

  4. MVP: Run 및 offset 근사
     run = targetParagraph.runs.firstOrNull() as? Run
     offset = 0  // 항상 시작점

  5. 결과 반환
     return DocumentPosition(targetSection, targetParagraph, run, offset)

시간 복잡도: O(n + m)
  n = Section 개수, m = Paragraph 개수
  MVP: 작은 문서 가정하므로 충분히 빠름
  Phase 3: 이진 탐색으로 O(log n + log m) 개선
```

**Phase 2+ 개선**:
- Run 레벨 정밀도: TextRenderer로 각 Run의 너비 측정
- offset 정확도: 문자 단위로 정확한 커서 위치 계산
- 공간 인덱싱: R-Tree 등으로 빠른 검색

### 5.3 Paragraph 높이 추정

**입력**: Paragraph, PageSettings
**출력**: 높이 (EMU)

```
알고리즘 estimateParagraphHeight(paragraph, pageSettings):
  1. 빈 Paragraph 체크
     if paragraph.runs.isEmpty():
       return DEFAULT_LINE_HEIGHT_EMU  // 14pt = 177,800 EMU

  2. Run별 높이 계산
     runHeights = []
     for each run in paragraph.runs (only Run type):
       fontSize = run.textFormat.fontSize  // 포인트 단위
       heightEMU = pointToEMU(fontSize)
       runHeights.append(heightEMU)

  3. 최대 Run 높이 선택
     maxRunHeight = max(runHeights)

  4. MVP: 단순 1줄 가정
     estimatedLines = 1

  5. 총 높이 계산
     totalHeight = maxRunHeight * estimatedLines

  6. 결과 반환
     return totalHeight

시간 복잡도: O(k), k = Run 개수
공간 복잡도: O(k), runHeights 배열

MVP 한계:
- 줄 바꿈 미고려 (항상 1줄로 가정)
- 정확한 텍스트 측정 없음 (추정만)
- DrawingElement 높이 무시

Phase 2+ 개선:
- TextRenderer.measureText()로 정확한 측정
- 줄 바꿈 계산 (pageWidth 고려)
- DrawingElement 높이 포함
```

---

## 6. 데이터 구조

### 6.1 핵심 데이터 구조 요약

| 타입 | 용도 | 단위 | 변경 가능 |
|------|------|------|----------|
| `DocumentCoordinate` | 문서 좌표 + 구조 정보 | EMU | Immutable (data class) |
| `ScreenCoordinate` | 화면 픽셀 좌표 | Pixel | Immutable (data class) |
| `DocumentPosition` | 논리적 문서 위치 | - | Immutable (data class) |
| `RectEMU` | EMU 좌표계 직사각형 | EMU | Immutable (data class) |

### 6.2 좌표계 비교

| 항목 | 화면 좌표계 | 문서 좌표계 |
|------|-----------|-----------|
| 단위 | Pixel (Float) | EMU (Int) |
| 원점 | 화면 좌상단 (0, 0) | 문서 좌상단 (0, 0) |
| 의존성 | 디바이스 DPI 의존 | 디바이스 독립적 |
| 변환 | DPI 고려 필수 | 절대 좌표 |
| 저장 | .docx 저장 불가 | .docx 표준 단위 |

### 6.3 메모리 사용량 추정

**LayoutEngine 캐시**:
```
layoutCache: Map<String, RectEMU>
  - Key: Paragraph ID (String, ~36 bytes UUID)
  - Value: RectEMU (4 Int = 16 bytes)
  - Entry overhead: ~50 bytes
  - 총 크기: n * 102 bytes (n = Paragraph 개수)

예시:
  100 Paragraphs = 100 * 102 = 10.2 KB
  1,000 Paragraphs = 1,000 * 102 = 102 KB
```

**MVP 가정**: 문서당 최대 1,000 Paragraphs → 약 100 KB 캐시

**Phase 3 최적화**:
- WeakHashMap 사용으로 자동 메모리 관리
- LRU 캐시로 크기 제한
- 필요 시만 계산 (lazy evaluation)

---

## 7. 에러 처리

### 7.1 예외 상황 및 처리 전략

| 예외 상황 | 발생 원인 | 처리 방법 | Phase |
|----------|----------|----------|-------|
| 좌표 범위 초과 | 화면 밖 터치 | 문서 경계로 클램핑 | MVP |
| 빈 문서 hit test | Document에 Section 없음 | 기본 Section 생성 | MVP |
| 빈 Section hit test | Section에 Paragraph 없음 | 빈 Paragraph 반환 | MVP |
| 유효하지 않은 DPI | DPI = 0 또는 음수 | 기본값 160 사용 | MVP |
| 레이아웃 미계산 상태 | getParagraphBounds() 호출 전 calculateLayout() 미호출 | 빈 RectEMU 반환 | MVP |
| Paragraph ID 중복 | 동일 ID로 여러 Paragraph 생성 | UUID 자동 생성으로 방지 | MVP |

### 7.2 에러 처리 코드 예시

```kotlin
/**
 * 좌표 범위 초과 처리
 */
fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate {
    // 1. 화면 범위 클램핑
    val clampedX = screenX.coerceIn(0f, screenWidth)
    val clampedY = screenY.coerceIn(0f, screenHeight)

    // 2. EMU 변환
    val emuX = CoordinateSystem.pixelToEMU(clampedX, screenDensity)
    val emuY = CoordinateSystem.pixelToEMU(clampedY, screenDensity)

    // 3. Section 찾기 (null 방어)
    val section = findSectionAt(emuY) ?: run {
        // 빈 문서: 기본 Section 반환 또는 생성
        document.sections.firstOrNull() ?: createDefaultSection()
    }

    // 4. Paragraph 찾기 (null 방어)
    val paragraph = findParagraphAt(section, emuY) ?: run {
        // 빈 Section: 첫 Paragraph 또는 빈 Paragraph
        section.paragraphs.firstOrNull() ?: createEmptyParagraph(section)
    }

    return DocumentCoordinate(section, paragraph, emuX, emuY)
}

/**
 * DPI 유효성 검증
 */
fun validateDPI(dpi: Float): Float {
    return when {
        dpi <= 0f -> {
            Log.w("PositionCalculator", "Invalid DPI: $dpi, using default 160")
            160f  // 기본 DPI
        }
        dpi > 1000f -> {
            Log.w("PositionCalculator", "Unusually high DPI: $dpi, clamping to 640")
            640f  // 최대 DPI
        }
        else -> dpi
    }
}

/**
 * 레이아웃 미계산 상태 처리
 */
fun getParagraphBounds(paragraph: Paragraph): RectEMU {
    if (!isLayoutValid()) {
        Log.w("LayoutEngine", "Layout not calculated, returning empty bounds")
        return RectEMU.empty()
    }

    return layoutCache[paragraph.id] ?: run {
        Log.w("LayoutEngine", "Paragraph not found in cache: ${paragraph.id}")
        RectEMU.empty()
    }
}
```

### 7.3 로깅 전략

**MVP 로깅 레벨**:
```kotlin
// 디버깅용 로깅 (개발 중)
Log.d("PositionCalculator", "hitTest: screen($screenX, $screenY) -> emu($emuX, $emuY)")
Log.d("LayoutEngine", "calculateLayout: ${document.sections.size} sections, ${totalParagraphs} paragraphs")

// 경고 로깅 (예외 상황)
Log.w("PositionCalculator", "Screen coordinate out of bounds: ($screenX, $screenY)")
Log.w("LayoutEngine", "Layout cache miss for paragraph: ${paragraph.id}")

// 에러 로깅 (복구 불가능한 오류)
Log.e("CoordinateSystem", "Invalid DPI value: $dpi")
```

**Phase 3 개선**:
- 구조화된 로깅 (Timber 등)
- 성능 메트릭 수집
- 에러 리포팅 (Crashlytics)

---

## 8. MVP 제약사항 및 향후 확장

### 8.1 현재 제외된 기능

#### 8.1.1 고급 hit test

**제외 내용**:
- Run 레벨 정밀도
- DrawingElement hit test
- ImageElement hit test
- 문자 단위 정확한 offset

**MVP 동작**:
- Paragraph 레벨까지만 정확
- Run은 첫 번째 Run 반환
- offset은 항상 0

**Phase 2 추가 계획**:
```kotlin
// Phase 2: Run 레벨 정밀도
fun hitTest(screenX: Float, screenY: Float): DocumentPosition {
    val coord = screenToDocumentEMU(screenX, screenY)
    val paragraph = coord.paragraph

    // 1. Paragraph 내에서 Run 찾기
    var currentX = paragraph.bounds.left
    for (run in paragraph.runs.filterIsInstance<Run>()) {
        val runWidth = textRenderer.measureText(run).width
        if (coord.x_EMU < currentX + runWidth) {
            // 2. Run 내에서 문자 offset 계산
            val offset = calculateCharacterOffset(run, coord.x_EMU - currentX)
            return DocumentPosition(coord.section, paragraph, run, offset)
        }
        currentX += runWidth
    }

    // Paragraph 끝
    return DocumentPosition(coord.section, paragraph, paragraph.runs.lastOrNull() as? Run, paragraph.text.length)
}
```

#### 8.1.2 증분 레이아웃 업데이트

**제외 내용**:
- 변경된 Paragraph만 재계산
- 영향받는 후속 Paragraph만 위치 조정
- 레이아웃 계산 중 부분 유효성

**MVP 동작**:
- invalidate() 호출 시 전체 재계산
- 모든 Paragraph 재계산 (비효율적)

**Phase 2-3 추가 계획**:
```kotlin
// Phase 2-3: 증분 업데이트
class LayoutEngineImpl {
    private val dirtyParagraphs: MutableSet<String> = mutableSetOf()

    fun invalidate(paragraph: Paragraph) {
        dirtyParagraphs.add(paragraph.id)
        // 영향받는 후속 Paragraph도 표시
        markDirtyFrom(paragraph)
    }

    fun calculateLayout(document: Document) {
        if (dirtyParagraphs.isEmpty()) return  // 변경 없음

        // 1. dirty Paragraph만 재계산
        for (paragraphId in dirtyParagraphs) {
            val paragraph = findParagraph(paragraphId)
            recalculateParagraph(paragraph)
        }

        // 2. 후속 Paragraph 위치 조정
        adjustSubsequentParagraphs(dirtyParagraphs.first())

        dirtyParagraphs.clear()
        layoutValid = true
    }
}
```

#### 8.1.3 성능 최적화

**제외 내용**:
- 공간 인덱싱 (R-Tree, Quad-Tree)
- 이진 탐색
- 레이아웃 결과 캐싱 (WeakHashMap)
- 지연 계산 (lazy evaluation)

**MVP 동작**:
- 순차 탐색만 사용
- 단순 HashMap 캐싱

**Phase 3 추가 계획**:
```kotlin
// Phase 3: 공간 인덱싱
class SpatialIndex {
    private val rtree: RTree<Paragraph> = RTree.create()

    fun insert(paragraph: Paragraph, bounds: RectEMU) {
        val entry = Entries.entry(paragraph, Geometries.rectangle(
            bounds.left.toDouble(),
            bounds.top.toDouble(),
            bounds.right.toDouble(),
            bounds.bottom.toDouble()
        ))
        rtree.add(entry)
    }

    fun query(x: Int, y: Int): Paragraph? {
        val results = rtree.search(Geometries.point(x.toDouble(), y.toDouble()))
        return results.firstOrNull()?.value()
    }
}

// Phase 3: 이진 탐색
fun findSectionAt(emuY: Int): Section? {
    val sectionStarts = computeSectionStarts()  // 캐시됨
    val index = sectionStarts.binarySearch { it.startY.compareTo(emuY) }
    return if (index >= 0) document.sections[index] else null
}
```

### 8.2 리팩토링 예상 부분

#### 8.2.1 TextRenderer 통합

**현재 (MVP)**:
```kotlin
// 단순 추정
private fun estimateParagraphHeight(paragraph: Paragraph): Int {
    val fontSize = paragraph.runs.first().textFormat.fontSize
    return CoordinateSystem.pointToEMU(fontSize)
}
```

**Phase 2 리팩토링**:
```kotlin
// TextRenderer 의존성 추가
class LayoutEngineImpl(
    private val textRenderer: TextRenderer  // 추가
) : LayoutEngine {

    private fun calculateParagraphHeight(paragraph: Paragraph): Int {
        // 정확한 측정
        return textRenderer.measureParagraph(paragraph).height
    }
}
```

#### 8.2.2 인터페이스 확장

**현재 (MVP)**:
```kotlin
interface PositionCalculator {
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate
    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition
}
```

**Phase 3 확장**:
```kotlin
interface PositionCalculator {
    // 기존 메서드
    fun screenToDocumentEMU(screenX: Float, screenY: Float): DocumentCoordinate
    fun documentToScreenPixel(emuX: Int, emuY: Int): ScreenCoordinate
    fun hitTest(screenX: Float, screenY: Float): DocumentPosition

    // Phase 2-3 추가 메서드
    fun setZoomLevel(zoom: Float)  // 줌 지원
    fun getZoomLevel(): Float

    fun hitTestDrawing(screenX: Float, screenY: Float): DrawingElement?  // 손글씨
    fun hitTestImage(screenX: Float, screenY: Float): ImageElement?      // 이미지

    fun screenRectToDocument(screenRect: RectF): RectEMU  // 영역 변환
    fun documentRectToScreen(emuRect: RectEMU): RectF
}
```

### 8.3 확장 우선순위

**Phase 2 (손글씨 추가)**:
1. ✅ DrawingElement hit test 추가
2. ✅ Run 레벨 정밀도
3. ✅ TextRenderer 통합

**Phase 3 (전체 기능 완성)**:
1. ✅ 증분 레이아웃 업데이트
2. ✅ 공간 인덱싱 최적화
3. ✅ 줌/패닝 지원
4. ✅ 120Hz 최적화
5. ✅ 메모리 최적화 (WeakHashMap, LRU 캐시)

---

## 9. 테스트 케이스 (MVP 범위)

### 9.1 단위 테스트

#### 9.1.1 CoordinateSystem 테스트

```kotlin
class CoordinateSystemTest {

    @Test
    fun `pixelToEMU 변환 정확도 테스트`() {
        // Given
        val pixel = 100f
        val dpi = 320f

        // When
        val emu = CoordinateSystem.pixelToEMU(pixel, dpi)

        // Then
        val expected = (100 * (914_400 / 320)).toInt()  // 285,750
        assertEquals(expected, emu)
    }

    @Test
    fun `emuToPixel 변환 정확도 테스트`() {
        // Given
        val emu = 285_750
        val dpi = 320f

        // When
        val pixel = CoordinateSystem.emuToPixel(emu, dpi)

        // Then
        val expected = 100f
        assertEquals(expected, pixel, 0.01f)  // 오차 0.01 허용
    }

    @Test
    fun `픽셀-EMU 왕복 변환 일관성 테스트`() {
        // Given
        val originalPixel = 123.45f
        val dpi = 320f

        // When
        val emu = CoordinateSystem.pixelToEMU(originalPixel, dpi)
        val backToPixel = CoordinateSystem.emuToPixel(emu, dpi)

        // Then
        assertEquals(originalPixel, backToPixel, 1.0f)  // 정수 변환으로 인한 오차 허용
    }

    @Test
    fun `pointToEMU 변환 테스트`() {
        // Given
        val fontSize = 14f  // 14pt

        // When
        val emu = CoordinateSystem.pointToEMU(fontSize)

        // Then
        val expected = (14 * 12_700).toInt()  // 177,800
        assertEquals(expected, emu)
    }
}
```

#### 9.1.2 PositionCalculator 테스트

```kotlin
class PositionCalculatorTest {

    private lateinit var calculator: PositionCalculator
    private lateinit var document: Document
    private lateinit var layoutEngine: LayoutEngine

    @Before
    fun setUp() {
        // 테스트용 문서 생성
        document = createTestDocument()
        layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        calculator = PositionCalculatorImpl(
            document = document,
            layoutEngine = layoutEngine,
            screenDensity = 320f
        )
    }

    @Test
    fun `screenToDocumentEMU 기본 변환 테스트`() {
        // Given
        val screenX = 100f
        val screenY = 200f

        // When
        val coord = calculator.screenToDocumentEMU(screenX, screenY)

        // Then
        assertNotNull(coord.section)
        assertNotNull(coord.paragraph)
        assertTrue(coord.x_EMU > 0)
        assertTrue(coord.y_EMU > 0)
    }

    @Test
    fun `hitTest Paragraph 레벨 정확도 테스트`() {
        // Given
        val firstParagraph = document.sections.first().paragraphs.first()
        val bounds = layoutEngine.getParagraphBounds(firstParagraph)

        // Paragraph 중앙 좌표 계산
        val centerEMU_X = bounds.centerX
        val centerEMU_Y = bounds.centerY
        val centerScreen = calculator.documentToScreenPixel(centerEMU_X, centerEMU_Y)

        // When
        val position = calculator.hitTest(centerScreen.x, centerScreen.y)

        // Then
        assertEquals(firstParagraph, position.paragraph)
        assertEquals(firstParagraph.runs.first(), position.run)
        assertEquals(0, position.offset)  // MVP: 항상 0
    }

    @Test
    fun `화면 범위 밖 좌표 클램핑 테스트`() {
        // Given
        val outOfBoundsX = -100f
        val outOfBoundsY = -200f

        // When
        val coord = calculator.screenToDocumentEMU(outOfBoundsX, outOfBoundsY)

        // Then
        // 예외 발생하지 않고 기본 Section/Paragraph 반환
        assertNotNull(coord.section)
        assertNotNull(coord.paragraph)
    }

    @Test
    fun `빈 문서 hitTest 예외 처리 테스트`() {
        // Given
        val emptyDocument = Document(
            id = "empty",
            sections = emptyList()
        )
        val emptyCalculator = PositionCalculatorImpl(
            document = emptyDocument,
            layoutEngine = LayoutEngineImpl(),
            screenDensity = 320f
        )

        // When & Then
        // 예외 발생하지 않아야 함
        val position = emptyCalculator.hitTest(100f, 200f)
        assertNotNull(position)
    }
}
```

#### 9.1.3 LayoutEngine 테스트

```kotlin
class LayoutEngineTest {

    private lateinit var layoutEngine: LayoutEngine
    private lateinit var document: Document

    @Before
    fun setUp() {
        layoutEngine = LayoutEngineImpl()
        document = createTestDocument()
    }

    @Test
    fun `calculateLayout 전체 재계산 테스트`() {
        // Given
        assertFalse(layoutEngine.isLayoutValid())

        // When
        layoutEngine.calculateLayout(document)

        // Then
        assertTrue(layoutEngine.isLayoutValid())

        // 모든 Paragraph bounds 확인
        for (section in document.sections) {
            for (paragraph in section.paragraphs) {
                val bounds = layoutEngine.getParagraphBounds(paragraph)
                assertFalse(bounds.isEmpty())
            }
        }
    }

    @Test
    fun `invalidate 플래그 설정 테스트`() {
        // Given
        layoutEngine.calculateLayout(document)
        assertTrue(layoutEngine.isLayoutValid())

        val paragraph = document.sections.first().paragraphs.first()

        // When
        layoutEngine.invalidate(paragraph)

        // Then
        assertFalse(layoutEngine.isLayoutValid())
    }

    @Test
    fun `getParagraphBounds 캐시 조회 테스트`() {
        // Given
        layoutEngine.calculateLayout(document)
        val paragraph = document.sections.first().paragraphs.first()

        // When
        val bounds1 = layoutEngine.getParagraphBounds(paragraph)
        val bounds2 = layoutEngine.getParagraphBounds(paragraph)

        // Then
        assertEquals(bounds1, bounds2)  // 동일한 객체 반환
    }

    @Test
    fun `레이아웃 미계산 시 빈 bounds 반환 테스트`() {
        // Given
        val paragraph = document.sections.first().paragraphs.first()
        // calculateLayout() 호출하지 않음

        // When
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        // Then
        assertTrue(bounds.isEmpty())
    }

    @Test
    fun `Paragraph 높이 추정 정확도 테스트`() {
        // Given
        val paragraph = Paragraph(
            id = "test",
            runs = listOf(
                Run(text = "Hello", textFormat = TextFormat(fontSize = 14f))
            )
        )
        layoutEngine.calculateLayout(Document(
            id = "test",
            sections = listOf(Section(
                id = "section1",
                paragraphs = listOf(paragraph)
            ))
        ))

        // When
        val bounds = layoutEngine.getParagraphBounds(paragraph)

        // Then
        val expectedHeight = CoordinateSystem.pointToEMU(14f)
        assertEquals(expectedHeight, bounds.height)
    }
}
```

### 9.2 통합 테스트

#### 9.2.1 전체 플로우 테스트

```kotlin
class LayoutModuleIntegrationTest {

    @Test
    fun `텍스트 입력 전체 플로우 테스트`() {
        // Given: 문서 및 모듈 초기화
        val document = createTestDocument()
        val layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        val calculator = PositionCalculatorImpl(
            document = document,
            layoutEngine = layoutEngine,
            screenDensity = 320f
        )

        // When: 사용자가 화면을 터치
        val screenX = 150f
        val screenY = 200f
        val position = calculator.hitTest(screenX, screenY)

        // Then: 올바른 Paragraph 반환
        assertNotNull(position.paragraph)
        assertNotNull(position.section)

        // When: 텍스트 삽입 후 레이아웃 무효화
        layoutEngine.invalidate(position.paragraph)
        assertFalse(layoutEngine.isLayoutValid())

        // When: 레이아웃 재계산
        layoutEngine.calculateLayout(document)
        assertTrue(layoutEngine.isLayoutValid())

        // Then: 새 bounds 조회 가능
        val newBounds = layoutEngine.getParagraphBounds(position.paragraph)
        assertFalse(newBounds.isEmpty())
    }

    @Test
    fun `다중 Section 문서 좌표 변환 테스트`() {
        // Given: 3개 Section 문서
        val section1 = createSection(id = "s1", paragraphCount = 5)
        val section2 = createSection(id = "s2", paragraphCount = 3)
        val section3 = createSection(id = "s3", paragraphCount = 7)
        val document = Document(
            id = "multi",
            sections = listOf(section1, section2, section3)
        )

        val layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        val calculator = PositionCalculatorImpl(
            document = document,
            layoutEngine = layoutEngine,
            screenDensity = 320f
        )

        // When: Section2의 두 번째 Paragraph 터치
        val targetParagraph = section2.paragraphs[1]
        val bounds = layoutEngine.getParagraphBounds(targetParagraph)
        val centerScreen = calculator.documentToScreenPixel(bounds.centerX, bounds.centerY)

        val position = calculator.hitTest(centerScreen.x, centerScreen.y)

        // Then: 정확한 Section 및 Paragraph 반환
        assertEquals(section2, position.section)
        assertEquals(targetParagraph, position.paragraph)
    }
}
```

### 9.3 성능 테스트

```kotlin
class LayoutModulePerformanceTest {

    @Test
    fun `대량 Paragraph 레이아웃 계산 성능 테스트`() {
        // Given: 1000개 Paragraph 문서
        val largeParagraphs = (1..1000).map { i ->
            Paragraph(
                id = "p$i",
                runs = listOf(Run(text = "Paragraph $i", textFormat = TextFormat()))
            )
        }
        val document = Document(
            id = "large",
            sections = listOf(Section(
                id = "section1",
                paragraphs = largeParagraphs
            ))
        )

        val layoutEngine = LayoutEngineImpl()

        // When: 레이아웃 계산
        val startTime = System.currentTimeMillis()
        layoutEngine.calculateLayout(document)
        val endTime = System.currentTimeMillis()

        // Then: 2초 이내 완료 (MVP 목표)
        val duration = endTime - startTime
        assertTrue("Layout calculation took ${duration}ms", duration < 2000)
    }

    @Test
    fun `hitTest 반복 호출 성능 테스트`() {
        // Given
        val document = createTestDocument()
        val layoutEngine = LayoutEngineImpl()
        layoutEngine.calculateLayout(document)

        val calculator = PositionCalculatorImpl(
            document = document,
            layoutEngine = layoutEngine,
            screenDensity = 320f
        )

        // When: hitTest 1000회 호출
        val startTime = System.currentTimeMillis()
        repeat(1000) { i ->
            calculator.hitTest(100f + i % 100, 200f + i % 100)
        }
        val endTime = System.currentTimeMillis()

        // Then: 500ms 이내 완료 (MVP 목표)
        val duration = endTime - startTime
        assertTrue("1000 hitTest calls took ${duration}ms", duration < 500)
    }
}
```

### 9.4 테스트 커버리지 목표

**MVP Phase 1 목표**: 70% 이상

| 클래스 | 목표 커버리지 | 우선순위 |
|--------|-------------|---------|
| `CoordinateSystem` | 100% | 최고 |
| `PositionCalculator` | 80% | 최고 |
| `LayoutEngine` | 75% | 높음 |
| `RectEMU` | 90% | 중간 |
| 데이터 클래스 | 50% | 낮음 |

**Phase 2-3 목표**: 85% 이상

---

## 10. 구현 체크리스트

### 10.1 Day 1 (레이아웃 모듈 LLD 작성)

- [x] LLD 문서 초안 작성
- [x] 클래스 다이어그램 정의
- [x] 인터페이스 시그니처 확정
- [x] MVP 간소화 전략 문서화
- [ ] 리뷰 및 피드백 반영

### 10.2 Day 2-3 (구현)

**CoordinateSystem**:
- [ ] `CoordinateSystem` object 구현
- [ ] `pixelToEMU()` 함수 구현
- [ ] `emuToPixel()` 함수 구현
- [ ] `pointToEMU()` 함수 구현
- [ ] 단위 테스트 작성 (100% 커버리지)

**PositionCalculator**:
- [ ] `PositionCalculatorImpl` 클래스 구현
- [ ] `screenToDocumentEMU()` 메서드 구현
- [ ] `documentToScreenPixel()` 메서드 구현
- [ ] `hitTest()` 메서드 구현 (Paragraph 레벨)
- [ ] 에러 처리 추가 (좌표 범위, 빈 문서)
- [ ] 단위 테스트 작성 (80% 커버리지)

**LayoutEngine**:
- [ ] `LayoutEngineImpl` 클래스 구현
- [ ] `calculateLayout()` 메서드 구현
- [ ] `invalidate()` 메서드 구현
- [ ] `getParagraphBounds()` 메서드 구현
- [ ] `estimateParagraphHeight()` helper 구현
- [ ] 단위 테스트 작성 (75% 커버리지)

**데이터 구조**:
- [ ] `DocumentCoordinate` data class
- [ ] `ScreenCoordinate` data class
- [ ] `DocumentPosition` data class
- [ ] `RectEMU` data class 및 helper 메서드

### 10.3 Day 4 (통합 및 테스트)

- [ ] 통합 테스트 작성
- [ ] 성능 테스트 작성
- [ ] 에러 시나리오 테스트
- [ ] 테스트 커버리지 70% 달성 확인
- [ ] 코드 리뷰

### 10.4 Day 5 (문서화 및 마무리)

- [ ] KDoc 주석 작성
- [ ] README 업데이트
- [ ] 구현 제약사항 문서화
- [ ] Phase 2 확장 계획 정리
- [ ] 최종 리뷰 및 머지

---

## 11. 참고 자료

### 11.1 .docx 표준 문서

- **ISO/IEC 29500-1**: Office Open XML File Formats — Part 1: Fundamentals
- **ECMA-376**: Office Open XML File Formats (5th Edition)
- **DrawingML**: Office Open XML Part 3 (Markup Language Reference)

### 11.2 Android 관련 문서

- **Android Canvas API**: https://developer.android.com/reference/android/graphics/Canvas
- **DisplayMetrics**: https://developer.android.com/reference/android/util/DisplayMetrics
- **Path API**: https://developer.android.com/reference/android/graphics/Path

### 11.3 관련 HLD/LLD

- **HLD 0.11**: 섹션 3.2.7 (레이아웃 모듈), 8.1.7 (인터페이스)
- **텍스트 편집 모듈 LLD 0.5**: TextRenderer 인터페이스
- **문서 관리 모듈 LLD** (작성 예정): Document 도메인 모델

---

## 12. 용어 정리

| 용어 | 설명 |
|------|------|
| **EMU** | English Metric Unit, .docx 표준 좌표 단위 (1 inch = 914,400 EMU) |
| **DPI** | Dots Per Inch, 화면 해상도 단위 |
| **Hit Test** | 화면 좌표로 문서 요소 찾기 |
| **Layout Invalidation** | 레이아웃 무효화, 재계산 필요 표시 |
| **Bounds** | 요소의 경계 영역 (직사각형) |
| **Paragraph** | 문서의 단락 단위 (.docx의 `<w:p>`) |
| **Run** | 단락 내 텍스트 조각 (.docx의 `<w:r>`) |
| **Section** | 페이지 설정 단위 (.docx의 `<w:sect>`) |

---

## 부록 A: MVP vs 완전 버전 비교

| 기능 | MVP Phase 1 | Phase 2 | Phase 3 (완전 버전) |
|------|-----------|---------|------------------|
| **좌표 변환** | 기본 EMU↔Pixel | 동일 | 줌/패닝 지원 |
| **hitTest 정밀도** | Paragraph 레벨 | Run 레벨 | 문자 단위 |
| **레이아웃 업데이트** | 전체 재계산 | 증분 업데이트 | 최적화된 증분 업데이트 |
| **검색 알고리즘** | 순차 탐색 | 순차 탐색 | 이진 탐색 + 공간 인덱싱 |
| **캐싱** | 단순 HashMap | HashMap | WeakHashMap + LRU |
| **DrawingElement** | 미지원 | 지원 | 지원 + 최적화 |
| **성능 목표** | 작은 문서 (<100 단락) | 중간 문서 (<500 단락) | 대형 문서 (1000+ 단락), 120Hz |

---

## 부록 B: 코드 샘플

### B.1 PositionCalculator 사용 예시

```kotlin
// UI Module에서 사용
class DocumentEditorView(
    private val positionCalculator: PositionCalculator,
    private val textEditorEngine: TextEditorEngine
) : View {

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                // 1. 화면 터치 좌표로 문서 위치 찾기
                val position = positionCalculator.hitTest(event.x, event.y)

                // 2. 텍스트 편집 엔진에 커서 위치 설정
                textEditorEngine.setCursor(
                    paragraph = position.paragraph,
                    run = position.run,
                    offset = position.offset
                )

                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
```

### B.2 LayoutEngine 사용 예시

```kotlin
// TextEditorEngine에서 사용
class TextEditorEngineImpl(
    private val document: Document,
    private val layoutEngine: LayoutEngine
) : TextEditorEngine {

    override fun insertText(text: String) {
        val currentParagraph = getCurrentParagraph()

        // 1. 텍스트 삽입
        currentParagraph.insertText(cursorPosition, text)

        // 2. 레이아웃 무효화
        layoutEngine.invalidate(currentParagraph)

        // 3. 레이아웃 재계산 (MVP: 전체)
        layoutEngine.calculateLayout(document)

        // 4. 렌더링 요청
        requestRender()
    }
}
```

### B.3 CoordinateSystem 사용 예시

```kotlin
// 커스텀 View에서 사용
class DocumentRenderView : View {

    override fun onDraw(canvas: Canvas) {
        val dpi = resources.displayMetrics.densityDpi.toFloat()

        for (paragraph in document.paragraphs) {
            val bounds = layoutEngine.getParagraphBounds(paragraph)

            // EMU → Pixel 변환
            val left = CoordinateSystem.emuToPixel(bounds.left, dpi)
            val top = CoordinateSystem.emuToPixel(bounds.top, dpi)
            val right = CoordinateSystem.emuToPixel(bounds.right, dpi)
            val bottom = CoordinateSystem.emuToPixel(bounds.bottom, dpi)

            // 화면에 그리기
            canvas.drawRect(left, top, right, bottom, paint)
        }
    }
}
```

---

## 문서 버전 정보

**최초 작성**: 2025-10-07
**최종 수정**: 2025-10-07
**다음 버전 계획**: Phase 2 시작 시 v0.2 작성 (Run 레벨 hit test 추가)

**작성자**: design-architect (Claude)
**리뷰어**: (리뷰 후 추가)
**승인자**: (승인 후 추가)

---

**문서 끝**
