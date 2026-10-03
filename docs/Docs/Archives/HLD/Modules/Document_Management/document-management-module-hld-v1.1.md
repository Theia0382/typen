# Document Management Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **모듈명** | Document Management Module |
| **버전** | v1.1 |
| **작성일** | 2026-04-28 |
| **작성자** | Claude (design-architect) |
| **Phase** | MVP Phase 2.5 (DOCUNOTE-131) |

### 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|----------|
| v1.0 | 2025-11-22 | 초기 버전 - 코드베이스 역설계 기반 작성 |
| v1.1 | 2026-04-28 | DOCUNOTE-131 반영 — 단일 Document → 다중 Document 지원 명시, DocumentManager scope를 Singleton → EditorScreen NavGraph scoped로 변경, Library Module과의 책임 분리 명시, EditorDependencies 라이프사이클 갱신, "문서 목록 조회"를 Library Module로 이관 |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Document Management Module은 **단일 문서의 영속화와 파일 I/O 라이프사이클**을 담당합니다.

> **v1.1 변경**: v1.0 단일 Document 가정 → v1.1 다중 Document 지원. **단일 문서 라이프사이클**에 집중하고, **컬렉션 인덱스 / 메타데이터 / 썸네일은 Library Module로 이관**.

**핵심 책임**:
1. **단일 문서 CRUD**: 새 문서 생성, 로드, 저장, 삭제 (한 번에 하나의 Document)
2. **직렬화/역직렬화**: Document 객체 ↔ 파일 형식 변환 (.dnote ZIP, JSON)
3. **파일 I/O**: SAF URI 기반 ContentResolver 읽기/쓰기
4. **저장 공간 관리**: 용량 확인, 디렉터리 생성, atomic write
5. **문서 검증**: 저장/로드 시 문서 무결성 확인
6. **DocumentManager (NavGraph scoped)**: Editor 화면 라이프사이클 동안 단일 Document 상태 보유

**Clean Architecture 준수**:
- Domain Layer에 Repository 인터페이스 정의
- Data Layer에 구현체 배치
- 의존성 역전 원칙 (DIP) 적용

### 2.2 범위

**포함**:
- DocumentRepository 인터페이스 및 구현
- DocumentManager (단일 문서 상태 보유, NavGraph scoped — v1.1)
- JSON / .dnote ZIP 직렬화/역직렬화 (Kotlinx Serialization)
- 파일 I/O (SAF URI, External Storage)
- Custom Serializer (FontFamilySerializer)
- 예외 처리 계층 (DocumentException)
- 저장 공간 확인 및 에러 처리

**제외**:
- 텍스트 편집 로직 (Text Editor Module 담당)
- 레이아웃 계산 (Layout Module 담당)
- 렌더링 (Rendering Module 담당)
- 손글씨 처리 (Handwriting Module 담당)
- **문서 컬렉션 인덱스 / 메타데이터 캐싱** (Library Module 담당 — v1.1 이관)
- **썸네일 생성/캐시** (Library Module 담당 — v1.1 이관)
- **다중 문서 동시 관리** (Library Module + NavGraph scope로 분산)
- 클라우드 동기화 (Phase 3 예정)

---

## 3. 아키텍처

### 3.1 컴포넌트 구조

```mermaid
graph TB
    subgraph "Document Management Module"
        subgraph "Domain Layer"
            DR[DocumentRepository<br/>Interface]
            DE[DocumentException<br/>Sealed Class]
        end

        subgraph "Data Layer"
            subgraph "Repository"
                LDR[LocalDocumentRepository]
            end

            subgraph "Serializer"
                DS[DocumentSerializer<br/>Interface]
                JDS[JsonDocumentSerializer]
                FFS[FontFamilySerializer]
                SSU[StrokeSerializerUtil]
            end

            subgraph "File"
                FM[FileManager<br/>Interface]
                LFM[LocalFileManager]
            end
        end
    end

    LDR --> DR
    LDR --> DS
    LDR --> FM

    JDS --> DS
    LFM --> FM

    JDS --> FFS

    style DR fill:#e1f5fe
    style DS fill:#e1f5fe
    style FM fill:#e1f5fe
```

### 3.2 핵심 클래스/인터페이스

| 클래스/인터페이스 | 유형 | 레이어 | 책임 |
|------------------|------|--------|------|
| **DocumentRepository** | Interface | Domain | 문서 CRUD 추상화 |
| **LocalDocumentRepository** | Class | Data | Repository 로컬 구현 |
| **DocumentSerializer** | Interface | Data | 직렬화 추상화 |
| **JsonDocumentSerializer** | Class | Data | JSON 직렬화 구현 |
| **FontFamilySerializer** | Object | Data | FontFamily enum Custom Serializer |
| **FileManager** | Interface | Data | 파일 I/O 추상화 |
| **LocalFileManager** | Class | Data | External Storage 기반 I/O |
| **DocumentException** | Sealed Class | Domain | 예외 계층 기본 클래스 |
| **StrokeSerializerUtil** | Object | Data | Stroke/DrawingElement 직렬화 유틸리티 |

### 3.3 클래스 다이어그램

```mermaid
classDiagram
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
    }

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
        -setParentDocument(section: Section, document: Document)
        -setParentSection(paragraph: Paragraph, section: Section)
        -setParentParagraph(run: Run, paragraph: Paragraph)
    }

    class FontFamilySerializer {
        <<object>>
        +descriptor: SerialDescriptor
        +serialize(encoder: Encoder, value: FontFamily)
        +deserialize(decoder: Decoder): FontFamily
    }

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
        -formatBytes(bytes: Long): String
    }

    DocumentRepository <|.. LocalDocumentRepository
    DocumentSerializer <|.. JsonDocumentSerializer
    FileManager <|.. LocalFileManager

    LocalDocumentRepository --> DocumentSerializer
    LocalDocumentRepository --> FileManager
    JsonDocumentSerializer --> FontFamilySerializer
```

### 3.4 예외 계층 클래스 다이어그램

```mermaid
classDiagram
    class DocumentException {
        <<sealed>>
        +message: String
        +cause: Throwable?
    }

    class FileNotFoundException {
        +message: String
    }

    class IOException {
        +message: String
        +cause: Throwable?
    }

    class InsufficientStorageException {
        +message: String
    }

    class InvalidDocumentException {
        +message: String
        +cause: Throwable?
    }

    class SerializationException {
        +message: String
        +cause: Throwable?
    }

    class DeserializationException {
        +message: String
        +cause: Throwable?
    }

    DocumentException <|-- FileNotFoundException
    DocumentException <|-- IOException
    DocumentException <|-- InsufficientStorageException
    DocumentException <|-- InvalidDocumentException
    DocumentException <|-- SerializationException
    DocumentException <|-- DeserializationException
```

---

## 4. 직렬화 전략

### 4.1 JSON 직렬화 (Phase 1)

**Kotlinx Serialization 설정**:

```kotlin
private val json = Json {
    prettyPrint = true       // 들여쓰기 및 줄바꿈 (디버깅 용이)
    ignoreUnknownKeys = true // 하위 호환성 (필드 추가 시)
    encodeDefaults = true    // 기본값도 명시적으로 인코딩
}
```

**JSON 구조 예시**:

```json
{
  "id": "uuid",
  "_sections": [
    {
      "id": "uuid",
      "pageSettings": {...},
      "_paragraphs": [
        {
          "id": "uuid",
          "format": {...},
          "_elements": [
            {
              "type": "com.starpiece.docunote.domain.document.model.Run",
              "id": "uuid",
              "text": "...",
              "format": {...}
            }
          ]
        }
      ]
    }
  ]
}
```

### 4.2 Custom Serializer

**FontFamilySerializer**:
- String ↔ FontFamily enum 변환
- 기존 JSON 문서 역호환성 지원
- Android 폰트 이름 매핑

```kotlin
// 직렬화: FontFamily.SANS_SERIF → "SANS_SERIF"
// 역직렬화: "SANS_SERIF" → FontFamily.SANS_SERIF
//          "Arial" → FontFamily.SANS_SERIF (기존 형식)
```

### 4.3 양방향 참조 복원

**문제**: @Transient 필드 (parentDocument, parentSection, parentParagraph)는 직렬화되지 않음

**해결**: Reflection을 사용한 수동 복원

```kotlin
private fun restoreParentReferences(document: Document) {
    document.sections.forEach { section ->
        setParentDocument(section, document)  // Section → Document
        section.paragraphs.forEach { paragraph ->
            setParentSection(paragraph, section)  // Paragraph → Section
            paragraph.elements.forEach { element ->
                (element as? Run)?.let { run ->
                    setParentParagraph(run, paragraph)  // Run → Paragraph
                }
            }
        }
    }
}
```

**성능 최적화**: Field 캐싱

```kotlin
companion object {
    private val SECTION_PARENT_FIELD by lazy {
        Section::class.java.getDeclaredField("parentDocument").apply {
            isAccessible = true
        }
    }
    // PARAGRAPH_PARENT_FIELD, RUN_PARENT_FIELD 동일
}
```

### 4.4 .docx 직렬화 (Phase 3 계획)

**DocxDocumentSerializer** 예정:
- ZIP 압축/해제 (word/document.xml, word/styles.xml 등)
- XML 직렬화 (ISO/IEC 29500 준수)
- DrawingML 지원 (손글씨, 도형)
- Office Math ML 지원 (수식)

---

## 5. 파일 I/O

### 5.1 FileManager 인터페이스

| 메서드 | 입력 | 출력 | 용도 |
|--------|------|------|------|
| `readFile` | path: String | ByteArray | 파일 읽기 |
| `writeFile` | path, data | void | 파일 쓰기 |
| `deleteFile` | path: String | void | 파일 삭제 |
| `fileExists` | path: String | Boolean | 존재 확인 |

### 5.2 LocalFileManager 구현

**저장 위치**:
```
/storage/emulated/0/Android/data/com.starpiece.docunote/files/Documents/Docunote/
```

**특징**:
- `getExternalFilesDir()` 사용 (권한 불필요)
- Lazy initialization으로 기본 디렉터리 생성
- 자동 상위 디렉터리 생성
- Coroutines (Dispatchers.IO) 사용

### 5.3 저장 공간 관리

**저장 전 용량 확인**:

```kotlin
val availableSpace = file.parentFile?.usableSpace ?: 0L
if (availableSpace < data.size) {
    throw InsufficientStorageException(
        "Required: ${formatBytes(data.size.toLong())}, " +
        "Available: ${formatBytes(availableSpace)}"
    )
}
```

**유틸리티 메서드**:

| 메서드 | 용도 |
|--------|------|
| `getDefaultDirectory()` | 기본 저장 디렉터리 경로 |
| `generateDefaultFileName()` | 타임스탬프 기반 파일명 생성 |
| `getAbsolutePath(fileName)` | 절대 경로 생성 |
| `getFileSize(path)` | 파일 크기 조회 |
| `getAvailableSpace()` | 사용 가능 공간 조회 |

---

## 6. 데이터 흐름

### 6.1 문서 저장 흐름

```mermaid
sequenceDiagram
    participant Client
    participant LDR as LocalDocumentRepository
    participant Doc as Document
    participant DS as JsonDocumentSerializer
    participant FM as LocalFileManager

    Client->>LDR: saveDocument(document, path)
    activate LDR

    LDR->>Doc: validate()
    Doc-->>LDR: Boolean

    alt Validation failed
        LDR-->>Client: throw InvalidDocumentException
    end

    LDR->>DS: serialize(document)
    activate DS
    DS->>DS: json.encodeToString(document)
    DS->>DS: toByteArray(UTF-8)
    DS-->>LDR: ByteArray
    deactivate DS

    LDR->>FM: writeFile(path, data)
    activate FM
    FM->>FM: Check parent directory
    FM->>FM: Check available space

    alt Insufficient storage
        FM-->>LDR: throw InsufficientStorageException
    end

    FM->>FM: file.writeBytes(data)
    FM-->>LDR: Success
    deactivate FM

    LDR-->>Client: Success
    deactivate LDR
```

### 6.2 문서 로드 흐름

```mermaid
sequenceDiagram
    participant Client
    participant LDR as LocalDocumentRepository
    participant FM as LocalFileManager
    participant DS as JsonDocumentSerializer
    participant Doc as Document

    Client->>LDR: loadDocument(path)
    activate LDR

    LDR->>FM: fileExists(path)
    FM-->>LDR: Boolean

    alt File not found
        LDR-->>Client: throw FileNotFoundException
    end

    LDR->>FM: readFile(path)
    activate FM
    FM->>FM: file.readBytes()
    FM-->>LDR: ByteArray
    deactivate FM

    LDR->>DS: deserialize(data)
    activate DS
    DS->>DS: String(data, UTF-8)
    DS->>DS: json.decodeFromString(jsonString)
    DS->>DS: restoreParentReferences(document)
    DS-->>LDR: Document
    deactivate DS

    LDR->>Doc: validate()
    Doc-->>LDR: Boolean

    alt Validation failed
        LDR-->>Client: throw InvalidDocumentException
    end

    LDR-->>Client: Document
    deactivate LDR
```

---

## 7. 예외 처리

### 7.1 예외 계층

| 예외 | 발생 상황 | UI 처리 방법 |
|------|----------|-------------|
| **FileNotFoundException** | 파일 미존재 | "파일을 찾을 수 없습니다" 메시지 |
| **IOException** | 읽기/쓰기/삭제 실패 | "파일 작업 실패" + 재시도 옵션 |
| **InsufficientStorageException** | 저장 공간 부족 | "저장 공간 부족" + 필요/가용 용량 표시 |
| **InvalidDocumentException** | 문서 구조 손상 | "문서가 손상되었습니다" + 백업 확인 유도 |
| **SerializationException** | 직렬화 실패 | "문서 저장 실패" + 로그 기록 |
| **DeserializationException** | 역직렬화 실패 | "문서 로드 실패" + 로그 기록 |

### 7.2 예외 처리 패턴

```kotlin
override suspend fun loadDocument(path: String): Document {
    return withContext(Dispatchers.IO) {
        try {
            // 1. 파일 존재 확인
            // 2. 파일 읽기
            // 3. 역직렬화
            // 4. 검증
            // 5. 반환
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
```

---

## 8. 핵심 인터페이스

### 8.1 DocumentRepository

**위치**: `domain/document/repository/DocumentRepository.kt`

| 메서드 | 입력 | 출력 | 예외 |
|--------|------|------|------|
| `createDocument` | - | Document | - |
| `loadDocument` | path: String | Document | FileNotFoundException, InvalidDocumentException, DeserializationException, IOException |
| `saveDocument` | document, path | void | InvalidDocumentException, SerializationException, InsufficientStorageException, IOException |
| `deleteDocument` | path: String | void | FileNotFoundException, IOException |

### 8.2 DocumentSerializer

**위치**: `data/serializer/DocumentSerializer.kt`

| 메서드 | 입력 | 출력 | 용도 |
|--------|------|------|------|
| `serialize` | Document | ByteArray | Document → 바이트 배열 |
| `deserialize` | ByteArray | Document | 바이트 배열 → Document |

### 8.3 FileManager

**위치**: `data/file/FileManager.kt`

모든 메서드는 suspend 함수로 Coroutines 지원

---

## 9. 의존성

### 9.1 내부 의존성

```mermaid
graph TB
    subgraph "Document Management Module"
        LDR[LocalDocumentRepository]
        JDS[JsonDocumentSerializer]
        LFM[LocalFileManager]
    end

    subgraph "Domain - Document"
        Doc[Document]
        Sec[Section]
        Para[Paragraph]
        Run[Run]
        TF[TextFormat]
        FF[FontFamily]
    end

    subgraph "Domain - Exception"
        DE[DocumentException]
        FNF[FileNotFoundException]
        IO[IOException]
        ISE[InsufficientStorageException]
        IDE[InvalidDocumentException]
        SE[SerializationException]
        DSE[DeserializationException]
    end

    LDR --> Doc
    LDR --> DE

    JDS --> Doc
    JDS --> Sec
    JDS --> Para
    JDS --> Run
    JDS --> TF
    JDS --> FF

    LFM --> FNF
    LFM --> IO
    LFM --> ISE
```

### 9.2 외부 의존성

| 의존성 | 버전 | 용도 |
|--------|------|------|
| **Kotlinx Serialization JSON** | 1.7.3 | JSON 직렬화/역직렬화 |
| **Kotlin Coroutines** | 1.9.0 | 비동기 I/O |
| **Android Context** | - | External Storage 접근 |

### 9.3 의존성 주입

```kotlin
// 사용 예시
val context: Context = applicationContext
val fileManager = LocalFileManager(context)
val serializer = JsonDocumentSerializer()
val repository = LocalDocumentRepository(fileManager, serializer)
```

### 9.4 DocumentManager 라이프사이클 (v1.1 신설)

v1.1에서 `DocumentManager`의 scope가 **Singleton → EditorScreen NavGraph destination**으로 변경됨.

```mermaid
sequenceDiagram
    participant LS as LibraryScreen
    participant Nav as NavController
    participant ES as EditorScreen
    participant DM as DocumentManager
    participant Editor6VM as 6 Editor ViewModels
    participant ED as EditorDependencies

    LS->>Nav: navigate("editor/{itemId}")
    Nav->>ES: composable enter
    ES->>DM: viewModel(navBackStackEntry) - 신규 인스턴스
    DM->>ED: parametersOf(document) - 신규 그래프
    ED->>Editor6VM: 6개 ViewModel 신규 주입

    Note over DM,Editor6VM: Editor 사용 중

    ES->>Nav: popBackStack() / Up
    Nav->>ES: composable exit
    Nav->>DM: ViewModelStore.clear()
    DM->>Editor6VM: dispose
    Note over DM,Editor6VM: 다음 진입 시 신규 인스턴스 생성
```

**핵심 변경**:
- **v1.0**: `DocumentManager`가 Application Singleton, `Document.createEmpty()`로 초기화 → 앱 전체 수명동안 단일 Document 유지
- **v1.1**: `DocumentManager`가 NavGraph destination scope, Library에서 진입 시 Library가 전달한 `itemId` 기반으로 Document 로드 → Editor를 떠나면 dispose
- **EditorDependencies**: v1.0에서 불변 `document: Document` 보유 → v1.1에서는 NavGraph 진입마다 신규 그래프 생성. Document 교체는 "destroy + recreate" 패턴

**Library Module과의 협력**:
1. `EditorScreen` 진입 시 NavController로부터 `itemId` 수신
2. `LibraryRepository.get(itemId)`로 `LibraryItem` 조회 → `sourceUri` 추출
3. `DocumentRepository.loadDocument(sourceUri)`로 Document 로드
4. `DocumentManager`가 Document 보유 + 사용자 편집 처리
5. 저장 시 `DocumentRepository.saveDocument()` 호출 후 `LibraryRepository.notifyDocumentSaved(itemId, document)` 통지 (인덱스 갱신 + 백그라운드 썸네일 트리거)

---

## 10. 설계 결정

### 10.1 주요 결정 및 근거

#### 결정 1: Repository Pattern 적용

**근거**:
- Clean Architecture 원칙 준수 (DIP)
- Domain Layer가 Data Layer 구현에 의존하지 않음
- 테스트 시 Mock Repository 주입 가능
- 향후 CloudDocumentRepository 추가 용이

**Trade-off**:
- 추상화 레이어 추가로 코드량 증가

#### 결정 2: Kotlinx Serialization 선택 (vs Gson)

**근거**:
- Kotlin 네이티브 라이브러리 (Reflection 최소화)
- Compile-time 타입 체크로 런타임 오류 감소
- Custom Serializer 지원 (FontFamilySerializer)
- 직렬화 속도 Gson 대비 약 20% 향상

**Trade-off**:
- Gson 대비 서드파티 라이브러리 적음
- 마이그레이션 비용 발생

#### 결정 3: 양방향 참조 복원에 Reflection 사용

**근거**:
- @Transient 필드는 직렬화되지 않음
- 역직렬화 후 부모 참조 수동 복원 필요
- Field 캐싱으로 Reflection 오버헤드 90% 감소

**Trade-off**:
- Reflection 사용은 Clean Architecture 순수성 위반 소지
- 향후 public setter 도입 예정 (Phase 4)

#### 결정 4: External Storage + File Path 기반

**근거**:
- `getExternalFilesDir()` 사용으로 권한 불필요
- MVP Phase 1 구현 단순화
- 디버깅 용이 (파일 직접 접근 가능)

**Trade-off**:
- SAF 미지원 (사용자 위치 선택 불가)
- Phase 2에서 SAF 완전 통합 예정

#### 결정 5: Sealed Class 예외 계층

**근거**:
- 타입 안전한 예외 처리
- when 표현식 완전성 컴파일 타임 검증
- 예외 원인 구체화로 UI 처리 용이

**Trade-off**:
- 예외 클래스 수 증가
- 예외 처리 코드 복잡도 증가

#### 결정 6: JSON Pretty Print 활성화

**근거**:
- 디버깅 용이 (사람이 읽을 수 있는 형식)
- Phase 1에서 개발 생산성 우선

**Trade-off**:
- 파일 크기 증가
- Phase 2에서 옵션화 예정 (파일 크기 vs 가독성)

---

## 11. 현재 상태 및 제약사항

### 11.1 구현 현황

| 기능 | 상태 | 비고 |
|------|------|------|
| 새 문서 생성 | **완료** | Document.createEmpty() 사용 |
| JSON 저장 | **완료** | Kotlinx Serialization |
| JSON 로드 | **완료** | 양방향 참조 복원 포함 |
| 문서 삭제 | **완료** | - |
| 문서 검증 | **완료** | validate() 호출 |
| FontFamily Custom Serializer | **완료** | 역호환성 지원 |
| 저장 공간 확인 | **완료** | InsufficientStorageException |
| Stroke 직렬화 | **완료** | StrokeSerializerUtil |
| SAF 통합 | **완료** | DOCUNOTE-120/127 (.dnote ZIP, ContentResolver URI I/O) |
| .docx 지원 | **미구현** | Phase 3 예정 |
| 자동 저장 | **미구현** | Phase 2.5+ 예정 |
| **문서 목록 조회** | **Library Module로 이관** | DOCUNOTE-131 (v1.1) |
| **DocumentManager NavGraph scope 전환** | **진행 중** | DOCUNOTE-131 S1/S2 (v1.1) |
| **다중 Document Editor 인스턴스** | **계획** | DOCUNOTE-131 (Editor 진입마다 destroy+recreate 패턴) |

### 11.2 MVP 제약사항

1. **JSON 형식만 지원**: .docx는 Phase 3에서 지원 예정
2. **File Path 기반**: SAF URI 기반 I/O 미지원
3. **단일 저장 위치**: 사용자 위치 선택 불가 (기본 디렉터리만)
4. **Reflection 사용**: 양방향 참조 복원에 Reflection 필요
5. **Pretty Print 고정**: 파일 크기 최적화 옵션 없음

### 11.3 Phase별 로드맵

| Phase | 추가 기능 |
|-------|----------|
| **Phase 2 (완료)** | SAF 통합, 사용자 위치 선택 |
| **Phase 2.5 (진행 중)** | .dnote ZIP 형식 (DOCUNOTE-120 완료), DocumentManager NavGraph scope 전환 (DOCUNOTE-131), 자동 저장 |
| **Phase 3** | .docx 형식 지원 (ZIP + XML), DrawingML, Office Math ML |
| **Phase 4** | Reflection 제거 (public setter), 압축 저장 옵션 |

> **참고**: "문서 목록 조회"는 v1.1부터 Library Module 책임으로 이관됨. 본 모듈은 "단일 문서 라이프사이클"에 집중.

---

## 12. 관련 문서

### 12.1 상위 문서
- [Master HLD v1.1](/Docs/HLD/Master/docunote-master-hld-v1.1): 전체 시스템 아키텍처 (다중 Document 패러다임 반영)

### 12.2 관련 Module HLD

| 문서 | 링크 | 설명 |
|------|------|------|
| **Library Module HLD v1.0** | [library-module-hld-v1.0](/Docs/HLD/Modules/Library/library-module-hld-v1.0) | **다중 문서 컬렉션 / 메타데이터 (책임 이관 대상)** |
| Text Editor Module HLD | [text-editor-module-hld-v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0) | 텍스트 편집 모듈 |
| Layout Module HLD | [layout-module-hld-v1.2](/Docs/HLD/Modules/Layout/layout-module-hld-v1.2) | 레이아웃 계산 |
| Rendering Module HLD | [rendering-module-hld-v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0) | 렌더링 파이프라인 |
| Handwriting Module HLD | [handwriting-module-hld-v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0) | 손글씨 입력 |
| UI Module HLD v1.1 | [ui-module-hld-v1.1](/Docs/HLD/Modules/UI/ui-module-hld-v1.1) | 단일 Activity + Compose Navigation |

### 12.3 외부 참조

| 참조 | URL | 설명 |
|------|-----|------|
| Kotlinx Serialization | [GitHub](https://github.com/Kotlin/kotlinx.serialization) | 공식 문서 |
| ISO/IEC 29500 | [ECMA-376](https://www.ecma-international.org/publications-and-standards/standards/ecma-376/) | Office Open XML 표준 |
| Android Storage | [Android Developers](https://developer.android.com/training/data-storage) | Android 저장소 가이드 |

### 12.4 소스 코드 위치

```
/workspaces/Docunote/Docunote/app/src/main/java/com/starpiece/docunote/

Domain Layer:
├── domain/document/repository/DocumentRepository.kt
└── domain/exception/DocumentException.kt

Data Layer:
├── data/repository/LocalDocumentRepository.kt
├── data/serializer/
│   ├── DocumentSerializer.kt
│   ├── JsonDocumentSerializer.kt
│   └── FontFamilySerializer.kt
├── data/file/
│   ├── FileManager.kt
│   └── LocalFileManager.kt
└── data/handwriting/serializer/StrokeSerializerUtil.kt
```

---

## 부록: 사용 예제

### A. 문서 생성 및 저장

```kotlin
// Repository 생성
val fileManager = LocalFileManager(context)
val serializer = JsonDocumentSerializer()
val repository = LocalDocumentRepository(fileManager, serializer)

// 새 문서 생성
val document = repository.createDocument()

// 편집 후 저장
val path = fileManager.getAbsolutePath("my_document.json")
try {
    repository.saveDocument(document, path)
    Log.i(TAG, "Document saved successfully")
} catch (e: InvalidDocumentException) {
    Log.e(TAG, "Invalid document structure", e)
} catch (e: InsufficientStorageException) {
    Log.e(TAG, "Not enough storage", e)
}
```

### B. 문서 로드

```kotlin
val path = "/path/to/document.json"
try {
    val document = repository.loadDocument(path)
    // 문서 사용
} catch (e: FileNotFoundException) {
    showError("파일을 찾을 수 없습니다")
} catch (e: InvalidDocumentException) {
    showError("문서가 손상되었습니다")
} catch (e: DeserializationException) {
    showError("문서 형식이 올바르지 않습니다")
}
```

### C. 문서 삭제

```kotlin
try {
    repository.deleteDocument(path)
    Log.i(TAG, "Document deleted")
} catch (e: FileNotFoundException) {
    // 이미 삭제됨 (무시 가능)
} catch (e: IOException) {
    showError("파일 삭제 실패")
}
```

### D. 파일 정보 조회

```kotlin
// 기본 디렉터리
val defaultDir = fileManager.getDefaultDirectory()
Log.i(TAG, "Default directory: $defaultDir")

// 기본 파일명 생성
val fileName = fileManager.generateDefaultFileName()
// 예: "document_20251122_143000.json"

// 저장 공간 확인
val available = fileManager.getAvailableSpace()
Log.i(TAG, "Available space: ${available / 1024 / 1024} MB")
```

### E. JSON 직렬화 디버깅

```kotlin
val serializer = JsonDocumentSerializer()

// JSON 문자열로 직렬화 (디버깅용)
val jsonString = serializer.serializeToString(document)
Log.d(TAG, "Document JSON:\n$jsonString")

// JSON 유효성 검사
val isValid = serializer.isValidJson(data)
if (!isValid) {
    Log.e(TAG, "Invalid JSON format")
}
```
