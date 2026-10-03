# Docunote 문서 관리 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-DOCUMENT-MVP-002
**버전**: v0.2 (MVP Phase 1 실제 구현 반영)
**작성일**: 2025-10-14
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.1, 8.1.1, 8.1.10, 8.2.1)
- MVP 로드맵 v0.1 (섹션 3.2.1)
- 레이아웃 모듈 LLD v0.1-MVP
- 실제 구현 코드 (2025-10-07 ~ 2025-10-14)

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (JSON 기반 간소화) |
| 0.2 | 2025-10-14 | **실제 구현 반영** (Phase 1 완료 기준) |

### v0.2 (2025-10-14) 주요 변경사항

**1. FontFamily enum 추가** (2025-10-14 구현 완료)
- `domain/document/model/FontFamily.kt` 파일 추가
- SANS_SERIF, SERIF, MONOSPACE 3가지 폰트 패밀리 지원
- `toAndroidFontFamily()`: Android Typeface 패밀리 이름 변환
- `fromAndroidFontFamily()`: Android 폰트 이름 → enum 변환 (역호환성)
- `toDisplayName()`: UI 표시용 한글 이름 ("고딕", "명조", "고정폭")

**2. TextFormat.fontFamily 타입 변경**
- `String fontFamily` → `FontFamily fontFamily` enum으로 변경
- 타입 안전성 강화 및 오타 방지
- FontFamilySerializer 추가 (Kotlinx Serialization)
- 기존 JSON 문서 역호환성 보장 (String → enum 자동 변환)

**3. 직렬화 라이브러리 변경**
- Gson → Kotlinx Serialization으로 변경
- @Serializable 어노테이션 사용
- @Transient로 부모 참조 제외 (순환 참조 방지)
- Reflection 사용하여 부모 참조 복원

**4. SAF (Storage Access Framework) 지원**
- EditorActivity에서 ActivityResultContracts 사용
- CREATE_DOCUMENT: 파일 저장 다이얼로그
- OPEN_DOCUMENT: 파일 불러오기 다이얼로그
- ContentResolver를 통한 URI 기반 I/O
- 사용자가 저장 위치 선택 가능

**5. Document.createEmpty() 추가**
- 기본 구조를 가진 빈 문서 생성
- Repository에서 활용하여 초기화 간소화

**6. ParagraphElement 변경**
- sealed interface로 변경 (타입 안전성)
- @Serializable 어노테이션 추가
- parentParagraph 필드 제거 (Run에서 관리)

**7. Phase 1.5 최적화 반영**
- `Paragraph.getTextLength()`: getText().length → sumOf 최적화
- `Paragraph.mapToRun()`, `mapFromRun()` 메서드 추가
- Run 기반 offset 매핑 로직 구현

**8. 구현 완료된 실제 클래스**
- `LocalDocumentRepository`: DocumentRepository 구현
- `JsonDocumentSerializer`: Kotlinx Serialization 기반 직렬화기
- `LocalFileManager`: Android Storage API 사용
- `FontFamilySerializer`: 커스텀 Serializer (역호환성)

**변경 근거**:
- **FontFamily enum**: 타입 안전성 강화, 런타임 오류 방지, Android 표준 폰트 매핑 명확화
- **Kotlinx Serialization**: Kotlin 네이티브 라이브러리, 경량화, Multiplatform 지원, 타입 안전성
- **SAF**: Android 11+ Scoped Storage 대응, 사용자 경험 개선, 권한 불필요
- **Clean Architecture**: 실제 구현에서 Layer 분리 철저히 준수 (domain/data/presentation)

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 문서 관리 모듈의 간소화된 설계를 다룹니다.

**MVP 철학**: "복잡한 .docx 형식보다 빠르게 동작하는 JSON 기반 프로토타입이 더 많은 것을 가르쳐준다"

#### 포함 기능 (MVP Phase 1)

✅ **핵심 문서 구조 (텍스트 전용)**
- Document → Section → Paragraph → Run 계층 구조
- 텍스트만 지원 (Run 요소만)
- 기본 텍스트 서식 (굵게, 기울임, 폰트 패밀리, 폰트 크기, 밑줄)
- 기본 단락 서식 (정렬, 들여쓰기, 줄 간격)

✅ **JSON 직렬화/역직렬화**
- Kotlinx Serialization 사용 (Kotlin 네이티브)
- 단순하고 빠른 JSON 형식
- 사람이 읽을 수 있는 문서 구조
- 디버깅 용이성

✅ **기본 파일 I/O**
- Android External Storage 읽기/쓰기
- Storage Access Framework (SAF) 지원
- 사용자가 저장 위치 선택 가능
- 파일 존재 여부 확인

✅ **DocumentRepository 기본 구현**
- 문서 생성, 로드, 저장
- 인메모리 Document 객체 관리
- URI 기반 저장/불러오기

#### 제외 기능 (Phase 2-3에서 추가)

❌ **.docx 형식 (Phase 2)**
- ZIP 압축 구조
- XML 파싱 (document.xml, styles.xml 등)
- ISO/IEC 29500 완전 호환성
- DrawingML (손글씨/도형)
- Office Math (수식)
- 이미지 embedding

❌ **고급 기능 (Phase 2-3)**
- 자동 저장 (Auto-save)
- 버전 히스토리
- 파일 브라우저 UI
- 여러 문서 동시 관리
- 문서 메타데이터 (생성일, 수정일, 작성자 등)
- 클라우드 동기화

❌ **복잡한 요소 (Phase 2-3)**
- DrawingElement (손글씨/도형)
- MathElement (수식)
- ImageElement (이미지)
- 표 (Table)
- 차트 (Chart)

### 1.2 책임 범위

**문서 관리 모듈의 핵심 책임**:

1. **문서 구조 관리**: Document, Section, Paragraph, Run의 계층 구조 유지
2. **파일 저장/로드**: JSON 파일로 문서 저장 및 로드
3. **직렬화/역직렬화**: 도메인 모델 ↔ JSON 형식 변환
4. **파일 시스템 접근**: Android Storage API를 통한 파일 I/O

**문서 관리 모듈이 하지 않는 것**:

- ❌ 텍스트 편집 로직 (Text Editor Module 책임)
- ❌ 레이아웃 계산 (Layout Module 책임)
- ❌ 렌더링 (Rendering Module 책임)
- ❌ UI 표시 (UI Module 책임)

### 1.3 다른 모듈과의 관계

```mermaid
flowchart TD
    UI[UI Module] -->|문서 열기/저장 요청| DM[Document Management<br/>Module]

    DM -->|Document 객체 제공| TE[Text Editor Module]
    DM -->|Document 구조 제공| LM[Layout Module]

    TE -->|Document 수정| DOC[Document 객체]

    DM -->|JSON 파일 I/O| FS[File System<br/>Android Storage]
    DM -->|SAF Intent| SAF[Storage Access<br/>Framework]

    style DM fill:#e1f5ff
    style DOC fill:#fff4e1
```

**의존성 방향**: UI → Document Management → File System

### 1.4 확장 계획

**Phase 2에서 추가될 기능**:
- .docx ZIP 구조 지원 (document.xml 생성)
- DrawingElement 직렬화 (손글씨 데이터)
- 기본 문서 메타데이터
- 자동 저장 기능

**Phase 3에서 추가될 기능**:
- 완전한 ISO/IEC 29500 호환성
- MathElement, ImageElement 직렬화
- 버전 히스토리 관리
- 여러 문서 동시 편집

---

## 2. 클래스 다이어그램

### 2.1 전체 구조

```mermaid
classDiagram
    %% Repository Layer
    class DocumentRepository {
        <<interface>>
        +createDocument(): Document
        +loadDocument(path: String): Document
        +saveDocument(document: Document, path: String)
        +deleteDocument(path: String)
    }

    class LocalDocumentRepository {
        -fileManager: FileManager
        -serializer: DocumentSerializer
        +createDocument(): Document
        +loadDocument(path: String): Document
        +saveDocument(document: Document, path: String)
        +deleteDocument(path: String)
        +documentExists(path: String): Boolean
        +saveDocumentToUri(uri: Uri, context: Context): Result
        +loadDocumentFromUri(uri: Uri, context: Context): Result
    }

    %% File I/O Layer
    class FileManager {
        <<interface>>
        +readFile(path: String): ByteArray
        +writeFile(path: String, data: ByteArray)
        +deleteFile(path: String)
        +fileExists(path: String): Boolean
    }

    class LocalFileManager {
        -context: Context
        -baseDir: File
        +readFile(path: String): ByteArray
        +writeFile(path: String, data: ByteArray)
        +deleteFile(path: String)
        +fileExists(path: String): Boolean
        +getDefaultDirectory(): String
        +generateDefaultFileName(): String
        +getAbsolutePath(fileName: String): String
        +getFileSize(path: String): Long
        +getAvailableSpace(): Long
    }

    %% Serialization Layer
    class DocumentSerializer {
        <<interface>>
        +serialize(document: Document): ByteArray
        +deserialize(data: ByteArray): Document
    }

    class JsonDocumentSerializer {
        -json: Json
        +serialize(document: Document): ByteArray
        +deserialize(data: ByteArray): Document
        +isValidJson(data: ByteArray): Boolean
        +serializeToString(document: Document): String
        +deserializeFromString(jsonString: String): Document
        -restoreParentReferences(document: Document)
    }

    class FontFamilySerializer {
        <<object>>
        +serialize(encoder: Encoder, value: FontFamily)
        +deserialize(decoder: Decoder): FontFamily
    }

    %% Domain Models
    class Document {
        +id: String
        -_sections: MutableList~Section~
        +sections: List~Section~
        +addSection(section: Section, index: Int)
        +removeSection(section: Section): Boolean
        +removeSectionAt(index: Int): Section
        +getSectionAt(index: Int): Section?
        +validate(): Boolean
        +isEmpty(): Boolean
        +getTotalTextLength(): Int
        +getText(): String
        +getSectionCount(): Int
        +getTotalParagraphCount(): Int
    }

    class Section {
        +id: String
        +pageSettings: PageSettings
        -_paragraphs: MutableList~Paragraph~
        +parentDocument: Document?
        +paragraphs: List~Paragraph~
        +addParagraph(paragraph: Paragraph, index: Int)
        +removeParagraph(paragraph: Paragraph): Boolean
        +removeParagraphAt(index: Int): Paragraph
        +getParagraphAt(index: Int): Paragraph?
        +validate(): Boolean
        +isEmpty(): Boolean
        +getTotalTextLength(): Int
        +getText(): String
    }

    class Paragraph {
        +id: String
        +format: ParagraphFormat
        -_elements: MutableList~ParagraphElement~
        +parentSection: Section?
        +elements: List~ParagraphElement~
        +runs: List~Run~
        +addElement(element: ParagraphElement, index: Int)
        +removeElement(element: ParagraphElement): Boolean
        +removeElementAt(index: Int): ParagraphElement
        +getRunAt(index: Int): Run?
        +getElementAt(index: Int): ParagraphElement?
        +getText(): String
        +isEmpty(): Boolean
        +validate(): Boolean
        +getTextLength(): Int
        +mapToRun(paragraphOffset: Int): Pair~Run?, Int~
        +mapFromRun(run: Run, runOffset: Int): Int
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
        +insertText(offset: Int, newText: String)
        +deleteText(start: Int, end: Int)
        +split(offset: Int): Run
        +canMergeWith(other: Run): Boolean
        +mergeWith(other: Run)
        +validate(): Boolean
    }

    class TextFormat {
        +fontFamily: FontFamily
        +fontSize: Int
        +bold: Boolean
        +italic: Boolean
        +underline: Boolean
        +color: Int
        +getFontSizeInPoints(): Float
    }

    class FontFamily {
        <<enumeration>>
        SANS_SERIF
        SERIF
        MONOSPACE
        +toAndroidFontFamily(): String
        +toDisplayName(): String
    }

    class ParagraphFormat {
        +alignment: TextAlignment
        +leftIndent: Int
        +rightIndent: Int
        +firstLineIndent: Int
        +lineSpacing: Float
    }

    class PageSettings {
        +pageWidth: Int
        +pageHeight: Int
        +marginTop: Int
        +marginBottom: Int
        +marginLeft: Int
        +marginRight: Int
        +orientation: PageOrientation
        +getContentWidth(): Int
        +getContentHeight(): Int
    }

    class TextAlignment {
        <<enumeration>>
        LEFT
        CENTER
        RIGHT
        JUSTIFY
    }

    class PageOrientation {
        <<enumeration>>
        PORTRAIT
        LANDSCAPE
    }

    %% Relationships
    DocumentRepository <|.. LocalDocumentRepository
    FileManager <|.. LocalFileManager
    DocumentSerializer <|.. JsonDocumentSerializer

    LocalDocumentRepository --> FileManager
    LocalDocumentRepository --> DocumentSerializer

    JsonDocumentSerializer --> Document
    JsonDocumentSerializer --> FontFamilySerializer

    Document "1" *-- "1..*" Section
    Section "1" *-- "1..*" Paragraph
    Paragraph "1" *-- "1..*" ParagraphElement
    ParagraphElement <|.. Run

    Run --> TextFormat
    TextFormat --> FontFamily
    Paragraph --> ParagraphFormat
    ParagraphFormat --> TextAlignment
    Section --> PageSettings
    PageSettings --> PageOrientation
```

---

## 3. 도메인 모델 상세 설계

### 3.1 Document (문서)

**역할**: 전체 문서를 표현하는 최상위 엔티티

**MVP 간소화**:
- 메타데이터 제외 (생성일, 수정일, 작성자 등)
- 문서 검증 단순화
- Section 컬렉션만 관리

**실제 구현** (`domain/document/model/Document.kt`):

```kotlin
/**
 * Document 엔티티 (문서 최상위 객체)
 */
@Serializable
data class Document(
    val id: String = UUID.randomUUID().toString(),
    private val _sections: MutableList<Section> = mutableListOf()
) {
    val sections: List<Section>
        get() = _sections.toList()

    fun addSection(section: Section, index: Int = _sections.size) {
        require(index in 0.._sections.size) {
            "Invalid index: $index. Must be in range [0, ${_sections.size}]"
        }
        _sections.add(index, section)
        section.parentDocument = this
    }

    fun removeSection(section: Section): Boolean {
        val removed = _sections.remove(section)
        if (removed) {
            section.parentDocument = null
        }
        return removed
    }

    fun removeSectionAt(index: Int): Section {
        require(index in _sections.indices) {
            "Invalid index: $index. Must be in range [0, ${_sections.size - 1}]"
        }
        val section = _sections.removeAt(index)
        section.parentDocument = null
        return section
    }

    fun getSectionAt(index: Int): Section? {
        return _sections.getOrNull(index)
    }

    fun validate(): Boolean {
        if (_sections.isEmpty()) return false
        return _sections.all { it.validate() }
    }

    fun isEmpty(): Boolean {
        return _sections.isEmpty() || _sections.all { it.isEmpty() }
    }

    fun getTotalTextLength(): Int {
        return _sections.sumOf { it.getTotalTextLength() }
    }

    fun getText(): String {
        return _sections.joinToString("\n\n") { it.getText() }
    }

    fun getSectionCount(): Int {
        return _sections.size
    }

    fun getTotalParagraphCount(): Int {
        return _sections.sumOf { it.paragraphs.size }
    }

    override fun toString(): String {
        return "Document(id=$id, sectionCount=${_sections.size}, " +
                "paragraphCount=${getTotalParagraphCount()}, " +
                "textLength=${getTotalTextLength()})"
    }

    companion object {
        /**
         * 기본 구조를 가진 새 문서 생성
         */
        fun createEmpty(): Document {
            val document = Document()
            val section = Section()
            val paragraph = Paragraph()
            val run = Run(
                text = "",
                format = TextFormat(
                    fontSize = 22, // 11pt (half-points)
                    color = android.graphics.Color.BLACK
                )
            )

            paragraph.addElement(run)
            section.addParagraph(paragraph)
            document.addSection(section)

            return document
        }
    }
}
```

**설계 근거**:
- 불변성: `_sections`는 private mutable, `sections`는 읽기 전용 복사본 제공
- 양방향 참조: Section이 부모 Document를 참조할 수 있도록 설정
- 검증 책임: Document가 자신의 구조적 무결성을 보장
- `createEmpty()`: 기본 구조를 가진 최소 유효 문서 생성 헬퍼

---

### 3.2 Section (섹션)

**역할**: 페이지 설정 단위, 여러 Paragraph를 포함

**MVP 간소화**:
- 페이지 설정만 (크기, 여백)
- 복잡한 레이아웃 속성 제외
- 단일 컬럼만 지원

**실제 구현** (`domain/document/model/Section.kt`):

```kotlin
/**
 * Section 엔티티 (섹션)
 */
@Serializable
data class Section(
    val id: String = UUID.randomUUID().toString(),
    var pageSettings: PageSettings = PageSettings(),
    private val _paragraphs: MutableList<Paragraph> = mutableListOf()
) {
    @Transient
    var parentDocument: Document? = null

    val paragraphs: List<Paragraph>
        get() = _paragraphs.toList()

    fun addParagraph(paragraph: Paragraph, index: Int = _paragraphs.size) {
        require(index in 0.._paragraphs.size) {
            "Invalid index: $index. Must be in range [0, ${_paragraphs.size}]"
        }
        _paragraphs.add(index, paragraph)
        paragraph.parentSection = this
    }

    fun removeParagraph(paragraph: Paragraph): Boolean {
        val removed = _paragraphs.remove(paragraph)
        if (removed) {
            paragraph.parentSection = null
        }
        return removed
    }

    fun removeParagraphAt(index: Int): Paragraph {
        require(index in _paragraphs.indices) {
            "Invalid index: $index. Must be in range [0, ${_paragraphs.size - 1}]"
        }
        val paragraph = _paragraphs.removeAt(index)
        paragraph.parentSection = null
        return paragraph
    }

    fun getParagraphAt(index: Int): Paragraph? {
        return _paragraphs.getOrNull(index)
    }

    fun validate(): Boolean {
        if (_paragraphs.isEmpty()) return false
        return _paragraphs.all { it.validate() }
    }

    fun isEmpty(): Boolean {
        return _paragraphs.isEmpty() || _paragraphs.all { it.isEmpty() }
    }

    fun getTotalTextLength(): Int {
        return _paragraphs.sumOf { it.getTextLength() }
    }

    fun getText(): String {
        return _paragraphs.joinToString("\n") { it.getText() }
    }

    override fun toString(): String {
        return "Section(id=$id, paragraphCount=${_paragraphs.size}, textLength=${getTotalTextLength()})"
    }
}

/**
 * 페이지 설정
 */
@Serializable
data class PageSettings(
    val pageWidth: Int = 11_906_000,     // A4 가로 (210mm)
    val pageHeight: Int = 16_838_000,    // A4 세로 (297mm)
    val marginTop: Int = 1_440_000,      // 1 inch (25.4mm)
    val marginBottom: Int = 1_440_000,   // 1 inch
    val marginLeft: Int = 1_440_000,     // 1 inch
    val marginRight: Int = 1_440_000,    // 1 inch
    val orientation: PageOrientation = PageOrientation.PORTRAIT
) {
    fun getContentWidth(): Int {
        return pageWidth - marginLeft - marginRight
    }

    fun getContentHeight(): Int {
        return pageHeight - marginTop - marginBottom
    }
}

@Serializable
enum class PageOrientation {
    PORTRAIT,   // 세로 (MVP 기본값)
    LANDSCAPE   // 가로
}
```

**EMU (English Metric Unit) 좌표계**:
- 1 inch = 914,400 EMU
- 1 cm = 360,000 EMU
- 1 mm = 36,000 EMU
- A4 가로(210mm) = 11,906,000 EMU
- A4 세로(297mm) = 16,838,000 EMU

---

### 3.3 Paragraph (단락)

**역할**: 단락 단위 데이터, ParagraphElement 컬렉션 관리

**MVP 간소화**:
- 기본 정렬, 들여쓰기만
- Run 요소만 지원 (DrawingElement, MathElement 제외)
- 복잡한 단락 서식 제외 (테두리, 음영, 탭 정지 등)

**Phase 1.5 최적화**:
- `getTextLength()`: getText().length → sumOf 최적화
- `mapToRun()`, `mapFromRun()`: Run 기반 offset 매핑 추가

**실제 구현** (`domain/document/model/Paragraph.kt`):

```kotlin
/**
 * Paragraph 엔티티 (단락)
 */
@Serializable
data class Paragraph(
    val id: String = UUID.randomUUID().toString(),
    var format: ParagraphFormat = ParagraphFormat(),
    private val _elements: MutableList<ParagraphElement> = mutableListOf()
) {
    @Transient
    var parentSection: Section? = null

    val elements: List<ParagraphElement>
        get() = _elements.toList()

    val runs: List<Run>
        get() = _elements.filterIsInstance<Run>()

    fun addElement(element: ParagraphElement, index: Int = _elements.size) {
        require(index in 0.._elements.size) {
            "Invalid index: $index. Must be in range [0, ${_elements.size}]"
        }
        _elements.add(index, element)

        if (element is Run) {
            element.parentParagraph = this
        }
    }

    fun removeElement(element: ParagraphElement): Boolean {
        val removed = _elements.remove(element)

        if (removed && element is Run) {
            element.parentParagraph = null
        }

        return removed
    }

    fun removeElementAt(index: Int): ParagraphElement {
        require(index in _elements.indices) {
            "Invalid index: $index. Must be in range [0, ${_elements.size - 1}]"
        }
        val element = _elements.removeAt(index)

        if (element is Run) {
            element.parentParagraph = null
        }

        return element
    }

    fun getRunAt(index: Int): Run? {
        return runs.getOrNull(index)
    }

    fun getElementAt(index: Int): ParagraphElement? {
        return _elements.getOrNull(index)
    }

    fun getText(): String {
        return runs.joinToString("") { it.text }
    }

    fun isEmpty(): Boolean {
        return _elements.isEmpty() || runs.all { it.text.isEmpty() }
    }

    fun validate(): Boolean {
        return _elements.all { it.validate() }
    }

    /**
     * Phase 1.5: 성능 최적화
     * getText().length → sumOf로 변경
     */
    fun getTextLength(): Int {
        return runs.sumOf { it.text.length }
    }

    /**
     * Phase 1.5: Paragraph offset → (Run, Run offset) 매핑
     */
    fun mapToRun(paragraphOffset: Int): Pair<Run?, Int> {
        require(paragraphOffset >= 0) {
            "Paragraph offset must be non-negative: $paragraphOffset"
        }
        require(paragraphOffset <= getTextLength()) {
            "Paragraph offset $paragraphOffset exceeds text length ${getTextLength()}"
        }

        if (runs.isEmpty()) {
            return Pair(null, 0)
        }

        var accumulated = 0

        for (run in runs) {
            val runLength = run.text.length

            if (paragraphOffset < accumulated + runLength) {
                val runOffset = paragraphOffset - accumulated
                return Pair(run, runOffset)
            }

            if (paragraphOffset == accumulated + runLength && run == runs.lastOrNull()) {
                return Pair(run, runLength)
            }

            accumulated += runLength
        }

        val lastRun = runs.lastOrNull()
        return Pair(lastRun, lastRun?.text?.length ?: 0)
    }

    /**
     * Phase 1.5: (Run, Run offset) → Paragraph offset 매핑
     */
    fun mapFromRun(run: Run, runOffset: Int): Int {
        var accumulated = 0

        for (r in runs) {
            if (r == run) {
                val safeOffset = runOffset.coerceIn(0, r.text.length)
                return accumulated + safeOffset
            }
            accumulated += r.text.length
        }

        return getTextLength()
    }

    override fun toString(): String {
        val text = getText()
        val displayText = if (text.length > 30) {
            text.take(30) + "..."
        } else {
            text
        }
        return "Paragraph(id=$id, text='$displayText', elementCount=${_elements.size})"
    }
}

/**
 * 단락 서식
 */
@Serializable
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Int = 0,           // EMU 단위
    val rightIndent: Int = 0,          // EMU 단위
    val firstLineIndent: Int = 0,      // EMU 단위
    val lineSpacing: Float = 1.0f      // 배수 (1.0 = 100%, 1.5 = 150%)
)

@Serializable
enum class TextAlignment {
    LEFT,       // 왼쪽 정렬 (기본값)
    CENTER,     // 가운데 정렬
    RIGHT,      // 오른쪽 정렬
    JUSTIFY     // 양쪽 정렬 (MVP에서는 LEFT와 동일하게 동작)
}
```

---

### 3.4 ParagraphElement (인터페이스)

**역할**: 단락 내 요소의 공통 인터페이스

**MVP 간소화**:
- Run만 구현
- DrawingElement, MathElement, ImageElement는 Phase 2-3에서 추가

**실제 구현** (`domain/document/model/ParagraphElement.kt`):

```kotlin
/**
 * 단락 내 요소의 공통 인터페이스
 */
@Serializable
sealed interface ParagraphElement {
    val id: String
    fun validate(): Boolean
}
```

**sealed interface 사용 이유**:
- 타입 안전성: when 표현식에서 모든 타입 처리 강제
- 확장성: Phase 2-3에서 새 타입 추가 용이
- 명시적 계층: Run, DrawingElement 등이 명확히 ParagraphElement의 하위 타입임을 표현

**주의**: 실제 구현에서는 ParagraphElement에 parentParagraph가 없음. Run에서만 관리.

---

### 3.5 Run (텍스트 조각)

**역할**: 텍스트 조각과 서식 정보

**MVP 간소화**:
- 기본 텍스트 서식만 (폰트, 크기, 굵기, 기울임, 밑줄)
- 고급 서식 제외 (취소선, 위첨자/아래첨자 등)

**실제 구현** (`domain/document/model/Run.kt`):

```kotlin
/**
 * Run 엔티티 (텍스트 조각 + 서식)
 */
@Serializable
data class Run(
    override val id: String = UUID.randomUUID().toString(),
    var text: String = "",
    var format: TextFormat = TextFormat()
) : ParagraphElement {

    @Transient
    var parentParagraph: Paragraph? = null

    fun insertText(offset: Int, newText: String) {
        require(offset in 0..text.length) {
            "Invalid offset: $offset. Must be in range [0, ${text.length}]"
        }
        text = text.substring(0, offset) + newText + text.substring(offset)
    }

    fun deleteText(start: Int, end: Int) {
        require(start >= 0 && end <= text.length && start < end) {
            "Invalid range: start=$start, end=$end. Must satisfy 0 <= start < end <= ${text.length}"
        }
        text = text.removeRange(start, end)
    }

    fun split(offset: Int): Run {
        require(offset in 1 until text.length) {
            "Invalid split offset: $offset. Must be in range [1, ${text.length - 1}]"
        }

        val newRun = Run(
            text = text.substring(offset),
            format = format.copy()
        )
        text = text.substring(0, offset)

        return newRun
    }

    fun canMergeWith(other: Run): Boolean {
        return format == other.format
    }

    fun mergeWith(other: Run) {
        require(canMergeWith(other)) {
            "Cannot merge runs with different formats. This: $format, Other: ${other.format}"
        }
        text += other.text
    }

    override fun validate(): Boolean {
        return true
    }

    override fun toString(): String {
        val displayText = if (text.length > 20) {
            text.take(20) + "..."
        } else {
            text
        }
        return "Run(id=$id, text='$displayText', format=$format)"
    }
}
```

---

### 3.6 TextFormat & FontFamily

**역할**: 텍스트 서식 정보

**v0.2 주요 변경사항**:
- `fontFamily: String` → `fontFamily: FontFamily` enum으로 변경
- FontFamily enum 추가 (SANS_SERIF, SERIF, MONOSPACE)
- FontFamilySerializer 추가 (역호환성)

**실제 구현** (`domain/document/model/TextFormat.kt`, `FontFamily.kt`):

```kotlin
/**
 * FontFamily enum (v0.2 추가)
 */
@Serializable
enum class FontFamily {
    SANS_SERIF,
    SERIF,
    MONOSPACE;

    fun toAndroidFontFamily(): String {
        return when (this) {
            SANS_SERIF -> "sans-serif"
            SERIF -> "serif"
            MONOSPACE -> "monospace"
        }
    }

    fun toDisplayName(): String {
        return when (this) {
            SANS_SERIF -> "고딕"
            SERIF -> "명조"
            MONOSPACE -> "고정폭"
        }
    }

    companion object {
        fun fromAndroidFontFamily(familyName: String): FontFamily {
            return when (familyName.lowercase()) {
                "sans-serif", "sans serif", "arial", "helvetica" -> SANS_SERIF
                "serif", "times", "times new roman", "georgia" -> SERIF
                "monospace", "mono", "courier", "courier new", "consolas" -> MONOSPACE
                else -> SANS_SERIF // 기본값
            }
        }
    }
}

/**
 * TextFormat (v0.2 업데이트: FontFamily enum 사용)
 */
@Serializable
data class TextFormat(
    @Serializable(with = FontFamilySerializer::class)
    val fontFamily: FontFamily = FontFamily.SANS_SERIF,
    val fontSize: Int = 22,                // Half-points: 22 = 11pt
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val color: Int = 0xFF000000.toInt()   // ARGB: 검정색
) {
    fun getFontSizeInPoints(): Float {
        return fontSize / 2.0f
    }

    companion object {
        fun withFontSizeInPoints(points: Float): TextFormat {
            return TextFormat(fontSize = (points * 2).toInt())
        }
    }
}
```

**FontFamilySerializer** (`data/serializer/FontFamilySerializer.kt`):

```kotlin
/**
 * FontFamily Custom Serializer (역호환성)
 */
object FontFamilySerializer : KSerializer<FontFamily> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("FontFamily", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: FontFamily) {
        encoder.encodeString(value.name) // "SANS_SERIF", "SERIF", "MONOSPACE"
    }

    override fun deserialize(decoder: Decoder): FontFamily {
        val name = decoder.decodeString()
        return try {
            FontFamily.valueOf(name.uppercase())
        } catch (e: IllegalArgumentException) {
            FontFamily.fromAndroidFontFamily(name)
        }
    }
}
```

**Half-points 사용 이유**:
- .docx 표준: ISO/IEC 29500에서 폰트 크기는 half-points 단위 사용
- 정밀도: 10.5pt 같은 크기 표현 가능
- MVP 간소화: Half-points를 그대로 사용하되 변환 메서드 제공

---

## 4. Repository & Persistence

### 4.1 DocumentRepository (인터페이스)

**역할**: 문서 CRUD 작업의 추상화된 인터페이스

**MVP 간소화**:
- 기본 CRUD만 (Create, Load, Save, Delete)
- 메타데이터 조회 제외
- 문서 목록 조회 제외
- 단일 문서만 관리

**실제 구현** (`domain/document/repository/DocumentRepository.kt`):

```kotlin
/**
 * 문서 저장소 인터페이스
 */
interface DocumentRepository {
    suspend fun createDocument(): Document
    suspend fun loadDocument(path: String): Document
    suspend fun saveDocument(document: Document, path: String)
    suspend fun deleteDocument(path: String)
}
```

---

### 4.2 LocalDocumentRepository (구현)

**역할**: DocumentRepository의 구체적인 구현

**v0.2 추가 기능**:
- `documentExists()`: 파일 존재 여부 확인
- `saveDocumentToUri()`: SAF URI로 저장 (v0.2 추가)
- `loadDocumentFromUri()`: SAF URI에서 로드 (v0.2 추가)

**실제 구현** (`data/repository/LocalDocumentRepository.kt`):

```kotlin
/**
 * DocumentRepository 로컬 구현
 */
class LocalDocumentRepository(
    private val fileManager: FileManager,
    private val serializer: DocumentSerializer
) : DocumentRepository {

    override suspend fun createDocument(): Document {
        return withContext(Dispatchers.Default) {
            Document.createEmpty()
        }
    }

    override suspend fun loadDocument(path: String): Document {
        return withContext(Dispatchers.IO) {
            try {
                if (!fileManager.fileExists(path)) {
                    throw FileNotFoundException("Document not found: $path")
                }

                val data = fileManager.readFile(path)

                val document = try {
                    serializer.deserialize(data)
                } catch (e: DeserializationException) {
                    throw e
                } catch (e: Exception) {
                    throw DeserializationException("Failed to deserialize document: $path", e)
                }

                if (!document.validate()) {
                    throw InvalidDocumentException("Document validation failed: $path")
                }

                document

            } catch (e: Exception) {
                when (e) {
                    is FileNotFoundException,
                    is InvalidDocumentException,
                    is DeserializationException,
                    is IOException -> throw e
                    else -> throw IOException("Failed to load document: $path", e)
                }
            }
        }
    }

    override suspend fun saveDocument(document: Document, path: String) {
        return withContext(Dispatchers.IO) {
            try {
                if (!document.validate()) {
                    throw InvalidDocumentException(
                        "Cannot save invalid document. " +
                                "Document must have at least one section with one paragraph. " +
                                "Document ID: ${document.id}"
                    )
                }

                val data = try {
                    serializer.serialize(document)
                } catch (e: SerializationException) {
                    throw e
                } catch (e: Exception) {
                    throw SerializationException("Failed to serialize document: ${document.id}", e)
                }

                fileManager.writeFile(path, data)

            } catch (e: Exception) {
                when (e) {
                    is InvalidDocumentException,
                    is SerializationException,
                    is InsufficientStorageException,
                    is IOException -> throw e
                    else -> throw IOException("Failed to save document: $path", e)
                }
            }
        }
    }

    override suspend fun deleteDocument(path: String) {
        return withContext(Dispatchers.IO) {
            try {
                if (!fileManager.fileExists(path)) {
                    throw FileNotFoundException("Document not found: $path")
                }

                fileManager.deleteFile(path)

            } catch (e: Exception) {
                when (e) {
                    is FileNotFoundException,
                    is IOException -> throw e
                    else -> throw IOException("Failed to delete document: $path", e)
                }
            }
        }
    }

    /**
     * v0.2 추가: 문서 존재 여부 확인
     */
    suspend fun documentExists(path: String): Boolean {
        return fileManager.fileExists(path)
    }

    /**
     * v0.2 추가: SAF URI로 저장 (EditorActivity에서 사용)
     */
    suspend fun saveDocumentToUri(
        uri: Uri,
        context: Context
    ): Result<Unit> {
        // 실제 구현은 EditorViewModel에서 ContentResolver 사용
        // Repository는 path 기반이므로 ViewModel에서 처리
        return Result.failure(NotImplementedError("Use ViewModel.saveDocumentToUri()"))
    }

    /**
     * v0.2 추가: SAF URI에서 로드 (EditorActivity에서 사용)
     */
    suspend fun loadDocumentFromUri(
        uri: Uri,
        context: Context
    ): Result<Document> {
        // 실제 구현은 EditorViewModel에서 ContentResolver 사용
        return Result.failure(NotImplementedError("Use ViewModel.loadDocumentFromUri()"))
    }
}
```

---

### 4.3 FileManager (인터페이스)

**역할**: 파일 시스템 기본 I/O 추상화

```kotlin
/**
 * 파일 시스템 기본 I/O 인터페이스
 */
interface FileManager {
    suspend fun readFile(path: String): ByteArray
    suspend fun writeFile(path: String, data: ByteArray)
    suspend fun deleteFile(path: String)
    suspend fun fileExists(path: String): Boolean
}
```

---

### 4.4 LocalFileManager (구현)

**역할**: Android Storage API를 사용한 파일 I/O

**MVP 간소화**:
- External Storage만 사용
- 파일 브라우징 UI 제외
- 단순 절대 경로 사용

**v0.2 실제 구현** (`data/file/LocalFileManager.kt`):

```kotlin
/**
 * FileManager 구현 (Android External Storage)
 */
class LocalFileManager(
    private val context: Context
) : FileManager {

    private val baseDir: File by lazy {
        File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS),
            "Docunote"
        ).apply {
            if (!exists()) {
                mkdirs()
            }
        }
    }

    override suspend fun readFile(path: String): ByteArray {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            if (!file.exists()) {
                throw FileNotFoundException("File not found: $path")
            }

            if (!file.isFile) {
                throw IOException("Path is not a file: $path")
            }

            try {
                file.readBytes()
            } catch (e: Exception) {
                throw IOException("Failed to read file: $path", e)
            }
        }
    }

    override suspend fun writeFile(path: String, data: ByteArray) {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            file.parentFile?.let { parent ->
                if (!parent.exists()) {
                    if (!parent.mkdirs()) {
                        throw IOException("Failed to create parent directory: ${parent.absolutePath}")
                    }
                }
            }

            val availableSpace = file.parentFile?.usableSpace ?: 0L
            if (availableSpace < data.size) {
                throw InsufficientStorageException(
                    "Not enough storage space. Required: ${formatBytes(data.size.toLong())}, " +
                            "Available: ${formatBytes(availableSpace)}"
                )
            }

            try {
                file.writeBytes(data)
            } catch (e: Exception) {
                throw IOException("Failed to write file: $path", e)
            }
        }
    }

    override suspend fun deleteFile(path: String) {
        return withContext(Dispatchers.IO) {
            val file = File(path)

            if (!file.exists()) {
                throw FileNotFoundException("File not found: $path")
            }

            if (!file.isFile) {
                throw IOException("Path is not a file: $path")
            }

            try {
                if (!file.delete()) {
                    throw IOException("Failed to delete file: $path")
                }
            } catch (e: Exception) {
                throw IOException("Failed to delete file: $path", e)
            }
        }
    }

    override suspend fun fileExists(path: String): Boolean {
        return withContext(Dispatchers.IO) {
            val file = File(path)
            file.exists() && file.isFile
        }
    }

    fun getDefaultDirectory(): String {
        return baseDir.absolutePath
    }

    fun generateDefaultFileName(): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
            .format(Date())
        return "document_$timestamp.json"
    }

    fun getAbsolutePath(fileName: String): String {
        return File(baseDir, fileName).absolutePath
    }

    suspend fun getFileSize(path: String): Long {
        return withContext(Dispatchers.IO) {
            val file = File(path)
            if (!file.exists()) {
                throw FileNotFoundException("File not found: $path")
            }
            file.length()
        }
    }

    fun getAvailableSpace(): Long {
        return baseDir.usableSpace
    }

    private fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024 -> "$bytes B"
            bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
            bytes < 1024 * 1024 * 1024 -> String.format("%.1f MB", bytes / (1024.0 * 1024))
            else -> String.format("%.1f GB", bytes / (1024.0 * 1024 * 1024))
        }
    }
}
```

**Android Storage 고려사항**:
- **MVP**: `getExternalFilesDir()` 사용 (앱 전용 디렉터리, 권한 불필요)
- **Phase 2**: Storage Access Framework로 사용자가 저장 위치 선택 가능
- **Phase 3**: Scoped Storage 완전 지원 (Android 11+)

---

### 4.5 DocumentSerializer (인터페이스)

**역할**: Document 객체 ↔ 파일 형식 변환 추상화

```kotlin
/**
 * Document 직렬화/역직렬화 인터페이스
 */
interface DocumentSerializer {
    fun serialize(document: Document): ByteArray
    fun deserialize(data: ByteArray): Document
}
```

---

### 4.6 JsonDocumentSerializer (구현)

**역할**: JSON 형식으로 직렬화/역직렬화

**v0.2 주요 변경사항**:
- Gson → Kotlinx Serialization으로 변경
- `Json` 설정 사용
- Reflection으로 부모 참조 복원

**MVP 간소화**:
- 단순 JSON 구조
- 사람이 읽을 수 있는 형식 (pretty print)

**실제 구현** (`data/serializer/JsonDocumentSerializer.kt`):

```kotlin
/**
 * JSON 기반 Document 직렬화기 (Kotlinx Serialization 사용)
 */
class JsonDocumentSerializer : DocumentSerializer {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    override fun serialize(document: Document): ByteArray {
        return try {
            val jsonString = json.encodeToString(document)
            jsonString.toByteArray(Charsets.UTF_8)
        } catch (e: Exception) {
            throw SerializationException(
                "Failed to serialize document: ${document.id}",
                e
            )
        }
    }

    override fun deserialize(data: ByteArray): Document {
        return try {
            val jsonString = String(data, Charsets.UTF_8)
            val document = json.decodeFromString<Document>(jsonString)

            restoreParentReferences(document)

            document
        } catch (e: SerializationException) {
            throw e
        } catch (e: Exception) {
            throw DeserializationException(
                "Failed to deserialize document",
                e
            )
        }
    }

    /**
     * 양방향 참조 복원 (Reflection 사용)
     */
    private fun restoreParentReferences(document: Document) {
        document.sections.forEach { section ->
            (section as? Section)?.let { s ->
                setParentDocument(s, document)

                s.paragraphs.forEach { paragraph ->
                    (paragraph as? Paragraph)?.let { p ->
                        setParentSection(p, s)

                        p.elements.forEach { element ->
                            (element as? Run)?.let { run ->
                                setParentParagraph(run, p)
                            }
                        }
                    }
                }
            }
        }
    }

    private fun setParentDocument(section: Section, document: Document) {
        try {
            val field = Section::class.java.getDeclaredField("parentDocument")
            field.isAccessible = true
            field.set(section, document)
        } catch (e: Exception) {
            // Reflection 실패 시 무시
        }
    }

    private fun setParentSection(paragraph: Paragraph, section: Section) {
        try {
            val field = Paragraph::class.java.getDeclaredField("parentSection")
            field.isAccessible = true
            field.set(paragraph, section)
        } catch (e: Exception) {
            // Reflection 실패 시 무시
        }
    }

    private fun setParentParagraph(run: Run, paragraph: Paragraph) {
        try {
            val field = Run::class.java.getDeclaredField("parentParagraph")
            field.isAccessible = true
            field.set(run, paragraph)
        } catch (e: Exception) {
            // Reflection 실패 시 무시
        }
    }

    fun isValidJson(data: ByteArray): Boolean {
        return try {
            val jsonString = String(data, Charsets.UTF_8)
            json.parseToJsonElement(jsonString)
            true
        } catch (e: Exception) {
            false
        }
    }

    fun serializeToString(document: Document): String {
        return try {
            json.encodeToString(document)
        } catch (e: Exception) {
            throw SerializationException("Failed to serialize document to string", e)
        }
    }

    fun deserializeFromString(jsonString: String): Document {
        return try {
            val document = json.decodeFromString<Document>(jsonString)
            restoreParentReferences(document)
            document
        } catch (e: Exception) {
            throw DeserializationException("Failed to deserialize document from string", e)
        }
    }
}
```

---

## 5. JSON 데이터 구조

### 5.1 JSON Schema (v0.2 업데이트)

**MVP Phase 1의 JSON 형식 정의**:

```json
{
  "id": "uuid-string",
  "_sections": [
    {
      "id": "uuid-string",
      "pageSettings": {
        "pageWidth": 11906000,
        "pageHeight": 16838000,
        "marginTop": 1440000,
        "marginBottom": 1440000,
        "marginLeft": 1440000,
        "marginRight": 1440000,
        "orientation": "PORTRAIT"
      },
      "_paragraphs": [
        {
          "id": "uuid-string",
          "format": {
            "alignment": "LEFT",
            "leftIndent": 0,
            "rightIndent": 0,
            "firstLineIndent": 0,
            "lineSpacing": 1.0
          },
          "_elements": [
            {
              "type": "com.starpiece.docunote.domain.document.model.Run",
              "id": "uuid-string",
              "text": "Hello, World!",
              "format": {
                "fontFamily": "SANS_SERIF",
                "fontSize": 22,
                "bold": false,
                "italic": false,
                "underline": false,
                "color": -16777216
              }
            }
          ]
        }
      ]
    }
  ]
}
```

**v0.2 주요 변경사항**:
- `fontFamily`: String → enum 이름 ("SANS_SERIF", "SERIF", "MONOSPACE")
- Kotlinx Serialization 형식 (type 필드 포함)

### 5.2 예시 문서

**간단한 텍스트 문서**:

```json
{
  "id": "doc-001",
  "_sections": [
    {
      "id": "section-001",
      "pageSettings": {
        "pageWidth": 11906000,
        "pageHeight": 16838000,
        "marginTop": 1440000,
        "marginBottom": 1440000,
        "marginLeft": 1440000,
        "marginRight": 1440000,
        "orientation": "PORTRAIT"
      },
      "_paragraphs": [
        {
          "id": "para-001",
          "format": {
            "alignment": "CENTER",
            "leftIndent": 0,
            "rightIndent": 0,
            "firstLineIndent": 0,
            "lineSpacing": 1.0
          },
          "_elements": [
            {
              "type": "com.starpiece.docunote.domain.document.model.Run",
              "id": "run-001",
              "text": "제목",
              "format": {
                "fontFamily": "SERIF",
                "fontSize": 32,
                "bold": true,
                "italic": false,
                "underline": false,
                "color": -16777216
              }
            }
          ]
        },
        {
          "id": "para-002",
          "format": {
            "alignment": "LEFT",
            "leftIndent": 0,
            "rightIndent": 0,
            "firstLineIndent": 0,
            "lineSpacing": 1.5
          },
          "_elements": [
            {
              "type": "com.starpiece.docunote.domain.document.model.Run",
              "id": "run-002",
              "text": "본문 텍스트입니다. ",
              "format": {
                "fontFamily": "SANS_SERIF",
                "fontSize": 22,
                "bold": false,
                "italic": false,
                "underline": false,
                "color": -16777216
              }
            },
            {
              "type": "com.starpiece.docunote.domain.document.model.Run",
              "id": "run-003",
              "text": "강조된 텍스트",
              "format": {
                "fontFamily": "SANS_SERIF",
                "fontSize": 22,
                "bold": true,
                "italic": false,
                "underline": false,
                "color": -16777216
              }
            }
          ]
        }
      ]
    }
  ]
}
```

### 5.3 파일 명명 규칙

**MVP Phase 1**:
- 확장자: `.json`
- 형식: `document_YYYYMMDD_HHmmss.json` (LocalFileManager.generateDefaultFileName())
- SAF: `docunote_YYYYMMDD_HHmmss.json` (EditorActivity.generateDefaultFileName())
- 예시: `document_20251007_143000.json`, `docunote_20251014_153000.json`

**Phase 2** (.docx 지원 시):
- 확장자: `.docx`
- 형식: 사용자 지정 파일명 가능
- 예시: `My Document.docx`

---

## 6. Storage Access Framework (SAF) 통합

### 6.1 SAF 개요

**Storage Access Framework (SAF)** 는 Android의 표준 파일 선택 UI를 제공하는 프레임워크입니다.

**v0.2에서 구현된 기능**:
- CREATE_DOCUMENT: 파일 저장 다이얼로그
- OPEN_DOCUMENT: 파일 불러오기 다이얼로그
- ContentResolver를 통한 URI 기반 I/O

**장점**:
- 사용자가 저장 위치 선택 가능
- 권한 요청 불필요 (Android 11+ Scoped Storage 대응)
- 다른 앱과 파일 공유 가능
- 시스템 표준 UI 사용

### 6.2 EditorActivity 구현

**실제 구현** (`presentation/ui/EditorActivity.kt`):

```kotlin
class EditorActivity : AppCompatActivity(), EditorView {

    // SAF Launchers
    private val saveDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let { handleSaveResult(it) }
    }

    private val openDocumentLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { handleLoadResult(it) }
    }

    /**
     * 저장 다이얼로그 표시
     */
    fun saveDocument() {
        val defaultFileName = generateDefaultFileName()
        saveDocumentLauncher.launch(defaultFileName)
    }

    /**
     * 불러오기 다이얼로그 표시
     */
    fun loadDocument() {
        openDocumentLauncher.launch(arrayOf("application/json"))
    }

    /**
     * 저장 결과 처리
     */
    private fun handleSaveResult(uri: Uri) {
        progressDialog = showProgressDialog("문서를 저장하는 중...")

        lifecycleScope.launch {
            val result = viewModel.saveDocumentToUri(uri, applicationContext)

            hideProgressDialog(progressDialog)

            result.fold(
                onSuccess = {
                    showToast("문서가 저장되었습니다")
                },
                onFailure = { e ->
                    val errorMessage = when (e) {
                        is IllegalStateException -> "문서 저장 실패: 유효하지 않은 문서 구조"
                        is java.io.IOException -> "문서 저장 실패: 파일 쓰기 오류"
                        is SecurityException -> "파일 접근 권한이 없습니다"
                        else -> "문서 저장 실패: ${e.message}"
                    }
                    showToast(errorMessage)
                }
            )
        }
    }

    /**
     * 불러오기 결과 처리
     */
    private fun handleLoadResult(uri: Uri) {
        progressDialog = showProgressDialog("문서를 불러오는 중...")

        lifecycleScope.launch {
            val result = viewModel.loadDocumentFromUri(uri, applicationContext)

            hideProgressDialog(progressDialog)

            result.fold(
                onSuccess = { doc ->
                    showToast("문서를 불러왔습니다")
                    mainEditorView.invalidate()
                },
                onFailure = { e ->
                    val errorMessage = when (e) {
                        is java.io.FileNotFoundException -> "파일을 찾을 수 없습니다"
                        is IllegalStateException -> "손상된 문서 파일입니다"
                        is java.io.IOException -> "문서 불러오기 실패: 파일 읽기 오류"
                        is SecurityException -> "파일 접근 권한이 없습니다"
                        else -> "문서 불러오기 실패: ${e.message}"
                    }
                    showToast(errorMessage)
                }
            )
        }
    }

    /**
     * 기본 파일명 생성 (SAF용)
     */
    private fun generateDefaultFileName(): String {
        val dateFormat = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
        val timestamp = dateFormat.format(Date())
        return "docunote_$timestamp.json"
    }
}
```

### 6.3 EditorViewModel URI 처리

**EditorViewModel에서 ContentResolver 사용**:

```kotlin
/**
 * SAF URI로 문서 저장
 */
suspend fun saveDocumentToUri(uri: Uri, context: Context): Result<Unit> {
    return withContext(Dispatchers.IO) {
        try {
            val document = _document ?: return@withContext Result.failure(
                IllegalStateException("No document to save")
            )

            if (!document.validate()) {
                return@withContext Result.failure(
                    IllegalStateException("Invalid document structure")
                )
            }

            val jsonData = serializer.serialize(document)

            context.contentResolver.openOutputStream(uri)?.use { output ->
                output.write(jsonData)
            } ?: return@withContext Result.failure(
                IOException("Failed to open output stream")
            )

            Result.success(Unit)

        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}

/**
 * SAF URI에서 문서 로드
 */
suspend fun loadDocumentFromUri(uri: Uri, context: Context): Result<Document> {
    return withContext(Dispatchers.IO) {
        try {
            val jsonData = context.contentResolver.openInputStream(uri)?.use { input ->
                input.readBytes()
            } ?: return@withContext Result.failure(
                FileNotFoundException("Failed to open input stream")
            )

            val document = serializer.deserialize(jsonData)

            if (!document.validate()) {
                return@withContext Result.failure(
                    IllegalStateException("Invalid document structure")
                )
            }

            _document = document
            incrementRenderVersion()

            Result.success(document)

        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
```

---

## 7. 시퀀스 다이어그램

### 7.1 문서 로드 플로우 (JSON)

```mermaid
sequenceDiagram
    participant U as User/UI
    participant R as LocalDocumentRepository
    participant F as LocalFileManager
    participant S as JsonDocumentSerializer
    participant FS as File System

    U->>R: loadDocument(path)
    activate R

    R->>F: fileExists(path)
    activate F
    F->>FS: File.exists()
    FS-->>F: true
    F-->>R: true
    deactivate F

    R->>F: readFile(path)
    activate F
    F->>FS: File.readBytes()
    FS-->>F: ByteArray (JSON data)
    F-->>R: ByteArray
    deactivate F

    R->>S: deserialize(data)
    activate S
    Note over S: Json.decodeFromString()<br/>JSON → Document
    S->>S: Create Document
    S->>S: Create Sections
    S->>S: Create Paragraphs
    S->>S: Create Runs
    S->>S: Restore parent references (Reflection)
    S-->>R: Document object
    deactivate S

    R->>R: document.validate()
    Note over R: 구조 검증

    R-->>U: Document
    deactivate R
```

**주요 단계**:
1. 파일 존재 확인
2. 파일 읽기 (바이트 배열)
3. JSON 역직렬화 (ByteArray → Document)
4. Reflection으로 부모 참조 복원
5. 문서 검증
6. Document 객체 반환

---

### 7.2 문서 저장 플로우 (SAF)

```mermaid
sequenceDiagram
    participant U as User
    participant EA as EditorActivity
    participant VM as EditorViewModel
    participant S as JsonDocumentSerializer
    participant CR as ContentResolver
    participant SAF as Storage Access Framework

    U->>EA: saveDocument() 버튼 클릭
    activate EA

    EA->>SAF: saveDocumentLauncher.launch(defaultFileName)
    activate SAF
    Note over SAF: 시스템 파일 선택 UI
    SAF-->>EA: Uri (사용자가 선택한 위치)
    deactivate SAF

    EA->>EA: handleSaveResult(uri)
    EA->>VM: saveDocumentToUri(uri, context)
    activate VM

    VM->>VM: document.validate()
    Note over VM: 저장 전 검증

    VM->>S: serialize(document)
    activate S
    Note over S: Json.encodeToString()<br/>Document → JSON
    S-->>VM: ByteArray (JSON data)
    deactivate S

    VM->>CR: openOutputStream(uri)
    activate CR
    CR-->>VM: OutputStream
    deactivate CR

    VM->>VM: outputStream.write(data)
    Note over VM: 파일 쓰기

    VM-->>EA: Result.success(Unit)
    deactivate VM

    EA->>EA: showToast("문서가 저장되었습니다")
    deactivate EA
```

**주요 단계**:
1. 사용자가 저장 버튼 클릭
2. SAF 다이얼로그 표시 (시스템 UI)
3. 사용자가 저장 위치 선택
4. Uri 반환
5. 문서 검증
6. JSON 직렬화
7. ContentResolver로 URI에 쓰기
8. 성공 토스트 표시

---

### 7.3 새 문서 생성 플로우

```mermaid
sequenceDiagram
    participant U as User/UI
    participant R as LocalDocumentRepository
    participant D as Document
    participant S as Section
    participant P as Paragraph
    participant RN as Run

    U->>R: createDocument()
    activate R

    R->>D: Document.createEmpty()
    activate D

    D->>D: new Document()
    D->>S: new Section()
    activate S
    S-->>D: section
    deactivate S

    D->>P: new Paragraph()
    activate P
    P-->>D: paragraph
    deactivate P

    D->>RN: new Run(text="", format=TextFormat())
    activate RN
    RN-->>D: run
    deactivate RN

    D->>P: paragraph.addElement(run)
    D->>S: section.addParagraph(paragraph)
    D->>D: document.addSection(section)

    Note over D: 기본 구조:<br/>Document → Section<br/>→ Paragraph → Run

    D-->>R: document
    deactivate D

    R-->>U: document
    deactivate R
```

**생성되는 기본 구조**:
```
Document (id: auto-generated)
└── Section (id: auto-generated, pageSettings: A4 기본값)
    └── Paragraph (id: auto-generated, format: 기본값)
        └── Run (id: auto-generated, text: "", format: TextFormat(fontSize=22, fontFamily=SANS_SERIF))
```

---

## 8. 에러 처리

### 8.1 예외 계층 구조

```kotlin
/**
 * 문서 관리 모듈 예외 기본 클래스
 */
sealed class DocumentException(message: String, cause: Throwable? = null) : Exception(message, cause)

class FileNotFoundException(message: String) : DocumentException(message)
class IOException(message: String, cause: Throwable? = null) : DocumentException(message, cause)
class InsufficientStorageException(message: String) : DocumentException(message)
class InvalidDocumentException(message: String, cause: Throwable? = null) : DocumentException(message, cause)
class SerializationException(message: String, cause: Throwable? = null) : DocumentException(message, cause)
class DeserializationException(message: String, cause: Throwable? = null) : DocumentException(message, cause)
```

### 8.2 에러 처리 전략

| 예외 타입 | 발생 상황 | 처리 방법 |
|----------|---------|---------|
| `FileNotFoundException` | 파일이 존재하지 않음 | UI에 "파일을 찾을 수 없습니다" 메시지 표시 |
| `IOException` | 파일 읽기/쓰기 실패 | UI에 "파일 저장/로드 실패" 메시지 표시, 재시도 옵션 제공 |
| `InsufficientStorageException` | 저장 공간 부족 | UI에 "저장 공간이 부족합니다" 경고 표시 |
| `InvalidDocumentException` | 손상된 문서 파일 | UI에 "문서가 손상되었습니다" 메시지 표시, 복구 불가능 |
| `SerializationException` | 직렬화 실패 (버그) | 로그 기록, UI에 "문서 저장 실패" 표시 |
| `DeserializationException` | 역직렬화 실패 (버그 또는 손상된 파일) | 로그 기록, UI에 "문서 로드 실패" 표시 |

### 8.3 에러 로깅

```kotlin
/**
 * 에러 로깅 유틸리티
 * MVP: 기본 로그만
 * Phase 2: Crash reporting (Firebase Crashlytics 등)
 */
object DocumentErrorLogger {

    private const val TAG = "DocumentManagement"

    fun logError(exception: DocumentException, context: String) {
        when (exception) {
            is FileNotFoundException -> {
                Log.w(TAG, "File not found in $context: ${exception.message}")
            }
            is IOException -> {
                Log.e(TAG, "IO error in $context: ${exception.message}", exception)
            }
            is InsufficientStorageException -> {
                Log.w(TAG, "Storage full in $context: ${exception.message}")
            }
            is InvalidDocumentException -> {
                Log.e(TAG, "Invalid document in $context: ${exception.message}", exception)
            }
            is SerializationException -> {
                Log.e(TAG, "Serialization failed in $context: ${exception.message}", exception)
            }
            is DeserializationException -> {
                Log.e(TAG, "Deserialization failed in $context: ${exception.message}", exception)
            }
        }
    }
}
```

---

## 9. MVP 제약사항 및 향후 확장

### 9.1 MVP Phase 1 제약사항

| 제약사항 | 설명 | 영향 |
|---------|------|------|
| **JSON 형식만 지원** | .docx 형식 미지원 | 다른 앱과 파일 공유 제한적 |
| **텍스트만 지원** | 손글씨, 이미지, 수식 없음 | 핵심 기능(손글씨) 테스트 불가 |
| **단일 문서만 관리** | 여러 문서 동시 편집 불가 | 문서 전환 시 재로드 필요 |
| **자동 저장 없음** | 수동 저장만 | 데이터 손실 위험 있음 |
| **메타데이터 없음** | 생성일, 수정일 등 없음 | 문서 관리 기능 제한적 |
| **버전 히스토리 없음** | Undo/Redo만 (메모리 내) | 이전 버전 복구 불가능 |

### 9.2 Phase 2 확장 계획

**Phase 2: .docx 기본 지원**

✅ **추가될 기능**:
1. **.docx ZIP 구조**
   - `document.xml`: 문서 구조
   - `styles.xml`: 스타일 정의 (Phase 2에서는 기본만)
   - `[Content_Types].xml`: MIME 타입 정의
   - `_rels/.rels`: 관계 정의

2. **DrawingElement 직렬화**
   - DrawingML 형식 지원
   - 손글씨 Stroke → DrawingML 변환
   - Vector 경로 데이터 저장

3. **기본 메타데이터**
   - `core.xml`: 제목, 작성자, 생성일, 수정일
   - `app.xml`: 애플리케이션 정보

4. **자동 저장**
   - 5분 간격 자동 저장
   - 임시 파일 사용 (충돌 방지)
   - 저장 실패 시 복구 메커니즘

**마이그레이션 전략**:
```kotlin
/**
 * Phase 1 JSON → Phase 2 .docx 변환
 */
interface DocumentMigrator {
    fun migrateJsonToDocx(jsonPath: String, docxPath: String)
}
```

### 9.3 Phase 3 완전한 .docx 호환성

**Phase 3: 모든 콘텐츠 타입 지원**

✅ **추가될 기능**:
1. **MathElement 직렬화**
   - Office Math XML 형식
   - LaTeX → OMML 변환

2. **ImageElement 직렬화**
   - 이미지 embedding (`word/media/` 디렉터리)
   - 이미지 관계 설정
   - 최적화된 이미지 포맷

3. **고급 스타일 지원**
   - `styles.xml` 완전 구현
   - 사용자 정의 스타일
   - 테마 지원 (`theme/theme1.xml`)

4. **버전 히스토리**
   - 버전 저장 (별도 파일 또는 DB)
   - 차이(diff) 계산
   - 버전 복구 기능

5. **여러 문서 동시 관리**
   - 다중 Document 객체 메모리 관리
   - 문서 간 전환 최적화

---

## 10. 의존성 (Gradle)

### 10.1 필수 의존성 (v0.2 실제 사용)

```kotlin
// build.gradle.kts (Module level)

dependencies {
    // Kotlin Coroutines (비동기 I/O)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Kotlinx Serialization (JSON 직렬화) - v0.2에서 Gson 대체
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.0")

    // UUID (Kotlin stdlib 포함)
    // 별도 의존성 불필요

    // 단위 테스트
    testImplementation("junit:junit:4.13.2")
    testImplementation("io.mockk:mockk:1.13.8")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")

    // Android 통합 테스트
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test:rules:1.5.0")
}

// Kotlinx Serialization 플러그인
plugins {
    kotlin("plugin.serialization") version "1.9.20"
}
```

### 10.2 Phase 2 의존성 (미래)

```kotlin
// Phase 2: .docx 지원 시 추가
dependencies {
    // Custom XML Parser (경량)
    implementation("org.simpleframework:simple-xml:2.7.1")

    // ZIP 압축/해제
    // Java built-in ZipOutputStream/ZipInputStream 사용 (별도 의존성 불필요)
}
```

---

## 11. 참고 자료

### 11.1 HLD 참조

- **HLD 0.11 섹션 3.2.1**: 문서 관리 모듈 개요
- **HLD 0.11 섹션 8.1.1**: DocumentRepository 인터페이스
- **HLD 0.11 섹션 8.1.10**: FileManager, DocumentSerializer 인터페이스
- **HLD 0.11 섹션 8.2.1**: 핵심 도메인 모델 (Document, Section, Paragraph, Run)

### 11.2 관련 문서

- **MVP 로드맵 v0.1**: Phase 1 범위 정의
- **레이아웃 모듈 LLD v0.1-MVP**: 좌표 시스템 및 EMU 단위
- **텍스트 편집 모듈 LLD 0.5**: Run 편집 로직

### 11.3 외부 표준

- **ISO/IEC 29500** (Office Open XML): .docx 표준 (Phase 2에서 참조)
- **JSON**: RFC 8259 (MVP에서 사용)
- **UUID**: RFC 4122 (문서 ID 생성)
- **Kotlinx Serialization**: https://kotlinlang.org/docs/serialization.html

### 11.4 Android 개발 가이드

- **Storage Access Framework**: https://developer.android.com/guide/topics/providers/document-provider
- **Scoped Storage**: Android 11+ 저장소 접근
- **ActivityResultContracts**: https://developer.android.com/training/basics/intents/result

---

## 12. 용어 정의

| 용어 | 정의 |
|------|------|
| **Document** | 전체 문서를 표현하는 최상위 엔티티 |
| **Section** | 페이지 설정 단위, 여러 Paragraph 포함 |
| **Paragraph** | 단락 단위, ParagraphElement 컬렉션 |
| **Run** | 동일한 서식을 가진 텍스트 조각 |
| **ParagraphElement** | 단락 내 요소의 공통 인터페이스 (Run, DrawingElement 등) |
| **FontFamily** | 폰트 패밀리 enum (SANS_SERIF, SERIF, MONOSPACE) |
| **EMU** | English Metric Unit, .docx 표준 좌표 단위 (1 inch = 914,400 EMU) |
| **Half-points** | 폰트 크기 단위 (22 half-points = 11pt) |
| **Serialization** | 객체 → 바이트 배열 변환 |
| **Deserialization** | 바이트 배열 → 객체 변환 |
| **SAF** | Storage Access Framework, Android 표준 파일 선택 UI |
| **Kotlinx Serialization** | Kotlin 네이티브 직렬화 라이브러리 |

---

## 부록 A: FontFamily enum 상세 (v0.2 추가)

### A.1 FontFamily 설계 근거

**타입 안전성**:
- String → enum으로 변경하여 컴파일 타임 검증
- 오타 방지: "Arial" vs "arial" vs "ARIAL" 같은 문제 제거
- IDE 자동완성 지원

**Android 표준 폰트 매핑**:
- SANS_SERIF → "sans-serif" (Android Typeface)
- SERIF → "serif"
- MONOSPACE → "monospace"

**역호환성**:
- FontFamilySerializer로 기존 JSON 문서 지원
- String 폰트 이름 자동 변환 ("Arial" → SANS_SERIF)

### A.2 FontFamily 사용 예시

```kotlin
// 1. TextFormat 생성
val format = TextFormat(
    fontFamily = FontFamily.SANS_SERIF,
    fontSize = 22,
    bold = true
)

// 2. Android Typeface 변환
val typeface = Typeface.create(
    format.fontFamily.toAndroidFontFamily(),
    if (format.bold) Typeface.BOLD else Typeface.NORMAL
)

// 3. UI 표시용 이름
val displayName = format.fontFamily.toDisplayName() // "고딕"

// 4. JSON 직렬화
val json = Json.encodeToString(format)
// {"fontFamily":"SANS_SERIF",...}

// 5. JSON 역직렬화 (기존 문서 호환)
val legacyJson = """{"fontFamily":"Arial",...}"""
val format = Json.decodeFromString<TextFormat>(legacyJson)
// format.fontFamily == FontFamily.SANS_SERIF
```

---

## 부록 B: Phase 2 .docx 마이그레이션 가이드

### B.1 마이그레이션 전략

**Phase 1 (JSON) → Phase 2 (.docx) 전환 시**:

1. **DocumentSerializer 인터페이스 유지**
   - `JsonDocumentSerializer` (MVP)
   - `DocxDocumentSerializer` (Phase 2 추가)

2. **사용자 선택 옵션 제공**
   - 설정에서 "파일 형식" 선택: JSON / .docx
   - 기본값: .docx (Phase 2부터)

3. **양방향 변환 지원**
   - JSON → .docx 변환기
   - .docx → JSON 변환기 (디버깅용)

### B.2 .docx 구조 개요

```
document.docx (ZIP 파일)
├── [Content_Types].xml          # MIME 타입 정의
├── _rels/
│   └── .rels                     # 관계 정의
├── word/
│   ├── document.xml              # 문서 본문 (Section, Paragraph, Run)
│   ├── styles.xml                # 스타일 정의
│   ├── _rels/
│   │   └── document.xml.rels     # 문서 내 관계 (이미지, 손글씨 등)
│   └── media/                    # 이미지 파일
│       ├── image1.png
│       └── ...
└── docProps/
    ├── core.xml                  # 메타데이터 (제목, 작성자 등)
    └── app.xml                   # 애플리케이션 정보
```

### B.3 마이그레이션 체크리스트

- [ ] `DocxDocumentSerializer` 클래스 구현
- [ ] `document.xml` 생성 로직
- [ ] `[Content_Types].xml`, `_rels/.rels` 생성
- [ ] ZIP 압축/해제 로직
- [ ] JSON → .docx 변환 유틸리티
- [ ] 사용자 설정 UI (파일 형식 선택)
- [ ] 기존 JSON 파일 마이그레이션 도구

---

**문서 종료**
