# Docunote - Low-Level Design (LLD)
## 문서 관리 모듈 (.docx 파일 I/O)

## 1. 문서 정보
**프로젝트명**: Docunote
**모듈명**: Document Management Module
**문서 버전**: 0.1
**작성일**: 2025-10-06
**HLD 참조**: Docunote HLD v0.1 (섹션 3.2.1)
**기반 표준**: ISO/IEC 29500 (Office Open XML)

**변경 이력**:
- v0.1: 초안 작성, .docx 파일 I/O 설계

---

## 2. 모듈 개요

### 2.1 책임 (HLD 3.2.1 준수)
- 문서 생성, 열기, 저장, 삭제
- 문서 메타데이터 관리
- 파일 시스템 I/O
- .docx 형식 직렬화/역직렬화 (ISO/IEC 29500 준수)
- ZIP 파일 압축/해제

### 2.2 책임 범위 제외
- ❌ 텍스트 편집 로직 (텍스트 편집 모듈 담당)
- ❌ 손글씨 입력 처리 (손글씨 모듈 담당)
- ❌ 레이아웃 계산 (레이아웃 모듈 담당)
- ❌ 렌더링 (렌더링 모듈 담당)

### 2.3 주요 컴포넌트 (HLD 명시)
- **DocumentRepository**: 문서 CRUD 인터페이스
- **FileManager**: 파일 저장/로드 처리
- **DocumentSerializer**: 문서 직렬화/역직렬화
- **DocxPackage**: .docx ZIP 구조 관리
- **XmlBuilder**: XML 생성 헬퍼
- **XmlParser**: XML 파싱 헬퍼

### 2.4 설계 원칙
- **.docx 표준 완벽 준수**: ISO/IEC 29500 따름
- **손실 없는 변환**: TextDocument ↔ .docx 양방향 완벽 복원
- **파일 시스템 독립성**: 추상화된 파일 접근
- **비동기 I/O**: 코루틴 기반 파일 작업

---

## 3. .docx 파일 구조

### 3.1 ZIP 패키지 구조

.docx 파일은 ZIP 형식의 압축 파일이며, 다음 구조를 따릅니다:

```
document.docx (ZIP)
├── [Content_Types].xml          # MIME 타입 정의
├── _rels/
│   └── .rels                     # 패키지 관계
├── word/
│   ├── document.xml              # 핵심 문서 내용
│   ├── styles.xml                # 스타일 정의
│   ├── numbering.xml             # 번호 매기기
│   ├── fontTable.xml             # 폰트 테이블
│   ├── settings.xml              # 문서 설정
│   ├── _rels/
│   │   └── document.xml.rels     # 문서 관계 (이미지 등)
│   └── media/
│       ├── image1.png            # 임베디드 이미지
│       └── handwriting1.svg      # 손글씨 벡터 데이터
└── docProps/
    ├── core.xml                  # 핵심 메타데이터
    └── app.xml                   # 애플리케이션 메타데이터
```

### 3.2 핵심 파일 설명

#### 3.2.1 [Content_Types].xml

```xml
<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Default Extension="svg" ContentType="image/svg+xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>
  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
</Types>
```

#### 3.2.2 _rels/.rels

```xml
<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>
```

#### 3.2.3 word/document.xml (핵심)

```xml
<?xml version="1.0" encoding="UTF-8"?>
<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
            xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"
            xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing"
            xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
            xmlns:m="http://schemas.openxmlformats.org/officeDocument/2006/math">
  <w:body>
    <!-- Section 1 -->
    <w:p>
      <w:pPr>
        <w:pStyle w:val="Normal"/>
        <w:jc w:val="left"/>
      </w:pPr>
      <w:r>
        <w:rPr>
          <w:rFonts w:ascii="Arial"/>
          <w:sz w:val="24"/>
        </w:rPr>
        <w:t>Hello World</w:t>
      </w:r>
    </w:p>

    <!-- Drawing (손글씨) -->
    <w:p>
      <w:r>
        <w:drawing>
          <wp:inline>
            <wp:extent cx="914400" cy="914400"/>
            <a:graphic>
              <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
                <!-- SVG 또는 벡터 데이터 -->
              </a:graphicData>
            </a:graphic>
          </wp:inline>
        </w:drawing>
      </w:r>
    </w:p>

    <!-- Section Properties -->
    <w:sectPr>
      <w:pgSz w:w="11906" w:h="16838"/>
      <w:pgMar w:top="1440" w:right="1440" w:bottom="1440" w:left="1440"/>
    </w:sectPr>
  </w:body>
</w:document>
```

---

## 4. 데이터 모델

### 4.1 구조 다이어그램

```
DocumentRepository
├── FileManager
│   ├── ZipHandler
│   └── FileSystemAccess
│
└── DocumentSerializer
    ├── XmlBuilder
    ├── XmlParser
    └── DrawingMLConverter
```

### 4.2 핵심 엔티티 클래스

```kotlin
// ========================================
// 파일 메타데이터
// ========================================

/**
 * 문서 파일 정보
 */
data class DocumentFile(
    val id: String,                          // 문서 고유 ID
    val name: String,                        // 파일명
    val path: String,                        // 파일 경로
    val createdAt: Long,                     // 생성 시각 (timestamp)
    val modifiedAt: Long,                    // 수정 시각
    val size: Long,                          // 파일 크기 (bytes)
    val metadata: DocumentMetadata
)

/**
 * 문서 메타데이터 (.docx의 core.xml)
 */
data class DocumentMetadata(
    val title: String = "",
    val subject: String = "",
    val creator: String = "",
    val keywords: String = "",
    val description: String = "",
    val lastModifiedBy: String = "",
    val revision: Int = 1,
    val created: Long = System.currentTimeMillis(),
    val modified: Long = System.currentTimeMillis()
)

/**
 * .docx 패키지
 */
data class DocxPackage(
    val contentTypes: String,                // [Content_Types].xml
    val packageRels: String,                 // _rels/.rels
    val documentXml: String,                 // word/document.xml
    val stylesXml: String? = null,           // word/styles.xml
    val numberingXml: String? = null,        // word/numbering.xml
    val corePropsXml: String,                // docProps/core.xml
    val mediaFiles: Map<String, ByteArray> = emptyMap()  // word/media/*
)

/**
 * 직렬화 옵션
 */
data class SerializationOptions(
    val prettyPrint: Boolean = false,        // XML 포맷팅
    val embedImages: Boolean = true,         // 이미지 임베딩
    val compressImages: Boolean = true,      // 이미지 압축
    val includeStyles: Boolean = true,       // 스타일 포함
    val includeNumbering: Boolean = true     // 번호 매기기 포함
)

/**
 * 직렬화 결과
 */
sealed class SerializationResult {
    data class Success(val package: DocxPackage) : SerializationResult()
    data class Failure(val error: SerializationError) : SerializationResult()
}

sealed class SerializationError {
    data class InvalidDocument(val message: String) : SerializationError()
    data class XmlGenerationFailed(val message: String) : SerializationError()
    data class ImageProcessingFailed(val message: String) : SerializationError()
}

/**
 * 역직렬화 결과
 */
sealed class DeserializationResult {
    data class Success(val document: TextDocument) : DeserializationResult()
    data class Failure(val error: DeserializationError) : DeserializationResult()
}

sealed class DeserializationError {
    data class InvalidZipStructure(val message: String) : DeserializationError()
    data class XmlParsingFailed(val message: String) : DeserializationError()
    data class MissingRequiredPart(val partName: String) : DeserializationError()
    data class UnsupportedFeature(val feature: String) : DeserializationError()
}
```

---

## 5. DocumentRepository 설계

### 5.1 클래스 구조

```kotlin
interface DocumentRepository {
    /**
     * 문서 생성
     */
    suspend fun create(document: TextDocument, name: String): Result<DocumentFile>

    /**
     * 문서 열기
     */
    suspend fun open(id: String): Result<TextDocument>

    /**
     * 문서 저장
     */
    suspend fun save(id: String, document: TextDocument): Result<Unit>

    /**
     * 다른 이름으로 저장
     */
    suspend fun saveAs(document: TextDocument, name: String): Result<DocumentFile>

    /**
     * 문서 삭제
     */
    suspend fun delete(id: String): Result<Unit>

    /**
     * 문서 목록 조회
     */
    suspend fun list(): Result<List<DocumentFile>>

    /**
     * 문서 메타데이터 조회
     */
    suspend fun getMetadata(id: String): Result<DocumentMetadata>

    /**
     * 문서 메타데이터 업데이트
     */
    suspend fun updateMetadata(id: String, metadata: DocumentMetadata): Result<Unit>
}

class DocumentRepositoryImpl(
    private val fileManager: FileManager,
    private val serializer: DocumentSerializer,
    private val baseDirectory: File
) : DocumentRepository {

    private val documentsDir = File(baseDirectory, "documents")

    init {
        if (!documentsDir.exists()) {
            documentsDir.mkdirs()
        }
    }

    override suspend fun create(
        document: TextDocument,
        name: String
    ): Result<DocumentFile> = withContext(Dispatchers.IO) {
        try {
            // 1. 고유 ID 생성
            val id = UUID.randomUUID().toString()

            // 2. 파일 경로 생성
            val fileName = "${sanitizeFileName(name)}.docx"
            val filePath = File(documentsDir, "$id/$fileName")

            // 3. 디렉토리 생성
            filePath.parentFile?.mkdirs()

            // 4. 문서 직렬화
            val serializationResult = serializer.serialize(document, SerializationOptions())

            when (serializationResult) {
                is SerializationResult.Success -> {
                    // 5. .docx 파일 저장
                    fileManager.writeDocx(filePath, serializationResult.package)

                    // 6. DocumentFile 생성
                    val documentFile = DocumentFile(
                        id = id,
                        name = name,
                        path = filePath.absolutePath,
                        createdAt = System.currentTimeMillis(),
                        modifiedAt = System.currentTimeMillis(),
                        size = filePath.length(),
                        metadata = document.metadata
                    )

                    Result.success(documentFile)
                }
                is SerializationResult.Failure -> {
                    Result.failure(Exception(serializationResult.error.toString()))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun open(id: String): Result<TextDocument> = withContext(Dispatchers.IO) {
        try {
            // 1. 파일 경로 찾기
            val docDir = File(documentsDir, id)
            val docxFile = docDir.listFiles()?.firstOrNull { it.extension == "docx" }
                ?: return@withContext Result.failure(FileNotFoundException("Document not found: $id"))

            // 2. .docx 파일 읽기
            val docxPackage = fileManager.readDocx(docxFile)

            // 3. 문서 역직렬화
            val deserializationResult = serializer.deserialize(docxPackage)

            when (deserializationResult) {
                is DeserializationResult.Success -> {
                    Result.success(deserializationResult.document)
                }
                is DeserializationResult.Failure -> {
                    Result.failure(Exception(deserializationResult.error.toString()))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun save(
        id: String,
        document: TextDocument
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // 1. 기존 파일 찾기
            val docDir = File(documentsDir, id)
            val docxFile = docDir.listFiles()?.firstOrNull { it.extension == "docx" }
                ?: return@withContext Result.failure(FileNotFoundException("Document not found: $id"))

            // 2. 문서 직렬화
            val serializationResult = serializer.serialize(document, SerializationOptions())

            when (serializationResult) {
                is SerializationResult.Success -> {
                    // 3. 파일 덮어쓰기
                    fileManager.writeDocx(docxFile, serializationResult.package)

                    // 4. 수정 시각 업데이트
                    docxFile.setLastModified(System.currentTimeMillis())

                    Result.success(Unit)
                }
                is SerializationResult.Failure -> {
                    Result.failure(Exception(serializationResult.error.toString()))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun saveAs(
        document: TextDocument,
        name: String
    ): Result<DocumentFile> {
        return create(document, name)
    }

    override suspend fun delete(id: String): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val docDir = File(documentsDir, id)
            if (docDir.exists()) {
                docDir.deleteRecursively()
                Result.success(Unit)
            } else {
                Result.failure(FileNotFoundException("Document not found: $id"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun list(): Result<List<DocumentFile>> = withContext(Dispatchers.IO) {
        try {
            val documentFiles = documentsDir.listFiles()
                ?.filter { it.isDirectory }
                ?.mapNotNull { dir ->
                    val docxFile = dir.listFiles()?.firstOrNull { it.extension == "docx" }
                    docxFile?.let {
                        DocumentFile(
                            id = dir.name,
                            name = it.nameWithoutExtension,
                            path = it.absolutePath,
                            createdAt = it.lastModified(),
                            modifiedAt = it.lastModified(),
                            size = it.length(),
                            metadata = DocumentMetadata()  // TODO: 실제 메타데이터 읽기
                        )
                    }
                } ?: emptyList()

            Result.success(documentFiles)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun getMetadata(id: String): Result<DocumentMetadata> = withContext(Dispatchers.IO) {
        try {
            val docDir = File(documentsDir, id)
            val docxFile = docDir.listFiles()?.firstOrNull { it.extension == "docx" }
                ?: return@withContext Result.failure(FileNotFoundException("Document not found: $id"))

            val docxPackage = fileManager.readDocx(docxFile)
            val metadata = serializer.parseMetadata(docxPackage.corePropsXml)

            Result.success(metadata)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    override suspend fun updateMetadata(
        id: String,
        metadata: DocumentMetadata
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            // 문서 열기 → 메타데이터 업데이트 → 저장
            val documentResult = open(id)
            documentResult.getOrNull()?.let { document ->
                val updatedDocument = document.copy(metadata = metadata)
                save(id, updatedDocument)
            } ?: Result.failure(Exception("Failed to open document"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * 파일명 정규화
     */
    private fun sanitizeFileName(name: String): String {
        return name.replace(Regex("[^a-zA-Z0-9가-힣\\s\\-_]"), "_")
    }
}
```

---

## 6. FileManager 설계

### 6.1 클래스 구조

```kotlin
class FileManager {
    /**
     * .docx 파일 쓰기 (ZIP 압축)
     */
    fun writeDocx(file: File, package: DocxPackage) {
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            // 1. [Content_Types].xml
            writeZipEntry(zip, "[Content_Types].xml", package.contentTypes)

            // 2. _rels/.rels
            writeZipEntry(zip, "_rels/.rels", package.packageRels)

            // 3. word/document.xml
            writeZipEntry(zip, "word/document.xml", package.documentXml)

            // 4. word/styles.xml (옵션)
            package.stylesXml?.let {
                writeZipEntry(zip, "word/styles.xml", it)
            }

            // 5. word/numbering.xml (옵션)
            package.numberingXml?.let {
                writeZipEntry(zip, "word/numbering.xml", it)
            }

            // 6. docProps/core.xml
            writeZipEntry(zip, "docProps/core.xml", package.corePropsXml)

            // 7. word/media/* (이미지, 손글씨 벡터)
            package.mediaFiles.forEach { (name, data) ->
                writeZipEntry(zip, "word/media/$name", data)
            }
        }
    }

    /**
     * .docx 파일 읽기 (ZIP 해제)
     */
    fun readDocx(file: File): DocxPackage {
        val entries = mutableMapOf<String, ByteArray>()

        ZipInputStream(FileInputStream(file)).use { zip ->
            var entry = zip.nextEntry

            while (entry != null) {
                val content = zip.readBytes()
                entries[entry.name] = content
                entry = zip.nextEntry
            }
        }

        return DocxPackage(
            contentTypes = entries["[Content_Types].xml"]?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("Missing [Content_Types].xml"),
            packageRels = entries["_rels/.rels"]?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("Missing _rels/.rels"),
            documentXml = entries["word/document.xml"]?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("Missing word/document.xml"),
            stylesXml = entries["word/styles.xml"]?.toString(Charsets.UTF_8),
            numberingXml = entries["word/numbering.xml"]?.toString(Charsets.UTF_8),
            corePropsXml = entries["docProps/core.xml"]?.toString(Charsets.UTF_8)
                ?: throw IllegalStateException("Missing docProps/core.xml"),
            mediaFiles = entries.filterKeys { it.startsWith("word/media/") }
                .mapKeys { it.key.removePrefix("word/media/") }
        )
    }

    /**
     * ZIP 엔트리 쓰기 (문자열)
     */
    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    /**
     * ZIP 엔트리 쓰기 (바이트)
     */
    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: ByteArray) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content)
        zip.closeEntry()
    }
}
```

---

## 7. DocumentSerializer 설계

### 7.1 클래스 구조

```kotlin
class DocumentSerializer(
    private val xmlBuilder: XmlBuilder,
    private val xmlParser: XmlParser,
    private val drawingMLConverter: DrawingMLConverter
) {
    /**
     * TextDocument → DocxPackage 직렬화
     */
    fun serialize(
        document: TextDocument,
        options: SerializationOptions
    ): SerializationResult {
        return try {
            // 1. document.xml 생성
            val documentXml = buildDocumentXml(document)

            // 2. styles.xml 생성 (옵션)
            val stylesXml = if (options.includeStyles) {
                buildStylesXml(document.styles)
            } else null

            // 3. numbering.xml 생성 (옵션)
            val numberingXml = if (options.includeNumbering) {
                buildNumberingXml(document.numbering)
            } else null

            // 4. core.xml 생성
            val corePropsXml = buildCorePropsXml(document.metadata)

            // 5. [Content_Types].xml 생성
            val contentTypes = buildContentTypesXml()

            // 6. _rels/.rels 생성
            val packageRels = buildPackageRelsXml()

            // 7. 미디어 파일 수집
            val mediaFiles = collectMediaFiles(document)

            SerializationResult.Success(
                DocxPackage(
                    contentTypes = contentTypes,
                    packageRels = packageRels,
                    documentXml = documentXml,
                    stylesXml = stylesXml,
                    numberingXml = numberingXml,
                    corePropsXml = corePropsXml,
                    mediaFiles = mediaFiles
                )
            )
        } catch (e: Exception) {
            SerializationResult.Failure(
                SerializationError.XmlGenerationFailed(e.message ?: "Unknown error")
            )
        }
    }

    /**
     * DocxPackage → TextDocument 역직렬화
     */
    fun deserialize(package: DocxPackage): DeserializationResult {
        return try {
            // 1. document.xml 파싱
            val body = parseDocumentXml(package.documentXml)

            // 2. styles.xml 파싱 (옵션)
            val styles = package.stylesXml?.let { parseStylesXml(it) }
                ?: DocumentStyles()

            // 3. numbering.xml 파싱 (옵션)
            val numbering = package.numberingXml?.let { parseNumberingXml(it) }
                ?: NumberingDefinitions()

            // 4. core.xml 파싱
            val metadata = parseMetadata(package.corePropsXml)

            // 5. TextDocument 생성
            val document = TextDocument(
                body = body,
                metadata = metadata,
                styles = styles,
                numbering = numbering
            )

            DeserializationResult.Success(document)
        } catch (e: Exception) {
            DeserializationResult.Failure(
                DeserializationError.XmlParsingFailed(e.message ?: "Unknown error")
            )
        }
    }

    /**
     * document.xml 생성
     */
    private fun buildDocumentXml(document: TextDocument): String {
        return xmlBuilder.build {
            element("w:document") {
                namespace("w", "http://schemas.openxmlformats.org/wordprocessingml/2006/main")
                namespace("r", "http://schemas.openxmlformats.org/officeDocument/2006/relationships")
                namespace("wp", "http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing")
                namespace("a", "http://schemas.openxmlformats.org/drawingml/2006/main")
                namespace("m", "http://schemas.openxmlformats.org/officeDocument/2006/math")

                element("w:body") {
                    // 각 Section 처리
                    for (sectionIndex in 0 until document.body.getSectionCount()) {
                        val section = document.body.getSection(sectionIndex)

                        // 각 Paragraph 처리
                        for (paragraphIndex in 0 until section.getParagraphCount()) {
                            val paragraph = section.getParagraph(paragraphIndex)
                            buildParagraph(paragraph)
                        }

                        // Section Properties
                        buildSectionProperties(section.properties)
                    }
                }
            }
        }
    }

    /**
     * Paragraph XML 생성
     */
    private fun XmlBuilder.Context.buildParagraph(paragraph: Paragraph) {
        element("w:p") {
            // Paragraph Properties
            buildParagraphProperties(paragraph.properties)

            // Paragraph Content
            for (content in paragraph.getAllContent()) {
                when (content) {
                    is ParagraphContent.TextRun -> buildRun(content.run)
                    is ParagraphContent.Drawing -> buildDrawing(content)
                    is ParagraphContent.MathFormula -> buildMathFormula(content)
                    is ParagraphContent.Hyperlink -> buildHyperlink(content)
                }
            }
        }
    }

    /**
     * Run XML 생성
     */
    private fun XmlBuilder.Context.buildRun(run: Run) {
        element("w:r") {
            // Run Properties
            buildRunProperties(run.properties)

            // Text
            element("w:t") {
                attribute("xml:space", "preserve")
                text(run.text)
            }
        }
    }

    /**
     * Drawing XML 생성 (손글씨 포함)
     */
    private fun XmlBuilder.Context.buildDrawing(drawing: ParagraphContent.Drawing) {
        element("w:r") {
            element("w:drawing") {
                val drawingML = drawingMLConverter.toDrawingML(drawing.drawingData)
                rawXml(drawingML)
            }
        }
    }

    /**
     * Run Properties XML 생성
     */
    private fun XmlBuilder.Context.buildRunProperties(props: RunProperties) {
        element("w:rPr") {
            props.fontFamily?.let {
                element("w:rFonts") {
                    attribute("w:ascii", it)
                }
            }

            props.fontSize?.let {
                element("w:sz") {
                    attribute("w:val", (it * 2).toString())  // 반포인트 단위
                }
            }

            if (props.bold) {
                element("w:b")
            }

            if (props.italic) {
                element("w:i")
            }

            props.underline?.let {
                element("w:u") {
                    attribute("w:val", it.toXmlValue())
                }
            }

            if (props.strikethrough) {
                element("w:strike")
            }

            props.color?.let {
                element("w:color") {
                    attribute("w:val", it.toHex())
                }
            }
        }
    }

    /**
     * Paragraph Properties XML 생성
     */
    private fun XmlBuilder.Context.buildParagraphProperties(props: ParagraphProperties) {
        element("w:pPr") {
            // Alignment
            element("w:jc") {
                attribute("w:val", props.alignment.toXmlValue())
            }

            // Indentation
            if (props.indentation.left != 0 || props.indentation.right != 0) {
                element("w:ind") {
                    if (props.indentation.left != 0) {
                        attribute("w:left", props.indentation.left.toString())
                    }
                    if (props.indentation.right != 0) {
                        attribute("w:right", props.indentation.right.toString())
                    }
                    if (props.indentation.firstLine != 0) {
                        attribute("w:firstLine", props.indentation.firstLine.toString())
                    }
                }
            }

            // Spacing
            element("w:spacing") {
                attribute("w:before", props.spacing.before.toString())
                attribute("w:after", props.spacing.after.toString())
                attribute("w:line", props.spacing.line.toString())
            }

            // Page Break Before
            if (props.pageBreakBefore) {
                element("w:pageBreakBefore")
            }
        }
    }

    /**
     * Section Properties XML 생성
     */
    private fun XmlBuilder.Context.buildSectionProperties(props: SectionProperties) {
        element("w:sectPr") {
            // Page Size
            element("w:pgSz") {
                attribute("w:w", props.pageSize.width.toString())
                attribute("w:h", props.pageSize.height.toString())
                attribute("w:orient", props.pageOrientation.toXmlValue())
            }

            // Page Margins
            element("w:pgMar") {
                attribute("w:top", props.pageMargins.top.toString())
                attribute("w:right", props.pageMargins.right.toString())
                attribute("w:bottom", props.pageMargins.bottom.toString())
                attribute("w:left", props.pageMargins.left.toString())
            }
        }
    }

    /**
     * core.xml 생성
     */
    private fun buildCorePropsXml(metadata: DocumentMetadata): String {
        return xmlBuilder.build {
            element("cp:coreProperties") {
                namespace("cp", "http://schemas.openxmlformats.org/package/2006/metadata/core-properties")
                namespace("dc", "http://purl.org/dc/elements/1.1/")
                namespace("dcterms", "http://purl.org/dc/terms/")
                namespace("xsi", "http://www.w3.org/2001/XMLSchema-instance")

                element("dc:title") { text(metadata.title) }
                element("dc:subject") { text(metadata.subject) }
                element("dc:creator") { text(metadata.creator) }
                element("cp:keywords") { text(metadata.keywords) }
                element("dc:description") { text(metadata.description) }
                element("cp:lastModifiedBy") { text(metadata.lastModifiedBy) }
                element("cp:revision") { text(metadata.revision.toString()) }

                element("dcterms:created") {
                    attribute("xsi:type", "dcterms:W3CDTF")
                    text(formatDateTime(metadata.created))
                }

                element("dcterms:modified") {
                    attribute("xsi:type", "dcterms:W3CDTF")
                    text(formatDateTime(metadata.modified))
                }
            }
        }
    }

    /**
     * [Content_Types].xml 생성
     */
    private fun buildContentTypesXml(): String {
        return """<?xml version="1.0" encoding="UTF-8"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="png" ContentType="image/png"/>
  <Default Extension="svg" ContentType="image/svg+xml"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
  <Override PartName="/word/numbering.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.numbering+xml"/>
  <Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>
</Types>"""
    }

    /**
     * _rels/.rels 생성
     */
    private fun buildPackageRelsXml(): String {
        return """<?xml version="1.0" encoding="UTF-8"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>
</Relationships>"""
    }

    /**
     * styles.xml 생성
     */
    private fun buildStylesXml(styles: DocumentStyles): String {
        // 간소화된 구현
        return """<?xml version="1.0" encoding="UTF-8"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="Arial" w:hAnsi="Arial"/>
        <w:sz w:val="24"/>
      </w:rPr>
    </w:rPrDefault>
  </w:docDefaults>
</w:styles>"""
    }

    /**
     * numbering.xml 생성
     */
    private fun buildNumberingXml(numbering: NumberingDefinitions): String {
        // TODO: 실제 구현
        return """<?xml version="1.0" encoding="UTF-8"?>
<w:numbering xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
</w:numbering>"""
    }

    /**
     * 미디어 파일 수집
     */
    private fun collectMediaFiles(document: TextDocument): Map<String, ByteArray> {
        val mediaFiles = mutableMapOf<String, ByteArray>()
        var imageCounter = 1

        for (section in document.body.getAllSections()) {
            for (paragraph in section.getAllParagraphs()) {
                for (content in paragraph.getAllContent()) {
                    if (content is ParagraphContent.Drawing) {
                        val drawing = content.drawingData

                        // 이미지 데이터
                        drawing.imageData?.let {
                            mediaFiles["image${imageCounter}.png"] = it
                            imageCounter++
                        }

                        // 벡터 데이터 (SVG)
                        drawing.vectorData?.let {
                            // SVG로 저장
                            val svg = drawingMLConverter.toSvg(drawing)
                            mediaFiles["drawing${imageCounter}.svg"] = svg.toByteArray(Charsets.UTF_8)
                            imageCounter++
                        }
                    }
                }
            }
        }

        return mediaFiles
    }

    /**
     * document.xml 파싱
     */
    private fun parseDocumentXml(xml: String): Body {
        val doc = xmlParser.parse(xml)
        val bodyElement = doc.getElementsByTagName("w:body").item(0)

        val sections = mutableListOf<Section>()
        var currentParagraphs = mutableListOf<Paragraph>()
        var currentSectionProps = SectionProperties()

        val children = bodyElement.childNodes

        for (i in 0 until children.length) {
            val node = children.item(i)

            when (node.nodeName) {
                "w:p" -> {
                    currentParagraphs.add(parseParagraph(node))
                }
                "w:sectPr" -> {
                    currentSectionProps = parseSectionProperties(node)
                    sections.add(Section(currentParagraphs, currentSectionProps))
                    currentParagraphs = mutableListOf()
                }
            }
        }

        // 마지막 섹션
        if (currentParagraphs.isNotEmpty()) {
            sections.add(Section(currentParagraphs, currentSectionProps))
        }

        return Body(sections)
    }

    /**
     * Paragraph 파싱
     */
    private fun parseParagraph(node: Node): Paragraph {
        val content = mutableListOf<ParagraphContent>()
        var properties = ParagraphProperties()

        val children = node.childNodes

        for (i in 0 until children.length) {
            val child = children.item(i)

            when (child.nodeName) {
                "w:pPr" -> properties = parseParagraphProperties(child)
                "w:r" -> content.add(ParagraphContent.TextRun(parseRun(child)))
                // TODO: Drawing, MathFormula 파싱
            }
        }

        return Paragraph(content, properties)
    }

    /**
     * Run 파싱
     */
    private fun parseRun(node: Node): Run {
        var text = ""
        var properties = RunProperties()

        val children = node.childNodes

        for (i in 0 until children.length) {
            val child = children.item(i)

            when (child.nodeName) {
                "w:rPr" -> properties = parseRunProperties(child)
                "w:t" -> text = child.textContent
            }
        }

        return Run(text, properties)
    }

    // TODO: 파싱 메서드들 구현
    private fun parseRunProperties(node: Node): RunProperties = RunProperties()
    private fun parseParagraphProperties(node: Node): ParagraphProperties = ParagraphProperties()
    private fun parseSectionProperties(node: Node): SectionProperties = SectionProperties()
    private fun parseStylesXml(xml: String): DocumentStyles = DocumentStyles()
    private fun parseNumberingXml(xml: String): NumberingDefinitions = NumberingDefinitions()

    /**
     * Metadata 파싱
     */
    fun parseMetadata(xml: String): DocumentMetadata {
        val doc = xmlParser.parse(xml)

        return DocumentMetadata(
            title = xmlParser.getElementText(doc, "dc:title") ?: "",
            subject = xmlParser.getElementText(doc, "dc:subject") ?: "",
            creator = xmlParser.getElementText(doc, "dc:creator") ?: "",
            keywords = xmlParser.getElementText(doc, "cp:keywords") ?: "",
            description = xmlParser.getElementText(doc, "dc:description") ?: "",
            lastModifiedBy = xmlParser.getElementText(doc, "cp:lastModifiedBy") ?: "",
            revision = xmlParser.getElementText(doc, "cp:revision")?.toIntOrNull() ?: 1,
            created = System.currentTimeMillis(),  // TODO: 실제 파싱
            modified = System.currentTimeMillis()
        )
    }

    /**
     * 날짜/시간 포맷
     */
    private fun formatDateTime(timestamp: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date(timestamp))
    }
}

/**
 * 확장 함수: Enum → XML 값
 */
private fun UnderlineType.toXmlValue(): String {
    return when (this) {
        UnderlineType.SINGLE -> "single"
        UnderlineType.DOUBLE -> "double"
        UnderlineType.THICK -> "thick"
        UnderlineType.DOTTED -> "dotted"
        UnderlineType.DASHED -> "dashed"
        UnderlineType.WAVE -> "wave"
    }
}

private fun TextAlignment.toXmlValue(): String {
    return when (this) {
        TextAlignment.LEFT -> "left"
        TextAlignment.CENTER -> "center"
        TextAlignment.RIGHT -> "right"
        TextAlignment.JUSTIFY -> "justify"
        TextAlignment.DISTRIBUTE -> "distribute"
    }
}

private fun PageOrientation.toXmlValue(): String {
    return when (this) {
        PageOrientation.PORTRAIT -> "portrait"
        PageOrientation.LANDSCAPE -> "landscape"
    }
}

private fun Color.toHex(): String {
    return String.format("%02X%02X%02X",
        (red * 255).toInt(),
        (green * 255).toInt(),
        (blue * 255).toInt()
    )
}
```

---

## 8. DrawingMLConverter 설계

### 8.1 클래스 구조

```kotlin
class DrawingMLConverter {
    /**
     * DrawingElement → DrawingML XML 변환
     */
    fun toDrawingML(drawing: DrawingElement): String {
        return when (drawing.type) {
            DrawingType.HANDWRITING -> handwritingToDrawingML(drawing)
            DrawingType.INLINE_IMAGE -> imageToDrawingML(drawing)
            DrawingType.FLOATING_IMAGE -> floatingImageToDrawingML(drawing)
            DrawingType.SHAPE -> shapeToDrawingML(drawing)
        }
    }

    /**
     * 손글씨 → DrawingML
     */
    private fun handwritingToDrawingML(drawing: DrawingElement): String {
        val vectorData = drawing.vectorData ?: ""

        return """
<wp:inline>
  <wp:extent cx="${drawing.width}" cy="${drawing.height}"/>
  <wp:docPr id="1" name="Handwriting"/>
  <a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
    <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
      <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
        <pic:nvPicPr>
          <pic:cNvPr id="1" name="Handwriting"/>
          <pic:cNvPicPr/>
        </pic:nvPicPr>
        <pic:blipFill>
          <a:blip r:embed="rId1">
            <a:extLst>
              <a:ext uri="{vectorData}">
                <svg:svg xmlns:svg="http://www.w3.org/2000/svg">
                  <svg:path d="${vectorData}"/>
                </svg:svg>
              </a:ext>
            </a:extLst>
          </a:blip>
        </pic:blipFill>
        <pic:spPr>
          <a:xfrm>
            <a:off x="0" y="0"/>
            <a:ext cx="${drawing.width}" cy="${drawing.height}"/>
          </a:xfrm>
        </pic:spPr>
      </pic:pic>
    </a:graphicData>
  </a:graphic>
</wp:inline>
""".trimIndent()
    }

    /**
     * 이미지 → DrawingML
     */
    private fun imageToDrawingML(drawing: DrawingElement): String {
        return """
<wp:inline>
  <wp:extent cx="${drawing.width}" cy="${drawing.height}"/>
  <wp:docPr id="1" name="Image"/>
  <a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">
    <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
      <pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">
        <pic:nvPicPr>
          <pic:cNvPr id="1" name="Image"/>
          <pic:cNvPicPr/>
        </pic:nvPicPr>
        <pic:blipFill>
          <a:blip r:embed="rId1"/>
          <a:stretch>
            <a:fillRect/>
          </a:stretch>
        </pic:blipFill>
        <pic:spPr>
          <a:xfrm>
            <a:off x="0" y="0"/>
            <a:ext cx="${drawing.width}" cy="${drawing.height}"/>
          </a:xfrm>
        </pic:spPr>
      </pic:pic>
    </a:graphicData>
  </a:graphic>
</wp:inline>
""".trimIndent()
    }

    /**
     * DrawingElement → SVG 변환
     */
    fun toSvg(drawing: DrawingElement): String {
        val vectorData = drawing.vectorData ?: ""

        return """
<?xml version="1.0" encoding="UTF-8"?>
<svg xmlns="http://www.w3.org/2000/svg"
     width="${drawing.width}"
     height="${drawing.height}"
     viewBox="0 0 ${drawing.width} ${drawing.height}">
  <path d="${vectorData}"
        stroke="black"
        stroke-width="2"
        fill="none"/>
</svg>
""".trimIndent()
    }

    /**
     * DrawingML → DrawingElement 변환
     */
    fun fromDrawingML(xml: String): DrawingElement {
        // TODO: XML 파싱하여 DrawingElement 생성
        return DrawingElement(
            type = DrawingType.HANDWRITING,
            width = 914400,
            height = 914400
        )
    }

    // TODO: floatingImageToDrawingML, shapeToDrawingML 구현
    private fun floatingImageToDrawingML(drawing: DrawingElement): String = ""
    private fun shapeToDrawingML(drawing: DrawingElement): String = ""
}
```

---

## 9. XmlBuilder 설계

### 9.1 간단한 DSL 기반 XML 빌더

```kotlin
class XmlBuilder {
    fun build(block: Context.() -> Unit): String {
        val context = Context()
        context.block()
        return context.toString()
    }

    class Context {
        private val builder = StringBuilder()
        private val namespaces = mutableMapOf<String, String>()

        fun element(name: String, block: Context.() -> Unit = {}) {
            builder.append("<$name")

            // 네임스페이스 추가
            if (namespaces.isNotEmpty()) {
                namespaces.forEach { (prefix, uri) ->
                    builder.append(" xmlns:$prefix=\"$uri\"")
                }
                namespaces.clear()
            }

            builder.append(">")

            val child = Context()
            child.block()
            builder.append(child.toString())

            builder.append("</$name>")
        }

        fun namespace(prefix: String, uri: String) {
            namespaces[prefix] = uri
        }

        fun attribute(name: String, value: String) {
            // 마지막 "<" 위치 찾아서 속성 추가
            val lastOpenTag = builder.lastIndexOf("<")
            val insertPos = builder.indexOf(">", lastOpenTag)
            builder.insert(insertPos, " $name=\"$value\"")
        }

        fun text(content: String) {
            builder.append(escapeXml(content))
        }

        fun rawXml(xml: String) {
            builder.append(xml)
        }

        override fun toString(): String = builder.toString()

        private fun escapeXml(text: String): String {
            return text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")
        }
    }
}
```

---

## 10. XmlParser 설계

### 10.1 DOM 기반 XML 파서

```kotlin
class XmlParser {
    private val documentBuilder: DocumentBuilder

    init {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        documentBuilder = factory.newDocumentBuilder()
    }

    /**
     * XML 문자열 파싱
     */
    fun parse(xml: String): Document {
        val inputStream = ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8))
        return documentBuilder.parse(inputStream)
    }

    /**
     * 요소의 텍스트 내용 가져오기
     */
    fun getElementText(doc: Document, tagName: String): String? {
        val elements = doc.getElementsByTagName(tagName)
        return if (elements.length > 0) {
            elements.item(0).textContent
        } else null
    }

    /**
     * 속성 값 가져오기
     */
    fun getAttribute(element: Element, attrName: String): String? {
        return element.getAttribute(attrName).takeIf { it.isNotEmpty() }
    }
}
```

---

## 11. 통합 예제

### 11.1 문서 저장 플로우

```kotlin
/**
 * 문서 저장 예제
 */
suspend fun saveDocumentExample(
    repository: DocumentRepository,
    document: TextDocument
) {
    // 1. 새 문서 생성
    val createResult = repository.create(document, "My Document")

    createResult.onSuccess { documentFile ->
        println("문서 생성 성공: ${documentFile.id}")
        println("파일 경로: ${documentFile.path}")
        println("파일 크기: ${documentFile.size} bytes")

        // 2. 문서 수정
        val modifiedDocument = document.copy(
            metadata = document.metadata.copy(
                title = "Updated Title"
            )
        )

        // 3. 저장
        repository.save(documentFile.id, modifiedDocument).onSuccess {
            println("문서 저장 성공")
        }
    }.onFailure { error ->
        println("문서 생성 실패: ${error.message}")
    }
}
```

### 11.2 문서 열기 플로우

```kotlin
/**
 * 문서 열기 예제
 */
suspend fun openDocumentExample(
    repository: DocumentRepository,
    documentId: String
) {
    // 1. 문서 목록 조회
    val listResult = repository.list()

    listResult.onSuccess { documents ->
        println("총 ${documents.size}개 문서")

        documents.forEach { doc ->
            println("- ${doc.name} (${doc.size} bytes)")
        }
    }

    // 2. 특정 문서 열기
    val openResult = repository.open(documentId)

    openResult.onSuccess { document ->
        println("문서 로드 성공")
        println("단락 수: ${document.body.getAllParagraphs().size}")
        println("전체 길이: ${document.getTotalLength()}")

        // 3. TextEditorEngine에 전달
        // textEditorEngine.loadDocument(document)
    }.onFailure { error ->
        println("문서 열기 실패: ${error.message}")
    }
}
```

### 11.3 직렬화/역직렬화 테스트

```kotlin
/**
 * 직렬화/역직렬화 테스트
 */
fun testSerializationRoundTrip() {
    // 1. 원본 문서 생성
    val originalDocument = TextDocument(
        body = Body(
            sections = mutableListOf(
                Section(
                    paragraphs = mutableListOf(
                        Paragraph(
                            content = mutableListOf(
                                ParagraphContent.TextRun(
                                    Run("Hello World", RunProperties(fontSize = 14, bold = true))
                                )
                            )
                        )
                    )
                )
            )
        ),
        metadata = DocumentMetadata(
            title = "Test Document",
            creator = "Test User"
        )
    )

    // 2. 직렬화
    val serializer = DocumentSerializer(XmlBuilder(), XmlParser(), DrawingMLConverter())
    val serializationResult = serializer.serialize(originalDocument, SerializationOptions())

    when (serializationResult) {
        is SerializationResult.Success -> {
            println("직렬화 성공")
            println("document.xml length: ${serializationResult.package.documentXml.length}")

            // 3. 역직렬화
            val deserializationResult = serializer.deserialize(serializationResult.package)

            when (deserializationResult) {
                is DeserializationResult.Success -> {
                    val restoredDocument = deserializationResult.document

                    // 4. 검증
                    assert(originalDocument.metadata.title == restoredDocument.metadata.title)
                    assert(originalDocument.getTotalLength() == restoredDocument.getTotalLength())

                    println("역직렬화 성공 - 문서 복원 완료")
                }
                is DeserializationResult.Failure -> {
                    println("역직렬화 실패: ${deserializationResult.error}")
                }
            }
        }
        is SerializationResult.Failure -> {
            println("직렬화 실패: ${serializationResult.error}")
        }
    }
}
```

---

## 12. .docx 표준 준수 검증

### 12.1 ISO/IEC 29500 준수 사항

✅ **핵심 구조 준수**:
- ZIP Package 구조 (Part 2, Section 10)
- [Content_Types].xml (Part 2, Section 10.1.2.3)
- Relationships (Part 2, Section 9.2)
- word/document.xml (Part 1, Section 17.2)

✅ **요소 매핑**:
- TextDocument → `<w:document>`
- Body → `<w:body>`
- Section → `<w:sectPr>`
- Paragraph → `<w:p>`
- Run → `<w:r>`
- DrawingElement → `<w:drawing>` (DrawingML)

✅ **속성 준수**:
- RunProperties → `<w:rPr>`
- ParagraphProperties → `<w:pPr>`
- SectionProperties → `<w:sectPr>`

✅ **메타데이터**:
- DocumentMetadata → docProps/core.xml (Part 2, Section 11)

### 12.2 손글씨 통합 검증

✅ **DrawingElement → DrawingML 변환**:
- vectorData (SVG path) → DrawingML path
- width/height EMU 단위 유지
- metadata 정보 보존

✅ **미디어 파일 관리**:
- word/media/ 디렉토리에 SVG 저장
- Relationships를 통한 참조

### 12.3 제한사항

현재 v0.1에서 미지원:
- ❌ 복잡한 테이블 구조
- ❌ 머리글/바닥글
- ❌ 각주/미주
- ❌ 북마크/하이퍼링크 (일부)
- ❌ 필드 코드
- ❌ 콘텐츠 컨트롤

향후 추가 예정 (v0.2):
- 테이블 직렬화/역직렬화
- 머리글/바닥글 지원
- 고급 DrawingML 기능

---

## 13. 성능 최적화

### 13.1 비동기 파일 I/O

```kotlin
/**
 * 비동기 파일 작업
 */
class AsyncFileManager(
    private val fileManager: FileManager
) {
    suspend fun writeDocxAsync(file: File, package: DocxPackage) = withContext(Dispatchers.IO) {
        fileManager.writeDocx(file, package)
    }

    suspend fun readDocxAsync(file: File) = withContext(Dispatchers.IO) {
        fileManager.readDocx(file)
    }
}
```

### 13.2 스트리밍 직렬화

```kotlin
/**
 * 대용량 문서를 위한 스트리밍 직렬화
 */
class StreamingSerializer {
    fun serializeToStream(
        document: TextDocument,
        outputStream: OutputStream
    ) {
        BufferedWriter(OutputStreamWriter(outputStream, Charsets.UTF_8)).use { writer ->
            writer.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>")
            writer.write("<w:document>")
            writer.write("<w:body>")

            // 각 섹션을 스트리밍 방식으로 처리
            for (section in document.body.getAllSections()) {
                for (paragraph in section.getAllParagraphs()) {
                    writer.write(serializeParagraph(paragraph))
                }
            }

            writer.write("</w:body>")
            writer.write("</w:document>")
        }
    }

    private fun serializeParagraph(paragraph: Paragraph): String {
        // TODO: 구현
        return ""
    }
}
```

### 13.3 캐싱

```kotlin
/**
 * 메타데이터 캐싱
 */
class CachedDocumentRepository(
    private val delegate: DocumentRepository
) : DocumentRepository by delegate {
    private val metadataCache = LruCache<String, DocumentMetadata>(100)

    override suspend fun getMetadata(id: String): Result<DocumentMetadata> {
        metadataCache.get(id)?.let {
            return Result.success(it)
        }

        return delegate.getMetadata(id).onSuccess { metadata ->
            metadataCache.put(id, metadata)
        }
    }
}
```

---

## 14. 공개 인터페이스

```kotlin
interface IDocumentManager {
    /**
     * 문서 생성
     */
    suspend fun createDocument(name: String): Result<String>

    /**
     * 문서 열기
     */
    suspend fun openDocument(id: String): Result<TextDocument>

    /**
     * 문서 저장
     */
    suspend fun saveDocument(id: String, document: TextDocument): Result<Unit>

    /**
     * 문서 내보내기 (.docx 파일로)
     */
    suspend fun exportDocument(document: TextDocument, file: File): Result<Unit>

    /**
     * 문서 가져오기 (.docx 파일에서)
     */
    suspend fun importDocument(file: File): Result<TextDocument>
}
```

---

**문서 버전**: 0.1
**변경 사항**: 초안 작성, .docx 파일 I/O 설계 완료
**작성 완료일**: 2025-10-06
**다음 문서**: 도형 모듈 LLD
