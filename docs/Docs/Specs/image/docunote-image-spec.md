# Docunote Image Module Spec v0.2

**Version**: 0.2
**Module**: Image Module

---

## 목차

1. [Overview](#1-overview)
2. [Domain Layer](#2-domain-layer)
3. [Data Layer](#3-data-layer)
4. [Application Layer](#4-application-layer)
5. [Presentation Layer](#5-presentation-layer)
6. [좌표계 및 단위 체계](#6-좌표계-및-단위-체계)
7. [DI Configuration](#7-di-configuration)
8. [관련 Spec](#8-관련-spec)

---

## 1. Overview

### 1.1 Module 책임

Image Module은 Docunote 문서에 이미지를 삽입, 변환(이동/크기 조절/회전), 삭제, 렌더링하는 기능을 제공한다.

**핵심 책임**:

- SAF(Storage Access Framework)를 통한 이미지 선택 및 바이너리 로딩
- 이미지 바이너리의 in-memory 저장 (`referenceKey` 기반)
- `ImageElement` (PageElement sealed 자식 3/3) 빌드 및 Document overlay 추가
- 이미지 선택/이동/크기 조절/회전/삭제 상태 머신 관리
- 이미지 테두리 스타일 (`ImageStyle.border`) 편집 및 렌더링
- Bitmap 디코딩 + LRU 캐시 기반 렌더링
- 편집 핸들 (8 ResizeHandle + 1 RotationHandle) 렌더링
- `.dnote` media/ 파트 통합 (serialize/deserialize)

### 1.2 아키텍처 개요

```mermaid
graph TB
    subgraph "Domain Layer"
        IE[ImageEngine<br/><i>interface</i>]
        IEI[ImageEngineImpl]
        IBSR[ImageByteSourceResolver<br/><i>interface</i>]
        IBS[ImageByteSink<br/><i>interface</i>]
        IElem[ImageElement<br/><i>: PageElement</i>]
    end

    subgraph "Data Layer"
        MBS[MediaBytesStore<br/><i>ConcurrentHashMap</i>]
    end

    subgraph "Application Layer"
        IVM[ImageViewModel<br/><i>: ViewModel</i>]
    end

    subgraph "Presentation Layer"
        IR[ImageRenderer<br/><i>interface</i>]
        IRI[ImageRendererImpl]
        IBC[ImageBitmapCache<br/><i>LRU 50MB</i>]
        IL[ImageLayer<br/><i>@Composable</i>]
        HR[HandleRenderer<br/><i>공유 유틸리티</i>]
        CTH[CanvasTransformHelper<br/><i>object</i>]
        LPC[LinePaintConfigurator<br/><i>object</i>]
    end

    IEI -->|implements| IE
    MBS -->|implements| IBSR
    MBS -->|implements| IBS

    IVM -->|uses| IE
    IVM -->|writes| IBS
    IVM -->|dispatches| EC[EditorCommand.AddOverlay<br/>EditorCommand.RemoveOverlay<br/>EditorCommand.ReplaceOverlay]

    IRI -->|implements| IR
    IRI -->|reads| IBSR
    IRI -->|uses| IBC
    IRI -->|delegates| HR
    IRI -->|uses| CTH
    IRI -->|delegates| LPC

    IL -->|calls| IR

    IEI -->|creates| IElem
```

### 1.3 데이터 흐름

```mermaid
sequenceDiagram
    participant User as 사용자
    participant SAF as Storage Access Framework
    participant IVM as ImageViewModel
    participant MBS as MediaBytesStore
    participant IE as ImageEngine
    participant EVM as EditorViewModel
    participant IRI as ImageRendererImpl
    participant IBC as ImageBitmapCache
    participant Canvas as Canvas

    Note over User,Canvas: === 이미지 삽입 흐름 ===
    User->>SAF: 이미지 선택
    SAF->>IVM: Content URI 반환
    IVM->>IVM: readBytesAndMetadata(uri)<br/>[IO thread]
    IVM->>IVM: generateReferenceKey(mimeType)<br/>media/img-{uuid}.{ext}
    IVM->>MBS: storeBytes(referenceKey, bytes)
    IVM->>IE: buildImage(referenceKey, mime,<br/>width, height, dpi)
    IE-->>IVM: ImageElement (EMU bounds)
    IVM->>EVM: dispatch(AddOverlay(Target.CaretDisplayPage, element))

    Note over User,Canvas: === 렌더링 흐름 ===
    EVM-->>IRI: RenderingPipeline 경유
    IRI->>IBC: get(referenceKey, byteSource)
    IBC->>MBS: resolveBytes(referenceKey)<br/>[cache miss 시]
    MBS-->>IBC: ByteArray
    IBC-->>IRI: Bitmap (decoded + cached)
    IRI->>Canvas: drawBitmap / renderPlaceholder
    IRI->>Canvas: drawRect (테두리 — style.border non-null 시,<br/>drawBitmap 직후. placeholder 경로 미적용)

    Note over User,Canvas: === .dnote 저장 흐름 ===
    EVM-->>MBS: serialize 시 resolveBytes(referenceKey)
    MBS-->>EVM: ByteArray → ZIP media/ entry
```

---

## 2. Domain Layer

### 2.1 ImageEngine (interface)

**패키지**: `com.starpiece.docunote.domain.image`

**책임**: referenceKey + MIME + 픽셀 크기 + DPI 입력으로부터 immutable `ImageElement`를 산출하는 builder-only 엔진. Document mutation 책임은 보유하지 않는다.

```kotlin
interface ImageEngine {
    fun buildImage(
        referenceKey: String,
        mimeType: String,
        widthPixels: Int,
        heightPixels: Int,
        dpi: Float,
        zOrder: Int = 0
    ): ImageElement
}
```

**파라미터**:

| 파라미터 | 타입 | 설명 | 제약 |
|---------|------|------|------|
| `referenceKey` | `String` | `.dnote` media/ 파트 entry key | `media/img-{uuid}.{ext}` 형식 |
| `mimeType` | `String` | MIME 타입 | `image/png`, `image/jpeg`, `image/webp` |
| `widthPixels` | `Int` | 이미지 픽셀 너비 | >= 1 |
| `heightPixels` | `Int` | 이미지 픽셀 높이 | >= 1 |
| `dpi` | `Float` | 화면 DPI (EMU 변환용) | > 0 |
| `zOrder` | `Int` | Page.overlays 렌더 순서 | 기본값 0 |

**반환**: 새 `ElementId`가 발급된 immutable `ImageElement`.

### 2.2 ImageEngineImpl

**패키지**: `com.starpiece.docunote.domain.image`

`ImageEngine` 의 표준 구현.

**bounds 산출 알고리즘**:

```
widthEMU  = CoordinateSystem.pixelToEMU(widthPixels, dpi).coerceAtLeast(1L)
heightEMU = CoordinateSystem.pixelToEMU(heightPixels, dpi).coerceAtLeast(1L)
bounds    = RectEMU(left=0, top=0, right=widthEMU, bottom=heightEMU)
```

- `CoordinateSystem.pixelToEMU` SSoT 위임 (inline 산식 제거, DRY)
- `ElementId.generate()`로 UUID 기반 식별자 자동 발급
- invariant I-PE1 자동 보장: `widthPixels >= 1 && heightPixels >= 1 && dpi > 0` 일 때 `bounds.width > 0 && bounds.height > 0`

**입력 검증**: `require`로 0 이하 input 즉시 throw (`IllegalArgumentException`).

### 2.3 ImageElement

**패키지**: `com.starpiece.docunote.domain.document.model`

**sealed 분기**: `PageElement` (sealed interface) 의 자식 3/3.

**직렬화**: `@Serializable`, `@SerialName("image")` (PageElement sealed polymorphism discriminator).

```kotlin
@Serializable
@SerialName("image")
class ImageElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val referenceKey: String,
    val mimeType: String,
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT
) : PageElement
```

**프로퍼티**:

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `id` | `ElementId` | Document 내 유일 식별자 (value class, UUID 기반) |
| `bounds` | `RectEMU` | Page-local EMU 바운딩 박스 (이미지 시각 크기) |
| `zOrder` | `Int` | 같은 Page overlay 내 렌더 순서 (작을수록 아래) |
| `referenceKey` | `String` | `.dnote` media/ 파트 entry key (`media/img-{uuid}.{ext}`) |
| `mimeType` | `String` | MIME 타입 (`image/png`, `image/jpeg`, `image/webp`) |
| `transform` | `ElementTransform` | 아핀 변환 (이동/회전/스케일). 기본값: `IDENTITY` |
| `style` | `ImageStyle` | 이미지 시각 스타일 (테두리 + crop 예약 자리). 기본값: `ImageStyle.DEFAULT` (§2.4) |

**invariant**:

| ID | 규칙 | 검증 위치 |
|----|------|----------|
| I-PE1 | `bounds.width > 0 && bounds.height > 0` | `init` 블록. 위반 시 `DomainInvariantViolation` throw |

**메서드**:

- `translatedY(deltaY: Long): ImageElement` -- Y축 평행 이동된 새 인스턴스 반환. `id`, `zOrder`, `referenceKey`, `mimeType`, `transform`, `style` 모두 보존. LayoutEngine의 Split/Merge 시 overlay 좌표계 변환에 사용.

**immutability**: `class` (not `data class`)로 선언. 모든 프로퍼티 `val`. 변경 시 새 인스턴스 생성 (copy-on-write).

### 2.4 ImageStyle / ImageCrop

**패키지**: `com.starpiece.docunote.domain.image.model` (Android 비의존 — Domain Layer)

**책임**: 이미지 시각 스타일 (영구 테두리 + crop 예약 자리). 불변 데이터 + with* builder.

```kotlin
@Serializable
data class ImageStyle(
    val border: LineStyle? = null,
    val crop: ImageCrop? = null
) {
    fun withBorder(border: LineStyle?): ImageStyle
    fun withBorderColor(color: Int): ImageStyle
    fun withBorderWidth(width: Float): ImageStyle
    fun withBorderDash(pattern: LineDash): ImageStyle

    companion object {
        val DEFAULT = ImageStyle()   // 테두리 없음, crop 없음
    }
}

@Serializable
data class ImageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
)
```

**프로퍼티**:

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `border` | `LineStyle?` | 영구 테두리 선 스타일. `null` = 테두리 없음 (기본). `domain/shape/model` 의 `LineStyle` 재사용 — color(ARGB Int) / width(Points) / dashPattern / capStyle / joinStyle ([shape spec](/Docs/Specs/shape/docunote-shape-spec) 참조) |
| `crop` | `ImageCrop?` | 소스 이미지 crop 영역 (**예약 필드** — 모델/wire 자리만 정의, 렌더링 · 편집 UI · 검증 미적용). `null` = crop 없음 (기본) |

**with* builder 계약**: `withBorderColor` / `withBorderWidth` / `withBorderDash` 는 테두리 없음 (`border == null`) 상태에서 기본 `LineStyle` 로 활성 후 해당 속성을 적용합니다. `withBorder(null)` 이 테두리 해제입니다.

**ImageCrop 의미론**: 정규화 분율 (0.0 ~ 1.0) 좌표 — 소스 비트맵 픽셀 해상도와 무관하게 crop 영역을 표현 (전체 이미지 = `(0, 0, 1, 1)`). transform (스케일/회전) 과 직교. 의미 계약 (적용 시점 기준): `0.0 <= left < right <= 1.0`, `0.0 <= top < bottom <= 1.0`.

### 2.5 ImageByteSourceResolver (interface)

**패키지**: `com.starpiece.docunote.domain.image`

**책임**: `referenceKey` -> raw byte payload (PNG/JPEG/WebP) 의 read-only 조회를 추상화. Domain Layer에 interface만 위치하며 구현은 Data Layer에서 wire (DIP).

```kotlin
interface ImageByteSourceResolver {
    fun resolveBytes(referenceKey: String): ByteArray?

    companion object {
        val EMPTY: ImageByteSourceResolver  // 항상 null 반환
    }
}
```

**nullable 반환 의미**:

| 호출 시점 | null 반환 시 동작 |
|----------|------------------|
| 렌더링 시점 | placeholder 렌더 fallback (회색 배경 + X 표시) |
| 직렬화 시점 | 해당 image의 media/ entry write skip |

**호출 시점**:

1. `ImageBitmapCache.get`의 `byteSource` lambda -- Bitmap 디코딩 byte 공급
2. `DnoteDocumentSerializer.serialize` -- `.dnote` ZIP `media/` entry write byte 공급

**`android.*` 의존 0**: `ByteArray` (kotlin/JVM 표준)만 사용. Domain Layer platform-agnostic 정책 준수.

### 2.6 ImageByteSink (interface)

**패키지**: `com.starpiece.docunote.domain.image`

**책임**: `referenceKey` -> raw byte payload write를 추상화. `.dnote` deserialize 시점에 `DnoteDocumentSerializer.deserialize`가 ZIP `media/` entry의 byte를 본 sink로 위임 등록.

```kotlin
interface ImageByteSink {
    fun storeBytes(referenceKey: String, bytes: ByteArray)

    companion object {
        val NOOP: ImageByteSink  // store 호출 silent discard
    }
}
```

**`android.*` 의존 0**: Domain Layer platform-agnostic 정책 준수.

**DIP 구조**: `ImageByteSourceResolver` (read) + `ImageByteSink` (write) 로 read/write 책임을 ISP 분리. 구현체 `MediaBytesStore`가 양쪽 interface를 통합 구현.

---

## 3. Data Layer

### 3.1 MediaBytesStore

**패키지**: `com.starpiece.docunote.data.image`

**책임**: `referenceKey` -> raw byte payload 매핑의 process-level 단일 in-memory store. `ImageByteSourceResolver`와 `ImageByteSink` 양쪽을 구현.

```kotlin
class MediaBytesStore : ImageByteSourceResolver, ImageByteSink {
    private val map: ConcurrentHashMap<String, ByteArray>

    override fun resolveBytes(referenceKey: String): ByteArray?
    override fun storeBytes(referenceKey: String, bytes: ByteArray)
    fun removeBytes(referenceKey: String)
    fun clear()
    fun keys(): Set<String>
    fun size(): Int
}
```

**공개 API**:

| 메서드 | 책임 | 호출 시점 |
|--------|------|----------|
| `resolveBytes` | read-only 조회 (ImageByteSourceResolver) | 렌더링 시 ImageBitmapCache.get / 직렬화 시 DnoteDocumentSerializer.serialize |
| `storeBytes` | write 등록 (ImageByteSink) | ImageViewModel.insertImage / DnoteDocumentSerializer.deserialize |
| `removeBytes` | 단일 key 제거 | ImageViewModel.deleteSelectedImage 등 |
| `clear` | 전체 제거 | Editor scope close / 다른 문서 진입 시 |
| `keys` | 등록된 referenceKey read-only snapshot | 직렬화 시점 deterministic traversal |
| `size` | 매핑 개수 조회 | 단위 테스트 / 메모리 모니터링 |

**Thread safety**: `ConcurrentHashMap` 사용. `ImageViewModel`의 `Dispatchers.IO` byte 추출과 렌더링 thread(Compose Canvas)의 read가 서로 다른 thread에서 동시 진입 가능하므로 필수.

**DI 등록**: `single` (process 전역 1 인스턴스). 동일 인스턴스를 `ImageByteSourceResolver`와 `ImageByteSink` alias로 노출 (DIP).

**`android.*` 의존 0**: `java.util.concurrent.ConcurrentHashMap`만 의존. Data Layer platform-agnostic 구현.

**메모리 정책**: 단순 in-memory store. Document close / 다른 문서 진입 시 명시적 `clear` 호출 필요 (Editor scope close 시점). LRU 제한 / disk cache fallback은 후속 영역.

### 3.2 .dnote media/ 디렉토리 통합

`.dnote` ZIP 컨테이너 안 `media/` 디렉토리에 이미지 바이너리가 저장된다.

**referenceKey 명명 규칙**: `media/img-{uuid}.{ext}` (`.dnote` v2.1 section 6.6.4)

| ext | MIME |
|-----|------|
| `png` | `image/png` |
| `jpg` | `image/jpeg` |
| `webp` | `image/webp` |

**Serialize 흐름** (`DnoteDocumentSerializer.serialize`):

1. Document의 모든 `Page.overlays`에서 `ImageElement`를 traversal
2. 각 `ImageElement.referenceKey`로 `ImageByteSourceResolver.resolveBytes` 호출
3. 반환된 byte를 ZIP `media/` entry로 write

**Deserialize 흐름** (`DnoteDocumentSerializer.deserialize`):

1. ZIP `media/` entry를 read
2. 각 entry의 byte를 `ImageByteSink.storeBytes`로 MediaBytesStore에 등록
3. ImageElement의 referenceKey가 media/ entry key와 매핑

---

## 4. Application Layer

### 4.1 ImageViewModel

**패키지**: `com.starpiece.docunote.application.viewmodel`

**책임**: 이미지 삽입/선택/이동/크기 조절/회전/삭제의 상태 머신 관리. SAF Content URI 로딩, ImageEngine 위임, EditorViewModel dispatch 통합.

```kotlin
class ImageViewModel(
    private val imageEngine: ImageEngine,
    private val editorViewModel: EditorViewModel,
    private val contentResolver: ContentResolver,
    private val dpi: Float,
    private val imageByteSink: ImageByteSink = ImageByteSink.NOOP
) : ViewModel()
```

**의존성**:

| 의존 | 타입 | 역할 |
|------|------|------|
| `imageEngine` | `ImageEngine` (interface) | ImageElement 빌드 (DIP) |
| `editorViewModel` | `EditorViewModel` | EditorCommand dispatch + Document SSoT |
| `contentResolver` | `ContentResolver` | SAF Content URI 해석 |
| `dpi` | `Float` | 화면 DPI (EMU 변환용) |
| `imageByteSink` | `ImageByteSink` (interface) | byte 등록 (DIP). 기본값: `NOOP` |

### 4.2 상태 머신 (ImageMode)

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> INSERTING: insertImage()
    INSERTING --> IDLE: 삽입 완료/실패
    IDLE --> SELECTED: selectImage()
    SELECTED --> IDLE: deselectImage() /<br/>deleteSelectedImage()
    SELECTED --> MOVING: moveSelectedImage()
    SELECTED --> RESIZING: resizeSelectedImage()
    SELECTED --> ROTATING: rotateSelectedImage()
    MOVING --> SELECTED: finishTransform()
    RESIZING --> SELECTED: finishTransform()
    ROTATING --> SELECTED: finishTransform()
```

| 상태 | 설명 |
|------|------|
| `IDLE` | 초기 상태, 이미지 조작 없음 |
| `INSERTING` | 이미지 삽입 진행 중 (URI 로딩 -> media/ 분리 -> Document 추가) |
| `SELECTED` | 이미지 선택됨 (핸들 표시) |
| `MOVING` | 선택된 이미지 이동 중 |
| `RESIZING` | 선택된 이미지 크기 조절 중 |
| `ROTATING` | 선택된 이미지 회전 중 |

### 4.3 StateFlow 노출

| StateFlow | 타입 | 설명 |
|-----------|------|------|
| `imageMode` | `StateFlow<ImageMode>` | 현재 이미지 모드 |
| `selectedImageId` | `StateFlow<ElementId?>` | 선택된 이미지 ID |
| `selectedImageElement` | `StateFlow<ImageElement?>` | 선택된 이미지 element |
| `allImageElements` | `StateFlow<List<ImageElement>>` | Document 내 모든 ImageElement 집계 (UI 렌더링 source) |

`allImageElements`는 `editorViewModel.document` Flow를 `map`하여 모든 `Page.overlays`에서 `ImageElement`를 수집. `SharingStarted.Eagerly`로 즉시 수집 시작.

### 4.4 공개 API

#### insertImage

```kotlin
fun insertImage(contentUri: Uri, onComplete: (success: Boolean) -> Unit = {})
```

**비동기 처리 흐름** (viewModelScope.launch):

1. `imageMode = INSERTING`
2. Content URI -> `readBytesAndMetadata(uri)` [Dispatchers.IO]
   - `contentResolver.openInputStream(uri)` -> `readBytes()` (single-pass)
   - `BitmapFactory.Options.inJustDecodeBounds = true`로 픽셀 크기 추출 (Bitmap 할당 0)
   - `MAX_RENDER_DIMENSION` (2048) 초과 시 비례 축소된 픽셀 크기 보고
3. `generateReferenceKey(mimeType)` -> `media/img-{uuid}.{ext}`
4. `imageByteSink.storeBytes(referenceKey, bytes)` (dispatch 직전 등록)
5. `imageEngine.buildImage(referenceKey, mime, width, height, dpi)` -> `ImageElement`
6. `editorViewModel.dispatch(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.CaretDisplayPage, element))` — 삽입 대상 페이지는 호출자 인자가 아니라 **도메인이 dispatch 시점에 커서 표시 페이지 권위로 해상**한다 (`LayoutEngine.resolveCaretPosition`, editor Spec §5.2). ViewModel 은 대상 산출에 관여하지 않는다
7. `imageMode = IDLE`, `onComplete(success)` 호출 — `success` 는 5~6 단계까지 도달했는지 여부이며, 메타데이터·바이트 추출 실패나 예외로 중단되면 `false` 다. 호출자는 이 값으로 성공/실패 문면을 분기한다 (실패 경로가 성공 문면을 남기지 않게 하는 관측성 계약).

#### selectImage / deselectImage

```kotlin
fun selectImage(imageId: ElementId)
fun deselectImage()
```

`selectImage`: Document traversal로 ImageElement 조회 -> `SELECTED` 모드 전환.
`deselectImage`: 선택 해제 -> `IDLE` 모드 전환.

#### deleteSelectedImage

```kotlin
fun deleteSelectedImage()
```

`EditorCommand.RemoveOverlay` dispatch. EditorEngine의 4-step atomic transaction 경유 (Undo/Redo/autoSave/version 통합 자동 보장). Owner pageId는 `Document.pages` traversal로 식별 (PermanentPage만 hit -- EphemeralPage는 I-EP1 invariant으로 overlays 항상 empty).

#### moveSelectedImage / resizeSelectedImage / rotateSelectedImage

```kotlin
fun moveSelectedImage(deltaX: Long, deltaY: Long)
fun resizeSelectedImage(handle: HandlePosition, deltaX: Long, deltaY: Long)
fun rotateSelectedImage(angleDelta: Float)
```

모두 `ElementTransform.combine`으로 기존 transform에 delta를 결합한 후 immutable copy-on-write로 새 `ImageElement` 인스턴스 산출 -> `editorViewModel.setDocument` 직접 갱신.

**resizeSelectedImage 알고리즘**:

1. 회전된 이미지의 경우 화면 공간 delta를 로컬 geometry 공간으로 역회전
2. `HandlePosition.deltaXSign` / `deltaYSign`으로 핸들 방향 통일
3. `calculateAspectRatioScale`로 종횡비 유지 스케일 계산
   - Corner 핸들: X/Y 스케일 중 큰 값으로 균등 스케일
   - Edge 핸들: 해당 축 스케일만 적용 (균등)
   - 최소 스케일: 0.1

#### finishTransform

```kotlin
fun finishTransform()
```

드래그 완료 시 호출. `MOVING`/`RESIZING`/`ROTATING` -> `SELECTED` 전환.

#### updateSelectedImageStyle

```kotlin
fun updateSelectedImageStyle(style: ImageStyle)
```

선택된 이미지의 `style` 을 교체합니다 (테두리 패널 편집 commit 진입점).

1. **선두 null-guard**: 선택된 이미지가 없으면 silent no-op (emit ↔ deselect race 방어).
2. **내용-동일 dirty-guard**: `element.style == style` (ImageStyle data class 구조적 equality) 이면 no-op — 무변경 commit (같은 값 재탭 포함) 의 Undo entry 오염 차단. element 전체 비교가 아닌 `ImageStyle` equality 만 사용합니다.
3. **전 필드 명시 재생성**: `style` 만 교체한 새 `ImageElement` 산출 (`id` / `bounds` / `zOrder` / `referenceKey` / `mimeType` / `transform` 보존).
4. **replace 경유 단일 dispatch**: `ElementTransformController.replace` 를 통해 `EditorCommand.ReplaceOverlay` 1회 dispatch — Undo/Redo/autoSave/version 통합 자동 보장 + 선택/핸들 캐시 동기 갱신.

**Undo 입도**: commit 1회 = `ReplaceOverlay` 1회 = Undo 1 entry. drag 중간값은 dispatch 되지 않습니다 (chrome 의 commit-시점 단일 emit 과 합산 — [editor spec](/Docs/Specs/editor/docunote-editor-spec-v0.13) §11.5).

#### findImageAt (히트 테스트)

```kotlin
fun findImageAt(x: Long, y: Long): ElementId?
```

Document 전체 traversal + bounds 포함 검사. Z-order 상위 (최신 추가) 우선. page-local EMU 좌표 입력.

### 4.5 Private Helpers

| 헬퍼 | 역할 |
|------|------|
| `collectAllImageElements(document)` | 모든 Page.overlays에서 ImageElement 수집 |
| `findImageElement(document, imageId)` | Document traversal로 ImageElement 단건 조회 |
| `replaceImageElement(updated)` | Page.overlays 내 ImageElement copy-on-write 교체 -> `editorViewModel.setDocument` |
| `mapOverlay(document, elementId, transformer)` | Document immutable 변환 (overlay 교체) |
| `buildPageWithOverlays(page, newOverlays)` | PermanentPage 재구성 (overlays 교체) |
| `readBytesAndMetadata(uri)` | SAF URI -> MIME + 픽셀 크기 + raw bytes 추출 [IO thread] |
| `generateReferenceKey(mimeType)` | `media/img-{uuid}.{ext}` 명명 규칙 발급 |
| `calculateAspectRatioScale(handle, dx, dy, image)` | 종횡비 유지 스케일 계산 |

### 4.6 SSoT 상수

| 상수 | 값 | 설명 |
|------|-----|------|
| `MAX_RENDER_DIMENSION` | 2048 | 다운샘플링 최대 dimension. ImageBitmapCache + insertImage 양쪽에서 참조 |

---

## 5. Presentation Layer

### 5.1 ImageRenderer (interface)

**패키지**: `com.starpiece.docunote.presentation.rendering`

**책임**: Page-local 좌표계에서 `ImageElement` 단일 인스턴스를 렌더링. 좌표 변환, Bitmap 캐싱/디코딩, 텍스트/손글씨/도형/배경 렌더링은 책임 외 (SRP).

```kotlin
interface ImageRenderer {
    fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
    fun renderHandles(canvas: Canvas, element: ImageElement)
}
```

| 메서드 | 책임 |
|--------|------|
| `render` | ImageElement 렌더링 (Bitmap 디코딩 + Transform 적용 + placeholder fallback) |
| `renderHandles` | 선택된 이미지의 편집 핸들 렌더링 (8 ResizeHandle + 1 RotationHandle) |

**매체 시각 동등성**: Editor / Thumbnail / PDF 매체 모두 동일 `ImageElement` 입력에 대해 시각 동등 결과 보장.

### 5.2 ImageRendererImpl

**패키지**: `com.starpiece.docunote.presentation.image.rendering`

```kotlin
class ImageRendererImpl(
    private val imageBitmapCache: ImageBitmapCache,
    private val dpi: Float,
    private val imageByteSourceResolver: ImageByteSourceResolver = ImageByteSourceResolver.EMPTY
) : ImageRenderer
```

**의존성**:

| 의존 | 역할 |
|------|------|
| `imageBitmapCache` | Bitmap LRU 캐시 (생성자 주입) |
| `dpi` | 화면 DPI (EMU -> Pixel 변환용) |
| `imageByteSourceResolver` | referenceKey -> raw byte 조회 (DIP). 기본값: `EMPTY` |

#### 5.2.1 렌더링 알고리즘 (render / renderImageElement)

1. **좌표 변환**: `CoordinateSystem.emuToPixel`로 `ImageElement.bounds` (RectEMU, Long) -> pixel (Float) 변환
2. **Bitmap 캐시 조회**: `imageBitmapCache.get(referenceKey, byteSource)`. byteSource lambda가 cache miss 시에만 `imageByteSourceResolver.resolveBytes(referenceKey)` 호출
3. **Transform 적용**: `CanvasTransformHelper.withElementTransform`으로 `element.transform` Canvas 적용 (Scale -> Rotate -> Translate 순)
4. **렌더링**: Bitmap 존재 시 `Canvas.drawBitmap(bitmap, null, dstRect, bitmapPaint)`, null 시 placeholder 렌더링
5. **테두리** (`style.border` non-null 시, bitmap non-null 분기 한정): `drawBitmap` 직후 `LinePaintConfigurator.configure(borderPaint, border, dpi)` -> `Canvas.drawRect(dstRect, borderPaint)`
   - `withElementTransform` 블록 내부 — 회전된 이미지의 테두리가 자동 회전 정합
   - 두께는 Points -> `CoordinateSystem.pointToPixel` (생성자 주입 `dpi`) 변환 — `LinePaintConfigurator` 가 단일 변환 지점 (§5.5). Editor / PDF / Thumbnail / ephemeral 매체가 동일 본문을 공유 (DPI 만 매체별 주입)
   - `STROKE` `drawRect` 는 stroke 중심 정렬 — Shape 외곽선 / HandleRenderer 와 동일 거동

#### 5.2.2 Placeholder 렌더링

Bitmap 디코딩 실패 시 시각적 fallback.

**스타일 미적용 정책**: placeholder 경로에는 `style.border` 를 적용하지 않습니다 — 테두리 drawRect 가 bitmap non-null 분기 내부에만 존재합니다. placeholder 의 오류 진단 시각 (회색 박스 + X) 이 사용자 스타일과 결합하지 않습니다.

| 요소 | 설명 |
|------|------|
| 배경 | 밝은 회색 (`#F0F0F0`) 채우기 |
| 테두리 | 회색 (`#CCCCCC`) stroke (2px) |
| X 표시 | 대각선 2개 (회색, 2px) |

**SSoT 상수** (companion object):

| 상수 | 값 | 설명 |
|------|-----|------|
| `PLACEHOLDER_FILL_COLOR_HEX` | `#F0F0F0` | placeholder 채우기 색상 |
| `PLACEHOLDER_STROKE_COLOR_HEX` | `#CCCCCC` | placeholder 테두리/X 색상 |
| `PLACEHOLDER_STROKE_WIDTH_PX` | `2f` | placeholder stroke 두께 (px) |

#### 5.2.3 편집 핸들 렌더링 (renderHandles)

`HandleRenderer`에 위임. `HandleRenderer.renderHandles(canvas, bounds, transform, dpi)` 호출.

**핸들 구성**: 8 ResizeHandle + 1 RotationHandle (`HandlePosition.boundsHandlePositions` SSoT).

**핸들 시각**: 흰색 채우기 원 (배경) + 파란색 테두리 원 (전경), 반경 8px, 테두리 2px.

**Shape/Image 통합 SSoT**: ShapeRendererImpl과 동일 HandleRenderer 위임 path를 통해 동일 핸들 시각 보장.

#### 5.2.4 Paint 풀링 (GC 압력 제거)

| Paint | 용도 |
|-------|------|
| `bitmapPaint` | `Canvas.drawBitmap` (antiAlias + filterBitmap) |
| `placeholderFillPaint` | placeholder 배경 채우기 |
| `placeholderStrokePaint` | placeholder 테두리/X 표시 |
| `borderPaint` | 사용자 테두리 (`style.border`) drawRect. `STROKE` + antiAlias 고정 초기화, 가변 속성 (color / strokeWidth / cap / join / pathEffect) 은 `LinePaintConfigurator.configure` 가 매 호출 전부 재설정 — element 간 속성 누수 없음 |

재사용 `RectF` (`dstRect`) -- 매 렌더링 호출마다 새 인스턴스 생성 방지.

### 5.3 ImageBitmapCache

**패키지**: `com.starpiece.docunote.presentation.image.cache`

**책임**: `referenceKey` -> Bitmap 디코딩 + LRU 캐시. 동일 이미지의 반복 디코딩 방지.

```kotlin
class ImageBitmapCache {
    fun get(referenceKey: String, byteSource: () -> ByteArray?): Bitmap?
    fun invalidate(referenceKey: String)
    fun clear()
    fun onLowMemory()
    fun cleanup()
    fun getCacheStatistics(): Map<String, Any>
}
```

**캐시 정책**:

| 항목 | 값 |
|------|-----|
| 최대 크기 | 50MB (`MAX_CACHE_SIZE_BYTES`) |
| 크기 기준 | `Bitmap.allocationByteCount` |
| LRU 구현 | `android.util.LruCache<String, Bitmap>` |
| Bitmap Config | `ARGB_8888` (4 bytes/pixel) |

**다운샘플링**: `BitmapFactory.Options.inSampleSize` 사용. `ImageViewModel.MAX_RENDER_DIMENSION` (2048) 초과 시 2의 거듭제곱 배율로 축소.

**`get` 알고리즘**:

1. `cache.get(referenceKey)` -- cache hit 시 즉시 반환
2. Cache miss: `byteSource()` 호출 -> byte 획득
3. `calculateInSampleSize(bytes)` -- 다운샘플링 비율 계산
4. `BitmapFactory.decodeByteArray(bytes, options)` -- Bitmap 디코딩
5. `cache.put(referenceKey, bitmap)` -- 캐시 저장
6. Bitmap 반환 (디코딩 실패 시 null)

**캐시 통계**: `getCacheStatistics()`로 size, maxSize, hits, misses, hitRate 조회 가능.

**DI 등록**: `single` (process 전역 1 인스턴스). 모든 ImageRenderer가 동일 캐시 공유.

### 5.4 ImageLayer (Composable)

**패키지**: `com.starpiece.docunote.presentation.compose.screens.layers`

**Z-Index**: 2.7f (ShapeLayer Z=2.5 위, CursorLayer Z=3 아래).

**책임 (SRP)**: 선택된 이미지의 선택 영역 테두리 + 편집 핸들(및 조작 중 본체 / crop 편집 프리뷰) 렌더링을 담당. 완성된 이미지 렌더링은 RenderingPipeline 경로에서 처리.

```kotlin
@Composable
fun ImageLayer(
    selectedImageElement: ImageElement?,
    imageEphemeralActive: Boolean,
    ownerPageTopContentPx: Float?,
    mediaContext: RenderMediaContext,
    imageRenderer: ImageRenderer,
    transformState: TransformState = TransformState.IDENTITY,
    cropPreviewActive: Boolean = false,
    modifier: Modifier = Modifier
)
```

**파라미터**:

| 파라미터 | 설명 |
|---------|------|
| `selectedImageElement` | 선택된 이미지 (null이면 렌더링 스킵) |
| `imageEphemeralActive` | 조작 중(release-commit 반영 전) 한정으로 선택 이미지 본체를 ephemeral 소스로 함께 그릴지 게이팅 |
| `ownerPageTopContentPx` | 선택 이미지 owner page 의 pageTop(content pixel). `Float?` — `null`(owner 미해결)이면 블록 자체가 진입하지 않는다 |
| `mediaContext` | 매체(Editor / Thumbnail / PDF) 별 DPI / 색상 공간 context |
| `imageRenderer` | 이미지 렌더러 (EditorDependencies에서 주입) |
| `transformState` | 줌/패닝 변환 상태 (Content -> Screen 변환). IDENTITY 바인딩 |
| `cropPreviewActive` | crop 편집 중 — committed·resize-핸들 경로 대신 편집 전용 프리뷰(full source + dim + crop 창 outline + crop 핸들)를 그린다 |

**렌더링 흐름**:

1. `selectedImageElement != null` **&&** `ownerPageTopContentPx != null` 일 때만 Canvas 렌더링 실행
2. `CanvasTransformHelper.withViewportTransform(canvas, transformState)` 적용
3. `canvas.translate(0f, ownerPageTopContentPx)` 로 owner pageTop 주입 (블록 내부 save/restore 로 격리)
4. `imageRenderer.renderHandles(...)` (및 게이팅에 따라 본체 / crop 프리뷰) 호출

**owner pageTop 미해결 정책**: `ownerPageTopContentPx` 가 `null` 이면 그 프레임의 블록 자체가 진입하지 않는다 — **`0f` fallback 을 두지 않는다**. `0f` 로 대체하면 owner 가 첫 page 인 것처럼 그려져 "1페이지 밴드 오위치" 가 조용히 재생산되므로, 미해결을 nullable 타입으로 표현해 진입 조건을 컴파일 시점에 강제한다 (ShapeLayer 와 동형).

**Compose 최적화**:

- 진입 조건 미충족 시 Canvas 그리기 연산 스킵
- Paint 풀링 (ImageRendererImpl 내부)
- 파라미터 변경 시에만 recomposition

### 5.5 공유 유틸리티

#### CanvasTransformHelper

**패키지**: `com.starpiece.docunote.presentation.rendering.util`

`object`로 선언. 두 가지 transform 유틸리티 제공:

| 메서드 | 용도 |
|--------|------|
| `withElementTransform` | ElementTransform (이동/회전/스케일)을 Canvas에 적용. identity 시 save/restore 스킵 |
| `withViewportTransform` | TransformState (줌/패닝)을 Canvas에 적용. identity 시 save/restore 스킵 |

Shape/Image 모듈이 공유.

#### HandleRenderer

**패키지**: `com.starpiece.docunote.presentation.rendering.util`

**책임**: 선택된 요소의 편집 핸들을 동일 스타일로 렌더링하는 공유 유틸리티 (DRY).

```kotlin
class HandleRenderer {
    fun renderHandles(canvas: Canvas, bounds: RectEMU, transform: ElementTransform, dpi: Float)
    fun cleanup()
}
```

**핸들 시각 SSoT**:

| 상수 | 값 |
|------|-----|
| `HANDLE_RADIUS_PX` | 8f |
| `HANDLE_STROKE_WIDTH_PX` | 2f |
| 채우기 | 흰색 (`Color.WHITE`) |
| 테두리 | 파란색 (`Color.BLUE`) |

Paint 풀링으로 GC 압력 제거. ShapeRendererImpl + ImageRendererImpl이 동일 인스턴스 패턴으로 사용.

#### LinePaintConfigurator

**패키지**: `com.starpiece.docunote.presentation.rendering.util`

**책임**: `LineStyle` -> `Paint` 변환 SSoT — Shape 외곽선 (ShapeRendererImpl 위임) 과 Image 테두리 (ImageRendererImpl `borderPaint`) 가 동일 `LineStyle` 입력에 대해 동일 Paint 구성을 얻습니다.

```kotlin
object LinePaintConfigurator {
    fun configure(paint: Paint, lineStyle: LineStyle, dpi: Float)
    fun dashIntervals(dashPattern: LineDash, strokeWidthPx: Float): FloatArray?
}
```

`paint.style` / `paint.isAntiAlias` 는 설정하지 않습니다 (호출측 소유 — 풀링 Paint 가 STROKE + antiAlias 고정 초기화). 변환 규약 (color / pt -> px 두께 / cap·join 매핑 / dash 산식) 의 단일 정의는 [renderer spec v0.10 section 5.6](/Docs/Specs/renderer/docunote-renderer-spec-v0.10) 입니다.

---

## 6. 좌표계 및 단위 체계

### 6.1 Page-local EMU bounds

모든 `ImageElement.bounds`는 Page-local EMU 좌표계로 표현된다. Page 좌상단이 `(0, 0)`.

- `RectEMU` 의 좌표 타입: `Long` (A0 페이지 + multi-page 누적 안전)
- EMU 변환 SSoT: `CoordinateSystem.EMU_PER_INCH = 914,400` (ISO/IEC 29500)
- pixel -> EMU: `CoordinateSystem.pixelToEMU(pixel: Float, dpi: Float): Long`
- EMU -> pixel: `CoordinateSystem.emuToPixel(emu: Long, dpi: Float): Float`

### 6.2 Bitmap 스케일링

**MAX_RENDER_DIMENSION SSoT**: `ImageViewModel.MAX_RENDER_DIMENSION = 2048`

이미지 원본 크기가 2048px 초과 시 두 곳에서 동일 상수를 참조하여 일관된 다운샘플링 적용:

| 적용 위치 | 동작 |
|----------|------|
| `ImageViewModel.readBytesAndMetadata` | 삽입 시점: 비례 축소된 픽셀 크기로 EMU bounds 산출 |
| `ImageBitmapCache.calculateInSampleSize` | 렌더링 시점: `inSampleSize` (2의 거듭제곱)으로 Bitmap 다운샘플링 |

### 6.3 ElementTransform 적용 순서

`ElementTransform` (Scale -> Rotate -> Translate):

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `offsetX` | `Long` | X 이동량 (EMU) |
| `offsetY` | `Long` | Y 이동량 (EMU) |
| `rotation` | `Float` | 회전 각도 (도 단위, 시계 방향) |
| `scaleX` | `Float` | X 스케일 (1.0 = 원본) |
| `scaleY` | `Float` | Y 스케일 (1.0 = 원본) |

Canvas 적용 순서 (`CanvasTransformHelper.withElementTransform`):

1. `canvas.translate(offsetX, offsetY)` -- EMU -> pixel 변환 후
2. `canvas.rotate(rotation, pivotX, pivotY)` -- pivot = bounds 중심
3. `canvas.scale(scaleX, scaleY, pivotX, pivotY)` -- pivot = bounds 중심

`combine` 연산: 이동량 합산, 회전 합산, 스케일 곱산.

---

## 7. DI Configuration

```mermaid
graph LR
    subgraph "DataModule (single)"
        MBS_S["MediaBytesStore<br/>(singleton)"]
        IBSR_A["ImageByteSourceResolver<br/>(alias → MBS)"]
        IBS_A["ImageByteSink<br/>(alias → MBS)"]
        DDS["DnoteDocumentSerializer<br/>(IBSR + IBS 주입)"]
    end

    subgraph "ViewModelModule (factory / single / scoped)"
        IE_F["ImageEngine<br/>(factory → ImageEngineImpl)"]
        IBC_S["ImageBitmapCache<br/>(singleton)"]
        IRI_F["ImageRendererImpl<br/>(factory: IBC + dpi + IBSR)"]
        IVM_VM["ImageViewModel<br/>(viewModel: IE + EVM + CR + dpi + IBS)"]
    end

    subgraph "EditorDependencies (scoped)"
        ED["EditorDependencies"]
    end

    MBS_S --> IBSR_A
    MBS_S --> IBS_A
    IBSR_A --> DDS
    IBS_A --> DDS
    IBSR_A --> IRI_F
    IBS_A --> IVM_VM
    IE_F --> IVM_VM
    IBC_S --> IRI_F
    IRI_F --> ED
    IE_F --> ED
```

**등록 상세**:

| 클래스 | DI Scope | Module | 비고 |
|--------|----------|--------|------|
| `MediaBytesStore` | `single` | DataModule | process 전역 1 인스턴스 |
| `ImageByteSourceResolver` | `single` (alias) | DataModule | `get<MediaBytesStore>()` 재사용 |
| `ImageByteSink` | `single` (alias) | DataModule | `get<MediaBytesStore>()` 재사용 |
| `ImageEngine` | `factory` | ViewModelModule | `ImageEngineImpl()` (stateless, builder-only) |
| `ImageBitmapCache` | `single` | ViewModelModule | process 전역 1 인스턴스 |
| `ImageRendererImpl` | `factory` | ViewModelModule | `parametersOf(imageBitmapCache, dpi)` + `get<ImageByteSourceResolver>()` |
| `ImageViewModel` | `viewModel` | ViewModelModule | `parametersOf(editorViewModel, dpi)` + `get<ImageByteSink>()` |
| `EditorDependencies` | `scoped` | ViewModelModule | `imageEngine`, `imageRenderer` 포함 |

---

## 8. 관련 Spec

| Spec | 관련 영역 |
|------|----------|
| [Domain Model Spec v0.8](/Docs/Specs/domain-model/docunote-domain-model-spec) | PageElement sealed hierarchy, ImageElement / ImageStyle / ImageCrop 정의 (section 3.9.3 / section 5.8) |
| [.dnote Format Spec v2.7](/Docs/Specs/dnote/dnote-format-spec) | media/ 파트 구조, referenceKey 명명 규칙, ImageElement style wire 형상 (section 6.6.4) |
| [LayoutEngine Spec v0.4](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | Split/Merge 시 overlay translatedY 사용 (section 8.3 / section 9.3) |
| [Renderer Spec v0.10](/Docs/Specs/renderer/docunote-renderer-spec-v0.10) | ImageRenderer sub-renderer 정의, 테두리 시각화, LinePaintConfigurator 공유 유틸 |
| [Shape Spec v0.2](/Docs/Specs/shape/docunote-shape-spec) | LineStyle / LineDash 타입 정의 (ImageStyle.border 재사용) |
| [Editor Spec v0.13](/Docs/Specs/editor/docunote-editor-spec-v0.13) | Image 선택 중 insert 탭 스타일 라우팅 (section 11.5) |
