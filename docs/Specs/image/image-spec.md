# Image Spec

## 메타데이터

| 항목 | 내용 |
|------|------|
| Date | 2026-09-02 |
| Status | Draft |
| Scope | 이미지 element 모델 · 원본 · LOD 와 바이트 수명 · SAF 삽입 · crop · 테두리 스타일 · 비트맵 캐시 · 렌더링 |
| Bounded Context | `core/document/image`, `domain/image`, `core/rendering/image` |
| Related | [Domain Model Spec](../domain-model/domain-model-spec.md), [Shape Spec](../shape/shape-spec.md), [Renderer Spec](../renderer/renderer-spec.md), [.typen 형식 Spec](../file-format/file-format-spec.md), [LayoutEngine Spec](../layout-engine/layout-engine-spec.md), [Editor Spec](../editor/editor-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절의 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목에는 등급을 표기한다. 무표기 절은 금지된다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "Image Spec §N" 이 성립하기 위한 전제)
- 모델 계층의 invariant ID (`I-PE1` 등) 는 [Domain Model Spec](../domain-model/domain-model-spec.md) 이 정의하며 본 문서는 인용만 한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) 의 모듈 지도이며, 본 문서는 자기 모듈의 의존 관계를 §2.8 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반 (`{경로.kt:심볼}`) 으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.

---

## 1. Overview [목표 설계]

### 1.1 Module 책임 [목표 설계]

Image Module은 Typen 문서에 이미지를 삽입, 변환(이동/크기 조절/회전/crop), 삭제, 렌더링하는 기능을 제공한다.

**핵심 책임**:

- SAF(Storage Access Framework)를 통한 이미지 선택 및 바이너리 로딩
- 배치 모드 — 고른 이미지를 사용자가 누른 페이지·지점에 넣는다(고스트 미리보기 · 안내 배너 · 페이지 바깥 dim, §12)
- 이미지 원본 바이트는 문서 값 밖 본문 저장소가 원본 키로 쥐고, element 는 원본 키와 LOD 를 갖는다 — 원본의 수명은 그 키를 쥔 값의 도달성과 같다(§13)
- `ImageElement` (PageElement sealed 자식 3/3) 빌드 및 Document overlay 추가
- 이미지 선택/이동/크기 조절/회전/crop/삭제 상태 머신 관리 (§4.2) + 순서 조정(겹침 층 안 앞뒤, §4.4)
- 이미지 테두리 스타일(`ImageStyle.border`) + crop 영역(`ImageStyle.crop`) 편집 및 렌더링
- Bitmap 디코딩 + LRU 캐시 기반 렌더링
- 편집 핸들 (8 ResizeHandle + 1 RotationHandle — crop rect 가 이미지 축에 나란하지 않으면 변 중점 4 를 뺀 꼭짓점 4 + 회전, crop 모드에서는 crop 마크 8 + 회전 핸들) 렌더링
- `.typen` media/ 파트 통합 (serialize/deserialize)

### 1.2 아키텍처 개요 [목표 설계]

```mermaid
graph TB
    subgraph "Domain Layer"
        IE[ImageEngine<br/><i>interface</i>]
        IEI[ImageEngineImpl]
        IM[MediaBodyKey · MediaBody · ImageLod<br/><i>원본 키 · 원본 · LOD (Domain Model §12)</i>]
        IP[ImagePlacement<br/><i>object</i>]
        IElem[ImageElement<br/><i>: PageElement</i>]
    end

    subgraph "Application Layer"
        IVM[ImageViewModel<br/><i>: ViewModel</i>]
        ETC[ElementTransformController&lt;ImageElement&gt;]
    end

    subgraph "Presentation Layer"
        IR[ImageRenderer<br/><i>interface</i>]
        IRI[ImageRendererImpl]
        IBC[ImageBitmapCache<br/><i>LRU 50MB</i>]
        BLE[BitmapImageLodEncoder<br/><i>: ImageLodEncoder</i>]
        BII[BitmapImageIntake<br/><i>: ImageIntake</i>]
        IL[ImageLayer<br/><i>@Composable</i>]
        HR[HandleRenderer<br/><i>공유 유틸리티</i>]
        CTH[CanvasTransformHelper<br/><i>object</i>]
        LPC[LinePaintConfigurator<br/><i>object</i>]
    end

    IEI -->|implements| IE
    IElem -->|has key · LOD| IM

    IVM -->|owns| ETC
    IVM -->|uses, 배치 고스트·확정| IE
    IVM -->|uses, 원본 크기·삽입 사각형| IP
    IVM -->|creates · pins| IM
    IVM -->|encodes LOD| BLE
    IVM -->|accepts picked bytes| BII
    ETC -->|dispatches| EC[EditorCommand.ReplaceOverlay<br/>EditorCommand.RelocateOverlay<br/>EditorCommand.RemoveOverlay<br/>EditorCommand.ReorderOverlay]
    IVM -->|dispatches, 배치 확정 전용| ECA[EditorCommand.AddOverlay]

    IRI -->|implements| IR
    IRI -->|peeks body via mediaContext.bodies| IM
    IRI -->|uses| IBC
    IRI -->|delegates| HR
    IRI -->|uses| CTH
    IRI -->|delegates| LPC

    IL -->|calls| IR

    IEI -->|creates| IElem
```

### 1.3 데이터 흐름 [목표 설계]

```mermaid
sequenceDiagram
    participant User as 사용자
    participant SAF as Storage Access Framework
    participant IVM as ImageViewModel
    participant IE as ImageEngine
    participant EVM as EditorViewModel
    participant IRI as ImageRendererImpl
    participant IBC as ImageBitmapCache
    participant Canvas as Canvas

    Note over User,Canvas: === 이미지 삽입 흐름 (배치 모드, §12) ===
    User->>SAF: 이미지 선택
    SAF->>IVM: Content URI 반환 → prepareImagePlacement(uri)
    IVM->>IVM: readBytes(uri) → ImageIntake.accept(형식 판별 · 필요하면 다시 부호화)<br/>[IO thread]
    IVM->>IVM: ImagePlacement.naturalSize(96 dpi) → MediaBody(받아들인 바이트)<br/>→ ImageLodEncoder.encode [IO] → BodyKeys.newMedia(형식) → 저장소에 고정
    Note over IVM: pendingPlacement(body 키 · lod) 설정 = 배치 모드
    User->>IVM: 페이지를 누르고 끌기 → updatePlacementGhost(pageId, center)
    IVM->>IE: buildImage(body, lod, mime,<br/>ImagePlacement.place(…)) — 고스트
    User->>IVM: 떼기 → commitPlacement(pageId, center)
    IVM->>IE: buildImage(… 현재 문서로 다시 구한 사각형)
    IVM->>EVM: dispatch(AddOverlay(Target.Page(pageId), element)) → 선택
    User->>IVM: 취소(배너 · Back · Esc · 도구 전환) → cancelPlacement()
    Note over IVM: 대기 이미지 · 고스트를 놓는다 → 원본 키 도달 불가 → 원본 해제 (§12.3)

    Note over User,Canvas: === 조작(선택/이동/크기/회전/crop) 흐름 ===
    Note over IVM: ElementTransformController 가 단일 소유 (§4.2·§4.4)

    Note over User,Canvas: === 렌더링 흐름 ===
    EVM-->>IRI: RenderingPipeline 경유
    IRI->>IRI: mediaContext.bodies.peek(element.body)<br/>(없으면 화면은 element.lod, PDF · 썸네일은 실패)
    IRI->>IBC: 화면 원본 있음 → screenOriginal(element.body, 원본, 문맥 원본 조회)<br/>(기다리지 않음 — 준비 전이면 작업자에 요청, LOD 로 그림)<br/>PDF · 썸네일 → get(element.body, 원본) · 원본 없거나 준비 전 → getLod(element.body, lod)
    Note over IBC: hit = 캐시 키 + 원본 키 인스턴스 정체성<br/>miss 시 바이트를 디코딩
    IBC-->>IRI: Bitmap (decoded + cached)
    IRI->>Canvas: drawBitmap (crop non-null 시 crop rect clip<br/>+ source 배치 행렬 + 부분 비트맵)
    IRI->>Canvas: drawRect (테두리 — style.border non-null 시,<br/>drawBitmap 직후. placeholder 경로 미적용)

    Note over User,Canvas: === .typen 저장 흐름 ===
    Note over EVM: serialize 가 element.body 로 본문 저장소에서 찾은 바이트를<br/>참조 키(body.raw) 이름의 ZIP media/ entry 로 쓴다 (§3.2)
```

---

## 2. Domain Layer [목표 설계]

### 2.1 ImageEngine (interface) [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/typen/domain/image/`

**책임**: 원본 키 · LOD(§13) + MIME + 삽입 사각형(위치·크기) 입력으로부터 immutable `ImageElement`를 산출하는 builder-only 엔진. 원본 크기 환산과 위치 산출은 하지 않는다 — 배치 산식 `ImagePlacement`(§12.2)의 몫이다. Document mutation 책임은 보유하지 않는다.

```kotlin
interface ImageEngine {
    fun buildImage(
        body: MediaBodyKey,
        lod: ImageLod,
        mimeType: String,
        bounds: RectEMU
    ): ImageElement
}
```

**파라미터**:

| 파라미터 | 타입 | 설명 | 제약 |
|---------|------|------|------|
| `body` | `MediaBodyKey` | 원본 키 — 원본은 호출자가 이미 본문 저장소에 고정했다 (§13) | `raw` = `media/img-{uuid}.{ext}` 형식 |
| `lod` | `ImageLod` | 그 원본의 LOD (§13) | — |
| `mimeType` | `String` | MIME 타입 — 새로 넣는 이미지는 `MediaFormat` 셋 중 하나(§3.2). 기존 문서의 element 는 그 밖 문자열도 담는다(reader 무검사 — [.typen 형식 Spec](../file-format/file-format-spec.md) §7.2) | `image/png`, `image/jpeg`, `image/webp` |
| `bounds` | `RectEMU` | 삽입 사각형 (page-local EMU) | 폭·높이 >= 1 EMU |

**반환**: 새 `ElementId`가 발급된 immutable `ImageElement`. `zOrder` 는 builder 가 도형·이미지 겹침 층 값(`StackingTier.GRAPHICS`, 0)으로 고정 배정하며, 호출자가 `zOrder` 를 지정하는 인자는 없다 — 층을 깨는 값을 넣을 통로를 두지 않는다. 층 값의 권위와 합성 순서 규칙은 [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9 가 소유한다.

코드 대응: `app/src/main/java/com/starpiece/typen/domain/image/ImageEngine.kt:ImageEngine`

### 2.2 ImageEngineImpl [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/typen/domain/image/`

`ImageEngine` 의 표준 구현.

**bounds**: 받은 `bounds` 를 그대로 element 의 bounds 로 쓴다 — 원본 크기 환산은 `ImagePlacement.naturalSize`, 위치·맞춤은 `ImagePlacement.place` 가 맡는다(§12.2).

- `ElementId.generate()`로 UUID 기반 식별자 자동 발급
- `zOrder = StackingTier.GRAPHICS.zOrder` (도형·이미지 겹침 층 값 0) 고정 배정
- invariant I-PE1 은 입력 검증으로 보장: `bounds.width >= 1 && bounds.height >= 1`

**입력 검증**: `require`로 폭이나 높이가 1 EMU 미만인 bounds 를 즉시 throw (`IllegalArgumentException`).

코드 대응: `app/src/main/java/com/starpiece/typen/domain/image/ImageEngineImpl.kt:ImageEngineImpl`

### 2.3 ImageElement [목표 설계]

**패키지**: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/`

**sealed 분기**: `PageElement` (sealed interface) 의 자식 3/3.

**직렬화**: kotlinx 직렬화 어노테이션이 없다 — wire 형상(갈래 이름 `"image"` · `referenceKey` 문자열, 3.0 은 LOD 크기 `lod` 를 더한다)은 Data 의 overlay 직렬화기가 쓰고 읽는다([Storage Spec](../storage/storage-spec.md) §8.1 · [.typen 형식 Spec](../file-format/file-format-spec.md) §6.6.4).

```kotlin
class ImageElement(
    override val id: ElementId,
    override val bounds: RectEMU,
    override val zOrder: Int,
    val body: MediaBodyKey,          // 원본 키 (기본값 없음)
    val mimeType: String,
    val lod: ImageLod,               // LOD (기본값 없음)
    val transform: ElementTransform = ElementTransform.IDENTITY,
    val style: ImageStyle = ImageStyle.DEFAULT
) : PageElement
```

**프로퍼티**:

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `id` | `ElementId` | Document 내 유일 식별자 (value class, UUID 기반) |
| `bounds` | `RectEMU` | Page-local EMU 바운딩 박스 — crop 적용 시 **잘린 부분영역** (crop rect) 을 표현 (§2.4) |
| `zOrder` | `Int` | 도형·이미지 겹침 층 값(0) — 합성 순서의 1차 키 (작을수록 아래). 같은 층 안의 앞뒤는 `Page.overlays` 리스트 순서가 정하며, 이미지는 항상 손글씨(층 1) 아래에 그려진다 ([Domain Model Spec](../domain-model/domain-model-spec.md) §3.9) |
| `body` | `MediaBodyKey` | 원본 키 — 원본 바이트는 본문 저장소가 쥔다 (§13). `raw` 가 `.typen` media/ 파트 entry key (`media/img-{uuid}.{ext}`)이고 wire 에는 이 문자열이 `referenceKey` 로 실린다. 기본값이 없어 생성 지점이 원본 키를 빠뜨리면 컴파일되지 않는다 |
| `mimeType` | `String` | MIME 타입 — 새로 넣는 이미지는 `MediaFormat` 셋(`image/png`, `image/jpeg`, `image/webp`) 중 하나, 기존 문서의 element 는 그 밖 문자열도 담는다(§3.2) |
| `lod` | `ImageLod` | 원본에서 만든 LOD (§13) — 원본이 메모리에 없거나 원본 비트맵이 준비되기 전에 화면이 쓴다. 기본값 없음 |
| `transform` | `ElementTransform` | 아핀 변환 (이동/회전/스케일). 기본값: `IDENTITY` |
| `style` | `ImageStyle` | 이미지 시각 스타일 (테두리 + crop). 기본값: `ImageStyle.DEFAULT` (§2.4) |

**invariant**:

| ID | 규칙 | 검증 위치 |
|----|------|----------|
| I-PE1 | `bounds.width > 0 && bounds.height > 0` | `init` 블록. 위반 시 `DomainInvariantViolation` throw |

**메서드**:

- `translated(deltaX: Long, deltaY: Long): ImageElement` -- 이동량을 `transform` 의 offset 에 더한 새 인스턴스 반환. `bounds` 는 그대로이고(이동은 변환에 누적된다) 나머지 필드도 보존. 기하가 아니라 이동의 표현이며, 조작 중 이동(`ImageElementRebuilder.rebuildMoved` 가 위임)과 용지 변경의 페이지 안 밀어 넣기(`translatedIntoPage` — Domain Model Spec §5.2 I-P6)가 함께 쓰는 단일 산출점.
- `inkOutsetEmu(): Long` -- 테두리 잉크가 표시 rect 밖으로 나가는 축 방향 최대 돌출량(EMU) — 잉크 경계(`inkBoundsEmu`, Domain Model Spec §3.9)의 확장 폭. 테두리가 없으면 0. 테두리는 crop rect 에 그려지므로 직각 모서리 · 닫힌 경로로 `LineInkExtent.outsetEmu`([Shape Spec](../shape/shape-spec.md) §2.8)에 위임한다(레거시 배율 `max(|scaleX|, |scaleY|)` 포함).
- `withZOrder(zOrder: Int): ImageElement` -- 겹침 층 값만 바꾼 인스턴스 반환. 값이 현재와 같으면 같은 인스턴스, 다르면 `zOrder` 외 전 필드(`bounds`, `body`, `mimeType`, `lod`, `transform`, `style` — crop · 테두리 포함) 보존. `.typen` reader 의 겹침 층 로드 정규화 전용 (Domain Model Spec §3.9).

**immutability**: `class` (not `data class`)로 선언. 모든 프로퍼티 `val`. 변경 시 새 인스턴스 생성 (copy-on-write).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/ImageElement.kt:ImageElement`

### 2.4 ImageStyle / ImageCrop [계약]

**패키지**: `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/` (Android 비의존 — Domain Layer)

**책임**: 이미지 시각 스타일 (영구 테두리 + crop 영역). 불변 데이터 + with* builder.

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
    fun withCrop(crop: ImageCrop?): ImageStyle

    companion object {
        val DEFAULT = ImageStyle()   // 테두리 없음, crop 없음
    }
}

@Serializable
data class ImageCrop(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val topRightDy: Float = 0f,
    val bottomLeftDx: Float = 0f
) {
    companion object {
        const val CONTRACT_TOLERANCE: Float = 1e-5f
        const val CONTRACT_TOLERANCE_EMU: Double = 2.0
        fun contractTolerance(cropRectWidthEmu: Long, cropRectHeightEmu: Long): Float
    }
}
```

**프로퍼티**:

| 프로퍼티 | 타입 | 설명 |
|---------|------|------|
| `border` | `LineStyle?` | 영구 테두리 선 스타일. `null` = 테두리 없음 (기본). `core/document/shape` 의 `LineStyle` 재사용 — color(ARGB Int) / width(Points) / dashPattern / capStyle / joinStyle ([Shape Spec](../shape/shape-spec.md) 참조) |
| `crop` | `ImageCrop?` | crop 평행사변형 — crop rect 를 source 분율 공간으로 옮긴 값. 렌더링(알고리즘 상세 §5.2.1)·crop 편집 UI(§4.2·§5.1)·비-throw advisory 검증(`DocumentValidator.adviseImageCrop`) 전부 적용됨. `null` = crop 없음 (기본) |

**with* builder 계약**: `withBorderColor` / `withBorderWidth` / `withBorderDash` 는 테두리 없음 (`border == null`) 상태에서 기본 `LineStyle` 로 활성 후 해당 속성을 적용합니다. `withBorder(null)` 이 테두리 해제입니다. `withCrop` 은 `crop` 만 교체하며 `border` 는 `copy()` 로 보존합니다.

**ImageCrop 의미론** ([ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md)): source rect(이미지 원본 전체가 놓인 사각형)를 0..1 로 정규화한 source 분율 공간에서, crop rect(`bounds`)의 세 꼭짓점이 놓인 자리다 — 소스 비트맵 픽셀 해상도와 무관하다.

- 왼쪽 위 TL = `(left, top)` · 오른쪽 위 TR = `(right, top + topRightDy)` · 왼쪽 아래 BL = `(left + bottomLeftDx, bottom)` · 오른쪽 아래 BR = TR + BL − TL(저장하지 않는다)
- 두 오프셋이 0 이면 source 축에 나란한 사각형 `(left, top)` ~ `(right, bottom)` 이다(전체 이미지 = `(0, 0, 1, 1)`). 0 이 아니면 crop rect 가 source 에 대해 돈 것이다(자르기 모드 회전 — §4.4). 비균일 scale 로 저장된 구 문서의 이미지는 이때 기운 사각형이 아니라 전단된 평행사변형이 된다
- 꼭짓점은 crop rect 의 TL · TR · BL 에 대응하므로 방향을 담는다 — source 가 180° 돌면 `left = 1 · right = 0` 이고 순서를 보정하지 않는다
- 평행사변형은 crop rect 에 붙은 값이라 자르기 모드 밖의 이동 · 리사이즈 · element 회전은 crop 을 바꾸지 않는다 — 리사이즈는 crop rect 기준(반대편 고정)으로 크기를 바꾸고, 기운 crop 은 꼭짓점(종횡비 고정) 리사이즈만이라 source 를 전단하지 않는다(§4.4 크기 조절 핸들 집합). 자르기 모드의 조작(crop 마크 · crop rect 회전 · crop rect 이동)은 이미지를 화면에 둔 채 crop rect 를 바꿔(회전이면 element 회전도) 이 값을 다시 구한다

**의미 계약(덮임 — source rect 가 crop rect 를 다 덮는다)**: 여섯 값이 유한하고, 네 꼭짓점이 모두 `[0, 1]²` 안이며, 두 변 벡터(TR − TL · BL − TL)의 길이가 0 이 아니고 넓이(외적)가 0 이 아니다. 꼭짓점의 경계 밖 넘침은 허용 오차 `contractTolerance(crop rect 폭, 높이)` 이내면 안으로 본다 — `CONTRACT_TOLERANCE`(1e-5, Float 반올림 몫) + `CONTRACT_TOLERANCE_EMU ÷ crop rect 짧은 변`(2 EMU — crop rect 를 정수 EMU 로 반올림한 차가 파생 BR 에 남는 몫. source 의 짧은 변은 crop rect 의 짧은 변보다 짧지 않으므로 이미지 크기와 무관하게 그 잡음을 덮는다). crop rect 크기가 0 이하면 고정 몫만 쓴다.

**계약 강제 정책**: `ImageCrop` 의 `init` 은 계약을 검증하지 않는다 (non-throwing) — 계약 범위 밖 malformed 값도 그대로 흡수하여, 구버전/외부 `.typen` 역직렬화 시 로드 실패 없이 forward 호환(Loose)을 보존한다. 덮임을 지키는 crop 산출과 무-crop 접기(세 꼭짓점이 항등 `(0,0)` · `(1,0)` · `(0,1)` 에서 `ImageCropGeometry.FOLD_EPSILON` 이내일 때만 `null` — 방향만 다른 전체 crop 은 접지 않는다)는 생산자(Application — `ImageCropGeometry`, §4.4) 책임이며, 로드된 값의 계약 위반 진단은 `DocumentValidator.adviseImageCrop` 이 element 의 crop rect 크기로 허용 오차를 정해 비-throw advisory 로만 보고한다(throw 없음). 계약 밖 값을 그리는 처분은 §5.2.1(넓이 0 · 비유한 → crop 없는 배치, 범위 밖 → 비트맵 범위 clamp).

**crop 이 wire·렌더링·편집에서 실제로 소비되는 경로**:

| 소비 지점 | 동작 |
|---|---|
| 렌더링 (committed) | `ImageRendererImpl.render` 가 crop rect 로 clip 하고 source 배치 행렬(`ImageCropGeometry.sourcePlacement`)로 crop rect 근처 부분 비트맵만 그린다 — 축 정렬 · 기운 crop 모두 한 경로 (렌더 계약은 §5.1, 알고리즘 상세 §5.2.1) |
| 렌더링 (crop 미리보기) | `ImageRendererImpl.renderCropPreview` 가 `ImageCropGeometry.sourcePlacement` 로 source rect 를 구해 두 단계 dim + 이미지 원본 전체 + crop rect · crop 마크 · 회전 핸들을 그린다 (§5.1) |
| 편집 | `ElementTransformController.enterCropMode` / `.crop` / `.rotate`(자르기 모드) / `.translateCrop` / `.commitCrop` / `.cancelCrop` 이 crop 세션 상태 전이와 프레임마다 `ImageCropGeometry` 산식(source 배치 → crop rect 조정 → 평행사변형)으로 `bounds`/`style.crop` 을 갱신하고 커밋한다 (§4.2·§4.4). crop rect 를 넓히는 마크는 잉크 경계가 owner 페이지 변에 닿으면 벽을 따라 미끄러지고, 줄인 crop rect 가 페이지 밖에 남으면 세션 커밋이 페이지 안으로 평행 이동한다([Editor Spec](../editor/editor-spec.md) §30.3 · §30.4) |
| 모델 builder | `ImageStyle.withCrop` |

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:ImageStyle` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:ImageCrop` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:contractTolerance` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/ImageCropGeometry.kt:ImageCropGeometry` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/SourcePlacement.kt:SourcePlacement` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/rendering/ImageRendererImpl.kt:renderCropPreview` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/validation/DocumentValidator.kt:adviseImageCrop`

### 2.5 이미지 바이트 조회 포트 (폐지) [위임]

이미지 바이트 전용 조회 포트는 폐지됐다. 원본은 문서의 본문 저장소가 원본 키로 쥐고, 저장 · 렌더는 문서와 한 쌍인 원본 조회(`BodyLookup` — [Domain Model Spec](../domain-model/domain-model-spec.md) §12.4)로 찾는다 — 원본 · LOD 와 바이트 수명은 §13 이 소유한다.

### 2.6 이미지 바이트 등록 포트 (폐지) [위임]

이미지 바이트 전용 등록 포트는 폐지됐다. 로드는 컨테이너의 media 항목 바이트를 그 읽기의 본문 저장소에 고정하고, 배치 준비는 읽은 바이트를 편집 화면의 본문 저장소에 고정한다(원본 고정 포트 `BodyPinning` — §13). 배치 취소는 대기 이미지와 고스트를 놓는다(§12.3).

### 2.7 Inbound — 제공하는 API [계약]

본 모듈이 다른 모듈에 노출하는 공개 표면입니다. §2.1 의 Domain interface 와 §13 의 원본 바이트 래퍼 외에, 다른 계층의 공개 API 는 소유 절로 링크만 흡수합니다 (규율 1 — 절 신설이 아니라 흡수).

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `ImageEngine.buildImage` | 원본 키 · LOD/MIME/삽입 사각형 → immutable `ImageElement` builder, `zOrder` 는 도형·이미지 겹침 층 값(0) 고정 — 호출자 지정 인자 없음 (§2.1) | `app/src/main/java/com/starpiece/typen/domain/image/ImageEngine.kt:buildImage` |
| `ImagePlacement.naturalSize` · `NATURAL_SIZE_DPI` | 픽셀 크기 → 원본 크기 원점 사각형 — 기기와 무관한 고정 96 dpi(`NATURAL_SIZE_DPI`)로 `CoordinateSystem.pixelToEMU`(Float 곱 뒤 버림) 환산, 픽셀 1 이상이면 축마다 9,525 EMU 이상 (§12.2, [ADR-0269](../../Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md)) | `app/src/main/java/com/starpiece/typen/domain/image/ImagePlacement.kt:naturalSize` · `app/src/main/java/com/starpiece/typen/domain/image/ImagePlacement.kt:NATURAL_SIZE_DPI` |
| `ImageIntake.accept` → `AcceptedImage`(원본 바이트 · `MediaFormat` · 픽셀 크기) | 고른 이미지 바이트를 `.typen` 이 담는 원본으로 받아들이는 포트 — 형식은 바이트로 판별(문서 선택기 MIME 미사용), `MediaFormat` 셋이면 그대로 · 그 밖에 디코드되는 형식은 다시 부호화, 받아들일 수 없으면 null. 예외를 던지지 않는다. IO 에서 부른다 (§3.2, [ADR-0270](../../Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md)) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageIntake.kt:ImageIntake` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageIntake.kt:AcceptedImage` |
| `ImageDownscale.targetSize` | 원본 픽셀 크기 → 긴 변 상한(기본 `MAX_DIMENSION`) 안의 목표 픽셀 크기. 상한 이하면 원본 그대로, 넘으면 비율을 지킨 축척(Float 곱 뒤 버림, 최소 1) — 긴 변은 상한 이하이고 단정도 곱 때문에 상한보다 1 작을 수 있다. 삽입 배치 크기 · 비트맵 디코드의 단일 권위 (§6.2) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt:targetSize` |
| `ImageDownscale.sampleSize` | 원본 · 목표 픽셀 크기 → 디코드 표본 배율(두 변이 목표 이상으로 남는 가장 큰 2 의 거듭제곱) (§6.2) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt:sampleSize` |
| `PixelSize` | 두 변 1 이상의 픽셀 크기 값 (§6.2) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt:PixelSize` |
| `ImagePlacement.place` | 원본 크기 · 중심점 · 페이지 사각형 · 본문 영역 → 삽입 사각형. 맞춤 기준 = 본문 영역 중 페이지 안 부분(페이지와 겹치지 않으면 페이지 전체 — 음수 여백으로 본문이 페이지 밖에 나간 입력도 받는다), 확대 없음, 중심점은 페이지 밖(음수 포함)도 받는다, 결과는 페이지 안 (§12.2) | `app/src/main/java/com/starpiece/typen/domain/image/ImagePlacement.kt:place` |
| `MediaBytes` | 읽기 전용 원본 바이트(`size` · `openStream` · `writeTo` · `contentEquals`), 정체성 동등 (§13) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/MediaBytes.kt:MediaBytes` |
| `ImageBitmapCache.get(key, body)` · `getLod(key, lod)` | 원본 · LOD → 그 자리에서 디코딩한 비트맵(원본은 긴 변 `ImageDownscale.MAX_DIMENSION`, LOD 는 `ImageLod.MAX_DIMENSION` 안). hit = 캐시 키(종류 + `raw`) 일치 + 원본 키 인스턴스 정체성, 디코드 · 축소 실패면 null, 메모리 부족이면 `ImageDecodeOutOfMemoryException`(원인은 메모리 부족 오류) — 실패는 캐시에 남지 않는다 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` |
| `ImageBitmapCache.begin(session)` · `release(session)` (`session: BodyLookup` — 편집 ViewModel 의 원본 조회) | 편집 세션의 시작 · 해제 — 호출자는 편집 ViewModel 정의(DI) 하나다. `begin` 은 지금 세션을 바꾸고 아무것도 비우지 않는다. `release` 는 해제한 세션이 지금 세션이면(또는 지금 세션이 없으면) 비트맵 · 실패 기억 · 보존 범위 · 진행 중 요청을 모두 놓고 그 전에 낸 화면 디코드 요청의 결과를 넣지 않는다. 다음 세션이 이미 시작했으면 해제한 세션이 낸 요청만 버리고(결과도 넣지 않는다) LRU 를 비우며, 지금 세션의 보존 범위 · 보존 비트맵 · 진행 중 요청 · 실패 기억은 둔다(§5.3, [ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md)) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:begin` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:release` |
| `ImageBitmapCache.screenOriginal(key, body, session)` → `ScreenOriginal` (`Ready(bitmap)` · `Pending` · `Undecodable`) | 화면의 원본 비트맵 — 기다리지 않는다. 캐시에 있으면 `Ready`, 같은 원본 키 인스턴스가 손상으로 확정됐으면 `Undecodable`, 그 밖은 디코드 작업자에 요청하고 `Pending`(§5.3 화면 원본 디코드). `session` 은 요청을 낸 화면의 세션 표지(화면 매체 문맥의 `bodies`) — 그 세션의 해제가 요청을 버린다 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:screenOriginal` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ScreenOriginal.kt:ScreenOriginal` |
| `ScreenOriginalBitmaps` — `readyEpoch: StateFlow<Long>` · `retain(keys)` · `suspend awaitDecoded(bodies, session)` (구현 `ImageBitmapCache`) | 편집 화면이 쓰는 면 — 원본 비트맵이 준비되거나 손상으로 확정될 때마다 오르는 준비 신호(작업자 스레드에서 오른다), 보존 범위 지정(같은 집합이면 무동작), 요청한 원본 비트맵의 모든 결말(준비 · 손상 · 메모리 부족 · 버림 · 해제)까지 대기([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §22) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ScreenOriginalBitmaps.kt:ScreenOriginalBitmaps` |
| `BitmapImageLodEncoder` (`ImageLodEncoder` 구현) | 원본 → 이미지 LOD — 긴 변 `ImageLod.MAX_DIMENSION` 이하로 디코드 · 축소(비트맵 캐시와 같은 산식) 뒤 WebP lossy(고정 품질 `WEBP_QUALITY`). 디코드 실패 · 인코딩 실패 · 메모리 부족이면 `Undecodable`, 예외를 던지지 않는다. 기기 코덱에 따라 바이트가 다를 수 있다 (§13.1) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/lod/BitmapImageLodEncoder.kt:BitmapImageLodEncoder` |
| `BitmapImageIntake` (`ImageIntake` 구현) | bounds 디코드의 디코더 판별 MIME 으로 형식을 정한다 — PNG · JPEG · WebP 면 바이트 그대로(해상도 상한 없음), 그 밖은 긴 변 `ImageDownscale.MAX_DIMENSION` 이하로 디코드(비트맵 캐시와 같은 산식)해 알파가 있거나 무손실 원천(GIF · BMP · ICO · WBMP)이면 PNG, 아니면 JPEG(고정 품질 `JPEG_QUALITY`)로 다시 부호화. 판별 · 디코드 · 부호화 실패 · 메모리 부족이면 null. 다시 부호화한 바이트는 기기 코덱에 따라 다를 수 있다 (§3.2) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/intake/BitmapImageIntake.kt:BitmapImageIntake` |
| `ImageRenderer` (render/renderHandles/renderCropPreview) | Page-local 좌표계 이미지 렌더링 — §5.1 이 계약 표 소유. 편집 chrome (핸들 · crop 마커) 의 크기 규격은 호출자가 표시 시점 배율로 역보정해 인자로 넘긴다 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ImageRenderer.kt:ImageRenderer` |
| `ImageViewModel` 공개 API | 배치 모드(준비·고스트·확정·취소)/선택/crop/스타일 편집/순서 조정 — 공개 메서드 목록은 §4.4 | `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageViewModel` |
| `ImageViewModel.transformController` | 입력 레이어의 drag-loop 직접 구동 + `ElementControllerSet` 조립용 controller 노출 (§4.1) | `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:transformController` |
| `ImageCrop.contractTolerance(cropRectWidthEmu, cropRectHeightEmu)` | crop 평행사변형 덮임 계약의 꼭짓점 허용 오차 — `1e-5 + 2 EMU ÷ crop rect 짧은 변`(짧은 변 ≤ 0 이면 1e-5). 문서 검증 advisory 가 element 의 crop rect 크기로 부른다 (§2.4) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:contractTolerance` |
| `ImageCrop?.isAlignedToImageAxes()` | crop rect 가 이미지 축에 나란한가 — crop 없음(`null`) 또는 crop 평행사변형의 두 변이 각각 source 축 하나의 방향(0 · 180° 는 두 오프셋 0, 90 · 270° 는 `left == right` · `top == bottom`, 정확 비교). 거짓이면 자르기 모드 밖 크기 조절 핸들에서 변 중점 4 개를 뺀다 — 핸들 판정과 그림이 이 술어 하나를 쓴다 (§4.4 크기 조절 핸들 집합) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:isAlignedToImageAxes` |
| `ImageCropGeometry` — `sourcePlacement` · `cropFor` · `cropForImageAxis` · `adjustCropRect` · `translateCropRect` · `sourceForCropRectRotation` · `fitCropRect` · `fitScale` · `sourceScreenAngleDegrees` | crop 산식 SSoT — crop rect + crop 평행사변형 ↔ source 배치(`SourcePlacement`) 왕복, crop 마크 · crop rect 이동의 source 안 · 추가 영역(페이지) 안 가장 가까운 자리, crop rect 회전에서 이미지를 화면에 고정하는 로컬 source 배치(선형부 `S⁻¹ · R(−δ) · S`), 회전 뒤 grab 크기 상한 맞춤(중심 기준 · 안쪽 반올림), 덮는 배율, 이미지 위 변의 화면 각도(스냅 이미지 축), 이미지 축에 붙인 결과의 잡음 접기(`cropForImageAxis`). 무-crop 접기는 꼭짓점 항등일 때만 (§2.4 · §4.4) | `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/ImageCropGeometry.kt:ImageCropGeometry` |

### 2.8 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 | 코드 대응 |
|---|---|---|
| `CoordinateSystem.pixelToEMU` / `.emuToPixel` / `.pointToPixel` | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:CoordinateSystem` |
| `RectEMU` / `ElementTransform` / `HandlePosition` | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) · 핸들 hit 반경 · 회전 오프셋 · 겹침 판정 계약은 [Editor Spec](../editor/editor-spec.md) §27 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/RectEMU.kt:RectEMU` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/model/HandlePosition.kt:HandlePosition` |
| `PageElement` / `ImageElement` / `ElementId` / `DomainInvariantViolation` | [Domain Model Spec](../domain-model/domain-model-spec.md) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageElement.kt:PageElement` |
| `MediaBodyKey` · `BodyKeys.newMedia` · `MediaBody` · `ImageLod` · `ImageLodEncoder` · `BodyLookup` / `BodyPinning` (원본 키 · 원본 · LOD · 조회 / 고정 포트) | [Domain Model Spec](../domain-model/domain-model-spec.md) §12 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/BodyKey.kt:BodyKeys` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/ImageLod.kt:ImageLod` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/ImageLodEncoder.kt:ImageLodEncoder` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/BodyLookup.kt:BodyLookup` |
| `MediaFormat` · `TypenMedia` (`.typen` 이미지 형식 집합 · media 항목 이름 규칙 — `BodyKeys.newMedia(format)` 가 쓴다) | [.typen 형식 Spec](../file-format/file-format-spec.md) §7 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/MediaFormat.kt:MediaFormat` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/TypenMedia.kt:TypenMedia` |
| `StackingTier` (이미지가 배정받는 겹침 층 값의 단일 권위) · `OverlayReorder` (순서 연산 종류) | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/StackingTier.kt:StackingTier` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/OverlayReorder.kt:OverlayReorder` |
| `LineStyle` / `LineDash` (`ImageStyle.border` 재사용) | [Shape Spec](../shape/shape-spec.md) | `core/document/src/main/kotlin/com/starpiece/typen/core/document/shape/ShapeStyle.kt:LineStyle` |
| `EditorCommand.AddOverlay` / `.RemoveOverlay` / `.ReplaceOverlay` / `.ReorderOverlay`, dispatch 계약 | [Overview](../../Overview.md) §5.4 · [Editor Spec](../editor/editor-spec.md) §11 · §28 | `app/src/main/java/com/starpiece/typen/domain/editor/EditorCommand.kt:EditorCommand` |
| `LayoutEngine.computeContentArea` (배치 고스트 · 확정의 맞춤 기준 본문 영역 — 호출 인자로 받은 현 편집 세대 엔진을 역할 타입 `PageTextLayout` 으로 받는다) | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/LayoutEngine.kt:computeContentArea` |
| `ElementPagePlacement.translationInto` (삽입 사각형을 페이지 안으로 넣는 최소 평행 이동 — 새 이미지는 테두리·회전·crop 이 없어 bounds 가 곧 잉크 경계) | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §19.1 | `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/ElementPagePlacement.kt:translationInto` |
| `LayoutEngine.hitTestOverlay(document, pageId, pointPageLocal, isCandidate)` (첫 선택 hit — 합성 순서의 역순에서 후보 술어를 만족하는 첫 element. 후보 술어는 기본값 없는 필수 인자, §4.4 hit test) | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §11.2 | `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/LayoutEngine.kt:hitTestOverlay` |
| `ElementTransformController` / `ElementControllerSet` (공통 조작 SSoT — Shape 와 공유) | [Overview](../../Overview.md) §5.4 (문서 없음, 코드가 정본) | `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:ElementTransformController` |
| 로깅 — 이미지 ViewModel 은 로깅 포트 `Logger` 를 생성자로 받고(기본값 무동작 구현, DI 결선이 실 구현을 넘긴다), 이미지 비트맵 캐시 · 다운스케일 디코더 · 이미지 수용 · LOD 부호화기는 Android 구현 객체 `AndroidLogger` 를 직접 부른다 | [Foundation Spec](../foundation/foundation-spec.md) §5.3 · §3 FND-INV7 | `platform/logging/api/src/main/kotlin/com/starpiece/typen/platform/logging/api/Logger.kt:Logger` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageViewModel` · `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:AndroidLogger` |

---

## 3. Data Layer [목표 설계]

### 3.1 앱 수명 바이트 저장소 (폐지) [위임]

앱 수명 단일 미디어 바이트 저장소는 폐지됐다 — 앱 수명 동안 이미지 바이트를 붙드는 저장소는 없다. 원본은 문서의 본문 저장소가 원본 키로 쥐며, 그 수명은 원본 키의 도달성이다(§13). 폐지의 근거는 [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) 이다.

### 3.2 .typen media/ 디렉토리 통합 [목표 설계]

`.typen` ZIP 컨테이너 안 `media/` 디렉토리에 이미지 바이너리가 저장된다.

**referenceKey 명명 규칙**: `media/img-{uuid}.{ext}` ([.typen 형식 Spec](../file-format/file-format-spec.md) §7.1 — 규칙의 정의는 `TypenMedia`) — 새 이미지의 원본 키는 `BodyKeys.newMedia(format)` 가 받아들인 형식(`MediaFormat`)으로 발급한다.

**담는 형식**: 새로 넣는 이미지는 `MediaFormat` 셋(PNG · JPEG · WebP — 형식 · `mimeType` · 확장자 표는 [.typen 형식 Spec](../file-format/file-format-spec.md) §7.2) 중 하나다 — 고른 바이트의 형식을 디코더가 판별해 셋 중 하나면 그대로, 그 밖에 디코드되는 형식(GIF · BMP · HEIF · AVIF 등)은 삽입 때 셋 중 하나로 다시 부호화해 받는다(`ImageIntake` — §2.7, [ADR-0270](../../Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md)). 문서 선택기가 알려 준 MIME 은 쓰지 않는다. 이미 저장된 문서가 표 밖 MIME · 확장자를 담고 있으면 그대로 읽고 쓴다(writer · reader 는 MIME 을 검사하지 않는다 — [.typen 형식 Spec](../file-format/file-format-spec.md) §7.2).

**Serialize 흐름** (`TypenDocumentSerializer.serialize` — wire 4.1, 3.0 컨테이너):

1. Document의 모든 `Page.overlays`에서 `ImageElement`를 traversal
2. 참조 키(`body.raw`)마다 처음 만난 element 하나로 원본 출처를 얻는다 — 메모리 원본이면 그 바이트를, 메모리에 없는 컨테이너 원본이면 옛 media 항목 바이트를 그대로 옮겨 참조 키 이름의 `media/` entry 로 쓴다. 원본을 얻을 수 없으면 `BodyUnavailableException`, 같은 참조 키의 다른 원본 키 인스턴스는 두 원본이 메모리에 있고 내용이 같을 때만 허용한다([Storage Spec](../storage/storage-spec.md) §8.2)
3. 부호화된 LOD 는 `lod/{media 파일 이름}.webp` 항목으로 쓰고, `document.json` 의 이미지 객체에 LOD 크기(또는 디코드 불가 표시)를 싣는다([.typen 형식 Spec](../file-format/file-format-spec.md) §6.6.4 · §16)

**열기 흐름** (`TypenDocumentSerializer.open`):

- **3.0** — `document.json` 해석이 참조 키를 원본 키로 바꾸고(같은 참조 키는 원본 키 하나), media 항목이 있는지 확인하고, LOD 를 이미지 LOD 항목(키당 한 번)이나 디코드 불가 표시에서 읽는다 — 원본 바이트는 읽지 않는다. 원본은 본문 저장소(열린 컨테이너의 세션)가 처음 찾을 때 media 항목에서 읽고 SHA-256 을 대조한다
- **2.x** — 참조 키를 처음 만날 때 media entry 바이트를 그 읽기의 본문 저장소에 원본으로 고정하고 이미지 LOD 를 만든다
- 어느 판이든 media entry 가 없으면 컨테이너 손상으로 거부한다(§13)

정본은 [Storage Spec](../storage/storage-spec.md) §8 이다.

---

## 4. Application Layer [목표 설계]

### 4.1 ImageViewModel [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/typen/application/viewmodel/`

**책임 분리**: 공통 조작(선택/이동/크기 조절/회전/crop/삭제/순서 조정 + dispatch 환류 + 선택 상태)은 `ElementTransformController<ImageElement>` 가 단일 소유(SSoT)하며, `ImageViewModel` 은 controller 를 멤버로 보유하고 선택 · 삭제 · crop · 순서 조정 표면을 forwarding 한다(이동 · 크기 조절 · 회전은 ViewModel 을 거치지 않고 입력 레이어가 controller 를 직접 구동한다 — §4.4). ViewModel 잔존 책임은 이미지 *고유* 영역이다 — 이미지 삽입(생성)과 선택 이미지 스타일 변경.

```kotlin
class ImageViewModel(
    private val imageEngine: ImageEngine,
    private val editorViewModel: EditorViewModel,
    private val contentResolver: ContentResolver,
    private val imageIntake: ImageIntake,
    private val imageLodEncoder: ImageLodEncoder
) : ViewModel()
```

**의존성**:

| 의존 | 타입 | 역할 |
|------|------|------|
| `imageEngine` | `ImageEngine` (interface) | ImageElement 빌드 (DIP) — 배치 고스트 · 확정 |
| `editorViewModel` | `EditorViewModel` | EditorCommand dispatch + Document SSoT (controller 생성자로도 전달) |
| `contentResolver` | `ContentResolver` | SAF Content URI 의 바이트 읽기 |
| `imageIntake` | `ImageIntake` (interface) | 고른 바이트의 형식 판별 · 다시 부호화 (§2.7) |
| `imageLodEncoder` | `ImageLodEncoder` (interface) | 고른 순간 이미지 LOD 생성 (§13.1) |

**화면 DPI 를 받지 않는다**: 원본 크기는 고정 96 dpi 로 환산하므로(§12.2) 생성자 · 호출 어디에도 화면 dpi 가 없다 — 재생성을 넘어 사는 ViewModel 이 화면 밀도를 붙들지 않는다([ADR-0269](../../Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md)).

**`LayoutEngine` 은 생성자로 받지 않는다**: 배치 고스트 · 확정이 본문 영역을 구할 `LayoutEngine` 은 호출 인자로 받고 보관하지 않는다 — 편집 스코프의 엔진은 편집 세대마다 새로 만들어지므로(재생성을 넘어 사는 ViewModel 이 붙들면 구세대 엔진이 남는다) 화면이 현 세대 엔진을 호출마다 넘긴다.

**controller 멤버**: 생성자 스코프 안에서 `ElementTransformController(editorViewModel, ImageElementRebuilder(), ImageElement::class, viewModelScope)` 를 VM-local 로 생성해 보유한다 (Koin 배선 무변경).

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageViewModel`

### 4.2 상태 머신 [계약]

이미지의 상태는 **두 독립 축**으로 구성된다 — 삽입(생성) 상태와 조작(선택 이후) 상태는 서로 다른 라이프사이클이라 단일 enum 으로 묶지 않는다.

**`ImageInsertMode` — 삽입 라이프사이클**:

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> INSERTING: prepareImagePlacement()
    INSERTING --> PLACING: 읽기 성공 · 다시 고른 이미지 읽기 실패(이전 대기 이미지 유지)
    INSERTING --> IDLE: 읽기 실패(대기 이미지 없음) · cancelPlacement()
    PLACING --> INSERTING: 다른 이미지 다시 고름
    PLACING --> IDLE: commitPlacement() · cancelPlacement()
```

| 상태 | 설명 |
|------|------|
| `IDLE` | 삽입 없음 |
| `INSERTING` | 고른 이미지를 읽는 중 (URI 로딩 → 원본 크기 환산 → LOD 인코딩 → 원본 고정). 고스트 갱신 · 확정은 무시된다 |
| `PLACING` | 배치 모드 — 대기 이미지가 있고 사용자가 놓을 위치를 누르기를 기다린다 (§12) |

`ImageViewModel` 이 VM-local `MutableStateFlow(ImageInsertMode.IDLE)` 로 소유한다. 배치 모드의 **권위**는 이 enum 이 아니라 대기 이미지(`pendingPlacement` non-null — §4.3)다(다른 이미지를 다시 읽는 동안 `INSERTING` 이어도 배치 모드는 이어진다).

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageInsertMode`

**`ElementTransformMode` — 조작(선택 이후) 라이프사이클**:

Image/Shape 공통 조작 상태 머신 — `application/viewmodel/element` 소속 단일 enum ([Shape Spec](../shape/shape-spec.md) 과 공유). Image 는 `CROPPING` 상태를 실사용하는 유일한 소비자다 (Shape 는 이 variant 로 전이하지 않는다).

```mermaid
stateDiagram-v2
    [*] --> IDLE
    IDLE --> SELECTED: select()
    SELECTED --> IDLE: deselect() / delete()
    SELECTED --> MOVING: move() 진행
    SELECTED --> RESIZING: resize() 진행
    SELECTED --> ROTATING: rotate() 진행
    SELECTED --> CROPPING: enterCropMode()
    MOVING --> SELECTED: finishTransform() / cancelTransform()
    RESIZING --> SELECTED: finishTransform() / cancelTransform()
    ROTATING --> SELECTED: finishTransform() / cancelTransform()
    CROPPING --> CROPPING: crop() · rotate() · translateCrop() 진행
    CROPPING --> SELECTED: commitCrop() / cancelCrop()
```

| 상태 | 설명 |
|------|------|
| `IDLE` | 초기 상태, element 조작 없음 |
| `SELECTED` | element 선택됨 (핸들 표시) |
| `MOVING` | 선택된 element 이동 중 (drag) |
| `RESIZING` | 선택된 element 크기 조절 중 (handle drag) |
| `ROTATING` | 선택된 element 회전 중 (rotation handle drag) |
| `CROPPING` | 선택된 Image 를 crop 편집 중 (crop 마크 drag · crop rect 회전 · crop rect 이동 + crop 미리보기) — Image 전용. 세 조작은 mode 를 바꾸지 않는다(CROPPING → CROPPING) |

`isTransforming` — MOVING/RESIZING/ROTATING/CROPPING 이면 true 인 미커밋 ephemeral 판정 단일 술어. `ElementTransformController` 가 `mode: StateFlow<ElementTransformMode>` 로 소유한다.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformMode.kt:ElementTransformMode`

### 4.3 StateFlow 노출 [계약]

| StateFlow | 타입 | 소유 | 설명 |
|-----------|------|------|------|
| `insertMode` | `StateFlow<ImageInsertMode>` | ImageViewModel (VM-local) | 삽입 상태 (§4.2) |
| `pendingPlacement` | `StateFlow<PendingImagePlacement?>` | ImageViewModel (VM-local) | 배치 모드의 유일 권위 — 대기 이미지(원본 키 `body` · LOD `lod` · `mimeType` · 원본 크기 `natural`). non-null = 배치 모드. ViewModel 상태라 구성 변경에는 이어지고, 프로세스 종료 뒤에는 새 ViewModel 이 null 로 시작해 저절로 끝난다 (§12) |
| `placementGhost` | `StateFlow<PlacementGhost?>` | ImageViewModel (VM-local) | 배치 고스트 — (고스트 페이지, 지금 놓으면 들어갈 문서 밖 임시 `ImageElement`). 페이지를 누르고 있는 동안만 non-null (§12) |
| `imageMode` | `StateFlow<ElementTransformMode>` | ElementTransformController (forward) | 조작 상태 (§4.2) |
| `selectedImageId` | `StateFlow<ElementId?>` | ElementTransformController (forward) | 선택된 이미지 ID |
| `selectedImageElement` | `StateFlow<ImageElement?>` | ElementTransformController (forward) | 선택된 이미지 element (핸들 SSoT) |
| `imageEnabledReorders` | `StateFlow<Set<OverlayReorder>?>` | ElementTransformController (`enabledReorders` forward) | 선택 이미지가 겹침 층 안에서 지금 받을 수 있는 순서 연산 집합 — 선택 없음 `null`, 조작 중(이동 · 크기 조절 · 회전 · crop 세션 전체) 빈 집합, 그 밖은 `Document.enabledReorders` 결과. 순서 조정 진입점의 표시 · 활성 판정 source (§4.4 `reorderSelectedImage`) |
| `imageEphemeralOwnerPageId` | `StateFlow<PageId?>` | ElementTransformController (forward) | 선택 이미지의 ephemeral owner PageId — cross-page 재귀속 override 채널. 이동 중 **포인터**가 놓인 주축 band(페이지가 이어지는 축의 위치로 고른 page — 이웃 페이지 사이 간격이면 간격 중간점 기준 가까운 page)가 바뀌는 순간 이 값이 그 page 로 바뀐다. 두 page 원점의 차(가로 · 세로 — `InputCoordinateResolver.pageOriginDeltaEmu`)를 변형 오프셋에 누적해 좌표계를 옮긴 뒤 이미지를 새 page 사각형 안으로 들인다(전환 순간 한 번 움직인다 — [Editor Spec](../editor/editor-spec.md) §30.2). 놓은 뒤에는 튀지 않는다 |
| `imageBoundaryBlock` | `StateFlow<BoundaryBlock?>` | ElementTransformController (`boundaryBlock` forward) | 선택 이미지 조작(이동 · 리사이즈 · crop 마크 · crop rect 이동)이 owner 페이지 벽에 막힌 동안의 막힘 상태 — 막은 페이지 · 막힌 변 · 접촉 경계. crop rect 이동은 페이지가 결과를 바꿨을 때만 막힘이다. 막히지 않으면 null([Editor Spec](../editor/editor-spec.md) §39) |
| `cropRotationDrag` | `StateFlow<CropRotationDrag?>` | ElementTransformController (forward) | 자르기 모드에서 회전 핸들을 끄는 동안의 표시 입력 — grab 시점 crop rect 반높이(EMU) 하나(각도는 element 회전이 담는다). 끄지 않으면 null. crop 미리보기가 그리기 단계에서 읽어 회전 핸들을 그린다(§5.4) |
| `contextMenuRequest` | `StateFlow<ContextMenuRequest?>` | ElementTransformController (forward) | longpress context menu 요청 신호 |

`imageEnabledReorders` 는 controller 가 `editorViewModel.document` · 선택 id · 조작 mode 세 흐름을 결합해 파생하며(`SharingStarted.Eagerly` + `stateIn`), 활성 판정 자체는 순서 명령의 무동작 조건과 같은 domain 술어(`Document.enabledReorders` — [Domain Model Spec](../domain-model/domain-model-spec.md) §3.9)에 위임한다. ViewModel 은 자체 선택/조작 MutableStateFlow 를 보유하지 않는다 (이중 소유 차단) — 삽입 쪽 `insertMode` · `pendingPlacement` · `placementGhost` 만 VM-local 이다.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageViewModel` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:ElementTransformController` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:enabledReorders`

### 4.4 공개 API [계약]

**변형 dispatch 규범**: 이동/크기 조절/회전/crop/스타일 편집 등 모든 element 변형은 `ElementTransformController` 를 거쳐 커밋 한 번에 단일 dispatch(`EditorCommand.ReplaceOverlay` — 조작 중 owner 페이지가 바뀐 이동만 `EditorCommand.RelocateOverlay`)로 정합된다. 경로는 아래 `이동 / 크기 조절 / 회전` · `beginImageCrop / commitImageCrop / cancelImageCrop` · `updateSelectedImageStyle` 소절이 적는다. dispatch 자체의 규범(4-step atomic transaction, Undo/Redo/autoSave/version 통합)은 [Overview](../../Overview.md) §5.4 · [Editor Spec](../editor/editor-spec.md) §11 이 소유하며, 본 절은 재선언하지 않는다.

코드 대응(대표 앵커 — 하위 절 공개 API 의 소유 ViewModel): `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageViewModel`.

#### prepareImagePlacement [계약]

```kotlin
fun prepareImagePlacement(contentUri: Uri, onComplete: (PlacementPrepareResult) -> Unit = {})

enum class PlacementPrepareResult { PREPARED, UNREADABLE, CANCELLED }
```

피커가 돌려준 이미지로 배치 모드에 들어간다 — 문서는 바꾸지 않는다. `insertMode` 가 `INSERTING` 이면(이미 읽는 중) 무시한다(`onComplete` 도 부르지 않는다).

**비동기 처리 흐름** (viewModelScope.launch):

1. `insertMode = INSERTING`, 고스트 해제
2. Content URI -> `readBytes(uri)` -> `imageIntake.accept(MediaBytes(bytes))` [Dispatchers.IO]
   - `contentResolver.openInputStream(uri)` -> `readBytes()` (single-pass) — 열지 못하거나 비면 받아들이지 못함
   - 형식 판별 · (`MediaFormat` 밖이면) 다시 부호화는 수용 포트(§2.7). null 이면 받아들이지 못함 — 문서 선택기 MIME(`ContentResolver.getType`)은 쓰지 않는다
3. 목표 픽셀 크기 `ImageDownscale.targetSize(accepted.pixelSize)`(§6.2 — 비트맵 디코드도 같은 크기를 만든다) → 원본 크기 `ImagePlacement.naturalSize(width, height)`(고정 96 dpi — §12.2) → 원본 `MediaBody(accepted.bytes)` → LOD `ImageLodEncoder.encode(원본)` [Dispatchers.IO] — **`Undecodable` 이면 받아들이지 못함**(크기는 읽혀도 전체 디코드가 실패 — 방금 고른 이미지를 대체 표시로 넣지 않는다, 키 발급 · 고정 전이라 원본이 남지 않는다) → 원본 키 `BodyKeys.newMedia(accepted.format)` → 편집 화면 본문 저장소에 고정(`editorViewModel.bodyPinning.pin`). LOD 인코딩 중 취소되면 키 발급 · 고정 전이라 아무것도 남지 않는다
4. `pendingPlacement` 교체 — 이미 대기 이미지가 있었으면 **새 이미지를 읽는 데 성공한 뒤** 교체한다(이전 대기 이미지는 놓인다). 새 이미지를 읽지 못하면 이전 대기 이미지를 그대로 둔다
5. 마무리 — 자기 읽기 세대가 현재일 때만 `insertMode = PLACING`(대기 이미지가 있으면) 또는 `IDLE`. `onComplete(result)` 는 항상 부른다 — 4 단계에 닿으면 `PREPARED`, 받아들이지 못함 · 예외면 `UNREADABLE`, 취소면 `CANCELLED`. 편집 화면은 `UNREADABLE` 일 때만 Snackbar 로 알린다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §18.3). 읽기를 시작하거나 취소할 때마다 세대를 올려, 취소된 읽기의 늦은 마무리가 그 뒤 시작한 읽기의 상태를 덮지 않게 한다

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:prepareImagePlacement`

#### updatePlacementGhost / clearPlacementGhost [계약]

```kotlin
fun updatePlacementGhost(pageId: PageId, center: PointEMU, layoutEngine: LayoutEngine)
fun clearPlacementGhost()
```

- `updatePlacementGhost` — `PLACING` 이 아니면 무시. 현재 문서에서 `pageId` 페이지를 찾아 삽입 사각형(§12.2)을 구하고 `buildImage(pending.body, pending.lod, …)` 임시 인스턴스를 고스트로 둔다(갱신마다 새 id — 원본 키는 대기 이미지와 같은 인스턴스). 페이지가 없으면 고스트를 거둔다. `center` 는 그 페이지 기준 page-local 점이며 페이지 밖(음수 포함)이어도 된다
- `clearPlacementGhost` — 고스트만 거둔다(배치 모드 유지 — 두 번째 손가락 · 입력 코루틴 취소)

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:updatePlacementGhost` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:clearPlacementGhost`

#### commitPlacement [계약]

```kotlin
fun commitPlacement(pageId: PageId, center: PointEMU, layoutEngine: LayoutEngine)
```

`PLACING` 이 아니면 무시. **떼는 순간의 현재 문서로** 대상 페이지와 사각형을 다시 구해(끄는 도중 Undo 등으로 문서가 바뀌어도 고스트와 결과가 어긋나지 않는다) `buildImage` → `editorViewModel.dispatch(EditorCommand.AddOverlay(EditorCommand.AddOverlay.Target.Page(pageId), element))`(Undo 1 단위) → `pendingPlacement` · 고스트 해제, `IDLE` → `controller.select(element.id)`(삽입 직후 선택). 입력 콜백(main)에서 불리고 dispatch 는 반환 전에 결과를 반영하므로([Editor Spec](../editor/editor-spec.md) §11.6 `I-EE9`) 선택이 새 이미지를 찾는다. `pageId` 페이지가 현재 문서에 없으면 확정하지 않고 고스트만 거둔다(배치 모드 유지). 삽입 대상 페이지는 호출자가 공급한다 — ViewModel 은 커서에서 대상을 해상하지 않는다([ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:commitPlacement`

#### cancelPlacement / onCleared [계약]

```kotlin
fun cancelPlacement()
override fun onCleared()
```

- `cancelPlacement` — 읽기 세대를 올리고 진행 중 읽기를 취소, `pendingPlacement` · 고스트 해제(대기 이미지의 원본 키를 쥔 마지막 두 참조 — 놓는 즉시 키가 도달 불가, 저장소가 다음 접근에서 그 원본을 정리), `IDLE`. 문서는 바뀌지 않는다. 대기 이미지도 읽기도 없으면 상태는 그대로다(멱등). 배치 취소 입력의 단일 진입점이다(§12.3)
- `onCleared` — ViewModel 이 버려질 때(AppBar 뒤로가기 등 배치 취소 입력을 거치지 않는 편집 화면 이탈) `cancelPlacement` 를 부른다

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:cancelPlacement` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:onCleared`

#### selectImage / deselectImage [계약]

```kotlin
fun selectImage(imageId: ElementId)
fun deselectImage()
```

`ElementTransformController.select` / `.deselect` 의 thin forward. crop 편집 중(CROPPING) 이 시점에 진입하면 `ElementTransformController.commitCrop` 을 선행 호출해 진행 중 crop 세션을 단일 ReplaceOverlay 로 커밋한 뒤 선택을 전환/해제한다 (crop 종료 트리거 — '타 element select'·'deselect'). CROPPING 이 아니면 `commitCrop` 은 no-op.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:selectImage` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:deselectImage`

#### deleteSelectedImage [계약]

```kotlin
fun deleteSelectedImage()
```

`ElementTransformController.delete` 위임 — 단일 `EditorCommand.RemoveOverlay` dispatch + deselect.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:deleteSelectedImage`

#### reorderSelectedImage [계약]

```kotlin
fun reorderSelectedImage(reorder: OverlayReorder)
```

`ElementTransformController.reorder` 위임 — 선택이 없거나 조작 중(crop 세션 포함)이면 no-op, 그 밖에는 선택 이미지의 owner page 를 해상해 단일 `EditorCommand.ReorderOverlay` 를 dispatch 한다. 이미지는 도형·이미지 겹침 층 안에서만 움직이며(손글씨 위로 올라가지 않는다), 선택은 id 로 유지된다. 활성 여부는 `imageEnabledReorders`(§4.3)가 알린다. 명령의 연산 정의 · 무동작 조건 · Undo 입도와 진입 표면(INSERT 탭 순서 섹션 · 컨텍스트 메뉴)의 계약은 [Editor Spec](../editor/editor-spec.md) §28 이 소유한다.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:reorderSelectedImage`

#### dismissContextMenu [계약]

```kotlin
fun dismissContextMenu()
```

`ElementTransformController.dismissContextMenu` 위임 (`contextMenuRequest` 를 null 로 set).

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:dismissContextMenu`

#### 이동 / 크기 조절 / 회전 [계약]

이미지의 이동 · 크기 조절 · 회전은 `ImageViewModel` 공개 API 가 아니다 — 입력 레이어가 `transformController`(§2.7)를 grab 에서 `beginTransform`, 프레임마다 `move` · `resize` · `rotate`(ephemeral 갱신, dispatch 0), release 에서 `finishTransform` 으로 구동한다. 변환이 있었으면 `finishTransform` 이 단일 `EditorCommand.ReplaceOverlay`(조작 중 owner 페이지가 바뀐 이동은 `EditorCommand.RelocateOverlay`)로 커밋하고, 변환이 없었으면 dispatch 하지 않는다 — 회전이 grab 시점과 같은 각도로 돌아와 놓인 경우도 커밋하지 않는다. geometry 산술은 `ImageElementRebuilder` 가 전담한다 — resize 는 grab 스냅샷 기반 반대편 정점 고정 + 회전 이미지 로컬 역회전 + 회전보정으로 bounds 를 재산출하고(scale identity 유지), move 의 산술은 domain `ImageElement.translated`(§2.3)에 위임하며, rotate 는 controller 가 grab 시점 element 에서 다시 계산해 넘긴 회전을 그 값으로 둔다(이미지의 고유 축은 0 — 회전이 곧 화면상 기울기다). 회전 스냅(0 · 90 · 180 · 270° 근처에서 붙음 · Shift 와 설정으로 끔)의 규칙은 [Editor Spec](../editor/editor-spec.md) §34 가 소유한다.

**크기 조절 핸들 집합** ([ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) 결정 2): crop rect 가 이미지 축에 나란하면(crop 없음 · 0 · 90 · 180 · 270° — `ImageCrop?.isAlignedToImageAxes`) 꼭짓점(종횡비 고정) · 변 중점 리사이즈 모두, 기울어 있으면 꼭짓점 리사이즈만이다 — 변 중점 4 핸들은 보이지도 잡히지도 않는다(한 축 리사이즈가 기운 이미지를 전단하므로). 판정(`ElementTransformController.findHandleAt`)과 그림(`ImageRendererImpl.renderHandles`)이 같은 술어로 같은 집합(`HandlePosition.boundsHandlePositions(…, includeEdgeMidpoints)`)을 쓴다. 숨긴 변 중점 자리의 down 은 crop rect 안이면 본체(이동), 밖이면 선택 밖이다.

**페이지 경계**: 판정은 잉크 경계(테두리 잉크 돌출량을 더한 경계 — 테두리가 없으면 표시 rect)로 한다 — 벽에 닿은 테두리가 잘리지 않는다. 이동은 잉크가 owner 페이지 변에 닿은 축에서 멈추고(페이지보다 큰 축은 페이지를 덮는 범위), 꼭짓점 리사이즈 · 회전 이미지 리사이즈 · crop 마크는 변에 닿으면 벽 쪽으로 미는 손가락 성분만 멈추고 다른 성분은 손가락을 따라 벽을 따라 미끄러지며(종횡비를 지키는 꼭짓점은 회전이 없어도 변 앞에서 멈추지 않는다 · crop rect 는 끄는 꼭짓점이 source 끝에 닿으면 멈추고 — crop rect 가 source 에 대해 돌았으면 기운 변 위 가장 가까운 자리 — source 끝과 벽에 함께 걸리면 그대로 멈춘다), 회전은 놓는 순간 페이지 안으로 평행 이동한다. 규칙과 집행의 정본은 [Editor Spec](../editor/editor-spec.md) §30, 판정 산식은 `ElementPagePlacement`([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §19)다.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:beginTransform` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:move` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:resize` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:rotate` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:finishTransform` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ImageElementRebuilder.kt:ImageElementRebuilder`

#### beginImageCrop / commitImageCrop / cancelImageCrop [계약]

crop 세션 API 3종 — `ElementTransformController` 의 crop 세션 라이프사이클 forward.

```kotlin
fun beginImageCrop()
fun commitImageCrop()
fun cancelImageCrop()
```

- `beginImageCrop` — `ElementTransformController.enterCropMode` forward. 선택 이미지를 `CROPPING` 으로 전환 (dispatch 0). 진입 후 crop 세션 안 조작은 입력 레이어가 controller 를 프레임별로 직접 구동하며(아래 "crop 세션 안 조작"), 세션 커밋은 `commitImageCrop` 이 단독 담당한다.
- `commitImageCrop` — `ElementTransformController.commitCrop` forward. **패널 crop 토글 off** 트리거가 호출한다 (deselect/타 element select 트리거는 `selectImage`/`deselectImage` 가 직접 선행 호출하므로 본 메서드를 경유하지 않는다). 세션 내 변경이 있으면 단일 `ReplaceOverlay` 로 커밋하고 `SELECTED` 로 복귀 — 세션 안의 crop 마크 · crop rect 회전 · crop rect 이동이 단일 Undo entry 로 통합되고, 처음 상태(crop rect · crop · 변환)로 돌아와 끝낸 세션은 커밋하지 않는다. 커밋할 crop rect 의 잉크 경계가 owner 페이지 밖에 남아 있으면(페이지보다 넓은 이미지를 줄인 경우) 페이지 안으로 평행 이동해 커밋한다(`ElementTransformController.replace` 가 집행). CROPPING 이 아니면 no-op.
- `cancelImageCrop` — `ElementTransformController.cancelCrop` forward. 진입 시점 상태로 ephemeral 을 원복하고 `SELECTED` 로 복귀 (dispatch 0). 끄는 도중의 mid-drag 취소(두 손가락 · 시스템 터치 취소 — grab 시점 값으로 되돌리고 세션 유지)와 달리 세션 전체를 취소한다.

**crop 세션 안 조작** ([ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md)) — 셋 다 이미지(source rect)를 화면에 둔 채 crop rect 를 바꾸고 mode 를 `CROPPING` 으로 유지한다(dispatch 0):

- **crop 마크** (`controller.crop`) — 끄는 꼭짓점 · 변을 source 안 · 최소 크기 안의 가장 가까운 자리에 두고(`ImageCropGeometry.adjustCropRect`), 잉크 경계가 페이지 변에 닿으면 벽을 따라 미끄러진다([Editor Spec](../editor/editor-spec.md) §30.3).
- **crop rect 회전** (`controller.rotate` — 자르기 모드면 crop rect 회전) — 회전 핸들은 crop rect 상단 중앙 위(일반 모드와 같은 오프셋)에서 잡힌다. 끄는 동안 crop rect 를 crop rect 중심 둘레로 돌리고(element 회전이 바뀐다) 이미지는 화면에 그대로 둔다 — element 로컬 source 배치를 회전과 반대로 사상한다(`ImageCropGeometry.sourceForCropRectRotation`). crop rect 는 회전 핸들을 잡은 순간의 크기를 상한으로 이미지 안에 들어가게 중심 기준으로 줄였다 키운다(`ImageCropGeometry.fitCropRect` — 잡을 때마다 그때 크기를 기억한다). 최소 크기에 걸려 crop rect 가 옮겨져도 이미지는 화면에 그대로다(회전을 먼저 반영한 element 에 crop 을 굽는다). 각도는 grab 시점 값에서 매 프레임 다시 구하고, 범위 제한이 없다. 스냅은 crop rect 의 화면 각도(= element 회전)를 이미지 축 — 이미지 위 변의 화면 각도(`ImageCropGeometry.sourceScreenAngleDegrees`) + 90° 배수 — 에만 붙이고, 붙은 결과의 crop 은 부동소수 잡음을 접어 이미지 축에 정확히 나란하게 둔다(`ImageCropGeometry.cropForImageAxis`). 규칙 정본 [Editor Spec](../editor/editor-spec.md) §34. 끄는 동안의 표시 입력은 `cropRotationDrag`(§4.3) — 핸들은 grab 반높이 + 오프셋 자리(element 변환이 화면 회전을 준다). 놓으면 회전 핸들은 crop rect 상단 중앙 위로 돌아가고, 돌린 crop rect 의 잉크 경계가 owner 페이지 밖이면 crop rect 와 이미지를 함께 페이지 안으로 평행 이동한다(커밋 없음 — 일반 회전의 놓는 순간 규칙, [Editor Spec](../editor/editor-spec.md) §30.4).
- **crop rect 이동** (`controller.translateCrop`) — crop rect 안 본체를 끌면 크기를 지킨 채 crop rect 를 source 안 · 페이지 안의 가장 가까운 자리로 옮긴다(`ImageCropGeometry.translateCropRect` · `ElementPagePlacement.translationRegion`) — 한 축이 끝에 닿으면 그 축만 멈추고 다른 축은 따라간다.

crop rect 안인지는 지금 crop rect(세션 안 라이브 기하)로 정한다 — 선택 중인 이미지는 첫 선택 후보가 아니라(아래 hit test) 세션 진입 시점 bounds 로 다시 잡히지 않는다. crop rect 밖 down 은 이미지 안이어도 선택 밖과 같다 — tap 이면 자르기를 끝내고(커밋) 선택 해제, 끌면 화면 이동, 길게 누르면 자르기 끝 + 텍스트 길게 누르기. 자르기 세션 중 자르는 이미지(crop rect 안 · crop 마크 · 회전 핸들)를 길게 누르면 메뉴가 뜨지 않고, 이어 끌면 그 조작이 된다(제스처 엔진 문맥 `cropSessionActive` — [Gesture Spec](../gesture/gesture-spec.md) §6.2). 다른 element 를 길게 누르면 자르기 밖과 같이 그 element 가 선택되고(자르기 커밋) 메뉴가 뜬다. 자르기 중 다시 `beginImageCrop` 하면 무동작이다(진행 중 세션의 진입 시점을 바꾸지 않는다).

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:beginImageCrop` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:commitImageCrop` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:cancelImageCrop` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:translateCrop` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:cropRotationDrag` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/ImageCropGeometry.kt:fitCropRect`

#### updateSelectedImageStyle [계약]

```kotlin
fun updateSelectedImageStyle(style: ImageStyle)
```

선택된 이미지의 `style` 을 교체합니다 (테두리/crop 패널 편집 commit 진입점).

1. **선두 null-guard**: 선택된 이미지가 없으면 silent no-op.
2. **내용-동일 dirty-guard**: `element.style == style` (`ImageStyle` data class 구조적 equality) 이면 no-op — 무변경 commit 의 Undo entry 오염 차단.
3. **전 필드 명시 재생성**: `style` 만 교체한 새 `ImageElement` 산출 (`id`/`bounds`/`zOrder`/`body`/`mimeType`/`lod`/`transform` 보존).
4. **replace 경유 단일 dispatch**: `ElementTransformController.replace` 를 통해 `EditorCommand.ReplaceOverlay` 1회 dispatch — Undo/Redo/autoSave/version 통합 자동 보장 + 선택/핸들 캐시 동기 갱신. `replace` 는 커밋 직전 새 스타일의 잉크 경계를 owner 페이지 안으로 평행 이동한다 — 테두리를 더하거나 두껍게 해 테두리가 벽 밖이 되면 안으로 옮겨지고, 잉크가 이미 밖이던 이미지는 어떤 스타일 변경에서든 들어온다([Editor Spec](../editor/editor-spec.md) §30.6).

**Undo 입도**: commit 1회 = `ReplaceOverlay` 1회 = Undo 1 entry. drag 중간값은 dispatch 되지 않습니다 (chrome 의 commit-시점 단일 emit 과 합산 — [Editor Spec](../editor/editor-spec.md) §11.5).

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:updateSelectedImageStyle`

#### hit test [계약]

이미지 element 의 hit test 는 ViewModel 공개 API 가 아니다 — Presentation 합성 site 가 `LayoutEngine.hitTestOverlay(document, pageId, pointPageLocal, isCandidate)` (합성 순서의 역순에서 후보 술어를 만족하는 첫 element 1개 판정) 를 `ElementControllerSet.resolve` 로 감싸 Shape/Image 공용으로 소비한다 (§2.8 Outbound). `resolve` 는 후보 술어로 "조작 controller 를 가진 종류(도형 · 이미지)이면서 그 controller 가 지금 선택 중이 아닌 element" 를 넘기므로, 손글씨 획이 위 층에서 이미지를 덮고 있어도 첫 tap · long-press 는 그 아래 이미지를 잡는다. 선택 중인 이미지의 hit 는 입력 레이어가 라이브 기하(핸들 · 본체)로 먼저 정한다 — 커밋 전 문서 기하(자르기 세션의 진입 시점 bounds)로 다시 잡히지 않는다. 같은 겹침 층에서 겹친 지점은 시각상 위(나중에 그려진) element 가 잡힌다. `ImageViewModel` 자체는 hit test 메서드를 노출하지 않는다.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageViewModel` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt:ElementTransformController` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementControllerSet.kt:resolve`

### 4.5 Private Helpers [목표 설계]

이미지 삽입 고유 helper 만 ViewModel 이 보유한다 — 공통 조작(선택/이동/크기/회전/crop/삭제)의 helper 는 전부 `ElementTransformController`/`ImageElementRebuilder`/`ImageCropGeometry` 로 이관됐다.

| 헬퍼 | 역할 |
|------|------|
| `readBytes(uri)` | SAF URI -> raw bytes 한 번 읽기 [IO thread] — 열지 못하거나 비면 null |
| `placementBounds(pending, pageId, center, layoutEngine)` | 현재 문서의 `pageId` 페이지에 대기 이미지를 `center` 중심으로 놓을 사각형(`ImagePlacement.place`) — 없는 페이지면 null. 고스트와 확정이 같은 이 함수를 부른다 |

### 4.6 SSoT 상수 [목표 설계]

| 상수 | 값 | 설명 |
|------|-----|------|
| `ImageDownscale.MAX_DIMENSION` | 코드 정본(`core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt:MAX_DIMENSION`) | 편집 · 배치 이미지의 긴 변 상한(px). 삽입 배치 크기와 비트맵 디코드가 같은 산식(`ImageDownscale.targetSize`)으로 쓴다. 수용 포트가 다시 부호화하는 해상도의 상한이기도 하다 (§6.2) |
| `ImagePlacement.NATURAL_SIZE_DPI` | 96 | 원본 크기 환산 DPI — 기기 · 표시 크기 설정과 무관(§12.2, [ADR-0269](../../Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md)). 화면 · PDF · 썸네일 래스터 DPI · 텍스트 측정 정준 DPI 와 별개 권위 |
| `BitmapImageIntake.JPEG_QUALITY` | 코드 정본(`core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/intake/BitmapImageIntake.kt:JPEG_QUALITY`) | 다시 부호화하는 JPEG 의 고정 품질 (§3.2) |

---

## 5. Presentation Layer [목표 설계]

### 5.1 ImageRenderer (interface) [계약]

**패키지**: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/`

**책임**: Page-local 좌표계에서 `ImageElement` 단일 인스턴스를 렌더링. 좌표 변환, Bitmap 캐싱/디코딩, 텍스트/손글씨/도형/배경 렌더링은 책임 외 (SRP).

```kotlin
interface ImageRenderer {
    fun render(canvas: Canvas, element: ImageElement, mediaContext: RenderMediaContext)
    fun renderHandles(canvas: Canvas, element: ImageElement, chrome: ResolvedHandleChrome, mediaContext: RenderMediaContext)
    fun renderCropPreview(
        canvas: Canvas,
        element: ImageElement,
        mediaContext: RenderMediaContext,
        cropChrome: ResolvedCropChrome,
        handleChrome: ResolvedHandleChrome,
        dim: CropDim,
        rotationDrag: CropRotationDrag?
    )
}

data class CropDim(val outerPx: RectPx, val strongArgb: Int, val lightArgb: Int)
```

| 메서드 | 책임 |
|--------|------|
| `render` | committed `ImageElement` 렌더링 (Bitmap 디코딩 + Transform 적용 + crop 이면 crop rect clip · source 배치 행렬 · 부분 비트맵 + placeholder fallback) |
| `renderHandles` | 선택된 이미지의 편집 핸들 렌더링 (8 ResizeHandle + 1 RotationHandle — crop rect 가 이미지 축에 나란하지 않으면 꼭짓점 4 + 회전, `ImageCrop?.isAlignedToImageAxes`). 크기 규격 (핸들 반지름 · 핸들 테두리 두께 · 선택 테두리 두께 · 회전 핸들 오프셋) 은 호출자가 넘기는 `chrome` 이 전부 정한다 |
| `renderCropPreview` | crop 미리보기 렌더링 — `render` 와 다른 편집 전용 경로. source rect(`ImageCropGeometry.sourcePlacement` — crop rect 가 source 에 대해 돌았으면 기운 사각형)에 대해 그리는 순서: ① `dim.outerPx` 에서 element 변환을 거친 source 다각형을 뺀 영역을 2단계 dim(`strongArgb`) ② element 변환 안에서 이미지 원본 전체 ③ source 안 · crop rect 밖을 1단계 dim(`lightArgb`) ④ crop rect 외곽선 · crop 마크 뒤 흰 반투명 원 · crop 마크(꼭짓점 L 자 · 변 중점 막대 — 막대 길이는 원 지름) ⑤ 회전 핸들 원 — `rotationDrag` 가 null 이면 crop rect 상단 중앙 위, 아니면 grab 반높이 + 오프셋 자리(`HandlePosition` — 둘 다 element 로컬 점이라 element 변환이 화면 회전을 준다). `render`/`renderHandles` 의 committed draw 경로는 변경하지 않는다(SRP). crop 외곽선 두께 · 꼭짓점 L 자 팔 길이(`markLengthPx`) · 변 중점 막대 길이(`edgeMarkLengthPx`) · 마크 두께 · 마크 뒤 원 반지름은 `cropChrome`, 회전 핸들 원 · 오프셋은 `handleChrome` 이 정한다. `dim.outerPx`(`RectPx`) 는 호출 Canvas 좌표(owner 페이지 page-local px — 호출자가 content px 사각형을 위치 합성 함수 `contentRectToPageLocalPx` 로 옮긴다), 두 색은 호출자가 화면 dim 정의([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §7.4)에서 해상한다 |

**매체 시각 동등성**: Editor / Thumbnail / PDF 매체 모두 동일 `ImageElement` 입력에 대해 시각 동등 결과 보장.

**chrome 주입 계약**: `chrome` / `cropChrome` / `handleChrome` 은 화면 dp 규격을 표시 시점 viewport 배율로 이미 나눈 값이다 — 그려지는 길이는 content px 이고 회전 핸들 오프셋만 page-local EMU 다. 세 인자를 받는 두 메서드는 배율을 인자로 받지 않으며, 그려진 chrome 은 배율이 몇이든 화면에서 같은 크기다. 규격의 단일 원천과 배율 역보정 산식은 [Editor Spec](../editor/editor-spec.md) §27 이 소유한다. 두 메서드의 호출자는 편집 화면 레이어뿐이며 PDF · 썸네일 렌더 경로는 호출하지 않는다 — 선택 chrome 과 crop 마커는 매체 출력물에 나타나지 않는다. 매체 시각 동등성은 `render` 가 그리는 committed 본체의 성질이며 편집 chrome 은 그 대상이 아니다.

코드 대응: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ImageRenderer.kt:ImageRenderer` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ImageRenderer.kt:CropDim` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/CropRotationDrag.kt:CropRotationDrag` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ElementChrome.kt:ResolvedHandleChrome` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ElementChrome.kt:ResolvedCropChrome`

### 5.2 ImageRendererImpl [목표 설계]

**패키지**: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/rendering/`

```kotlin
class ImageRendererImpl(
    private val imageBitmapCache: ImageBitmapCache
) : ImageRenderer
```

**의존성**:

| 의존 | 역할 |
|------|------|
| `imageBitmapCache` | Bitmap LRU 캐시 (생성자 주입) |

dpi 는 생성 인자가 아니라 세 진입점(`render` · `renderHandles` · `renderCropPreview`)이 받는 매체 문맥의 `dpi` 다 — 아래 환산의 `dpi` 는 모두 그 값이다.

코드 대응: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/rendering/ImageRendererImpl.kt:ImageRendererImpl`

#### 5.2.1 렌더링 알고리즘 (render / renderImageElement) [목표 설계]

1. **좌표 변환**: `CoordinateSystem.emuToPixel`로 `ImageElement.bounds` (RectEMU, Long) -> pixel (Float) 변환
2. **Bitmap 해석**: 원본을 렌더 문맥의 원본 조회에서 `peek(element.body)` 로 찾는다 — 있고 화면이면(`RenderTarget.decodesOriginalOffDraw`) `imageBitmapCache.screenOriginal(element.body, 원본, 문맥의 원본 조회)` 로 기다리지 않고 조회한다(문맥의 원본 조회 = 요청의 세션 표지) — `Ready` 면 원본 비트맵, `Pending` 이면 LOD(`Encoded` → `getLod`, `Undecodable` → 비트맵 없음 → placeholder — 원본 비트맵이 준비되면 준비 신호로 다시 그린다), `Undecodable`(손상 확정)이면 비트맵 없음 → placeholder. 있고 PDF · 썸네일이면 `imageBitmapCache.get(element.body, 원본)` 으로 그 자리에서 디코드한다. 없고 화면이면 LOD, 없고 PDF · 썸네일이면 `BodyUnavailableException`(그 매체는 페이지를 그리기 전에 그 페이지 원본을 확보한다 — [Renderer Spec](../renderer/renderer-spec.md) §26 · [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)). cache miss 시에만 디코딩한다(§5.3). 그 자리에서 한 디코드 · 축소가 메모리 부족이면(`ImageDecodeOutOfMemoryException`) 매체에 따라 처분한다 — 화면(LOD 디코드)은 비트맵 없음 → placeholder(다음 그리기에서 다시 디코딩), PDF · 썸네일은 예외를 그대로 던져 그 출력을 실패로 돌린다(`RenderTarget.drawsPlaceholderOnOutOfMemory` — [ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md)). 화면 원본 디코드의 메모리 부족은 작업자가 받으므로 화면은 LOD 를 계속 그린다(§5.3). committed 렌더와 crop 미리보기가 같은 해석 함수를 쓴다
3. **Transform 적용**: `CanvasTransformHelper.withElementTransform`으로 `element.transform` Canvas 적용 (pivot = `element.bounds` 중심 — crop 적용 시에도 crop rect 중심이 pivot이라 crop 미리보기·핸들·hit 판정과 정합)
4. **crop** ([ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) 5항): `element.style.crop` 이 null 이면 `drawBitmap(bitmap, null, dstRect)`(전체 소스). non-null 이면 축 정렬이든 crop rect 가 source 에 대해 돌았든 한 경로다 — ① `clipRect(dstRect)`(crop rect) ② source 배치 행렬(비트맵 픽셀 `(u, v)` → source 분율 `(u / 폭, v / 높이)` → `ImageCropGeometry.sourcePlacement` 의 element 로컬 위치 → px, 환산은 `CoordinateSystem.emuToPixel`)을 `concat` ③ crop rect 네 꼭짓점의 source 분율 × 비트맵 크기를 **바깥으로 반올림**(floor · ceil)한 축 정렬 범위만 `drawBitmap(bitmap, src, RectF(src))` — 넘기는 부분 비트맵이 crop 범위 근처로 묶여 PDF 에 실리는 이미지 데이터가 원본 전체가 아니다. 범위는 `[0, 폭] × [0, 높이]` 로 clamp 하고 최소 1px 을 남긴다(계약 밖 값의 최후 방어). 넓이 0 · 비유한 crop 은 `sourcePlacement` 가 crop 없는 배치(crop rect = source rect)로 흡수해 원본 전체를 그린다
5. **렌더링**: Bitmap 존재 시 4 의 경로, null 시 placeholder 렌더링
6. **테두리** (`style.border` non-null 시, bitmap non-null 분기 한정): `drawBitmap` 직후 `LinePaintConfigurator.configure(borderPaint, border, dpi)` -> `Canvas.drawRect(dstRect, borderPaint)`
   - `withElementTransform` 블록 내부 — 회전된 이미지의 테두리가 자동 회전 정합
   - 두께는 Points -> `CoordinateSystem.pointToPixel` (매체 문맥의 `dpi`) 변환 — `LinePaintConfigurator` 가 단일 변환 지점 (§5.5). Editor / PDF / Thumbnail / ephemeral 매체가 동일 본문을 공유 (DPI 만 매체 문맥마다 다름)
   - `STROKE` `drawRect` 는 stroke 중심 정렬 — Shape 외곽선 / HandleRenderer 와 동일 거동

#### 5.2.2 Placeholder 렌더링 [목표 설계]

원본이 디코딩되지 않을 때(손상 · 미지원 형식 — 화면은 작업자가 손상을 확정한 뒤, PDF · 썸네일은 그 자리의 디코드 실패 · 화면의 `Undecodable` LOD)의 대체 표시. 문서 상태(그 원본이 디코딩되지 않는다)의 표시라 문서 렌더에 들어 모든 매체(화면 · PDF · 썸네일)에 그려진다 — 출력물에서 그 자리에 이미지가 있다는 사실을 숨기지 않는다([ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md)). 디코드 메모리 부족은 문서 상태가 아니라 PDF · 썸네일에서는 placeholder 가 아니라 출력 실패이고, 화면 원본 디코드에서는 LOD 를 계속 그린다(§5.2.1).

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

#### 5.2.3 편집 핸들 렌더링 (renderHandles) [목표 설계]

`HandleRenderer`에 위임. `HandleRenderer.renderHandles(canvas, bounds, transform, dpi, chrome, includeEdgeMidpoints = element.style.crop.isAlignedToImageAxes())` 호출 — 받은 `chrome` 을 그대로 통과시키고 자체 가공하지 않는다.

**핸들 구성**: 8 ResizeHandle + 1 RotationHandle, 기운 crop 이면 꼭짓점 4 + 회전 (`HandlePosition.boundsHandlePositions(bounds, chrome.rotationHandleOffsetEmu, includeEdgeMidpoints)` SSoT — 회전 핸들 오프셋도 `chrome` 이 실어 온다).

**핸들 시각**: 흰색 채우기 원 (배경) + 파란색 테두리 원 (전경). 색은 `HandleRenderer` 가 고정하고, 반지름 (8 dp) · 테두리 두께 (2 dp) · 선택 bounding box 테두리 두께 (1.5 dp) 는 화면 dp 규격을 배율 역보정한 `chrome` 값이다 — 배율이 몇이든 화면 크기가 같다. 규격 정본은 [Editor Spec](../editor/editor-spec.md) §27.

**Shape/Image 통합 SSoT**: ShapeRendererImpl과 동일 HandleRenderer 위임 path를 통해 동일 핸들 시각 보장. 두 렌더러가 받는 `chrome` 도 같은 dp 원천에서 해상되므로 크기까지 동일하다.

#### 5.2.4 Paint 풀링 (GC 압력 제거) [목표 설계]

| Paint | 용도 |
|-------|------|
| `bitmapPaint` | `Canvas.drawBitmap` (antiAlias + filterBitmap) |
| `placeholderFillPaint` | placeholder 배경 채우기 |
| `placeholderStrokePaint` | placeholder 테두리/X 표시 |
| `borderPaint` | 사용자 테두리 (`style.border`) drawRect. `STROKE` + antiAlias 고정 초기화, 가변 속성 (color / strokeWidth / cap / join / pathEffect) 은 `LinePaintConfigurator.configure` 가 매 호출 전부 재설정 — element 간 속성 누수 없음 |

재사용 `RectF` (`dstRect`) -- 매 렌더링 호출마다 새 인스턴스 생성 방지.

### 5.3 ImageBitmapCache [목표 설계]

**패키지**: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/`

**책임**: 이미지 원본 · 이미지 LOD -> Bitmap 디코딩 + 캐시. 동일 이미지의 반복 디코딩 방지. 편집 화면의 원본 비트맵은 그리기 밖 디코드 작업자가 만든다([ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)).

```kotlin
class ImageBitmapCache(
    decodeDispatcher: CoroutineDispatcher = Dispatchers.Default.limitedParallelism(1)  // 화면 원본 디코드 작업자 — 한 번에 하나
) : ScreenOriginalBitmaps {
    fun get(key: MediaBodyKey, body: MediaBody): Bitmap?     // 원본 — 그 자리에서 디코드, 긴 변 ImageDownscale.MAX_DIMENSION
    fun getLod(key: MediaBodyKey, lod: ImageLod.Encoded): Bitmap?   // LOD — 그 자리에서 디코드, 긴 변 ImageLod.MAX_DIMENSION
    fun screenOriginal(key: MediaBodyKey, body: MediaBody, session: BodyLookup): ScreenOriginal   // 화면 원본 — 기다리지 않는다, session = 요청을 낸 화면의 세션
    override val readyEpoch: StateFlow<Long>                  // 화면 원본 비트맵 준비 · 손상 확정마다 +1
    override fun retain(keys: Set<MediaBodyKey>)              // 보존 범위 — LRU 가 밀어내지 않는다
    override suspend fun awaitDecoded(bodies: Map<MediaBodyKey, MediaBody>, session: BodyLookup)  // 요청의 모든 결말까지 대기
    fun getCacheStatistics(): Map<String, Any>
    fun begin(session: BodyLookup)                                   // 편집 세션 시작 — 지금 세션을 바꾼다, 비우지 않는다
    fun release(session: BodyLookup)                                 // 편집 세션 해제 — 지금 세션이면 모두 놓고, 아니면 그 세션 요청 · LRU 만
}
```

**캐시 정책**:

| 항목 | 값 |
|------|-----|
| 최대 크기 | 50MB (`MAX_CACHE_SIZE_BYTES`) — 보존 범위 밖의 원본 · LOD. 보존 범위의 원본 비트맵은 이 상한 밖에 따로 쥔다(아래 "보존 범위") |
| 크기 기준 | `Bitmap.allocationByteCount` |
| LRU 구현 | `android.util.LruCache<String, Entry>` — 열쇠 = 종류 접두(`original:` / `lod:`) + 원본 키 `raw`, 항목 = 비트맵 + 원본 키의 약한 참조 |
| Bitmap Config | `ARGB_8888` (4 bytes/pixel) |
| 비우는 경로 | 항목은 바이트 상한을 넘을 때 LRU 로 밀려나거나, 같은 캐시 키를 다른 원본 키 인스턴스로 조회해 디코딩에 성공할 때 새 항목으로 교체된다(디코딩에 실패하면 앞 항목이 그대로 남는다). 편집 세션 해제 `release(session)` 가 지금 세션의 해제면 모든 비트맵을 놓고(통계는 그대로), 다음 세션이 이미 시작한 뒤 온 앞 세션의 해제면 LRU 만 놓는다(보존 저장은 언제나 지금 보존 범위 안 항목이다) — 호출자는 편집 ViewModel 의 해제 하나다(아래 "인스턴스 수명", [ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md)). 원본 키는 열기마다 새 인스턴스라 편집 세션이 끝난 뒤 그 비트맵은 다시 hit 할 수 없다 |

**디코드 크기**: 원본의 긴 변이 상한을 넘으면 `ImageDownscale.targetSize` 의 목표 크기로 디코드한다 — 삽입 배치 크기와 같은 산식이다(§6.2). `BitmapFactory.Options.inSampleSize` 표본(`ImageDownscale.sampleSize`)으로 먼저 읽고 목표 크기로 정확히 줄인다.

**`get` · `getLod` 알고리즘** (둘은 캐시 키의 종류 접두와 긴 변 상한만 다르다 — 그 자리에서 디코드한다):

1. 보존 저장 → LRU 순으로 `접두 + key.raw` 항목을 찾는다 -- 항목이 있고 그 항목을 디코딩할 때의 원본 키가 `key` 와 같은 인스턴스면 hit, 즉시 반환
2. Cache miss(다른 원본 키의 항목 · 원본 키가 이미 해제된 항목 포함): 원본(`body.bytes`) 또는 LOD(`lod.bytes`) 바이트를 읽는다
3. (3 ~ 5 는 `DownscaleDecoder` — 이미지 LOD 인코더와 같은 산식) 스트림 `inJustDecodeBounds` 로 원본 픽셀 크기를 읽고 목표 크기 · 표본 배율을 정한다(§6.2). 크기를 읽지 못하면 표본 1 · 축소 없음
4. `BitmapFactory.decodeStream(bytes.openStream(), null, options)` -- 표본 배율로 디코딩
5. 디코딩 결과가 목표 크기와 다르면 `Bitmap.createScaledBitmap` 으로 목표 크기에 정확히 맞춘다 — 반환이 다른 인스턴스일 때만 표본 비트맵을 놓는다(같은 크기면 원본 인스턴스를 돌려주므로)
6. 캐시 저장 -- 보존 범위의 원본이면 보존 저장, 아니면 `cache.put(접두 + key.raw, Entry(bitmap, WeakReference(key)))`(같은 캐시 키의 앞 항목 교체)
7. Bitmap 반환. 디코딩 · 축소가 예외로 실패하면 이미 디코딩한 표본 비트맵을 놓고 null — 렌더러가 대체 표시를 그린다. 메모리 부족(`OutOfMemoryError`)이면 표본 비트맵을 놓고 `ImageDecodeOutOfMemoryException` 을 던진다 — 원본 손상이 아니라 기기 상태라 처분(대체 표시 / 출력 실패)은 렌더러가 매체에 따라 정한다(§5.2.1). 실패는 어느 쪽이든 캐시에 넣지 않는다

**화면 원본 디코드** (`screenOriginal` — 편집 화면의 렌더러가 부른다, [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md)):

1. 보존 저장 → LRU 에서 hit 면 `Ready(bitmap)`. 같은 원본 키 인스턴스가 손상으로 확정돼 있으면 `Undecodable`.
2. 아니면 디코드를 요청한다 — 같은 원본 키 인스턴스의 진행 중 요청이 있으면 그것에 합치고(요청 때의 보존 범위 판을 지금 판으로 갱신), 없으면 새 요청(요청을 낸 화면의 세션 표지 · 세대 · 보존 범위 판을 기록)을 작업자에 띄운다 — 같은 캐시 키의 진행 중 요청이 다른 원본 키 인스턴스의 것이면 새 요청이 진행 중 표의 그 자리를 대신한다. 원본 키 인스턴스는 열기마다 새 것이라 합치기는 세션을 넘지 않는다. 띄우기는 잠금을 놓은 뒤 한다. 요청 자리에서 끝나는 디스패처면 끝난 결과를, 아니면 `Pending` 을 돌려준다.
3. 작업자(`decodeDispatcher` — 한 번에 하나)는 요청마다: 진행 중 표에 없거나(그 요청을 낸 세션이 해제됐거나 새 요청이 자리를 대신했다) 세대가 다르거나(지금 세션의 해제 뒤) **요청 뒤 보존 범위가 바뀌었고** 그 키가 범위 밖이면 디코드하지 않고 버린다(요청 뒤 범위가 바뀌지 않았으면 범위 밖이어도 디코드한다 — 보존 범위는 그리기 뒤에 갱신되므로 새로 보이는 이미지의 요청이 갱신보다 먼저 올 수 있다). 디코드는 `get` 과 같은 `DownscaleDecoder` 산식이고 결과에 `prepareToDraw()` 를 부른다.
4. 결과 — 진행 중 표에 없거나(디코드 중 그 세션이 해제됐거나 새 요청이 자리를 대신했다) 세대가 다르면 넣지 않는다. 성공이면 보존 범위 안이면 보존 저장, 밖이면 LRU 에 넣고 `readyEpoch` +1. `null`(손상 · 미지원)이면 그 원본 키 인스턴스를 실패로 기억하고 `readyEpoch` +1(LOD 를 placeholder 로 바꿔 그리게). 메모리 부족이면 아무것도 기억하지 않고 신호도 올리지 않는다 — 화면은 LOD 를 계속 그리고 다음 그리기의 조회가 다시 요청한다. 어느 결말에도 진행 중 표시를 지우고 대기자(`awaitDecoded`)를 깨운다.

요청은 기다리는 동안 원본 바이트를 쥔다 — 버림 · 완료 때 놓는다. 동기 `get` 은 실패를 기억하지 않는다(PDF · 썸네일은 호출마다 새 캐시).

**보존 범위** (`retain`): 편집 화면이 넘기는 원본 키 집합(가시 페이지의 이미지 전부 · 화면 주축 구간을 양쪽으로 화면 1 개만큼 넓힌 띠의 이미지 · 이미지 배치 고스트 — [Renderer Spec](../renderer/renderer-spec.md) §26). 그 원본 비트맵은 LRU 상한 밖의 보존 저장에 두어 밀려나지 않는다 — 그리는 이미지의 비트맵이 밀려나면 디코드 → 다시 그리기 → 다른 이미지가 밀려 다시 디코드가 끝없이 돈다. 범위가 바뀌면 판을 올리고, 범위 밖이 된 보존 항목은 LRU 로 옮기며(LRU 가 상한을 맞춘다) 범위 안이 된 LRU 항목은 보존으로 옮긴다. 같은 집합(원본 키 인스턴스 기준)이면 아무것도 하지 않는다. 키는 약한 참조로만 기억한다. 보존 저장에는 상한이 없다.

**스레드**: 두 저장 · 실패 기억 · 진행 중 요청 · 보존 범위 · 판 · 세대 · 지금 세션 표지 · 통계는 잠금 하나로 지킨다 — 조회는 메인(화면) 또는 매체 스레드(PDF · 썸네일), 화면 결과 넣기는 작업자. 디코드 · 대기자 완료 · 준비 신호 갱신은 잠금 밖이다. 비트맵은 재활용하지 않는다(작업자와 메인이 같은 비트맵을 볼 수 있다 — [ADR-0230](../../Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md)).

**원본 키 정체성 확인**: 참조 키(`raw`)는 문서 사이에서 유일하지 않을 수 있다(같은 키에 다른 바이트를 실은 외부 파일). `raw` 만으로 hit 하면 다른 문서의 비트맵을 보여 주므로 원본 키 인스턴스의 정체성을 함께 본다 — 원본 키는 한 열기 안에서 언제나 같은 원본을 가리키고 다른 열기와는 다른 인스턴스다([Domain Model Spec](../domain-model/domain-model-spec.md) §12.1). 원본이 메모리에서 내려갔다 다시 올라와도(새 바이트 인스턴스) 같은 키면 다시 디코딩하지 않는다. 원본 키는 약한 참조로만 기억해 캐시가 키 — 그리고 본문 저장소의 원본 — 를 붙들지 않는다(I-BK4) — 캐시가 강하게 쥐는 것은 비트맵(LRU 는 상한 50MB, 보존 저장은 상한 없음)과 디코드를 기다리는 화면 요청의 원본뿐이다. 원본 비트맵과 LOD 비트맵은 같은 원본 키여도 서로 다른 항목이다.

**캐시 통계**: `getCacheStatistics()` 로 `size`(LRU 가 쥔 비트맵의 바이트 합 — 크기 기준이 `allocationByteCount`) · `maxSize`(LRU 바이트 상한) · `retainedSize`(보존 저장의 바이트 합) · `hits` · `misses` · `hitRate` · `screenDecodes`(작업자가 실제로 디코드한 화면 원본 수 — 합친 요청 · 버린 요청 제외)를 조회한다. hit 판정과 작업자의 합치기 · 버림 · 보존을 관측하는 진단 · 테스트 seam 이다.

**인스턴스 수명**: 편집 스택의 이미지 렌더러와 편집 화면(`ScreenOriginalBitmaps`)은 DI `single` 인스턴스 하나를 공유한다(앱 수명 — 작업자도 그 수명). 편집 ViewModel 정의(DI)가 ViewModel 을 만들 때 그 원본 조회(`EditorViewModel.bodies` — ViewModel 수명 동안 하나, 화면 매체 문맥의 `bodies` 와 같은 인스턴스)로 `begin` 하고, 해제될 때(백 스택에서 빠질 때) 같은 표지로 `release` 하도록 한 번 등록한다. 지금 세션의 해제는 비트맵을 모두 비우고 그 전에 낸 화면 디코드 요청의 결과는 넣지 않는다. 외부 열기의 편집 화면 교체처럼 다음 세션이 시작한 뒤 앞 세션의 해제가 오면 앞 세션의 요청과 LRU 만 놓아 다음 세션의 보존 범위 · 진행 중 디코드가 살아남는다([ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md)). Activity 재생성은 ViewModel 이 살아 같은 원본 키를 쓰므로 다시 시작하지도 해제하지도 않는다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §22). PDF · 썸네일 격리 스택은 호출마다 새 캐시를 만들어 호출과 함께 버린다. 수명 배치의 정본은 [Foundation Spec](../foundation/foundation-spec.md) §4.1(앱 수명 single) · [Export Spec](../export/export-spec.md) §3 INV-EX1(PDF 호출마다 조립) · [Library Spec](../library/library-spec.md) §6.3(썸네일 호출마다 조립)이다.

코드 대응: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ScreenOriginalBitmaps.kt:ScreenOriginalBitmaps` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/DownscaleDecoder.kt:DownscaleDecoder` · `core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCacheScreenOriginalTest.kt`

### 5.4 ImageLayer (Composable) [목표 설계]

**패키지**: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/`

**Z-Index**: 2.7f (ShapeLayer Z=2.5 위, SelectionLayer Z=2.8 · CursorLayer Z=3 아래).

**책임 (SRP)**: 선택된 이미지의 선택 영역 테두리 + 편집 핸들(및 조작 중 본체 / crop 미리보기) 렌더링을 담당. 완성된 이미지 렌더링은 RenderingPipeline 경로에서 처리.

```kotlin
@Composable
fun ImageLayer(
    selectedImageElement: () -> ImageElement?,
    imageEphemeralActive: Boolean,
    ownerPageOriginContentPx: PointPx?,
    mediaContext: RenderMediaContext,
    imageRenderer: ImageRenderer,
    cropPreviewActive: Boolean = false,
    cropDimOuter: () -> RectPx,
    cropRotationDrag: () -> CropRotationDrag?,
    scaleProvider: () -> Float,
    originalBitmapEpoch: () -> Long = { 0L },
    modifier: Modifier = Modifier
)
```

**파라미터**:

| 파라미터 | 설명 |
|---------|------|
| `selectedImageElement` | 선택된 이미지 provider — Canvas draw 블록에서 부른다(null이면 렌더링 스킵). 드래그 프레임마다 새 값이 되므로 값이 아니라 provider 로 받아, 값이 바뀌면 이 Layer 와 부모가 다시 구성되지 않고 이 Canvas 만 다시 그린다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) UI-INV9) |
| `imageEphemeralActive` | 조작 중(이동 · 리사이즈 · 회전 · crop 세션 — `isTransforming`) 한정으로 선택 이미지 본체를 ephemeral 소스로 함께 그릴지 게이팅 |
| `ownerPageOriginContentPx` | 선택 이미지 owner page 의 페이지 원점(content pixel, 가로 · 세로 2 차원 — 주축은 앞 page 주축 길이와 그 사이 페이지 간격의 누적, 교차축은 문서 최대 교차축 길이 중심축 정렬. 상하 배열이면 가로는 문서 최대 폭 중심축 정렬, 세로는 앞 page 높이와 간격의 누적). 계약 정본은 [Renderer Spec](../renderer/renderer-spec.md) §18 |
| `mediaContext` | 매체(Editor / Thumbnail / PDF) 별 DPI / 색상 공간 context |
| `imageRenderer` | 이미지 렌더러 (EditorDependencies에서 주입) |
| `cropPreviewActive` | crop 모드 — committed·resize-핸들 경로 대신 crop 미리보기(두 단계 dim + 이미지 원본 전체 + crop rect outline + crop 마크 + 회전 핸들)를 그린다 |
| `cropDimOuter` | crop 미리보기 2단계 dim 의 바깥 사각형(content px) provider — 그리기 단계에서 부른다(기본값 없음). 배율에 따라 바뀌는 viewport 여유를 품으므로 값이 아니라 provider 다. 이미지 배치 dim 과 같은 사각형(문서 누적 치수 + 가시 치수 여유 — §12.4)이고, 이 Layer 가 위치 합성 함수 `contentRectToPageLocalPx` 로 owner 원점을 빼 page-local px(`CropDim.outerPx`)로 렌더러에 넘긴다. 두 dim 색은 이 Layer 가 화면 dim 정의(`dimColor(DimLevel.STRONG / LIGHT)` — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §7.4)로 해상한다 |
| `cropRotationDrag` | 자르기 모드 회전 핸들을 끄는 동안의 표시 입력 provider(`ImageViewModel.cropRotationDrag` — §4.3) — 끌기를 시작하고 끝낼 때 바뀌는 값이라 그리기 단계에서 부른다(기본값 없음). 바뀌어도 이 Layer · 부모가 다시 구성되지 않는다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) UI-INV9) |
| `scaleProvider` | 표시 시점 viewport 배율을 **draw 시점에** 읽는 lambda (기본값 없음). Canvas draw 블록이 보유한 `Density` 와 함께 읽어 핸들 chrome · crop chrome 을 해상한다 — 배율을 Composable 인자로 직접 읽으면 zoom 프레임마다 recomposition 이 발생하므로 read 지점을 draw 로 미룬다. 이 Layer 는 뷰포트 변환을 받지 않는다 — 콘텐츠 캔버스의 변환 layer 안에서 content px 로 그리므로 줌 · 패닝은 상위 변환 layer 가 단독 전담하고, 배율값은 오직 chrome 크기 역보정에만 쓰인다. 기본값을 두면 배선 누락이 컴파일을 통과해 핸들이 다시 배율에 비례해 확대되므로 필수 인자다 (규격 정본은 [Editor Spec](../editor/editor-spec.md) §27) |
| `originalBitmapEpoch` | 원본 이미지 비트맵 준비 신호(`ScreenOriginalBitmaps.readyEpoch`)를 **draw 시점에** 읽는 lambda — 조작 중 본체 · crop 미리보기의 원본 비트맵이 준비 전이면 LOD 로 그리고, 준비되면 값이 올라 이 Canvas 만 다시 그린다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §22). 기본값 `{ 0L }`(신호 없음 — 미리보기 · 테스트) |

**렌더링 흐름**:

1. `selectedImageElement() != null`(draw 시점 값) **&&** `ownerPageOriginContentPx != null` 일 때만 Canvas 렌더링 실행
2. `canvas.translate(ownerPageOriginContentPx.x, ownerPageOriginContentPx.y)` 로 owner 페이지 원점 주입 — 가로 · 세로 단일 항 (블록 내부 save/restore 로 격리)
3. `imageRenderer.renderHandles(...)` (및 게이팅에 따라 본체 / crop 미리보기) 호출

**owner 페이지 원점 계약**: 정본은 [Renderer Spec](../renderer/renderer-spec.md) §18 (진행 중 프리뷰 렌더의 owner 귀속과 원점 주입) — `ownerPageOriginContentPx` 가 `null`(owner 미해결)이면 그 프레임의 블록 자체가 진입하지 않으며 원점 fallback(0 대입)은 두지 않는다는 계약을 포함한다.

**Compose 최적화**:

- 진입 조건 미충족 시 Canvas 그리기 연산 스킵
- Paint 풀링 (ImageRendererImpl 내부)
- 선택 이미지는 draw 시점에 읽는다 — 드래그 프레임은 recomposition 없이 다시 그리기만 한다. 그 밖의 파라미터가 바뀔 때만 recomposition

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ImageLayer.kt:ImageLayer`

### 5.5 공유 유틸리티 [목표 설계]

#### CanvasTransformHelper [목표 설계]

**패키지**: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/`

`object`로 선언. element transform 유틸리티를 제공한다(뷰포트 변환은 콘텐츠 캔버스의 변환 layer 가 단독 전담 — 레이어 Canvas 에 다시 적용하지 않는다):

| 메서드 | 용도 |
|--------|------|
| `withElementTransform` | ElementTransform (이동/회전/스케일)을 Canvas에 적용. identity 시 save/restore 스킵 |
| `elementMatrix` | `withElementTransform` 이 거는 변환과 같은 행렬(같은 순서 — translate → rotate(pivot) → scale(pivot)) — 변환 블록 밖에서 element 로컬 점을 호출 Canvas 좌표로 옮길 때(crop 미리보기의 source rect 밖 dim) |

Shape/Image 모듈이 공유.

코드 대응: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/CanvasTransformHelper.kt:CanvasTransformHelper` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/CanvasTransformHelper.kt:elementMatrix`

#### HandleRenderer [목표 설계]

**패키지**: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/`

**책임**: 선택된 요소의 편집 핸들을 동일 스타일로 렌더링하는 공유 유틸리티 (DRY).

```kotlin
class HandleRenderer {
    fun renderHandles(
        canvas: Canvas,
        bounds: RectEMU,
        transform: ElementTransform,
        dpi: Float,
        chrome: ResolvedHandleChrome,
        includeEdgeMidpoints: Boolean
    )
    fun renderHandleCircle(canvas: Canvas, centerX: Float, centerY: Float, chrome: ResolvedHandleChrome)
    fun cleanup()
}
```

**핸들 시각 규격의 소유**: 색만 이 클래스가 고정하고, 크기는 전부 `chrome` 이 실어 온다 — 이 클래스는 크기 상수를 보유하지 않는다.

| 항목 | 값 | 소유 |
|------|-----|------|
| 채우기 | 흰색 (`Color.WHITE`) | `HandleRenderer` 필드 고정 |
| 테두리 색 | 파란색 (`#0000FF`, 테마 무관) | element 선택 chrome 색 상수 `ElementChromeColors.CHROME_ARGB`(올가미 선 · 밝은 테마의 경계 막힘 하이라이트와 공용) — `HandleRenderer` 의 Paint 가 그 값을 쓴다 |
| 핸들 원 반지름 | 8 dp | 화면 dp 규격 — `chrome.handleRadiusPx` (배율 역보정된 content px) |
| 핸들 원 테두리 두께 | 2 dp | 화면 dp 규격 — `chrome.handleStrokeWidthPx` |
| 선택 bounding box 테두리 두께 | 1.5 dp | 화면 dp 규격 — `chrome.boundsBorderStrokeWidthPx` |
| 회전 핸들 오프셋 | 40 dp | 화면 dp 규격 — `chrome.rotationHandleOffsetEmu` (page-local EMU 로 환산된 좌표) |

dp 규격의 단일 원천과 배율 역보정 산식은 [Editor Spec](../editor/editor-spec.md) §27 이 소유한다. Paint 풀링으로 GC 압력을 제거하되, 두께 2 종은 색·style 과 달리 매 호출 `chrome` 값으로 재설정한다 (화면 상수라 호출마다 값이 다를 수 있다). ShapeRendererImpl + ImageRendererImpl이 동일 인스턴스 패턴으로 사용. 핸들 원 하나(흰 채우기 + 파란 테두리)는 `renderHandleCircle` 이 그리고 선택 핸들 루프(변 중점은 `includeEdgeMidpoints` 일 때)와 crop 미리보기의 회전 핸들이 함께 쓴다 — 두 화면의 회전 핸들 모양 · 크기가 같다.

코드 대응: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/HandleRenderer.kt:HandleRenderer` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/HandleRenderer.kt:renderHandleCircle`

#### LinePaintConfigurator [목표 설계]

**패키지**: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/`

**책임**: `LineStyle` -> `Paint` 변환 SSoT — Shape 외곽선 (ShapeRendererImpl 위임) 과 Image 테두리 (ImageRendererImpl `borderPaint`) 가 동일 `LineStyle` 입력에 대해 동일 Paint 구성을 얻습니다.

```kotlin
object LinePaintConfigurator {
    fun configure(paint: Paint, lineStyle: LineStyle, dpi: Float)
    fun dashIntervals(dashPattern: LineDash, strokeWidthPx: Float): FloatArray?
}
```

`paint.style` / `paint.isAntiAlias` 는 설정하지 않습니다 (호출측 소유 — 풀링 Paint 가 STROKE + antiAlias 고정 초기화). 변환 규약 (color / pt -> px 두께 / cap·join 매핑 / dash 산식) 의 단일 정의는 [Renderer Spec](../renderer/renderer-spec.md) §5.6 입니다.

코드 대응: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/LinePaintConfigurator.kt:LinePaintConfigurator`

---

## 6. 좌표계 및 단위 체계 [목표 설계]

### 6.1 Page-local EMU bounds [목표 설계]

모든 `ImageElement.bounds`는 owner page 의 Page-local EMU 좌표계로 표현된다 ([ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md)). Page 좌상단이 `(0, 0)`. crop 적용 시 `bounds` 는 잘린 부분영역(crop rect)을 표현한다 (§2.4).

- `RectEMU` 의 좌표 타입: `Long` (A0 페이지 + multi-page 누적 안전)
- EMU 변환 SSoT: `CoordinateSystem.EMU_PER_INCH = 914,400` (ISO/IEC 29500)
- pixel -> EMU: `CoordinateSystem.pixelToEMU(pixel: Float, dpi: Float): Long`
- EMU -> pixel: `CoordinateSystem.emuToPixel(emu: Long, dpi: Float): Float`

### 6.2 Bitmap 스케일링 [목표 설계]

**긴 변 상한 산식의 단일 권위**: `ImageDownscale`(Domain — `domain/image`). 상한 값 · 목표 크기 · 표본 배율의 정본은 그 코드다([ADR-0219](../../Decisions/ADR-0219-이미지긴변상한산식의Domain단일권위와표본정확축소디코드.md)).

- **목표 크기** `targetSize(source, maxDimension = MAX_DIMENSION)` — 상한 이하면 원본 그대로, 넘으면 비율을 지켜 긴 변을 상한 이하로 줄인 크기(두 변 최소 1). 축척을 단정도로 곱한 뒤 버리므로 긴 변이 상한보다 1 작은 원본이 있다 — 산식은 `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt:targetSize` 가 정본이다.
- **표본 배율** `sampleSize(source, target)` — 표본 디코드의 두 변(정수 나눗셈)이 모두 목표 이상으로 남는 가장 큰 2 의 거듭제곱. 표본으로 읽은 뒤 목표 크기로 정확히 줄이므로, 표본만으로 상한을 맞출 때처럼 상한을 겨우 넘는 이미지가 절반 근처까지 떨어지지 않는다.

| 적용 위치 | 동작 |
|----------|------|
| `ImageViewModel.prepareImagePlacement` | 삽입 시점: 받아들인 원본의 목표 픽셀 크기로 원본 크기(EMU)를 정한다 |
| `BitmapImageIntake` | 삽입 시점: `MediaFormat` 밖 형식을 다시 부호화할 때 목표 크기로 디코드한다 |
| `ImageBitmapCache.get` | 렌더링 시점(편집 · PDF · 썸네일 공통): 표본 디코드 뒤 목표 크기로 정확히 축소 |

같은 원본이면 삽입 시점의 목표 픽셀 크기와 렌더링 시점 비트맵의 픽셀 크기가 같다 — 다시 부호화한 원본도 이미 목표 크기 안이라 두 시점이 같은 값을 낸다. crop 은 source 분율이라(§2.4) 디코드 크기가 바뀌어도 같은 영역을 가리킨다 — 렌더의 source 배치 행렬이 실제 비트맵 크기를 쓴다(§5.2.1).

### 6.3 ElementTransform 적용 순서 [목표 설계]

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

## 7. DI Configuration [목표 설계]

```mermaid
graph LR
    subgraph "DataModule (single)"
        DDS["TypenDocumentSerializer<br/>(imageLodEncoder — 2.x 읽기의 이미지 LOD)"]
    end

    subgraph "PresentationModule (single)"
        BLE_S["ImageLodEncoder<br/>(single → BitmapImageLodEncoder)"]
        BII_S["ImageIntake<br/>(single → BitmapImageIntake)"]
    end

    subgraph "ViewModelModule (factory / single / scoped)"
        IE_F["ImageEngine<br/>(factory → ImageEngineImpl)"]
        IBC_S["ImageBitmapCache<br/>(singleton)"]
        IVM_VM["ImageViewModel<br/>(viewModel: IE + EVM + CR + ImageIntake + ImageLodEncoder)"]
    end

    subgraph "EditorDependencies (scoped)"
        ED["EditorDependencies"]
        RSA["RenderStackAssembler.assemble<br/>(ImageRendererImpl 생성: IBC)"]
    end

    IE_F --> IVM_VM
    BLE_S --> IVM_VM
    BII_S --> IVM_VM
    BLE_S --> DDS
    IBC_S --> RSA
    RSA --> ED
    IBC_S --> ED
```

**등록 상세**:

| 클래스 | DI Scope | Module | 비고 |
|--------|----------|--------|------|
| `ImageEngine` | `factory` | ViewModelModule | `ImageEngineImpl()` (stateless, builder-only) |
| `ImageBitmapCache` | `single` | ViewModelModule | process 전역 1 인스턴스 |
| `ImageRendererImpl` | DI 정의 없음 | — | 렌더 스택 조립 함수(`RenderStackAssembler` — PresentationModule single)가 스택마다 만든다. 편집 화면은 앱 수명 `ImageBitmapCache` 를 넘기고(`assemble`), PDF · 썸네일은 호출마다 새 캐시(`assembleIsolated`). dpi 는 렌더 시점의 매체 문맥에서 읽는다 |
| `ImageViewModel` | `viewModel` | ViewModelModule | `parametersOf(editorViewModel)`, `imageIntake = get()`, `imageLodEncoder = get()`, `logger = get()` |
| `ImageIntake` | `single` | PresentationModule | `BitmapImageIntake()` — 상태가 없다 |
| `ImageLodEncoder` | `single` | PresentationModule | `BitmapImageLodEncoder()` — 직렬화기(DataModule)와 `ImageViewModel` 이 같은 인스턴스를 받는다 |
| `EditorDependencies` | `scoped` | ViewModelModule | 조립 산출의 `imageRenderer`(파이프라인 안과 같은 인스턴스)와 `screenOriginalBitmaps`(이미지 렌더러가 쓰는 `ImageBitmapCache` 와 같은 인스턴스) 포함. `ImageEngine` 은 담지 않는다 — `ImageViewModel` 이 DI 에서 따로 받는다 |

---

## 8. 관련 Spec [위임]

| Spec | 관련 영역 |
|------|----------|
| [Domain Model Spec](../domain-model/domain-model-spec.md) | PageElement sealed hierarchy, ImageElement / ImageStyle / ImageCrop 정의 (§3.9.3 / §5.8), 겹침 층 · 합성 순서 · 순서 연산 (§3.9) |
| [.typen 형식 Spec](../file-format/file-format-spec.md) | media/ 파트 구조, referenceKey 명명 규칙, ImageElement style wire 형상 (§6.6.4) |
| [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) | hitTestOverlay |
| [Renderer Spec](../renderer/renderer-spec.md) | ImageRenderer sub-renderer 정의, 테두리 시각화, LinePaintConfigurator 공유 유틸, owner 페이지 원점 계약 (§18) |
| [Shape Spec](../shape/shape-spec.md) | LineStyle / LineDash 타입 정의 (ImageStyle.border 재사용), ElementTransformMode 공유 |
| [Editor Spec](../editor/editor-spec.md) | 명령 dispatch 계약 (§11), Image 선택 중 insert 탭 스타일 라우팅 (§11.5), element 순서 조정 (§28) |

---

## 9. 모듈 용어 [계약]

| 용어 | 정의 |
|---|---|
| referenceKey | `.typen` media/ 파트 entry key(`media/img-{uuid}.{ext}`) — 이미지 원본 키의 `raw`. wire 의 이미지 element 가 싣는 참조 문자열 (§3.2) |
| 이미지 원본 · 이미지 LOD | 이미지의 원본 인코딩 바이트(`MediaBody` — 본문 저장소가 원본 키로 쥔다)와 그로부터 만든 저용량 상세판(`ImageLod` — element 가 가진다) (§13) |
| crop rect | 잘라 보이는 사각형 — 이미지 element 의 `bounds`(element 로컬 page-local EMU, element 변환 적용 전). 선택 · 리사이즈 · 회전 핸들과 변환 pivot 이 이것을 기준으로 한다 (§2.3 · §2.4) |
| source rect | 이미지 원본 전체가 놓인 사각형 — crop rect 와 crop 평행사변형에서 구하는 배치(`SourcePlacement` — source 분율 → element 로컬 EMU affine). crop rect 가 source 에 대해 돌았으면(자르기 모드 회전) element 로컬에서 기운 사각형, 그 뒤 한 축 리사이즈를 거쳤으면 평행사변형이다. "원본" 은 이미지 원본 바이트만 가리킨다 (§2.4 · §5.1) |
| source 분율 | source rect 를 0..1 로 정규화한 좌표 — 소스 비트맵 픽셀 해상도와 무관하다 (§2.4) |
| crop 평행사변형 | crop rect 의 세 꼭짓점(TL · TR · BL)을 source 분율 공간에 옮긴 값 — `ImageCrop`(네 값 + 오프셋 둘). 덮임 = 네 꼭짓점이 `[0, 1]²` 안 (§2.4) |
| crop 마크 | crop 모드에서 crop rect 의 꼭짓점 4 · 변 중점 4 에 그리는 조정 핸들(꼭짓점 L 자 · 변 막대)과 그 뒤 흰 반투명 원 (§5.1) |
| 두 단계 dim | crop 미리보기의 dim — source rect 밖 2단계, source 안 · crop rect 밖 1단계. 단계 정의의 정본은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §7.4 (§5.1) |
| `ImageInsertMode` | 이미지 *삽입* 라이프사이클 전용 3상태(IDLE/INSERTING/PLACING) — 조작 상태(`ElementTransformMode`)와 분리 보유 (§4.2) |
| 배치 모드 | 이미지를 고른 뒤 놓을 위치를 누르기를 기다리는 모드 — 권위는 대기 이미지(`pendingPlacement` non-null) (§12) |
| 대기 이미지 | 골랐지만 아직 문서에 넣지 않은 이미지 — 원본 키 · LOD · MIME 과 원본 크기를 보관한다(`PendingImagePlacement`) (§4.3) |
| 원본 크기 | 이미지 픽셀 크기를 고정 96 dpi 로 EMU 환산한 원점 사각형 — `ImagePlacement.naturalSize` (§12.2). 픽셀 크기는 긴 변 상한 안의 목표 크기다. 기기 · 표시 크기 설정과 무관하다 |
| 수용 | 고른 이미지 바이트를 `.typen` 이 담는 원본(`MediaFormat` 셋 중 하나)으로 받아들이는 일 — 바이트 판별, 셋 밖이면 다시 부호화 (`ImageIntake`, §3.2) |
| 목표 크기 | 원본 픽셀 크기를 긴 변 상한 안으로 비례 축소한 픽셀 크기 — 삽입 배치와 비트맵 디코드가 같은 값을 쓴다(`ImageDownscale.targetSize`) (§6.2) |
| 표본 배율 | 비트맵을 2 의 거듭제곱 간격으로 먼저 읽는 배율 — 두 변이 목표 크기 이상으로 남는 가장 큰 값(`ImageDownscale.sampleSize`) (§6.2) |
| 고스트 | 배치 모드에서 누르고 있는 동안 보이는, 지금 놓으면 들어갈 이미지의 반투명 미리보기 — 확정과 같은 산식으로 만든다(`PlacementGhost`) (§12.4) |
| `ElementTransformMode` | Image/Shape 공통 조작 상태 머신(IDLE/SELECTED/MOVING/RESIZING/ROTATING/CROPPING) — [Shape Spec](../shape/shape-spec.md) 과 공유. `CROPPING` 은 Image 전용 (§4.2) |
| owner 페이지 원점 | 선택 element 가 귀속된 page 의 페이지 원점 — 그 page 좌상단의 content-pixel 위치(가로 · 세로 2 차원. 주축은 앞 page 주축 길이와 그 사이 페이지 간격의 누적, 교차축은 문서 최대 교차축 길이 중심축 정렬이라 교차축이 가장 긴 page 는 0 — 상하 배열이면 가로가 최대 폭 중심축 정렬, 세로가 앞 page 높이와 간격의 누적) — 계약 정본은 [Renderer Spec](../renderer/renderer-spec.md) §18 (§5.4) |

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/ImageLod.kt:ImageLod` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt:ImageCrop` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/ImageCropGeometry.kt:ImageCropGeometry` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/SourcePlacement.kt:SourcePlacement` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:ImageInsertMode` · `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformMode.kt:ElementTransformMode` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:PendingImagePlacement` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:PlacementGhost` · `app/src/main/java/com/starpiece/typen/domain/image/ImagePlacement.kt:naturalSize` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt:targetSize` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt:sampleSize`

## 10. 관련 ADR [위임]

| ADR | 관계 |
|---|---|
| [ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md) | 직접 — `ImageElement.bounds` 가 owner PermanentPage 의 page-local EMU 좌표계를 사용하는 근거 (§6.1) |
| [ADR-0037](../../Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약.md) | 부분 대체됨 — 이 결정의 이미지 삽입 적용분(삽입 대상을 dispatch 시점에 커서 표시 페이지로 도메인이 해상)은 [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) 가 대체한다. 삽입 대상은 사용자가 누른 페이지이며 커서에서 해상하지 않는다(§12.1) |
| [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) | 직접 — §12 배치 모드(누른 곳에 넣기 · 고스트 · 안내 배너 · 페이지 바깥 dim · 페이지 밖 누르기 무시 · 삽입 직후 선택), §4.2 · §4.3 배치 모드 상태의 ViewModel 소유, §4.4 배치 API, 삽입 대상을 호출자가 공급하는 계약의 근거. 5항 중 스타일러스 · 지우개 입력으로 끄는 경우의 두 번째 손가락 처분은 [ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) 로 부분 대체 |
| [ADR-0166](../../Decisions/ADR-0166-이미지기본크기의본문영역맞춤축소.md) | 직접 (부분 대체 — ADR-0269) — §12.2 원본 크기가 본문 영역보다 크면 비율을 유지해 줄이고 작으면 그대로 두는 맞춤 규칙의 근거. 맞춤 한도 아래 이미지의 기기 dpi 의존을 남긴 항은 ADR-0269 가 닫는다 |
| [ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) | 적용 — §12.1 고스트 끌기가 문서 밖(문서 주축 범위 밖)에서 가까운 끝 페이지로 이어지고 벗어난 축만 페이지 변에 붙는 규칙의 근거(element 조작과 같은 규칙) |
| [ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) | 적용 — §12.1 배치 끌기 중 시스템 터치 취소가 확정이 아니라 고스트만 거두는 처분(배치 모드 유지)의 근거 |
| [ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) | 적용 · 부분 대체 — §12.1 배치 끌기 중 두 손가락 판정이 세는 손가락(Touch) 수의 근거: 마우스로 끄는 중 손가락 하나는 끌기를 끊지 않고, 스타일러스 · 지우개 입력으로 끄는 동안은 손가락을 세지 않는다. [ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) 5항(끄는 중 두 번째 손가락 처분)의 스타일러스 · 지우개 입력 끌기 부분을 부분 대체 |
| [ADR-0070](../../Decisions/ADR-0070-선택하이라이트렌더의전용레이어귀속과화면엔진세대결속.md) | 간접 — 텍스트 선택 하이라이트 레이어에 배정된 Z 슬롯(`SelectionLayer` Z=2.8)이 §5.4 ImageLayer 의 Z-Index 행에 반영되는 근거. `ImageLayer` 자체의 Z 값(2.7f)·책임·좌표 계약은 이 결정으로 바뀌지 않는다 |
| [ADR-0128](../../Decisions/ADR-0128-element선택chrome의화면dp고정과핸들겹침최근접판정.md) | 직접 — §5.1 두 메서드의 chrome 인자, §5.2.3 핸들 시각의 dp 규격, §5.4 `scaleProvider` 필수 인자, §5.5 `HandleRenderer` 의 크기 상수 소멸의 결정 근거. 이미지 선택 chrome 과 crop 마커의 크기 규격이 content px 상수에서 화면 dp 원천으로 옮겨졌고, 핸들 겹침 판정이 최근접으로 바뀌었다. 규격 정본은 [Editor Spec](../editor/editor-spec.md) §27 이며 [ADR-0114](../../Decisions/ADR-0114-텍스트선택핸들드래그확장모델과드래그중메뉴프레임게이트.md) 의 **부분 확장** (대체 아님) 이다. `ImageElement` 모델 · 좌표 계약 · crop 산식은 이 결정으로 바뀌지 않는다 |
| [ADR-0132](../../Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화.md) | 직접 — §2.1 · §2.2 의 `buildImage` 가 `zOrder` 를 도형·이미지 겹침 층 값으로 고정 배정하고 `zOrder` 인자를 두지 않는 근거, §2.3 의 `zOrder` 의미와 `withZOrder`, §4.4 `reorderSelectedImage` 가 이미지를 도형·이미지 층 안에서만 옮기는 근거 — 이미지는 손글씨 위로 올라가지 않는다. 조작 중(이동 · crop 세션 등)에는 선택 이미지 본체를 §5.4 `ImageLayer` 가 합성 캔버스 위 layer 에 그리므로 그동안만 손글씨 위로 보이고 조작을 마치면 손글씨 아래로 돌아가는데, 합성 분할을 두지 않고 이 표시를 받아들인 것도 이 결정의 귀결이다. `ImageElement` 의 필드 · 좌표 계약 · crop 산식 · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0133](../../Decisions/ADR-0133-첫선택hit의합성역순과선택가능후보한정.md) | 직접 — §4.4 hit test 의 계약: `hitTestOverlay` 가 합성 순서의 역순으로 훑고, `ElementControllerSet.resolve` 가 "조작 controller 를 가진 종류이면서 선택 중이 아닌 element" 를 기본값 없는 후보 술어로 넘겨 손글씨가 그 아래 이미지의 첫 선택을 가리지 않는다는 규정의 결정 근거. 이미 선택된 element 의 재-grab 우선([ADR-0122](../../Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정.md))은 이 결정으로 바뀌지 않는다 |
| [ADR-0145](../../Decisions/ADR-0145-폭이다른페이지의가로중심축정렬과페이지원점2D단일권위.md) | 직접 — §5.4 `ImageLayer` 가 owner 페이지 원점을 가로 · 세로 2 차원 값 하나(`ownerPageOriginContentPx`)로 받아 단일 `translate` 로 주입하는 근거와, §4.3 `imageEphemeralOwnerPageId` 의 cross-page 재귀속이 두 page 원점의 가로 · 세로 차를 함께 누적해 좌표계를 옮기는 근거(재귀속의 판정 기준과 전환 뒤 절대 위치 보존은 [ADR-0162](../../Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) 가 부분 대체) — 폭이 다른 page 는 Editor 화면에서 문서 최대 폭 중심축에 가로 중앙 정렬되므로 원점의 가로 성분이 0 이 아닐 수 있다. 이 결정은 상하 배열의 규칙이고, 좌우 배열은 그 거울(최대 높이 중심축 세로 정렬 — 원점의 세로 성분이 0 이 아닐 수 있다)이라 두 성분을 함께 쓰는 위 두 근거가 배열과 무관하게 성립한다([ADR-0200](../../Decisions/ADR-0200-페이지배열축의선택과영속과전환.md)). 원점의 산출 규약과 배치 기하의 정본은 [Renderer Spec](../renderer/renderer-spec.md) §18 · §21 이다. `ImageElement.bounds` 의 owner page-local 절대 EMU 좌표계([ADR-0010](../../Decisions/ADR-0010-element좌표owner페이지로컬EMU.md)) · crop 산식 · 매체(PDF · 썸네일) 출력 · wire 형상은 이 결정으로 바뀌지 않는다 |
| [ADR-0162](../../Decisions/ADR-0162-도형이미지배치경계의owner페이지사각형한정과포인터기준페이지전환.md) | 직접 — §4.4 "페이지 경계" 항 · `commitImageCrop` 의 커밋 평행 이동 · §2.4 편집 행의 crop rect 정지와 §4.3 `imageEphemeralOwnerPageId` 의 포인터 기준 재귀속 · 새 page 안 clamp 의 근거. 규칙의 정본은 [Editor Spec](../editor/editor-spec.md) §30 |
| [ADR-0163](../../Decisions/ADR-0163-용지변경시도형이미지페이지안밀어넣기와손글씨로드무보정.md) | 직접 — §2.3 `translated` 가 용지 변경의 페이지 안 밀어 넣기와 조작 중 이동의 공통 산출점인 근거 |
| [ADR-0169](../../Decisions/ADR-0169-리사이즈crop벽따라미끄러짐의축기준1D풀이와튐없음보장.md) | 직접 — §4.4 "페이지 경계" 항의 꼭짓점 리사이즈 · crop 마크가 벽 쪽으로 미는 성분만 멈추고 벽을 따라 미끄러지는 규칙의 근거([ADR-0167](../../Decisions/ADR-0167-리사이즈crop벽따라미끄러짐과허용영역2D투영.md) 을 대체). 규칙의 정본은 [Editor Spec](../editor/editor-spec.md) §30.3 |
| [ADR-0171](../../Decisions/ADR-0171-crop벽따라미끄러짐의단일규칙적용과원본끝포화의창산식소유.md) | 직접 — §4.4 "페이지 경계" 항의 crop 마크가 리사이즈와 같은 규칙 하나로 풀리고 source 끝 포화는 crop rect 산식(`ImageCropGeometry.adjustCropRect`)이 맡는 근거. crop rect 가 source 에 대해 돈 crop 의 포화(기운 변 위 가장 가까운 자리)는 같은 산식의 연장이다([ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md)) |
| [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 직접 (부분 대체 — ADR-0215) — §2.5 · §2.6 · §3.1 의 폐지(앱 수명 바이트 저장소 없음 · 도달성 해제), §3.2 쓰기의 같은 참조 키 다른 바이트 거부, §12.3 배치 취소의 즉시 회수가 유지된 항의 근거 |
| [ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md) | 직접 — §2.3 · §13 이미지 element 가 원본 바이트 대신 원본 키와 LOD 를 갖고 원본은 본문 저장소가 쥐는 형태, §5.3 캐시 hit 의 정체성 단위가 원본 키라는 근거 |
| [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) | 직접 — §5.2 렌더가 원본이 없을 때 화면에서만 LOD 를 그리고 PDF · 썸네일은 원본으로만 그리는 근거 — 화면의 "원본이 없을 때만 LOD" 문면은 ADR-0247 이 부분 대체 |
| [ADR-0220](../../Decisions/ADR-0220-LOD는원본이생기는순간만든다.md) | 직접 — §4.4 배치 준비 · §3.2 읽기가 이미지 LOD 를 원본이 생기는 순간 만드는 근거 |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 직접 — §5.1 · §5.2 렌더러가 원본 출처를 주입받지 않고 렌더 문맥(`RenderMediaContext.bodies`)에서 읽는 근거 |
| [ADR-0222](../../Decisions/ADR-0222-획본문LOD의이진부호와무압축항목.md) | 직접 — 3.0 이 이미지 원본 · LOD 를 무압축(STORED) 항목으로 담고 `document.json` 에 LOD 크기를 싣는 근거 |
| [ADR-0204](../../Decisions/ADR-0204-렌더파이프라인전역캐시무효화진입점의폐지.md) | 직접 (적용 형태 2항 부분 대체 — ADR-0230) — §5.3 비트맵 캐시가 상한 LRU · 같은 키 다른 원본 교체로 항목을 바꾸고 렌더 파이프라인이 캐시를 무효화하지 않는 근거. 편집 세션 해제의 비우기는 ADR-0230 · ADR-0249(지금 세션의 해제에서만 전부) |
| [ADR-0230](../../Decisions/ADR-0230-편집비트맵캐시는편집세션해제때비운다.md) | 직접 (적용 형태 1 · 2항 부분 대체 — ADR-0249) — §5.3 캐시 정책 "비우는 경로" · "인스턴스 수명" — 편집 스택의 캐시를 편집 ViewModel 해제 때 비우고, 그 호출자가 편집 ViewModel 정의(DI)의 해제 등록 하나이며 Activity 재생성은 비우지 않는 근거 |
| [ADR-0249](../../Decisions/ADR-0249-편집이미지비트맵캐시는지금편집세션의해제에서만전부비운다.md) | 직접 — §2.7 `begin` · `release` 행과 세션 인자, §5.2.1 Bitmap 해석의 세션 표지, §5.3 "비우는 경로" · 화면 원본 디코드 2 ~ 4 단계(요청의 세션 표지 · 해제한 세션 요청의 결과 버림) · "스레드" · "인스턴스 수명" — 지금 편집 세션의 해제에서만 전부 비우고, 다음 세션이 시작한 뒤 온 앞 세션의 해제는 그 세션 요청과 LRU 만 놓는 근거 |
| [ADR-0168](../../Decisions/ADR-0168-배치판정입력의잉크경계와선폭반영.md) | 직접 — §2.3 `inkOutsetEmu`(테두리 잉크 돌출량), §4.4 "페이지 경계" 항의 판정 입력(잉크 경계), `updateSelectedImageStyle` · `commitImageCrop` 커밋의 페이지 안 평행 이동 근거 |
| [ADR-0219](../../Decisions/ADR-0219-이미지긴변상한산식의Domain단일권위와표본정확축소디코드.md) | 직접 — §5.3 · §6.2 의 표본 + 정확 축소 디코드와 §2.7 · §11 의 긴 변 상한 산식 단일 권위(`ImageDownscale`)의 근거. 적용 형태 4항(메모리 부족은 대체 표시)은 PDF · 썸네일 매체에 한해 ADR-0239 가, 편집 화면 원본 디코드 몫은 ADR-0247 이(LOD 유지) 부분 대체 |
| [ADR-0238](../../Decisions/ADR-0238-렌더파이프라인은문서만그리고화면표시효과는형제레이어가그린다.md) | 직접 — §5.2.2 디코딩 불가 원본의 대체 표시가 문서 렌더(모든 매체)에 든다는 귀속의 근거 |
| [ADR-0308](../../Decisions/ADR-0308-element조작이페이지벽에막히면막힌변의접촉구간을파랑네온으로잠깐밝힌다.md) | 직접 — §4.3 `imageBoundaryBlock`(이미지 조작의 막힘 상태)과 테두리 색 상수의 공용 — 밝은 테마의 하이라이트만(§5.5 `HandleRenderer` 핸들 규격 표). 표시 규칙의 정본은 [Editor Spec](../editor/editor-spec.md) §39 |
| [ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) | 직접 — §2.7 표의 `get` · `getLod` 메모리 부족 예외, §5.2.1 의 매체별 메모리 부족 처분, §5.2.2 의 대체 표시 귀속, §5.3 7 단계의 근거. ADR-0219 적용 형태 4항을 PDF · 썸네일 매체에 한해 부분 대체. 적용 형태 2항의 편집 화면 원본 디코드 몫은 ADR-0247 이 부분 대체(LOD 유지) |
| [ADR-0247](../../Decisions/ADR-0247-편집화면원본이미지비트맵은그리기밖에서디코드하고준비전에는LOD를그린다.md) | 직접 — §2.7 표의 `screenOriginal` · `ScreenOriginalBitmaps`, §5.2.1 화면 이미지의 원본 · LOD 선택(원본 비트맵 준비 여부) · 화면 원본 디코드 메모리 부족은 LOD 유지, §5.2.2 대체 표시의 화면 손상 확정, §5.3 화면 원본 디코드 작업자 · 보존 범위 · 실패 기억 · 세대 — ADR-0217 LOD 표시 문면 · ADR-0219 4항 · ADR-0239 2항의 편집 화면 몫을 부분 대체 |
| [ADR-0269](../../Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md) | 직접 — §12.2 1항 · §9 원본 크기의 고정 96 dpi 환산(`NATURAL_SIZE_DPI`), §4.1 생성자에 화면 dpi 가 없는 근거 |
| [ADR-0270](../../Decisions/ADR-0270-삽입이미지의원본형식은PNGJPEGWebP로닫고바이트로판별하며그밖형식은다시부호화한다.md) | 직접 — §3.2 담는 형식 · 이름, §2.7 `ImageIntake` · `BitmapImageIntake`(바이트 판별 · 다시 부호화 · 해상도 상한 · 대상 형식 규칙), §4.4 준비의 LOD 디코드 불가 거부 |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 직접 — §5.1 `renderHandles` 의 매체 문맥 인자, §5.2 생성 인자 없는 `ImageRendererImpl` 과 테두리 두께 환산의 dpi, §7 DI 등록 — 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 직접 — 이미지 ViewModel 이 로깅 포트를 생성자로 받고, 이미지 비트맵 캐시 · 다운스케일 디코더 · 이미지 수용 · LOD 부호화기가 Android 구현 객체를 직접 부르는 근거(§2.8 · §7) |
| [ADR-0321](../../Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 직접 — 이미지 비트맵 캐시 · 다운스케일 디코더 · 이미지 수용 · LOD 부호화기가 Android 구현 객체를 직접 부르는 것(§2.8 · §7)은 함수를 가진 `object` 를 직접 쓰지 않는 규칙을 어기는 지금의 상태이고 구조 검사의 예외 목록에 있다 |
| [ADR-0274](../../Decisions/ADR-0274-도형이미지회전은화면상각도를90도배수에자석형으로붙이고Shift와설정으로끈다.md) | 직접 — §4.4 "이동 / 크기 조절 / 회전" 의 회전 값 지정(grab 시점 element 에서 다시 계산한 회전) · 같은 각도로 돌아와 놓은 회전의 커밋 생략 · 이미지 고유 축 0 의 근거, §4.4 "crop 세션 안 조작" 의 crop rect 회전 스냅이 같은 자석형 규칙을 이미지 축(이미지 위 변의 화면 각도)에 쓰는 근거. 회전 스냅 규칙의 정본은 [Editor Spec](../editor/editor-spec.md) §34 |
| [ADR-0276](../../Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다.md) | 직접 — §4.2 `CROPPING` 자기 전이, §4.3 `cropRotationDrag`, §4.4 "crop 세션 안 조작"(crop rect 회전 · 이미지 화면 고정 · 이미지 축 스냅 · grab 크기 상한 맞춤 · 회전 핸들 자리 · 놓는 순간 페이지 안 · crop rect 이동 · crop rect 밖 down · 자르기 중 길게 누르기 · 재진입 무동작 · 세션 Undo 1회), §5.1 · §5.4 회전 핸들 그리기의 근거 |
| [ADR-0277](../../Decisions/ADR-0277-이미지crop은source분율공간의평행사변형으로표현하고형식을40으로올리며committed렌더를한경로로둔다.md) | 직접 — §2.4 `ImageCrop` 평행사변형 표현 · 덮임 계약 · 접기, §5.2.1 committed 렌더 한 경로(clip · 행렬 · 바깥 반올림 부분 비트맵), §4.4 크기 조절 핸들 집합(기운 crop 은 꼭짓점만), §9 crop rect · source rect · crop 평행사변형 용어의 근거. 형식 4.0 은 [.typen 형식 Spec](../file-format/file-format-spec.md) 소관 |
| [ADR-0278](../../Decisions/ADR-0278-화면dim은테마scrim에두단계농도를씌운정의하나와구멍뚫기그리기하나로둔다.md) | 직접 — §5.1 · §5.4 crop 미리보기 두 단계 dim, §12.4 배치 dim 이 화면 dim 정의 하나(단계 · 구멍 뚫기 그리기)를 쓰는 근거. 정의의 정본은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §7.4 |
| [ADR-0310](../../Decisions/ADR-0310-편집화면의이웃페이지사이에간격을두고간격안포인터는가까운페이지의사각형밖으로처분한다.md) | 직접 — §12.1 배치 누르기의 페이지 간격(페이지 밖 누르기) · 고스트 끌기 band 의 간격 중간점, §12.4 배치 dim 이 간격을 덮음, §4.3 `imageEphemeralOwnerPageId` 의 band, §5.4 owner 페이지 원점의 간격 누적의 근거 |

## 11. 관련 코드 위치 [계약]

| 코드 위치 | 역할 |
|---|---|
| `app/src/main/java/com/starpiece/typen/domain/image/ImageEngine.kt` | 이미지 빌더 엔진 interface (§2.1) |
| `app/src/main/java/com/starpiece/typen/domain/image/ImageEngineImpl.kt` | `ImageEngine` 표준 구현 (§2.2) |
| `app/src/main/java/com/starpiece/typen/domain/image/ImagePlacement.kt` | 원본 크기 환산 · 삽입 사각형 배치 산식 (§12.2) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageDownscale.kt` | 긴 변 상한 산식 — 목표 크기 · 표본 배율 · `PixelSize` (§6.2) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/ImageIntake.kt` | 수용 포트 `ImageIntake` · `AcceptedImage` (§2.7 · §3.2) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/MediaFormat.kt` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/format/TypenMedia.kt` | `.typen` 이미지 형식 집합 · media 항목 이름 규칙 (§3.2 — 정본은 [.typen 형식 Spec](../file-format/file-format-spec.md) §7) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/ImageElement.kt` | `PageElement` sealed 자식, immutable element 모델 (§2.3) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/ImageStyle.kt` | `ImageStyle` / `ImageCrop` — 테두리 + crop 스타일 모델 (§2.4) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/MediaBytes.kt` | 읽기 전용 원본 바이트 `MediaBytes` (§13) |
| `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/` | 원본 키 · 원본 · 이미지 LOD · LOD 인코더 포트 · 조회 / 고정 포트 ([Domain Model Spec](../domain-model/domain-model-spec.md) §12 정본) |
| `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt` | 이미지 element 의 `document.json` 형상 — 3.0(참조 키 · LOD 크기, LOD 항목 읽기) · 2.x 읽기(media 항목 바이트 고정 · 이미지 LOD 생성) (§13) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/lod/BitmapImageLodEncoder.kt` | 이미지 LOD 인코더 구현 (§13.1) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/intake/BitmapImageIntake.kt` | 수용 포트 구현 — 바이트 판별 · 다시 부호화 (§2.7) |
| `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt` | 배치 모드(준비·고스트·확정·취소) + 스타일 편집 ViewModel + `ImageInsertMode` · `PlacementPrepareResult` · `PendingImagePlacement` · `PlacementGhost` (§4.1~§4.4 · §12) |
| `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformController.kt` | 선택/이동/크기/회전/crop/삭제/순서 조정 공통 조작 SSoT — Shape 와 공유 (§4.2·§4.3·§4.4) |
| `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementTransformMode.kt` | 공통 조작 상태 머신 enum (§4.2) |
| `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ImageElementRebuilder.kt` | Image 전용 변형 geometry 재구성 |
| `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/ImageCropGeometry.kt` | crop geometry 산식 SSoT — source 배치 · 평행사변형 왕복 · crop 마크 · crop rect 이동 · crop rect 회전(이미지 화면 고정 · 이미지 축 · 잡음 접기) · 회전 뒤 맞춤 (§2.4 · §4.4) |
| `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/SourcePlacement.kt` | source rect 배치 affine (§2.4 · §9) |
| `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/crop/CropRotationDrag.kt` | 자르기 모드 회전 핸들 끌기 표시 입력 (§4.3) |
| `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/ConvexRegion.kt` | 반평면 교집합 · 가장 가까운 점 — crop 산식의 제약 투영 (정본 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §21) |
| `app/src/main/java/com/starpiece/typen/application/viewmodel/element/ElementControllerSet.kt` | Shape/Image 공용 hit test 합성 (`resolve`, §4.4) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ImageRenderer.kt` | 이미지 sub-renderer interface (§5.1) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/rendering/ImageRendererImpl.kt` | `ImageRenderer` 표준 구현 — render/renderHandles/renderCropPreview (§5.2) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/DownscaleDecoder.kt` | LRU 캐시 · Bitmap 디코드(표본 + 정확 축소 — LOD 인코더와 공유) (§5.3) |
| `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ImageLayer.kt` | 선택 이미지 핸들 · crop 미리보기 Composable (§5.4) |
| `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ImagePlacementGhostLayer.kt` | 배치 고스트 레이어 — 반투명 오프스크린 안 `ImageRenderer.render` (§12.4) |
| `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ImagePlacementDimLayer.kt` | 페이지 바깥 dim 레이어 — 구멍 뚫기는 `DimOverlay` 위임 (§12.4) |
| `core/ui/src/main/kotlin/com/starpiece/typen/core/ui/theme/Dim.kt` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/DimOverlay.kt` | 화면 dim 단계 · 색 해상 · 구멍 뚫기 그리기 (정본 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §7.4) |
| `core/ui/src/main/kotlin/com/starpiece/typen/core/ui/components/ModeHintBanner.kt` | 배치 모드 안내 배너 — 일시 모드 공용 배너(색상 팔레트 스포이드와 공유)에 배치 문구를 넘긴다 (§12.4) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/CanvasTransformHelper.kt` | Element transform 공유 유틸 (§5.5) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/HandleRenderer.kt` | 편집 핸들 공유 렌더러 — 색만 보유하고 크기는 주입받는다 (§5.5) |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ElementChrome.kt` | 배율 역보정이 끝난 핸들 · crop chrome 값 타입 (§5.1) |
| `app/src/main/java/com/starpiece/typen/presentation/compose/screens/model/ElementHandleMetrics.kt` | element 선택 chrome 의 화면 dp SSoT 와 배율 역보정 해상 함수 — 규격 정본은 [Editor Spec](../editor/editor-spec.md) §27 |
| `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/util/LinePaintConfigurator.kt` | `LineStyle` → `Paint` 변환 SSoT (§5.5) |

## 12. 삽입 배치 규칙 [계약]

이미지 삽입은 **배치 모드**를 거친다 — 사용자가 이미지를 먼저 고르고, 놓을 위치를 나중에 누른다([ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md)). 배치 모드의 권위는 대기 이미지(`ImageViewModel.pendingPlacement` non-null)다.

### 12.1 대상 페이지와 확정 [계약]

- **대상 페이지 = 떼는 순간 고스트가 놓인 페이지**다. 고스트의 페이지는 포인터가 놓인 주축 band(페이지가 이어지는 축의 위치로 고른 페이지 — 주축 · 교차축은 [Overview](../../Overview.md) §5.6)로 정하므로 끌면서 다른 페이지로 옮길 수 있고, 작은 페이지 옆 교차축 회색으로 끌어도 그 줄의 페이지이고, 이웃 페이지 사이 간격으로 끌면 간격 중간점 기준 가까운 페이지다. 끌다가 문서 주축 범위 밖으로 나가면 가까운 끝 페이지(주축 시작 앞 → 첫 페이지, 끝 뒤 → 마지막 페이지 — 상하 배열이면 첫 페이지 위 · 마지막 페이지 아래)로 이어지고 벗어난 축만 페이지 변에 붙는다([ADR-0172](../../Decisions/ADR-0172-문서위아래밖포인터의연속좌표와선택핸들도달성.md) — element 조작과 같은 규칙). 대상은 `AddOverlay.Target.Page` 로 넘어간다([Editor Spec](../editor/editor-spec.md) §5.2).
- **페이지 밖 누르기는 무시**한다 — 문서 밖이나 페이지 옆 교차축 회색 · 이웃 페이지 사이 간격에서 누른 gesture 는 고스트를 만들지 않으며, 안으로 끌어 들어와도 그 gesture 는 배치하지 않는다(떼고 다시 누른다). 배치 모드는 유지된다.
- **확정은 떼는 순간의 현재 문서로 다시 구한다** — 대상 페이지가 그사이 사라졌으면 확정하지 않고 모드를 유지한다. 확정은 `AddOverlay` 한 번(Undo 1 단위)이고, 삽입 직후 새 이미지를 선택한다.
- 포인터 종류(손가락 · 스타일러스 · 지우개 입력 · 마우스)와 손글씨 도구 선택 여부에 관계없이 누른 곳에 배치한다. 배치 모드 중에도 두 손가락으로 pan · zoom 할 수 있다 — 손가락 · 마우스로 끄는 중 두 번째 손가락이 닿으면 고스트만 거두고 viewport 변형으로 넘어간다(배치 모드 유지 — [Gesture Spec](../gesture/gesture-spec.md) §9). 마우스로 끄는 중에는 손가락 하나는 끌기를 끊지 않고 손가락 둘이면 viewport 로 넘어간다. 스타일러스 · 지우개 입력으로 끄는 동안 닿은 손가락은 하나든 둘이든 세지 않는다 — 끌기가 이어져 스타일러스를 뗀 곳에 배치된다([ADR-0207](../../Decisions/ADR-0207-다중포인터판정의Touch포인터수기준.md) — ADR-0165 5항의 이 부분을 부분 대체).
- **끄는 중 시스템 터치 취소**(HOME · 최근 앱 · 시스템 제스처 · 손바닥 거부 등)는 확정이 아니다 — 고스트만 거두고 배치 모드는 유지되며, 다시 누르면 배치한다([ADR-0174](../../Decisions/ADR-0174-시스템터치취소의진행조작비확정과소비표지단일판별.md) · [Gesture Spec](../gesture/gesture-spec.md) §4.3). 떼어야 확정이다.

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:commitPlacement` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt:startPoint` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/input/PlacementInputHandler.kt:movePoint`

### 12.2 삽입 사각형 산식 [계약]

삽입 사각형은 `ImagePlacement.place` 하나로 만든다 — 고스트와 확정이 같은 함수 · 같은 입력을 쓰므로 미리보기와 삽입 결과가 어긋나지 않는다.

1. **원본 크기** — `naturalSize`: 이미지 픽셀 크기를 기기와 무관한 고정 96 dpi(`NATURAL_SIZE_DPI`)로 `CoordinateSystem.pixelToEMU`(Float 곱 뒤 버림) 환산한 원점 사각형 — 픽셀 1 이상이면 축마다 9,525 EMU 이상. 같은 이미지는 어느 기기 · 표시 크기 설정에서 넣어도 같은 크기다([ADR-0269](../../Decisions/ADR-0269-이미지삽입원본크기는기기와무관한고정96dpi로환산한다.md)). 이미지를 고른 시점에 한 번 구해 대기 이미지에 보관한다.
2. **본문 맞춤** — 원본 크기가 맞춤 기준보다 크면 비율을 유지해 줄이고(교차곱으로 제한 축을 골라 그 축을 경계에 정확히 맞추고, 다른 축은 같은 비율로 버림 · 최소 1), 작으면 그대로 둔다(확대하지 않는다 — [ADR-0166](../../Decisions/ADR-0166-이미지기본크기의본문영역맞춤축소.md)). 맞춤 기준은 **대상 페이지 본문 영역 중 페이지 안 부분**이다 — 여백은 합만 페이지보다 작으면 되고 한 변이 음수일 수 있어(그런 여백을 담은 파일) 본문 영역이 페이지 밖으로 나갈 수 있다. 본문 영역이 페이지와 겹치지 않으면 페이지 전체를 기준으로 삼는다.
3. **중심 배치** — 사각형의 중심을 누른(끈) 점에 둔다(정수 나눗셈). 중심점은 페이지 밖(음수 포함)이어도 받는다.
4. **페이지 안으로** — 사각형이 페이지를 벗어나면 `ElementPagePlacement.translationInto`([LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §19.1)만큼 평행 이동한다. 벗어난 축만 움직이고 다른 축은 중심점을 따른다. 맞춤 뒤 사각형은 맞춤 기준(페이지 안)보다 크지 않으므로 **삽입 사각형은 항상 페이지 안에 온전히 들어간다**(여백 위도 허용 — 경계는 페이지 사각형이다). 새 이미지는 테두리 · 회전 · crop 이 없어 사각형이 곧 잉크 경계다. 이 규칙은 도형·이미지의 잉크 경계가 페이지 안이라는 불변식([Domain Model Spec](../domain-model/domain-model-spec.md) §5.2 `I-P6`)의 집행 경로 하나다.

코드 대응: `app/src/main/java/com/starpiece/typen/domain/image/ImagePlacement.kt:ImagePlacement`

### 12.3 취소와 원본 [계약]

- 배치 취소 입력은 안내 배너의 취소 · Back · Esc(하드웨어 키보드) · 도형 도구 선택 · 펜 설정 변경 · 손가락-펜 전환이다. 모두 `ImageViewModel.cancelPlacement` 한 진입점으로 가며 문서를 바꾸지 않는다. 툴바 탭 전환과 끄는 중 시스템 터치 취소(§12.1 — 고스트만 거둠)는 배치를 취소하지 않는다. Back 은 배치만 취소하고 편집 화면을 떠나지 않는다.
- 취소 · 다른 이미지로의 교체 · 편집 화면 이탈(ViewModel 폐기)은 대기 이미지와 고스트를 놓는다 — 문서에 한 번도 들어가지 않은 이미지의 원본 키를 쥔 참조는 이 둘뿐이라, 놓는 즉시 키가 도달 불가능해지고, 본문 저장소는 키가 GC 된 뒤 다음 접근에서 그 원본 항목을 정리한다([ADR-0165](../../Decisions/ADR-0165-이미지삽입의탭배치모드와누른페이지대상.md) 4항의 "즉시 회수" 실현 형태 — [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md)). 확정된 이미지의 원본 키는 문서 값이 쥔다(§13).
- 배치 모드에 들어가면 element 선택을 해제하고 텍스트 선택을 접으며, 도형 그리기 모드였으면 텍스트 입력 모드로 되돌린다. 배치 모드가 끝날 때는 아무것도 하지 않는다(확정 직후 선택 보존). 프로세스가 종료되면 배치 모드는 저절로 끝난다(대기 이미지가 ViewModel 상태).

코드 대응: `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:cancelPlacement`

### 12.4 배치 모드 시각 요소 [계약]

- **안내 배너** — 편집 캔버스 상단 중앙, 내용 크기. 문구 "이미지를 넣을 위치를 누르세요" + 취소 버튼. 배치 모드인 동안만 뜬다. 일시 모드 공용 배너(색상 팔레트 스포이드와 같은 컴포저블)에 배치 문구 · 취소 라벨을 넘겨 그린다.
- **고스트** — 누르고 있는 동안 고스트 페이지 위에, committed 이미지와 같은 이미지 렌더러로 그리되 고스트 사각형 범위의 반투명(0.5) 오프스크린 안에서 그린다. 고스트 element 는 갱신마다 새 id 라 id 를 key 로 쓰지 않는다. 고스트는 끄는 프레임마다 바뀌므로 레이어가 그리기 단계에서 읽는다(편집 캔버스는 고스트 페이지 id 만 구독 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) UI-INV9).
- **페이지 바깥 dim** — 1단계 dim(화면 dim 정의 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §7.4). 이미지를 놓을 수 없는 곳(교차축이 작은 페이지 옆 회색 · 문서 교차축 바깥 · 이웃 페이지 사이 간격 · 문서 주축 범위 밖)을 어둡게 하고, 가시 페이지 사각형 **전체**(여백 포함 — 여백에도 놓을 수 있다)를 뚫는다. 바깥 사각형은 문서 누적 치수 + viewport 여유에서 직접 잡는다(콘텐츠 노드 치수 예산과 무관 — 긴 문서의 주축 끝까지 덮는다). viewport 여유는 배율에 따라 바뀌므로 dim 레이어가 그리기 단계에서 읽는다.
- 레이어 배치(z 순서 · 마운트 조건 · 결선)의 정본은 [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §14 다.

코드 대응: `core/ui/src/main/kotlin/com/starpiece/typen/core/ui/components/ModeHintBanner.kt:ModeHintBanner` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/ImagePlacementGhostLayer.kt:drawPlacementGhost` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/layers/VisiblePageRects.kt:visiblePageRectsContentPx`

---

## 13. 원본 · LOD 와 바이트 수명 [계약]

이미지 원본 바이트는 문서 값 밖, 그 문서의 본문 저장소가 원본 키로 쥔다 — 이미지 element 는 원본 키와 LOD 만 가지며, 원본의 수명은 그 키를 쥔 값의 도달성과 같다([ADR-0215](../../Decisions/ADR-0215-문서원본의문서값밖보유와페이지단위컨테이너형식30.md)). 원본 키 · 원본 · LOD · 저장소의 일반 규칙은 [Domain Model Spec](../domain-model/domain-model-spec.md) §12 가 소유하고, 이 절은 이미지 쪽만 적는다.

### 13.1 원본 · 원본 키 · LOD [계약]

- `MediaBody(bytes)` — 이미지 원본(인코딩 바이트 — 새로 넣는 이미지는 PNG / JPEG / WebP, §3.2). 본문 저장소가 원본 키(`MediaBodyKey`)로 쥔다.
- `MediaBytes` — 읽기 전용 원본 바이트. 생성 때 받은 배열을 복사하지 않고 넘겨받으며(소유권 이전 — 넘긴 쪽은 그 배열을 다시 쓰지 않는다) 배열을 밖으로 내보내지 않는다. 읽기는 `openStream` · `writeTo`, 크기는 `size`, 내용 비교는 `contentEquals` 다. `equals` 를 재정의하지 않는다(정체성).
- 원본 키 — `raw` 가 `.typen` media 항목 이름이다. 같은 컨테이너에서 읽은 같은 참조 키의 element 들은 원본 키 인스턴스 하나(= 원본 하나 · LOD 하나)를 공유한다. `ImageElement.body` 는 기본값이 없다 — 생성 지점이 원본 키를 빠뜨리면 컴파일되지 않는다.
- 이미지 LOD `ImageLod` — `Encoded(bytes, widthPx, heightPx)`(긴 변 `ImageLod.MAX_DIMENSION` 이하, WebP lossy 고정 품질 — 값은 `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/lod/BitmapImageLodEncoder.kt:WEBP_QUALITY`) 또는 `Undecodable`. 인코더 구현은 `BitmapImageLodEncoder` 이고(비트맵 캐시와 같은 디코드 · 축소 산식), 디코드 · 인코딩 실패 · 메모리 부족이면 `Undecodable` 이다 — 그 이미지는 원본이 없거나 원본 비트맵이 준비되기 전에 화면에서 대체 표시로 그려지고 문서는 그대로 열린다. 기기 코덱에 따라 같은 원본의 LOD 바이트가 다를 수 있다.
- 원본 · 키 · LOD 를 만드는 곳은 둘이다: 배치 준비(SAF 로 읽은 바이트 → 수용 포트가 받아들인 원본(§3.2) → LOD 인코딩 → 새 원본 키 → 편집 화면 본문 저장소에 고정 — §4.4)와 컨테이너 읽기(§13.3). 배치 준비는 고른 순간 LOD 가 `Undecodable` 이면 그 이미지를 받아들이지 않는다(키 발급 · 고정 없음) — 컨테이너 읽기는 그런 이미지도 그대로 열어 대체 표시로 그린다.

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/image/MediaBytes.kt:MediaBytes` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/Body.kt:MediaBody` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/ImageLod.kt:ImageLod` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/lod/BitmapImageLodEncoder.kt:BitmapImageLodEncoder` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/ImageElement.kt:ImageElement`

### 13.2 원본 수명 = 원본 키의 도달성 [계약]

앱 수명 동안 이미지 원본을 붙드는 보유자는 없다. 원본은 본문 저장소가 원본 키를 약하게 쥐고 고정하므로, 아래 가운데 하나라도 그 원본 키를 쥔 동안 살아 있고, 아무도 쥐지 않으면 키가 GC 된 뒤 저장소의 다음 접근에서 항목이 정리되어 해제된다(I-BK4).

| 원본 키 보유자 | 범위 |
|---|---|
| 현재 문서 | 편집 세션의 문서 값 |
| Undo/redo 이력 | 편집 엔진의 스냅샷(현재 문서에서 지운 이미지도 Undo 로 되살릴 수 있는 동안) · 되돌림 요청(화면이 소진할 때까지) |
| 진행 중인 저장 | 자동 저장 · 화면 이탈 뒤 앱 수명 스코프의 저장 · 복구 스냅샷 기록이 쥔 문서 값 |
| 저장 뒤 썸네일 · Library 단발 연산 | 저장 · Import 뒤 비동기 썸네일 생성, 이름 변경 · PDF 내보내기 · Import 선검증이 쥔 문서 값. 단발 연산 저장소는 읽은 원본을 남기지 않으므로 그 원본은 그 연산이 페이지를 그리는 동안의 페이지 단위 조회만 쥔다 |
| 배치 모드 | 대기 이미지 · 고스트 (§12.3) |

- 비트맵 캐시는 원본 키를 약한 참조로만 기억한다(§5.3) — 보유자가 아니다.
- 저장 · PDF · 썸네일은 문서와 한 쌍인 원본 조회에서 원본을 찾는다 — 메모리에 없으면 그 열기의 컨테이너에서 읽는다. 편집 화면은 원본을 열 때 올리지 않고 원본 상주 관리자가 보이는 페이지부터 예산 안에서 올린다 — 메모리에 없는 이미지는 화면이 LOD 로 그리고, 저장은 옛 컨테이너 항목을 옮겨 쓴다([Editor Spec](../editor/editor-spec.md) §33). 저장이 파일을 교체하기 전에, 문서는 참조하지 않지만 Undo 이력 등이 아직 쥔 원본은 메모리로 끌어올려 고정한다([Storage Spec](../storage/storage-spec.md) §13.3).

코드 대응: `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/MemoryBodyStore.kt:MemoryBodyStore` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` · `app/src/main/java/com/starpiece/typen/application/viewmodel/ImageViewModel.kt:cancelPlacement`

### 13.3 wire 형상과 직렬화 결선 [계약]

- `ImageElement` 는 kotlinx 직렬화 어노테이션이 없다. Data 의 overlay 직렬화기가 갈래 이름 `"image"` 와 원본 키의 `raw` 를 `referenceKey` 로 쓴다 — wire 3.0 컨테이너(3.x · 4.x)는 여기에 LOD 크기 `lod` 를 더하고 LOD 바이트를 별도 항목에 두며, 4.x 는 `style.crop` 에 오프셋 둘을 더한다([.typen 형식 Spec](../file-format/file-format-spec.md) §6.6.4 · §16). wire 2.x 는 LOD 를 싣지 않는다.
- 3.0 읽기는 참조 키를 읽기 지역 키 표로 원본 키로 바꾸고 media 항목 존재만 확인한다 — 원본 바이트는 세션이 처음 찾을 때 읽는다. 2.x 읽기는 처음 만날 때 media 항목 바이트를 그 읽기의 본문 저장소에 고정하고 이미지 LOD 를 만든다. 어느 쪽이든 항목이 없으면 컨테이너 손상(`CorruptedContainerException`)으로 거부한다. 읽기 결선은 그 컨테이너의 항목 접근 · 키 표를 쥐므로 읽기 호출의 지역 값이다.
- 결선(기본 Json 설정 + overlay contextual)은 직렬화기의 합성 지점 하나(`composeDocumentJson`)가 만든다. 그 결선이 없는 Json 은 Page 를 encode · decode 하지 못한다.
- 쓰기의 원본 출처 · media 항목 형식은 [Storage Spec](../storage/storage-spec.md) §8 이 소유한다.

코드 대응: `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/OverlayWireV3Serializer.kt:OverlayWireV3Serializer` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/OverlayWireSerializer.kt:OverlayWireSerializer` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/TypenDocumentSerializer.kt:composeDocumentJson` · `core/storage/src/main/kotlin/com/starpiece/typen/core/storage/serializer/typen/v3/TypenV3Writer.kt:writeMedia`

---

**문서 종료**
