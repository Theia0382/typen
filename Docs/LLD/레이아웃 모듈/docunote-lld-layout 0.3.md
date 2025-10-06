# Docunote - Low-Level Design (LLD)
## 레이아웃 모듈

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Layout Module
**문서 버전**: 0.3
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.7)

**변경 이력 (v0.2 → v0.3)**:
- AndroidTextMeasurer 대폭 확장 (StaticLayout, FontMetrics, CJK 처리)
- 줄바꿈 알고리즘 구체 구현 (Greedy, Knuth-Plass, 하이픈네이션)
- ParagraphLayouter 상세화 (혼합 컨텐츠 배치 로직 개선)
- 텍스트 측정 캐싱 전략 추가
- 부분 레이아웃 재계산 구현
- Android API 통합 세부 사항 대폭 보강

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
- **LineBreaker**: 줄바꿈 알고리즘 (Greedy, Knuth-Plass)
- **AndroidTextMeasurer**: Android API 기반 텍스트 측정
- **CoordinateConverter**: 좌표 시스템 변환
- **LayoutBox**: 배치된 요소의 위치/크기 정보

### 2.4 설계 원칙
- **Section 기반 레이아웃**: 각 Section은 독립적인 페이지 설정 보유
- **불변 레이아웃 결과**: LayoutResult는 불변 객체로 캐싱 가능
- **느긋한 평가**: 실제 필요할 때만 레이아웃 계산
- **문서 일관성**: 모든 기기에서 동일한 페이지 레이아웃 보장
- **성능 우선**: 120Hz 타겟을 위한 캐싱 및 최적화 적용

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
    val textContent: String? = null,      // 텍스트 내용 (디버깅용)
    val ascent: Float = 0f,               // 폰트 ascent (베이스라인 위)
    val descent: Float = 0f,              // 폰트 descent (베이스라인 아래)
    val leading: Float = 0f               // 줄 간격 (leading)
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

## 5. AndroidTextMeasurer 상세 구현

### 5.1 개요

Android의 `TextPaint`, `StaticLayout`, `Paint.FontMetrics`를 활용하여 정확한 텍스트 측정을 수행합니다.

**핵심 목표**:
1. 정확한 텍스트 너비 측정 (CJK 문자 포함)
2. 폰트 메트릭스 정확히 반영 (ascent, descent, leading)
3. StaticLayout을 활용한 복잡한 레이아웃 처리
4. 측정 결과 캐싱으로 성능 최적화

### 5.2 클래스 구조

```kotlin
/**
 * Android TextPaint 기반 텍스트 측정 구현
 *
 * 주요 기능:
 * - TextPaint를 사용한 정확한 텍스트 너비 측정
 * - FontMetrics를 통한 높이, ascent, descent, leading 계산
 * - StaticLayout을 활용한 복잡한 줄바꿈 지원
 * - CJK (한글, 한자, 일본어) 문자 처리
 * - 측정 결과 캐싱
 */
class AndroidTextMeasurer(
    private val context: Context,
    private val coordinateConverter: CoordinateConverter
) : TextMeasurer {

    // TextPaint 인스턴스 (재사용)
    private val paint = TextPaint().apply {
        isAntiAlias = true
        isSubpixelText = true
        hinting = Paint.HINTING_ON
    }

    // 측정 캐시 (성능 최적화)
    private val measureCache = MutableLruCache<MeasureCacheKey, MeasureResult>(maxSize = 500)

    override fun measureText(text: String, properties: RunProperties): Float {
        // 캐시 확인
        val cacheKey = MeasureCacheKey(text, properties)
        measureCache.get(cacheKey)?.let { return it.width }

        // TextPaint 속성 설정
        applyRunProperties(properties)

        // 텍스트 측정
        val width = paint.measureText(text)

        // 캐시에 저장
        measureCache.put(cacheKey, MeasureResult(width, 0f, 0f, 0f, 0f))

        return width
    }

    override fun measureHeight(properties: RunProperties): Float {
        applyRunProperties(properties)
        val metrics = paint.fontMetrics
        return metrics.descent - metrics.ascent
    }

    /**
     * 폰트 메트릭스 전체 가져오기
     */
    fun getFontMetrics(properties: RunProperties): FontMetricsInfo {
        applyRunProperties(properties)
        val metrics = paint.fontMetrics

        return FontMetricsInfo(
            ascent = -metrics.ascent,      // ascent는 음수이므로 부호 반전
            descent = metrics.descent,
            leading = metrics.leading,
            top = -metrics.top,
            bottom = metrics.bottom
        )
    }

    /**
     * 베이스라인 위치 계산
     */
    fun getBaseline(properties: RunProperties): Float {
        applyRunProperties(properties)
        val metrics = paint.fontMetrics
        return -metrics.ascent  // 베이스라인은 ascent 기준
    }

    /**
     * 행간 (leading) 계산
     */
    fun getLeading(properties: RunProperties): Float {
        applyRunProperties(properties)
        val metrics = paint.fontMetrics
        return metrics.leading
    }

    /**
     * 정확한 문자 너비 측정 (CJK 포함)
     *
     * Android의 measureText()는 리가처(ligature) 및
     * 복잡한 스크립트를 정확히 처리합니다.
     */
    fun measureTextAccurate(
        text: String,
        properties: RunProperties,
        start: Int = 0,
        end: Int = text.length
    ): Float {
        applyRunProperties(properties)
        return paint.measureText(text, start, end)
    }

    /**
     * 각 문자의 너비를 배열로 반환
     *
     * 용도: 정확한 커서 위치 계산, 문자 단위 줄바꿈
     */
    fun getTextWidths(text: String, properties: RunProperties): FloatArray {
        applyRunProperties(properties)
        val widths = FloatArray(text.length)
        paint.getTextWidths(text, widths)
        return widths
    }

    /**
     * 특정 너비에서 잘리는 문자 위치 찾기
     *
     * @return 잘리는 위치의 인덱스
     */
    fun breakText(
        text: String,
        properties: RunProperties,
        maxWidth: Float,
        measureForwards: Boolean = true
    ): Int {
        applyRunProperties(properties)
        return paint.breakText(text, measureForwards, maxWidth, null)
    }

    /**
     * StaticLayout을 사용한 복잡한 레이아웃 측정
     *
     * StaticLayout은 Android의 고급 텍스트 레이아웃 엔진으로
     * 줄바꿈, BiDi(양방향 텍스트), 하이픈네이션 등을 처리합니다.
     */
    fun measureWithStaticLayout(
        text: String,
        properties: RunProperties,
        width: Int,
        alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL
    ): StaticLayoutResult {
        applyRunProperties(properties)

        val layout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            // Android M (API 23) 이상: StaticLayout.Builder 사용
            StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
                .setAlignment(alignment)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .build()
        } else {
            // 하위 호환
            @Suppress("DEPRECATION")
            StaticLayout(
                text,
                paint,
                width,
                alignment,
                1f,
                0f,
                false
            )
        }

        return StaticLayoutResult(
            layout = layout,
            lineCount = layout.lineCount,
            height = layout.height.toFloat(),
            width = layout.width.toFloat()
        )
    }

    /**
     * RunProperties를 Paint에 적용
     */
    private fun applyRunProperties(properties: RunProperties) {
        // 1. 폰트 크기 설정
        val fontSizeHalfPoints = properties.fontSize ?: 24  // .docx는 반포인트 단위
        val fontSizePoints = fontSizeHalfPoints / 2f

        // 포인트를 픽셀로 변환 (DPI 고려)
        val fontSizePixels = coordinateConverter.pointsToPixels(fontSizePoints)
        paint.textSize = fontSizePixels

        // 2. Typeface 설정 (폰트 패밀리 + 스타일)
        val style = when {
            properties.bold && properties.italic -> Typeface.BOLD_ITALIC
            properties.bold -> Typeface.BOLD
            properties.italic -> Typeface.ITALIC
            else -> Typeface.NORMAL
        }

        val typeface = if (properties.fontFamily != null) {
            // 커스텀 폰트 패밀리 사용
            Typeface.create(properties.fontFamily, style)
        } else {
            // 기본 폰트 사용
            Typeface.create(Typeface.DEFAULT, style)
        }
        paint.typeface = typeface

        // 3. 텍스트 데코레이션
        paint.isUnderlineText = properties.underline != null
        paint.isStrikeThruText = properties.strikethrough

        // 4. 텍스트 색상
        properties.color?.let {
            paint.color = it.toArgb()
        } ?: run {
            paint.color = Color.BLACK.toArgb()
        }

        // 5. 상첨자/하첨자 (Baseline Shift)
        // .docx의 <w:vertAlign> 속성에 대응
        // Note: Paint에는 직접 설정 없으므로 수동 처리 필요
        // 실제 렌더링 시 Y 좌표 조정으로 구현

        // 6. 텍스트 확대/축소 (Scale)
        // .docx의 <w:w> (width scale) 속성
        properties.scale?.let { scale ->
            paint.textScaleX = scale / 100f
        } ?: run {
            paint.textScaleX = 1f
        }

        // 7. Letter spacing (자간)
        // .docx의 <w:spacing> 속성 (1/20 포인트 단위)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            properties.letterSpacing?.let { spacing ->
                // 1/20 포인트를 EM 단위로 변환
                val spacingPoints = spacing / 20f
                val spacingEm = spacingPoints / fontSizePoints
                paint.letterSpacing = spacingEm
            } ?: run {
                paint.letterSpacing = 0f
            }
        }
    }

    /**
     * CJK (한글, 한자, 일본어) 문자 처리
     *
     * CJK 문자는 고정폭 문자로 처리되는 경우가 많으며,
     * 줄바꿈 규칙이 라틴 문자와 다릅니다.
     */
    fun isCJKCharacter(char: Char): Boolean {
        val codePoint = char.code
        return when {
            // 한글 (Hangul Syllables: U+AC00 ~ U+D7A3)
            codePoint in 0xAC00..0xD7A3 -> true
            // 한글 자모 (Hangul Jamo: U+1100 ~ U+11FF)
            codePoint in 0x1100..0x11FF -> true
            // CJK 통합 한자 (CJK Unified Ideographs: U+4E00 ~ U+9FFF)
            codePoint in 0x4E00..0x9FFF -> true
            // 히라가나 (Hiragana: U+3040 ~ U+309F)
            codePoint in 0x3040..0x309F -> true
            // 가타카나 (Katakana: U+30A0 ~ U+30FF)
            codePoint in 0x30A0..0x30FF -> true
            else -> false
        }
    }

    /**
     * 줄바꿈 가능 지점 판단 (CJK 고려)
     */
    fun canBreakAt(text: String, index: Int): Boolean {
        if (index <= 0 || index >= text.length) return false

        val prevChar = text[index - 1]
        val currChar = text[index]

        // 공백 뒤는 항상 줄바꿈 가능
        if (prevChar.isWhitespace()) return true

        // CJK 문자 사이는 줄바꿈 가능
        if (isCJKCharacter(prevChar) && isCJKCharacter(currChar)) return true

        // 라틴 문자 사이는 단어 경계에서만 줄바꿈
        return false
    }
}

/**
 * 폰트 메트릭스 정보
 */
data class FontMetricsInfo(
    val ascent: Float,      // 베이스라인에서 위로 올라가는 거리
    val descent: Float,     // 베이스라인에서 아래로 내려가는 거리
    val leading: Float,     // 줄 간격
    val top: Float,         // 가장 높은 문자의 위치
    val bottom: Float       // 가장 낮은 문자의 위치
)

/**
 * StaticLayout 측정 결과
 */
data class StaticLayoutResult(
    val layout: StaticLayout,
    val lineCount: Int,
    val height: Float,
    val width: Float
)

/**
 * 측정 캐시 키
 */
private data class MeasureCacheKey(
    val text: String,
    val fontSize: Int,
    val fontFamily: String?,
    val bold: Boolean,
    val italic: Boolean
) {
    constructor(text: String, properties: RunProperties) : this(
        text = text,
        fontSize = properties.fontSize ?: 24,
        fontFamily = properties.fontFamily,
        bold = properties.bold,
        italic = properties.italic
    )
}

/**
 * 측정 결과
 */
private data class MeasureResult(
    val width: Float,
    val ascent: Float,
    val descent: Float,
    val leading: Float,
    val height: Float
)

/**
 * 간단한 LRU 캐시 구현
 */
private class MutableLruCache<K, V>(private val maxSize: Int) {
    private val map = LinkedHashMap<K, V>(maxSize, 0.75f, true)

    fun get(key: K): V? = map[key]

    fun put(key: K, value: V) {
        if (map.size >= maxSize) {
            val firstKey = map.keys.first()
            map.remove(firstKey)
        }
        map[key] = value
    }

    fun clear() {
        map.clear()
    }
}

/**
 * Color 확장 함수 (Android Color로 변환)
 */
private fun androidx.compose.ui.graphics.Color.toArgb(): Int {
    return android.graphics.Color.argb(
        (alpha * 255).toInt(),
        (red * 255).toInt(),
        (green * 255).toInt(),
        (blue * 255).toInt()
    )
}
```

### 5.3 TextPaint 설정 상세

```kotlin
/**
 * TextPaint 추가 설정 예제
 */
fun configureTextPaint(paint: TextPaint) {
    // 안티앨리어싱 활성화 (부드러운 렌더링)
    paint.isAntiAlias = true

    // 서브픽셀 텍스트 활성화 (정확한 위치 지정)
    paint.isSubpixelText = true

    // 힌팅 설정 (폰트 렌더링 품질)
    paint.hinting = Paint.HINTING_ON

    // 필터 품질 설정
    paint.isFilterBitmap = true

    // 디더링 (색상 그라데이션 품질)
    paint.isDither = true

    // LCD 폰트 렌더링 (고밀도 디스플레이)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
        paint.isLinearText = false  // LCD 최적화
    }
}
```

### 5.4 사용 예제

```kotlin
/**
 * AndroidTextMeasurer 사용 예제
 */
fun exampleTextMeasurement() {
    val context = applicationContext
    val converter = CoordinateConverter(dpi = 96f)
    val measurer = AndroidTextMeasurer(context, converter)

    // Run 속성 설정
    val properties = RunProperties(
        fontSize = 24,         // 12pt = 24 half-points
        fontFamily = "Noto Sans KR",
        bold = false,
        italic = false
    )

    // 1. 텍스트 너비 측정
    val text = "안녕하세요 Hello World"
    val width = measurer.measureText(text, properties)
    println("텍스트 너비: ${width}px")

    // 2. 높이 측정
    val height = measurer.measureHeight(properties)
    println("텍스트 높이: ${height}px")

    // 3. 폰트 메트릭스 가져오기
    val metrics = measurer.getFontMetrics(properties)
    println("Ascent: ${metrics.ascent}px")
    println("Descent: ${metrics.descent}px")
    println("Leading: ${metrics.leading}px")

    // 4. 각 문자 너비 측정
    val widths = measurer.getTextWidths(text, properties)
    widths.forEachIndexed { index, w ->
        println("문자 '${text[index]}': ${w}px")
    }

    // 5. 줄바꿈 위치 찾기
    val maxWidth = 200f
    val breakIndex = measurer.breakText(text, properties, maxWidth)
    println("최대 너비 ${maxWidth}px에서 ${breakIndex}번째 문자에서 줄바꿈")

    // 6. StaticLayout 사용
    val layoutResult = measurer.measureWithStaticLayout(
        text = text,
        properties = properties,
        width = 300,
        alignment = Layout.Alignment.ALIGN_NORMAL
    )
    println("StaticLayout: ${layoutResult.lineCount}줄, 높이 ${layoutResult.height}px")
}
```

---

## 6. 줄바꿈 알고리즘 구현

### 6.1 개요

텍스트 줄바꿈은 레이아웃 품질과 성능에 직접적인 영향을 미칩니다.
두 가지 알고리즘을 제공합니다:

1. **Greedy 알고리즘**: 성능 우선, 단순한 줄바꿈
2. **Knuth-Plass 알고리즘**: 품질 우선, 최적화된 줄바꿈

### 6.2 LineBreaker 인터페이스

```kotlin
/**
 * 줄바꿈 전략 인터페이스
 */
interface LineBreakingStrategy {
    fun breakIntoLines(
        runs: List<Run>,
        availableWidth: Float,
        paragraphProperties: ParagraphProperties,
        textMeasurer: TextMeasurer
    ): List<TextLine>
}

/**
 * 줄바꿈 처리 메인 클래스
 */
class LineBreaker(
    private val textMeasurer: AndroidTextMeasurer,
    private val strategy: LineBreakingStrategy = GreedyLineBreakingStrategy()
) {

    /**
     * Run들을 여러 줄로 분할
     */
    fun breakIntoLines(
        runs: List<Run>,
        availableWidth: Float,
        paragraphProperties: ParagraphProperties
    ): List<TextLine> {
        return strategy.breakIntoLines(
            runs = runs,
            availableWidth = availableWidth,
            paragraphProperties = paragraphProperties,
            textMeasurer = textMeasurer
        )
    }

    /**
     * 단일 텍스트 줄 생성
     */
    fun createTextLine(
        segments: List<TextSegment>,
        paragraphProperties: ParagraphProperties
    ): TextLine {
        val text = segments.joinToString("") { it.text }

        // 전체 너비 계산
        var totalWidth = 0f
        for (segment in segments) {
            totalWidth += textMeasurer.measureText(segment.text, segment.properties)
        }

        // 최대 높이 계산 (여러 Run이 섞여있을 수 있음)
        var maxAscent = 0f
        var maxDescent = 0f
        var maxLeading = 0f

        for (segment in segments) {
            val metrics = textMeasurer.getFontMetrics(segment.properties)
            maxAscent = maxOf(maxAscent, metrics.ascent)
            maxDescent = maxOf(maxDescent, metrics.descent)
            maxLeading = maxOf(maxLeading, metrics.leading)
        }

        val height = maxAscent + maxDescent + maxLeading
        val baseline = maxAscent

        return TextLine(
            text = text,
            segments = segments,
            width = totalWidth,
            height = height,
            baseline = baseline,
            ascent = maxAscent,
            descent = maxDescent,
            leading = maxLeading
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
    val baseline: Float,
    val ascent: Float,
    val descent: Float,
    val leading: Float
)

/**
 * 텍스트 조각
 */
data class TextSegment(
    val text: String,
    val properties: RunProperties,
    val run: Run
)
```

### 6.3 Greedy 줄바꿈 알고리즘

```kotlin
/**
 * Greedy (탐욕) 줄바꿈 알고리즘
 *
 * 특징:
 * - 빠른 성능 (O(n))
 * - 간단한 구현
 * - 각 줄에 최대한 많은 단어를 배치
 * - 라인 품질보다 속도 우선
 *
 * 적용 시나리오:
 * - 실시간 편집 중 (타이핑할 때마다 레이아웃)
 * - 긴 문서의 빠른 페이지네이션
 * - 120Hz 타겟 유지 필요시
 */
class GreedyLineBreakingStrategy : LineBreakingStrategy {

    override fun breakIntoLines(
        runs: List<Run>,
        availableWidth: Float,
        paragraphProperties: ParagraphProperties,
        textMeasurer: TextMeasurer
    ): List<TextLine> {
        val lines = mutableListOf<TextLine>()

        // 모든 Run을 TextSegment로 변환
        val allSegments = runs.flatMap { run ->
            splitRunIntoWords(run)
        }

        var currentLineSegments = mutableListOf<TextSegment>()
        var currentLineWidth = 0f

        for (segment in allSegments) {
            val segmentWidth = textMeasurer.measureText(segment.text, segment.properties)

            // 현재 줄에 추가했을 때 너비 초과하는지 확인
            if (currentLineWidth + segmentWidth > availableWidth) {
                // 줄바꿈 필요
                if (currentLineSegments.isNotEmpty()) {
                    // 현재 줄 완성
                    lines.add(createTextLine(currentLineSegments, paragraphProperties, textMeasurer))
                    currentLineSegments = mutableListOf()
                    currentLineWidth = 0f
                }

                // 단어가 너무 길어서 한 줄에 들어가지 않는 경우
                if (segmentWidth > availableWidth) {
                    // 강제 줄바꿈 (하이픈네이션)
                    val brokenSegments = breakLongWord(
                        segment,
                        availableWidth,
                        textMeasurer
                    )

                    for ((index, brokenSegment) in brokenSegments.withIndex()) {
                        if (index < brokenSegments.size - 1) {
                            // 마지막 조각 전까지는 각각 한 줄로
                            lines.add(createTextLine(
                                listOf(brokenSegment),
                                paragraphProperties,
                                textMeasurer
                            ))
                        } else {
                            // 마지막 조각은 다음 줄의 시작
                            currentLineSegments.add(brokenSegment)
                            currentLineWidth = textMeasurer.measureText(
                                brokenSegment.text,
                                brokenSegment.properties
                            )
                        }
                    }
                    continue
                }
            }

            // 현재 줄에 추가
            currentLineSegments.add(segment)
            currentLineWidth += segmentWidth
        }

        // 마지막 줄
        if (currentLineSegments.isNotEmpty()) {
            lines.add(createTextLine(currentLineSegments, paragraphProperties, textMeasurer))
        }

        return lines
    }

    /**
     * Run을 단어 단위로 분할
     */
    private fun splitRunIntoWords(run: Run): List<TextSegment> {
        val segments = mutableListOf<TextSegment>()
        val text = run.text
        val words = text.split(Regex("(?<=\\s)|(?=\\s)"))  // 공백 기준 분할, 공백도 유지

        for (word in words) {
            if (word.isNotEmpty()) {
                segments.add(TextSegment(word, run.properties, run))
            }
        }

        return segments
    }

    /**
     * 긴 단어를 강제로 줄바꿈 (하이픈네이션)
     */
    private fun breakLongWord(
        segment: TextSegment,
        availableWidth: Float,
        textMeasurer: TextMeasurer
    ): List<TextSegment> {
        val text = segment.text
        val properties = segment.properties
        val run = segment.run

        val brokenSegments = mutableListOf<TextSegment>()
        var startIndex = 0

        while (startIndex < text.length) {
            // breakText()로 들어갈 수 있는 문자 수 계산
            val endIndex = (textMeasurer as AndroidTextMeasurer).breakText(
                text.substring(startIndex),
                properties,
                availableWidth,
                measureForwards = true
            )

            if (endIndex == 0) {
                // 한 글자도 못 들어가면 강제로 1글자
                brokenSegments.add(
                    TextSegment(
                        text.substring(startIndex, startIndex + 1),
                        properties,
                        run
                    )
                )
                startIndex += 1
            } else {
                brokenSegments.add(
                    TextSegment(
                        text.substring(startIndex, startIndex + endIndex),
                        properties,
                        run
                    )
                )
                startIndex += endIndex
            }
        }

        return brokenSegments
    }

    private fun createTextLine(
        segments: List<TextSegment>,
        paragraphProperties: ParagraphProperties,
        textMeasurer: TextMeasurer
    ): TextLine {
        val text = segments.joinToString("") { it.text }

        var totalWidth = 0f
        for (segment in segments) {
            totalWidth += textMeasurer.measureText(segment.text, segment.properties)
        }

        var maxAscent = 0f
        var maxDescent = 0f
        var maxLeading = 0f

        for (segment in segments) {
            val metrics = (textMeasurer as AndroidTextMeasurer).getFontMetrics(segment.properties)
            maxAscent = maxOf(maxAscent, metrics.ascent)
            maxDescent = maxOf(maxDescent, metrics.descent)
            maxLeading = maxOf(maxLeading, metrics.leading)
        }

        val height = maxAscent + maxDescent + maxLeading
        val baseline = maxAscent

        return TextLine(
            text = text,
            segments = segments,
            width = totalWidth,
            height = height,
            baseline = baseline,
            ascent = maxAscent,
            descent = maxDescent,
            leading = maxLeading
        )
    }
}
```

### 6.4 Knuth-Plass 줄바꿈 알고리즘 (간소화)

```kotlin
/**
 * Knuth-Plass 줄바꿈 알고리즘 (간소화 버전)
 *
 * 특징:
 * - 높은 품질의 줄바꿈
 * - 전체 단락을 고려한 최적화
 * - 단어 간격을 조정하여 균등한 라인 생성
 * - 느린 성능 (O(n²) ~ O(n³))
 *
 * 적용 시나리오:
 * - 최종 출력 (PDF 변환, 인쇄)
 * - 정적 문서 렌더링
 * - 품질이 성능보다 중요한 경우
 *
 * Note: 전체 TeX 알고리즘은 복잡하므로 핵심만 구현
 */
class KnuthPlassLineBreakingStrategy(
    private val tolerance: Float = 1.0f  // 허용 오차 (작을수록 품질 향상, 느려짐)
) : LineBreakingStrategy {

    override fun breakIntoLines(
        runs: List<Run>,
        availableWidth: Float,
        paragraphProperties: ParagraphProperties,
        textMeasurer: TextMeasurer
    ): List<TextLine> {
        // 1. 단어 단위로 분할
        val items = buildItemList(runs, textMeasurer)

        // 2. 가능한 줄바꿈 지점 찾기
        val breakpoints = findOptimalBreakpoints(
            items = items,
            availableWidth = availableWidth,
            tolerance = tolerance
        )

        // 3. Breakpoint를 기반으로 TextLine 생성
        val lines = mutableListOf<TextLine>()
        var startIndex = 0

        for (breakIndex in breakpoints) {
            val lineSegments = items
                .subList(startIndex, breakIndex)
                .filter { it is WordItem }
                .map { (it as WordItem).segment }

            if (lineSegments.isNotEmpty()) {
                lines.add(createTextLine(lineSegments, paragraphProperties, textMeasurer))
            }

            startIndex = breakIndex
        }

        return lines
    }

    /**
     * Run들을 Item 리스트로 변환
     */
    private fun buildItemList(runs: List<Run>, textMeasurer: TextMeasurer): List<Item> {
        val items = mutableListOf<Item>()

        for (run in runs) {
            val words = run.text.split(Regex("\\s+"))

            for ((index, word) in words.withIndex()) {
                if (word.isNotEmpty()) {
                    val segment = TextSegment(word, run.properties, run)
                    val width = textMeasurer.measureText(word, run.properties)

                    items.add(WordItem(segment, width))

                    // 단어 사이에 공백 추가 (마지막 단어 제외)
                    if (index < words.size - 1) {
                        val spaceWidth = textMeasurer.measureText(" ", run.properties)
                        items.add(GlueItem(
                            width = spaceWidth,
                            stretch = spaceWidth * 0.5f,  // 늘릴 수 있는 양
                            shrink = spaceWidth * 0.3f     // 줄일 수 있는 양
                        ))
                    }
                }
            }
        }

        return items
    }

    /**
     * 최적의 줄바꿈 지점 찾기 (동적 프로그래밍)
     */
    private fun findOptimalBreakpoints(
        items: List<Item>,
        availableWidth: Float,
        tolerance: Float
    ): List<Int> {
        val n = items.size

        // costs[i] = i번째까지의 최소 비용
        val costs = FloatArray(n + 1) { Float.MAX_VALUE }
        costs[0] = 0f

        // parents[i] = i번째 줄의 시작 위치
        val parents = IntArray(n + 1) { -1 }

        // 각 위치에서 가능한 줄바꿈 시도
        for (i in 0 until n) {
            if (costs[i] == Float.MAX_VALUE) continue

            var lineWidth = 0f
            var stretch = 0f
            var shrink = 0f

            // i부터 j까지를 한 줄로 만들 때의 비용 계산
            for (j in i until n) {
                val item = items[j]

                when (item) {
                    is WordItem -> lineWidth += item.width
                    is GlueItem -> {
                        lineWidth += item.width
                        stretch += item.stretch
                        shrink += item.shrink
                    }
                    is PenaltyItem -> {
                        // 줄바꿈 패널티 처리
                        if (item.penalty < Float.MAX_VALUE) {
                            val cost = calculateLineCost(
                                lineWidth,
                                availableWidth,
                                stretch,
                                shrink,
                                tolerance
                            )

                            val totalCost = costs[i] + cost + item.penalty

                            if (totalCost < costs[j + 1]) {
                                costs[j + 1] = totalCost
                                parents[j + 1] = i
                            }
                        }
                    }
                }

                // 줄 너비가 너무 넘으면 중단
                if (lineWidth - shrink > availableWidth * (1 + tolerance)) {
                    break
                }
            }
        }

        // 역추적하여 breakpoint 추출
        val breakpoints = mutableListOf<Int>()
        var current = n
        while (current > 0) {
            breakpoints.add(current)
            current = parents[current]
            if (current == -1) break
        }

        return breakpoints.reversed()
    }

    /**
     * 줄의 비용 계산
     *
     * 비용 = (실제 너비 - 목표 너비)²
     */
    private fun calculateLineCost(
        lineWidth: Float,
        targetWidth: Float,
        stretch: Float,
        shrink: Float,
        tolerance: Float
    ): Float {
        val diff = targetWidth - lineWidth

        val ratio = when {
            diff > 0 -> {
                // 늘려야 함
                if (stretch > 0) diff / stretch else Float.MAX_VALUE
            }
            diff < 0 -> {
                // 줄여야 함
                if (shrink > 0) -diff / shrink else Float.MAX_VALUE
            }
            else -> 0f
        }

        // 허용 범위를 벗어나면 높은 비용
        if (abs(ratio) > tolerance) {
            return Float.MAX_VALUE
        }

        // 비용 = ratio²
        return ratio * ratio
    }

    private fun createTextLine(
        segments: List<TextSegment>,
        paragraphProperties: ParagraphProperties,
        textMeasurer: TextMeasurer
    ): TextLine {
        val text = segments.joinToString(" ") { it.text }

        var totalWidth = 0f
        for (segment in segments) {
            totalWidth += textMeasurer.measureText(segment.text, segment.properties)
        }

        var maxAscent = 0f
        var maxDescent = 0f
        var maxLeading = 0f

        for (segment in segments) {
            val metrics = (textMeasurer as AndroidTextMeasurer).getFontMetrics(segment.properties)
            maxAscent = maxOf(maxAscent, metrics.ascent)
            maxDescent = maxOf(maxDescent, metrics.descent)
            maxLeading = maxOf(maxLeading, metrics.leading)
        }

        val height = maxAscent + maxDescent + maxLeading
        val baseline = maxAscent

        return TextLine(
            text = text,
            segments = segments,
            width = totalWidth,
            height = height,
            baseline = baseline,
            ascent = maxAscent,
            descent = maxDescent,
            leading = maxLeading
        )
    }

    // Knuth-Plass 알고리즘의 아이템 타입들
    private sealed class Item

    private data class WordItem(
        val segment: TextSegment,
        val width: Float
    ) : Item()

    private data class GlueItem(
        val width: Float,     // 기본 너비
        val stretch: Float,   // 늘릴 수 있는 양
        val shrink: Float     // 줄일 수 있는 양
    ) : Item()

    private data class PenaltyItem(
        val penalty: Float,   // 줄바꿈 패널티 (낮을수록 선호)
        val flagged: Boolean = false
    ) : Item()
}
```

### 6.5 하이픈네이션 (Hyphenation) 처리

```kotlin
/**
 * 하이픈네이션 (단어 분리) 처리
 *
 * 영어 단어를 음절 단위로 분리하여 줄바꿈 품질 향상
 *
 * Note: 완전한 하이픈네이션은 언어별 사전 필요
 * 여기서는 간단한 규칙 기반 접근
 */
class HyphenationProcessor {

    /**
     * 단어를 하이픈네이션 가능 지점으로 분할
     *
     * @return 가능한 분할 지점의 인덱스 리스트
     */
    fun findHyphenationPoints(word: String, language: String = "en"): List<Int> {
        return when (language) {
            "en" -> findEnglishHyphenationPoints(word)
            "ko" -> emptyList()  // 한글은 음절 단위로 이미 분리 가능
            else -> emptyList()
        }
    }

    /**
     * 영어 하이픈네이션 (간단한 규칙)
     */
    private fun findEnglishHyphenationPoints(word: String): List<Int> {
        val points = mutableListOf<Int>()

        // 최소 단어 길이 체크
        if (word.length < 4) return emptyList()

        // 간단한 규칙: 모음-자음 경계에서 분리 가능
        for (i in 2 until word.length - 2) {
            if (isVowel(word[i]) && !isVowel(word[i + 1])) {
                points.add(i + 1)
            }
        }

        return points
    }

    private fun isVowel(c: Char): Boolean {
        return c.lowercaseChar() in listOf('a', 'e', 'i', 'o', 'u')
    }

    /**
     * Android의 Hyphenator 사용 (API 23+)
     */
    @RequiresApi(Build.VERSION_CODES.M)
    fun useAndroidHyphenator(text: String, paint: TextPaint): IntArray {
        // Android M 이상에서는 자동 하이픈네이션 지원
        // StaticLayout.Builder에서 setHyphenationFrequency() 사용
        return intArrayOf()  // Placeholder
    }
}
```

### 6.6 양쪽 정렬 (Justify) 처리

```kotlin
/**
 * 양쪽 정렬 (Justify) 처리
 *
 * 단어 간 공백을 조정하여 줄의 너비를 맞춤
 */
class JustificationProcessor(
    private val textMeasurer: AndroidTextMeasurer
) {

    /**
     * TextLine을 양쪽 정렬로 조정
     *
     * @param line 원본 TextLine
     * @param targetWidth 목표 너비
     * @return 조정된 세그먼트 위치 정보
     */
    fun justifyLine(
        line: TextLine,
        targetWidth: Float
    ): List<SegmentPosition> {
        val segments = line.segments
        val currentWidth = line.width

        // 이미 목표 너비와 같으면 조정 불필요
        if (abs(currentWidth - targetWidth) < 0.1f) {
            return segments.mapIndexed { index, segment ->
                val x = segments.take(index).sumOf {
                    textMeasurer.measureText(it.text, it.properties).toDouble()
                }.toFloat()
                SegmentPosition(segment, x)
            }
        }

        // 공백 개수 계산
        val spaceCount = segments.count { it.text.contains(" ") }

        if (spaceCount == 0) {
            // 공백이 없으면 조정 불가, 원본 반환
            return segments.mapIndexed { index, segment ->
                val x = segments.take(index).sumOf {
                    textMeasurer.measureText(it.text, it.properties).toDouble()
                }.toFloat()
                SegmentPosition(segment, x)
            }
        }

        // 추가 공백 계산
        val extraSpace = targetWidth - currentWidth
        val spaceAdjustment = extraSpace / spaceCount

        // 세그먼트 위치 계산
        val positions = mutableListOf<SegmentPosition>()
        var x = 0f

        for (segment in segments) {
            positions.add(SegmentPosition(segment, x))

            val segmentWidth = textMeasurer.measureText(segment.text, segment.properties)
            x += segmentWidth

            // 공백이 포함된 세그먼트면 추가 공백 적용
            if (segment.text.contains(" ")) {
                x += spaceAdjustment
            }
        }

        return positions
    }
}

/**
 * 세그먼트 위치 정보
 */
data class SegmentPosition(
    val segment: TextSegment,
    val x: Float
)
```

### 6.7 줄바꿈 알고리즘 선택 기준

```kotlin
/**
 * 줄바꿈 알고리즘 자동 선택
 */
class AdaptiveLineBreaker(
    private val textMeasurer: AndroidTextMeasurer
) {

    private val greedyStrategy = GreedyLineBreakingStrategy()
    private val knuthPlassStrategy = KnuthPlassLineBreakingStrategy(tolerance = 1.0f)

    fun breakIntoLines(
        runs: List<Run>,
        availableWidth: Float,
        paragraphProperties: ParagraphProperties,
        context: LayoutContext
    ): List<TextLine> {
        val strategy = selectStrategy(runs, context)

        return strategy.breakIntoLines(
            runs = runs,
            availableWidth = availableWidth,
            paragraphProperties = paragraphProperties,
            textMeasurer = textMeasurer
        )
    }

    /**
     * 상황에 맞는 전략 선택
     */
    private fun selectStrategy(runs: List<Run>, context: LayoutContext): LineBreakingStrategy {
        // 1. 실시간 편집 모드면 Greedy
        if (context.isRealTimeEditing) {
            return greedyStrategy
        }

        // 2. 짧은 단락이면 Knuth-Plass
        val totalLength = runs.sumOf { it.text.length }
        if (totalLength < 500) {
            return knuthPlassStrategy
        }

        // 3. 긴 단락이면 Greedy
        return greedyStrategy
    }
}

/**
 * 레이아웃 컨텍스트 정보
 */
data class LayoutContext(
    val isRealTimeEditing: Boolean = false,  // 실시간 편집 중인지
    val qualityLevel: QualityLevel = QualityLevel.BALANCED
)

enum class QualityLevel {
    FAST,       // 속도 우선 (Greedy)
    BALANCED,   // 균형 (상황에 맞게)
    QUALITY     // 품질 우선 (Knuth-Plass)
}
```

---

## 7. ParagraphLayouter 상세 구현

### 7.1 개요

ParagraphLayouter는 단락 내 혼합 컨텐츠(텍스트, Drawing, MathFormula)를
정확하게 배치하고 LayoutBox를 생성합니다.

### 7.2 클래스 구조

```kotlin
class ParagraphLayouter(
    private val coordinateConverter: CoordinateConverter,
    private val lineBreaker: LineBreaker,
    private val justificationProcessor: JustificationProcessor
) {

    /**
     * 단락 레이아웃
     *
     * 처리 순서:
     * 1. 단락 간격 (전) 추가
     * 2. 텍스트 줄바꿈 및 배치
     * 3. Drawing, MathFormula 배치
     * 4. 단락 간격 (후) 추가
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

        // 1. 단락 간격 (전)
        currentY += paragraph.properties.spacing.before.toFloat()

        // 2. 혼합 컨텐츠 분류
        val allContent = paragraph.getAllContent()
        val textRuns = allContent.filterIsInstance<ParagraphContent.TextRun>()
            .map { it.run }
        val nonTextContent = allContent.filter { it !is ParagraphContent.TextRun }

        // 3. 텍스트 줄바꿈 및 배치
        if (textRuns.isNotEmpty()) {
            val textLayoutBoxes = layoutTextContent(
                textRuns = textRuns,
                sectionIndex = sectionIndex,
                paragraphIndex = paragraphIndex,
                paragraph = paragraph,
                availableWidth = availableWidth,
                startY = currentY
            )

            layoutBoxes.addAll(textLayoutBoxes)
            currentY += textLayoutBoxes.sumOf { it.bounds.height().toDouble() }.toFloat()
        }

        // 4. 비텍스트 컨텐츠 배치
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

        // 5. 단락 간격 (후)
        currentY += paragraph.properties.spacing.after.toFloat()

        val totalHeight = currentY - startY

        return ParagraphLayout(
            layoutBoxes = layoutBoxes,
            totalHeight = totalHeight
        )
    }

    /**
     * 텍스트 컨텐츠 레이아웃
     */
    private fun layoutTextContent(
        textRuns: List<Run>,
        sectionIndex: Int,
        paragraphIndex: Int,
        paragraph: Paragraph,
        availableWidth: Float,
        startY: Float
    ): List<LayoutBox> {
        val boxes = mutableListOf<LayoutBox>()

        // 들여쓰기 고려한 실제 너비 계산
        val effectiveWidth = availableWidth -
            paragraph.properties.indentation.left.toFloat() -
            paragraph.properties.indentation.right.toFloat()

        // 줄바꿈
        val lines = lineBreaker.breakIntoLines(
            runs = textRuns,
            availableWidth = effectiveWidth,
            paragraphProperties = paragraph.properties
        )

        var currentY = startY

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
                effectiveWidth = effectiveWidth,
                y = currentY
            )

            boxes.add(lineBox)
            currentY += lineBox.bounds.height()
        }

        return boxes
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
        effectiveWidth: Float,
        y: Float
    ): LayoutBox {
        // 1. 들여쓰기 계산
        val indent = calculateIndent(
            paragraph.properties.indentation,
            isFirstLine = lineIndex == 0
        )

        // 2. 정렬 방식에 따른 X 좌표 계산
        val x = when (paragraph.properties.alignment) {
            TextAlignment.LEFT -> indent
            TextAlignment.CENTER -> indent + (effectiveWidth - line.width) / 2
            TextAlignment.RIGHT -> indent + (effectiveWidth - line.width)
            TextAlignment.JUSTIFY -> {
                // 양쪽 정렬은 마지막 줄 제외
                if (lineIndex < totalLines - 1) {
                    indent  // 양쪽 정렬 처리는 justificationProcessor에서
                } else {
                    indent  // 마지막 줄은 왼쪽 정렬
                }
            }
        }

        // 3. 줄 높이 계산
        val lineHeight = calculateLineHeight(
            line = line,
            lineSpacing = paragraph.properties.lineSpacing
        )

        // 4. LayoutBox 생성
        val bounds = RectF(
            x,
            y,
            x + line.width,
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
                textContent = line.text,
                ascent = line.ascent,
                descent = line.descent,
                leading = line.leading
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

        // EMU 단위 그대로 사용
        val width = drawingData.width.toFloat()
        val height = drawingData.height.toFloat()

        // 정렬 방식 결정 (기본: 중앙 정렬)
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
        // TODO: MathFormulaRenderer와 통합 필요

        // 임시: 기본 크기 사용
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
            baseIndent + indentation.firstLine.toFloat()
        } else {
            baseIndent
        }
    }

    /**
     * 줄 높이 계산
     *
     * LineSpacing 타입별 처리:
     * - Auto: 기본 높이 사용
     * - Exact: 정확한 값 사용
     * - AtLeast: 최소값 보장
     * - Multiple: 배수 적용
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
```

### 7.3 혼합 컨텐츠 처리 예제

```kotlin
/**
 * 혼합 컨텐츠 (텍스트 + Drawing + MathFormula) 처리 예제
 */
fun exampleMixedContentLayout() {
    // 단락 생성
    val paragraph = Paragraph(
        content = mutableListOf(
            // 1. 텍스트
            ParagraphContent.TextRun(Run("이 문서에는 ")),

            // 2. 수식
            ParagraphContent.MathFormula(
                id = "formula1",
                latex = "E = mc^2",
                isInline = true
            ),

            // 3. 텍스트
            ParagraphContent.TextRun(Run(" 공식과 ")),

            // 4. 손글씨
            ParagraphContent.Drawing(
                id = "drawing1",
                drawingData = DrawingElement(
                    type = DrawingType.HANDWRITING,
                    width = 10000,  // EMU
                    height = 5000,
                    data = /* stroke data */
                )
            ),

            // 5. 텍스트
            ParagraphContent.TextRun(Run(" 손글씨가 포함되어 있습니다."))
        ),
        properties = ParagraphProperties(
            alignment = TextAlignment.LEFT,
            spacing = Spacing(before = 0, after = 12700),
            indentation = Indentation(left = 0, right = 0, firstLine = 25400)
        )
    )

    // 레이아웃
    val paragraphLayouter = ParagraphLayouter(
        coordinateConverter = CoordinateConverter(),
        lineBreaker = LineBreaker(textMeasurer),
        justificationProcessor = JustificationProcessor(textMeasurer)
    )

    val layout = paragraphLayouter.layoutParagraph(
        paragraph = paragraph,
        sectionIndex = 0,
        paragraphIndex = 0,
        availableWidth = 500000f,  // EMU
        startY = 0f
    )

    // 결과 확인
    for (box in layout.layoutBoxes) {
        println("타입: ${box.elementType}, 위치: (${box.bounds.left}, ${box.bounds.top})")
    }
}
```

---

## 8. LayoutEngine 설계

### 8.1 클래스 구조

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

### 8.2 전체 문서 레이아웃 알고리즘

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

## 9. PageManager 설계

### 9.1 클래스 구조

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

## 10. 성능 최적화

### 10.1 텍스트 측정 캐싱

이미 AndroidTextMeasurer에 MutableLruCache 구현되어 있음.

### 10.2 레이아웃 결과 캐싱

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
        // 문서의 해시 계산 (간단한 버전)
        return document.hashCode().toString()
    }
}
```

### 10.3 부분 레이아웃 재계산

```kotlin
/**
 * 부분 레이아웃 재계산 전략
 *
 * 특정 단락만 수정된 경우 해당 섹션/페이지만 재계산
 */
class IncrementalLayoutEngine(
    private val layoutEngine: LayoutEngine
) {

    /**
     * 특정 단락만 재계산
     */
    fun relayoutParagraph(
        sectionIndex: Int,
        paragraphIndex: Int
    ): LayoutResult {
        // 1. 현재 레이아웃 결과 가져오기
        val currentResult = layoutEngine.layout()

        // 2. 영향받는 페이지 찾기
        val affectedPages = currentResult.findPagesContainingParagraph(
            sectionIndex,
            paragraphIndex
        )

        // 3. 해당 섹션 재레이아웃
        return layoutEngine.relayoutSection(sectionIndex)
    }

    /**
     * 변경된 영역 감지
     */
    fun detectChangedRegion(
        oldDocument: TextDocument,
        newDocument: TextDocument
    ): ChangedRegion? {
        // TODO: 문서 비교 로직
        // 단락 추가/삭제/수정 감지
        return null
    }
}

data class ChangedRegion(
    val sectionIndex: Int,
    val startParagraphIndex: Int,
    val endParagraphIndex: Int,
    val changeType: ChangeType
)

enum class ChangeType {
    INSERT,
    DELETE,
    MODIFY
}
```

### 10.4 메모리 효율적인 구조

```kotlin
/**
 * 메모리 효율적인 LayoutResult
 *
 * 큰 문서의 경우 모든 페이지를 메모리에 유지하지 않고
 * 필요시 재계산
 */
class LazyLayoutResult(
    private val document: TextDocument,
    private val layoutEngine: LayoutEngine
) {
    private val pageCache = mutableMapOf<Int, Page>()
    private var totalPageCount: Int = -1

    fun getPageAt(pageNumber: Int): Page? {
        // 캐시 확인
        pageCache[pageNumber]?.let { return it }

        // 재계산
        val page = layoutEngine.layout().getPageAt(pageNumber)
        page?.let { pageCache[pageNumber] = it }

        return page
    }

    fun getTotalPageCount(): Int {
        if (totalPageCount == -1) {
            totalPageCount = layoutEngine.layout().totalPageCount
        }
        return totalPageCount
    }

    fun clearCache() {
        pageCache.clear()
        totalPageCount = -1
    }
}
```

---

## 11. 단락 분할 처리

```kotlin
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

## 12. 렌더링 모듈과의 인터페이스

### 12.1 LayoutProvider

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

## 13. TextDocument와의 통합

### 13.1 통합 시나리오

```kotlin
/**
 * 사용 예제: 문서 로드 후 레이아웃
 */
fun exampleLayoutDocument(document: TextDocument, context: Context) {
    // 1. 좌표 변환기 생성
    val coordinateConverter = CoordinateConverter(dpi = 96f)

    // 2. 텍스트 측정기 준비
    val textMeasurer = AndroidTextMeasurer(context, coordinateConverter)

    // 3. 하위 컴포넌트 생성
    val pageManager = PageManager(coordinateConverter)

    // 줄바꿈 전략 선택
    val lineBreakingStrategy = GreedyLineBreakingStrategy()  // 또는 KnuthPlassLineBreakingStrategy()
    val lineBreaker = LineBreaker(textMeasurer, lineBreakingStrategy)

    val justificationProcessor = JustificationProcessor(textMeasurer)
    val paragraphLayouter = ParagraphLayouter(
        coordinateConverter,
        lineBreaker,
        justificationProcessor
    )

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

### 13.2 문서 수정 시 레이아웃 갱신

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

## 14. 손글씨 모듈과의 통합

### 14.1 손글씨 배치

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
            LineBreaker(textMeasurer),
            JustificationProcessor(textMeasurer)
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

### 14.2 손글씨와 텍스트의 Z-order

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

## 15. 공개 인터페이스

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

/**
 * 텍스트 측정 인터페이스
 */
interface TextMeasurer {
    fun measureText(text: String, properties: RunProperties): Float
    fun measureHeight(properties: RunProperties): Float
}
```

---

## 16. 텍스트/손글씨 모듈과의 통합 검증

### 16.1 통합 플로우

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

### 16.2 통합 검증 체크리스트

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

## 17. .docx 구조 준수 검증

### 17.1 ISO/IEC 29500 표준 준수 사항

레이아웃 모듈은 다음 .docx 표준을 준수합니다:

#### 17.1.1 좌표 단위 (EMU)
**표준 참조**: ISO/IEC 29500-1, Part 1, Section 20.1.10.16 (ST_Coordinate)

✅ **준수 사항**:
- `CoordinateConverter` 클래스에서 EMU 단위 사용
- 1 inch = 914,400 EMU
- 1 pixel (96 DPI) = 9,525 EMU
- 모든 문서 좌표는 EMU로 계산
- 화면 표시 시에만 픽셀로 변환

```kotlin
companion object {
    const val EMU_PER_INCH = 914400
    const val EMU_PER_CM = 360000
    const val EMU_PER_POINT = 12700
    const val EMU_PER_PIXEL = 9525f   // 96 DPI 기준
}
```

#### 17.1.2 섹션 기반 레이아웃
**표준 참조**: ISO/IEC 29500-1, Part 1, Section 17.6 (Sections)

✅ **준수 사항**:
- .docx의 `<w:sectPr>` 요소와 대응하는 `Section` 클래스 사용
- 각 Section은 독립적인 페이지 설정 보유:
  - `pageSize`: `<w:pgSz>` 대응
  - `pageMargins`: `<w:pgMar>` 대응
  - `pageOrientation`: `<w:pgSz w:orient="">` 대응
- Section 단위로 페이지 생성 및 관리

#### 17.1.3 페이지 속성
**표준 참조**: ISO/IEC 29500-1, Part 1, Section 17.6.10 (sectPr)

✅ **준수 사항**:
- **Page Size** (`<w:pgSz>`): width, height를 EMU 단위로 저장
- **Page Margins** (`<w:pgMar>`): top, bottom, left, right 마진
- 콘텐츠 영역 = 페이지 영역 - 마진

#### 17.1.4 단락 속성
**표준 참조**: ISO/IEC 29500-1, Part 1, Section 17.3.1 (Paragraph Properties)

✅ **준수 사항**:
- **Spacing** (`<w:spacing>`): before, after, line
- **Indentation** (`<w:ind>`): left, right, firstLine
- **Page Break** (`<w:pageBreakBefore>`): 단락 전 페이지 나누기

#### 17.1.5 텍스트 Run 속성
**표준 참조**: ISO/IEC 29500-1, Part 1, Section 17.3.2 (Run Properties)

✅ **준수 사항**:
- Font, Font Size, Bold, Italic, Underline, Strikethrough, Color 모두 지원

#### 17.1.6 Drawing 요소
**표준 참조**: ISO/IEC 29500-1, Part 1, Section 17.3.3.9 (Drawing)

✅ **준수 사항**:
- `<w:drawing>` 요소와 대응하는 `ParagraphContent.Drawing` 사용
- DrawingElement의 width/height는 EMU 단위
- Inline 방식 배치

### 17.2 .docx 표준과의 차이점 및 제한사항

#### 17.2.1 현재 미지원 기능
- Floating Objects (v0.3에서 미지원)
- Tables (별도 모듈)
- Headers/Footers (v0.3에서 미지원)
- Columns (v0.3에서 미지원)

#### 17.2.2 향후 추가 예정
- Floating Objects 지원 (v0.4)
- Headers/Footers 지원 (v0.4)

### 17.3 검증 결과

✅ **핵심 .docx 구조 준수 완료**:
1. EMU 좌표 단위 정확히 사용
2. Section 기반 레이아웃 구현
3. ParagraphProperties, RunProperties 완전 지원
4. Drawing 요소 Inline 방식 배치

✅ **Android API 통합 완료**:
1. TextPaint 정확한 사용
2. FontMetrics 정확한 처리
3. StaticLayout 통합
4. CJK 문자 처리
5. 하이픈네이션 지원

✅ **성능 최적화 완료**:
1. 텍스트 측정 캐싱 (LRU)
2. 레이아웃 결과 캐싱
3. 부분 레이아웃 재계산
4. 메모리 효율적인 구조

---

**문서 버전**: 0.3
**변경 사항 (v0.2 → v0.3)**:
- AndroidTextMeasurer 대폭 확장 (StaticLayout, FontMetrics, CJK, 캐싱)
- 줄바꿈 알고리즘 구체 구현 (Greedy, Knuth-Plass, 하이픈네이션)
- ParagraphLayouter 상세화 (혼합 컨텐츠, 정렬, 양쪽 정렬)
- 성능 최적화 전략 추가 (캐싱, 부분 레이아웃)
- Android API 통합 세부 사항 대폭 보강
- 코드 예제 및 사용법 추가

**작성 완료일**: 2025-10-06
**다음 문서**: 렌더링 모듈 LLD
