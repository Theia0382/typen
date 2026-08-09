# Image Module - High-Level Design (HLD)

## 1. 문서 정보

| 항목 | 내용 |
|------|------|
| **문서 버전** | v1.0 |
| **작성일** | 2026-03-31 |
| **작성자** | Claude (design-architect) |
| **Jira Issue** | [DOCUNOTE-22](https://starpiecenet.atlassian.net/browse/DOCUNOTE-22) |
| **상태** | 초안 |

### 변경 이력

| 버전 | 날짜 | 작성자 | 변경 내용 |
|------|------|--------|----------|
| v1.0 | 2026-03-31 | Claude (design-architect) | 초기 작성 - Investigation 보고서 기반, 도형 모듈 패턴 + 공유 인프라 채택 |

---

## 2. 모듈 개요

### 2.1 목적 및 책임

Image Module은 Docunote의 이미지 삽입, 편집 및 렌더링을 담당하는 모듈입니다.

**핵심 책임**:
- 이미지 삽입 (SAF 갤러리, 카메라 Intent, 클립보드)
- 이미지 변환 (이동, 크기 조절, 회전)
- Canvas 기반 Bitmap 렌더링
- Document 구조 통합 (`ImageElement`로 Paragraph에 저장)
- EMU 좌표계 기반 저장 (.docx 호환성)
- 이미지 히트 테스트 (선택, 편집 핸들)
- Bitmap 메모리 관리 (다운샘플링, LRU 캐시, OOM 방지)
- Base64 인라인 직렬화 (JSON Phase)

### 2.2 범위

**포함 (In Scope)**:
- 이미지 도메인 모델 (ImageElement, ImageTransform, ImageSource)
- 이미지 관리 엔진 (ImageEngine)
- 이미지 렌더링 (ImageRenderer - 하이브리드 렌더링)
- Compose ImageLayer (편집 핸들 렌더링)
- RenderingPipeline 확장 (완성된 이미지 렌더링)
- 이미지 입력 처리 (SAF ActivityResult, 원샷 삽입)
- JSON 직렬화/역직렬화 (Base64 인라인, Kotlinx Serialization)
- 이미지 히트 테스트 및 선택
- Bitmap LRU 캐시 (메모리 관리)
- 삽입 시 다운샘플링 (BitmapFactory.Options)
- Coil 기반 이미지 로딩/디코딩 인프라

**제외 (Out of Scope)**:
- .docx DrawingML 변환 (Phase 3+ docx 모듈 구현 시 추가)
- 이미지 크롭 기능 (Phase 2 확장)
- 이미지 필터/효과 (밝기, 대비, 채도 등)
- Undo/Redo 스택 관리
- 이미지 복제/클립보드 내보내기
- 이미지 그룹화
- GIF/동영상 지원
- 클라우드 이미지 URL 로딩

### 2.3 설계 결정: Option B (도형 모듈 패턴 + 공유 인프라)

이미지 도메인 모델의 핵심 설계 결정으로 **Option B: 도형 모듈 패턴 + 공유 인프라**를 채택합니다.

**결정**: `ParagraphElement` sealed interface의 새로운 구현체로 `ImageElement`를 생성합니다. ShapeElement와 동일한 4-레이어 아키텍처 패턴을 따르되, Transform 및 HandlePosition 등 공통 요소를 재사용합니다.

**선택 근거**:

| 원칙 | 적용 |
|------|------|
| **SRP** | ImageElement는 이미지만, ShapeElement는 도형만, DrawingElement는 손글씨만 담당 |
| **OCP** | 기존 ShapeElement/DrawingElement 코드 수정 불필요 |
| **DIP** | ImageRenderer는 ImageElement 인터페이스에만 의존 |
| **LSP** | 모든 ParagraphElement 구현체는 Paragraph에서 동일하게 처리 |
| **DRY** | HandlePosition, 편집 핸들 렌더링 패턴, Canvas Transform 헬퍼 재사용 |

**대안 비교**:

| 방안 | 장점 | 단점 | 결론 |
|------|------|------|------|
| **A. 완전 미러링** | 독립적, 일관된 구조 | 코드 중복 (Transform, Handle 등) | 부적합 |
| **B. 패턴 + 공유 인프라** | 일관성 + DRY, 완전한 기능 | ShapeTransform 직접 사용 시 의미 불일치 | **채택** |
| **C. 최소 구현** | 빠른 구현 | Phase 2에서 대규모 변경, 아키텍처 불일치 | 부적합 |

**Transform 공유 전략**: `ShapeTransform`을 리네임하지 않고 `ImageElement`에서 별도의 `ImageTransform` data class를 생성합니다 (동일 구조). YAGNI 원칙에 따라 리네임 리팩토링은 보류하되, 향후 공통 `ElementTransform`으로 통합 가능한 구조를 유지합니다.

**HandlePosition 재사용**: `domain/shape/model/HandlePosition.kt`의 8방향 + 회전 핸들을 이미지 편집에도 그대로 사용합니다. 이미지는 항상 바운딩 박스 기반이므로 LINE_START/LINE_END 핸들은 사용하지 않습니다.

---

## 3. 아키텍처

### 3.1 Clean Architecture 내 위치

Image Module은 Shape Module 및 Handwriting Module과 동일한 아키텍처 패턴을 따르며, 4개 레이어에 걸쳐 구성됩니다.

**렌더링 아키텍처**: Docunote의 렌더링은 **Compose UI + RenderingPipeline 순차 렌더링** 구조입니다. DOCUNOTE-110에서 Legacy Layer 시스템이 완전 삭제되어, RenderingPipeline은 순차 렌더링 경로만 존재합니다.

**현재 아키텍처 요약**:
- RenderingPipeline은 단일 인스턴스로 Koin(EditorDependencies)에서 생성됨
- Document를 순회하며 ParagraphElement 타입별로 직접 렌더링 (Run -> TextRenderer, DrawingElement -> HandwritingRenderer, ShapeElement -> ShapeRenderer)
- Image Module 통합 시 ImageElement -> ImageRenderer 위임 경로를 동일 패턴으로 추가

```mermaid
graph TB
    subgraph "Application Layer"
        IVM[ImageViewModel]
    end

    subgraph "Presentation Layer"
        subgraph "Compose UI"
            CIL["ImageLayer (Composable)<br/>편집 핸들 렌더링"]
        end
        subgraph "Rendering"
            IR[ImageRenderer]
            RP["RenderingPipeline<br/>(순차 렌더링)"]
        end
        subgraph "Infrastructure"
            IBC["ImageBitmapCache<br/>(LRU + WeakReference)"]
            ILW["ImageLoaderWrapper<br/>(Coil 추상화)"]
        end
    end

    subgraph "Domain Layer"
        subgraph "Model"
            IE_M[ImageElement]
            IT[ImageTransform]
            IS[ImageSource]
        end
        IEng[ImageEngine]
        IEI[ImageEngineImpl]
    end

    subgraph "Data Layer"
        SER["Kotlinx Serialization<br/>다형적 직렬화<br/>(Base64 인라인)"]
    end

    subgraph "External Dependencies"
        DOC[Document / Paragraph]
        CS[CoordinateSystem]
        PC[PositionCalculator]
        PEMU["PointEMU / RectEMU<br/>(Layout Module)"]
        HP["HandlePosition<br/>(Shape Module)"]
        COIL["Coil ImageLoader<br/>(외부 라이브러리)"]
    end

    %% Application -> Presentation
    IVM --> CIL
    IVM --> DOC

    %% Compose ImageLayer 렌더링 경로 (편집 핸들만)
    CIL -->|"편집 핸들 직접 렌더링"| IR

    %% 완성된 이미지: TextLayer -> RenderingPipeline -> ImageRenderer
    RP -->|"ImageElement 순회 시"| IR

    %% Presentation -> Domain
    IR --> IE_M
    IR --> IT

    %% Presentation -> Infrastructure
    IR --> IBC
    IBC --> ILW
    ILW --> COIL

    %% Domain 내부
    IEI .-> IEng
    IEI --> IE_M
    IE_M --> IT
    IE_M --> IS

    %% Domain -> External
    IE_M --> DOC
    IE_M --> PEMU
    IE_M --> HP
    IR --> CS
    IR --> PC

    %% Data
    SER --> IE_M
```

### 3.2 렌더링 경로

Handwriting Module(InkLayer) 및 Shape Module(ShapeLayer)의 검증된 하이브리드 렌더링 패턴을 적용합니다.

| 콘텐츠 상태 | 렌더링 경로 | 패턴 대응 |
|------------|-----------|----------|
| **완성된 이미지** | Compose TextLayer -> `nativeCanvas` -> RenderingPipeline.renderDocumentOnlyWithTransform() -> ImageRenderer.renderImageElement() | TextLayer -> RenderingPipeline -> ShapeRenderer.renderShapeElement() |
| **편집 핸들 (선택 시)** | Compose ImageLayer -> `Canvas.nativeCanvas` -> ImageRenderer.renderHandles() | ShapeLayer -> ShapeRenderer.renderHandles() |

**도형 모듈과의 핵심 차이**: 이미지는 "실시간 프리뷰(liveShape)" 개념이 없습니다. 도형은 드래그로 그리는 과정에서 liveShape를 표시하지만, 이미지는 갤러리/카메라에서 선택 후 즉시 완성된 상태로 삽입되는 원샷(one-shot) 동작입니다. 따라서 ImageLayer는 편집 핸들 렌더링만 담당합니다.

### 3.3 핵심 클래스/인터페이스

| 계층 | 클래스/인터페이스 | 책임 |
|------|-----------------|------|
| Application | `ImageViewModel` | 이미지 StateFlow 관리, Document 저장, UI 상태 관리 |
| Presentation | `ImageRenderer` | Canvas API 기반 이미지 렌더링 (Bitmap + 핸들) |
| Presentation | `ImageLayer` (Compose) | Compose 렌더링 레이어 - 선택된 이미지의 편집 핸들 |
| Presentation | `ImageBitmapCache` | Bitmap LRU 캐시 (메모리 관리) |
| Presentation | `ImageLoaderWrapper` | Coil 추상화 레이어 (이미지 로딩/디코딩) |
| Domain | `ImageEngine` | 이미지 CRUD 인터페이스 |
| Domain | `ImageEngineImpl` | ImageEngine 구현체 |
| Domain | `ImageElement` | ParagraphElement 구현체 (이미지 도메인 모델) |
| Domain | `ImageTransform` | 이동, 회전, 크기 조절 변환 |
| Domain | `ImageSource` | 이미지 소스 열거형 (갤러리, 카메라, 클립보드) |
| Domain (Layout) | `PointEMU` | EMU 좌표 점 - Layout Module 소속, Image Module에서 **사용** |
| Domain (Layout) | `RectEMU` | EMU 좌표 사각형 - Layout Module 소속, Image Module에서 **사용** |
| Domain (Shape) | `HandlePosition` | 편집 핸들 위치 - Shape Module 소속, Image Module에서 **재사용** |
| Data | Kotlinx Serialization | ParagraphElement 다형적 직렬화 자동 지원 (Base64 인라인) |

### 3.4 클래스 다이어그램

```mermaid
classDiagram
    %% Domain Layer - Models
    class ParagraphElement {
        <<sealed interface>>
        +String id
        +validate(): Boolean
    }

    class ImageElement {
        +String id
        +String imageData (Base64)
        +String mimeType
        +Int originalWidth
        +Int originalHeight
        +ImageTransform transform
        +RectEMU bounds
        +Paragraph? parentParagraph
        +validate(): Boolean
        +updateBounds()
        +containsPoint(x: Int, y: Int): Boolean
        +getHandleAt(x: Int, y: Int): HandlePosition?
        +getHandlePositions(): Map~HandlePosition, PointEMU~
        +getAspectRatio(): Float
    }

    class ImageTransform {
        +Int offsetX
        +Int offsetY
        +Float rotation
        +Float scaleX
        +Float scaleY
        +isIdentity(): Boolean
        +apply(point: PointEMU): PointEMU
        +combine(other: ImageTransform): ImageTransform
    }

    class ImageSource {
        <<enumeration>>
        GALLERY
        CAMERA
        CLIPBOARD
    }

    class PointEMU {
        <<Layout Module>>
        +Int x
        +Int y
    }

    class RectEMU {
        <<Layout Module>>
        +Int left
        +Int top
        +Int right
        +Int bottom
    }

    class HandlePosition {
        <<Shape Module>>
        TOP_LEFT
        TOP_CENTER
        TOP_RIGHT
        MIDDLE_LEFT
        MIDDLE_RIGHT
        BOTTOM_LEFT
        BOTTOM_CENTER
        BOTTOM_RIGHT
        ROTATION
    }

    %% Domain Layer - Engine
    class ImageEngine {
        <<interface>>
        +insertImage(imageData: String, mimeType: String, width: Int, height: Int, targetParagraph: Paragraph): ImageElement
        +getImage(imageId: String): ImageElement?
        +getImagesInParagraph(paragraph: Paragraph): List~ImageElement~
        +applyTransform(imageId: String, transform: ImageTransform)
        +deleteImage(imageId: String): Boolean
        +findImageAt(x: Int, y: Int, document: Document): ImageElement?
    }

    class ImageEngineImpl {
        -Document document
    }

    %% Presentation Layer
    class ImageRenderer {
        -Float dpi
        -ImageBitmapCache bitmapCache
        +renderImageElement(canvas: NativeCanvas, element: ImageElement)
        +renderHandles(canvas: NativeCanvas, element: ImageElement)
        +invalidateCache(imageId: String)
        +clearCache()
    }

    class ImageBitmapCache {
        -Int maxSize
        -LruCache~String, WeakReference~Bitmap~~ cache
        +get(imageId: String): Bitmap?
        +put(imageId: String, bitmap: Bitmap)
        +evict(imageId: String)
        +clear()
        +currentSizeBytes(): Long
    }

    class ImageLoaderWrapper {
        -ImageLoader coilImageLoader
        +loadFromUri(uri: Uri, maxWidth: Int, maxHeight: Int): Bitmap?
        +decodeFromBase64(base64: String): Bitmap?
        +encodeToBase64(bitmap: Bitmap, mimeType: String): String
    }

    class ImageViewModel {
        -ImageEngine imageEngine
        -ImageLoaderWrapper imageLoader
        -MutableStateFlow~ImageMode~ _imageMode
        -MutableStateFlow~String?~ _selectedImageId
        +StateFlow imageMode
        +StateFlow selectedImageId
        +insertImage(contentUri: Uri, paragraph: Paragraph)
        +selectImage(imageId: String)
        +deselectImage()
        +deleteSelectedImage()
        +moveSelectedImage(deltaX: Int, deltaY: Int)
        +resizeSelectedImage(handle: HandlePosition, deltaX: Int, deltaY: Int)
        +rotateSelectedImage(angleDelta: Float)
    }

    class ImageMode {
        <<enumeration>>
        IDLE
        INSERTING
        SELECTED
        MOVING
        RESIZING
        ROTATING
    }

    %% Relationships
    ParagraphElement <|.. ImageElement : implements
    ImageElement --> ImageTransform : contains
    ImageElement --> RectEMU : uses
    ImageElement --> PointEMU : uses
    ImageElement --> HandlePosition : uses
    ImageEngineImpl ..|> ImageEngine : implements
    ImageEngineImpl --> ImageElement : creates
    ImageRenderer --> ImageElement : renders
    ImageRenderer --> ImageBitmapCache : uses
    ImageBitmapCache --> ImageLoaderWrapper : uses
    ImageViewModel --> ImageEngine : uses
    ImageViewModel --> ImageLoaderWrapper : uses
    ImageViewModel --> ImageMode : manages
```

---

## 4. 도메인 모델

### 4.1 ImageElement (ParagraphElement 구현체)

`ImageElement`는 `ParagraphElement` sealed interface의 새로운 구현체입니다. `ShapeElement`(도형) 및 `DrawingElement`(손글씨)와 동일한 계층 위치에서 독립적으로 운영됩니다.

**ParagraphElement 계층 구조**:
```
ParagraphElement (sealed interface)
├── Run (텍스트 조각) - Phase 1
├── DrawingElement (손글씨) - Phase 2
├── ShapeElement (도형) - Phase 3
├── ImageElement (이미지) - Phase 3 <-- 신규
└── MathElement (수식) - Phase 3+ 예정
```

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `id` | String | 요소 고유 ID (UUID) |
| `imageData` | String | Base64 인코딩된 이미지 바이너리 데이터 |
| `mimeType` | String | MIME 타입 ("image/png", "image/jpeg", "image/webp") |
| `originalWidth` | Int | 원본 이미지 너비 (픽셀) |
| `originalHeight` | Int | 원본 이미지 높이 (픽셀) |
| `transform` | ImageTransform | 변환 정보 (이동, 회전, 스케일) |
| `bounds` | RectEMU | 바운딩 박스 (EMU 좌표) |
| `parentParagraph` | Paragraph? | 소속 Paragraph 참조 (@Transient) |

**validate() 규칙**:
- `imageData`가 비어있지 않아야 함
- `originalWidth`와 `originalHeight`가 0보다 커야 함
- `bounds`가 비어있지 않아야 함

**도형 모듈 대비 차이점**:
- `imageData` (Base64 바이너리): 도형에는 없는 대용량 데이터 필드
- `mimeType`: 이미지 포맷 식별용
- `originalWidth`/`originalHeight`: 종횡비 유지 및 메타데이터 보존
- `shapeType`/`geometry`/`style` 없음: 이미지는 항상 직사각형 바운딩 박스

### 4.2 ImageTransform (이미지 변환)

`ShapeTransform`과 동일한 구조의 별도 data class입니다. ISO/IEC 29500의 `a:xfrm` (CT_Transform2D)에 대응합니다.

| 프로퍼티 | 타입 | 기본값 | 설명 |
|---------|------|-------|------|
| `offsetX` | Int | 0 | X 이동량 (EMU) |
| `offsetY` | Int | 0 | Y 이동량 (EMU) |
| `rotation` | Float | 0f | 회전 각도 (도 단위, 시계 방향) |
| `scaleX` | Float | 1f | X 스케일 |
| `scaleY` | Float | 1f | Y 스케일 |

**IDENTITY**: 변환 없음 (`offsetX=0, offsetY=0, rotation=0, scaleX=1, scaleY=1`)

**ShapeTransform과의 관계**: 구조적으로 동일하나 별도 타입으로 정의합니다. YAGNI 원칙에 따라 현재는 리네임/통합하지 않습니다. 향후 공통 타입 필요 시 `ElementTransform`으로 통합하는 리팩토링이 가능합니다.

**기능 메서드**:
- `isIdentity()`: 변환 없음 확인
- `apply(point, pivotX, pivotY)`: 점에 변환 적용 (Scale -> Rotate -> Translate 순서)
- `combine(other)`: 두 변환 결합

### 4.3 ImageSource (이미지 소스 열거형)

이미지가 삽입된 원본 출처를 기록합니다. 직렬화에는 포함하지 않으며, 삽입 흐름에서 UI 분기 및 로깅 용도로만 사용합니다.

| 값 | 설명 |
|----|------|
| `GALLERY` | SAF 갤러리에서 선택 |
| `CAMERA` | 카메라 촬영 |
| `CLIPBOARD` | 클립보드 붙여넣기 |

### 4.4 좌표계

모든 이미지 좌표는 EMU (English Metric Unit)로 저장됩니다.

| 좌표계 | 단위 | 용도 |
|--------|------|------|
| **EMU** | Int | 도메인 모델 저장, .docx 표준 호환 |
| **Screen Pixel** | Float | 렌더링, 입력 이벤트 처리 |

**좌표 타입 소유권**: EMU 좌표 관련 타입(`PointEMU`, `RectEMU`)은 Layout Module(`domain/layout/model/`)에서 정의합니다. Image Module은 이들을 import하여 사용하며, 자체적으로 좌표 타입을 정의하지 않습니다.

**좌표 변환**: 반드시 `CoordinateSystem` 및 `PositionCalculator`를 통해서만 수행합니다.
- 입력 시: `CoordinateSystem.pixelToEMU(pixel, dpi)` (Screen -> EMU)
- 렌더링 시: `CoordinateSystem.emuToPixel(emu, dpi)` (EMU -> Screen)

### 4.5 이미지 바운딩 박스 계산

이미지의 `bounds`는 삽입 시 원본 크기를 EMU로 변환하여 초기 설정합니다.

**초기 bounds 계산**:
```
boundsWidth (EMU) = originalWidth (px) / dpi * 914400
boundsHeight (EMU) = originalHeight (px) / dpi * 914400
```

**종횡비 제약**: 이미지는 기본적으로 원본 종횡비를 유지합니다. `scaleX`와 `scaleY`를 동일한 비율로 조절하여 비율 왜곡을 방지합니다. 사용자가 명시적으로 자유 변형(free transform)을 선택한 경우에만 독립 스케일을 허용합니다.

---

## 5. 모듈 구조

### 5.1 패키지 구조

```
com.starpiece.docunote/
├── domain/
│   ├── document/model/
│   │   └── ImageElement.kt               # ParagraphElement 구현체
│   └── image/
│       ├── ImageEngine.kt                # 이미지 CRUD 인터페이스
│       ├── ImageEngineImpl.kt            # ImageEngine 구현체
│       └── model/
│           ├── ImageTransform.kt         # 변환 정보 (이동, 회전, 스케일)
│           └── ImageSource.kt            # 이미지 소스 열거형
├── application/
│   └── viewmodel/
│       └── ImageViewModel.kt            # 이미지 상태 관리
├── presentation/
│   ├── image/
│   │   ├── rendering/
│   │   │   └── ImageRenderer.kt         # Canvas 기반 이미지 렌더링
│   │   ├── cache/
│   │   │   └── ImageBitmapCache.kt      # Bitmap LRU 캐시
│   │   └── loader/
│   │       └── ImageLoaderWrapper.kt    # Coil 추상화 레이어
│   └── compose/
│       └── editor/
│           └── layers/
│               └── ImageLayer.kt        # Compose 렌더링 레이어 (편집 핸들)
└── di/
    └── EditorDependencies.kt            # ImageEngine, ImageRenderer 추가
```

### 5.2 Shape Module과의 구조 병렬성

| Shape Module | Image Module | 역할 |
|-------------|-------------|------|
| `domain/document/model/ShapeElement.kt` | `domain/document/model/ImageElement.kt` | 도메인 모델 |
| `domain/shape/model/ShapeType.kt` | `domain/image/model/ImageSource.kt` | 타입 열거형 |
| `domain/shape/model/ShapeStyle.kt` | *(해당 없음)* | 이미지에 별도 스타일 불필요 |
| `domain/shape/model/ShapeGeometry.kt` | *(해당 없음)* | 이미지는 항상 직사각형 |
| `domain/shape/model/ShapeTransform.kt` | `domain/image/model/ImageTransform.kt` | 아핀 변환 |
| `domain/shape/model/HandlePosition.kt` | *(재사용)* | **편집 핸들 공유** |
| `domain/shape/ShapeEngine.kt` | `domain/image/ImageEngine.kt` | 엔진 인터페이스 |
| `domain/shape/ShapeEngineImpl.kt` | `domain/image/ImageEngineImpl.kt` | 엔진 구현 |
| `presentation/shape/rendering/ShapeRenderer.kt` | `presentation/image/rendering/ImageRenderer.kt` | 렌더러 |
| *(해당 없음)* | `presentation/image/cache/ImageBitmapCache.kt` | **이미지 고유** |
| *(해당 없음)* | `presentation/image/loader/ImageLoaderWrapper.kt` | **이미지 고유** |
| `presentation/compose/editor/layers/ShapeLayer.kt` | `presentation/compose/editor/layers/ImageLayer.kt` | Compose 레이어 |
| `application/viewmodel/ShapeViewModel.kt` | `application/viewmodel/ImageViewModel.kt` | ViewModel |

### 5.3 도형 모듈에서 재사용하는 요소

| 요소 | 위치 | 재사용 방식 |
|------|------|-----------|
| `HandlePosition` | `domain/shape/model/HandlePosition.kt` | 직접 import (8방향 + 회전 핸들) |
| 편집 핸들 렌더링 패턴 | `ShapeRenderer.renderHandles()` | 동일 로직 패턴 참조 |
| Canvas Transform 헬퍼 | `ShapeLayer` 내 `withShapeTransform()` | 동일 패턴 적용 |
| ViewModel 상태 머신 | `ShapeMode` enum | `ImageMode` enum으로 패턴 복제 |
| EditorCanvas 제스처 핸들링 | `shapeDragMode` 패턴 | `imageDragMode` 패턴으로 적용 |
| DI 모듈 패턴 | `ViewModelModule.kt` Factory | 동일 패턴으로 등록 |

---

## 6. 인터페이스 설계

### 6.1 ImageEngine 인터페이스

이미지의 생성, 조회, 수정, 삭제를 담당하는 도메인 레이어 인터페이스입니다.

```kotlin
interface ImageEngine {
    // 삽입
    fun insertImage(
        imageData: String,      // Base64 인코딩된 이미지 데이터
        mimeType: String,       // MIME 타입
        originalWidth: Int,     // 원본 너비 (px)
        originalHeight: Int,    // 원본 높이 (px)
        targetParagraph: Paragraph
    ): ImageElement

    // 조회
    fun getImage(imageId: String): ImageElement?
    fun getImagesInParagraph(paragraph: Paragraph): List<ImageElement>

    // 수정
    fun applyTransform(imageId: String, transform: ImageTransform)

    // 삭제
    fun deleteImage(imageId: String): Boolean

    // 히트 테스트
    fun findImageAt(x: Int, y: Int, document: Document): ImageElement?
}
```

**책임 범위**:
- Document 구조와의 통합 (Paragraph.addElement/removeElement)
- 이미지 유효성 검증
- 바운딩 박스 자동 계산 (원본 크기 -> EMU 변환)
- copy() + removeElement/addElement 불변 패턴 (ShapeEngineImpl과 동일)

**의존성**: `Document` (도메인 엔티티)

### 6.2 ImageRenderer

Canvas API를 사용하여 이미지를 렌더링하는 Presentation 레이어 클래스입니다.

```kotlin
class ImageRenderer(
    private val dpi: Float,
    private val bitmapCache: ImageBitmapCache
) {
    /**
     * 완성된 이미지 렌더링 (RenderingPipeline에서 호출)
     *
     * RenderingPipeline.renderDocumentOnlyWithTransform() 내부에서
     * ImageElement를 순회하며 호출합니다.
     * Canvas는 android.graphics.Canvas (nativeCanvas)입니다.
     * TransformState는 RenderingPipeline이 이미 적용한 상태입니다.
     */
    fun renderImageElement(canvas: Canvas, element: ImageElement)

    /**
     * 선택된 이미지의 편집 핸들 렌더링 (Compose ImageLayer에서 직접 호출)
     */
    fun renderHandles(canvas: Canvas, element: ImageElement)

    // 캐시 관리
    fun invalidateCache(imageId: String)
    fun clearCache()
}
```

**렌더링 전략**:
- **Bitmap 캐시**: Base64 -> Bitmap 디코딩 결과를 LRU 캐시에 보관. 렌더링 시 캐시 히트하면 디코딩 없이 즉시 렌더링
- **Canvas.drawBitmap()**: EMU -> Pixel 변환 후 대상 Rect에 Bitmap 렌더링
- **Transform 적용**: `Canvas.save()` -> `Canvas.translate/rotate/scale` -> `drawBitmap` -> `Canvas.restore()` 패턴
- **뷰포트 기반 스킵**: 이미지 bounds가 뷰포트 밖이면 렌더링 생략
- **TransformState**:
  - 완성된 이미지: RenderingPipeline이 Canvas Transform 적용 후 호출 (ImageRenderer는 Transform 무관)
  - 편집 핸들: Compose ImageLayer가 Canvas Transform 적용 후 호출

### 6.3 ImageBitmapCache

Bitmap 메모리를 효율적으로 관리하는 LRU 캐시입니다.

```kotlin
class ImageBitmapCache(
    private val maxSizeBytes: Long = DEFAULT_MAX_SIZE_BYTES
) {
    fun get(imageId: String): Bitmap?
    fun put(imageId: String, bitmap: Bitmap)
    fun evict(imageId: String)
    fun clear()
    fun currentSizeBytes(): Long

    companion object {
        /** 기본 최대 캐시 크기: 50MB */
        const val DEFAULT_MAX_SIZE_BYTES = 50L * 1024 * 1024
    }
}
```

**설계 패턴**: `ShapeRenderer.pathCache` (LRU + WeakReference) 패턴을 참조하되, Bitmap은 크기가 크므로 바이트 기반 크기 제한을 추가합니다.

**Eviction 전략**:
- LRU (Least Recently Used): 가장 오래 사용하지 않은 항목부터 제거
- 크기 기반: 총 캐시 크기가 `maxSizeBytes`를 초과하면 LRU 순서로 제거
- `WeakReference`: 메모리 압박 시 GC가 회수 가능

### 6.4 ImageLoaderWrapper

Coil 라이브러리를 캡슐화하여 이미지 로딩/디코딩 인프라를 추상화합니다.

```kotlin
class ImageLoaderWrapper(
    private val context: Context,
    private val coilImageLoader: ImageLoader
) {
    /**
     * Content URI에서 Bitmap 로딩 (SAF 갤러리/카메라)
     *
     * Coil ImageLoader.execute()를 사용하여 비동기 로딩합니다.
     * maxWidth/maxHeight를 지정하여 다운샘플링을 적용합니다.
     */
    suspend fun loadFromUri(uri: Uri, maxWidth: Int, maxHeight: Int): Bitmap?

    /**
     * Base64 문자열에서 Bitmap 디코딩
     *
     * 캐시 미스 시 렌더링을 위해 Base64 -> Bitmap 변환합니다.
     */
    suspend fun decodeFromBase64(base64: String): Bitmap?

    /**
     * Bitmap을 Base64 문자열로 인코딩 (직렬화용)
     */
    fun encodeToBase64(bitmap: Bitmap, mimeType: String): String
}
```

**Coil 추상화 이유**: Coil 3.x가 Alpha 버전이므로 API 변경 시 이 레이어만 수정하면 됩니다. 폴백으로 직접 `BitmapFactory` 구현으로 교체 가능합니다.

### 6.5 ImageViewModel

Application 레이어에서 UI와 도메인 로직을 연결하는 ViewModel입니다.

```kotlin
class ImageViewModel(
    private val imageEngine: ImageEngine,
    private val imageLoader: ImageLoaderWrapper
) : ViewModel() {
    // 상태 (StateFlow)
    val imageMode: StateFlow<ImageMode>
    val selectedImageId: StateFlow<String?>

    // 이미지 삽입 (비동기)
    fun insertImage(contentUri: Uri, paragraph: Paragraph)

    // 이미지 선택/편집
    fun selectImage(imageId: String)
    fun deselectImage()
    fun deleteSelectedImage()

    // 이미지 변환
    fun moveSelectedImage(deltaX: Int, deltaY: Int)
    fun resizeSelectedImage(handle: HandlePosition, deltaX: Int, deltaY: Int)
    fun rotateSelectedImage(angleDelta: Float)
}
```

**ImageMode 상태 머신**:

```mermaid
stateDiagram-v2
    [*] --> IDLE

    IDLE --> INSERTING: insertImage()
    INSERTING --> IDLE: 삽입 완료/실패

    IDLE --> SELECTED: selectImage()
    SELECTED --> IDLE: deselectImage()
    SELECTED --> IDLE: deleteSelectedImage()
    SELECTED --> MOVING: moveSelectedImage()
    SELECTED --> RESIZING: resizeSelectedImage()
    SELECTED --> ROTATING: rotateSelectedImage()

    MOVING --> SELECTED: 이동 완료
    RESIZING --> SELECTED: 크기 조절 완료
    ROTATING --> SELECTED: 회전 완료
```

**도형 모듈 대비 차이**: `DRAWING` 상태가 없고 `INSERTING` 상태가 추가됩니다. 이미지는 그리기 과정이 없으며, 대신 비동기 이미지 로딩/인코딩 과정이 있습니다.

---

## 7. 이미지 삽입 흐름

### 7.1 이미지 소스별 삽입 흐름

#### SAF 갤러리 (GALLERY)

```mermaid
sequenceDiagram
    participant User
    participant InsertTab
    participant EditorScreen
    participant SAF as SAF (System)
    participant IVM as ImageViewModel
    participant ILW as ImageLoaderWrapper
    participant IEng as ImageEngine
    participant Doc as Document

    User->>InsertTab: "이미지 삽입" 버튼 탭
    InsertTab->>EditorScreen: onImageInsertRequested(GALLERY)
    EditorScreen->>SAF: ActivityResultLauncher.launch("image/*")
    SAF->>User: 갤러리 선택 UI
    User->>SAF: 이미지 선택
    SAF->>EditorScreen: onActivityResult(contentUri)
    EditorScreen->>IVM: insertImage(contentUri, currentParagraph)
    IVM->>IVM: imageMode = INSERTING
    IVM->>ILW: loadFromUri(uri, MAX_WIDTH, MAX_HEIGHT)
    ILW->>ILW: Coil ImageRequest 실행
    ILW-->>IVM: Bitmap (다운샘플링 적용)
    IVM->>ILW: encodeToBase64(bitmap, mimeType)
    ILW-->>IVM: base64String
    IVM->>IEng: insertImage(base64, mimeType, width, height, paragraph)
    IEng->>Doc: paragraph.addElement(imageElement)
    IVM->>IVM: imageMode = IDLE
    Note over IVM: StateFlow 갱신 -> 렌더링 트리거
```

#### 카메라 (CAMERA)

카메라 Intent를 통해 촬영된 이미지를 삽입합니다. 흐름은 갤러리와 유사하나 `MediaStore.ACTION_IMAGE_CAPTURE` Intent를 사용합니다.

#### 클립보드 (CLIPBOARD)

`ClipboardManager`에서 이미지 URI를 추출하여 삽입합니다. 텍스트 붙여넣기와 구분하여 이미지 클립 데이터 감지 시 `ImageViewModel.insertImage()`를 호출합니다.

### 7.2 다운샘플링 전략

**삽입 시점**:
1. `BitmapFactory.Options.inJustDecodeBounds = true`로 원본 크기 확인
2. 최대 렌더링 크기(2048x2048) 대비 적절한 `inSampleSize` 계산
3. Coil의 `size(maxWidth, maxHeight)` 파라미터로 자동 다운샘플링 위임

**크기 제한 정책**:
| 항목 | 제한 |
|------|------|
| 이미지 최대 크기 | 5MB (Base64 인코딩 전) |
| 최대 렌더링 해상도 | 2048 x 2048 픽셀 |
| 문서당 이미지 수 | 20개 권장 (성능 가이드라인) |
| Base64 인코딩 후 최대 크기 | ~6.7MB (5MB * 4/3) |

**초과 시 동작**: 이미지가 제한을 초과하면 삽입 전에 자동 리사이즈합니다. 사용자에게 알림을 표시한 후 축소된 이미지를 삽입합니다.

---

## 8. 이미지 저장 전략

### 8.1 Phase 1: Base64 인라인 (JSON)

현재 Phase에서는 Base64 인라인 방식을 사용합니다.

**방식**: 이미지 바이트 데이터를 Base64로 인코딩하여 `ImageElement.imageData` 필드에 문자열로 저장합니다.

**선택 근거**:
| 원칙 | 적용 |
|------|------|
| **YAGNI** | v0.x에서는 대용량 문서 시나리오 제한적 |
| **KISS** | 기존 JSON 직렬화 인프라 그대로 사용, 추가 파일 관리 불필요 |

**장점**:
- 단일 파일: 문서 파일 하나에 모든 데이터 포함
- 구현 단순: Kotlinx Serialization 그대로 사용
- 이동성: 파일 하나만 복사/공유하면 완전한 문서

**단점**:
- 파일 크기 증가: Base64는 원본 대비 33% 크기 증가
- 메모리 부담: JSON 파싱 시 전체 문자열을 메모리에 로드
- 가독성 저하: JSON 디버깅 시 대용량 Base64 문자열

**완화 방안**:
- 이미지 크기 제한 (5MB)
- 삽입 시 다운샘플링 (최대 2048x2048)
- 백그라운드 스레드에서 직렬화 (Coroutines)

### 8.2 Phase 3 마이그레이션 전략: .docx ZIP 구조

.docx 지원 시 이미지는 ZIP 내 별도 파일로 저장됩니다. `ImageElement`의 `imageData` 필드 대신 `imageRef` (relationship ID)를 사용하는 직렬화 레이어를 추가합니다.

```
docx.zip/
├── word/
│   ├── document.xml
│   ├── media/
│   │   ├── image1.png
│   │   └── image2.jpg
│   └── _rels/
│       └── document.xml.rels  (rId -> media/image1.png 매핑)
```

도메인 모델(`ImageElement`)은 변경하지 않고, Document Management Module의 직렬화 레이어에서 Base64 <-> 파일 참조 변환을 처리합니다 (SRP).

---

## 9. 메모리 관리 전략

### 9.1 이미지 렌더링 파이프라인

```
삽입 시:
  Content URI -> Coil ImageLoader -> Bitmap (다운샘플링)
  -> Base64 인코딩 -> ImageElement.imageData (도메인 모델)
  -> Bitmap -> ImageBitmapCache (렌더링 캐시)

렌더링 시:
  ImageElement -> ImageBitmapCache.get(id)
  -> 캐시 히트: Bitmap 바로 사용
  -> 캐시 미스: imageData(Base64) -> Bitmap 디코딩 -> 캐시 저장
  -> Canvas.drawBitmap(bitmap, srcRect, dstRect, paint)
```

### 9.2 Bitmap 캐시 설계

```
ImageBitmapCache (LRU + WeakReference)
├── Key: ImageElement.id
├── Value: WeakReference<Bitmap>
├── MaxSize: 50MB (바이트 기반)
├── Eviction: LRU + 크기 초과 시 가장 오래된 항목 제거
├── 메모리 압박 시: WeakReference를 통해 GC 회수 허용
└── 패턴 참조: ShapeRenderer.pathCache (LRU + WeakReference)
```

### 9.3 메모리 예산

현재 메모리 목표: < 200MB

| 항목 | 예상 메모리 |
|------|------------|
| 텍스트 레이어 | ~20MB |
| 손글씨 레이어 | ~30MB |
| 도형 레이어 | ~5MB |
| **이미지 레이어** | **~50MB (캐시 제한)** |
| UI/시스템 | ~30MB |
| **합계** | **~135MB** |

이미지 캐시 50MB 제한으로 200MB 목표 내 유지 가능합니다.

### 9.4 OOM 방지 전략

| 전략 | 설명 |
|------|------|
| **삽입 시 다운샘플링** | 최대 2048x2048으로 제한, `inSampleSize` 적용 |
| **LRU 캐시 크기 제한** | 50MB 초과 시 오래된 Bitmap 제거 |
| **WeakReference** | 메모리 압박 시 GC가 Bitmap 회수 가능 |
| **뷰포트 기반 로딩** | 화면 밖 이미지는 캐시에서 우선 제거 |
| **Bitmap.Config** | `ARGB_8888` 기본, 필요시 `RGB_565` (50% 메모리) |
| **이미지 크기 제한** | 5MB 초과 이미지 자동 리사이즈 |

### 9.5 Coil 활용 전략

**Coil의 역할**: 이미지 로딩/디코딩/다운샘플링 인프라로만 활용합니다. Canvas 렌더링에는 Coil에서 추출한 Bitmap을 직접 사용합니다.

**Coil ImageLoader 설정**:
```kotlin
val imageLoader = ImageLoader.Builder(context)
    .memoryCache {
        MemoryCache.Builder()
            .maxSizePercent(context, 0.10)  // 앱 메모리의 10%
            .build()
    }
    .maxBitmapSize(2048, 2048)  // OOM 방지
    .build()
```

**Bitmap 추출 흐름**:
```kotlin
val request = ImageRequest.Builder(context)
    .data(contentUri)
    .size(maxWidth, maxHeight)
    .build()
val result = imageLoader.execute(request)
if (result is SuccessResult) {
    val bitmap = result.image.toBitmap()
    // Canvas 렌더링에 사용
}
```

**Coil Alpha 리스크 완화**: `ImageLoaderWrapper`로 Coil API를 캡슐화하여, API 변경 시 래퍼만 수정합니다. 폴백으로 직접 `BitmapFactory` 구현으로 교체 가능합니다.

---

## 10. 레이어 통합

### 10.1 EditorCanvas 레이어 스택 (Compose)

| zIndex | 레이어 | 상태 | 렌더링 대상 |
|--------|--------|------|------------|
| -1f | BasicTextField | 구현 완료 | off-screen, IME only |
| 0f | TextLayer | 구현 완료 | 텍스트 + 완성된 손글씨 + 완성된 도형 + **완성된 이미지** (RenderingPipeline 경유) |
| 1f | SelectionLayer | 구현 완료 | 선택 영역 하이라이트 |
| 2f | InkLayer | 구현 완료 | liveStroke (실시간 손글씨) |
| 2.5f | ShapeLayer | 구현 완료 | liveShape (실시간 도형 프리뷰) + 도형 선택 핸들 |
| **2.7f** | **ImageLayer** | **신규** | **선택된 이미지의 편집 핸들** |
| 3f | CursorLayer | 구현 완료 | 커서 |
| 5f | UnifiedGestureLayer | 구현 완료 | 모든 입력 제스처 처리 |

**Z-Order 근거**: ImageLayer(Z=2.7f)는 ShapeLayer(Z=2.5f) 위, CursorLayer(Z=3f) 아래에 배치합니다.
- 이미지 편집 핸들은 도형 핸들보다 상위에 표시 (동시 선택 시 이미지 우선)
- 커서는 항상 최상위에 있어야 사용자가 편집 위치를 인식
- UnifiedGestureLayer(Z=5f)는 모든 입력을 가로채므로 최상위 유지

**완성된 이미지가 TextLayer를 통해 렌더링되는 이유**: 도형 모듈과 동일한 패턴입니다.
- Compose TextLayer는 `drawIntoCanvas { nativeCanvas }` 패턴으로 `RenderingPipeline.renderDocumentOnlyWithTransform()` 호출
- 이 메서드가 Document를 순회하며 모든 ParagraphElement를 타입별로 분기 렌더링
- 기존: Run -> TextRenderer, DrawingElement -> HandwritingRenderer, ShapeElement -> ShapeRenderer
- 추가: **ImageElement -> ImageRenderer**

### 10.2 하이브리드 렌더링 전략

```
[이미지 패턴 - 신규, 도형 패턴과 유사]
완성된 이미지:     Document -> Compose TextLayer(Z=0) -> nativeCanvas
                  -> RenderingPipeline.renderDocumentOnlyWithTransform()
                  -> renderImageLayer() -> ImageRenderer.renderImageElement()

편집 핸들 (선택 시): EditorCanvas state -> ImageLayer(Z=2.7) -> ImageRenderer.renderHandles()
```

**도형 패턴과의 차이**: liveShape(실시간 프리뷰)에 해당하는 경로가 없습니다. 이미지는 삽입 즉시 완성 상태이므로 실시간 렌더링이 불필요합니다.

### 10.3 Compose ImageLayer (Composable)

```kotlin
@Composable
fun ImageLayer(
    selectedImageElement: ImageElement?,
    imageRenderer: ImageRenderer,
    transformState: TransformState,
    modifier: Modifier = Modifier
)
```

**책임 (SRP)**:
- 선택된 이미지의 편집 핸들 렌더링 (8방향 + 회전)
- TransformState 기반 Canvas Transform 적용 (Content -> Screen 변환)

**렌더링하지 않는 것**:
- 완성된 이미지 (RenderingPipeline 경로에서 처리)
- 실시간 프리뷰 (이미지에 해당 없음)

---

## 11. 입력 처리

### 11.1 이미지 삽입 입력 (InsertTab 확장)

이미지 삽입은 별도의 `InputMode`가 **불필요**합니다. 이미지는 "삽입" 액션이지 지속적 입력 모드가 아닙니다.

**InsertTab 확장**: 현재 도형 전용인 InsertTab에 이미지 삽입 섹션을 추가합니다.

```
InsertTab 구조:
├── Section: 도형 타입 (기존)
├── Section: 선 색상/두께/패턴 (기존)
├── Section: 채우기 (기존)
├── ── Divider ──
├── Section: 이미지 삽입 (신규)
│   ├── 갤러리에서 선택 버튼
│   └── 카메라 촬영 버튼
```

**InsertTab 파라미터 확장**: 이미지 삽입 콜백을 추가합니다.

```kotlin
fun InsertTab(
    // 기존 도형 파라미터...
    currentInputMode: InputMode,
    selectedShapeType: ShapeType,
    currentShapeStyle: ShapeStyle,
    onShapeTypeChanged: (ShapeType) -> Unit,
    onShapeStyleChanged: (ShapeStyle) -> Unit,
    // 이미지 삽입 파라미터 (신규)
    onImageInsertRequested: (ImageSource) -> Unit,
    modifier: Modifier = Modifier
)
```

### 11.2 이미지 선택/편집 입력

이미지 선택/편집은 UnifiedGestureLayer를 통해 처리됩니다. InputMode에 무관하게 이미지 탭/드래그를 감지합니다.

**히트 테스트 우선순위**: UnifiedGestureLayer에서 탭 이벤트 발생 시, 다음 순서로 히트 테스트를 수행합니다:
1. 이미지 핸들 히트 테스트 (선택된 이미지가 있는 경우)
2. 이미지 내부 히트 테스트 (`ImageElement.containsPoint()`)
3. 도형 핸들/내부 히트 테스트
4. 텍스트 히트 테스트

### 11.3 이미지 선택/편집 입력 시퀀스

```mermaid
sequenceDiagram
    participant User
    participant UGL as UnifiedGestureLayer
    participant EC as EditorCanvas
    participant IVM as ImageViewModel
    participant IR as ImageRenderer

    User->>UGL: Tap
    UGL->>EC: 히트 테스트
    alt 이미지 내부 탭
        EC->>IVM: selectImage(imageId)
        IVM->>IVM: imageMode = SELECTED
        EC->>IR: renderHandles(canvas, element)
    else 빈 영역 탭
        EC->>IVM: deselectImage()
        IVM->>IVM: imageMode = IDLE
    end

    Note over User, IR: 이미지 선택 후 드래그

    User->>UGL: Drag Start
    alt 핸들 위 드래그
        EC->>IVM: resizeSelectedImage(handle, deltaX, deltaY)
        IVM->>IVM: imageMode = RESIZING
    else 이미지 내부 드래그
        EC->>IVM: moveSelectedImage(deltaX, deltaY)
        IVM->>IVM: imageMode = MOVING
    end

    User->>UGL: Drag End
    IVM->>IVM: imageMode = SELECTED
```

---

## 12. 직렬화

### 12.1 Kotlinx Serialization 다형적 직렬화

`ParagraphElement`는 `@Serializable sealed interface`이므로, 새로운 `ImageElement` 구현체를 추가하면 Kotlinx Serialization이 자동으로 다형적 직렬화를 처리합니다.

```kotlin
@Serializable
@SerialName("ImageElement")
data class ImageElement(
    override val id: String = UUID.randomUUID().toString(),
    val imageData: String,
    val mimeType: String,
    val originalWidth: Int,
    val originalHeight: Int,
    val transform: ImageTransform = ImageTransform.IDENTITY,
    var bounds: RectEMU = RectEMU.empty()
) : ParagraphElement
```

**`@SerialName` 사용**: `"ImageElement"` 식별자로 JSON에서 타입을 구분합니다. 기존 `Run`, `DrawingElement`, `ShapeElement`의 식별자와 충돌하지 않습니다.

### 12.2 JSON 직렬화 형태 (예시)

```json
{
  "type": "ImageElement",
  "id": "uuid-image-001",
  "imageData": "iVBORw0KGgoAAAANSUhEUgAA...(Base64 데이터)...",
  "mimeType": "image/png",
  "originalWidth": 1920,
  "originalHeight": 1080,
  "transform": {
    "offsetX": 0,
    "offsetY": 0,
    "rotation": 0.0,
    "scaleX": 1.0,
    "scaleY": 1.0
  },
  "bounds": {
    "left": 914400,
    "top": 914400,
    "right": 10058400,
    "bottom": 6058050
  }
}
```

### 12.3 역호환성

- 기존 JSON 파일(ImageElement가 없는 문서)은 100% 호환됩니다.
- `ParagraphElement`가 sealed interface이므로, 이전 버전 JSON에서 `ImageElement` 타입이 없어도 역직렬화에 문제 없습니다.
- 새 버전에서 저장한 JSON을 이전 버전에서 열면 `ImageElement`가 unknown 타입으로 처리되므로, 버전 체크가 필요합니다.

### 12.4 양방향 참조 복원

`JsonDocumentSerializer.restoreParentReferences()`에서 `ImageElement`의 `parentParagraph` 복원을 추가해야 합니다. 기존 `Run`, `ShapeElement`와 동일한 패턴입니다.

---

## 13. 다른 모듈과의 의존 관계

### 13.1 모듈 의존성 다이어그램

```mermaid
flowchart TD
    subgraph "Image Module"
        IVM[ImageViewModel]
        IEng[ImageEngine]
        IR[ImageRenderer]
        CIL[ImageLayer Compose]
        IBC[ImageBitmapCache]
        ILW[ImageLoaderWrapper]
    end

    subgraph "Layout Module"
        CS[CoordinateSystem]
        PC[PositionCalculator]
        LE[LayoutEngine]
        PEMU["PointEMU / RectEMU<br/>(domain/layout/model/)"]
    end

    subgraph "Rendering Module"
        RP["RenderingPipeline<br/>(순차 렌더링)"]
    end

    subgraph "Text Editor Module"
        Doc[Document]
        Para[Paragraph]
        PE[ParagraphElement]
    end

    subgraph "Shape Module (공유)"
        HP[HandlePosition]
    end

    subgraph "UI Module"
        EC[EditorCanvas]
        TL["TextLayer (Compose)"]
        UGL[UnifiedGestureLayer]
        TP[ToolbarPanel / InsertTab]
    end

    subgraph "DI"
        ED[EditorDependencies]
    end

    subgraph "External"
        COIL[Coil ImageLoader]
        SAF[SAF / ActivityResult]
    end

    %% Image -> Layout
    IR --> CS
    IR --> PC
    IEng --> LE
    IEng --> PEMU
    IR --> PEMU

    %% Image -> Text Editor (Domain Entities)
    IEng --> Doc
    IEng --> Para

    %% Image -> Shape (공유)
    IR --> HP
    CIL --> HP

    %% 완성된 이미지 렌더링 경로
    TL -->|"nativeCanvas"| RP
    RP -->|"ImageElement 순회 시"| IR

    %% 편집 핸들 렌더링 경로
    CIL -->|"핸들 직접 렌더링"| IR

    %% Infrastructure
    IR --> IBC
    IBC --> ILW
    ILW --> COIL

    %% UI -> Image
    EC --> CIL
    UGL -.-> IVM
    TP -.-> IVM
    TP --> SAF

    %% DI
    ED --> IEng
    ED --> IR
    ED --> IBC
    ED --> ILW
```

### 13.2 의존성 방향 상세

| 의존 소스 | 의존 대상 | 인터페이스 | 용도 |
|----------|----------|-----------|------|
| ImageEngine | Document, Paragraph | 도메인 엔티티 | 이미지를 Paragraph에 추가/제거 |
| ImageEngine | LayoutEngine | 인터페이스 | 이미지 추가 시 레이아웃 무효화 |
| ImageElement | PointEMU (Layout Module) | 데이터 타입 | 핸들 좌표 표현 |
| ImageElement | RectEMU (Layout Module) | 데이터 타입 | 이미지 바운딩 박스 표현 |
| ImageElement | HandlePosition (Shape Module) | 열거형 | 편집 핸들 위치 식별 |
| ImageRenderer | CoordinateSystem | 유틸리티 | EMU -> Pixel 변환 |
| ImageRenderer | PositionCalculator | 인터페이스 | 이미지 위치 계산 |
| ImageRenderer | ImageBitmapCache | 클래스 | Bitmap 캐시 조회/저장 |
| ImageBitmapCache | ImageLoaderWrapper | 클래스 | 캐시 미스 시 Bitmap 디코딩 위임 |
| ImageLoaderWrapper | Coil ImageLoader | 외부 라이브러리 | 이미지 로딩/디코딩 인프라 |
| ImageLayer (Compose) | ImageRenderer | 클래스 | 편집 핸들 렌더링 위임 |
| RenderingPipeline | ImageRenderer | 클래스 | 완성된 이미지 렌더링 위임 |
| ImageViewModel | ImageEngine | 인터페이스 | 이미지 CRUD 위임 |
| ImageViewModel | ImageLoaderWrapper | 클래스 | 이미지 로딩/인코딩 |
| EditorCanvas | ImageLayer (Compose) | Composable | 레이어 배치 |
| UnifiedGestureLayer | ImageViewModel | ViewModel | 이미지 히트 테스트/편집 콜백 |
| InsertTab | ImageViewModel | ViewModel | 이미지 삽입 요청 |
| EditorDependencies | ImageEngine, ImageRenderer 등 | 인터페이스/클래스 | DI 주입 |

### 13.3 기존 모듈 변경 영향

| 모듈/클래스 | 변경 유형 | 설명 |
|------------|----------|------|
| `ParagraphElement.kt` | 변경 없음 | sealed interface에 구현체 추가 (자동) |
| `Paragraph.kt` | when 분기 추가 | `addElement()`/`removeElement()`/`removeElementAt()`에 `is ImageElement` 분기 추가 |
| `RenderingPipeline.kt` | 렌더링 메서드 추가 | `renderImageLayer()` 메서드 추가 (renderShapeLayer 패턴 동일) |
| `EditorDependencies.kt` | 프로퍼티 추가 | `imageEngine`, `imageRenderer`, `imageBitmapCache`, `imageLoaderWrapper` 추가 |
| `ViewModelModule.kt` | ViewModel 등록 | `ImageViewModel` 등록, ImageEngine/ImageRenderer/ImageBitmapCache/ImageLoaderWrapper Factory 등록 |
| `EditorCanvas.kt` | Composable 추가 | ImageLayer 배치 (zIndex 2.7f) |
| `InsertTab.kt` | UI 추가 | 이미지 삽입 섹션 추가, `onImageInsertRequested` 콜백 |
| `ToolbarPanel.kt` | 파라미터 추가 | 이미지 삽입 콜백 전달 |
| `EditorScreen.kt` | ActivityResult 추가 | SAF/카메라 Intent 결과 처리 |
| `JsonDocumentSerializer.kt` | 양방향 참조 추가 | `restoreParentReferences()`에 ImageElement 분기 추가 |
| `build.gradle.kts` | 의존성 추가 | Coil 3.x 라이브러리 추가 |
| `InputMode.kt` | 변경 없음 | 이미지는 별도 InputMode 불필요 |

---

## 14. .docx 호환성 고려

### 14.1 ISO/IEC 29500 이미지 구조

.docx에서 이미지는 다음 구조로 저장됩니다:

```xml
<!-- document.xml 내 -->
<w:drawing>
  <wp:inline distT="0" distB="0" distL="0" distR="0">
    <wp:extent cx="9144000" cy="5143500"/>  <!-- EMU 크기 -->
    <a:graphic>
      <a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">
        <pic:pic>
          <pic:blipFill>
            <a:blip r:embed="rId7"/>  <!-- Relationship ID -->
            <a:srcRect l="0" t="0" r="0" b="0"/>  <!-- Crop -->
          </pic:blipFill>
          <pic:spPr>
            <a:xfrm>  <!-- Transform -->
              <a:off x="0" y="0"/>
              <a:ext cx="9144000" cy="5143500"/>
            </a:xfrm>
          </pic:spPr>
        </pic:pic>
      </a:graphicData>
    </a:graphic>
  </wp:inline>
</w:drawing>
```

실제 이미지 파일은 ZIP 내 `word/media/` 디렉토리에 저장됩니다.

### 14.2 ImageElement 설계와 .docx 매핑

| ImageElement 속성 | .docx 매핑 | 비고 |
|-------------------|-----------|------|
| `bounds` (RectEMU) | `wp:extent` cx/cy | EMU 크기 |
| `transform.offsetX/Y` | `a:xfrm` > `a:off` x/y | 위치 오프셋 |
| `transform.rotation` | `a:xfrm` rot | 회전 (60000분의 1도 단위 변환 필요) |
| `transform.scaleX/Y` | `a:xfrm` > `a:ext` cx/cy | 스케일된 크기 |
| `imageData` (Base64) | `word/media/imageN.ext` (별도 파일) | Phase 3에서 변환 |
| `mimeType` | `[Content_Types].xml` | MIME 타입 매핑 |
| `originalWidth/Height` | 원본 이미지 메타데이터 | 내부 참조용 |

### 14.3 매핑 방향

도메인 모델과 .docx 직렬화 포맷을 분리하는 것이 핵심 설계 원칙입니다 (SRP).

- **저장 시**: `ImageElement` -> 직렬화 매핑 레이어 -> DrawingML + pic:pic XML + media 파일
- **로드 시**: DrawingML XML + media 파일 -> 직렬화 매핑 레이어 -> `ImageElement`

이 매핑 레이어는 Document Management Module의 .docx 직렬화 구현 시 추가됩니다.

---

## 15. 성능 요구사항

### 15.1 성능 목표

| 항목 | 목표 | 측정 방법 |
|------|------|----------|
| 이미지 삽입 지연 | < 500ms (갤러리 선택 후 화면 표시) | 타임스탬프 로깅 |
| 이미지 렌더링 프레임 시간 | < 8.3ms (120Hz 유지) | PerformanceMonitor |
| 메모리 사용량 | < 200MB (전체 앱, 이미지 포함) | Android Profiler |
| 이미지 캐시 크기 | < 50MB | ImageBitmapCache.currentSizeBytes() |
| Base64 인코딩 시간 | < 200ms (5MB 이미지) | 코루틴 백그라운드 처리 |
| 문서 저장 시간 | < 3초 (이미지 포함 문서) | 타임스탬프 로깅 |

### 15.2 성능 최적화 전략

| 전략 | 설명 |
|------|------|
| **뷰포트 기반 렌더링** | 화면 밖 이미지 렌더링 스킵 |
| **Bitmap 캐시** | Base64 디코딩 결과 재사용, 렌더링 시 디코딩 없음 |
| **다운샘플링** | 삽입 시 최대 2048x2048으로 제한 |
| **비동기 로딩** | Coroutines로 이미지 로딩/인코딩 백그라운드 처리 |
| **Hardware-accelerated Canvas** | Bitmap 렌더링 GPU 가속 |
| **WeakReference 캐시** | 메모리 압박 시 자동 해제 |

---

## 16. 설계 결정

### 16.1 주요 결정 및 근거

| 결정 | 근거 | Trade-offs |
|------|------|------------|
| **Option B (도형 패턴 + 공유 인프라)** | 아키텍처 일관성 + DRY | HandlePosition 의존성 추가 |
| **별도 ImageTransform** | YAGNI (리네임 리팩토링 보류) | ShapeTransform과 코드 중복 |
| **Base64 인라인 (Phase 1)** | KISS + YAGNI, 기존 인프라 활용 | 파일 크기 33% 증가 |
| **Coil 이미지 로딩** | 메모리 관리 + 다운샘플링 자동 지원 | 외부 의존성 추가 |
| **InputMode 추가 안 함** | 이미지는 원샷 삽입, 지속 모드 불필요 | 히트 테스트 복잡도 증가 |
| **ImageLayer Z=2.7f** | 도형 핸들(2.5f) 위, 커서(3f) 아래 | 레이어 수 증가 |
| **EMU 좌표계 저장** | .docx 표준 호환성, 해상도 독립적 | Pixel 변환 오버헤드 |
| **RenderingPipeline 내부 렌더링** | 도형/손글씨와 동일한 검증된 패턴 | RenderingPipeline 변경 필요 |
| **HandlePosition 재사용** | DRY 원칙, 이미지도 8방향+회전 핸들 동일 | Shape Module 의존성 |
| **5MB 이미지 크기 제한** | OOM 방지 + 직렬화 성능 | 고해상도 이미지 품질 저하 |

### 16.2 이미지 히트 테스트 전략

**결정**: ImageElement 자체에 `containsPoint()` 및 `getHandleAt()` 메서드를 제공합니다.

**근거**:
- 이미지는 항상 직사각형 바운딩 박스 기반이므로 히트 테스트가 단순합니다
- `containsPoint()`: Transform 역변환 후 bounds 내부 판정 (직사각형만)
- `getHandleAt()`: ShapeElement와 동일한 8방향 + 회전 핸들 판정
- PositionCalculator를 확장하지 않고 이미지 자체가 히트 테스트를 담당 (SRP)

**도형 대비 단순화**: 도형은 LINE, ELLIPSE, POLYGON 등 타입별 다른 히트 테스트 알고리즘이 필요하지만, 이미지는 항상 직사각형이므로 bounds 내부 판정 하나면 충분합니다.

---

## 17. 현재 상태 및 제약사항

### 17.1 코드베이스 준비 상태

Image Module 추가를 위한 확장 포인트가 이미 준비되어 있습니다:

- [x] `ParagraphElement` sealed interface - 새 타입 추가 가능, KDoc에 ImageElement 예약됨
- [x] `Paragraph.addElement()` - when 분기에 `is ImageElement` 추가만 필요
- [x] RenderingPipeline - `renderShapeLayer()` 패턴으로 `renderImageLayer()` 추가 가능, Phase 3 주석 예약됨
- [x] EditorCanvas Box 구조 - 새 Compose 레이어 추가 가능 (zIndex 사용)
- [x] InsertTab - 이미지 삽입 섹션 추가 가능 (현재 도형 전용)
- [x] EditorDependencies - 의존성 그래프에 추가 가능
- [x] Koin DI (ViewModelModule) - ViewModel/Engine/Renderer 등록 가능
- [x] HandlePosition - 이미지 편집 핸들로 재사용 가능

### 17.2 알려진 제약사항

**기능 제약**:
- 이미지 크롭: Out of Scope (Phase 2 확장)
- 이미지 필터/효과: Out of Scope
- GIF 애니메이션: Out of Scope
- 다중 이미지 동시 선택: Out of Scope

**플랫폼 제약**:
- Android Tablet 전용 (최소 10인치, 가로 방향)
- 스타일러스 펜 권장

**성능 제약**:
- 120Hz 렌더링 목표 (8.3ms 프레임 시간)
- 이미지 크기 5MB 제한 (Base64 인라인 방식의 한계)
- Bitmap 캐시 50MB 제한 (200MB 전체 목표 내)

**아키텍처 제약**:
- ImageTransform과 ShapeTransform 코드 중복 (향후 ElementTransform 통합 필요)
- HandlePosition이 Shape Module에 위치 (Image Module이 Shape Module에 의존)
- PaintPool 인스턴스 2개 문제 (EditorDependencies.paintPool과 EditorCanvas remember): 기존 이슈, Image Module과 무관

**기술 리스크**:
- Coil 3.x Alpha 버전 API 변경 가능성 (ImageLoaderWrapper로 완화)
- 대용량 Base64 직렬화 성능 (크기 제한 + 비동기 처리로 완화)
- OOM 위험 (다운샘플링 + LRU 캐시 + WeakReference로 완화)

---

## 18. 관련 문서

### 상위 문서
- [Master HLD v1.0](/Docs/HLD/Master/docunote-master-hld-v1.0): 전체 시스템 아키텍처

### 관련 Module HLD
- [Shape Module HLD v1.3](/Docs/HLD/Modules/Shape/shape-module-hld-v1.3): 도형 모듈 (가장 유사한 모듈, 아키텍처 패턴 참조)
- [Handwriting Module HLD v1.0](/Docs/HLD/Modules/Handwriting/handwriting-module-hld-v1.0): 손글씨 입력 (하이브리드 렌더링 패턴 참조)
- [Rendering Module HLD v1.0](/Docs/HLD/Modules/Rendering/rendering-module-hld-v1.0): 렌더링 파이프라인
- [Layout Module HLD v1.1](/Docs/HLD/Modules/Layout/layout-module-hld-v1.1): 좌표 시스템, PointEMU/RectEMU 타입 소유
- [Text Editor Module HLD v1.0](/Docs/HLD/Modules/Text_Editor/text-editor-module-hld-v1.0): 문서 구조 (Document, Paragraph)
- [Document Management Module HLD v1.0](/Docs/HLD/Modules/Document_Management/document-management-module-hld-v1.0): 파일 I/O, 직렬화
- [UI Module HLD v1.0](/Docs/HLD/Modules/UI/ui-module-hld-v1.0): 사용자 인터페이스

### 참조 표준
- ISO/IEC 29500 (Office Open XML) - DrawingML Picture 구조
- [DrawingML Pictures in WordprocessingML](https://learn.microsoft.com/en-us/openspecs/office_standards/ms-odrawxml/)
- Material Design 3 Guidelines

### Investigation Worklog
- [DOCUNOTE-22 Investigation](/Worklogs/Archive/202603/31/102304-DOCUNOTE-22-design-architect-이미지모듈구현조사보고서)

### 관련 Jira 이슈
- [DOCUNOTE-22](https://starpiecenet.atlassian.net/browse/DOCUNOTE-22): 이미지 모듈 구현
- [DOCUNOTE-21](https://starpiecenet.atlassian.net/browse/DOCUNOTE-21): 도형 모듈 구현 (패턴 참조)

### Context7 참조
- **Coil 3.x**: ImageLoader 설정, ImageRequest Builder, SuccessResult Bitmap 추출, MemoryCache, maxBitmapSize
- **Android Developer Guide**: BitmapFactory, inSampleSize 다운샘플링, Storage Access Framework, ContentResolver

---

**문서 끝**
