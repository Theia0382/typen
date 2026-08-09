# Library Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **모듈명** | Library Module |
| **버전** | v1.0 |
| **작성일** | 2026-04-28 |
| **작성자** | Claude (design-architect) |
| **Phase** | MVP Phase 2.5 (DOCUNOTE-131) |
| **그룹** | Infrastructure |

### 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|----------|
| v1.0 | 2026-04-28 | 초기 버전 — DOCUNOTE-131 "Library 및 다중 문서 관리" 에픽 도입에 따른 신규 모듈 정의 |

### 관련 결정 사항 (사용자 승인)

| # | 항목 | 결정 |
|:---:|---|---|
| **D1** | 모듈 그룹 | Infrastructure |
| **D2** | LibraryItem 저장 | JSON 인덱스 (`library_index.json`) |
| **D3** | DocumentManager scope | EditorScreen NavGraph scoped (Library Module 외) |
| **D4** | 단일 Activity | `MainActivity` (`EditorActivity` 이름 변경) |
| **D5** | 썸네일 생성 시점 | 저장 직후 백그라운드 코루틴 |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Library Module은 **문서 컬렉션의 메타데이터를 관리하고 사용자에게 다중 문서 진입점을 제공**합니다.

**핵심 책임**:
1. **문서 컬렉션 인덱스**: `LibraryItem` 목록 관리 (`library_index.json`)
2. **메타데이터 조회**: 제목, 마지막 수정 시각, 미리보기 텍스트, 썸네일 URI
3. **문서 컬렉션 CRUD**: 새 문서 등록, 외부 문서 Import, 삭제, 이름 변경
4. **썸네일 생성/캐시**: 저장 직후 백그라운드 코루틴, LRU 메모리 캐시 + 디스크 캐시
5. **Library UI 제공**: `LibraryScreen` (LazyVerticalGrid), `LibraryItemCard`
6. **Editor 진입 인터페이스**: `LibraryItem.id` 기반 문서 로드 위임

**경계 (책임 외)**:
- 단일 문서 라이프사이클 (Document Management Module 위임)
- 직렬화/역직렬화 (DocumentSerializer 위임)
- 텍스트 편집 / 렌더링 / 손글씨 (각 Module 위임)
- 클라우드 동기화 (Phase 3+ 계획)

### 2.2 범위

**포함 (In Scope)**:
- `LibraryItem` 도메인 모델
- `LibraryRepository` 인터페이스 + `LocalLibraryRepository` 구현
- `library_index.json` 스키마 및 직렬화
- `ThumbnailGenerator` (RenderingPipeline → Bitmap)
- `ThumbnailCache` (메모리 LRU + 디스크 `filesDir/thumbnails/{itemId}.png`)
- `LibraryViewModel` + `LibraryViewState`
- `LibraryScreen`, `LibraryItemCard`, `LibraryEmptyState`, `LibraryAppBar` Composable
- 새 문서 / Import / 삭제 / 이름 변경 흐름

**제외 (Out of Scope)**:
- `Document` 객체 직렬화 (Document Management 담당)
- Editor 화면 / 내부 편집 로직 (UI / Text Editor / Handwriting Module 담당)
- 좌표 계산 (Layout Module 담당)
- Compose Navigation 자체 정의 (UI Module 담당. Library는 navigate 위임만 수행)

---

## 3. 아키텍처

### 3.1 컴포넌트 구조

```mermaid
graph TB
    subgraph "Library Module"
        subgraph "Domain Layer"
            LI[LibraryItem<br/>data class]
            LR_I[LibraryRepository<br/>Interface]
            LE[LibraryException<br/>Sealed Class]
        end

        subgraph "Data Layer"
            LR_C[LocalLibraryRepository]
            LIS[LibraryIndexStore<br/>library_index.json]
            TG[ThumbnailGenerator]
            TC[ThumbnailCache<br/>LRU + Disk]
        end

        subgraph "Application Layer"
            LVM[LibraryViewModel]
            LVS[LibraryViewState]
        end

        subgraph "Presentation Layer"
            LS[LibraryScreen]
            LIC[LibraryItemCard]
            LAB[LibraryAppBar]
            LES[LibraryEmptyState]
        end
    end

    subgraph "External"
        DR[DocumentRepository<br/>Document Management]
        RP[RenderingPipeline<br/>Rendering Module]
        SAF[Storage Access<br/>Framework]
        Nav[NavController<br/>UI Module]
    end

    LR_C -.implements.-> LR_I
    LR_C --> LIS
    LR_C --> TG
    LR_C --> TC
    LR_C --> DR

    TG --> RP

    LVM --> LR_I
    LVM --> LVS

    LS --> LVM
    LS --> LIC
    LS --> LAB
    LS --> LES
    LS --> Nav

    LIC --> TC

    LR_C --> SAF

    style LR_I fill:#e1f5fe
    style LR_C fill:#fffde7
    style LVM fill:#fff3e0
    style LS fill:#e3f2fd
    style DR fill:#e8eaf6
    style RP fill:#fce4ec
    style Nav fill:#e3f2fd
```

### 3.2 핵심 클래스/인터페이스

| 클래스/인터페이스 | 유형 | 레이어 | 책임 |
|------------------|------|--------|------|
| **LibraryItem** | data class | Domain | 단일 문서 메타데이터 (id, displayName, modifiedAt, thumbnailUri, sourceUri) |
| **LibraryRepository** | Interface | Domain | 문서 컬렉션 CRUD 추상화 |
| **LocalLibraryRepository** | Class | Data | LibraryRepository의 로컬 구현 (파일 시스템 + JSON 인덱스) |
| **LibraryIndexStore** | Class | Data | `library_index.json` 직렬화/역직렬화 + 원자적 저장 |
| **ThumbnailGenerator** | Class | Data | Document → Bitmap 캡처 (RenderingPipeline 사용) |
| **ThumbnailCache** | Class | Data | 메모리 LRU + 디스크 (`filesDir/thumbnails/{itemId}.png`) |
| **LibraryException** | Sealed Class | Domain | Library 전용 예외 계층 |
| **LibraryViewModel** | ViewModel | Application | StateFlow<LibraryViewState>, 사용자 액션 → Repository 호출 |
| **LibraryViewState** | data class | Application | 항목 목록, 정렬, 로딩/오류 상태 |
| **LibraryScreen** | Composable | Presentation | LazyVerticalGrid + AppBar + FAB |
| **LibraryItemCard** | Composable | Presentation | 썸네일 + 메타데이터 + 컨텍스트 메뉴 |
| **LibraryAppBar** | Composable | Presentation | 제목 + 새 문서/Import 액션 |
| **LibraryEmptyState** | Composable | Presentation | 빈 상태 안내 (첫 실행 / 모든 항목 삭제 시) |

### 3.3 클래스 다이어그램

```mermaid
classDiagram
    class LibraryItem {
        <<data class>>
        +id: String
        +displayName: String
        +createdAt: Long
        +modifiedAt: Long
        +sourceUri: String
        +thumbnailUri: String?
        +previewText: String?
    }

    class LibraryRepository {
        <<interface>>
        +observeAll(): Flow~List~LibraryItem~~
        +createDocument(displayName: String): LibraryItem
        +importFromUri(uri: Uri): LibraryItem
        +rename(itemId: String, newName: String)
        +delete(itemId: String)
        +get(itemId: String): LibraryItem?
        +notifyDocumentSaved(itemId: String, document: Document)
    }

    class LocalLibraryRepository {
        -indexStore: LibraryIndexStore
        -thumbnailGenerator: ThumbnailGenerator
        -thumbnailCache: ThumbnailCache
        -documentRepository: DocumentRepository
        -dispatcher: CoroutineDispatcher
    }

    class LibraryIndexStore {
        +load(): List~LibraryItem~
        +save(items: List~LibraryItem~)
        -atomicWrite(json: String)
    }

    class ThumbnailGenerator {
        -renderingPipeline: RenderingPipeline
        +generate(document: Document, size: Size): Bitmap
    }

    class ThumbnailCache {
        -memoryCache: LruCache~String,Bitmap~
        -diskDir: File
        +get(itemId: String): Bitmap?
        +put(itemId: String, bitmap: Bitmap)
        +remove(itemId: String)
    }

    class LibraryViewModel {
        -repository: LibraryRepository
        +viewState: StateFlow~LibraryViewState~
        +createNewDocument()
        +importDocument(uri: Uri)
        +renameItem(itemId: String, newName: String)
        +deleteItem(itemId: String)
    }

    class LibraryViewState {
        <<data class>>
        +items: List~LibraryItem~
        +sortOrder: SortOrder
        +loading: Boolean
        +error: LibraryException?
    }

    LibraryRepository <|.. LocalLibraryRepository
    LocalLibraryRepository --> LibraryIndexStore
    LocalLibraryRepository --> ThumbnailGenerator
    LocalLibraryRepository --> ThumbnailCache
    LibraryViewModel --> LibraryRepository
    LibraryViewModel --> LibraryViewState
    LibraryViewState --> LibraryItem
```

### 3.4 예외 계층

```mermaid
classDiagram
    class LibraryException {
        <<sealed>>
        +message: String
        +cause: Throwable?
    }

    class IndexCorruptedException
    class ItemNotFoundException
    class ImportFailedException
    class ThumbnailGenerationException
    class DuplicateNameException

    LibraryException <|-- IndexCorruptedException
    LibraryException <|-- ItemNotFoundException
    LibraryException <|-- ImportFailedException
    LibraryException <|-- ThumbnailGenerationException
    LibraryException <|-- DuplicateNameException
```

---

## 4. 데이터 모델

### 4.1 LibraryItem

| 필드 | 타입 | 설명 |
|------|------|------|
| `id` | String (UUID) | LibraryItem의 영속 식별자 (Editor route 파라미터) |
| `displayName` | String | 사용자 표시 파일명 (확장자 제외 가능) |
| `createdAt` | Long (epochMillis) | 생성 시각 |
| `modifiedAt` | Long (epochMillis) | 마지막 수정 시각 (저장 시 갱신) |
| `sourceUri` | String | 실제 `.dnote` 파일 경로 (SAF URI 또는 내부 경로) |
| `thumbnailUri` | String? | 썸네일 PNG 파일 경로 (생성 전 null) |
| `previewText` | String? | 첫 단락 일부 (선택 — 카드 보조 표시) |

### 4.2 library_index.json 스키마

저장 위치: `context.filesDir/library/library_index.json`

```json
{
  "schemaVersion": 1,
  "items": [
    {
      "id": "uuid-1",
      "displayName": "강의 노트 2026-04-28",
      "createdAt": 1735200000000,
      "modifiedAt": 1735300000000,
      "sourceUri": "content://com.android.externalstorage.documents/...",
      "thumbnailUri": "/data/data/com.starpiece.docunote/files/thumbnails/uuid-1.png",
      "previewText": "오늘의 강의 주제는..."
    }
  ]
}
```

**무결성 보장**:
- **원자적 저장**: tmp 파일 작성 → atomic rename (구 파일 손상 방지)
- **schemaVersion**: 향후 마이그레이션 대비
- **부분 손상 회복**: 파싱 실패 시 항목별 try-catch (전체 인덱스 손실 방지)

### 4.3 썸네일 저장 위치

| 위치 | 용도 |
|------|------|
| 메모리 LRU 캐시 | 가시 영역 카드 즉시 표시 (최대 32개 권장) |
| `filesDir/thumbnails/{itemId}.png` | 디스크 영구 캐시 (앱 재시작 후 즉시 표시) |

**썸네일 사양**:
- 포맷: PNG (lossless, 텍스트 가독성 우선)
- 해상도: 카드 사이즈 × 2 (Hi-DPI 대응) — 구체값은 LLD 단계 확정
- 갱신 트리거: `notifyDocumentSaved(itemId, document)`

---

## 5. 데이터 흐름

### 5.1 Library 진입 (앱 시작)

```mermaid
sequenceDiagram
    participant User
    participant LS as LibraryScreen
    participant LVM as LibraryViewModel
    participant LR as LocalLibraryRepository
    participant Idx as LibraryIndexStore
    participant TC as ThumbnailCache

    User->>LS: 앱 시작 (LAUNCHER)
    LS->>LVM: collectAsState()
    LVM->>LR: observeAll()
    LR->>Idx: load()
    Idx-->>LR: List<LibraryItem>
    LR-->>LVM: Flow<List<LibraryItem>>
    LVM-->>LS: LibraryViewState

    loop 각 가시 카드
        LS->>TC: get(itemId)
        alt 캐시 hit
            TC-->>LS: Bitmap
        else 캐시 miss
            TC-->>LS: null
            Note over LS: placeholder 표시
        end
    end
    LS-->>User: 그리드 표시
```

### 5.2 새 문서 생성 → Editor 진입

```mermaid
sequenceDiagram
    participant User
    participant LS as LibraryScreen
    participant LVM as LibraryViewModel
    participant LR as LocalLibraryRepository
    participant DR as DocumentRepository
    participant Idx as LibraryIndexStore
    participant Nav as NavController

    User->>LS: FAB "새 문서"
    LS->>LVM: createNewDocument()
    LVM->>LR: createDocument(displayName)
    LR->>DR: createDocument()
    DR-->>LR: Document (empty)
    LR->>DR: saveDocument(document, internalUri)
    LR->>Idx: append(LibraryItem)
    Idx-->>LR: Success
    LR-->>LVM: LibraryItem
    LVM-->>LS: navigate event
    LS->>Nav: navigate("editor/{itemId}")
```

### 5.3 외부 문서 Import (SAF OPEN_DOCUMENT)

```mermaid
sequenceDiagram
    participant User
    participant LS as LibraryScreen
    participant LVM as LibraryViewModel
    participant LR as LocalLibraryRepository
    participant SAF
    participant DR as DocumentRepository

    User->>LS: AppBar "Import"
    LS->>SAF: ACTION_OPEN_DOCUMENT (.dnote)
    SAF->>User: 파일 선택
    User->>SAF: 파일 선택
    SAF-->>LS: Uri
    LS->>LVM: importDocument(uri)
    LVM->>LR: importFromUri(uri)
    LR->>DR: loadDocument(uri)
    DR-->>LR: Document (검증)
    LR->>LR: 파일 복사 (내부 저장)
    LR->>Idx: append(LibraryItem)
    LR-->>LVM: LibraryItem
    LVM-->>LS: 항목 추가 표시
```

### 5.4 저장 직후 백그라운드 썸네일 생성

```mermaid
sequenceDiagram
    participant ES as EditorScreen
    participant DM as DocumentManager
    participant LR as LocalLibraryRepository
    participant TG as ThumbnailGenerator
    participant TC as ThumbnailCache
    participant Idx as LibraryIndexStore

    ES->>DM: save()
    DM->>DM: saveDocument 완료
    DM->>LR: notifyDocumentSaved(itemId, document)

    par 인덱스 갱신 (즉시)
        LR->>Idx: update(itemId, modifiedAt)
    and 썸네일 생성 (백그라운드 코루틴)
        LR->>TG: generate(document, size) [Dispatchers.Default]
        TG->>TG: Bitmap.createBitmap(w,h)
        TG->>TG: Canvas(bitmap)
        TG->>TG: RenderingPipeline.render(canvas, document, page=1)
        TG-->>LR: Bitmap
        LR->>TC: put(itemId, bitmap)
        TC->>TC: 메모리 + 디스크 저장
        LR->>Idx: update(itemId, thumbnailUri)
    end
```

### 5.5 항목 삭제 / 이름 변경

```mermaid
sequenceDiagram
    participant User
    participant LIC as LibraryItemCard
    participant LVM as LibraryViewModel
    participant LR as LocalLibraryRepository

    User->>LIC: 컨텍스트 메뉴 → 삭제
    LIC->>LVM: deleteItem(itemId)
    LVM->>LR: delete(itemId)
    LR->>LR: 파일 삭제
    LR->>LR: 썸네일 삭제 (캐시 + 디스크)
    LR->>LR: 인덱스 항목 제거
    LR-->>LVM: Success
    LVM-->>LIC: 목록에서 제거
```

---

## 6. 핵심 인터페이스

### 6.1 LibraryRepository (Domain)

| 메서드 | 입력 | 출력 | 예외 |
|--------|------|------|------|
| `observeAll` | - | Flow<List<LibraryItem>> | - |
| `createDocument` | displayName | LibraryItem | DuplicateNameException, IOException |
| `importFromUri` | Uri | LibraryItem | ImportFailedException, InvalidDocumentException |
| `rename` | itemId, newName | void | ItemNotFoundException, DuplicateNameException |
| `delete` | itemId | void | ItemNotFoundException, IOException |
| `get` | itemId | LibraryItem? | - |
| `notifyDocumentSaved` | itemId, document | void | - (백그라운드 생성, 실패 시 로그만) |

### 6.2 EditorScreen 진입 인터페이스

```
NavHost route: "editor/{itemId}"
```

EditorScreen은 진입 시 `itemId`를 통해 LibraryRepository에서 `LibraryItem`을 조회한 뒤, `sourceUri`를 DocumentRepository에 전달하여 Document를 로드합니다. **Library Module은 Editor의 내부 구조를 알지 못하며, `itemId`라는 식별자만 제공**합니다 (느슨한 결합).

### 6.3 .dnote VIEW Intent 처리

외부에서 `.dnote` 파일이 열릴 때:
1. `MainActivity`가 `Intent.ACTION_VIEW` 수신
2. `LibraryRepository.importFromUri(uri)` 호출 → `LibraryItem` 등록
3. NavController로 `editor/{itemId}` 직접 진입 (deep link)
4. Back stack: Editor → Up → LibraryScreen 진입 (외부 파일도 라이브러리에 추가됨)

---

## 7. 의존성

### 7.1 내부 의존성

```mermaid
graph TB
    subgraph "Library Module"
        LR_I[LibraryRepository<br/>Interface]
        LR_C[LocalLibraryRepository]
        LIS[LibraryIndexStore]
        TG[ThumbnailGenerator]
        TC[ThumbnailCache]
        LVM[LibraryViewModel]
        LS[LibraryScreen]
    end

    subgraph "External Modules"
        DR[DocumentRepository<br/>Document Management]
        DOC[Document<br/>Domain Entity]
        RP[RenderingPipeline<br/>Rendering]
        Nav[NavController<br/>UI]
    end

    LR_C -.implements.-> LR_I
    LR_C --> LIS
    LR_C --> TG
    LR_C --> TC
    LR_C --> DR
    LR_C --> DOC

    TG --> RP
    TG --> DOC

    LVM --> LR_I
    LS --> LVM
    LS --> Nav
```

### 7.2 외부 의존성

| 의존성 | 버전 | 용도 |
|--------|------|------|
| Kotlinx Serialization JSON | 1.7.3 | `library_index.json` 직렬화 |
| Kotlin Coroutines | 1.9.0 | 비동기 인덱스 I/O, 백그라운드 썸네일 |
| Jetpack Compose BOM | 2024.09.03 | LibraryScreen UI |
| androidx.navigation:navigation-compose | (UI Module 결정) | NavController 위임 (Library 자체는 navigate() 호출만) |
| Koin | (DataModule, ViewModelModule) | DI 주입 |

### 7.3 Document Management Module과의 책임 분리

| 책임 | Document Management | Library |
|------|--------------------|---------|
| 단일 Document I/O | O | X (위임) |
| Document 직렬화/역직렬화 | O | X |
| 컬렉션 인덱스 관리 | X | O |
| 메타데이터 (제목/수정일) | X (DnoteManifest는 .dnote 내부) | O (인덱스 캐싱) |
| 썸네일 | X | O |
| Editor 라이프사이클 통제 | DocumentManager (NavGraph scoped) | X (Library 외부) |

---

## 8. 설계 결정

### 8.1 D1: Infrastructure 그룹 배치

**결정**: Core / Content가 아닌 **Infrastructure** 그룹.

**근거**:
- Library는 콘텐츠 자체(Text/Handwriting/Shape/Image/Math)도 아니고, 편집/렌더링/레이아웃 같은 핵심 도메인 알고리즘도 아님.
- 다중 문서 관리는 **횡단 관심사** (cross-cutting): 모든 콘텐츠 모듈이 단일 Document 내에서 동작하지만, Library는 그 Document들을 **묶어서 사용자에게 제공**.
- DocumentRepository에 의존하되 의존 받지 않음 → "기반 시설(Infrastructure)" 위치.

**Trade-off**:
- 그룹 분류는 의존성 방향에 영향 주지 않음 (Master HLD §3.4 그래프 참조).

### 8.2 D2: JSON 인덱스 (vs Room/DataStore)

**결정**: `library_index.json` 단일 파일.

**근거 (KISS, YAGNI)**:
- v0.x 단계 항목 수 < 1,000 가정 (한 번에 메모리 로드 가능).
- Room/DataStore 의존성 추가 없이 기존 Kotlinx Serialization 재사용.
- 디버깅 용이 (사람이 읽을 수 있는 JSON).
- 마이그레이션 비용 0 (스키마 단순).

**Trade-off**:
- 항목 수가 만 단위로 증가 시 부분 로드 어려움 → Phase 3+에서 Room 마이그레이션 고려 (`schemaVersion` 필드로 대비).
- 동시 쓰기 충돌 → 단일 프로세스 단일 사용자 가정으로 회피 (Mutex로 직렬화).

### 8.3 D3: DocumentManager NavGraph scoped (vs Singleton)

**결정**: DocumentManager를 EditorScreen의 NavGraph destination scope로 한정.

**근거**:
- v1.0의 Singleton DocumentManager는 단일 Document 가정의 산물 — 다중 Document 패러다임에서는 Library 진입 시 메모리 누수 / 상태 잔존 위험.
- Compose Navigation의 `viewModel(navBackStackEntry)` 패턴으로 Editor destination이 popBackStack될 때 자동 정리.
- 같은 Document를 다시 열면 새 인스턴스가 생성됨 → 상태 청결성 보장.

**Trade-off**:
- 같은 문서를 열고 닫고 다시 열 때 매번 재로딩 비용 (예상 < 100ms, 무시 가능).
- 향후 다중 탭(MDI) 지원 시 destination별 다른 itemId 인스턴스 자연스럽게 분리됨.

### 8.4 D4: MainActivity 이름 변경 (vs 신규 Activity)

**결정**: 기존 `EditorActivity`를 `MainActivity`로 이름 변경 (신규 생성 X).

**근거 (DRY)**:
- 기존 `setContent { ... EditorScreen(...) }` 구조를 NavHost로 감싸는 작업이 본질.
- 신규 Activity 생성 시 `EditorActivity`가 deprecated로 잔존 → 코드 중복.
- AndroidManifest의 LAUNCHER + .dnote VIEW intent-filter 한 군데서 관리.

### 8.5 D5: 저장 직후 백그라운드 썸네일 (vs Lazy / 동기)

**결정**: 저장 완료 직후 `Dispatchers.Default` 코루틴으로 즉시 생성.

**근거**:
- **저장 시 동기**: 사용자 저장 응답 시간 증가 (RenderingPipeline 첫 페이지 렌더는 100~300ms 추정) → UX 저하.
- **Lazy (Library 진입 시)**: 첫 Library 진입 시 썸네일 누락 → 1차 사용자 인상 저하.
- **저장 직후 백그라운드**: 사용자 저장 응답성 유지 + Library 진입 시 항상 최신 썸네일 보장.

**Trade-off**:
- 저장 직후 앱 종료 시 썸네일 누락 가능 → Library 진입 시 누락 항목만 lazy 생성하는 fallback 추가 (LLD 단계).

### 8.6 LibraryItem id의 영속성

**결정**: UUID 영속 (파일명 / 경로와 독립).

**근거**:
- 사용자가 이름 변경하거나 SAF URI 변경 시에도 NavGraph route(`editor/{itemId}`) 안정성 유지.
- 외부 Import 후 같은 파일을 두 번 import 시 별개 LibraryItem (사용자 의도 존중).

---

## 9. 성능 고려사항

### 9.1 LibraryScreen 렌더링 (120Hz 유지)

| 최적화 | 적용 |
|--------|------|
| **LazyVerticalGrid** | 가시 카드만 컴포지션 |
| **ThumbnailCache 메모리 LRU** | 디스크 I/O 최소화 (스크롤 중 hit) |
| **Bitmap 디코딩 비동기** | `Dispatchers.IO` |
| **placeholder 표시** | 캐시 miss 시 즉시 회색 박스 → 비동기 로드 |
| **stable key (itemId)** | LazyGrid item key로 recomposition 최소화 |

### 9.2 인덱스 I/O

| 시나리오 | 전략 |
|----------|------|
| 앱 시작 시 인덱스 로드 | `Dispatchers.IO` 1회, ~10ms 예상 (1,000 항목 기준) |
| 인덱스 갱신 (저장 / Import / 삭제) | Mutex로 직렬화, atomic rename |
| 메모리 캐싱 | `LocalLibraryRepository` 내부 `MutableStateFlow<List<LibraryItem>>` |

### 9.3 썸네일 메모리 예산

- 메모리 LRU: 32개 × (예: 200×280 ARGB_8888 ~ 220KB) ~ **7MB**
- 디스크: 항목 수 × ~50KB (PNG 압축)
- 전역 메모리 예산 (<200MB) 영향 미미.

---

## 10. 현재 상태 및 제약사항

### 10.1 구현 현황 (DOCUNOTE-131 시작 전)

| 기능 | 상태 |
|------|------|
| LibraryItem / Repository 인터페이스 | **미구현** |
| library_index.json 직렬화 | **미구현** |
| ThumbnailGenerator / ThumbnailCache | **미구현** |
| LibraryViewModel | **미구현** |
| LibraryScreen / LibraryItemCard | **미구현** |
| Compose Navigation 의존성 | **미추가** |
| MainActivity 전환 | **미진행** (현재 `EditorActivity` LAUNCHER) |

### 10.2 v1.0 제약사항

1. **JSON 인덱스 단일 파일**: 항목 수 만 단위 시 성능 한계 (Phase 3+ Room 고려)
2. **단일 사용자 가정**: 동시 쓰기 충돌 보호 없음 (Mutex 단일 프로세스 보호)
3. **검색 기능 없음**: v1.0은 항목 그리드 + 정렬만 제공 (검색은 v1.1+ YAGNI)
4. **태그 / 폴더 미지원**: 평면 컬렉션만 (v1.1+ 계획)
5. **다중 문서 동시 열람 불가**: 한 번에 1개 Editor 인스턴스만 (v0.x 정책 계승)

### 10.3 Phase별 로드맵

| Phase | 기능 |
|-------|------|
| **Phase 2.5 (v1.0)** | 기본 컬렉션 CRUD, 썸네일, Compose Navigation 통합 |
| **Phase 3** | 검색, 정렬 옵션, 태그, 폴더 |
| **Phase 3+** | Room 마이그레이션 (대량 항목 대응) |
| **Phase 4+** | 클라우드 동기화, 다중 디바이스 라이브러리 |

---

## 11. 관련 문서

### 11.1 상위 문서
- [Master HLD v1.1](/Docs/HLD/Master/docunote-master-hld-v1.1): 전체 시스템 아키텍처

### 11.2 관련 Module HLD

| 문서 | 링크 | 관계 |
|------|------|------|
| Document Management v1.1 | [document-management-module-hld-v1.1](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.1) | Library가 의존 (단일 문서 I/O 위임) |
| UI v1.1 | [ui-module-hld-v1.1](/Docs/HLD/Modules/UI/ui-module-hld-v1.1) | Compose Navigation 통합 (LibraryScreen 호스팅) |
| Rendering v1.0 | [rendering-module-hld-v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0) | 썸네일 생성에 RenderingPipeline 사용 |

### 11.3 관련 Worklog

| 문서 | 링크 |
|------|------|
| HLD 현황 조사 | [/Worklogs/Archive/202604/28/072632-DOCUNOTE-131-design-architect-HLD현황조사](/Worklogs/Archive/202604/28/072632-DOCUNOTE-131-design-architect-HLD현황조사) |
| Library 에픽 작업 분해 | [/Worklogs/Archive/202604/27/232652-DOCUNOTE-131-design-architect-Library에픽조사](/Worklogs/Archive/202604/27/232652-DOCUNOTE-131-design-architect-Library에픽조사) |

### 11.4 외부 참조

| 참조 | URL | 설명 |
|------|-----|------|
| Compose Navigation | [Android Developers](https://developer.android.com/develop/ui/compose/navigation) | NavHost / NavController 가이드 |
| LazyVerticalGrid | [Android Developers](https://developer.android.com/develop/ui/compose/lists) | Compose 그리드 |
| LRU Cache | [Android Developers](https://developer.android.com/reference/android/util/LruCache) | 메모리 캐시 |

---

## 부록 A. 코드 위치 (계획)

```
/Docunote/app/src/main/java/com/starpiece/docunote/

Domain Layer:
- domain/library/model/LibraryItem.kt
- domain/library/repository/LibraryRepository.kt
- domain/library/exception/LibraryException.kt

Data Layer:
- data/library/LocalLibraryRepository.kt
- data/library/LibraryIndexStore.kt
- data/library/ThumbnailGenerator.kt
- data/library/ThumbnailCache.kt

Application Layer:
- application/viewmodel/library/LibraryViewModel.kt
- application/viewmodel/library/LibraryViewState.kt

Presentation Layer:
- presentation/compose/screens/library/LibraryScreen.kt
- presentation/compose/screens/library/LibraryItemCard.kt
- presentation/compose/screens/library/LibraryAppBar.kt
- presentation/compose/screens/library/LibraryEmptyState.kt
```

---

**문서 종료**
