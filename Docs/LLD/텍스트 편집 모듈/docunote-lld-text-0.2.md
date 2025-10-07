# Docunote - Low-Level Design (LLD)
## 텍스트 편집 모듈

## 1. 문서 정보
**프로젝트명**: Docunote  
**모듈명**: Text Editor Module  
**문서 버전**: 0.2  
**작성일**: 2025-10-04  
**HLD 참조**: Docunote HLD v0.1

---

## 2. 모듈 개요

### 2.1 책임
- 텍스트 입력, 수정, 삭제
- 텍스트 서식 적용 (폰트, 스타일, 색상 등)
- 단락 서식 적용 (정렬, 줄간격, 글머리 기호)
- 문서 구조 관리 (.docx 형식 준수)

### 2.2 주요 컴포넌트
- **TextEditorEngine**: 텍스트 편집 핵심 로직
- **TextDocument**: 문서 데이터 모델 (Entity)
- **Paragraph**: 단락 엔티티
- **Run**: 텍스트 조각 엔티티
- **TextFormatter**: 서식 적용 로직
- **PositionCalculator**: 위치 계산 유틸리티
- **TextRenderer**: 텍스트 렌더링

### 2.3 설계 원칙
- **도메인 객체는 일반 class**: Paragraph, Run, TextDocument는 행동을 가진 엔티티이므로 일반 class 사용
- **값 객체는 data class**: RunProperties, ParagraphProperties 등 불변 속성만 있는 것은 data class 사용
- **캡슐화**: 데이터와 로직을 객체 내부에 함께 배치

---

## 3. 데이터 모델 상세 설계

### 3.1 클래스 다이어그램

```
TextDocument (class)
├── paragraphs: MutableList<Paragraph>
├── metadata: DocumentMetadata
└── methods:
    ├── getParagraphAt(index: Int): Paragraph
    ├── insertParagraph(index: Int, paragraph: Paragraph)
    ├── deleteParagraph(index: Int)
    └── getTotalLength(): Int

Paragraph (class)
├── runs: MutableList<Run>
├── properties: ParagraphProperties
└── methods:
    ├── getRunAt(index: Int): Run
    ├── insertRun(index: Int, run: Run)
    ├── deleteRun(index: Int)
    ├── getTotalLength(): Int
    ├── splitAt(position: Int): Pair<Paragraph, Paragraph>
    ├── mergeConsecutiveRuns()
    └── copy(): Paragraph

Run (class)
├── text: String
├── properties: RunProperties
└── methods:
    ├── length(): Int
    ├── splitAt(position: Int): Pair<Run, Run>
    ├── merge(other: Run): Run?
    └── copy(): Run

RunProperties (data class)
├── fontFamily: String?
├── fontSize: Int?
├── bold: Boolean
├── italic: Boolean
├── underline: Boolean
└── color: Color?

ParagraphProperties (data class)
├── alignment: TextAlignment
├── lineSpacing: Float
├── bulletPoint: BulletType?
└── leftIndent: Float
```

### 3.2 엔티티 클래스 코드

```kotlin
// ========================================
// 도메인 엔티티 (일반 class)
// ========================================

/**
 * 전체 문서를 나타내는 엔티티
 */
class TextDocument(
    private val paragraphs: MutableList<Paragraph> = mutableListOf(),
    val metadata: DocumentMetadata = DocumentMetadata()
) {
    fun getParagraphAt(index: Int): Paragraph = paragraphs[index]
    
    fun insertParagraph(index: Int, paragraph: Paragraph) {
        paragraphs.add(index, paragraph)
    }
    
    fun deleteParagraph(index: Int) {
        paragraphs.removeAt(index)
    }
    
    fun getParagraphCount(): Int = paragraphs.size
    
    fun getTotalLength(): Int {
        return paragraphs.sumOf { it.getTotalLength() + 1 } // +1 for newline
    }
    
    fun getAllParagraphs(): List<Paragraph> = paragraphs.toList()
    
    fun copy(): TextDocument {
        return TextDocument(
            paragraphs = paragraphs.map { it.copy() }.toMutableList(),
            metadata = metadata.copy()
        )
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TextDocument) return false
        return paragraphs == other.paragraphs && metadata == other.metadata
    }
    
    override fun hashCode(): Int {
        return 31 * paragraphs.hashCode() + metadata.hashCode()
    }
}

/**
 * 단락을 나타내는 엔티티
 */
class Paragraph(
    private val runs: MutableList<Run> = mutableListOf(),
    val properties: ParagraphProperties = ParagraphProperties()
) {
    init {
        // 빈 Paragraph는 최소 1개의 빈 Run을 가져야 함
        if (runs.isEmpty()) {
            runs.add(Run(""))
        }
    }
    
    fun getRunAt(index: Int): Run = runs[index]
    
    fun insertRun(index: Int, run: Run) {
        runs.add(index, run)
    }
    
    fun deleteRun(index: Int) {
        runs.removeAt(index)
        // 빈 Paragraph 방지
        if (runs.isEmpty()) {
            runs.add(Run(""))
        }
    }
    
    fun getRunCount(): Int = runs.size
    
    fun getAllRuns(): List<Run> = runs.toList()
    
    fun getTotalLength(): Int = runs.sumOf { it.length() }
    
    /**
     * 지정된 위치에서 단락을 두 개로 분할
     */
    fun splitAt(position: Int): Pair<Paragraph, Paragraph> {
        require(position in 0..getTotalLength()) { "Invalid split position" }
        
        var remainingPosition = position
        var splitRunIndex = 0
        
        // 분할점이 속한 Run 찾기
        for ((index, run) in runs.withIndex()) {
            if (remainingPosition <= run.length()) {
                splitRunIndex = index
                break
            }
            remainingPosition -= run.length()
        }
        
        val splitRun = runs[splitRunIndex]
        val (runBefore, runAfter) = splitRun.splitAt(remainingPosition)
        
        // 첫 번째 Paragraph (시작 ~ 분할점)
        val para1Runs = mutableListOf<Run>()
        para1Runs.addAll(runs.subList(0, splitRunIndex))
        if (runBefore.text.isNotEmpty()) {
            para1Runs.add(runBefore)
        }
        
        // 두 번째 Paragraph (분할점 ~ 끝)
        val para2Runs = mutableListOf<Run>()
        if (runAfter.text.isNotEmpty()) {
            para2Runs.add(runAfter)
        }
        para2Runs.addAll(runs.subList(splitRunIndex + 1, runs.size))
        
        return Pair(
            Paragraph(para1Runs, properties.copy()),
            Paragraph(para2Runs, properties.copy())
        )
    }
    
    /**
     * 같은 서식의 인접한 Run들을 병합
     */
    fun mergeConsecutiveRuns() {
        var i = 0
        while (i < runs.size - 1) {
            val current = runs[i]
            val next = runs[i + 1]
            
            val merged = current.merge(next)
            if (merged != null) {
                runs[i] = merged
                runs.removeAt(i + 1)
            } else {
                i++
            }
        }
    }
    
    fun copy(): Paragraph {
        return Paragraph(
            runs = runs.map { it.copy() }.toMutableList(),
            properties = properties.copy()
        )
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Paragraph) return false
        return runs == other.runs && properties == other.properties
    }
    
    override fun hashCode(): Int {
        return 31 * runs.hashCode() + properties.hashCode()
    }
}

/**
 * 연속된 같은 서식의 텍스트 조각 엔티티
 */
class Run(
    val text: String,
    val properties: RunProperties = RunProperties()
) {
    fun length(): Int = text.length
    
    /**
     * 지정된 위치에서 Run을 두 개로 분할
     */
    fun splitAt(position: Int): Pair<Run, Run> {
        require(position in 0..text.length) { "Invalid split position" }
        return Pair(
            Run(text.substring(0, position), properties),
            Run(text.substring(position), properties)
        )
    }
    
    /**
     * 다른 Run과 병합 시도 (같은 서식인 경우만)
     * @return 병합된 Run, 또는 서식이 다르면 null
     */
    fun merge(other: Run): Run? {
        return if (properties == other.properties) {
            Run(text + other.text, properties)
        } else {
            null
        }
    }
    
    fun copy(): Run {
        return Run(text, properties.copy())
    }
    
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is Run) return false
        return text == other.text && properties == other.properties
    }
    
    override fun hashCode(): Int {
        return 31 * text.hashCode() + properties.hashCode()
    }
    
    override fun toString(): String {
        return "Run(text='$text', properties=$properties)"
    }
}
```

### 3.3 값 객체 (data class)

```kotlin
// ========================================
// 값 객체 (data class)
// ========================================

/**
 * Run의 서식 속성
 */
data class RunProperties(
    val fontFamily: String? = null,
    val fontSize: Int? = 12,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val color: Color? = null
)

/**
 * 단락의 속성
 */
data class ParagraphProperties(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val lineSpacing: Float = 1.0f,
    val bulletPoint: BulletType? = null,
    val leftIndent: Float = 0f
)

/**
 * 문서 메타데이터
 */
data class DocumentMetadata(
    val title: String = "",
    val author: String = "",
    val createdDate: Long = System.currentTimeMillis(),
    val modifiedDate: Long = System.currentTimeMillis()
)

/**
 * 단락 내 위치 정보
 */
data class ParagraphLocation(
    val paragraphIndex: Int,
    val localPosition: Int
)

/**
 * Run 내 위치 정보
 */
data class RunLocation(
    val paragraphIndex: Int,
    val runIndex: Int,
    val positionInRun: Int
)

// ========================================
// 열거형
// ========================================

enum class TextAlignment {
    LEFT, CENTER, RIGHT, JUSTIFY
}

enum class BulletType {
    DISC, CIRCLE, SQUARE, DECIMAL, LOWER_ALPHA, UPPER_ALPHA
}
```

---

## 4. 위치 계산 시스템

### 4.1 글로벌 위치 개념

문서 전체에서 글자의 위치를 표현하는 방법:
- **글로벌 위치(Global Position)**: 문서 시작부터의 절대 위치 (0부터 시작)
- **로컬 위치(Local Position)**: 특정 Paragraph 내에서의 상대 위치

예시:
```
Paragraph 0: "안녕하세요" (5글자)
Paragraph 1: "반갑습니다" (5글자)

글로벌 위치 0-4: Paragraph 0
글로벌 위치 5: 첫 번째 개행
글로벌 위치 6-10: Paragraph 1
```

### 4.2 PositionCalculator 클래스

```kotlin
class PositionCalculator(private val document: TextDocument) {
    
    /**
     * 글로벌 위치를 (paragraphIndex, localPosition)으로 변환
     */
    fun globalToLocal(globalPosition: Int): ParagraphLocation {
        var remainingPosition = globalPosition
        
        for (i in 0 until document.getParagraphCount()) {
            val paragraph = document.getParagraphAt(i)
            val paragraphLength = paragraph.getTotalLength()
            
            if (remainingPosition <= paragraphLength) {
                return ParagraphLocation(i, remainingPosition)
            }
            
            // +1 for newline character
            remainingPosition -= (paragraphLength + 1)
        }
        
        throw IllegalArgumentException("Position $globalPosition out of bounds")
    }
    
    /**
     * 로컬 위치를 (paragraphIndex, runIndex, positionInRun)으로 변환
     */
    fun localToRun(
        paragraphIndex: Int, 
        localPosition: Int
    ): RunLocation {
        val paragraph = document.getParagraphAt(paragraphIndex)
        var remainingPosition = localPosition
        
        for (i in 0 until paragraph.getRunCount()) {
            val run = paragraph.getRunAt(i)
            if (remainingPosition <= run.length()) {
                return RunLocation(paragraphIndex, i, remainingPosition)
            }
            remainingPosition -= run.length()
        }
        
        // 단락 끝을 가리키는 경우
        val lastRunIndex = paragraph.getRunCount() - 1
        val lastRun = paragraph.getRunAt(lastRunIndex)
        return RunLocation(paragraphIndex, lastRunIndex, lastRun.length())
    }
    
    /**
     * 글로벌 위치를 RunLocation으로 직접 변환
     */
    fun globalToRun(globalPosition: Int): RunLocation {
        val (paragraphIndex, localPosition) = globalToLocal(globalPosition)
        return localToRun(paragraphIndex, localPosition)
    }
    
    /**
     * RunLocation을 글로벌 위치로 변환
     */
    fun runToGlobal(location: RunLocation): Int {
        var position = 0
        
        // 이전 Paragraph들의 길이 합산
        for (i in 0 until location.paragraphIndex) {
            position += document.getParagraphAt(i).getTotalLength() + 1
        }
        
        // 현재 Paragraph 내 위치 합산
        val paragraph = document.getParagraphAt(location.paragraphIndex)
        for (i in 0 until location.runIndex) {
            position += paragraph.getRunAt(i).length()
        }
        position += location.positionInRun
        
        return position
    }
}
```

---

## 5. TextEditorEngine 상세 설계

### 5.1 클래스 구조

```kotlin
class TextEditorEngine(
    private val document: TextDocument,
    private val positionCalculator: PositionCalculator,
    private val textFormatter: TextFormatter,
    private val rendererCallback: TextRendererCallback? = null
) {
    // 현재 커서 위치
    private var cursorPosition: Int = 0
    
    // 선택 영역 (null이면 선택 없음)
    private var selectionRange: IntRange? = null
    
    // 변경 이력 (Undo/Redo용)
    private val undoStack: MutableList<EditAction> = mutableListOf()
    private val redoStack: MutableList<EditAction> = mutableListOf()
    
    // 공개 API
    fun insertText(position: Int, text: String)
    fun deleteText(start: Int, end: Int)
    fun applyFormat(start: Int, end: Int, format: RunProperties)
    fun applyParagraphFormat(paragraphIndex: Int, format: ParagraphProperties)
    fun getDocument(): TextDocument
    fun setCursor(position: Int)
    fun setSelection(start: Int, end: Int)
    fun undo()
    fun redo()
}
```

### 5.2 텍스트 삽입 알고리즘

**메서드**: `insertText(position: Int, text: String)`

**알고리즘 개요**:
```
1. position을 RunLocation으로 변환
2. 해당 Run을 찾음
3. 개행 문자(\n)가 포함되어 있는지 확인:
   - 개행 포함: 단락 분할 로직 실행
   - 개행 없음: 단순 텍스트 삽입 로직 실행
4. 같은 서식의 인접 Run 병합
5. 변경 사항을 history에 기록
6. 렌더링 트리거
```

**상세 구현**:

```kotlin
fun insertText(position: Int, text: String) {
    validatePosition(position)
    
    // 1. 위치 계산
    val runLocation = positionCalculator.globalToRun(position)
    
    // 2. 개행 문자 확인
    if (text.contains('\n')) {
        insertTextWithNewlines(runLocation, text)
    } else {
        insertTextSimple(runLocation, text)
    }
    
    // 3. 연속된 같은 서식의 Run 병합
    val paragraph = document.getParagraphAt(runLocation.paragraphIndex)
    paragraph.mergeConsecutiveRuns()
    
    // 4. 이력 기록
    recordAction(EditAction.Insert(position, text))
    
    // 5. 커서 위치 업데이트
    cursorPosition = position + text.length
    
    // 6. 렌더링 트리거
    notifyDocumentChanged()
}

private fun insertTextSimple(location: RunLocation, text: String) {
    val paragraph = document.getParagraphAt(location.paragraphIndex)
    val run = paragraph.getRunAt(location.runIndex)
    
    when (location.positionInRun) {
        // Run 시작 부분에 삽입
        0 -> {
            paragraph.insertRun(
                location.runIndex,
                Run(text, run.properties)
            )
        }
        // Run 끝 부분에 삽입
        run.length() -> {
            paragraph.insertRun(
                location.runIndex + 1,
                Run(text, run.properties)
            )
        }
        // Run 중간에 삽입 - 3개로 분할
        else -> {
            val (before, after) = run.splitAt(location.positionInRun)
            paragraph.deleteRun(location.runIndex)
            paragraph.insertRun(location.runIndex, before)
            paragraph.insertRun(location.runIndex + 1, Run(text, run.properties))
            paragraph.insertRun(location.runIndex + 2, after)
        }
    }
}

private fun insertTextWithNewlines(location: RunLocation, text: String) {
    val lines = text.split('\n')
    
    // 첫 번째 줄 삽입
    insertTextSimple(location, lines[0])
    
    // 현재 위치에서 단락 분할
    val currentParagraph = document.getParagraphAt(location.paragraphIndex)
    val splitPosition = location.positionInRun + lines[0].length
    val (para1, para2) = currentParagraph.splitAt(splitPosition)
    
    // 첫 번째 단락 교체
    document.deleteParagraph(location.paragraphIndex)
    document.insertParagraph(location.paragraphIndex, para1)
    
    // 중간 줄들을 새 단락으로 삽입
    var insertIndex = location.paragraphIndex + 1
    for (i in 1 until lines.size - 1) {
        val newParagraph = Paragraph(
            runs = mutableListOf(Run(lines[i])),
            properties = para1.properties.copy()
        )
        document.insertParagraph(insertIndex++, newParagraph)
    }
    
    // 마지막 줄을 para2 앞에 추가
    if (lines.last().isNotEmpty()) {
        para2.insertRun(0, Run(lines.last()))
    }
    document.insertParagraph(insertIndex, para2)
}

private fun validatePosition(position: Int) {
    if (position < 0 || position > document.getTotalLength()) {
        throw TextEditorException.InvalidPositionException(position)
    }
}
```

### 5.3 텍스트 삭제 알고리즘

**메서드**: `deleteText(start: Int, end: Int)`

**알고리즘 개요**:
```
1. start와 end를 각각 RunLocation으로 변환
2. 같은 Run 내인지, 다른 Run에 걸쳐있는지, 다른 Paragraph에 걸쳐있는지 확인
3. 경우에 따라 처리:
   - 같은 Run 내: Run 내부 문자열 삭제
   - 같은 Paragraph, 다른 Run: 중간 Run들 제거, 경계 Run들 부분 삭제 후 병합
   - 다른 Paragraph: 중간 Paragraph들 제거, 경계 Paragraph들 병합
4. 빈 Run/Paragraph 정리
5. 이력 기록
```

**상세 구현**:

```kotlin
fun deleteText(start: Int, end: Int) {
    require(start < end) { "start must be less than end" }
    validatePosition(start)
    validatePosition(end)
    
    // 삭제할 텍스트 백업 (undo용)
    val deletedText = getTextInRange(start, end)
    
    val startLocation = positionCalculator.globalToRun(start)
    val endLocation = positionCalculator.globalToRun(end)
    
    when {
        // Case 1: 같은 Run 내 삭제
        startLocation.paragraphIndex == endLocation.paragraphIndex &&
        startLocation.runIndex == endLocation.runIndex -> {
            deleteSameRun(startLocation, endLocation)
        }
        
        // Case 2: 같은 Paragraph, 다른 Run
        startLocation.paragraphIndex == endLocation.paragraphIndex -> {
            deleteSameParagraph(startLocation, endLocation)
        }
        
        // Case 3: 다른 Paragraph
        else -> {
            deleteDifferentParagraphs(startLocation, endLocation)
        }
    }
    
    // 빈 요소 정리
    cleanupEmptyElements()
    
    // 이력 기록
    recordAction(EditAction.Delete(start, end, deletedText))
    
    // 커서 위치 업데이트
    cursorPosition = start
    
    // 렌더링 트리거
    notifyDocumentChanged()
}

private fun deleteSameRun(
    startLocation: RunLocation,
    endLocation: RunLocation
) {
    val paragraph = document.getParagraphAt(startLocation.paragraphIndex)
    val run = paragraph.getRunAt(startLocation.runIndex)
    
    val newText = run.text.removeRange(
        startLocation.positionInRun,
        endLocation.positionInRun
    )
    
    // 새로운 Run으로 교체
    paragraph.deleteRun(startLocation.runIndex)
    paragraph.insertRun(startLocation.runIndex, Run(newText, run.properties))
}

private fun deleteSameParagraph(
    startLocation: RunLocation,
    endLocation: RunLocation
) {
    val paragraph = document.getParagraphAt(startLocation.paragraphIndex)
    
    // 시작 Run 부분 삭제
    val startRun = paragraph.getRunAt(startLocation.runIndex)
    val startText = startRun.text.substring(0, startLocation.positionInRun)
    paragraph.deleteRun(startLocation.runIndex)
    paragraph.insertRun(startLocation.runIndex, Run(startText, startRun.properties))
    
    // 끝 Run 부분 삭제
    val endRun = paragraph.getRunAt(endLocation.runIndex)
    val endText = endRun.text.substring(endLocation.positionInRun)
    paragraph.deleteRun(endLocation.runIndex)
    paragraph.insertRun(endLocation.runIndex, Run(endText, endRun.properties))
    
    // 중간 Run들 제거
    for (i in endLocation.runIndex - 1 downTo startLocation.runIndex + 1) {
        paragraph.deleteRun(i)
    }
    
    // 연속된 Run 병합
    paragraph.mergeConsecutiveRuns()
}

private fun deleteDifferentParagraphs(
    startLocation: RunLocation,
    endLocation: RunLocation
) {
    val startParagraph = document.getParagraphAt(startLocation.paragraphIndex)
    val endParagraph = document.getParagraphAt(endLocation.paragraphIndex)
    
    // 시작 Paragraph에서 끝까지 삭제
    val startRun = startParagraph.getRunAt(startLocation.runIndex)
    val preservedText = startRun.text.substring(0, startLocation.positionInRun)
    
    // 시작 Run 이후 모두 삭제
    for (i in startParagraph.getRunCount() - 1 downTo startLocation.runIndex) {
        startParagraph.deleteRun(i)
    }
    // 보존할 텍스트 추가
    if (preservedText.isNotEmpty()) {
        startParagraph.insertRun(
            startLocation.runIndex, 
            Run(preservedText, startRun.properties)
        )
    }
    
    // 끝 Paragraph에서 처음부터 삭제
    val endRun = endParagraph.getRunAt(endLocation.runIndex)
    val remainingText = endRun.text.substring(endLocation.positionInRun)
    
    // 끝 Run 이전 모두 삭제
    for (i in endLocation.runIndex downTo 0) {
        endParagraph.deleteRun(i)
    }
    // 남은 텍스트 추가
    if (remainingText.isNotEmpty()) {
        endParagraph.insertRun(0, Run(remainingText, endRun.properties))
    }
    
    // 끝 Paragraph의 Run들을 시작 Paragraph에 병합
    for (i in 0 until endParagraph.getRunCount()) {
        startParagraph.insertRun(
            startParagraph.getRunCount(),
            endParagraph.getRunAt(i).copy()
        )
    }
    
    // 중간 Paragraph들과 끝 Paragraph 삭제
    for (i in endLocation.paragraphIndex downTo startLocation.paragraphIndex + 1) {
        document.deleteParagraph(i)
    }
    
    startParagraph.mergeConsecutiveRuns()
}

private fun cleanupEmptyElements() {
    // 각 Paragraph 내 빈 Run 제거
    for (i in 0 until document.getParagraphCount()) {
        val paragraph = document.getParagraphAt(i)
        val runs = paragraph.getAllRuns().toMutableList()
        runs.removeIf { it.text.isEmpty() }
        
        // 완전히 비었다면 빈 Run 하나 추가
        if (runs.isEmpty()) {
            runs.add(Run(""))
        }
        
        // Paragraph 재구성 (내부 runs 리스트 갱신)
        // 실제 구현에서는 Paragraph가 직접 runs를 노출하지 않고
        // clear() + addAll() 같은 메서드를 제공해야 함
    }
}

private fun getTextInRange(start: Int, end: Int): String {
    val builder = StringBuilder()
    // 구현 생략 - 범위 내 모든 텍스트 추출
    return builder.toString()
}
```

### 5.4 서식 적용 알고리즘

**메서드**: `applyFormat(start: Int, end: Int, format: RunProperties)`

**핵심 아이디어**:
서식을 적용하려는 범위의 Run들을 적절히 분할하여, 정확히 해당 범위만 새로운 서식을 가지도록 함.

**상세 구현**:

```kotlin
fun applyFormat(start: Int, end: Int, format: RunProperties) {
    require(start < end) { "start must be less than end" }
    validatePosition(start)
    validatePosition(end)
    
    val startLocation = positionCalculator.globalToRun(start)
    val endLocation = positionCalculator.globalToRun(end)
    
    if (startLocation.paragraphIndex == endLocation.paragraphIndex) {
        applyFormatSameParagraph(startLocation, endLocation, format)
    } else {
        applyFormatMultipleParagraphs(startLocation, endLocation, format)
    }
    
    recordAction(EditAction.Format(start, end, format))
    notifyDocumentChanged()
}

private fun applyFormatSameParagraph(
    startLocation: RunLocation,
    endLocation: RunLocation,
    format: RunProperties
) {
    val paragraph = document.getParagraphAt(startLocation.paragraphIndex)
    val operations = mutableListOf<RunOperation>()
    
    // 영향받는 Run들 분석
    for (i in startLocation.runIndex..endLocation.runIndex) {
        val run = paragraph.getRunAt(i)
        
        val operation = when {
            // 시작 Run이면서 끝 Run인 경우
            i == startLocation.runIndex && i == endLocation.runIndex -> {
                if (startLocation.positionInRun == 0 && 
                    endLocation.positionInRun == run.length()) {
                    // 전체 적용
                    RunOperation.ReplaceWhole(i, run.copy(properties = format))
                } else {
                    // 부분 적용
                    val before = if (startLocation.positionInRun > 0) {
                        run.splitAt(startLocation.positionInRun).first
                    } else null
                    
                    val length = endLocation.positionInRun - startLocation.positionInRun
                    val middle = Run(
                        run.text.substring(
                            startLocation.positionInRun,
                            endLocation.positionInRun
                        ),
                        format
                    )
                    
                    val after = if (endLocation.positionInRun < run.length()) {
                        run.splitAt(endLocation.positionInRun).second
                    } else null
                    
                    RunOperation.Split(i, before, middle, after)
                }
            }
            
            // 시작 Run
            i == startLocation.runIndex -> {
                if (startLocation.positionInRun == 0) {
                    RunOperation.ReplaceWhole(i, run.copy(properties = format))
                } else {
                    val (before, after) = run.splitAt(startLocation.positionInRun)
                    RunOperation.Split(
                        i, 
                        before, 
                        after.copy(properties = format), 
                        null
                    )
                }
            }
            
            // 끝 Run
            i == endLocation.runIndex -> {
                if (endLocation.positionInRun == run.length()) {
                    RunOperation.ReplaceWhole(i, run.copy(properties = format))
                } else {
                    val (before, after) = run.splitAt(endLocation.positionInRun)
                    RunOperation.Split(
                        i, 
                        null, 
                        before.copy(properties = format), 
                        after
                    )
                }
            }
            
            // 중간 Run (완전히 포함)
            else -> {
                RunOperation.ReplaceWhole(i, run.copy(properties = format))
            }
        }
        
        operations.add(operation)
    }
    
    // 역순으로 적용 (인덱스 변화 최소화)
    for (operation in operations.reversed()) {
        when (operation) {
            is RunOperation.ReplaceWhole -> {
                paragraph.deleteRun(operation.index)
                paragraph.insertRun(operation.index, operation.newRun)
            }
            is RunOperation.Split -> {
                paragraph.deleteRun(operation.index)
                var insertIdx = operation.index
                operation.before?.let { 
                    paragraph.insertRun(insertIdx++, it) 
                }
                paragraph.insertRun(insertIdx++, operation.middle)
                operation.after?.let { 
                    paragraph.insertRun(insertIdx, it) 
                }
            }
        }
    }
    
    paragraph.mergeConsecutiveRuns()
}

private fun applyFormatMultipleParagraphs(
    startLocation: RunLocation,
    endLocation: RunLocation,
    format: RunProperties
) {
    for (pIndex in startLocation.paragraphIndex..endLocation.paragraphIndex) {
        val paragraph = document.getParagraphAt(pIndex)
        
        val start = if (pIndex == startLocation.paragraphIndex) {
            startLocation
        } else {
            RunLocation(pIndex, 0, 0)
        }
        
        val lastRunIndex = paragraph.getRunCount() - 1
        val lastRun = paragraph.getRunAt(lastRunIndex)
        val end = if (pIndex == endLocation.paragraphIndex) {
            endLocation
        } else {
            RunLocation(pIndex, lastRunIndex, lastRun.length())
        }
        
        applyFormatSameParagraph(start, end, format)
    }
}

private sealed class RunOperation {
    data class ReplaceWhole(val index: Int, val newRun: Run) : RunOperation()
    data class Split(
        val index: Int,
        val before: Run?,
        val middle: Run,
        val after: Run?
    ) : RunOperation()
}
```

### 5.5 단락 서식 적용

```kotlin
fun applyParagraphFormat(paragraphIndex: Int, format: ParagraphProperties) {
    val paragraph = document.getParagraphAt(paragraphIndex)
    val oldProperties = paragraph.properties
    
    // 새 Paragraph 생성 (properties만 변경)
    val newParagraph = Paragraph(
        runs = paragraph.getAllRuns().map { it.copy() }.toMutableList(),
        properties = format
    )
    
    document.deleteParagraph(paragraphIndex)
    document.insertParagraph(paragraphIndex, newParagraph)
    
    recordAction(EditAction.ParagraphFormat(paragraphIndex, format, oldProperties))
    notifyDocumentChanged()
}

fun applyParagraphFormatToRange(start: Int, end: Int, format: ParagraphProperties) {
    val startLocation = positionCalculator.globalToLocal(start)
    val endLocation = positionCalculator.globalToLocal(end)
    
    for (pIndex in startLocation.paragraphIndex..endLocation.paragraphIndex) {
        applyParagraphFormat(pIndex, format)
    }
}
```

---

## 6. TextFormatter 클래스

```kotlin
class TextFormatter {
    
    /**
     * 두 서식 병합 (format2 우선)
     */
    fun mergeFormat(format1: RunProperties, format2: RunProperties): RunProperties {
        return RunProperties(
            fontFamily = format2.fontFamily ?: format1.fontFamily,
            fontSize = format2.fontSize ?: format1.fontSize,
            bold = format2.bold,
            italic = format2.italic,
            underline = format2.underline,
            color = format2.color ?: format1.color
        )
    }
    
    /**
     * 서식 토글 헬퍼 메서드들
     */
    fun toggleBold(current: RunProperties): RunProperties =
        current.copy(bold = !current.bold)
    
    fun toggleItalic(current: RunProperties): RunProperties =
        current.copy(italic = !current.italic)
    
    fun toggleUnderline(current: RunProperties): RunProperties =
        current.copy(underline = !current.underline)
    
    /**
     * 기본 서식 생성
     */
    fun createDefaultFormat(): RunProperties = RunProperties()
}
```

---

## 7. 변경 이력 관리 (Undo/Redo)

### 7.1 EditAction 정의

```kotlin
sealed class EditAction {
    data class Insert(
        val position: Int,
        val text: String
    ) : EditAction()
    
    data class Delete(
        val start: Int,
        val end: Int,
        val deletedText: String
    ) : EditAction()
    
    data class Format(
        val start: Int,
        val end: Int,
        val newFormat: RunProperties
    ) : EditAction()
    
    data class ParagraphFormat(
        val paragraphIndex: Int,
        val newFormat: ParagraphProperties,
        val oldFormat: ParagraphProperties? = null
    ) : EditAction()
}
```

### 7.2 Undo/Redo 구현

```kotlin
private fun recordAction(action: EditAction) {
    undoStack.add(action)
    redoStack.clear() // 새 액션 추가 시 redo 스택 초기화
}

fun undo() {
    if (undoStack.isEmpty()) return
    
    val action = undoStack.removeAt(undoStack.size - 1)
    
    when (action) {
        is EditAction.Insert -> {
            deleteText(action.position, action.position + action.text.length)
        }
        is EditAction.Delete -> {
            insertText(action.start, action.deletedText)
        }
        is EditAction.Format -> {
            // 이전 서식 복원은 복잡하므로 간소화
            // 실제로는 old format 정보도 저장 필요
        }
        is EditAction.ParagraphFormat -> {
            action.oldFormat?.let {
                applyParagraphFormat(action.paragraphIndex, it)
            }
        }
    }
    
    redoStack.add(action)
    notifyDocumentChanged()
}

fun redo() {
    if (redoStack.isEmpty()) return
    
    val action = redoStack.removeAt(redoStack.size - 1)
    
    when (action) {
        is EditAction.Insert -> insertText(action.position, action.text)
        is EditAction.Delete -> deleteText(action.start, action.end)
        is EditAction.Format -> applyFormat(action.start, action.end, action.newFormat)
        is EditAction.ParagraphFormat -> 
            applyParagraphFormat(action.paragraphIndex, action.newFormat)
    }
    
    undoStack.add(action)
    notifyDocumentChanged()
}

fun canUndo(): Boolean = undoStack.isNotEmpty()
fun canRedo(): Boolean = redoStack.isNotEmpty()
```

---

## 8. 렌더링 인터페이스

```kotlin
interface TextRendererCallback {
    fun onDocumentChanged()
    fun onCursorMoved(newPosition: Int)
    fun onSelectionChanged(start: Int, end: Int)
    fun onError(exception: TextEditorException)
}

private fun notifyDocumentChanged() {
    rendererCallback?.onDocumentChanged()
}

private fun notifyCursorMoved() {
    rendererCallback?.onCursorMoved(cursorPosition)
}

private fun notifySelectionChanged() {
    selectionRange?.let {
        rendererCallback?.onSelectionChanged(it.first, it.last)
    }
}
```

---

## 9. 성능 최적화

### 9.1 위치 계산 캐싱

```kotlin
class OptimizedPositionCalculator(private val document: TextDocument) {
    
    private var paragraphStartPositions: IntArray? = null
    private var cacheValid = false
    
    private fun buildCache() {
        val positions = IntArray(document.getParagraphCount())
        var position = 0
        
        for (i in 0 until document.getParagraphCount()) {
            positions[i] = position
            position += document.getParagraphAt(i).getTotalLength() + 1
        }
        
        paragraphStartPositions = positions
        cacheValid = true
    }
    
    fun globalToLocal(globalPosition: Int): ParagraphLocation {
        if (!cacheValid) buildCache()
        
        val positions = paragraphStartPositions!!
        
        // 이진 검색
        var left = 0
        var right = positions.size - 1
        
        while (left <= right) {
            val mid = (left + right) / 2
            val midPos = positions[mid]
            val paragraph = document.getParagraphAt(mid)
            val nextPos = midPos + paragraph.getTotalLength() + 1
            
            when {
                globalPosition < midPos -> right = mid - 1
                globalPosition >= nextPos -> left = mid + 1
                else -> return ParagraphLocation(mid, globalPosition - midPos)
            }
        }
        
        throw IllegalArgumentException("Position out of bounds")
    }
    
    fun invalidateCache() {
        cacheValid = false
    }
}
```

---

## 10. 예외 처리

```kotlin
sealed class TextEditorException(message: String) : Exception(message) {
    class InvalidPositionException(position: Int) : 
        TextEditorException("Invalid position: $position")
    
    class InvalidRangeException(start: Int, end: Int) : 
        TextEditorException("Invalid range: $start-$end")
    
    class EmptyDocumentException : 
        TextEditorException("Cannot perform operation on empty document")
}
```

---

## 11. 통합 인터페이스

```kotlin
interface ITextEditorEngine {
    // 기본 편집
    fun insertText(position: Int, text: String)
    fun deleteText(start: Int, end: Int)
    
    // 서식
    fun applyFormat(start: Int, end: Int, format: RunProperties)
    fun applyParagraphFormat(paragraphIndex: Int, format: ParagraphProperties)
    
    // 커서 및 선택
    fun setCursor(position: Int)
    fun setSelection(start: Int, end: Int)
    fun clearSelection()
    
    // 문서 접근
    fun getDocument(): TextDocument
    fun getText(start: Int, end: Int): String
    
    // 히스토리
    fun undo()
    fun redo()
    fun canUndo(): Boolean
    fun canRedo(): Boolean
}
```

---

## 12. 단위 테스트 설계

```kotlin
class TextEditorEngineTest {
    
    @Test
    fun `빈 문서에 텍스트 삽입`() {
        // Given
        val document = TextDocument()
        val calculator = PositionCalculator(document)
        val formatter = TextFormatter()
        val engine = TextEditorEngine(document, calculator, formatter)
        
        // When
        engine.insertText(0, "Hello")
        
        // Then
        val paragraph = document.getParagraphAt(0)
        assertEquals(1, paragraph.getRunCount())
        assertEquals("Hello", paragraph.getRunAt(0).text)
    }
    
    @Test
    fun `개행 포함 텍스트 삽입으로 단락 분리`() {
        // Given
        val document = TextDocument()
        val paragraph = Paragraph(mutableListOf(Run("Hello")))
        document.insertParagraph(0, paragraph)
        
        val calculator = PositionCalculator(document)
        val formatter = TextFormatter()
        val engine = TextEditorEngine(document, calculator, formatter)
        
        // When
        engine.insertText(5, "\nWorld")
        
        // Then
        assertEquals(2, document.getParagraphCount())
        assertEquals("Hello", document.getParagraphAt(0).getRunAt(0).text)
        assertEquals("World", document.getParagraphAt(1).getRunAt(0).text)
    }
    
    @Test
    fun `Run 중간에 서식 적용하면 분할됨`() {
        // Given
        val document = TextDocument()
        val paragraph = Paragraph(mutableListOf(Run("Hello")))
        document.insertParagraph(0, paragraph)
        
        val calculator = PositionCalculator(document)
        val formatter = TextFormatter()
        val engine = TextEditorEngine(document, calculator, formatter)
        
        // When
        engine.applyFormat(1, 4, RunProperties(bold = true))
        
        // Then
        val runs = document.getParagraphAt(0).getAllRuns()
        assertEquals(3, runs.size)
        assertEquals("H", runs[0].text)
        assertFalse(runs[0].properties.bold)
        assertEquals("ell", runs[1].text)
        assertTrue(runs[1].properties.bold)
        assertEquals("o", runs[2].text)
        assertFalse(runs[2].properties.bold)
    }
}
```

---

**문서 버전**: 0.2  
**변경 사항**: data class를 일반 class로 전환, 도메인 객체와 값 객체 명확히 구분  
**작성 완료일**: 2025-10-04  
**다음 문서**: 손글씨 모듈 LLD