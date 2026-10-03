# Docunote 문서 관리 모듈 LLD - MVP Phase 1

## 문서 정보

**문서 번호**: DOC-LLD-DOCUMENT-MVP-001
**버전**: v0.1 (MVP Phase 1 간소화 버전)
**작성일**: 2025-10-07
**작성자**: design-architect (Claude)
**기준 문서**:
- HLD 0.11 (섹션 3.2.1, 8.1.1, 8.1.10, 8.2.1)
- MVP 로드맵 v0.1 (섹션 3.2.1)
- 레이아웃 모듈 LLD v0.1-MVP

---

## 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| 0.1 | 2025-10-07 | MVP Phase 1 초기 버전 작성 (JSON 기반 간소화) |

---

## 1. 모듈 개요

### 1.1 MVP 범위 정의

본 문서는 **MVP Phase 1 (최소 기능 프로토타입)** 에 필요한 문서 관리 모듈의 간소화된 설계를 다룹니다.

**MVP 철학**: "복잡한 .docx 형식보다 빠르게 동작하는 JSON 기반 프로토타입이 더 많은 것을 가르쳐준다"

#### 포함 기능 (MVP Phase 1)

✅ **핵심 문서 구조 (텍스트 전용)**
- Document → Section → Paragraph → Run 계층 구조
- 텍스트만 지원 (Run 요소만)
- 기본 텍스트 서식 (굵게, 기울임, 폰트 크기, 폰트 패밀리)
- 기본 단락 서식 (정렬, 들여쓰기)

✅ **JSON 직렬화/역직렬화**
- 단순하고 빠른 JSON 형식
- 사람이 읽을 수 있는 문서 구조
- 디버깅 용이성

✅ **기본 파일 I/O**
- Android External Storage 읽기/쓰기
- 단일 JSON 파일로 저장
- 파일 존재 여부 확인

✅ **DocumentRepository 기본 구현**
- 문서 생성, 로드, 저장
- 인메모리 Document 객체 관리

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

    class DocumentRepositoryImpl {
        -fileManager: FileManager
        -serializer: DocumentSerializer
        +createDocument(): Document
        +loadDocument(path: String): Document
        +saveDocument(document: Document, path: String)
        +deleteDocument(path: String)
    }

    %% File I/O Layer
    class FileManager {
        <<interface>>
        +readFile(path: String): ByteArray
        +writeFile(path: String, data: ByteArray)
        +deleteFile(path: String)
        +fileExists(path: String): Boolean
    }

    class FileManagerImpl {
        -context: Context
        +readFile(path: String): ByteArray
        +writeFile(path: String, data: ByteArray)
        +deleteFile(path: String)
        +fileExists(path: String): Boolean
    }

    %% Serialization Layer
    class DocumentSerializer {
        <<interface>>
        +serialize(document: Document): ByteArray
        +deserialize(data: ByteArray): Document
    }

    class JsonDocumentSerializer {
        -gson: Gson
        +serialize(document: Document): ByteArray
        +deserialize(data: ByteArray): Document
    }

    %% Domain Models
    class Document {
        +id: String
        -_sections: MutableList~Section~
        +sections: List~Section~
        +addSection(section: Section, index: Int)
        +removeSection(section: Section)
        +validate(): Boolean
    }

    class Section {
        +id: String
        +pageSettings: PageSettings
        -_paragraphs: MutableList~Paragraph~
        +paragraphs: List~Paragraph~
        +addParagraph(paragraph: Paragraph, index: Int)
        +removeParagraph(paragraph: Paragraph)
    }

    class Paragraph {
        +id: String
        +format: ParagraphFormat
        -_elements: MutableList~ParagraphElement~
        +elements: List~ParagraphElement~
        +runs: List~Run~
        +addElement(element: ParagraphElement, index: Int)
        +removeElement(element: ParagraphElement)
        +getText(): String
        +isEmpty(): Boolean
    }

    class ParagraphElement {
        <<interface>>
        +id: String
        +parentParagraph: Paragraph?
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
        +validate(): Boolean
    }

    class TextFormat {
        +fontFamily: String
        +fontSize: Int
        +bold: Boolean
        +italic: Boolean
        +underline: Boolean
        +color: Int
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
    }

    %% Relationships
    DocumentRepository <|.. DocumentRepositoryImpl
    FileManager <|.. FileManagerImpl
    DocumentSerializer <|.. JsonDocumentSerializer

    DocumentRepositoryImpl --> FileManager
    DocumentRepositoryImpl --> DocumentSerializer

    JsonDocumentSerializer --> Document

    Document "1" *-- "1..*" Section
    Section "1" *-- "1..*" Paragraph
    Paragraph "1" *-- "1..*" ParagraphElement
    ParagraphElement <|.. Run

    Run --> TextFormat
    Paragraph --> ParagraphFormat
    Section --> PageSettings
```

---

## 3. 도메인 모델 상세 설계

### 3.1 Document (문서)

**역할**: 전체 문서를 표현하는 최상위 엔티티

**MVP 간소화**:
- 메타데이터 제외 (생성일, 수정일, 작성자 등)
- 문서 검증 단순화
- Section 컬렉션만 관리

```kotlin
/**
 * 문서 최상위 엔티티
 * MVP: 텍스트 전용, 메타데이터 없음
 * Phase 2: .docx 표준 준수 (w:document)
 */
class Document(
    val id: String = UUID.randomUUID().toString(),
    private val _sections: MutableList<Section> = mutableListOf()
) {
    val sections: List<Section> get() = _sections.toList()

    /**
     * 섹션 추가
     * @param section 추가할 섹션
     * @param index 삽입 위치 (기본값: 마지막)
     */
    fun addSection(section: Section, index: Int = _sections.size) {
        _sections.add(index, section)
        section.parentDocument = this
    }

    /**
     * 섹션 삭제
     * @param section 삭제할 섹션
     */
    fun removeSection(section: Section) {
        _sections.remove(section)
        section.parentDocument = null
    }

    /**
     * 특정 인덱스의 섹션 가져오기
     */
    fun getSectionAt(index: Int): Section? {
        return _sections.getOrNull(index)
    }

    /**
     * 문서 검증 (최소한의 구조 확인)
     * MVP: 기본 검증만
     */
    fun validate(): Boolean {
        // 최소 1개 이상의 섹션 필요
        if (_sections.isEmpty()) return false

        // 모든 섹션이 유효해야 함
        return _sections.all { it.validate() }
    }

    /**
     * 빈 문서인지 확인
     */
    fun isEmpty(): Boolean {
        return _sections.isEmpty() || _sections.all { it.isEmpty() }
    }

    /**
     * 전체 텍스트 길이 (디버깅용)
     */
    fun getTotalTextLength(): Int {
        return _sections.sumOf { it.getTotalTextLength() }
    }
}
```

**설계 근거**:
- 불변성: `_sections`는 private mutable, `sections`는 읽기 전용 복사본 제공
- 양방향 참조: Section이 부모 Document를 참조할 수 있도록 설정
- 검증 책임: Document가 자신의 구조적 무결성을 보장

---

### 3.2 Section (섹션)

**역할**: 페이지 설정 단위, 여러 Paragraph를 포함

**MVP 간소화**:
- 페이지 설정만 (크기, 여백)
- 복잡한 레이아웃 속성 제외
- 단일 컬럼만 지원

```kotlin
/**
 * 섹션 엔티티
 * MVP: 기본 페이지 설정만
 * Phase 2: .docx w:sectPr (Section Properties) 준수
 */
class Section(
    val id: String = UUID.randomUUID().toString(),
    var pageSettings: PageSettings = PageSettings(),
    private val _paragraphs: MutableList<Paragraph> = mutableListOf()
) {
    var parentDocument: Document? = null
    val paragraphs: List<Paragraph> get() = _paragraphs.toList()

    /**
     * 단락 추가
     */
    fun addParagraph(paragraph: Paragraph, index: Int = _paragraphs.size) {
        _paragraphs.add(index, paragraph)
        paragraph.parentSection = this
    }

    /**
     * 단락 삭제
     */
    fun removeParagraph(paragraph: Paragraph) {
        _paragraphs.remove(paragraph)
        paragraph.parentSection = null
    }

    /**
     * 특정 인덱스의 단락 가져오기
     */
    fun getParagraphAt(index: Int): Paragraph? {
        return _paragraphs.getOrNull(index)
    }

    /**
     * 섹션 검증
     */
    fun validate(): Boolean {
        // 최소 1개 이상의 단락 필요
        if (_paragraphs.isEmpty()) return false

        return _paragraphs.all { it.validate() }
    }

    /**
     * 빈 섹션인지 확인
     */
    fun isEmpty(): Boolean {
        return _paragraphs.isEmpty() || _paragraphs.all { it.isEmpty() }
    }

    /**
     * 섹션 내 전체 텍스트 길이
     */
    fun getTotalTextLength(): Int {
        return _paragraphs.sumOf { it.getText().length }
    }
}

/**
 * 페이지 설정
 * MVP: A4 기본값만 사용
 * Phase 2: .docx w:pgSz, w:pgMar 준수
 */
data class PageSettings(
    val pageWidth: Int = 11906000,     // A4 가로 (EMU) - 210mm
    val pageHeight: Int = 16838000,    // A4 세로 (EMU) - 297mm
    val marginTop: Int = 1440000,      // 1인치 (EMU) - 25.4mm
    val marginBottom: Int = 1440000,   // 1인치 (EMU)
    val marginLeft: Int = 1440000,     // 1인치 (EMU)
    val marginRight: Int = 1440000,    // 1인치 (EMU)
    val orientation: PageOrientation = PageOrientation.PORTRAIT
) {
    /**
     * 콘텐츠 영역 너비 (여백 제외)
     */
    fun getContentWidth(): Int {
        return pageWidth - marginLeft - marginRight
    }

    /**
     * 콘텐츠 영역 높이 (여백 제외)
     */
    fun getContentHeight(): Int {
        return pageHeight - marginTop - marginBottom
    }
}

enum class PageOrientation {
    PORTRAIT,   // 세로 (MVP 기본값)
    LANDSCAPE   // 가로 (앱 UI는 가로지만 문서 페이지는 세로)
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

```kotlin
/**
 * 단락 엔티티
 * MVP: Run(텍스트)만 포함
 * Phase 2: DrawingElement 추가
 * Phase 3: MathElement, ImageElement 추가
 */
class Paragraph(
    val id: String = UUID.randomUUID().toString(),
    var format: ParagraphFormat = ParagraphFormat(),
    private val _elements: MutableList<ParagraphElement> = mutableListOf()
) {
    var parentSection: Section? = null
    val elements: List<ParagraphElement> get() = _elements.toList()

    /**
     * Run(텍스트) 목록 (읽기 전용)
     */
    val runs: List<Run> get() = elements.filterIsInstance<Run>()

    /**
     * 요소 추가
     */
    fun addElement(element: ParagraphElement, index: Int = _elements.size) {
        _elements.add(index, element)
        element.parentParagraph = this
    }

    /**
     * 요소 삭제
     */
    fun removeElement(element: ParagraphElement) {
        _elements.remove(element)
        element.parentParagraph = null
    }

    /**
     * 특정 인덱스의 Run 가져오기
     */
    fun getRunAt(index: Int): Run? {
        return runs.getOrNull(index)
    }

    /**
     * 단락의 전체 텍스트 반환 (Run들의 텍스트 결합)
     */
    fun getText(): String {
        return runs.joinToString("") { it.text }
    }

    /**
     * 단락이 비어있는지 확인
     */
    fun isEmpty(): Boolean {
        return _elements.isEmpty() || runs.all { it.text.isEmpty() }
    }

    /**
     * 단락 검증
     */
    fun validate(): Boolean {
        return _elements.all { it.validate() }
    }

    /**
     * 디버그용 문자열
     */
    override fun toString(): String {
        return "Paragraph(id=$id, text='${getText().take(30)}...', elementCount=${_elements.size})"
    }
}

/**
 * 단락 서식
 * MVP: 기본 정렬, 들여쓰기만
 * Phase 2: 테두리, 음영, 탭 정지 등 추가
 */
data class ParagraphFormat(
    val alignment: TextAlignment = TextAlignment.LEFT,
    val leftIndent: Int = 0,           // EMU 단위
    val rightIndent: Int = 0,          // EMU 단위
    val firstLineIndent: Int = 0,      // EMU 단위
    val lineSpacing: Float = 1.0f      // 배수 (1.0 = 100%, 1.5 = 150%)
)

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

```kotlin
/**
 * 단락 내 요소의 공통 인터페이스
 * MVP: Run만 구현
 * Phase 2: DrawingElement 추가
 * Phase 3: MathElement, ImageElement 추가
 */
sealed interface ParagraphElement {
    val id: String
    var parentParagraph: Paragraph?

    /**
     * 요소 검증
     */
    fun validate(): Boolean
}
```

**sealed interface 사용 이유**:
- 타입 안전성: when 표현식에서 모든 타입 처리 강제
- 확장성: Phase 2-3에서 새 타입 추가 용이
- 명시적 계층: Run, DrawingElement 등이 명확히 ParagraphElement의 하위 타입임을 표현

---

### 3.5 Run (텍스트 조각)

**역할**: 텍스트 조각과 서식 정보

**MVP 간소화**:
- 기본 텍스트 서식만 (폰트, 크기, 굵기, 기울임)
- 고급 서식 제외 (밑줄 스타일, 취소선, 위첨자/아래첨자 등)

```kotlin
/**
 * Run 엔티티 (텍스트 조각 + 서식)
 * MVP: 기본 서식만
 * Phase 2: .docx w:r (Run) 준수
 */
class Run(
    override val id: String = UUID.randomUUID().toString(),
    var text: String = "",
    var format: TextFormat = TextFormat()
) : ParagraphElement {
    override var parentParagraph: Paragraph? = null

    /**
     * 텍스트 삽입
     * @param offset 삽입 위치 (0-based)
     * @param newText 삽입할 텍스트
     */
    fun insertText(offset: Int, newText: String) {
        require(offset in 0..text.length) { "Invalid offset: $offset" }
        text = text.substring(0, offset) + newText + text.substring(offset)
    }

    /**
     * 텍스트 삭제
     * @param start 시작 위치 (inclusive)
     * @param end 종료 위치 (exclusive)
     */
    fun deleteText(start: Int, end: Int) {
        require(start >= 0 && end <= text.length && start < end) {
            "Invalid range: start=$start, end=$end"
        }
        text = text.removeRange(start, end)
    }

    /**
     * Run 분할 (서식 변경 시 사용)
     * @param offset 분할 위치
     * @return 분할된 뒤쪽 Run (앞쪽은 this 유지)
     */
    fun split(offset: Int): Run {
        require(offset in 1 until text.length) { "Invalid split offset: $offset" }

        val newRun = Run(
            text = text.substring(offset),
            format = format.copy()  // 서식 복사
        )
        text = text.substring(0, offset)
        return newRun
    }

    /**
     * Run 병합 (연속된 동일 서식 Run 합치기)
     * @param other 병합할 Run
     * @return 병합 성공 여부
     */
    fun canMergeWith(other: Run): Boolean {
        return format == other.format
    }

    fun mergeWith(other: Run) {
        require(canMergeWith(other)) { "Cannot merge runs with different formats" }
        text += other.text
    }

    override fun validate(): Boolean {
        // MVP: Run은 항상 유효 (빈 텍스트도 허용)
        return true
    }

    override fun toString(): String {
        return "Run(id=$id, text='${text.take(20)}...', format=$format)"
    }
}

/**
 * 텍스트 서식
 * MVP: 기본 서식만
 * Phase 2: 고급 서식 추가 (.docx w:rPr)
 */
data class TextFormat(
    val fontFamily: String = "Arial",       // 폰트 패밀리
    val fontSize: Int = 220,                // 폰트 크기 (Half-points: 220 = 11pt)
    val bold: Boolean = false,              // 굵게
    val italic: Boolean = false,            // 기울임
    val underline: Boolean = false,         // 밑줄
    val color: Int = 0xFF000000.toInt()     // ARGB 색상 (검정 기본값)
) {
    /**
     * 포인트 단위로 폰트 크기 가져오기 (UI 표시용)
     */
    fun getFontSizeInPoints(): Float {
        return fontSize / 2.0f
    }

    /**
     * 포인트 단위로 폰트 크기 설정
     */
    fun withFontSizeInPoints(points: Float): TextFormat {
        return copy(fontSize = (points * 2).toInt())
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

```kotlin
/**
 * 문서 저장소 인터페이스
 * MVP: 기본 CRUD만
 * Phase 2: 메타데이터, 목록 조회 추가
 */
interface DocumentRepository {
    /**
     * 새 문서 생성
     * @return 빈 Document 객체 (기본 Section, Paragraph, Run 포함)
     */
    suspend fun createDocument(): Document

    /**
     * 파일에서 문서 로드
     * @param path 문서 파일 경로 (절대 경로)
     * @return 로드된 Document 객체
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws InvalidDocumentException 파일 형식이 올바르지 않은 경우
     */
    suspend fun loadDocument(path: String): Document

    /**
     * 문서를 파일로 저장
     * @param document 저장할 Document 객체
     * @param path 저장 경로 (절대 경로)
     * @throws IOException 저장 실패 시
     * @throws InsufficientStorageException 저장 공간 부족 시
     */
    suspend fun saveDocument(document: Document, path: String)

    /**
     * 문서 파일 삭제
     * @param path 삭제할 파일 경로
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     */
    suspend fun deleteDocument(path: String)
}
```

---

### 4.2 DocumentRepositoryImpl (구현)

**역할**: DocumentRepository의 구체적인 구현

```kotlin
/**
 * DocumentRepository 구현
 * MVP: JSON 기반 단순 구현
 * Phase 2: .docx 형식 지원 추가
 */
class DocumentRepositoryImpl(
    private val fileManager: FileManager,
    private val serializer: DocumentSerializer
) : DocumentRepository {

    override suspend fun createDocument(): Document {
        // 기본 구조 생성: Document → Section → Paragraph → Run
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "")  // 빈 Run

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        return document
    }

    override suspend fun loadDocument(path: String): Document {
        return withContext(Dispatchers.IO) {
            try {
                // 1. 파일 존재 확인
                if (!fileManager.fileExists(path)) {
                    throw FileNotFoundException("Document not found: $path")
                }

                // 2. 파일 읽기
                val data = fileManager.readFile(path)

                // 3. 역직렬화
                val document = serializer.deserialize(data)

                // 4. 검증
                if (!document.validate()) {
                    throw InvalidDocumentException("Document validation failed: $path")
                }

                document
            } catch (e: Exception) {
                when (e) {
                    is FileNotFoundException,
                    is InvalidDocumentException -> throw e
                    else -> throw IOException("Failed to load document: $path", e)
                }
            }
        }
    }

    override suspend fun saveDocument(document: Document, path: String) {
        return withContext(Dispatchers.IO) {
            try {
                // 1. 문서 검증
                if (!document.validate()) {
                    throw InvalidDocumentException("Cannot save invalid document")
                }

                // 2. 직렬화
                val data = serializer.serialize(document)

                // 3. 파일 쓰기
                fileManager.writeFile(path, data)

            } catch (e: Exception) {
                when (e) {
                    is InvalidDocumentException,
                    is InsufficientStorageException -> throw e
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
                    is FileNotFoundException -> throw e
                    else -> throw IOException("Failed to delete document: $path", e)
                }
            }
        }
    }
}
```

---

### 4.3 FileManager (인터페이스)

**역할**: 파일 시스템 기본 I/O 추상화

```kotlin
/**
 * 파일 시스템 기본 I/O 인터페이스
 * MVP: 기본 읽기/쓰기만
 * Phase 2: 디렉터리 조회, 파일 목록 등 추가
 */
interface FileManager {
    /**
     * 파일 읽기
     * @param path 파일 경로 (절대 경로)
     * @return 파일 내용 (바이트 배열)
     * @throws FileNotFoundException 파일이 존재하지 않는 경우
     * @throws IOException 읽기 실패 시
     */
    suspend fun readFile(path: String): ByteArray

    /**
     * 파일 쓰기
     * @param path 저장 경로 (절대 경로)
     * @param data 저장할 데이터
     * @throws IOException 쓰기 실패 시
     * @throws InsufficientStorageException 저장 공간 부족 시
     */
    suspend fun writeFile(path: String, data: ByteArray)

    /**
     * 파일 삭제
     * @param path 삭제할 파일 경로
     * @throws IOException 삭제 실패 시
     */
    suspend fun deleteFile(path: String)

    /**
     * 파일 존재 여부 확인
     * @param path 확인할 파일 경로
     * @return 파일 존재 여부
     */
    suspend fun fileExists(path: String): Boolean
}
```

---

### 4.4 FileManagerImpl (구현)

**역할**: Android Storage API를 사용한 파일 I/O

**MVP 간소화**:
- External Storage만 사용
- 파일 브라우징 UI 제외
- 단순 절대 경로 사용

```kotlin
/**
 * FileManager 구현 (Android External Storage)
 * MVP: 단순 파일 I/O만
 * Phase 2: Storage Access Framework, Scoped Storage 지원
 */
class FileManagerImpl(
    private val context: Context
) : FileManager {

    private val baseDir: File by lazy {
        // External Storage의 Documents 디렉터리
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

            // 디렉터리 생성
            file.parentFile?.let { parent ->
                if (!parent.exists()) {
                    parent.mkdirs()
                }
            }

            // 저장 공간 확인
            val availableSpace = file.parentFile?.usableSpace ?: 0L
            if (availableSpace < data.size) {
                throw InsufficientStorageException(
                    "Not enough storage space. Required: ${data.size}, Available: $availableSpace"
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
            File(path).exists()
        }
    }

    /**
     * 기본 저장 디렉터리 경로 가져오기 (UI에서 사용)
     */
    fun getDefaultDirectory(): String {
        return baseDir.absolutePath
    }

    /**
     * 기본 파일 이름 생성 (새 문서용)
     */
    fun generateDefaultFileName(): String {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault())
            .format(Date())
        return "document_$timestamp.json"
    }

    /**
     * 절대 경로 생성 (파일 이름 → 전체 경로)
     */
    fun getAbsolutePath(fileName: String): String {
        return File(baseDir, fileName).absolutePath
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
 * MVP: JSON 형식만
 * Phase 2: .docx 형식 추가
 */
interface DocumentSerializer {
    /**
     * Document를 바이트 배열로 직렬화
     * @param document 직렬화할 Document 객체
     * @return 직렬화된 데이터
     * @throws SerializationException 직렬화 실패 시
     */
    fun serialize(document: Document): ByteArray

    /**
     * 바이트 배열을 Document로 역직렬화
     * @param data 직렬화된 데이터
     * @return Document 객체
     * @throws DeserializationException 역직렬화 실패 시
     */
    fun deserialize(data: ByteArray): Document
}
```

---

### 4.6 JsonDocumentSerializer (구현)

**역할**: JSON 형식으로 직렬화/역직렬화

**MVP 간소화**:
- Gson 라이브러리 사용
- 단순 JSON 구조
- 사람이 읽을 수 있는 형식 (pretty print)

```kotlin
/**
 * JSON 기반 Document 직렬화기
 * MVP: 단순 JSON 형식
 * Phase 2: .docx ZIP + XML 구조로 대체
 */
class JsonDocumentSerializer : DocumentSerializer {

    private val gson: Gson by lazy {
        GsonBuilder()
            .setPrettyPrinting()  // 가독성을 위한 포맷팅
            .registerTypeAdapter(Document::class.java, DocumentTypeAdapter())
            .registerTypeAdapter(Section::class.java, SectionTypeAdapter())
            .registerTypeAdapter(Paragraph::class.java, ParagraphTypeAdapter())
            .registerTypeAdapter(Run::class.java, RunTypeAdapter())
            .create()
    }

    override fun serialize(document: Document): ByteArray {
        return try {
            val json = gson.toJson(document)
            json.toByteArray(Charsets.UTF_8)
        } catch (e: Exception) {
            throw SerializationException("Failed to serialize document", e)
        }
    }

    override fun deserialize(data: ByteArray): Document {
        return try {
            val json = String(data, Charsets.UTF_8)
            gson.fromJson(json, Document::class.java)
        } catch (e: Exception) {
            throw DeserializationException("Failed to deserialize document", e)
        }
    }
}

/**
 * Document용 Gson TypeAdapter
 * 양방향 참조 처리 및 순환 참조 방지
 */
private class DocumentTypeAdapter : JsonSerializer<Document>, JsonDeserializer<Document> {

    override fun serialize(src: Document, typeOfSrc: Type, context: JsonSerializationContext): JsonElement {
        val json = JsonObject()
        json.addProperty("id", src.id)

        val sectionsArray = JsonArray()
        src.sections.forEach { section ->
            sectionsArray.add(context.serialize(section))
        }
        json.add("sections", sectionsArray)

        return json
    }

    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Document {
        val obj = json.asJsonObject
        val document = Document(id = obj.get("id").asString)

        val sectionsArray = obj.getAsJsonArray("sections")
        sectionsArray.forEach { sectionElement ->
            val section = context.deserialize<Section>(sectionElement, Section::class.java)
            document.addSection(section)
        }

        return document
    }
}

/**
 * Section용 Gson TypeAdapter
 */
private class SectionTypeAdapter : JsonSerializer<Section>, JsonDeserializer<Section> {

    override fun serialize(src: Section, typeOfSrc: Type, context: JsonSerializationContext): JsonElement {
        val json = JsonObject()
        json.addProperty("id", src.id)
        json.add("pageSettings", context.serialize(src.pageSettings))

        val paragraphsArray = JsonArray()
        src.paragraphs.forEach { paragraph ->
            paragraphsArray.add(context.serialize(paragraph))
        }
        json.add("paragraphs", paragraphsArray)

        return json
    }

    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Section {
        val obj = json.asJsonObject
        val section = Section(
            id = obj.get("id").asString,
            pageSettings = context.deserialize(obj.get("pageSettings"), PageSettings::class.java)
        )

        val paragraphsArray = obj.getAsJsonArray("paragraphs")
        paragraphsArray.forEach { paragraphElement ->
            val paragraph = context.deserialize<Paragraph>(paragraphElement, Paragraph::class.java)
            section.addParagraph(paragraph)
        }

        return section
    }
}

/**
 * Paragraph용 Gson TypeAdapter
 */
private class ParagraphTypeAdapter : JsonSerializer<Paragraph>, JsonDeserializer<Paragraph> {

    override fun serialize(src: Paragraph, typeOfSrc: Type, context: JsonSerializationContext): JsonElement {
        val json = JsonObject()
        json.addProperty("id", src.id)
        json.add("format", context.serialize(src.format))

        val elementsArray = JsonArray()
        src.elements.forEach { element ->
            val elementJson = JsonObject()
            elementJson.addProperty("type", "Run")  // MVP: Run만 지원
            elementJson.add("data", context.serialize(element))
            elementsArray.add(elementJson)
        }
        json.add("elements", elementsArray)

        return json
    }

    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Paragraph {
        val obj = json.asJsonObject
        val paragraph = Paragraph(
            id = obj.get("id").asString,
            format = context.deserialize(obj.get("format"), ParagraphFormat::class.java)
        )

        val elementsArray = obj.getAsJsonArray("elements")
        elementsArray.forEach { elementElement ->
            val elementObj = elementElement.asJsonObject
            val type = elementObj.get("type").asString

            when (type) {
                "Run" -> {
                    val run = context.deserialize<Run>(elementObj.get("data"), Run::class.java)
                    paragraph.addElement(run)
                }
                // Phase 2: "Drawing", Phase 3: "Math", "Image" 타입 추가
                else -> throw DeserializationException("Unknown element type: $type")
            }
        }

        return paragraph
    }
}

/**
 * Run용 Gson TypeAdapter
 */
private class RunTypeAdapter : JsonSerializer<Run>, JsonDeserializer<Run> {

    override fun serialize(src: Run, typeOfSrc: Type, context: JsonSerializationContext): JsonElement {
        val json = JsonObject()
        json.addProperty("id", src.id)
        json.addProperty("text", src.text)
        json.add("format", context.serialize(src.format))
        return json
    }

    override fun deserialize(json: JsonElement, typeOfT: Type, context: JsonDeserializationContext): Run {
        val obj = json.asJsonObject
        return Run(
            id = obj.get("id").asString,
            text = obj.get("text").asString,
            format = context.deserialize(obj.get("format"), TextFormat::class.java)
        )
    }
}
```

---

## 5. JSON 데이터 구조

### 5.1 JSON Schema

**MVP Phase 1의 JSON 형식 정의**:

```json
{
  "document": {
    "id": "uuid-string",
    "sections": [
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
        "paragraphs": [
          {
            "id": "uuid-string",
            "format": {
              "alignment": "LEFT",
              "leftIndent": 0,
              "rightIndent": 0,
              "firstLineIndent": 0,
              "lineSpacing": 1.0
            },
            "elements": [
              {
                "type": "Run",
                "data": {
                  "id": "uuid-string",
                  "text": "Hello, World!",
                  "format": {
                    "fontFamily": "Arial",
                    "fontSize": 220,
                    "bold": false,
                    "italic": false,
                    "underline": false,
                    "color": -16777216
                  }
                }
              }
            ]
          }
        ]
      }
    ]
  }
}
```

### 5.2 예시 문서

**간단한 텍스트 문서**:

```json
{
  "document": {
    "id": "doc-001",
    "sections": [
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
        "paragraphs": [
          {
            "id": "para-001",
            "format": {
              "alignment": "CENTER",
              "leftIndent": 0,
              "rightIndent": 0,
              "firstLineIndent": 0,
              "lineSpacing": 1.0
            },
            "elements": [
              {
                "type": "Run",
                "data": {
                  "id": "run-001",
                  "text": "제목",
                  "format": {
                    "fontFamily": "Arial",
                    "fontSize": 320,
                    "bold": true,
                    "italic": false,
                    "underline": false,
                    "color": -16777216
                  }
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
            "elements": [
              {
                "type": "Run",
                "data": {
                  "id": "run-002",
                  "text": "본문 텍스트입니다. ",
                  "format": {
                    "fontFamily": "Arial",
                    "fontSize": 220,
                    "bold": false,
                    "italic": false,
                    "underline": false,
                    "color": -16777216
                  }
                }
              },
              {
                "type": "Run",
                "data": {
                  "id": "run-003",
                  "text": "강조된 텍스트",
                  "format": {
                    "fontFamily": "Arial",
                    "fontSize": 220,
                    "bold": true,
                    "italic": false,
                    "underline": false,
                    "color": -16777216
                  }
                }
              },
              {
                "type": "Run",
                "data": {
                  "id": "run-004",
                  "text": "입니다.",
                  "format": {
                    "fontFamily": "Arial",
                    "fontSize": 220,
                    "bold": false,
                    "italic": false,
                    "underline": false,
                    "color": -16777216
                  }
                }
              }
            ]
          }
        ]
      }
    ]
  }
}
```

### 5.3 파일 명명 규칙

**MVP Phase 1**:
- 확장자: `.json`
- 형식: `document_YYYYMMDD_HHmmss.json`
- 예시: `document_20251007_143000.json`

**Phase 2** (.docx 지원 시):
- 확장자: `.docx`
- 형식: 사용자 지정 파일명 가능
- 예시: `My Document.docx`

---

## 6. 시퀀스 다이어그램

### 6.1 문서 로드 플로우 (JSON)

```mermaid
sequenceDiagram
    participant U as User/UI
    participant R as DocumentRepository
    participant F as FileManager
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
    Note over S: Gson.fromJson()<br/>JSON → Document
    S->>S: Create Document
    S->>S: Create Sections
    S->>S: Create Paragraphs
    S->>S: Create Runs
    S->>S: Set parent references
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
4. 양방향 참조 설정 (parent references)
5. 문서 검증
6. Document 객체 반환

---

### 6.2 문서 저장 플로우 (JSON)

```mermaid
sequenceDiagram
    participant U as User/UI
    participant R as DocumentRepository
    participant S as JsonDocumentSerializer
    participant F as FileManager
    participant FS as File System

    U->>R: saveDocument(document, path)
    activate R

    R->>R: document.validate()
    Note over R: 저장 전 검증

    R->>S: serialize(document)
    activate S
    Note over S: Gson.toJson()<br/>Document → JSON
    S->>S: Serialize Document
    S->>S: Serialize Sections
    S->>S: Serialize Paragraphs
    S->>S: Serialize Runs
    S-->>R: ByteArray (JSON data)
    deactivate S

    R->>F: writeFile(path, data)
    activate F
    F->>FS: Check available space
    FS-->>F: space available
    F->>FS: File.writeBytes(data)
    FS-->>F: success
    F-->>R: success
    deactivate F

    R-->>U: success
    deactivate R
```

**주요 단계**:
1. 문서 검증 (저장 전)
2. JSON 직렬화 (Document → ByteArray)
3. 저장 공간 확인
4. 파일 쓰기
5. 성공 반환

---

### 6.3 새 문서 생성 플로우

```mermaid
sequenceDiagram
    participant U as User/UI
    participant R as DocumentRepository
    participant D as Document
    participant S as Section
    participant P as Paragraph
    participant RN as Run

    U->>R: createDocument()
    activate R

    R->>D: new Document()
    activate D
    D-->>R: document
    deactivate D

    R->>S: new Section()
    activate S
    S-->>R: section
    deactivate S

    R->>P: new Paragraph()
    activate P
    P-->>R: paragraph
    deactivate P

    R->>RN: new Run(text="")
    activate RN
    RN-->>R: run
    deactivate RN

    R->>P: paragraph.addElement(run)
    R->>S: section.addParagraph(paragraph)
    R->>D: document.addSection(section)

    Note over R: 기본 구조:<br/>Document → Section<br/>→ Paragraph → Run

    R-->>U: document
    deactivate R
```

**생성되는 기본 구조**:
```
Document (id: auto-generated)
└── Section (id: auto-generated, pageSettings: A4 기본값)
    └── Paragraph (id: auto-generated, format: 기본값)
        └── Run (id: auto-generated, text: "", format: 기본값)
```

---

## 7. 에러 처리

### 7.1 예외 계층 구조

```kotlin
/**
 * 문서 관리 모듈 예외 기본 클래스
 */
sealed class DocumentException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * 파일을 찾을 수 없음
 */
class FileNotFoundException(message: String) : DocumentException(message)

/**
 * 파일 I/O 오류
 */
class IOException(message: String, cause: Throwable? = null) : DocumentException(message, cause)

/**
 * 저장 공간 부족
 */
class InsufficientStorageException(message: String) : DocumentException(message)

/**
 * 잘못된 문서 형식
 */
class InvalidDocumentException(message: String, cause: Throwable? = null) : DocumentException(message, cause)

/**
 * 직렬화 오류
 */
class SerializationException(message: String, cause: Throwable? = null) : DocumentException(message, cause)

/**
 * 역직렬화 오류
 */
class DeserializationException(message: String, cause: Throwable? = null) : DocumentException(message, cause)
```

### 7.2 에러 처리 전략

| 예외 타입 | 발생 상황 | 처리 방법 |
|----------|---------|---------|
| `FileNotFoundException` | 파일이 존재하지 않음 | UI에 "파일을 찾을 수 없습니다" 메시지 표시 |
| `IOException` | 파일 읽기/쓰기 실패 | UI에 "파일 저장/로드 실패" 메시지 표시, 재시도 옵션 제공 |
| `InsufficientStorageException` | 저장 공간 부족 | UI에 "저장 공간이 부족합니다" 경고 표시 |
| `InvalidDocumentException` | 손상된 문서 파일 | UI에 "문서가 손상되었습니다" 메시지 표시, 복구 불가능 |
| `SerializationException` | 직렬화 실패 (버그) | 로그 기록, UI에 "문서 저장 실패" 표시 |
| `DeserializationException` | 역직렬화 실패 (버그 또는 손상된 파일) | 로그 기록, UI에 "문서 로드 실패" 표시 |

### 7.3 에러 로깅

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

## 8. MVP 제약사항 및 향후 확장

### 8.1 MVP Phase 1 제약사항

| 제약사항 | 설명 | 영향 |
|---------|------|------|
| **JSON 형식만 지원** | .docx 형식 미지원 | 다른 앱과 파일 공유 불가능 |
| **텍스트만 지원** | 손글씨, 이미지, 수식 없음 | 핵심 기능(손글씨) 테스트 불가 |
| **단일 문서만 관리** | 여러 문서 동시 편집 불가 | 문서 전환 시 재로드 필요 |
| **자동 저장 없음** | 수동 저장만 | 데이터 손실 위험 있음 |
| **메타데이터 없음** | 생성일, 수정일 등 없음 | 문서 관리 기능 제한적 |
| **버전 히스토리 없음** | Undo/Redo만 (메모리 내) | 이전 버전 복구 불가능 |

### 8.2 Phase 2 확장 계획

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

### 8.3 Phase 3 완전한 .docx 호환성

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

## 9. 테스트 계획

### 9.1 단위 테스트 (Unit Tests)

**목표**: 70% 코드 커버리지

#### 9.1.1 Domain Model Tests

```kotlin
class DocumentTest {
    @Test
    fun `createDocument should have one section with one paragraph`() {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        assertEquals(1, document.sections.size)
        assertEquals(1, document.sections[0].paragraphs.size)
        assertEquals(1, document.sections[0].paragraphs[0].elements.size)
    }

    @Test
    fun `document validation should fail when empty`() {
        val document = Document()
        assertFalse(document.validate())
    }

    @Test
    fun `addSection should set parent reference`() {
        val document = Document()
        val section = Section()

        document.addSection(section)

        assertEquals(document, section.parentDocument)
    }

    @Test
    fun `removeSection should clear parent reference`() {
        val document = Document()
        val section = Section()

        document.addSection(section)
        document.removeSection(section)

        assertNull(section.parentDocument)
        assertEquals(0, document.sections.size)
    }
}

class RunTest {
    @Test
    fun `insertText should insert at correct position`() {
        val run = Run(text = "Hello World")
        run.insertText(5, ", Beautiful")

        assertEquals("Hello, Beautiful World", run.text)
    }

    @Test
    fun `deleteText should remove range correctly`() {
        val run = Run(text = "Hello, Beautiful World")
        run.deleteText(5, 17)  // ", Beautiful"

        assertEquals("Hello World", run.text)
    }

    @Test
    fun `split should create two runs with same format`() {
        val run1 = Run(
            text = "HelloWorld",
            format = TextFormat(bold = true)
        )

        val run2 = run1.split(5)

        assertEquals("Hello", run1.text)
        assertEquals("World", run2.text)
        assertEquals(run1.format, run2.format)
    }

    @Test
    fun `canMergeWith should return true for same format`() {
        val run1 = Run(text = "Hello", format = TextFormat(bold = true))
        val run2 = Run(text = " World", format = TextFormat(bold = true))

        assertTrue(run1.canMergeWith(run2))
    }

    @Test
    fun `canMergeWith should return false for different format`() {
        val run1 = Run(text = "Hello", format = TextFormat(bold = true))
        val run2 = Run(text = " World", format = TextFormat(bold = false))

        assertFalse(run1.canMergeWith(run2))
    }
}
```

#### 9.1.2 Repository Tests

```kotlin
class DocumentRepositoryTest {

    private lateinit var repository: DocumentRepository
    private lateinit var fileManager: FileManager
    private lateinit var serializer: DocumentSerializer

    @Before
    fun setup() {
        fileManager = mockk<FileManager>()
        serializer = mockk<DocumentSerializer>()
        repository = DocumentRepositoryImpl(fileManager, serializer)
    }

    @Test
    fun `createDocument should return valid document structure`() = runBlocking {
        val document = repository.createDocument()

        assertNotNull(document)
        assertTrue(document.validate())
        assertEquals(1, document.sections.size)
        assertEquals(1, document.sections[0].paragraphs.size)
        assertEquals(1, document.sections[0].paragraphs[0].elements.size)
    }

    @Test
    fun `loadDocument should throw FileNotFoundException when file not exists`() = runBlocking {
        val path = "/path/to/document.json"
        coEvery { fileManager.fileExists(path) } returns false

        assertThrows<FileNotFoundException> {
            repository.loadDocument(path)
        }
    }

    @Test
    fun `loadDocument should return document when file exists`() = runBlocking {
        val path = "/path/to/document.json"
        val jsonData = "{...}".toByteArray()
        val expectedDocument = Document()

        coEvery { fileManager.fileExists(path) } returns true
        coEvery { fileManager.readFile(path) } returns jsonData
        every { serializer.deserialize(jsonData) } returns expectedDocument

        val document = repository.loadDocument(path)

        assertEquals(expectedDocument, document)
        coVerify { fileManager.readFile(path) }
        verify { serializer.deserialize(jsonData) }
    }

    @Test
    fun `saveDocument should throw InvalidDocumentException when invalid`() = runBlocking {
        val document = Document()  // 빈 문서 (유효하지 않음)
        val path = "/path/to/document.json"

        assertThrows<InvalidDocumentException> {
            repository.saveDocument(document, path)
        }
    }

    @Test
    fun `saveDocument should write file when valid`() = runBlocking {
        val document = createValidDocument()
        val path = "/path/to/document.json"
        val jsonData = "{...}".toByteArray()

        every { serializer.serialize(document) } returns jsonData
        coEvery { fileManager.writeFile(path, jsonData) } just Runs

        repository.saveDocument(document, path)

        verify { serializer.serialize(document) }
        coVerify { fileManager.writeFile(path, jsonData) }
    }

    private fun createValidDocument(): Document {
        val document = Document()
        val section = Section()
        val paragraph = Paragraph()
        val run = Run(text = "Test")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        return document
    }
}
```

#### 9.1.3 Serialization Tests

```kotlin
class JsonDocumentSerializerTest {

    private val serializer = JsonDocumentSerializer()

    @Test
    fun `serialize and deserialize should preserve document structure`() {
        // Given: 원본 문서
        val originalDoc = createTestDocument()

        // When: 직렬화 → 역직렬화
        val json = serializer.serialize(originalDoc)
        val deserializedDoc = serializer.deserialize(json)

        // Then: 구조가 동일해야 함
        assertEquals(originalDoc.id, deserializedDoc.id)
        assertEquals(originalDoc.sections.size, deserializedDoc.sections.size)

        val originalSection = originalDoc.sections[0]
        val deserializedSection = deserializedDoc.sections[0]
        assertEquals(originalSection.id, deserializedSection.id)
        assertEquals(originalSection.paragraphs.size, deserializedSection.paragraphs.size)

        val originalPara = originalSection.paragraphs[0]
        val deserializedPara = deserializedSection.paragraphs[0]
        assertEquals(originalPara.getText(), deserializedPara.getText())
    }

    @Test
    fun `deserialize should restore parent references`() {
        val originalDoc = createTestDocument()

        val json = serializer.serialize(originalDoc)
        val deserializedDoc = serializer.deserialize(json)

        // Section → Document 참조
        val section = deserializedDoc.sections[0]
        assertEquals(deserializedDoc, section.parentDocument)

        // Paragraph → Section 참조
        val paragraph = section.paragraphs[0]
        assertEquals(section, paragraph.parentSection)

        // Run → Paragraph 참조
        val run = paragraph.runs[0]
        assertEquals(paragraph, run.parentParagraph)
    }

    @Test
    fun `serialize should produce valid JSON`() {
        val document = createTestDocument()

        val json = serializer.serialize(document)
        val jsonString = String(json, Charsets.UTF_8)

        // JSON 구조 검증
        assertTrue(jsonString.contains("\"id\""))
        assertTrue(jsonString.contains("\"sections\""))
        assertTrue(jsonString.contains("\"paragraphs\""))
        assertTrue(jsonString.contains("\"elements\""))
    }

    @Test
    fun `deserialize should throw DeserializationException for invalid JSON`() {
        val invalidJson = "{invalid json}".toByteArray()

        assertThrows<DeserializationException> {
            serializer.deserialize(invalidJson)
        }
    }

    private fun createTestDocument(): Document {
        val document = Document(id = "test-doc")
        val section = Section(id = "test-section")
        val paragraph = Paragraph(id = "test-para")
        val run = Run(id = "test-run", text = "Hello, World!")

        paragraph.addElement(run)
        section.addParagraph(paragraph)
        document.addSection(section)

        return document
    }
}
```

### 9.2 통합 테스트 (Integration Tests)

#### 9.2.1 End-to-End File I/O Test

```kotlin
@RunWith(AndroidJUnit4::class)
class DocumentFileIOIntegrationTest {

    @get:Rule
    val testRule = ActivityScenarioRule(TestActivity::class.java)

    private lateinit var repository: DocumentRepository
    private lateinit var testFilePath: String

    @Before
    fun setup() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fileManager = FileManagerImpl(context)
        val serializer = JsonDocumentSerializer()
        repository = DocumentRepositoryImpl(fileManager, serializer)

        testFilePath = File(context.getExternalFilesDir(null), "test_document.json").absolutePath
    }

    @After
    fun cleanup() {
        File(testFilePath).delete()
    }

    @Test
    fun `save and load document should preserve all data`() = runBlocking {
        // Given: 문서 생성
        val originalDoc = repository.createDocument()
        val section = originalDoc.sections[0]
        val paragraph = section.paragraphs[0]
        val run = paragraph.runs[0]

        run.text = "Integration Test Document"
        run.format = TextFormat(bold = true, fontSize = 240)

        // When: 저장
        repository.saveDocument(originalDoc, testFilePath)

        // When: 로드
        val loadedDoc = repository.loadDocument(testFilePath)

        // Then: 데이터 동일성 확인
        val loadedRun = loadedDoc.sections[0].paragraphs[0].runs[0]
        assertEquals("Integration Test Document", loadedRun.text)
        assertTrue(loadedRun.format.bold)
        assertEquals(240, loadedRun.format.fontSize)
    }

    @Test
    fun `save should create file on disk`() = runBlocking {
        val document = repository.createDocument()

        repository.saveDocument(document, testFilePath)

        assertTrue(File(testFilePath).exists())
        assertTrue(File(testFilePath).length() > 0)
    }
}
```

### 9.3 테스트 커버리지 목표

| 컴포넌트 | 목표 커버리지 | 우선순위 |
|---------|-------------|---------|
| Domain Models (Document, Section, Paragraph, Run) | 80% | 높음 |
| DocumentRepository | 75% | 높음 |
| DocumentSerializer | 70% | 높음 |
| FileManager | 60% | 중간 |
| Exception Handling | 90% | 높음 |

**전체 목표**: **70% 코드 커버리지**

---

## 10. 구현 체크리스트

### 10.1 Domain Models

- [ ] **Document 클래스**
  - [ ] `id`, `sections` 속성
  - [ ] `addSection()`, `removeSection()` 메서드
  - [ ] `validate()`, `isEmpty()` 메서드
  - [ ] 단위 테스트 (10개 이상)

- [ ] **Section 클래스**
  - [ ] `id`, `pageSettings`, `paragraphs` 속성
  - [ ] `addParagraph()`, `removeParagraph()` 메서드
  - [ ] 부모 참조 (`parentDocument`)
  - [ ] 단위 테스트

- [ ] **Paragraph 클래스**
  - [ ] `id`, `format`, `elements` 속성
  - [ ] `addElement()`, `removeElement()` 메서드
  - [ ] `getText()`, `isEmpty()` 메서드
  - [ ] 부모 참조 (`parentSection`)
  - [ ] 단위 테스트

- [ ] **ParagraphElement 인터페이스**
  - [ ] `id`, `parentParagraph` 속성
  - [ ] `validate()` 메서드

- [ ] **Run 클래스**
  - [ ] `text`, `format` 속성
  - [ ] `insertText()`, `deleteText()` 메서드
  - [ ] `split()`, `mergeWith()` 메서드
  - [ ] 단위 테스트 (15개 이상)

- [ ] **데이터 클래스**
  - [ ] `TextFormat`
  - [ ] `ParagraphFormat`
  - [ ] `PageSettings`
  - [ ] Enum 클래스 (`PageOrientation`, `TextAlignment`)

### 10.2 Repository & Persistence

- [ ] **DocumentRepository 인터페이스**
  - [ ] `createDocument()` 메서드
  - [ ] `loadDocument()` 메서드
  - [ ] `saveDocument()` 메서드
  - [ ] `deleteDocument()` 메서드

- [ ] **DocumentRepositoryImpl 클래스**
  - [ ] 생성자 의존성 주입 (`FileManager`, `DocumentSerializer`)
  - [ ] 모든 메서드 구현
  - [ ] 에러 처리 (예외 변환)
  - [ ] 단위 테스트 (MockK 사용)

- [ ] **FileManager 인터페이스**
  - [ ] `readFile()`, `writeFile()` 메서드
  - [ ] `deleteFile()`, `fileExists()` 메서드

- [ ] **FileManagerImpl 클래스**
  - [ ] Android Storage API 사용
  - [ ] 저장 공간 확인
  - [ ] 디렉터리 자동 생성
  - [ ] 통합 테스트 (Instrumented Test)

- [ ] **DocumentSerializer 인터페이스**
  - [ ] `serialize()`, `deserialize()` 메서드

- [ ] **JsonDocumentSerializer 클래스**
  - [ ] Gson TypeAdapter 구현
  - [ ] 양방향 참조 처리
  - [ ] Pretty-print JSON
  - [ ] 단위 테스트

### 10.3 에러 처리

- [ ] **예외 클래스 정의**
  - [ ] `DocumentException` (sealed class)
  - [ ] 구체적 예외 타입 6개
  - [ ] 예외 메시지 정의

- [ ] **에러 로깅**
  - [ ] `DocumentErrorLogger` 유틸리티
  - [ ] 로그 레벨 설정
  - [ ] 예외 타입별 로깅 전략

### 10.4 테스트

- [ ] **단위 테스트**
  - [ ] Domain Models: 30개 이상 테스트
  - [ ] Repository: 10개 이상 테스트
  - [ ] Serializer: 8개 이상 테스트
  - [ ] 70% 코드 커버리지 달성

- [ ] **통합 테스트**
  - [ ] E2E 파일 I/O 테스트 (3개)
  - [ ] 실제 파일 시스템 사용
  - [ ] Android Instrumented Test

### 10.5 문서화

- [ ] **코드 문서화**
  - [ ] KDoc 주석 (모든 public API)
  - [ ] 사용 예시 코드
  - [ ] 제약사항 명시

- [ ] **README 작성**
  - [ ] 모듈 개요
  - [ ] 사용법
  - [ ] Phase 2 마이그레이션 가이드

---

## 11. 의존성 (Gradle)

### 11.1 필수 의존성

```kotlin
// build.gradle.kts (Module level)

dependencies {
    // Kotlin Coroutines (비동기 I/O)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")

    // Gson (JSON 직렬화)
    implementation("com.google.code.gson:gson:2.10.1")

    // UUID (문서 ID 생성)
    // Kotlin stdlib에 포함되어 별도 의존성 불필요

    // 단위 테스트
    testImplementation("junit:junit:4.13.2")
    testImplementation("io.mockk:mockk:1.13.8")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")

    // Android 통합 테스트
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test:runner:1.5.2")
    androidTestImplementation("androidx.test:rules:1.5.0")
}
```

### 11.2 Phase 2 의존성 (미래)

```kotlin
// Phase 2: .docx 지원 시 추가
dependencies {
    // Apache POI (OOXML 처리) 또는 Custom XML Parser
    // implementation("org.apache.poi:poi-ooxml:5.2.3")  // Android에서는 크기 문제로 권장하지 않음

    // Custom XML Parser (경량)
    implementation("org.simpleframework:simple-xml:2.7.1")

    // ZIP 압축/해제
    // Java built-in ZipOutputStream/ZipInputStream 사용 (별도 의존성 불필요)
}
```

---

## 12. 참고 자료

### 12.1 HLD 참조

- **HLD 0.11 섹션 3.2.1**: 문서 관리 모듈 개요
- **HLD 0.11 섹션 8.1.1**: DocumentRepository 인터페이스
- **HLD 0.11 섹션 8.1.10**: FileManager, DocumentSerializer 인터페이스
- **HLD 0.11 섹션 8.2.1**: 핵심 도메인 모델 (Document, Section, Paragraph, Run)

### 12.2 관련 문서

- **MVP 로드맵 v0.1**: Phase 1 범위 정의
- **레이아웃 모듈 LLD v0.1-MVP**: 좌표 시스템 및 EMU 단위
- **텍스트 편집 모듈 LLD 0.5**: Run 편집 로직

### 12.3 외부 표준

- **ISO/IEC 29500** (Office Open XML): .docx 표준 (Phase 2에서 참조)
- **JSON**: RFC 8259 (MVP에서 사용)
- **UUID**: RFC 4122 (문서 ID 생성)

### 12.4 Android 개발 가이드

- **Storage Access Framework**: 파일 선택 UI (Phase 2)
- **Scoped Storage**: Android 11+ 저장소 접근 (Phase 3)

---

## 13. 용어 정의

| 용어 | 정의 |
|------|------|
| **Document** | 전체 문서를 표현하는 최상위 엔티티 |
| **Section** | 페이지 설정 단위, 여러 Paragraph 포함 |
| **Paragraph** | 단락 단위, ParagraphElement 컬렉션 |
| **Run** | 동일한 서식을 가진 텍스트 조각 |
| **ParagraphElement** | 단락 내 요소의 공통 인터페이스 (Run, DrawingElement 등) |
| **EMU** | English Metric Unit, .docx 표준 좌표 단위 (1 inch = 914,400 EMU) |
| **Half-points** | 폰트 크기 단위 (220 half-points = 11pt) |
| **Serialization** | 객체 → 바이트 배열 변환 |
| **Deserialization** | 바이트 배열 → 객체 변환 |

---

## 부록 A: Phase 2 .docx 마이그레이션 가이드

### A.1 마이그레이션 전략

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

### A.2 .docx 구조 개요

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

### A.3 마이그레이션 체크리스트

- [ ] `DocxDocumentSerializer` 클래스 구현
- [ ] `document.xml` 생성 로직
- [ ] `[Content_Types].xml`, `_rels/.rels` 생성
- [ ] ZIP 압축/해제 로직
- [ ] JSON → .docx 변환 유틸리티
- [ ] 사용자 설정 UI (파일 형식 선택)
- [ ] 기존 JSON 파일 마이그레이션 도구

---

## 부록 B: 디버깅 유틸리티

### B.1 Document 구조 출력

```kotlin
/**
 * 문서 구조를 트리 형태로 출력 (디버깅용)
 */
object DocumentDebugPrinter {

    fun printStructure(document: Document) {
        println("Document: ${document.id}")
        document.sections.forEachIndexed { sIndex, section ->
            println("  Section[$sIndex]: ${section.id}")
            println("    PageSettings: ${section.pageSettings}")
            section.paragraphs.forEachIndexed { pIndex, paragraph ->
                println("    Paragraph[$pIndex]: ${paragraph.id}")
                println("      Format: ${paragraph.format}")
                paragraph.elements.forEachIndexed { eIndex, element ->
                    when (element) {
                        is Run -> {
                            println("        Run[$eIndex]: '${element.text}' (${element.format})")
                        }
                    }
                }
            }
        }
    }

    fun printJson(document: Document, serializer: JsonDocumentSerializer) {
        val json = serializer.serialize(document)
        val jsonString = String(json, Charsets.UTF_8)
        println(jsonString)
    }
}
```

### B.2 파일 크기 분석

```kotlin
/**
 * 저장된 문서의 파일 크기 분석 (디버깅용)
 */
object DocumentSizeAnalyzer {

    fun analyzeFileSize(path: String) {
        val file = File(path)
        if (!file.exists()) {
            println("File not found: $path")
            return
        }

        val sizeBytes = file.length()
        val sizeKB = sizeBytes / 1024.0
        val sizeMB = sizeKB / 1024.0

        println("File: ${file.name}")
        println("Size: $sizeBytes bytes (${"%.2f".format(sizeKB)} KB, ${"%.2f".format(sizeMB)} MB)")
    }
}
```

---

**문서 종료**
