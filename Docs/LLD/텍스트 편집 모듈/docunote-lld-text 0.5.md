# Docunote - Low-Level Design (LLD)
## 텍스트 편집 모듈 (.docx 호환)

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Text Editor Module (DOCX Compatible)
**문서 버전**: 0.5
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1
**기반 표준**: ISO/IEC 29500 (Office Open XML)

**변경 이력 (v0.4 → v0.5)**:
- DrawingElement에 metadata 필드 추가 (확장성 향상)
- DocumentChangeListener 인터페이스 추가 (레이아웃 무효화 지원)
- TextEditorEngine에 리스너 관리 기능 추가

---

## 2. 모듈 개요

### 2.1 책임 (HLD 3.2.2 준수)
- 텍스트 입력 및 편집
- 서식 적용 (폰트, 스타일, 정렬 등)
- 단락 및 줄 간격 관리
- .docx 호환 문서 구조 관리 (메모리 내)

### 2.2 책임 범위 제외
- ❌ 파일 저장/로드 (문서 관리 모듈 담당)
- ❌ 직렬화/역직렬화 (문서 관리 모듈 담당)
- ❌ 파일 시스템 I/O (문서 관리 모듈 담당)

### 2.3 주요 컴포넌트
- **TextEditorEngine**: 텍스트 편집 핵심 로직
- **TextDocument**: 전체 문서 구조 (.docx 기반)
- **PositionCalculator**: 위치 계산 유틸리티
- **TextFormatter**: 서식 적용 헬퍼

### 2.4 설계 원칙
- **.docx 구조 완전 준수**: ISO/IEC 29500 표준 따름
- **순수 편집 로직**: 파일 I/O와 완전 분리
- **혼합 컨텐츠 지원**: 텍스트, 이미지, 수식 등
- **섹션 기반 레이아웃**: 페이지 설정은 섹션 단위

---

## 3. 데이터 모델 (.docx 구조 기반)

### 3.1 전체 구조 다이어그램

```
TextDocument (w:document)
└── Body (w:body)
    └── Section (w:sectPr)
        └── Paragraph (w:p)
            ├── ParagraphProperties (w:pPr)
            └── Content (혼합)
                ├── TextRun (w:r)
                │   ├── RunProperties (w:rPr)
                │   └── Text (w:t)
                ├── Drawing (w:drawing)
                ├── MathFormula (m:oMath)
                └── Hyperlink (w:hyperlink)
```

### 3.2 핵심 엔티티 클래스

```kotlin
// ========================================
// 문서 최상위 구조
// ========================================

/**
 * .docx의 w:document에 해당
 * 텍스트 편집 모듈의 최상위 엔티티
 */
class TextDocument(
    val body: Body,
    val metadata: DocumentMetadata = DocumentMetadata(),
    val styles: DocumentStyles = DocumentStyles(),
    val numbering: NumberingDefinitions = NumberingDefinitions()
) {
    fun getTotalLength(): Int = body.getTotalLength()
    
    fun copy(): TextDocument {
        return TextDocument(
            body = body.copy(),
            metadata = metadata.copy(),
            styles = styles.copy(),
            numbering = numbering.copy()
        )
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TextDocument) return false
        return body == other.body && metadata == other.metadata
    }
    
    override fun hashCode(): Int {
        return 31 * body.hashCode() + metadata.hashCode()
    }
}

/**
 * .docx의 w:body에 해당
 */
class Body(
    private val sections: MutableList<Section> = mutableListOf()
) {
    init {
        if (sections.isEmpty()) {
            sections.add(Section())
        }
    }
    
    fun getSectionCount(): Int = sections.size
    fun getSection(index: Int): Section = sections[index]
    fun getAllSections(): List<Section> = sections.toList()
    
    fun addSection(section: Section) {
        sections.add(section)
    }
    
    fun insertSection(index: Int, section: Section) {
        sections.add(index, section)
    }
    
    fun removeSection(index: Int) {
        if (sections.size > 1) {
            sections.removeAt(index)
        }
    }
    
    fun getAllParagraphs(): List<Paragraph> {
        return sections.flatMap { it.getAllParagraphs() }
    }
    
    fun getTotalLength(): Int {
        return sections.sumOf { it.getTotalLength() }
    }
    
    fun copy(): Body {
        return Body(sections.map { it.copy() }.toMutableList())
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Body) return false
        return sections == other.sections
    }
    
    override fun hashCode(): Int = sections.hashCode()
}

/**
 * 섹션 (w:sectPr로 구분)
 */
class Section(
    private val paragraphs: MutableList<Paragraph> = mutableListOf(),
    val properties: SectionProperties = SectionProperties()
) {
    init {
        if (paragraphs.isEmpty()) {
            paragraphs.add(Paragraph())
        }
    }
    
    fun getParagraphCount(): Int = paragraphs.size
    fun getParagraph(index: Int): Paragraph = paragraphs[index]
    fun getAllParagraphs(): List<Paragraph> = paragraphs.toList()
    
    fun addParagraph(paragraph: Paragraph) {
        paragraphs.add(paragraph)
    }
    
    fun insertParagraph(index: Int, paragraph: Paragraph) {
        paragraphs.add(index, paragraph)
    }
    
    fun removeParagraph(index: Int) {
        if (paragraphs.size > 1) {
            paragraphs.removeAt(index)
        }
    }
    
    fun getTotalLength(): Int {
        return paragraphs.sumOf { it.getTotalLength() + 1 }
    }
    
    fun copy(): Section {
        return Section(
            paragraphs = paragraphs.map { it.copy() }.toMutableList(),
            properties = properties.copy()
        )
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Section) return false
        return paragraphs == other.paragraphs && properties == other.properties
    }
    
    override fun hashCode(): Int {
        return 31 * paragraphs.hashCode() + properties.hashCode()
    }
}

/**
 * 단락 (w:p)
 */
class Paragraph(
    private val content: MutableList<ParagraphContent> = mutableListOf(),
    val properties: ParagraphProperties = ParagraphProperties()
) {
    init {
        if (content.isEmpty()) {
            content.add(ParagraphContent.TextRun(Run("")))
        }
    }
    
    fun getContentCount(): Int = content.size
    fun getContent(index: Int): ParagraphContent = content[index]
    fun getAllContent(): List<ParagraphContent> = content.toList()
    
    fun addContent(item: ParagraphContent) {
        content.add(item)
    }
    
    fun insertContent(index: Int, item: ParagraphContent) {
        content.add(index, item)
    }
    
    fun removeContent(index: Int) {
        content.removeAt(index)
        if (content.isEmpty()) {
            content.add(ParagraphContent.TextRun(Run("")))
        }
    }
    
    fun getTextRuns(): List<Run> {
        return content.filterIsInstance<ParagraphContent.TextRun>()
            .map { it.run }
    }
    
    fun getTotalLength(): Int {
        return getTextRuns().sumOf { it.length() }
    }
    
    fun splitAt(position: Int): Pair<Paragraph, Paragraph> {
        var remainingPosition = position
        var splitIndex = 0
        
        for ((index, item) in content.withIndex()) {
            if (item is ParagraphContent.TextRun) {
                val runLength = item.run.length()
                if (remainingPosition <= runLength) {
                    splitIndex = index
                    break
                }
                remainingPosition -= runLength
            }
        }
        
        val splitContent = content[splitIndex]
        if (splitContent is ParagraphContent.TextRun) {
            val (runBefore, runAfter) = splitContent.run.splitAt(remainingPosition)
            
            val content1 = mutableListOf<ParagraphContent>()
            content1.addAll(content.subList(0, splitIndex))
            if (runBefore.text.isNotEmpty()) {
                content1.add(ParagraphContent.TextRun(runBefore))
            }
            
            val content2 = mutableListOf<ParagraphContent>()
            if (runAfter.text.isNotEmpty()) {
                content2.add(ParagraphContent.TextRun(runAfter))
            }
            content2.addAll(content.subList(splitIndex + 1, content.size))
            
            return Pair(
                Paragraph(content1, properties.copy()),
                Paragraph(content2, properties.copy())
            )
        } else {
            return Pair(
                Paragraph(content.subList(0, splitIndex).toMutableList(), properties.copy()),
                Paragraph(content.subList(splitIndex, content.size).toMutableList(), properties.copy())
            )
        }
    }
    
    fun mergeConsecutiveRuns() {
        var i = 0
        while (i < content.size - 1) {
            val current = content[i]
            val next = content[i + 1]
            
            if (current is ParagraphContent.TextRun && 
                next is ParagraphContent.TextRun) {
                val merged = current.run.merge(next.run)
                if (merged != null) {
                    content[i] = ParagraphContent.TextRun(merged)
                    content.removeAt(i + 1)
                } else {
                    i++
                }
            } else {
                i++
            }
        }
    }
    
    fun copy(): Paragraph {
        return Paragraph(
            content = content.map { it.copy() }.toMutableList(),
            properties = properties.copy()
        )
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Paragraph) return false
        return content == other.content && properties == other.properties
    }
    
    override fun hashCode(): Int {
        return 31 * content.hashCode() + properties.hashCode()
    }
}

/**
 * 단락 내 혼합 컨텐츠
 */
sealed class ParagraphContent {
    data class TextRun(val run: Run) : ParagraphContent() {
        override fun copy() = TextRun(run.copy())
    }
    
    data class Drawing(
        val drawingId: String,
        val drawingData: DrawingElement
    ) : ParagraphContent() {
        override fun copy() = Drawing(drawingId, drawingData.copy())
    }
    
    data class MathFormula(
        val formulaId: String,
        val omml: String
    ) : ParagraphContent() {
        override fun copy() = MathFormula(formulaId, omml)
    }
    
    data class Hyperlink(
        val url: String,
        val displayText: String,
        val runProperties: RunProperties = RunProperties()
    ) : ParagraphContent() {
        override fun copy() = Hyperlink(url, displayText, runProperties.copy())
    }
    
    abstract fun copy(): ParagraphContent
}

/**
 * 텍스트 Run (w:r)
 */
class Run(
    val text: String,
    val properties: RunProperties = RunProperties()
) {
    fun length(): Int = text.length
    
    fun splitAt(position: Int): Pair<Run, Run> {
        require(position in 0..text.length) { "Invalid split position" }
        return Pair(
            Run(text.substring(0, position), properties),
            Run(text.substring(position), properties)
        )
    }
    
    fun merge(other: Run): Run? {
        return if (properties == other.properties) {
            Run(text + other.text, properties)
        } else {
            null
        }
    }
    
    fun copy(): Run = Run(text, properties.copy())
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Run) return false
        return text == other.text && properties == other.properties
    }
    
    override fun hashCode(): Int {
        return 31 * text.hashCode() + properties.hashCode()
    }
}
```

### 3.3 속성 값 객체 (data class)

```kotlin
// ========================================
// 값 객체 (data class)
// ========================================

/**
 * Run 속성 (w:rPr)
 */
data class RunProperties(
    val fontFamily: String? = null,
    val fontSize: Int? = 12,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: UnderlineType? = null,
    val strikethrough: Boolean = false,
    val color: Color? = null,
    val highlight: Color? = null,
    val verticalAlign: VerticalAlign? = null
)

enum class UnderlineType {
    SINGLE, DOUBLE, THICK, DOTTED, DASHED, WAVE
}

enum class VerticalAlign {
    SUPERSCRIPT, SUBSCRIPT, BASELINE
}

/**
 * 단락 속성 (w:pPr)
 */
data class ParagraphProperties(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val lineSpacing: LineSpacing = LineSpacing.Auto,
    val indentation: Indentation = Indentation(),
    val spacing: Spacing = Spacing(),
    val numbering: NumberingReference? = null,
    val styleId: String? = null,
    val keepNext: Boolean = false,
    val keepLines: Boolean = false,
    val pageBreakBefore: Boolean = false
)

enum class TextAlignment {
    LEFT, CENTER, RIGHT, JUSTIFY, DISTRIBUTE
}

sealed class LineSpacing {
    object Auto : LineSpacing()
    data class Exact(val value: Int) : LineSpacing()
    data class AtLeast(val value: Int) : LineSpacing()
    data class Multiple(val value: Float) : LineSpacing()
}

data class Indentation(
    val left: Int = 0,
    val right: Int = 0,
    val firstLine: Int = 0,
    val hanging: Int = 0
)

data class Spacing(
    val before: Int = 0,
    val after: Int = 0,
    val line: Int = 240
)

data class NumberingReference(
    val numId: Int,
    val ilvl: Int
)

/**
 * 섹션 속성 (w:sectPr)
 */
data class SectionProperties(
    val pageSize: PageSize = PageSize.A4,
    val pageMargins: PageMargins = PageMargins.Normal,
    val pageOrientation: PageOrientation = PageOrientation.PORTRAIT,
    val columns: ColumnDefinition = ColumnDefinition.Single,
    val headerReference: String? = null,
    val footerReference: String? = null
)

data class PageSize(
    val width: Int,
    val height: Int
) {
    companion object {
        val A4 = PageSize(11906, 16838)
        val LETTER = PageSize(12240, 15840)
        val LEGAL = PageSize(12240, 20160)
    }
}

data class PageMargins(
    val top: Int,
    val bottom: Int,
    val left: Int,
    val right: Int,
    val header: Int,
    val footer: Int
) {
    companion object {
        val Normal = PageMargins(1440, 1440, 1440, 1440, 720, 720)
        val Narrow = PageMargins(720, 720, 720, 720, 360, 360)
    }
}

enum class PageOrientation {
    PORTRAIT, LANDSCAPE
}

sealed class ColumnDefinition {
    object Single : ColumnDefinition()
    data class Multiple(val count: Int, val spacing: Int) : ColumnDefinition()
}

/**
 * 문서 메타데이터
 */
data class DocumentMetadata(
    val title: String = "",
    val subject: String = "",
    val author: String = "",
    val keywords: String = "",
    val description: String = "",
    val createdDate: Long = System.currentTimeMillis(),
    val modifiedDate: Long = System.currentTimeMillis()
)

/**
 * 그림/도형 요소
 *
 * @property metadata 확장 가능한 메타데이터
 *   - 손글씨: "penSettings" (PenSettings), "bounds" (RectF)
 *   - 이미지: "originalSize" (Size), "aspectRatio" (Float)
 *   - 기타 모듈별 확장 정보
 */
data class DrawingElement(
    val type: DrawingType,
    val width: Int,
    val height: Int,
    val imageData: ByteArray? = null,
    val vectorData: String? = null,
    val metadata: Map<String, Any> = emptyMap()
) {
    fun copy() = DrawingElement(
        type,
        width,
        height,
        imageData?.copyOf(),
        vectorData,
        metadata.toMap()
    )

    /**
     * 타입 안전 메타데이터 접근 헬퍼
     */
    inline fun <reified T> getMetadata(key: String): T? {
        return metadata[key] as? T
    }
}

enum class DrawingType {
    INLINE_IMAGE, FLOATING_IMAGE, SHAPE, HANDWRITING
}

/**
 * 스타일 정의
 */
data class DocumentStyles(
    val defaultParagraphProperties: ParagraphProperties = ParagraphProperties(),
    val defaultRunProperties: RunProperties = RunProperties(),
    val styles: Map<String, Style> = emptyMap()
)

data class Style(
    val styleId: String,
    val name: String,
    val type: StyleType,
    val basedOn: String? = null,
    val paragraphProperties: ParagraphProperties? = null,
    val runProperties: RunProperties? = null
)

enum class StyleType {
    PARAGRAPH, CHARACTER, TABLE, NUMBERING
}

/**
 * 번호 매기기 정의
 */
data class NumberingDefinitions(
    val abstractNum: Map<Int, AbstractNumbering> = emptyMap(),
    val num: Map<Int, NumberingInstance> = emptyMap()
)

data class AbstractNumbering(
    val abstractNumId: Int,
    val levels: List<NumberingLevel>
)

data class NumberingLevel(
    val ilvl: Int,
    val start: Int,
    val numFmt: NumberFormat,
    val lvlText: String,
    val lvlJc: TextAlignment
)

enum class NumberFormat {
    DECIMAL, UPPER_ROMAN, LOWER_ROMAN, UPPER_LETTER, LOWER_LETTER, BULLET
}

data class NumberingInstance(
    val numId: Int,
    val abstractNumId: Int
)
```

---

## 4. 위치 계산 시스템

### 4.1 PositionCalculator

```kotlin
class PositionCalculator(private val document: TextDocument) {
    
    /**
     * 글로벌 위치 → (섹션, 단락, 로컬위치)
     */
    fun globalToLocal(globalPosition: Int): DocumentLocation {
        var remaining = globalPosition
        
        for ((sIndex, section) in document.body.getAllSections().withIndex()) {
            for ((pIndex, paragraph) in section.getAllParagraphs().withIndex()) {
                val paraLength = paragraph.getTotalLength()
                
                if (remaining <= paraLength) {
                    return DocumentLocation(sIndex, pIndex, remaining)
                }
                
                remaining -= (paraLength + 1)
            }
        }
        
        throw IllegalArgumentException("Position out of bounds: $globalPosition")
    }
    
    /**
     * 로컬 위치 → Run 위치
     */
    fun localToRun(location: DocumentLocation): RunLocation {
        val section = document.body.getSection(location.sectionIndex)
        val paragraph = section.getParagraph(location.paragraphIndex)
        var remaining = location.localPosition
        
        val textRuns = paragraph.getTextRuns()
        for ((runIndex, run) in textRuns.withIndex()) {
            if (remaining <= run.length()) {
                return RunLocation(
                    location.sectionIndex,
                    location.paragraphIndex,
                    runIndex,
                    remaining
                )
            }
            remaining -= run.length()
        }
        
        val lastRunIndex = textRuns.size - 1
        val lastRun = textRuns[lastRunIndex]
        return RunLocation(
            location.sectionIndex,
            location.paragraphIndex,
            lastRunIndex,
            lastRun.length()
        )
    }
    
    /**
     * 글로벌 위치 → Run 위치 (직접 변환)
     */
    fun globalToRun(globalPosition: Int): RunLocation {
        val local = globalToLocal(globalPosition)
        return localToRun(local)
    }
}

data class DocumentLocation(
    val sectionIndex: Int,
    val paragraphIndex: Int,
    val localPosition: Int
)

data class RunLocation(
    val sectionIndex: Int,
    val paragraphIndex: Int,
    val runIndex: Int,
    val positionInRun: Int
)
```

---

## 5. TextEditorEngine (편집 로직)

### 5.1 클래스 구조

```kotlin
/**
 * 문서 변경 리스너 인터페이스
 * 레이아웃 엔진 등이 구현하여 문서 변경 시 자동으로 레이아웃 무효화
 */
interface DocumentChangeListener {
    fun onDocumentChanged()
    fun onCursorMoved(newPosition: Int)
    fun onSelectionChanged(start: Int, end: Int)
}

class TextEditorEngine(
    private val document: TextDocument,
    private val positionCalculator: PositionCalculator,
    private val textFormatter: TextFormatter,
    private val rendererCallback: TextRendererCallback? = null
) {
    private var cursorPosition: Int = 0
    private var selectionRange: IntRange? = null

    private val undoStack = mutableListOf<EditAction>()
    private val redoStack = mutableListOf<EditAction>()

    // 문서 변경 리스너 목록
    private val changeListeners = mutableListOf<DocumentChangeListener>()

    /**
     * 리스너 관리
     */
    fun addChangeListener(listener: DocumentChangeListener) {
        changeListeners.add(listener)
    }

    fun removeChangeListener(listener: DocumentChangeListener) {
        changeListeners.remove(listener)
    }

    private fun notifyDocumentChanged() {
        changeListeners.forEach { it.onDocumentChanged() }
        rendererCallback?.onDocumentChanged()
    }

    private fun notifyCursorMoved() {
        changeListeners.forEach { it.onCursorMoved(cursorPosition) }
        rendererCallback?.onCursorMoved(cursorPosition)
    }

    private fun notifySelectionChanged() {
        selectionRange?.let { range ->
            changeListeners.forEach { it.onSelectionChanged(range.first, range.last) }
            rendererCallback?.onSelectionChanged(range.first, range.last)
        }
    }

    /**
     * 공개 API
     */
    fun insertText(position: Int, text: String)
    fun deleteText(start: Int, end: Int)
    fun applyFormat(start: Int, end: Int, format: RunProperties)
    fun applyParagraphFormat(sectionIndex: Int, paragraphIndex: Int, format: ParagraphProperties)
    fun getDocument(): TextDocument
    fun setCursor(position: Int)
    fun setSelection(start: Int, end: Int)
    fun undo()
    fun redo()
}
```

### 5.2 텍스트 삽입

```kotlin
fun insertText(position: Int, text: String) {
    validatePosition(position)
    
    val runLocation = positionCalculator.globalToRun(position)
    
    if (text.contains('\n')) {
        insertTextWithNewlines(runLocation, text)
    } else {
        insertTextSimple(runLocation, text)
    }
    
    val section = document.body.getSection(runLocation.sectionIndex)
    val paragraph = section.getParagraph(runLocation.paragraphIndex)
    paragraph.mergeConsecutiveRuns()
    
    recordAction(EditAction.Insert(position, text))
    cursorPosition = position + text.length
    notifyDocumentChanged()
}

private fun insertTextSimple(location: RunLocation, text: String) {
    val section = document.body.getSection(location.sectionIndex)
    val paragraph = section.getParagraph(location.paragraphIndex)
    val textRuns = paragraph.getTextRuns()
    val run = textRuns[location.runIndex]
    
    // 현재 Run에서의 실제 content index 찾기
    val contentIndex = findContentIndexForRun(paragraph, location.runIndex)
    
    when (location.positionInRun) {
        0 -> {
            paragraph.insertContent(
                contentIndex,
                ParagraphContent.TextRun(Run(text, run.properties))
            )
        }
        run.length() -> {
            paragraph.insertContent(
                contentIndex + 1,
                ParagraphContent.TextRun(Run(text, run.properties))
            )
        }
        else -> {
            val (before, after) = run.splitAt(location.positionInRun)
            paragraph.removeContent(contentIndex)
            paragraph.insertContent(contentIndex, ParagraphContent.TextRun(before))
            paragraph.insertContent(contentIndex + 1, ParagraphContent.TextRun(Run(text, run.properties)))
            paragraph.insertContent(contentIndex + 2, ParagraphContent.TextRun(after))
        }
    }
}

private fun findContentIndexForRun(paragraph: Paragraph, runIndex: Int): Int {
    var textRunCount = 0
    for ((index, content) in paragraph.getAllContent().withIndex()) {
        if (content is ParagraphContent.TextRun) {
            if (textRunCount == runIndex) {
                return index
            }
            textRunCount++
        }
    }
    throw IllegalStateException("Run index not found")
}

private fun insertTextWithNewlines(location: RunLocation, text: String) {
    val lines = text.split('\n')
    
    insertTextSimple(location, lines[0])
    
    val section = document.body.getSection(location.sectionIndex)
    val paragraph = section.getParagraph(location.paragraphIndex)
    val splitPosition = location.positionInRun + lines[0].length
    val (para1, para2) = paragraph.splitAt(splitPosition)
    
    section.removeParagraph(location.paragraphIndex)
    section.insertParagraph(location.paragraphIndex, para1)
    
    var insertIndex = location.paragraphIndex + 1
    for (i in 1 until lines.size - 1) {
        val newPara = Paragraph(
            content = mutableListOf(ParagraphContent.TextRun(Run(lines[i]))),
            properties = para1.properties.copy()
        )
        section.insertParagraph(insertIndex++, newPara)
    }
    
    if (lines.last().isNotEmpty()) {
        para2.insertContent(0, ParagraphContent.TextRun(Run(lines.last())))
    }
    section.insertParagraph(insertIndex, para2)
}

private fun validatePosition(position: Int) {
    if (position < 0 || position > document.getTotalLength()) {
        throw TextEditorException.InvalidPositionException(position)
    }
}
```

### 5.3 텍스트 삭제

```kotlin
fun deleteText(start: Int, end: Int) {
    require(start < end) { "start must be less than end" }
    validatePosition(start)
    validatePosition(end)
    
    val startLocation = positionCalculator.globalToRun(start)
    val endLocation = positionCalculator.globalToRun(end)
    
    when {
        startLocation.sectionIndex == endLocation.sectionIndex &&
        startLocation.paragraphIndex == endLocation.paragraphIndex &&
        startLocation.runIndex == endLocation.runIndex -> {
            deleteSameRun(startLocation, endLocation)
        }
        
        startLocation.sectionIndex == endLocation.sectionIndex &&
        startLocation.paragraphIndex == endLocation.paragraphIndex -> {
            deleteSameParagraph(startLocation, endLocation)
        }
        
        startLocation.sectionIndex == endLocation.sectionIndex -> {
            deleteSameSection(startLocation, endLocation)
        }
        
        else -> {
            deleteDifferentSections(startLocation, endLocation)
        }
    }
    
    val deletedText = getTextInRange(start, end)
    recordAction(EditAction.Delete(start, end, deletedText))
    cursorPosition = start
    notifyDocumentChanged()
}

private fun deleteSameRun(start: RunLocation, end: RunLocation) {
    val section = document.body.getSection(start.sectionIndex)
    val paragraph = section.getParagraph(start.paragraphIndex)
    val textRuns = paragraph.getTextRuns()
    val run = textRuns[start.runIndex]
    
    val newText = run.text.removeRange(start.positionInRun, end.positionInRun)
    val contentIndex = findContentIndexForRun(paragraph, start.runIndex)
    
    paragraph.removeContent(contentIndex)
    paragraph.insertContent(contentIndex, ParagraphContent.TextRun(Run(newText, run.properties)))
}

private fun deleteSameParagraph(start: RunLocation, end: RunLocation) {
    val section = document.body.getSection(start.sectionIndex)
    val paragraph = section.getParagraph(start.paragraphIndex)
    val textRuns = paragraph.getTextRuns()
    
    val startRun = textRuns[start.runIndex]
    val endRun = textRuns[end.runIndex]
    
    val startText = startRun.text.substring(0, start.positionInRun)
    val endText = endRun.text.substring(end.positionInRun)
    
    val startContentIndex = findContentIndexForRun(paragraph, start.runIndex)
    val endContentIndex = findContentIndexForRun(paragraph, end.runIndex)
    
    for (i in endContentIndex downTo startContentIndex + 1) {
        val content = paragraph.getContent(i)
        if (content is ParagraphContent.TextRun) {
            paragraph.removeContent(i)
        }
    }
    
    paragraph.removeContent(startContentIndex)
    if (startText.isNotEmpty()) {
        paragraph.insertContent(startContentIndex, ParagraphContent.TextRun(Run(startText, startRun.properties)))
    }
    if (endText.isNotEmpty()) {
        paragraph.insertContent(startContentIndex + (if (startText.isNotEmpty()) 1 else 0),
            ParagraphContent.TextRun(Run(endText, endRun.properties)))
    }
    
    paragraph.mergeConsecutiveRuns()
}

private fun deleteSameSection(start: RunLocation, end: RunLocation) {
    val section = document.body.getSection(start.sectionIndex)
    
    // 시작 단락 처리
    val startPara = section.getParagraph(start.paragraphIndex)
    val startRun = startPara.getTextRuns()[start.runIndex]
    val preservedText = startRun.text.substring(0, start.positionInRun)
    
    // 끝 단락 처리
    val endPara = section.getParagraph(end.paragraphIndex)
    val endRun = endPara.getTextRuns()[end.runIndex]
    val remainingText = endRun.text.substring(end.positionInRun)
    
    // 중간 단락들 삭제
    for (i in end.paragraphIndex downTo start.paragraphIndex + 1) {
        section.removeParagraph(i)
    }
    
    // 시작 단락에 남은 텍스트 병합
    startPara.removeContent(findContentIndexForRun(startPara, start.runIndex))
    if (preservedText.isNotEmpty()) {
        startPara.addContent(ParagraphContent.TextRun(Run(preservedText, startRun.properties)))
    }
    if (remainingText.isNotEmpty()) {
        startPara.addContent(ParagraphContent.TextRun(Run(remainingText, endRun.properties)))
    }
    
    section.removeParagraph(start.paragraphIndex + 1)
}

private fun deleteDifferentSections(start: RunLocation, end: RunLocation) {
    // 다른 섹션 간 삭제는 복잡하므로 구현 생략 (실제로는 유사한 로직)
}

private fun getTextInRange(start: Int, end: Int): String {
    // 구현 생략
    return ""
}
```

### 5.4 서식 적용

```kotlin
fun applyFormat(start: Int, end: Int, format: RunProperties) {
    require(start < end) { "start must be less than end" }
    validatePosition(start)
    validatePosition(end)
    
    val startLocation = positionCalculator.globalToRun(start)
    val endLocation = positionCalculator.globalToRun(end)
    
    if (startLocation.sectionIndex == endLocation.sectionIndex &&
        startLocation.paragraphIndex == endLocation.paragraphIndex) {
        applyFormatSameParagraph(startLocation, endLocation, format)
    } else {
        applyFormatMultipleParagraphs(startLocation, endLocation, format)
    }
    
    recordAction(EditAction.Format(start, end, format))
    notifyDocumentChanged()
}

private fun applyFormatSameParagraph(
    start: RunLocation,
    end: RunLocation,
    format: RunProperties
) {
    val section = document.body.getSection(start.sectionIndex)
    val paragraph = section.getParagraph(start.paragraphIndex)
    val textRuns = paragraph.getTextRuns()
    
    val operations = mutableListOf<FormatOperation>()
    
    for (i in start.runIndex..end.runIndex) {
        val run = textRuns[i]
        val contentIndex = findContentIndexForRun(paragraph, i)
        
        val operation = when {
            i == start.runIndex && i == end.runIndex -> {
                if (start.positionInRun == 0 && end.positionInRun == run.length()) {
                    FormatOperation.ReplaceWhole(contentIndex, run.copy().apply { 
                        Run(text, format)
                    })
                } else {
                    val before = if (start.positionInRun > 0) {
                        run.splitAt(start.positionInRun).first
                    } else null
                    
                    val middle = Run(
                        run.text.substring(start.positionInRun, end.positionInRun),
                        format
                    )
                    
                    val after = if (end.positionInRun < run.length()) {
                        run.splitAt(end.positionInRun).second
                    } else null
                    
                    FormatOperation.Split(contentIndex, before, middle, after)
                }
            }
            
            i == start.runIndex -> {
                if (start.positionInRun == 0) {
                    FormatOperation.ReplaceWhole(contentIndex, Run(run.text, format))
                } else {
                    val (before, after) = run.splitAt(start.positionInRun)
                    FormatOperation.Split(contentIndex, before, Run(after.text, format), null)
                }
            }
            
            i == end.runIndex -> {
                if (end.positionInRun == run.length()) {
                    FormatOperation.ReplaceWhole(contentIndex, Run(run.text, format))
                } else {
                    val (before, after) = run.splitAt(end.positionInRun)
                    FormatOperation.Split(contentIndex, null, Run(before.text, format), after)
                }
            }
            
            else -> {
                FormatOperation.ReplaceWhole(contentIndex, Run(run.text, format))
            }
        }
        
        operations.add(operation)
    }
    
    for (operation in operations.reversed()) {
        when (operation) {
            is FormatOperation.ReplaceWhole -> {
                paragraph.removeContent(operation.index)
                paragraph.insertContent(operation.index, ParagraphContent.TextRun(operation.newRun))
            }
            is FormatOperation.Split -> {
                paragraph.removeContent(operation.index)
                var insertIdx = operation.index
                operation.before?.let {
                    paragraph.insertContent(insertIdx++, ParagraphContent.TextRun(it))
                }
                paragraph.insertContent(insertIdx++, ParagraphContent.TextRun(operation.middle))
                operation.after?.let {
                    paragraph.insertContent(insertIdx, ParagraphContent.TextRun(it))
                }
            }
        }
    }
    
    paragraph.mergeConsecutiveRuns()
}

private fun applyFormatMultipleParagraphs(
    start: RunLocation,
    end: RunLocation,
    format: RunProperties
) {
    // 여러 단락에 걸친 서식 적용 (구현 생략)
}

private sealed class FormatOperation {
    data class ReplaceWhole(val index: Int, val newRun: Run) : FormatOperation()
    data class Split(
        val index: Int,
        val before: Run?,
        val middle: Run,
        val after: Run?
    ) : FormatOperation()
}
```

### 5.5 단락 서식

```kotlin
fun applyParagraphFormat(
    sectionIndex: Int,
    paragraphIndex: Int,
    format: ParagraphProperties
) {
    val section = document.body.getSection(sectionIndex)
    val paragraph = section.getParagraph(paragraphIndex)
    val oldProperties = paragraph.properties
    
    val newParagraph = Paragraph(
        content = paragraph.getAllContent().map { it.copy() }.toMutableList(),
        properties = format
    )
    
    section.removeParagraph(paragraphIndex)
    section.insertParagraph(paragraphIndex, newParagraph)
    
    recordAction(EditAction.ParagraphFormat(sectionIndex, paragraphIndex, format, oldProperties))
    notifyDocumentChanged()
}
```

---

## 6. TextFormatter 헬퍼

```kotlin
class TextFormatter {
    
    fun mergeFormat(base: RunProperties, overlay: RunProperties): RunProperties {
        return RunProperties(
            fontFamily = overlay.fontFamily ?: base.fontFamily,
            fontSize = overlay.fontSize ?: base.fontSize,
            bold = overlay.bold,
            italic = overlay.italic,
            underline = overlay.underline ?: base.underline,
            strikethrough = overlay.strikethrough,
            color = overlay.color ?: base.color,
            highlight = overlay.highlight ?: base.highlight,
            verticalAlign = overlay.verticalAlign ?: base.verticalAlign
        )
    }
    
    fun toggleBold(current: RunProperties): RunProperties =
        current.copy(bold = !current.bold)
    
    fun toggleItalic(current: RunProperties): RunProperties =
        current.copy(italic = !current.italic)
    
    fun toggleUnderline(current: RunProperties): RunProperties =
        current.copy(underline = if (current.underline == null) 
            UnderlineType.SINGLE else null)
}
```

---

## 7. 변경 이력

```kotlin
sealed class EditAction {
    data class Insert(val position: Int, val text: String) : EditAction()
    data class Delete(val start: Int, val end: Int, val deletedText: String) : EditAction()
    data class Format(val start: Int, val end: Int, val format: RunProperties) : EditAction()
    data class ParagraphFormat(
        val sectionIndex: Int,
        val paragraphIndex: Int,
        val newFormat: ParagraphProperties,
        val oldFormat: ParagraphProperties? = null
    ) : EditAction()
}

fun undo() {
    if (undoStack.isEmpty()) return
    
    val action = undoStack.removeAt(undoStack.size - 1)
    
    when (action) {
        is EditAction.Insert -> deleteText(action.position, action.position + action.text.length)
        is EditAction.Delete -> insertText(action.start, action.deletedText)
        is EditAction.Format -> { /* 이전 서식 복원 */ }
        is EditAction.ParagraphFormat -> {
            action.oldFormat?.let {
                applyParagraphFormat(action.sectionIndex, action.paragraphIndex, it)
            }
        }
    }
    
    redoStack.add(action)
}

fun redo() {
    if (redoStack.isEmpty()) return
    
    val action = redoStack.removeAt(redoStack.size - 1)
    
    when (action) {
        is EditAction.Insert -> insertText(action.position, action.text)
        is EditAction.Delete -> deleteText(action.start, action.end)
        is EditAction.Format -> applyFormat(action.start, action.end, action.format)
        is EditAction.ParagraphFormat -> 
            applyParagraphFormat(action.sectionIndex, action.paragraphIndex, action.newFormat)
    }
    
    undoStack.add(action)
}
```

---

## 8. 예외 처리

```kotlin
sealed class TextEditorException(message: String) : Exception(message) {
    class InvalidPositionException(position: Int) : 
        TextEditorException("Invalid position: $position")
    class InvalidRangeException(start: Int, end: Int) : 
        TextEditorException("Invalid range: $start-$end")
}
```

---

## 9. 렌더링 인터페이스

```kotlin
interface TextRendererCallback {
    fun onDocumentChanged()
    fun onCursorMoved(newPosition: Int)
    fun onSelectionChanged(start: Int, end: Int)
}

private fun notifyDocumentChanged() {
    rendererCallback?.onDocumentChanged()
}
```

---

## 10. 공개 인터페이스

```kotlin
interface ITextEditorEngine {
    fun insertText(position: Int, text: String)
    fun deleteText(start: Int, end: Int)
    fun applyFormat(start: Int, end: Int, format: RunProperties)
    fun applyParagraphFormat(sectionIndex: Int, paragraphIndex: Int, format: ParagraphProperties)
    
    fun setCursor(position: Int)
    fun setSelection(start: Int, end: Int)
    fun clearSelection()
    
    fun getDocument(): TextDocument
    fun getText(start: Int, end: Int): String
    
    fun undo()
    fun redo()
    fun canUndo(): Boolean
    fun canRedo(): Boolean
}
```

---

**문서 버전**: 0.5
**변경 사항 (v0.4 → v0.5)**:
- DrawingElement에 metadata: Map<String, Any> 필드 추가
- getMetadata<T>() 타입 안전 접근 헬퍼 추가
- DocumentChangeListener 인터페이스 정의
- TextEditorEngine에 리스너 관리 기능 추가 (addChangeListener, removeChangeListener)
- 문서 변경 시 자동 리스너 통지 (레이아웃 엔진 무효화 지원)

**이전 버전 변경 이력 (v0.3 → v0.4)**:
- HLD 준수, 직렬화/역직렬화 제거, 순수 편집 로직만 포함

**다음 문서**: 문서 관리 모듈 LLD (직렬화/역직렬화 담당)