# Docunote - Low-Level Design (LLD)
## 레이아웃 모듈

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Layout Module
**문서 버전**: 0.1
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.7)

---

## 2. 모듈 개요

### 2.1 책임 (HLD 3.2.7 준수)
- 페이지 레이아웃 관리 (Section 기반)
- 요소 배치 및 위치 계산
- 페이지 단위 구조 유지
- 페이지네이션 (단락을 페이지에 분배)
- 좌표 시스템 관리 (문서 좌표 ↔ 화면 좌표)

### 2.2 책임 범위 제외
- ❌ 실제 렌더링 (렌더링 모듈 담당)
- ❌ 텍스트 편집 로직 (텍스트 편집 모듈 담당)
- ❌ 터치 입력 처리 (각 모듈 담당)
- ❌ 파일 I/O (문서 관리 모듈 담당)

### 2.3 주요 컴포넌트 (HLD 명시)
- **LayoutEngine**: 전체 레이아웃 조정 및 페이지네이션
- **PageManager**: 페이지 생성 및 관리
- **ParagraphLayouter**: 단락 배치 및 줄바꿈
- **CoordinateConverter**: 좌표 시스템 변환
- **LayoutBox**: 배치된 요소의 위치/크기 정보

### 2.4 설계 원칙
- **Section 기반 레이아웃**: 각 Section은 독립적인 페이지 설정 보유
- **불변 레이아웃 결과**: LayoutResult는 불변 객체로 캐싱 가능
- **느긋한 평가**: 실제 필요할 때만 레이아웃 계산
- **문서 일관성**: 모든 기기에서 동일한 페이지 레이아웃 보장

---

## 3. 데이터 모델

### 3.1 구조 다이어그램

```
LayoutEngine
├── PageManager
│   └── List<Page>
│       ├── pageNumber: Int
│       ├── sectionIndex: Int
│       ├── bounds: RectF
│       └── content: PageContent
│           └── List<LayoutBox>
│
└── LayoutResult
    ├── pages: List<Page>
    ├── totalPageCount: Int
    └── getPageAt(index: Int): Page

LayoutBox (요소 배치 정보)
├── elementType: ElementType
├── bounds: RectF (문서 좌표)
├── screenBounds: RectF (화면 좌표)
├── paragraphIndex: Int
├── contentIndex: Int
└── metadata: LayoutMetadata
```

### 3.2 핵심 엔티티 클래스

```kotlin
// ========================================
// 도메인 엔티티 (일반 class)
// ========================================

/**
 * 개별 페이지
 * Section의 SectionProperties를 기반으로 생성
 */
class Page(
    val pageNumber: Int,
    val sectionIndex: Int,
    val bounds: RectF,                    // 페이지 전체 영역 (문서 좌표)
    val contentBounds: RectF,             // 콘텐츠 영역 (마진 제외)
    private val layoutBoxes: MutableList<LayoutBox> = mutableListOf()
) {
    fun addLayoutBox(box: LayoutBox) {
        layoutBoxes.add(box)
    }

    fun getLayoutBoxes(): List<LayoutBox> = layoutBoxes.toList()

    fun getLayoutBoxCount(): Int = layoutBoxes.size

    /**
     * 특정 위치에 있는 LayoutBox 찾기
     */
    fun findLayoutBoxAt(x: Float, y: Float): LayoutBox? {
        return layoutBoxes.findLast { box ->
            box.bounds.contains(x, y)
        }
    }

    /**
     * 특정 영역과 교차하는 모든 LayoutBox 찾기
     */
    fun findLayoutBoxesInBounds(bounds: RectF): List<LayoutBox> {
        return layoutBoxes.filter { box ->
            RectF.intersects(box.bounds, bounds)
        }
    }

    /**
     * 남은 콘텐츠 영역 높이 계산
     */
    fun getRemainingHeight(): Float {
        if (layoutBoxes.isEmpty()) {
            return contentBounds.height()
        }

        val lastBox = layoutBoxes.last()
        val usedHeight = lastBox.bounds.bottom - contentBounds.top
        return contentBounds.height() - usedHeight
    }

    fun copy(): Page {
        return Page(
            pageNumber = pageNumber,
            sectionIndex = sectionIndex,
            bounds = RectF(bounds),
            contentBounds = RectF(contentBounds),
            layoutBoxes = layoutBoxes.map { it.copy() }.toMutableList()
        )
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Page) return false
        return pageNumber == other.pageNumber &&
               sectionIndex == other.sectionIndex &&
               layoutBoxes == other.layoutBoxes
    }

    override fun hashCode(): Int {
        var result = pageNumber
        result = 31 * result + sectionIndex
        result = 31 * result + layoutBoxes.hashCode()
        return result
    }
}

/**
 * 배치된 요소의 위치와 크기 정보
 */
data class LayoutBox(
    val elementType: ElementType,
    val bounds: RectF,                    // 문서 좌표 (EMU 기반)
    val sectionIndex: Int,
    val paragraphIndex: Int,
    val contentIndex: Int?,               // ParagraphContent 내 인덱스 (텍스트는 null)
    val metadata: LayoutMetadata
) {
    /**
     * 화면 좌표로 변환
     */
    fun toScreenBounds(converter: CoordinateConverter, zoom: Float = 1.0f): RectF {
        return converter.documentToScreen(bounds, zoom)
    }

    fun copy(): LayoutBox = LayoutBox(
        elementType = elementType,
        bounds = RectF(bounds),
        sectionIndex = sectionIndex,
        paragraphIndex = paragraphIndex,
        contentIndex = contentIndex,
        metadata = metadata.copy()
    )
}

/**
 * LayoutBox 메타데이터
 */
data class LayoutMetadata(
    val lineNumber: Int = 0,              // 단락 내 줄 번호
    val isFirstLine: Boolean = false,     // 단락의 첫 줄인지
    val isLastLine: Boolean = false,      // 단락의 마지막 줄인지
    val baselineY: Float = 0f,            // 텍스트 베이스라인 Y 좌표
    val textContent: String? = null       // 텍스트 내용 (디버깅용)
)

/**
 * 레이아웃 결과 전체
 * 불변 객체로 캐싱 가능
 */
class LayoutResult(
    private val pages: List<Page>,
    val totalPageCount: Int,
    val documentBounds: RectF             // 전체 문서 영역
) {
    fun getPageAt(index: Int): Page? {
        return pages.getOrNull(index)
    }

    fun getAllPages(): List<Page> = pages

    /**
     * 특정 문서 좌표가 속한 페이지 찾기
     */
    fun findPageContaining(x: Float, y: Float): Page? {
        return pages.find { page ->
            page.bounds.contains(x, y)
        }
    }

    /**
     * 특정 단락이 배치된 페이지들 찾기
     */
    fun findPagesContainingParagraph(
        sectionIndex: Int,
        paragraphIndex: Int
    ): List<Page> {
        return pages.filter { page ->
            page.getLayoutBoxes().any { box ->
                box.sectionIndex == sectionIndex &&
                box.paragraphIndex == paragraphIndex
            }
        }
    }
}

// ========================================
// 열거형
// ========================================

enum class ElementType {
    TEXT_LINE,        // 텍스트 한 줄
    DRAWING,          // 그림/손글씨
    MATH_FORMULA,     // 수식
    SHAPE,            // 도형
    IMAGE             // 이미지
}
```

---

## 4. 좌표 시스템

### 4.1 CoordinateConverter

.docx는 EMU (English Metric Units)를 사용하지만, 렌더링은 픽셀 기반입니다.
이 클래스는 두 좌표계 간 변환을 담당합니다.

```kotlin
/**
 * 좌표 시스템 변환
 *
 * EMU (English Metric Units): .docx 표준 단위
 * - 1 inch = 914,400 EMU
 * - 1 cm = 360,000 EMU
 * - 1 point = 12,700 EMU
 * - 1 pixel (96 DPI) ≈ 9,525 EMU
 */
class CoordinateConverter(
    private val dpi: Float = 96f          // 기본 DPI
) {

    /**
     * EMU → 픽셀
     */
    fun emuToPixels(emu: Int): Float {
        return emu / EMU_PER_PIXEL
    }

    /**
     * 픽셀 → EMU
     */
    fun pixelsToEmu(pixels: Float): Int {
        return (pixels * EMU_PER_PIXEL).toInt()
    }

    /**
     * 포인트 → 픽셀
     */
    fun pointsToPixels(points: Float): Float {
        return points * dpi / 72f
    }

    /**
     * 픽셀 → 포인트
     */
    fun pixelsToPoints(pixels: Float): Float {
        return pixels * 72f / dpi
    }

    /**
     * 문서 좌표(EMU) RectF → 화면 좌표(픽셀) RectF
     */
    fun documentToScreen(documentRect: RectF, zoom: Float = 1.0f): RectF {
        return RectF(
            emuToPixels(documentRect.left.toInt()) * zoom,
            emuToPixels(documentRect.top.toInt()) * zoom,
            emuToPixels(documentRect.right.toInt()) * zoom,
            emuToPixels(documentRect.bottom.toInt()) * zoom
        )
    }

    /**
     * 화면 좌표(픽셀) RectF → 문서 좌표(EMU) RectF
     */
    fun screenToDocument(screenRect: RectF, zoom: Float = 1.0f): RectF {
        return RectF(
            pixelsToEmu(screenRect.left / zoom).toFloat(),
            pixelsToEmu(screenRect.top / zoom).toFloat(),
            pixelsToEmu(screenRect.right / zoom).toFloat(),
            pixelsToEmu(screenRect.bottom / zoom).toFloat()
        )
    }

    companion object {
        const val EMU_PER_INCH = 914400
        const val EMU_PER_CM = 360000
        const val EMU_PER_POINT = 12700
        const val EMU_PER_PIXEL = 9525f   // 96 DPI 기준
    }
}
```

### 4.2 문서 좌표계

.docx의 좌표 원점은 페이지 좌상단입니다:
- X축: 오른쪽으로 증가
- Y축: 아래로 증가
- 단위: EMU

모든 위치 계산은 문서 좌표에서 수행하고, 렌더링 시에만 화면 좌표로 변환합니다.

---

## 5. LayoutEngine 설계

### 5.1 클래스 구조

```kotlin
class LayoutEngine(
    private val document: TextDocument,
    private val pageManager: PageManager,
    private val paragraphLayouter: ParagraphLayouter,
    private val coordinateConverter: CoordinateConverter
) {
    // 레이아웃 결과 캐시
    private var cachedResult: LayoutResult? = null
    private var documentVersion: Int = 0

    /**
     * 전체 문서 레이아웃 계산
     */
    fun layout(): LayoutResult

    /**
     * 특정 섹션만 레이아웃 재계산
     */
    fun relayoutSection(sectionIndex: Int): LayoutResult

    /**
     * 레이아웃 무효화 (문서 수정 시)
     */
    fun invalidate()

    /**
     * 특정 위치의 LayoutBox 찾기
     */
    fun findLayoutBoxAt(x: Float, y: Float): LayoutBox?
}
```

### 5.2 전체 문서 레이아웃 알고리즘

```kotlin
fun layout(): LayoutResult {
    // 캐시 확인
    if (cachedResult != null && !isInvalidated()) {
        return cachedResult!!
    }

    pageManager.clear()
    val allPages = mutableListOf<Page>()
    var globalPageNumber = 1

    // 각 섹션 순회
    for (sectionIndex in 0 until document.body.getSectionCount()) {
        val section = document.body.getSection(sectionIndex)
        val sectionPages = layoutSection(section, sectionIndex, globalPageNumber)

        allPages.addAll(sectionPages)
        globalPageNumber += sectionPages.size
    }

    // 전체 문서 영역 계산
    val documentBounds = calculateDocumentBounds(allPages)

    val result = LayoutResult(
        pages = allPages,
        totalPageCount = allPages.size,
        documentBounds = documentBounds
    )

    cachedResult = result
    return result
}

/**
 * 개별 섹션 레이아웃
 */
private fun layoutSection(
    section: Section,
    sectionIndex: Int,
    startPageNumber: Int
): List<Page> {
    val pages = mutableListOf<Page>()
    var currentPageNumber = startPageNumber

    // 섹션 속성에서 페이지 설정 가져오기
    val pageSize = section.properties.pageSize
    val margins = section.properties.pageMargins
    val orientation = section.properties.pageOrientation

    // 첫 페이지 생성
    var currentPage = pageManager.createPage(
        pageNumber = currentPageNumber++,
        sectionIndex = sectionIndex,
        pageSize = pageSize,
        margins = margins,
        orientation = orientation
    )
    pages.add(currentPage)

    var currentY = currentPage.contentBounds.top

    // 각 단락 배치
    for (paragraphIndex in 0 until section.getParagraphCount()) {
        val paragraph = section.getParagraph(paragraphIndex)

        // 페이지 나누기 전 확인
        if (paragraph.properties.pageBreakBefore) {
            // 새 페이지 시작
            currentPage = pageManager.createPage(
                pageNumber = currentPageNumber++,
                sectionIndex = sectionIndex,
                pageSize = pageSize,
                margins = margins,
                orientation = orientation
            )
            pages.add(currentPage)
            currentY = currentPage.contentBounds.top
        }

        // 단락 레이아웃
        val paragraphLayout = paragraphLayouter.layoutParagraph(
            paragraph = paragraph,
            sectionIndex = sectionIndex,
            paragraphIndex = paragraphIndex,
            availableWidth = currentPage.contentBounds.width(),
            startY = currentY
        )

        // 단락이 페이지를 넘는지 확인
        val remainingHeight = currentPage.getRemainingHeight()

        if (paragraphLayout.totalHeight > remainingHeight) {
            // 페이지 분할 필요
            val splitResult = splitParagraphLayout(
                paragraphLayout,
                remainingHeight,
                currentPage.contentBounds.width()
            )

            // 현재 페이지에 첫 부분 추가
            splitResult.firstPart?.let { firstPart ->
                addLayoutBoxesToPage(currentPage, firstPart.layoutBoxes, currentY)
                currentY += firstPart.totalHeight
            }

            // 남은 부분들은 새 페이지에
            for (remainingPart in splitResult.remainingParts) {
                currentPage = pageManager.createPage(
                    pageNumber = currentPageNumber++,
                    sectionIndex = sectionIndex,
                    pageSize = pageSize,
                    margins = margins,
                    orientation = orientation
                )
                pages.add(currentPage)
                currentY = currentPage.contentBounds.top

                addLayoutBoxesToPage(currentPage, remainingPart.layoutBoxes, currentY)
                currentY += remainingPart.totalHeight
            }
        } else {
            // 단락이 현재 페이지에 모두 들어감
            addLayoutBoxesToPage(currentPage, paragraphLayout.layoutBoxes, currentY)
            currentY += paragraphLayout.totalHeight
        }
    }

    return pages
}

/**
 * LayoutBox들을 페이지에 추가
 */
private fun addLayoutBoxesToPage(
    page: Page,
    layoutBoxes: List<LayoutBox>,
    startY: Float
) {
    var offsetY = 0f
    for (box in layoutBoxes) {
        val adjustedBox = box.copy(
            bounds = RectF(
                box.bounds.left,
                startY + offsetY,
                box.bounds.right,
                startY + offsetY + box.bounds.height()
            )
        )
        page.addLayoutBox(adjustedBox)
        offsetY += box.bounds.height()
    }
}

/**
 * 전체 문서 영역 계산
 */
private fun calculateDocumentBounds(pages: List<Page>): RectF {
    if (pages.isEmpty()) {
        return RectF(0f, 0f, 0f, 0f)
    }

    var minX = Float.MAX_VALUE
    var minY = Float.MAX_VALUE
    var maxX = Float.MIN_VALUE
    var maxY = Float.MIN_VALUE

    for (page in pages) {
        minX = minOf(minX, page.bounds.left)
        minY = minOf(minY, page.bounds.top)
        maxX = maxOf(maxX, page.bounds.right)
        maxY = maxOf(maxY, page.bounds.bottom)
    }

    return RectF(minX, minY, maxX, maxY)
}

fun invalidate() {
    cachedResult = null
    documentVersion++
}

private fun isInvalidated(): Boolean {
    return cachedResult == null
}
```

---

## 6. PageManager 설계

### 6.1 클래스 구조

```kotlin
class PageManager(
    private val coordinateConverter: CoordinateConverter
) {
    private val pages = mutableListOf<Page>()

    /**
     * 새 페이지 생성
     */
    fun createPage(
        pageNumber: Int,
        sectionIndex: Int,
        pageSize: PageSize,
        margins: PageMargins,
        orientation: PageOrientation
    ): Page {
        val bounds = calculatePageBounds(pageNumber, pageSize, orientation)
        val contentBounds = calculateContentBounds(bounds, margins)

        val page = Page(
            pageNumber = pageNumber,
            sectionIndex = sectionIndex,
            bounds = bounds,
            contentBounds = contentBounds
        )

        pages.add(page)
        return page
    }

    fun getAllPages(): List<Page> = pages.toList()

    fun clear() {
        pages.clear()
    }

    /**
     * 페이지 전체 영역 계산 (문서 좌표)
     */
    private fun calculatePageBounds(
        pageNumber: Int,
        pageSize: PageSize,
        orientation: PageOrientation
    ): RectF {
        val width = if (orientation == PageOrientation.PORTRAIT) {
            pageSize.width
        } else {
            pageSize.height
        }

        val height = if (orientation == PageOrientation.PORTRAIT) {
            pageSize.height
        } else {
            pageSize.width
        }

        // 페이지를 세로로 배치 (페이지 번호에 따라 Y 위치 조정)
        val top = (pageNumber - 1) * (height + PAGE_SPACING_EMU)

        return RectF(
            0f,
            top.toFloat(),
            width.toFloat(),
            (top + height).toFloat()
        )
    }

    /**
     * 콘텐츠 영역 계산 (마진 제외)
     */
    private fun calculateContentBounds(
        pageBounds: RectF,
        margins: PageMargins
    ): RectF {
        return RectF(
            pageBounds.left + margins.left,
            pageBounds.top + margins.top,
            pageBounds.right - margins.right,
            pageBounds.bottom - margins.bottom
        )
    }

    companion object {
        // 페이지 간 간격 (EMU)
        private const val PAGE_SPACING_EMU = 36000  // 약 1mm
    }
}
```

---

## 7. ParagraphLayouter 설계

### 7.1 클래스 구조

```kotlin
class ParagraphLayouter(
    private val coordinateConverter: CoordinateConverter,
    private val lineBreaker: LineBreaker
) {

    /**
     * 단락 레이아웃
     */
    fun layoutParagraph(
        paragraph: Paragraph,
        sectionIndex: Int,
        paragraphIndex: Int,
        availableWidth: Float,
        startY: Float
    ): ParagraphLayout {
        val layoutBoxes = mutableListOf<LayoutBox>()
        var currentY = startY

        // 단락 간격 (전)
        currentY += paragraph.properties.spacing.before

        // 각 ParagraphContent 처리
        val textRuns = paragraph.getTextRuns()

        if (textRuns.isNotEmpty()) {
            // 텍스트 줄바꿈
            val lines = lineBreaker.breakIntoLines(
                runs = textRuns,
                availableWidth = availableWidth -
                    paragraph.properties.indentation.left -
                    paragraph.properties.indentation.right,
                paragraphProperties = paragraph.properties
            )

            // 각 줄 배치
            for ((lineIndex, line) in lines.withIndex()) {
                val lineBox = layoutTextLine(
                    line = line,
                    lineIndex = lineIndex,
                    totalLines = lines.size,
                    sectionIndex = sectionIndex,
                    paragraphIndex = paragraphIndex,
                    paragraph = paragraph,
                    availableWidth = availableWidth,
                    y = currentY
                )

                layoutBoxes.add(lineBox)
                currentY += lineBox.bounds.height()
            }
        }

        // Drawing, MathFormula 등 처리
        val nonTextContent = paragraph.getAllContent()
            .filter { it !is ParagraphContent.TextRun }

        for ((contentIndex, content) in nonTextContent.withIndex()) {
            val box = when (content) {
                is ParagraphContent.Drawing -> {
                    layoutDrawing(
                        drawing = content,
                        sectionIndex = sectionIndex,
                        paragraphIndex = paragraphIndex,
                        contentIndex = contentIndex,
                        availableWidth = availableWidth,
                        y = currentY
                    )
                }
                is ParagraphContent.MathFormula -> {
                    layoutMathFormula(
                        formula = content,
                        sectionIndex = sectionIndex,
                        paragraphIndex = paragraphIndex,
                        contentIndex = contentIndex,
                        availableWidth = availableWidth,
                        y = currentY
                    )
                }
                else -> null
            }

            box?.let {
                layoutBoxes.add(it)
                currentY += it.bounds.height()
            }
        }

        // 단락 간격 (후)
        currentY += paragraph.properties.spacing.after

        val totalHeight = currentY - startY

        return ParagraphLayout(
            layoutBoxes = layoutBoxes,
            totalHeight = totalHeight
        )
    }

    /**
     * 텍스트 한 줄 배치
     */
    private fun layoutTextLine(
        line: TextLine,
        lineIndex: Int,
        totalLines: Int,
        sectionIndex: Int,
        paragraphIndex: Int,
        paragraph: Paragraph,
        availableWidth: Float,
        y: Float
    ): LayoutBox {
        val indent = calculateIndent(
            paragraph.properties.indentation,
            isFirstLine = lineIndex == 0
        )

        val lineHeight = calculateLineHeight(
            line = line,
            lineSpacing = paragraph.properties.lineSpacing
        )

        val x = indent
        val width = line.width

        val bounds = RectF(
            x,
            y,
            x + width,
            y + lineHeight
        )

        return LayoutBox(
            elementType = ElementType.TEXT_LINE,
            bounds = bounds,
            sectionIndex = sectionIndex,
            paragraphIndex = paragraphIndex,
            contentIndex = null,
            metadata = LayoutMetadata(
                lineNumber = lineIndex,
                isFirstLine = lineIndex == 0,
                isLastLine = lineIndex == totalLines - 1,
                baselineY = y + line.baseline,
                textContent = line.text
            )
        )
    }

    /**
     * 그림/손글씨 배치
     */
    private fun layoutDrawing(
        drawing: ParagraphContent.Drawing,
        sectionIndex: Int,
        paragraphIndex: Int,
        contentIndex: Int,
        availableWidth: Float,
        y: Float
    ): LayoutBox {
        val drawingData = drawing.drawingData

        // EMU → 문서 좌표
        val width = drawingData.width.toFloat()
        val height = drawingData.height.toFloat()

        // 중앙 정렬
        val x = (availableWidth - width) / 2

        val bounds = RectF(x, y, x + width, y + height)

        return LayoutBox(
            elementType = when (drawingData.type) {
                DrawingType.HANDWRITING -> ElementType.DRAWING
                DrawingType.INLINE_IMAGE, DrawingType.FLOATING_IMAGE -> ElementType.IMAGE
                DrawingType.SHAPE -> ElementType.SHAPE
            },
            bounds = bounds,
            sectionIndex = sectionIndex,
            paragraphIndex = paragraphIndex,
            contentIndex = contentIndex,
            metadata = LayoutMetadata()
        )
    }

    /**
     * 수식 배치
     */
    private fun layoutMathFormula(
        formula: ParagraphContent.MathFormula,
        sectionIndex: Int,
        paragraphIndex: Int,
        contentIndex: Int,
        availableWidth: Float,
        y: Float
    ): LayoutBox {
        // 수식 렌더링 크기는 수식 모듈에서 계산해야 함
        // 여기서는 임시 크기 사용
        val width = availableWidth * 0.5f
        val height = coordinateConverter.pointsToPixels(20f) *
                     CoordinateConverter.EMU_PER_PIXEL

        val x = (availableWidth - width) / 2
        val bounds = RectF(x, y, x + width, y + height)

        return LayoutBox(
            elementType = ElementType.MATH_FORMULA,
            bounds = bounds,
            sectionIndex = sectionIndex,
            paragraphIndex = paragraphIndex,
            contentIndex = contentIndex,
            metadata = LayoutMetadata()
        )
    }

    /**
     * 들여쓰기 계산
     */
    private fun calculateIndent(
        indentation: Indentation,
        isFirstLine: Boolean
    ): Float {
        val baseIndent = indentation.left.toFloat()

        return if (isFirstLine) {
            baseIndent + indentation.firstLine
        } else {
            baseIndent
        }
    }

    /**
     * 줄 높이 계산
     */
    private fun calculateLineHeight(
        line: TextLine,
        lineSpacing: LineSpacing
    ): Float {
        val baseHeight = line.height

        return when (lineSpacing) {
            is LineSpacing.Auto -> baseHeight
            is LineSpacing.Exact -> lineSpacing.value.toFloat()
            is LineSpacing.AtLeast -> maxOf(baseHeight, lineSpacing.value.toFloat())
            is LineSpacing.Multiple -> baseHeight * lineSpacing.value
        }
    }
}

/**
 * 단락 레이아웃 결과
 */
data class ParagraphLayout(
    val layoutBoxes: List<LayoutBox>,
    val totalHeight: Float
)

/**
 * 단락 분할 결과
 */
data class ParagraphSplitResult(
    val firstPart: ParagraphLayout?,
    val remainingParts: List<ParagraphLayout>
)

/**
 * 단락을 페이지 경계에서 분할
 */
private fun splitParagraphLayout(
    paragraphLayout: ParagraphLayout,
    availableHeight: Float,
    availableWidth: Float
): ParagraphSplitResult {
    val boxes = paragraphLayout.layoutBoxes

    if (boxes.isEmpty()) {
        return ParagraphSplitResult(null, emptyList())
    }

    // 첫 페이지에 들어갈 수 있는 박스 찾기
    var splitIndex = 0
    var accumulatedHeight = 0f

    for ((index, box) in boxes.withIndex()) {
        if (accumulatedHeight + box.bounds.height() > availableHeight) {
            break
        }
        accumulatedHeight += box.bounds.height()
        splitIndex = index + 1
    }

    if (splitIndex == 0) {
        // 첫 박스조차 들어가지 않으면 새 페이지에서 시작
        return ParagraphSplitResult(
            firstPart = null,
            remainingParts = listOf(paragraphLayout)
        )
    }

    val firstPart = ParagraphLayout(
        layoutBoxes = boxes.subList(0, splitIndex),
        totalHeight = accumulatedHeight
    )

    val remainingBoxes = boxes.subList(splitIndex, boxes.size)
    val remainingPart = ParagraphLayout(
        layoutBoxes = remainingBoxes,
        totalHeight = remainingBoxes.sumOf { it.bounds.height().toDouble() }.toFloat()
    )

    return ParagraphSplitResult(
        firstPart = firstPart,
        remainingParts = listOf(remainingPart)
    )
}
```

---

## 8. LineBreaker 설계

### 8.1 클래스 구조

```kotlin
/**
 * 텍스트 줄바꿈 처리
 */
class LineBreaker(
    private val textMeasurer: TextMeasurer
) {

    /**
     * Run들을 여러 줄로 분할
     */
    fun breakIntoLines(
        runs: List<Run>,
        availableWidth: Float,
        paragraphProperties: ParagraphProperties
    ): List<TextLine> {
        val lines = mutableListOf<TextLine>()

        // 모든 Run의 텍스트를 하나로 합치고 위치 추적
        val textSegments = runs.map { run ->
            TextSegment(
                text = run.text,
                properties = run.properties,
                run = run
            )
        }

        var currentLineSegments = mutableListOf<TextSegment>()
        var currentLineWidth = 0f

        for (segment in textSegments) {
            val words = segment.text.split(" ")

            for (word in words) {
                val wordWidth = textMeasurer.measureText(
                    word,
                    segment.properties
                )

                if (currentLineWidth + wordWidth > availableWidth) {
                    // 줄바꿈 필요
                    if (currentLineSegments.isNotEmpty()) {
                        lines.add(createTextLine(
                            currentLineSegments,
                            paragraphProperties
                        ))
                        currentLineSegments = mutableListOf()
                        currentLineWidth = 0f
                    }
                }

                currentLineSegments.add(
                    TextSegment(word, segment.properties, segment.run)
                )
                currentLineWidth += wordWidth
            }
        }

        // 마지막 줄
        if (currentLineSegments.isNotEmpty()) {
            lines.add(createTextLine(currentLineSegments, paragraphProperties))
        }

        return lines
    }

    private fun createTextLine(
        segments: List<TextSegment>,
        paragraphProperties: ParagraphProperties
    ): TextLine {
        val text = segments.joinToString(" ") { it.text }
        val width = segments.sumOf {
            textMeasurer.measureText(it.text, it.properties).toDouble()
        }.toFloat()

        val height = segments.maxOfOrNull {
            textMeasurer.measureHeight(it.properties)
        } ?: 0f

        val baseline = height * 0.8f  // 임시: 실제로는 폰트 메트릭 사용

        return TextLine(
            text = text,
            segments = segments,
            width = width,
            height = height,
            baseline = baseline
        )
    }
}

/**
 * 텍스트 한 줄
 */
data class TextLine(
    val text: String,
    val segments: List<TextSegment>,
    val width: Float,
    val height: Float,
    val baseline: Float
)

/**
 * 텍스트 조각
 */
data class TextSegment(
    val text: String,
    val properties: RunProperties,
    val run: Run
)

/**
 * 텍스트 측정 인터페이스
 * 실제 구현은 Android의 Paint, TextPaint 사용
 */
interface TextMeasurer {
    fun measureText(text: String, properties: RunProperties): Float
    fun measureHeight(properties: RunProperties): Float
}
```

---

## 9. 렌더링 모듈과의 인터페이스

### 9.1 LayoutProvider

```kotlin
/**
 * 렌더링 모듈에 레이아웃 정보 제공
 */
interface LayoutProvider {
    /**
     * 현재 레이아웃 결과 가져오기
     */
    fun getLayoutResult(): LayoutResult

    /**
     * 특정 페이지 가져오기
     */
    fun getPage(pageNumber: Int): Page?

    /**
     * 화면에 보이는 페이지들 가져오기
     */
    fun getVisiblePages(viewport: RectF, zoom: Float): List<Page>

    /**
     * 특정 위치의 LayoutBox 찾기
     */
    fun findLayoutBoxAt(x: Float, y: Float): LayoutBox?
}

class LayoutEngineProvider(
    private val layoutEngine: LayoutEngine,
    private val coordinateConverter: CoordinateConverter
) : LayoutProvider {

    override fun getLayoutResult(): LayoutResult {
        return layoutEngine.layout()
    }

    override fun getPage(pageNumber: Int): Page? {
        val result = layoutEngine.layout()
        return result.getPageAt(pageNumber - 1)
    }

    override fun getVisiblePages(viewport: RectF, zoom: Float): List<Page> {
        val result = layoutEngine.layout()
        val documentViewport = coordinateConverter.screenToDocument(viewport, zoom)

        return result.getAllPages().filter { page ->
            RectF.intersects(page.bounds, documentViewport)
        }
    }

    override fun findLayoutBoxAt(x: Float, y: Float): LayoutBox? {
        val result = layoutEngine.layout()
        val page = result.findPageContaining(x, y) ?: return null
        return page.findLayoutBoxAt(x, y)
    }
}
```

---

## 10. TextDocument와의 통합

### 10.1 통합 시나리오

```kotlin
/**
 * 사용 예제: 문서 로드 후 레이아웃
 */
fun exampleLayoutDocument(document: TextDocument) {
    // 1. 좌표 변환기 생성
    val coordinateConverter = CoordinateConverter(dpi = 96f)

    // 2. 텍스트 측정기 준비 (Android Paint 기반)
    val textMeasurer = AndroidTextMeasurer()

    // 3. 하위 컴포넌트 생성
    val pageManager = PageManager(coordinateConverter)
    val lineBreaker = LineBreaker(textMeasurer)
    val paragraphLayouter = ParagraphLayouter(coordinateConverter, lineBreaker)

    // 4. LayoutEngine 생성
    val layoutEngine = LayoutEngine(
        document = document,
        pageManager = pageManager,
        paragraphLayouter = paragraphLayouter,
        coordinateConverter = coordinateConverter
    )

    // 5. 레이아웃 계산
    val layoutResult = layoutEngine.layout()

    // 6. 결과 확인
    println("총 페이지 수: ${layoutResult.totalPageCount}")

    for (page in layoutResult.getAllPages()) {
        println("페이지 ${page.pageNumber}:")
        println("  레이아웃 박스 수: ${page.getLayoutBoxCount()}")

        for (box in page.getLayoutBoxes()) {
            when (box.elementType) {
                ElementType.TEXT_LINE -> {
                    println("    텍스트: ${box.metadata.textContent}")
                }
                ElementType.DRAWING -> {
                    println("    그림/손글씨")
                }
                else -> {
                    println("    기타: ${box.elementType}")
                }
            }
        }
    }
}
```

### 10.2 문서 수정 시 레이아웃 갱신

```kotlin
/**
 * TextEditorEngine과의 통합
 */
class DocumentEditor(
    private val textEditorEngine: TextEditorEngine,
    private val layoutEngine: LayoutEngine
) {
    init {
        // 텍스트 편집 시 레이아웃 무효화
        textEditorEngine.addListener(object : TextEditorListener {
            override fun onDocumentChanged() {
                layoutEngine.invalidate()
            }
        })
    }

    fun insertText(position: Int, text: String) {
        textEditorEngine.insertText(position, text)
        // layoutEngine.invalidate()는 리스너에서 자동 호출됨
    }

    fun getLayoutResult(): LayoutResult {
        return layoutEngine.layout()
    }
}
```

---

## 11. 손글씨 모듈과의 통합

### 11.1 손글씨 배치

손글씨는 `Stroke` → `DrawingElement` → `ParagraphContent.Drawing` 형태로 문서에 삽입되므로,
레이아웃 모듈은 일반 Drawing과 동일하게 처리합니다.

```kotlin
/**
 * 손글씨 통합 예제
 */
fun exampleHandwritingLayout() {
    // 1. 손글씨 작성
    val handwritingLayer = HandwritingLayer()
    val stroke = Stroke(
        points = mutableListOf(
            StrokePoint(100f, 100f, 1.0f),
            StrokePoint(200f, 200f, 1.0f)
        ),
        penSettings = PenSettings()
    )
    handwritingLayer.addStroke(stroke)

    // 2. TextDocument에 삽입
    val document = TextDocument(Body())
    val section = document.body.getSection(0)
    val paragraph = section.getParagraph(0)

    for (s in handwritingLayer.getAllStrokes()) {
        val drawingElement = s.toDrawingElement()
        paragraph.addContent(
            ParagraphContent.Drawing("handwriting_${s.hashCode()}", drawingElement)
        )
    }

    // 3. 레이아웃 계산
    val layoutEngine = LayoutEngine(
        document = document,
        pageManager = PageManager(CoordinateConverter()),
        paragraphLayouter = ParagraphLayouter(
            CoordinateConverter(),
            LineBreaker(AndroidTextMeasurer())
        ),
        coordinateConverter = CoordinateConverter()
    )

    val layoutResult = layoutEngine.layout()

    // 4. 손글씨 LayoutBox 찾기
    for (page in layoutResult.getAllPages()) {
        val handwritingBoxes = page.getLayoutBoxes().filter {
            it.elementType == ElementType.DRAWING
        }

        println("페이지 ${page.pageNumber}의 손글씨: ${handwritingBoxes.size}개")

        for (box in handwritingBoxes) {
            println("  위치: (${box.bounds.left}, ${box.bounds.top})")
            println("  크기: ${box.bounds.width()} x ${box.bounds.height()}")
        }
    }
}
```

### 11.2 손글씨와 텍스트의 Z-order

레이아웃 모듈은 `ParagraphContent`의 순서대로 `LayoutBox`를 생성하므로,
문서에서 손글씨가 텍스트 뒤에 삽입되면 렌더링 시 위에 그려집니다.

```kotlin
// 텍스트 먼저, 손글씨 나중 → 손글씨가 위에 렌더링됨
paragraph.addContent(ParagraphContent.TextRun(Run("안녕하세요")))
paragraph.addContent(ParagraphContent.Drawing("hw1", handwritingElement))

// LayoutBox 순서도 동일
// [LayoutBox(TEXT_LINE), LayoutBox(DRAWING)]
// 렌더링 모듈은 이 순서대로 그리므로 DRAWING이 위에 표시됨
```

---

## 12. 성능 최적화

### 12.1 레이아웃 캐싱

```kotlin
class CachedLayoutEngine(
    private val layoutEngine: LayoutEngine
) {
    private var cache: LayoutResult? = null
    private var cacheKey: String = ""

    fun layout(document: TextDocument): LayoutResult {
        val newKey = calculateDocumentHash(document)

        if (cache != null && cacheKey == newKey) {
            return cache!!
        }

        val result = layoutEngine.layout()
        cache = result
        cacheKey = newKey

        return result
    }

    private fun calculateDocumentHash(document: TextDocument): String {
        return document.hashCode().toString()
    }
}
```

### 12.2 부분 레이아웃 재계산

```kotlin
/**
 * 특정 단락만 수정된 경우 해당 페이지만 재계산
 */
fun relayoutParagraph(
    paragraphIndex: Int,
    sectionIndex: Int
): LayoutResult {
    // 해당 단락이 속한 페이지 찾기
    val currentResult = cachedResult ?: layout()
    val affectedPages = currentResult.findPagesContainingParagraph(
        sectionIndex,
        paragraphIndex
    )

    // 해당 페이지만 재계산
    // (실제 구현은 복잡하므로 간략화)
    return layout()  // 임시: 전체 재계산
}
```

### 12.3 뷰포트 기반 레이아웃

```kotlin
/**
 * 화면에 보이는 페이지만 상세 레이아웃
 */
fun layoutVisiblePages(
    viewport: RectF,
    zoom: Float
): List<Page> {
    val result = layout()
    return result.getAllPages().filter { page ->
        val screenBounds = coordinateConverter.documentToScreen(page.bounds, zoom)
        RectF.intersects(screenBounds, viewport)
    }
}
```

---

## 13. 공개 인터페이스

```kotlin
interface ILayoutEngine {
    /**
     * 전체 문서 레이아웃
     */
    fun layout(): LayoutResult

    /**
     * 특정 섹션 재레이아웃
     */
    fun relayoutSection(sectionIndex: Int): LayoutResult

    /**
     * 레이아웃 무효화
     */
    fun invalidate()

    /**
     * 특정 위치의 요소 찾기
     */
    fun findLayoutBoxAt(x: Float, y: Float): LayoutBox?

    /**
     * 좌표 변환기 가져오기
     */
    fun getCoordinateConverter(): CoordinateConverter
}
```

---

## 14. 단위 테스트 예제

```kotlin
class LayoutEngineTest {

    @Test
    fun `단일 단락 레이아웃 테스트`() {
        // Given
        val document = TextDocument(
            body = Body(
                sections = mutableListOf(
                    Section(
                        paragraphs = mutableListOf(
                            Paragraph(
                                content = mutableListOf(
                                    ParagraphContent.TextRun(Run("Hello World"))
                                )
                            )
                        )
                    )
                )
            )
        )

        val layoutEngine = createLayoutEngine(document)

        // When
        val result = layoutEngine.layout()

        // Then
        assertEquals(1, result.totalPageCount)
        val page = result.getPageAt(0)!!
        assertTrue(page.getLayoutBoxCount() > 0)
        assertEquals(ElementType.TEXT_LINE, page.getLayoutBoxes()[0].elementType)
    }

    @Test
    fun `페이지 넘김 테스트`() {
        // Given
        val document = createLongDocument()  // 여러 페이지 필요한 긴 문서
        val layoutEngine = createLayoutEngine(document)

        // When
        val result = layoutEngine.layout()

        // Then
        assertTrue(result.totalPageCount > 1)

        // 첫 페이지와 두 번째 페이지가 연속적인지 확인
        val page1 = result.getPageAt(0)!!
        val page2 = result.getPageAt(1)!!
        assertEquals(1, page1.pageNumber)
        assertEquals(2, page2.pageNumber)
    }

    @Test
    fun `손글씨 배치 테스트`() {
        // Given
        val stroke = Stroke(
            points = mutableListOf(
                StrokePoint(0f, 0f),
                StrokePoint(100f, 100f)
            ),
            penSettings = PenSettings()
        )

        val drawingElement = stroke.toDrawingElement()
        val paragraph = Paragraph(
            content = mutableListOf(
                ParagraphContent.Drawing("hw1", drawingElement)
            )
        )

        val document = TextDocument(
            body = Body(
                sections = mutableListOf(Section(paragraphs = mutableListOf(paragraph)))
            )
        )

        val layoutEngine = createLayoutEngine(document)

        // When
        val result = layoutEngine.layout()

        // Then
        val page = result.getPageAt(0)!!
        val drawingBoxes = page.getLayoutBoxes().filter {
            it.elementType == ElementType.DRAWING
        }

        assertEquals(1, drawingBoxes.size)
        assertEquals(ElementType.DRAWING, drawingBoxes[0].elementType)
    }

    private fun createLayoutEngine(document: TextDocument): LayoutEngine {
        val coordinateConverter = CoordinateConverter()
        val textMeasurer = MockTextMeasurer()
        val pageManager = PageManager(coordinateConverter)
        val lineBreaker = LineBreaker(textMeasurer)
        val paragraphLayouter = ParagraphLayouter(coordinateConverter, lineBreaker)

        return LayoutEngine(
            document = document,
            pageManager = pageManager,
            paragraphLayouter = paragraphLayouter,
            coordinateConverter = coordinateConverter
        )
    }
}

class MockTextMeasurer : TextMeasurer {
    override fun measureText(text: String, properties: RunProperties): Float {
        return text.length * 10f  // 간단한 측정
    }

    override fun measureHeight(properties: RunProperties): Float {
        return 20f  // 고정 높이
    }
}
```

---

## 15. 텍스트/손글씨 모듈과의 통합 검증

### 15.1 통합 플로우

```
[텍스트 편집]
TextEditorEngine.insertText()
  → TextDocument 업데이트
  → LayoutEngine.invalidate() 호출
  → 다음 렌더링 시 layout() 재계산

[손글씨 작성]
StrokeEngine.endStroke()
  → Stroke 생성
  → Stroke.toDrawingElement()
  → ParagraphContent.Drawing으로 문서 삽입
  → LayoutEngine.invalidate() 호출
  → 다음 렌더링 시 layout() 재계산

[레이아웃 계산]
LayoutEngine.layout()
  → 각 Section 순회
  → 각 Paragraph 순회
  → ParagraphContent 처리
    - TextRun → LineBreaker → TextLine → LayoutBox
    - Drawing → LayoutBox (손글씨 포함)
  → Page에 LayoutBox 배치
  → LayoutResult 반환

[렌더링]
RenderingModule.render(layoutResult)
  → 각 Page의 LayoutBox 순회
  → ElementType에 따라 렌더링
    - TEXT_LINE → TextRenderer
    - DRAWING → HandwritingRenderer (손글씨)
  → Canvas에 그리기
```

### 15.2 통합 검증 체크리스트

✅ **TextDocument 구조 호환성**
- Section의 SectionProperties에서 PageSize, PageMargins 읽기 가능
- Paragraph의 ParagraphProperties에서 정렬, 간격 정보 읽기 가능
- ParagraphContent의 혼합 콘텐츠 처리 가능

✅ **손글씨 통합**
- Stroke → DrawingElement 변환 검증
- DrawingElement.width/height가 EMU 단위인지 확인
- DrawingElement.type == DrawingType.HANDWRITING 구분 가능

✅ **좌표 시스템**
- 문서 좌표(EMU)와 화면 좌표(픽셀) 변환 정확성
- 손글씨 Stroke의 bounds와 DrawingElement의 width/height 일치

✅ **레이아웃 무효화**
- TextEditorEngine이 문서 수정 시 LayoutEngine.invalidate() 호출
- StrokeEngine이 손글씨 추가 시 LayoutEngine.invalidate() 호출

---

**문서 버전**: 0.1
**변경 사항**: 초안 작성, 텍스트/손글씨 모듈과 통합 설계
**작성 완료일**: 2025-10-06
**다음 문서**: 렌더링 모듈 LLD
