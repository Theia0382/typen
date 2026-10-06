# Docunote - Master High-Level Design (HLD)

## 1. 문서 정보

**프로젝트명**: Docunote
**문서 버전**: 1.2
**작성일**: 2026-04-28
**작성자**: design-architect (Claude)

### 1.1 버전 변경 이력

| 버전 | 날짜 | 변경 내용 |
|------|------|-----------|
| **1.0** | **2025-11-22** | **Master HLD 최초 작성 - Module HLD 분리 구조 도입** |
| **1.0.1** | **2025-11-22** | **레이어 이름 수정 - UI Layer → Presentation Layer, 코드베이스 대조 검증** |
| **1.0.2** | **2025-11-22** | **di 패키지 문서화 - Koin DI 프레임워크 및 의존성 주입 구조 추가** |
| **1.0.3** | **2025-11-22** | **로드맵 수정 - Phase 2 완료 표시, Phase 4+ 제거 (product.md 정합성)** |
| **1.0.4** | **2025-11-22** | **관련 문서 링크 업데이트 - Module HLD 링크 수정, .claude 참조 제거** |
| **1.1** | **2026-04-28** | **DOCUNOTE-131 반영 — Library Module 신규(Infrastructure 그룹), 단일 Activity + Compose Navigation 아키텍처, 단일 Document → 다중 Document 패러다임, 모듈 의존성 그래프 갱신** |
| **1.2** | **2026-04-28** | **6.2 파일 형식 .docx → .dnote 자체 규격 변경 (DOCUNOTE-120 반영). .dnote Format Specification 별도 문서 분리.** |

### 1.2 v1.2 주요 특징

1. **파일 형식 결정 변경 (DOCUNOTE-120)**: ISO/IEC 29500 (.docx) 완전 준수 폐기 → Docunote 독자 형식(.dnote) 채택. Docunote ↔ Docunote 양방향 교환에 집중하고, 외부(.docx) 호환은 PDF Export(단방향)로 분리
2. **.dnote Format Specification 분리**: Master HLD 6.2는 결정/근거/요약만 보유, 상세 명세는 [/Docs/Specs/dnote/dnote-format-spec-v1.0](/Docs/Specs/dnote/dnote-format-spec-v1.0) 별도 문서로 이전
3. **Library Module 도입 (Infrastructure 그룹, v1.1 계승)**: 다중 문서 컬렉션 관리, 메타데이터 인덱스(`library_index.json`), 썸네일 캐시
4. **단일 Activity + Compose Navigation (v1.1 계승)**: `MainActivity` 단일 진입점, `NavHost`로 `library` ↔ `editor/{itemId}` 라우팅
5. **Master + Module HLD 분리 구조**: 전체 시스템 개요(Master) + 모듈별 상세(Module HLD)
6. **다이어그램 중심 설계**: Mermaid 기반 시각화, 텍스트는 보조 설명
7. **현재 구현 상태 반영**: Phase 2.5 진행 중인 실제 코드베이스 기반 (DOCUNOTE-121~129 .dnote 직렬화 구현 완료)

---

## 2. 시스템 개요

### 2.1 목적 및 핵심 가치

**Docunote**는 정형화된 텍스트 편집과 자유로운 손글씨를 결합한 Android 태블릿 전용 노트 애플리케이션입니다.

```mermaid
mindmap
  root((Docunote))
    핵심 가치
      MS Word 수준 문서 구조
      자연스러운 손글씨
      .docx 완벽 호환
    타겟 사용자
      대학생 - 강의 노트
      디자이너 - 아이디어 스케치
      전문가 - 회의 노트
    차별점
      텍스트 + 손글씨 독립 레이어
      120Hz 고성능 렌더링
      오프라인 완전 지원
```

**해결하는 문제**:
- 텍스트 앱(MS Word): 구조화되지만 자유로운 표현 어려움
- 손글씨 앱(GoodNotes): 자유롭지만 문서 구조화 어려움
- **Docunote**: 두 장점을 통합 - 구조화된 텍스트 + 자유로운 손글씨 주석

### 2.2 핵심 아키텍처 원칙

| 원칙 | 설명 | 적용 예시 |
|------|------|-----------|
| **레이어 독립성** | 텍스트/손글씨 레이어 완전 분리 | 각 레이어 독립 렌더링, 개별 편집 |
| **Clean Architecture** | SOLID 원칙 엄격 준수 | SRP: TextRenderer가 Paint 생성 전담 |
| **.dnote 독자 규격** | Docunote ↔ Docunote 양방향 교환 (외부 호환은 PDF Export 단방향) | Document > Section > Paragraph > Run, ZIP+JSON parts (DOCUNOTE-120) |
| **성능 우선** | 120Hz 주사율 목표 | Baseline 캐싱, Paint 풀링, 뷰포트 렌더링 |
| **모듈화** | 독립적인 10개 모듈 | 각 모듈 별도 HLD, 명확한 책임 분리 |

### 2.3 플랫폼 및 제약사항

| 항목 | 사양 | 비고 |
|------|------|------|
| **플랫폼** | Android 태블릿 전용 | 최소 10인치 |
| **방향** | 가로(Landscape) 전용 | 세로 미지원 |
| **Min SDK** | Android 12 (API 31) | - |
| **Target SDK** | Android 16 (API 36) | - |
| **입력** | 스타일러스 펜 권장 | S Pen, Wacom EMR |
| **네트워크** | 로컬 전용 (v0.x) | 클라우드 미지원 |

---

## 3. 시스템 아키텍처

### 3.1 전체 아키텍처 개요

```mermaid
flowchart TB
    subgraph Presentation["Presentation Layer"]
        direction LR
        Compose[Jetpack Compose<br/>Material 3]
        CustomView[Custom Views<br/>Canvas API]
        Rendering[Rendering<br/>Pipeline]
    end

    subgraph Application["Application Layer"]
        direction LR
        ViewModel[ViewModel<br/>StateFlow]
        Events[Event System<br/>Commands]
        Manager[Managers<br/>Input/Editor]
        ViewState[ViewState<br/>UI State]
    end

    subgraph Domain["Domain Layer"]
        direction LR
        Models[Domain Models<br/>Document/Paragraph/Run]
        Editor[Editor Logic<br/>TextEditorEngine]
        Layout[Layout Logic<br/>PositionCalculator]
    end

    subgraph Data["Data Layer"]
        direction LR
        Repository[Repository<br/>DocumentRepository]
        Serializer[Serializer<br/>Kotlinx Serialization]
        FileIO[File I/O<br/>SAF]
    end

    Presentation --> Application
    Application --> Domain
    Domain --> Data

    style Presentation fill:#e3f2fd
    style Application fill:#fff3e0
    style Domain fill:#e8f5e9
    style Data fill:#fce4ec
```

**아키텍처 패턴**: Clean Architecture + MVVM

### 3.2 레이어 구조

```mermaid
graph TD
    subgraph "Presentation"
        Pres_Layer["Presentation Layer<br/><small>Compose, Custom Views, Rendering, Input</small>"]
    end

    subgraph "Application"
        App_Layer["Application Layer<br/><small>ViewModel, Events, Managers, ViewState</small>"]
    end

    subgraph "Business Logic"
        Domain_Layer["Domain Layer<br/><small>Models, Interfaces, Business Rules</small>"]
    end

    subgraph "Data Access"
        Data_Layer["Data Layer<br/><small>Repository, Serializer, File I/O</small>"]
    end

    Pres_Layer --> App_Layer
    App_Layer --> Domain_Layer
    Domain_Layer --> Data_Layer

    classDef presStyle fill:#bbdefb,stroke:#1976d2
    classDef appStyle fill:#ffe0b2,stroke:#f57c00
    classDef domainStyle fill:#c8e6c9,stroke:#388e3c
    classDef dataStyle fill:#f8bbd9,stroke:#c2185b

    class Pres_Layer presStyle
    class App_Layer appStyle
    class Domain_Layer domainStyle
    class Data_Layer dataStyle
```

| 레이어 | 패키지 | 책임 |
|--------|--------|------|
| **Presentation** | `presentation/compose`, `presentation/ui`, `presentation/rendering`, `presentation/input` | Jetpack Compose UI, Custom Views, 렌더링 파이프라인, 입력 처리 |
| **Application** | `application/viewmodel`, `application/events`, `application/manager`, `application/viewstate` | StateFlow 상태 관리, 이벤트 처리, 입력 관리, UI 상태 |
| **Domain** | `domain/document`, `domain/editor`, `domain/layout`, `domain/handwriting` | 비즈니스 로직, 도메인 모델, 인터페이스 정의 |
| **Data** | `data/repository`, `data/serializer`, `data/file` | 데이터 영속화, 직렬화, 파일 I/O |
| **DI (Cross-cutting)** | `di/` | Koin DI 모듈 정의 (DataModule, DomainModule, ViewModelModule, EditorDependencies) |

### 3.3 모듈 개요

Docunote는 v1.1 기준 **10개의 핵심 모듈**로 구성됩니다 (v1.0 9개 → Library 추가):

```mermaid
graph LR
    subgraph Core["Core Modules"]
        DM[Document<br/>Management]
        TE[Text<br/>Editor]
        LO[Layout]
        RD[Rendering]
        UI_M[UI]
    end

    subgraph Content["Content Modules"]
        HW[Handwriting]
        SH[Shape]
        IM[Image]
        MF[Math<br/>Formula]
    end

    subgraph Infra["Infrastructure Modules"]
        LIB[Library]
    end

    LIB --> DM

    DM --> TE
    TE --> LO
    LO --> RD
    RD --> UI_M
    UI_M --> LIB

    HW --> LO
    SH --> LO
    IM --> LO
    MF --> LO

    style DM fill:#e8eaf6
    style TE fill:#e8eaf6
    style LO fill:#fff8e1
    style RD fill:#fce4ec
    style UI_M fill:#e3f2fd
    style HW fill:#f3e5f5
    style SH fill:#f3e5f5
    style IM fill:#f3e5f5
    style MF fill:#f3e5f5
    style LIB fill:#fffde7
```

| 그룹 | 모듈 | 상태 | 책임 | Module HLD |
|------|------|------|------|------------|
| **Core** | **Document Management** | Phase 1 완료 (v1.1 갱신) | 단일 문서 라이프사이클, 직렬화, SAF | [v1.1](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.1) |
| **Core** | **Text Editor** | Phase 1 완료 | 텍스트 편집, 서식, 커서 | [v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0) |
| **Core** | **Layout** | Phase 1 완료 | 좌표 변환, 위치 계산 | [v1.2](/Docs/HLD/Modules/Layout/layout-module-hld-v1.2) |
| **Core** | **Rendering** | Phase 2.5 진행 | 렌더링 파이프라인, 레이어 합성 | [v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0) |
| **Core** | **UI** | Phase 2.5 진행 (v1.1 갱신) | 단일 Activity + Compose Navigation, Library/Editor 화면 | [v1.1](/Docs/HLD/Modules/UI/ui-module-hld-v1.1) |
| **Content** | **Handwriting** | Phase 2.5 진행 | 손글씨 입력, 스트로크 | [v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0) |
| **Content** | **Shape** | Phase 3 계획 | 도형 생성/편집 | [v1.3](/Docs/HLD/Modules/Shape/shape-module-hld-v1.3) |
| **Content** | **Image** | Phase 3 계획 | 이미지 삽입/변형 | [v1.0](/Docs/HLD/Modules/Image/image-module-hld-v1.0) |
| **Content** | **Math Formula** | Phase 3 계획 | LaTeX 수식 렌더링 | (Phase 3 예정) |
| **Infrastructure** | **Library** *(신규 v1.1)* | Phase 2.5 진행 | 다중 문서 관리, 메타데이터 인덱스, 썸네일 | [v1.0](/Docs/HLD/Modules/Library/library-module-hld-v1.0) |

### 3.4 모듈 의존성

```mermaid
flowchart TD
    MA[MainActivity<br/>NavHost]
    LS[LibraryScreen]
    ES[EditorScreen]
    LVM[LibraryViewModel]
    LR[LibraryRepository]
    TC[ThumbnailCache]
    VM[Editor ViewModels]
    DM_M[DocumentManager<br/>NavGraph scoped]
    TE[TextEditorEngine]
    HW[HandwritingEngine]
    PC[PositionCalculator]
    LE[LayoutEngine]
    RP[RenderingPipeline]
    TR[TextRenderer]
    DR[DocumentRepository]
    DS[DocumentSerializer]
    FM[FileManager]

    MA --> LS
    MA --> ES

    LS --> LVM
    LVM --> LR
    LR --> TC
    LR --> DR

    ES --> VM
    VM --> DM_M
    DM_M --> TE
    DM_M --> HW
    VM --> DR

    TE --> PC
    HW --> PC
    PC --> LE

    RP --> TR
    RP --> LE

    DR --> DS
    DR --> FM

    subgraph "Paint 생성 전담"
        TR
    end

    subgraph "좌표 계산 전담"
        PC
    end

    subgraph "Library scope (Application)"
        LVM
        LR
        TC
    end

    subgraph "Editor scope (NavGraph)"
        VM
        DM_M
    end

    style TR fill:#ffe0b2
    style PC fill:#c8e6c9
    style LR fill:#fffde7
    style LVM fill:#fffde7
    style TC fill:#fffde7
    style MA fill:#e3f2fd
```

**핵심 의존성 원칙**:
1. **PositionCalculator**: 모든 좌표 변환 전담 (다른 모듈에서 수동 계산 금지)
2. **TextRenderer**: 모든 Paint 생성 전담 (SRP 원칙)
3. **단방향 의존**: 상위 레이어 → 하위 레이어만 허용
4. **Library → Document Management 의존** (DIP): Library는 `DocumentRepository` 인터페이스를 통해서만 단일 문서 I/O를 위임. 컬렉션 인덱스는 Library 자체 관리.
5. **DocumentManager 라이프사이클**: v1.0의 Singleton → v1.1의 **EditorScreen NavGraph scoped**. Library 진입 시 dispose, Editor 진입 시 재생성. 이는 다중 문서 패러다임의 핵심 경계 결정.

### 3.5 Navigation 아키텍처 (v1.1 신설)

Docunote v1.1는 **단일 Activity + Compose Navigation** 패턴을 채택합니다.

```mermaid
flowchart LR
    Launcher[앱 런처<br/>ACTION_MAIN]
    DnoteVIEW[".dnote VIEW intent<br/>ACTION_VIEW"]

    subgraph MainActivity["MainActivity (단일 Activity)"]
        NavHost[NavHost]
        subgraph Routes["NavGraph Routes"]
            R_LIB["library<br/>(start destination)"]
            R_ED["editor/{itemId}"]
        end
        NavHost --> R_LIB
        NavHost --> R_ED
    end

    Launcher --> NavHost
    DnoteVIEW -->|deep link| R_ED

    R_LIB -->|tap item / new / import| R_ED
    R_ED -->|popBackStack / Up| R_LIB

    style MainActivity fill:#e3f2fd
    style R_LIB fill:#fffde7
    style R_ED fill:#e8eaf6
```

**핵심 결정**:
- **MainActivity 단일 Activity**: v1.0의 `EditorActivity` 이름 변경. AndroidManifest의 `LAUNCHER` 및 `.dnote VIEW intent-filter` 모두 `MainActivity`로 이동.
- **NavHost start destination = `library`**: 앱 첫 진입 시 LibraryScreen 표시.
- **`.dnote VIEW intent` 처리**: deep link로 `editor/{itemId}` 직접 진입 (Library를 import 후 itemId 전달).
- **Back stack 정책**: Editor → Up navigation 시 LibraryScreen으로 복귀.
- **ViewModel scope**: LibraryViewModel은 `library` destination scope, 6개 Editor ViewModel + DocumentManager + EditorDependencies는 `editor/{itemId}` destination scope (NavGraph scoping). 문서 전환 시 Editor scope dispose → recreate.

---

## 4. 데이터 흐름

### 4.1 Library 진입 → Editor 전환 (v1.1 신설)

```mermaid
sequenceDiagram
    participant User as 사용자
    participant LS as LibraryScreen
    participant LVM as LibraryViewModel
    participant LR as LibraryRepository
    participant Idx as library_index.json
    participant Nav as NavController
    participant ES as EditorScreen
    participant DM as DocumentManager (NavGraph scoped)
    participant DR as DocumentRepository

    User->>LS: 앱 시작 (LAUNCHER)
    LS->>LVM: observeLibrary()
    LVM->>LR: list()
    LR->>Idx: 인덱스 로드
    Idx-->>LR: List<LibraryItem>
    LR-->>LVM: StateFlow<List<LibraryItem>>
    LVM-->>LS: 항목 표시 (썸네일 + 메타)

    User->>LS: 항목 탭
    LS->>Nav: navigate("editor/{itemId}")
    Nav->>ES: 진입 (NavGraph scope 생성)
    ES->>DM: openDocument(itemId)
    DM->>LR: resolveSourceUri(itemId)
    LR-->>DM: SAF URI / 내부 경로
    DM->>DR: loadDocument(uri)
    DR-->>DM: Document
    DM-->>ES: documentState 갱신
    ES-->>User: 편집 화면 표시
```

### 4.2 문서 저장 + 썸네일 생성 (v1.1 신설)

```mermaid
sequenceDiagram
    participant User as 사용자
    participant ES as EditorScreen
    participant DM as DocumentManager
    participant DR as DocumentRepository
    participant LR as LibraryRepository
    participant TG as ThumbnailGenerator (BG coroutine)
    participant TC as ThumbnailCache
    participant Idx as library_index.json

    User->>ES: 저장 요청
    ES->>DM: save()
    DM->>DR: saveDocument(document, uri)
    DR-->>DM: Success
    DM->>LR: notifyDocumentSaved(itemId, modifiedAt)
    LR->>Idx: 인덱스 갱신 (modifiedAt)

    par 백그라운드 썸네일
        LR->>TG: generateAsync(itemId, document)
        TG->>TG: Bitmap.createBitmap → Canvas → RenderingPipeline.render
        TG->>TC: store(itemId, bitmap)
        TC-->>LR: thumbnailUri
        LR->>Idx: 인덱스 갱신 (thumbnailUri)
    and 사용자 조작 계속
        DM-->>ES: SavingState.Saved
    end
```

### 4.3 문서 로드/저장 (단일 Document 시나리오)

```mermaid
sequenceDiagram
    participant User as 사용자
    participant Pres as Presentation Layer
    participant SAF as SAF Dialog
    participant Repo as DocumentRepository
    participant Ser as Serializer
    participant FS as File System

    User->>Pres: 문서 열기 요청
    Pres->>SAF: OPEN_DOCUMENT 실행
    SAF->>User: 파일 선택 다이얼로그
    User->>SAF: 파일 선택
    SAF->>Repo: URI 반환
    Repo->>FS: ContentResolver로 읽기
    FS->>Ser: JSON 데이터
    Ser->>Repo: Document 객체
    Note over Ser: Kotlinx Serialization<br/>부모 참조 Reflection 복원
    Repo->>Pres: Document 반환
    Pres->>User: 화면 표시
```

### 4.4 텍스트 입력 흐름

```mermaid
sequenceDiagram
    participant User as 사용자
    participant View as MainEditorView
    participant PC as PositionCalculator
    participant TE as TextEditorEngine
    participant LE as LayoutEngine
    participant RP as RenderingPipeline

    User->>View: 화면 터치 (x, y)
    View->>PC: hitTest(x, y)
    PC->>PC: Run 레벨 정밀 Hit Test
    PC->>View: DocumentPosition<br/>(section, paragraph, run, offset)
    View->>TE: setCursor(position)

    User->>View: 텍스트 입력
    View->>TE: insertText(text)
    TE->>TE: Run 자동 병합/분할
    TE->>LE: invalidate(paragraph)
    LE->>RP: Baseline 캐시 제거
    RP->>View: requestRender()
    View->>User: 화면 갱신
```

### 4.5 손글씨 입력 흐름

```mermaid
sequenceDiagram
    participant User as 사용자
    participant View as HandwritingLayer
    participant PC as PositionCalculator
    participant SE as StrokeEngine
    participant Doc as Document

    User->>View: 터치 시작 (x, y, pressure)
    View->>PC: screenToDocument(x, y)
    PC->>SE: startStroke(docX, docY, pressure)

    loop 터치 이동
        User->>View: 터치 이동 (x, y, pressure)
        View->>PC: screenToDocument(x, y)
        PC->>SE: continueStroke(docX, docY, pressure)
    end

    User->>View: 터치 종료
    SE->>SE: endStroke()
    SE->>Doc: DrawingElement 추가
    Doc->>View: 렌더링 요청
```

### 4.6 렌더링 파이프라인

```mermaid
flowchart LR
    subgraph Input["입력 데이터"]
        Doc[Document]
        Cursor[Cursor Position]
        Composing[IME Composing]
    end

    subgraph Pipeline["RenderingPipeline"]
        VP[ViewportManager<br/>가시 영역 필터링]
        Cache[RenderCache<br/>무효화 추적]
        BL[Baseline Cache<br/>위치 캐싱]
    end

    subgraph Renderers["렌더러"]
        TR[TextRenderer<br/>텍스트 + 서식]
        CR[CursorRenderer<br/>커서 + 깜박임]
        HR[HandwritingRenderer<br/>스트로크]
    end

    subgraph Output["출력"]
        Canvas[Canvas]
        Screen[화면]
    end

    Doc --> VP
    VP --> Cache
    Cache --> BL
    BL --> TR
    Cursor --> CR
    TR --> Canvas
    CR --> Canvas
    HR --> Canvas
    Canvas --> Screen

    style Pipeline fill:#fff3e0
    style Renderers fill:#e8f5e9
```

---

## 5. 기술 스택

### 5.1 개발 환경

| 항목 | 버전 | 비고 |
|------|------|------|
| **언어** | Kotlin 2.0.21 | K2 컴파일러 |
| **JVM** | Java 11 | - |
| **빌드** | Gradle 9.2.0 + AGP 8.13.0 | Kotlin DSL |
| **IDE** | Android Studio | - |

### 5.2 핵심 라이브러리

```mermaid
mindmap
  root((기술 스택))
    UI
      Jetpack Compose BOM 2024.09.03
      Material 3
      Custom Views + Canvas API
    아키텍처
      Lifecycle ViewModel 2.8.7
      Coroutines 1.9.0
      StateFlow/SharedFlow
    DI
      Koin
    직렬화
      Kotlinx Serialization 1.7.3
    그래픽
      Canvas API
      Path API
      Matrix API
      Android Ink API 1.0.0-alpha01
    테스트
      JUnit 4.13.2
      MockK 1.13.8
      Espresso 3.7.0
```

### 5.3 데이터 저장 방식

| Phase | 형식 | 기술 |
|-------|------|------|
| Phase 1 | JSON | Kotlinx Serialization |
| Phase 2.5+ | **.dnote** (Docunote 독자 규격) | ZIP 컨테이너 + JSON parts (DOCUNOTE-120 ~ 129) |
| Phase 3+ (Export) | PDF (단방향) | DOCUNOTE-99 예정 |

**파일 접근**: Storage Access Framework (SAF)
- ContentResolver 기반 URI I/O
- 사용자 저장 위치 선택 가능
- Android 11+ Scoped Storage 완전 대응

**상세 형식 명세**: [.dnote Format Specification v1.0](/Docs/Specs/dnote/dnote-format-spec-v1.0)

---

## 6. 주요 설계 결정

### 6.1 아키텍처 패턴 선택

**결정**: Clean Architecture + MVVM

**근거**:
- 테스트 가능성 (80%+ 커버리지 목표)
- 모듈 독립성
- 장기 유지보수성

**Trade-off**:
- 초기 보일러플레이트 증가
- 인터페이스/추상화 레이어 복잡도

### 6.2 파일 형식 (.dnote — Docunote 독자 규격)

**결정 (DOCUNOTE-120)**: ISO/IEC 29500 (.docx) 완전 준수 폐기 → Docunote 독자 형식 (.dnote) 채택

**근거**:
- ISO/IEC 29500 (5,000+ 페이지) 완전 준수의 비용 대비 ROI 낮음 (노트 앱 컨텍스트)
- 손글씨/브러시 프로파일 등 Docunote 고유 기능 보존 우선
- Docunote ↔ Docunote 양방향 교환에 집중
- 외부(MS Word/Google Docs) 호환은 PDF Export(단방향, DOCUNOTE-99)로 분리

**호환성 범위**:

| 시나리오 | 지원 |
|---|:---:|
| Docunote ↔ Docunote (양방향) | O |
| Docunote → PDF (단방향) | O (DOCUNOTE-99 예정) |
| Docunote ↔ MS Word/.docx | X |

**컨테이너 구조 (요약)**:
- ZIP 컨테이너 + JSON parts
- `mimetype` entry (EPUB 방식 매직 바이트, `application/vnd.docunote.document+zip`)
- `manifest.json` (메타데이터, parts 인덱스, SHA-256 체크섬)
- `document.json` (Document → Section → Paragraph 직렬화, ParagraphElement 다형 직렬화 `classDiscriminator = "type"`)
- `media/*` (이미지 등 바이너리 분리, STORED)

```mermaid
graph TD
    subgraph "dnote_container [.dnote (ZIP container)]"
        Mime["mimetype<br/>STORED"]
        Manifest["manifest.json<br/>DEFLATED"]
        Doc["document.json<br/>DEFLATED"]
        Media["media/*<br/>STORED"]
    end

    subgraph "doc_struct [Document Structure (in document.json)]"
        DocModel[Document]
        Sec[Section]
        Para[Paragraph]
        DocModel --> Sec
        Sec --> Para
    end

    subgraph "para_elements [Paragraph Elements (sealed)]"
        Run["Run (type=run)<br/>텍스트"]
        Draw["DrawingElement (type=drawing)<br/>손글씨"]
        Shape["ShapeElement (type=shape)<br/>도형"]
        Img["ImageElement (type=image)<br/>이미지 참조"]
        Para --> Run
        Para --> Draw
        Para --> Shape
        Para --> Img
        Img -.referenceKey.-> Media
    end

    style DocModel fill:#e8eaf6
    style Sec fill:#c5cae9
    style Para fill:#9fa8da
    style Mime fill:#fff8e1
    style Manifest fill:#fffde7
    style Doc fill:#fffde7
    style Media fill:#fff8e1
```

**상세 형식 명세**: [.dnote Format Specification v1.0](/Docs/Specs/dnote/dnote-format-spec-v1.0)

**호환성 정책 요약**:
- Semver Major.Minor 버전 (Loose 호환성: Major 일치 시 로드 가능)
- Forward compatibility: 알 수 없는 part 무시, `ignoreUnknownKeys=true` 로 알 수 없는 필드 무시
- Atomic write: cache 디렉토리 tmp 작성 → 사용자 URI 복사 (실패 시 사용자 데이터 보호)

### 6.3 좌표 시스템 (EMU)

**결정**: EMU (English Metric Unit) 사용

| 단위 | EMU 값 |
|------|--------|
| 1 inch | 914,400 |
| 1 cm | 360,000 |
| 1 pt | 12,700 |

**변환 함수**:
- `pixelToEMU(pixel, dpi)`: 화면 픽셀 → EMU
- `emuToPixel(emu, dpi)`: EMU → 화면 픽셀
- `pointsToPixels(points, dpi)`: 포인트 → 픽셀

### 6.4 직렬화 (Kotlinx Serialization)

**결정**: Gson → Kotlinx Serialization 마이그레이션

**근거**:
- Kotlin 네이티브, Reflection 최소화
- 타입 안전성 (Compile-time 체크)
- Multiplatform 확장 가능성

**구현 특징**:
- `@Serializable`: 직렬화 대상 마킹
- `@Transient`: 부모 참조 제외 (순환 참조 방지)
- `FontFamilySerializer`: 커스텀 Serializer (역호환성)
- Reflection 기반 부모 참조 자동 복원

### 6.5 파일 접근 (SAF)

**결정**: External Storage 직접 접근 → Storage Access Framework

**근거**:
- Android 11+ Scoped Storage 대응
- 권한 불필요
- 사용자 저장 위치 선택 가능

---

## 7. 성능 전략

### 7.1 Phase별 성능 목표

| 항목 | Phase 1 | Phase 2 | Phase 2.5 | Phase 3 |
|------|---------|---------|-----------|---------|
| **FPS** | 30Hz+ | 60Hz | 120Hz 검증 | 120Hz |
| **프레임 시간** | <33ms | <16ms | <8.3ms | <8.3ms |
| **메모리** | <300MB | <250MB | <200MB | <200MB |
| **앱 시작** | <2초 | <1.5초 | <1초 | <1초 |

### 7.2 최적화 전략

```mermaid
mindmap
  root((성능 최적화))
    렌더링
      뷰포트 기반 부분 렌더링
      Dirty Rect 추적
      Baseline 캐싱
    메모리
      DPI 캐싱
      Paint 풀링 Phase 2+
      Typeface 캐싱 Phase 2+
    계산
      Run 레벨 정밀 Hit Test
      Lazy 초기화
    하드웨어
      Hardware Acceleration Phase 3
      RenderScript/Vulkan Phase 3
```

---

## 8. 보안 및 품질

### 8.1 보안 전략

| Phase | 전략 |
|-------|------|
| Phase 1-2 | 로컬 저장 전용, SAF 권한 관리 |
| Phase 2+ | 암호화 저장 (Android Keystore) |
| Phase 3+ | 전송 암호화 (TLS 1.3), GDPR 준수 |

### 8.2 테스트 전략

| 테스트 유형 | 대상 | 도구 |
|-------------|------|------|
| **단위 테스트** | Domain Layer, ViewModel, Serializer | JUnit, MockK |
| **통합 테스트** | File I/O, Rendering Pipeline | AndroidX Test |
| **UI 테스트** | 사용자 시나리오 | Espresso, Compose UI Test |
| **성능 테스트** | FPS, 메모리 | Android Profiler |

---

## 9. 향후 계획

### 9.1 Phase 로드맵

```mermaid
timeline
    title Docunote Development Roadmap

    Phase 1 : 텍스트 편집 기반 (완료)
           : JSON 저장/불러오기
           : 기본 서식 (Bold, Italic, Underline)
           : FontFamily enum
           : SAF 통합

    Phase 2 : 손글씨 통합 (완료)
           : Android Ink API
           : DrawingML 직렬화
           : 레이어 합성

    Phase 2.5 : 완성도 향상 (진행 중)
             : Jetpack Compose 마이그레이션
             : 120Hz 렌더링 검증
             : 추가 서식 기능
             : Library Module + 다중 문서 (DOCUNOTE-131)
             : 단일 Activity + Compose Navigation
             : .dnote 자체 형식 채택 (DOCUNOTE-120 ~ 129)

    Phase 3 : 고급 기능 (계획)
           : 도형, 이미지, 수식
           : PDF Export 단방향 (DOCUNOTE-99)
           : Undo/Redo 완전 구현
```

---

## 10. 관련 문서

### 10.1 Module HLD

| 모듈 | 문서 링크 | 상태 |
|------|-----------|------|
| Document Management | [document-management-module-hld-v1.1](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.1) | v1.1 (다중 문서 라이프사이클 반영) |
| Text Editor | [text-editor-module-hld-v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0) | 완료 |
| Handwriting | [handwriting-module-hld-v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0) | 완료 |
| Layout | [layout-module-hld-v1.2](/Docs/HLD/Modules/Layout/layout-module-hld-v1.2) | 완료 |
| Rendering | [rendering-module-hld-v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0) | 완료 |
| UI | [ui-module-hld-v1.1](/Docs/HLD/Modules/UI/ui-module-hld-v1.1) | v1.1 (Compose Navigation 반영) |
| **Library** *(신규)* | [library-module-hld-v1.0](/Docs/HLD/Modules/Library/library-module-hld-v1.0) | v1.0 (DOCUNOTE-131) |
| Shape | [shape-module-hld-v1.3](/Docs/HLD/Modules/Shape/shape-module-hld-v1.3) | Phase 3 진행 |
| Image | [image-module-hld-v1.0](/Docs/HLD/Modules/Image/image-module-hld-v1.0) | Phase 3 진행 |
| Math Formula | (Phase 3 예정) | 미작성 |

### 10.2 LLD (Low-Level Design)

| 문서 | 링크 |
|------|------|
| 기존 HLD v0.12 (참조용) | [/Docs/NEED_TO_UPDATE-DONT_REFER/HLD/docunote-hld-0.12](/Docs/NEED_TO_UPDATE-DONT_REFER/HLD/docunote-hld-0.12) |
| LLD 문서 목록 | [/Docs/LLD](/Docs/LLD) |

### 10.3 외부 참조

| 참조 | 설명 |
|------|------|
| .dnote Format Specification v1.0 | Docunote 독자 파일 형식 명세 ([/Docs/Specs/dnote/dnote-format-spec-v1.0](/Docs/Specs/dnote/dnote-format-spec-v1.0)) |
| Material Design 3 | UI/UX 디자인 가이드라인 |
| Android Ink API | 손글씨 입력 라이브러리 |
| EPUB 3 (참조 형식) | mimetype entry 관례 차용 (ZIP 첫 entry, STORED) |
| RFC 6838 | MIME vendor tree (`vnd.docunote`) |

---

## 11. 문서 승인

**작성자**: design-architect (Claude)
**검토자**: (검토 후 추가)
**승인자**: (승인 후 추가)
**승인일**: (승인 후 추가)

---

**문서 종료**
