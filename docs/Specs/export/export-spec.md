# Export Spec

## 메타데이터

| 항목 | 내용 |
|---|---|
| Date | 2026-09-25 |
| Status | Draft |
| Scope | PDF 출력 — PDF 출력 포트의 계약, 내보내기마다 조립하는 격리 렌더 스택과 재-layout 산출 렌더, 페이지 박스 산출, PDF 생성 시퀀스, 스레드 · 실패 · 취소 · 자원 처분, 두 진입점의 입력 의미 |
| Bounded Context | Export (`domain/export` · `presentation/export`) — 문서를 PDF 로 내보내는 단방향 출력. 페이지 합성 순서 · sub-renderer · 매체 파라미터의 의미는 렌더 파이프라인이 소유한다 |
| Related | [Renderer Spec](../renderer/renderer-spec.md), [LayoutEngine Spec](../layout-engine/layout-engine-spec.md), [Domain Model Spec](../domain-model/domain-model-spec.md), [Image Spec](../image/image-spec.md), [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md), [Library Spec](../library/library-spec.md) |

---

## 0. 표기 규약

- 본 문서의 의사코드·타입 표기는 추상 표기이며, 실제 Kotlin 시그니처·문법을 전제하지 않는다. 실 시그니처의 정본은 각 절 코드 대응 앵커가 가리키는 코드다.
- 모든 절 제목(`##` · `###` · `####`)에는 등급을 표기한다. 무표기 절은 금지된다 — 예외는 문서 머리의 메타데이터 표와 본 "§0 표기 규약" 절 자신뿐이다.
  - **[계약]** — 코드와의 일치가 실측 검증된 규범. 코드 대응 앵커 필수. 문서-코드 게이트의 강제 검사 대상이며, 구현·재구현의 근거로 인용할 수 있다.
  - **[목표 설계]** — 설계 의도. 코드와 일치하지 않을 수 있으며, 구현 근거로 인용해서는 안 된다.
  - **[위임]** — 정본을 타 문서로 넘기거나 참조 목록만 담는 절. 자체 규범을 갖지 않는다.
- 절 번호는 개정 간 안정 유지한다. 재배열·번호 재사용 금지, 신설 절은 말미 추가. (코드 KDoc 의 무버전 인용 "export Spec §N" 이 성립하기 위한 전제)
- 규칙 ID 는 접두 `INV-EX` 를 쓰며 본 문서의 이력 전체에서 전역 유일하다 — 폐기된 ID 도 재사용하지 않고, 의미가 바뀌면 새 ID 를 부여한다.
- 타 모듈의 책임을 서술하지 않는다. 책임 분배의 정본은 [Overview](../../Overview.md) §4.2 모듈 표이며, 본 문서는 자기 모듈의 의존 관계를 §2.2 Outbound 로만 표현한다.
- 코드 대응 앵커는 심볼 기반(`{경로.kt:심볼}`)으로 적고 라인 번호는 적지 않는다. 경로는 코드 저장소 루트 기준이다.
- 좌표 공간(page-local EMU · content px)과 래스터 DPI 의 정의 정본은 [Overview](../../Overview.md) §5.1 · §5.6 과 [Renderer Spec](../renderer/renderer-spec.md) §8.5 다.

---

## 1. Purpose 와 경계 [계약]

코드 대응(대표 앵커 — 출력 포트 · 포트 구현): `app/src/main/java/com/starpiece/typen/domain/export/PdfExporter.kt:PdfExporter` · `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:PdfExporterImpl`

### 1.1 목적 [계약]

문서를 PDF 파일로 내보낸다. 화면과 같은 렌더 파이프라인을 PDF 전용 격리 스택으로 다시 조립해 텍스트 · 손글씨 · 도형 · 이미지를 화면과 같은 배치로 그리고, 그 결과를 호출자가 연 출력 스트림에 기록한다. 출력은 단방향이다 — PDF 를 읽거나 편집하지 않는다.

`.typen` 이 앱 전용 형식이므로 PDF 는 다른 앱(뷰어 · 인쇄)이 문서 내용을 받는 외부 형식이다([ADR-0004](../../Decisions/ADR-0004-dnote자체포맷채택.md)). 포트는 Domain 계층에 있어 Android 에 의존하지 않고(문서와 `java.io.OutputStream` 만 받는다), 구현은 플랫폼 PDF 생성 API 를 쓰는 Presentation 계층에 있다.

코드 대응: `app/src/main/java/com/starpiece/typen/domain/export/PdfExporter.kt:export` · `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export`

### 1.2 경계와 범위 밖 [계약]

**본 문서가 소유하는 것**: 출력 포트의 계약(§2.1), 내보내기마다 조립하는 격리 스택과 그 렌더 대상(§3), 페이지 박스 산출(§3), PDF 생성 시퀀스(§4), 스레드 · 실패 · 취소 · 자원 처분(§5), 두 진입점이 넘기는 입력의 의미(§3).

**렌더링 자체와 입력 준비는 정본으로 위임한다.**

| 대상 | 정본 |
|---|---|
| 페이지 합성 순서 · sub-renderer 분배 · 텍스트와 element 의 clip | [Renderer Spec](../renderer/renderer-spec.md) §3.3 · §4 · §5 |
| 매체 파라미터(`RenderMediaContext`)의 의미 · PDF 매체 정책 · 벡터 / 래스터 기록 성질 · 폰트 임베딩 | [Renderer Spec](../renderer/renderer-spec.md) §3.2 · §6.2 |
| 매체 사이 시각 동등성의 보장 메커니즘 | [Renderer Spec](../renderer/renderer-spec.md) §7.1 |
| 래스터 DPI 의 값과 정의 위치 · EMU 변환 상수 | [Overview](../../Overview.md) §5.2 · [Renderer Spec](../renderer/renderer-spec.md) §8.1 · §8.2 · [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6 |
| 페이지 분할(줄바꿈 · fit · EphemeralPage 생성)과 매체 사이 쪽수 동일 | [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4.2 · §13.5 |
| 디코딩에 실패한 이미지의 표시 | [Image Spec](../image/image-spec.md) §5.2 |
| Editor 진입점의 저장 위치 선택 · 출력 스트림 개폐 · 결과 표출 | [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §9.5 · §18.3 |
| Library 진입점의 항목 조회 · 문서 로드 · 저장 위치 선택 · 결과 표출 | [Library Spec](../library/library-spec.md) §8.2 · §11.4 |

코드 대응: `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assembleIsolated` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderingPipeline.kt:renderPage` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/BodyResolution.kt:renderPagesScoped`

### 1.3 종단 시나리오 [계약]

**내보내기 한 번** — 진입점(§3 INV-EX6)이 문서와 출력 스트림을 넘기면 포트 구현이 스택을 조립하고 페이지를 하나씩 PDF 로 기록한다.

```mermaid
sequenceDiagram
    participant C as 진입점 (Library · Editor)
    participant X as PdfExporterImpl
    participant F as RenderStackAssembler (격리 조립)
    participant L as LayoutEngine (스택 전용)
    participant P as RenderingPipeline (스택 전용)
    participant D as 플랫폼 PDF 문서
    C->>X: export(document, bodies, output)
    X->>X: IO 디스패처로 전환 · PDF 문서 생성 · 빈 문서 거부
    X->>F: assembleIsolated(document)
    F->>L: layoutDocument(document) — 렌더러 조립 전 재-layout
    F-->>X: 스택 (파이프라인 · 재-layout 문서 …)
    loop 재-layout 문서의 페이지마다 (리스트 순서 — renderPagesScoped)
        X->>X: 그 페이지의 획 · 이미지 원본 확보(require) → 페이지 단위 조회
        X->>D: startPage(페이지 박스 pt, 번호 index + 1)
        X->>P: renderPage(Canvas, 재-layout 문서, page, PDF 매체 파라미터(페이지 단위 조회))
        P->>P: 페이지 합성 (Renderer Spec §3 · §4)
        X->>D: finishPage — 다음 페이지로 가면 앞 페이지 조회를 놓는다
    end
    X->>D: writeTo(output)
    X->>D: close (성공 · 실패 모두)
    X-->>C: Result
    Note over C: 출력 스트림을 여닫고 결과를 표출하는 것은 호출하는 쪽이다
```

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assembleIsolated` · `core/layout/src/main/kotlin/com/starpiece/typen/core/layout/LayoutEngine.kt:layoutDocument` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/BodyResolution.kt:renderPagesScoped` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderingPipeline.kt:renderPage`

---

## 2. 공개 인터페이스 [계약]

코드 대응(대표 앵커 — 출력 포트 · 형식 상수): `app/src/main/java/com/starpiece/typen/domain/export/PdfExporter.kt:PdfExporter` · `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:PdfFormat`

### 2.1 Inbound — 제공하는 API [계약]

포트의 소비자는 Library 저장소 구현과 SAF 결선 컴포넌트(Editor 의 PDF 내보내기 — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §8 · §9.5) 둘이다. 구현은 DI 가 앱 수명 단일 인스턴스로 결선하며(렌더 스택 조립 함수도 단일 인스턴스), 상태를 갖지 않아 호출마다 독립이다(§3 INV-EX1).

| API | 계약 요약 | 코드 대응 |
|---|---|---|
| `PdfExporter.export(document, bodies, output)` (suspend) | 문서를 PDF 로 `output` 에 기록한다. `bodies` 는 그 문서의 원본 조회(문서와 한 쌍인 본문 저장소 — Library 는 단발 연산으로 연 문서의 저장소, Editor 는 편집 ViewModel 이 넘긴 본문 저장소 보유 — 내보내기가 끝나면 결선 컴포넌트가 닫는다)다. 내보내기는 페이지마다 그 페이지 원본만 확보해 그린다 — 원본을 남기지 않는 단발 연산 저장소로 부르면 원본 메모리가 한 페이지분이다(§4). 성공은 `Result.success(Unit)`, 취소가 아닌 실패는 `Result.failure(원인)` 으로 돌려주고 던지지 않는다(§5.2). 취소는 결과가 아니라 코루틴 취소 예외로 전파된다(§5.3). `output` 을 닫지 않는다 — 스트림을 연 쪽이 닫는다(§5.4) | `app/src/main/java/com/starpiece/typen/domain/export/PdfExporter.kt:export` · `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` |
| `PdfFormat.MIME_TYPE` · `PdfFormat.EXTENSION_WITH_DOT` | 문서 생성 선택기 계약의 MIME `application/pdf` 와 제안 파일명 접미 `.pdf` — 두 진입점의 선택기 결선이 쓴다 | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:MIME_TYPE` · `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:EXTENSION_WITH_DOT` |
| `PdfFormat.pageBoxPoint(emu)` | 페이지 실효 치수 한 변(EMU) → PDF 페이지 박스의 정수 point — 가장 가까운 정수, 정확히 .5 는 올림(§3 INV-EX7). 환산은 `CoordinateSystem.emuToPointRounded` 에 위임하고, 결과가 `Int` 를 넘으면 잘린 값 대신 실패한다 — [Overview](../../Overview.md) §5.2 가 PDF 페이지 박스의 권위로 지정한다 | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:pageBoxPoint` |
| `PdfFormat.RASTER_DPI` | PDF 래스터 DPI 72 — [Overview](../../Overview.md) §5.2 와 [Renderer Spec](../renderer/renderer-spec.md) §8.2 가 권위 심볼로 지목한다(§3 INV-EX3) | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:RASTER_DPI` |

DI 결선: `app/src/main/java/com/starpiece/typen/di/PresentationModule.kt:presentationModule`

### 2.2 Outbound — 의존하는 타 모듈 API [계약]

| 의존 API | 소유 모듈 (Spec) | 코드 대응 |
|---|---|---|
| 페이지 렌더 진입점 `renderPage(canvas, document, page, mediaContext)` — 조립 산출의 파이프라인(`RenderStack.pipeline`)으로 부른다. 파이프라인 · 페이지 렌더러 구현은 조립 함수가 만들고 이 모듈은 생성하지 않는다 | [Renderer Spec](../renderer/renderer-spec.md) §3 · §4 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderingPipeline.kt:renderPage` |
| 매체 파라미터 `RenderMediaContext` · 매체 종류 `RenderTarget` · 색 공간 힌트 `ColorSpaceHint` | [Renderer Spec](../renderer/renderer-spec.md) §3.2 · §11.4 · §11.5 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderMediaContext.kt:RenderMediaContext` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderTarget.kt:RenderTarget` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/ColorSpaceHint.kt:ColorSpaceHint` |
| 렌더 스택 조립 함수 `RenderStackAssembler.assembleIsolated` · 조립 산출 `RenderStack`(재-layout 문서 · 파이프라인 · 레이아웃 엔진 …) — 측정 사슬 · 재-layout · sub-renderer 5종 · 페이지 렌더러 · 파이프라인을 한 구성으로 엮는다 | [Renderer Spec](../renderer/renderer-spec.md) §11.10 · §12.2 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assembleIsolated` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:RenderStack` |
| 원본 조회 `BodyLookup` (획 점 · 이미지 원본 — 원본 키로 찾는다) | [Domain Model Spec](../domain-model/domain-model-spec.md) §12.4 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/body/BodyLookup.kt:BodyLookup` |
| 페이지 단위 원본 확보 `pageScopedBodies` · 페이지 루프 `renderPagesScoped` (원본으로만 그리는 매체) | [Renderer Spec](../renderer/renderer-spec.md) §26 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/BodyResolution.kt:pageScopedBodies` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/BodyResolution.kt:renderPagesScoped` |
| EMU → 정수 point 반올림 환산 `CoordinateSystem.emuToPointRounded` (상수 `EMU_PER_PT`) | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.13.6 · [Overview](../../Overview.md) §5.2 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:emuToPointRounded` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:EMU_PER_PT` |
| 문서 모델 — 문서 `Document` 의 페이지 리스트 · 페이지 `Page` · 실효 치수 `PageSize` | [Domain Model Spec](../domain-model/domain-model-spec.md) §3.1 · §3.2 · §3.10 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Document.kt:pages` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/Page.kt:Page` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/model/PageSettings.kt:PageSize` |
| 로그 출력 지점 — Android 구현 객체 `AndroidLogger`. PDF 출력 구현이 성공 시 페이지 수를 디버그 로그로 남긴다(실패는 남기지 않는다 — §5.2) | [Foundation Spec](../foundation/foundation-spec.md) §5.3 · §3 FND-INV7 | `platform/logging/android/src/main/kotlin/com/starpiece/typen/platform/logging/android/AndroidLogger.kt:AndroidLogger` |

---

## 3. 핵심 규칙 [계약]

| ID | 규칙 | 코드 대응 |
|---|---|---|
| INV-EX1 | **내보내기 한 번마다 렌더 스택을 새로 조립한다.** 조립은 Rendering 모듈의 조립 함수가 맡는다 — 포트 구현이 격리 조립(`assembleIsolated`)을 부르면 측정 Paint 풀, 측정 어댑터 2종(텍스트 측정 · 줄바꿈), LayoutEngine, sub-renderer 5종(텍스트 renderer 가 매체 문맥 dpi 로 만드는 래스터 Paint 풀 포함), 이미지 비트맵 캐시, 페이지 렌더러, 파이프라인이 호출마다 새 인스턴스다. 구성은 편집 화면 · 썸네일과 같은 조립 하나라 매체마다 갈리지 않는다([ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md)). 호출 사이에 공유되는 것은 DI 가 조립 함수에 주입한 폰트 해석기와 로거뿐이며, Editor 편집 세션의 렌더 · 레이아웃 인스턴스와 비트맵 캐시는 쓰지 않는다 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assembleIsolated` · `core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssemblerTest.kt:RenderStackAssemblerTest` |
| INV-EX2 | **렌더 대상은 스택이 재-layout 한 문서 하나다.** 조립 함수는 sub-renderer 를 만들기 전에 인자 문서를 스택 자신의 LayoutEngine 으로 `layoutDocument` 하고, 그 산출을 스택의 `document` 로 실어 돌려준다. 포트 구현은 이 문서만 렌더한다 — 인자 문서에 저장된 line 경계 · `flowRange` 는 재-layout 의 입력일 뿐 그대로 그려지지 않는다([ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md), [Overview](../../Overview.md) §5.2 렌더·install 대상 문서 산출 행) | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assemble` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:RenderStack` · `core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssemblerRelayoutGuardTest.kt:XP1_assembleIsolatedReturnsLaidOutDocumentAsSoleRenderTarget` |
| INV-EX3 | **래스터 DPI 는 `PdfFormat.RASTER_DPI`(72) 한 상수에서 파생한다.** 포트 구현이 이 값을 매체 파라미터의 `dpi` 에 싣고, sub-renderer 는 dpi 를 생성 인자로 받지 않고 렌더마다 그 매체 파라미터에서 읽는다 — 텍스트 renderer 의 래스터 Paint 풀도 그 dpi 로 만든다([ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md)). 측정 격자는 이 값에서 파생하지 않는다 — 측정 Paint 풀은 측정 정준 DPI 로 고정되며, 둘은 값이 같을 뿐 서로 다른 권위다([ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md)). 값과 정의 위치의 정본은 [Overview](../../Overview.md) §5.2 · [Renderer Spec](../renderer/renderer-spec.md) §8.2 | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:RASTER_DPI` · `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` · `core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/RendererMediaContextDpiTest.kt:RendererMediaContextDpiTest` |
| INV-EX4 | **페이지 박스는 페이지마다 그 페이지의 실효 치수로 산출한다.** 폭 · 높이는 그 페이지 `pageSettings.pageSize` 의 `widthEmu` · `heightEmu` 원값이며, 방향은 두 값의 대소에서 파생될 뿐 교환하지 않는다(가로 A4 는 842 × 595 pt — 정수로 맞추는 규칙은 INV-EX7). EphemeralPage 의 페이지 설정은 부모 PermanentPage 의 사본이라([Domain Model Spec](../domain-model/domain-model-spec.md) §5.4) 부모와 같은 박스를 얻는다. 한 문서 안에서 페이지마다 용지가 달라도 PDF 페이지마다 제 박스를 갖는다 | `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:pdfPageSizePt` · `app/src/test/java/com/starpiece/typen/presentation/export/PdfExporterPageSizeTest.kt:ephemeralPageWithA5ParentPageSettingsYields420By595Points` · `app/src/test/java/com/starpiece/typen/presentation/export/PdfExporterWiringSourceGateTest.kt:pageInfoBuilderIsWiredToPdfPageSizePt` |
| INV-EX5 | **(폐지 — INV-EX7 로 대체)** **EMU → point 변환은 12,700 으로 나눈 정수 버림이다.** 실효 치수(Long)를 Int 로 좁힌 뒤 나누며 반올림하지 않는다. 12,700 의 배수가 아닌 치수는 1pt 미만을 버려 A4 세로는 595 × 841 pt(실효 치수 595.28 × 841.89 pt), A5 세로는 419 × 595 pt 박스가 된다. 렌더는 같은 치수를 72 DPI 로 실수 환산해 그리므로([Renderer Spec](../renderer/renderer-spec.md) §8.1) 박스는 렌더 좌표의 페이지 extent 보다 1pt 미만 작을 수 있고, 그 차이만큼의 오른쪽 · 아래 띠는 박스 밖에 놓인다 | — |
| INV-EX6 | **두 진입점은 서로 다른 시점의 문서를 넘긴다.** Library 진입점은 항목의 저장 파일을 그 시점에 로드한 문서(디스크에 저장된 본문)를, Editor 진입점은 문서 생성 선택기가 결과를 돌려준 순간의 편집 문서(저장되지 않은 편집 포함)를 넘긴다. 포트는 두 입력을 구분하지 않는다 — 어느 쪽이든 INV-EX2 의 재-layout 을 거쳐 같은 방식으로 렌더한다 | `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:exportToPdfStream` · `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt:EditorContent` |
| INV-EX7 | **페이지 박스는 실효 치수를 정수 point 로 반올림한 값이다.** 플랫폼 PDF 문서는 페이지 폭 · 높이를 정수 point 로만 받으므로, 실효 치수(EMU)를 가장 가까운 정수 point 로 맞춘다 — 정확히 .5 는 올린다. 환산은 Float 를 거치지 않는 정수 산식(`(emu + 6,350) / 12,700`)이고 결과가 `Int` 를 넘으면 잘린 박스 대신 실패한다. A4 세로 595 × 842 pt(실효 595.2756 × 841.8898), A5 세로 420 × 595, B5 세로 499 × 709, Letter 612 × 792(정수) 다. 렌더는 같은 치수를 72 DPI 로 실수 환산해 그리므로([Renderer Spec](../renderer/renderer-spec.md) §8.1) 박스와 렌더 extent 는 한 변에서 0.5 pt 이하로 어긋난다 — 소수부가 0.5 미만인 변(A4 폭)은 그만큼 박스 밖으로 잘리고, 0.5 이상인 변(A4 높이)은 박스가 (1 − 소수부)만큼 커져 문서가 칠하지 않는 띠가 남는다(뷰어 · 인쇄에서는 용지색). [ADR-0263](../../Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md) | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt:pageBoxPoint` · `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt:emuToPointRounded` · `app/src/test/java/com/starpiece/typen/presentation/export/PdfExporterPageSizeTest.kt:a4PermanentPageYields595By842Points` · `core/document/src/test/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystemTest.kt:CoordinateSystemTest` |

**스택 조립 경로의 자리**: 같은 렌더 그래프를 화면 · PDF · 썸네일 모두 Rendering 모듈의 조립 함수 하나로 만든다 — PDF 는 그 격리 조립을 부르고, 편집 화면만 앱 수명 비트맵 캐시를 넘긴다([ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md)). 렌더 부품을 생성하는 생산 파일이 조립 함수 파일 하나뿐이고 세 매체가 그 조립을 부르는지는 소스 게이트가 지키며, 세 매체의 줄바꿈 사슬이 같은 line 경계를 내는지는 실제 조립으로 비교하는 가드가 지킨다.

코드 대응: `source-gate/src/test/kotlin/com/starpiece/typen/sourcegate/RenderStackAssemblySourceGateTest.kt:RenderStackAssemblySourceGateTest` · `app/src/test/java/com/starpiece/typen/di/CrossMediaLayoutChainGuardTest.kt:screenPdfThumbnailChainsAgreeOnLineBoundaries`

---

## 4. PDF 생성 시퀀스 [계약]

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderingPipelineImpl.kt:RenderingPipelineImpl`

포트 구현은 플랫폼 PDF 문서(`android.graphics.pdf.PdfDocument`) 하나에 페이지를 차례로 기록한 뒤 출력 스트림에 한 번에 쓴다. 렌더 파이프라인은 PDF API 를 모른다 — 페이지 루프와 페이지 경계의 준비 · 마무리는 포트 구현이 맡는다.

1. **PDF 문서 생성** — 플랫폼 PDF 문서를 만든다. 이후 어느 단계에서 실패해도 6단계의 닫기가 실행된다.
2. **빈 문서 거부** — 입력 문서의 페이지 리스트가 비어 있으면 `require` 실패(IllegalArgumentException)로 끝난다(§5.2).
3. **스택 조립** — 조립 함수의 격리 조립(§3 INV-EX1 · INV-EX2). 재-layout 이 여기서 일어나며, 렌더 대상은 이후 스택의 재-layout 문서다.
4. **페이지 순회** — 매체 파라미터(target `Pdf`, dpi `PdfFormat.RASTER_DPI`, 원본 조회 `bodies`, 부분 재렌더 영역 없음, 색 공간 힌트 sRGB — 의미는 [Renderer Spec](../renderer/renderer-spec.md) §3.2 · §6.2)를 만들고, 페이지 루프(`renderPagesScoped`)로 재-layout 문서의 페이지 리스트를 순서대로 한 번씩 돌며 페이지마다:
   - **원본 확보** — 그 페이지의 획 · 이미지 원본을 원본 조회에서 `require` 해 쥔 페이지 단위 조회를 만든다(그 페이지 밖의 키는 보이지 않는다). 얻을 수 없는 원본이 있으면 그 페이지를 시작하기 전에 `BodyUnavailableException` 실패로 끝난다 — 출력 스트림 기록(5단계)이 루프 뒤라 출력에는 아무것도 쓰지 않는다. PDF 는 원본으로만 그리며 LOD 를 쓰지 않는다([Renderer Spec](../renderer/renderer-spec.md) §26). 다음 페이지로 가면 앞 페이지의 조회를 놓는다 — 단발 연산 저장소(Library)는 읽은 원본을 남기지 않으므로 원본 메모리가 한 페이지분으로 묶인다
   - **페이지 열기** — 그 페이지의 박스(§3 INV-EX4 · INV-EX7)와 페이지 번호 `index + 1` 로 `PdfDocument.PageInfo` 를 만들어 페이지를 연다(`startPage`). 연 페이지의 Canvas 원점이 페이지 좌상단이라 page-local 좌표가 변환 없이 성립한다. PDF 매체에는 zoom · pan 이 없다
   - **합성** — 매체 파라미터의 원본 조회를 그 페이지 단위 조회로 바꿔 `renderPage` 로 그 Canvas 에 페이지를 합성한다([Renderer Spec](../renderer/renderer-spec.md) §3 · §4)
   - **페이지 닫기** — `finishPage`
5. **기록** — 모든 페이지가 끝나면 `writeTo(output)` 로 PDF 전체를 출력 스트림에 쓴다. 출력 스트림에 쓰는 호출은 이것 하나뿐이다.
6. **닫기** — 성공 · 실패와 무관하게 PDF 문서를 닫는다(`try-finally`).

**페이지 순서와 쪽수**: PDF 페이지 순서는 재-layout 문서의 페이지 리스트 순서 — PermanentPage 와 그 뒤에 이어지는 EphemeralPage 가 평탄하게 늘어선 순서 — 이고, 시각 페이지 순서의 권위는 [Overview](../../Overview.md) §5.2 의 `Document.pages` 행이다. 쪽수는 재-layout 문서의 페이지 수이며, 측정 격자가 매체와 무관하므로 편집기 쪽수와 같은지는 [LayoutEngine Spec](../layout-engine/layout-engine-spec.md) §3.4.2 규칙 5 가 정한다.

**기록하지 않는 것**: PDF 문서 정보(제목 · 작성자 등)는 쓰지 않는다. 텍스트 선택 · 커서 같은 편집 상태는 렌더 진입점이 받지 않으므로 출력에 나타나지 않는다.

---

## 5. 스레드 · 실패 · 취소 · 자원 [계약]

코드 대응(대표 앵커 — 포트 구현의 실행 경계): `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export`

### 5.1 스레드 [계약]

`export` 는 호출 스레드와 무관하게 본문 전체를 IO 디스패처에서 실행한다 — 스택 조립 · 재-layout · 페이지 렌더라는 CPU 작업과 `writeTo` 의 기록이 같은 디스패처 위에 있다. 본문의 정지점은 페이지마다의 원본 확보뿐이고, 그 안의 IO 전환은 같은 디스패처라 다른 스레드로 재배정되지 않는다 — 한 호출의 스택은 처음부터 끝까지 한 스레드에서만 쓰인다. Paint 풀의 단일 스레드 전제([Renderer Spec](../renderer/renderer-spec.md) §9.1)는 이 호출 단위 격리(§3 INV-EX1)로 성립한다.

출력 스트림을 여닫는 스레드는 스트림을 여는 쪽이 정한다 — Editor · Library 모두 SAF 결선 컴포넌트가 IO 에서 연다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §8).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` · `app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt:exportDocumentPdf` · `app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt:exportLibraryItem`

### 5.2 실패 [계약]

본문 전체가 `runCatching` 안에 있다. 취소가 아닌 실패 — 빈 문서 거부, 재-layout · 렌더 중 예외(렌더 파이프라인의 `RenderingException` 포함), `writeTo` 의 I/O 예외, JVM `Error` 까지 — 는 전부 `Result.failure(원인)` 으로 돌아오고 호출자에게 던져지지 않는다. 포트 구현은 실패를 로그로 남기지 않는다(성공 시 페이지 수만 디버그 로그) — 실패 기록과 사용자 표출은 진입점이 한다.

**실패 뒤 출력 스트림의 상태**: 스택 조립 · 재-layout · 페이지 렌더 단계의 실패는 출력 스트림에 아무것도 쓰지 않은 채 끝난다(§4 5단계 이전). `writeTo` 도중의 실패는 스트림에 일부를 쓴 채 끝날 수 있다. 포트는 스트림 너머의 대상 파일을 알지 못하므로 정리하지 않으며, 두 진입점도 실패 시 문서 생성 선택기가 돌려준 대상 파일을 지우지 않는다 — 빈 파일이나 부분 파일이 사용자가 고른 위치에 남는다. 대상은 선택기가 새로 만든 문서이거나, 사용자가 저장 화면에서 기존 PDF 를 골라 "바꾸기" 한 그 기존 문서다. 두 진입점은 대상을 잘라 내기 모드로 열므로(§5.4) 기존 문서가 대상이면 실패 시 그 이전 내용을 잃는다.

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/RenderingException.kt:RenderingException` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:exportToPdfStream`

### 5.3 취소 [계약]

- **본문은 페이지마다의 원본 확보에서만 취소를 관측한다.** 스택 조립(`assembleIsolated`) · 페이지 합성(`renderPage`) · 기록(`writeTo`)은 정지하지 않는 호출이다. 원본 확보가 컨테이너를 읽으려고 IO 전환에 들어갈 때 취소가 관측되면 그 페이지에서 본문이 멈춘다(출력에는 아무것도 쓰지 않는다) — 메모리에서 바로 찾는 원본(편집 세션)은 정지하지 않는다.
- **취소는 `Result` 가 아니라 코루틴 취소 예외로 호출자에게 전파된다.** IO 디스패처로 옮기는 경계가 진입 시 취소 여부를 검사하고(이미 취소됐으면 본문을 시작하지 않는다), 결과를 돌려줄 때 호출자가 그사이 취소됐으면 결과를 버리고 취소 예외를 던진다. 원본 확보에서 관측된 취소는 `runCatching` 이 실패 값으로 담지만, 결과를 돌려주는 경계가 호출자의 취소를 다시 검사해 그 값을 버리고 취소 예외를 던진다.
- **Library 저장소 구현은 이 취소 예외를 실패 값으로 바꾸지 않고 다시 던진다** — `false` 는 취소가 아닌 실패에만 쓴다([Library Spec](../library/library-spec.md) §2.3 · §8.2). 그 위의 호출자는 화면이 아니라 SAF 결선 컴포넌트다 — Library 화면의 PDF 내보내기와 Editor 의 PDF 내보내기가 모두 이것을 앱 수명 실행기에서 부르므로 화면을 떠나도 내보내기는 취소되지 않는다. 결선 컴포넌트도 취소를 실패로 알리지 않고 다시 던지며, 취소 외 실패만 실패 알림으로 낸다([UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §8 · [ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:export` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:assembleIsolated` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/BodyResolution.kt:renderPagesScoped` · `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:exportToPdfStream` · `app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt:exportLibraryItem` · `app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt:exportDocumentPdf`

### 5.4 자원 [계약]

- **PDF 문서** — `try-finally` 로 성공 · 실패 모두에서 닫는다.
- **출력 스트림** — 닫지 않는다. 스트림을 연 쪽이 닫는다 — Editor · Library 모두 SAF 결선 컴포넌트가 문서 생성 선택기의 결과로 스트림을 열어 포트(Editor) · 저장소 구현(Library)에 넘기고, 실패하면 대상 문서를 처분한다([ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md)). 내보내기 출력 열기 함수 `openExportOutputStream`(잘라 내기 모드 `"wt"`, 그 모드를 받지 않는 제공자에서는 빈 대상에 한해 `"w"` — [UI 조립 Spec](../ui-assembly/ui-assembly-spec.md) §8)로 열고 `use` 블록으로 닫는다 — 잘라 내지 않고 열면 기존 PDF 를 "바꾸기" 한 대상에서 새 PDF 가 기존보다 짧을 때 기존 파일의 꼬리가 뒤에 남고, PDF 판독기는 파일 끝에서 trailer 를 찾으므로 그 옛 trailer 를 읽을 수 있다.
- **스택** — 호출 지역 값이라 호출이 끝나면 참조가 사라지며, 명시적 해제 연산은 없다. 조립 산출의 필드(재-layout 문서 · 파이프라인 · LayoutEngine · 도형 · 이미지 렌더러) 가운데 포트 구현이 읽는 것은 파이프라인과 재-layout 문서 둘이다 — 나머지는 같은 조립을 쓰는 편집 화면이 읽는 필드다.
- **이미지** — 디코딩된 비트맵은 호출마다 새로 만드는 비트맵 캐시에 담겨 호출과 함께 버려진다. 원본 바이트는 그 페이지의 페이지 단위 조회에서 원본 키로 찾는다 — 그 조회가 페이지를 그리는 동안 원본을 쥐고, 다음 페이지로 가면 놓는다(원본 수명은 [Image Spec](../image/image-spec.md) §13 소관). 디코딩된 비트맵 캐시는 호출 동안 페이지를 넘어 남는다. 디코딩되지 않는 원본(손상 · 미지원 형식)의 이미지는 실패가 아니라 대체 표시로 그려진다([Image Spec](../image/image-spec.md) §5.2). 디코드 · 축소 중 메모리가 모자라면 대체 표시를 담은 PDF 를 내지 않고 그 내보내기가 실패한다(§5.2 — [Renderer Spec](../renderer/renderer-spec.md) §26 · [ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md)).

코드 대응: `app/src/main/java/com/starpiece/typen/presentation/util/SafDocuments.kt:openExportOutputStream` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:RenderStack` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:pipeline` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/image/cache/ImageBitmapCache.kt:ImageBitmapCache` · `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/BodyResolution.kt:pageScopedBodies`

---

## 6. 모듈 용어 [계약]

컨텍스트 횡단 용어(EMU · 래스터 DPI · 측정 정준 DPI · 좌표 공간)는 [Overview](../../Overview.md) §5.6 이 정의한다.

| 용어 | 정의 | 코드 대응 |
|---|---|---|
| PDF 출력 포트 | 문서를 PDF 로 출력 스트림에 기록하는 Domain 계층 계약 — Android 비의존 | `app/src/main/java/com/starpiece/typen/domain/export/PdfExporter.kt:PdfExporter` |
| 격리 스택 (PDF 스택) | 내보내기 한 번을 위해 조립 함수의 격리 조립이 만드는 렌더 · 레이아웃 인스턴스 묶음과 그 스택이 재-layout 한 문서 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:RenderStack` |
| 렌더 대상 문서 | 격리 스택이 입력 문서를 자기 LayoutEngine 으로 재-layout 한 산출 — PDF 로 그려지는 유일한 문서 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt:document` |
| 페이지 박스 | PDF 페이지의 폭 · 높이(pt) — 그 페이지 실효 치수를 정수 point 로 반올림한 값(INV-EX7) | `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt:pdfPageSizePt` |
| 진입점 | 포트를 부르는 자리 — Library 저장소 구현의 PDF 내보내기와 SAF 결선 컴포넌트의 Editor PDF 내보내기 | `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt:exportToPdfStream` · `app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt:exportDocumentPdf` |

---

## 7. 관련 ADR [위임]

| ADR | 제목 | 본 문서와의 관계 |
|---|---|---|
| [ADR-0004](../../Decisions/ADR-0004-dnote자체포맷채택.md) | 자체 `.typen` 포맷 채택 (.docx 호환 폐기) | 앱 전용 형식을 채택해 PDF 가 문서 내용을 다른 앱으로 내보내는 외부 형식이 된 근거 — 이 모듈이 존재하는 이유(§1.1) |
| [ADR-0005](../../Decisions/ADR-0005-자체벡터브러시엔진채택.md) | 자체 벡터 브러시 엔진 채택 (Android Ink API 폐기) | 손글씨를 vector path 로 PDF 에 그대로 기록해 화면과 같은 결과를 내는 근거 — 기록 성질의 규정은 Renderer Spec §6.2 |
| [ADR-0007](../../Decisions/ADR-0007-앱내장폰트채택.md) | 앱 내장 폰트 + FontFamily enum 채택 | PDF 폰트 임베딩이 기기와 무관하게 결정적인 근거 — 격리 스택의 두 Paint 풀이 같은 폰트 해석기를 받는다(§3 INV-EX1) |
| [ADR-0038](../../Decisions/ADR-0038-표시경계자기정합을위한진입점재레이아웃채택과경계스냅.md) | 표시 경계의 자기정합 — 매체·로드 진입점의 재-layout 채택과 소비측 경계 스냅 | 렌더 대상 = 스택이 재-layout 한 문서, 재-layout 을 렌더러 조립보다 앞에 두는 조립 순서(§3 INV-EX2 · §4 3단계) |
| [ADR-0123](../../Decisions/ADR-0123-레이아웃측정정준DPI72f채택과측정래스터PaintPool역할분리.md) | 레이아웃 측정 정준 DPI 72f 채택과 측정·래스터 PaintPool 역할 분리 | PDF 래스터 DPI 와 측정 정준 DPI 가 값만 같은 별개 권위인 근거(§3 INV-EX3), PDF 쪽수와 편집기 쪽수가 같아지는 귀결(§4) |
| [ADR-0203](../../Decisions/ADR-0203-이미지원본바이트의문서값운반과도달성회수.md) | 이미지 원본 바이트의 문서 값 운반과 도달성 회수 | (부분 대체 — ADR-0215) 내보내기 호출 사이에 공유되는 것이 폰트 해석기 하나뿐인(§3 INV-EX1 — 앱 수명 바이트 저장소 없음) 근거 |
| [ADR-0217](../../Decisions/ADR-0217-원본상주범위와LOD표시.md) | 원본 상주 범위와 LOD 표시 | PDF 가 원본으로만 그리고 페이지마다 그 페이지 원본을 확보한 뒤 그리는 근거(§4 4단계) |
| [ADR-0221](../../Decisions/ADR-0221-원본조회는렌더매체문맥이운반한다.md) | 원본 조회는 렌더 매체 문맥이 운반한다 | 내보내기 포트가 원본 조회를 인자로 받아 PDF 매체 문맥에 넣는 근거 — 렌더 스택에 원본 출처를 주입하지 않는다 |
| [ADR-0213](../../Decisions/ADR-0213-dnote내보내기선택기요청MIME분리와출력잘라내기모드.md) | `.typen` 내보내기 선택기의 요청 MIME 분리와 내보내기 출력의 잘라 내기 모드 | 두 PDF 진입점이 출력 대상을 잘라 내기 모드로 여는 근거와, 기존 PDF 를 "바꾸기" 한 대상의 실패 귀결(§5.2 · §5.4) |
| [ADR-0239](../../Decisions/ADR-0239-원본으로만그리는매체의이미지디코드메모리부족은출력실패다.md) | 원본으로만 그리는 매체의 이미지 디코드 메모리 부족은 출력 실패다 | 내보내기 중 이미지 원본 디코드가 메모리 부족이면 대체 표시를 담은 PDF 를 내지 않고 내보내기 실패로 돌려주는 근거(§5.4 이미지 항 · §5.2 실패 경로) |
| [ADR-0241](../../Decisions/ADR-0241-사용자가확인한문서연산은앱수명에서완주하고결과는앱수준알림으로뜬다.md) | 사용자가 확인한 문서 연산은 앱 수명에서 완주하고 결과는 앱 수준 알림으로 뜬다 | 두 PDF 내보내기가 SAF 결선 컴포넌트를 거쳐 앱 수명에서 돌아, 화면을 떠나도 포트 호출이 취소되지 않는 근거(§5.3) |
| [ADR-0244](../../Decisions/ADR-0244-내보내기실패시내용이비워진대상문서는지운다.md) | 내보내기 실패 시 내용이 비워진 대상 문서는 지운다 | 포트가 출력 스트림을 닫지 않고 대상을 처분하지 않는 대신, 스트림을 연 결선 컴포넌트가 실패한 대상을 처분하는 근거(§5.4) |
| [ADR-0255](../../Decisions/ADR-0255-렌더경로의dpi는매체문맥하나에서읽고렌더러는dpi를생성인자로받지않는다.md) | 렌더 경로의 dpi 는 매체 문맥 하나에서 읽고 렌더러는 dpi 를 생성 인자로 받지 않는다 | §3 INV-EX3 — PDF 래스터 DPI 가 매체 파라미터 하나로 sub-renderer 에 닿고 래스터 Paint 풀도 그 dpi 로 만들어지는 근거, INV-EX1 의 스택 구성 |
| [ADR-0262](../../Decisions/ADR-0262-렌더스택조립은Rendering모듈의조립함수하나가맡고매체차이는이미지비트맵캐시인자로만표현한다.md) | 렌더 스택 조립은 Rendering 모듈의 조립 함수 하나가 맡고 매체 차이는 이미지 비트맵 캐시 인자로만 표현한다 | §3 INV-EX1 · INV-EX2 — PDF 스택을 이 모듈이 따로 조립하지 않고 조립 함수의 격리 조립을 부르는 근거, 호출 사이 공유가 폰트 해석기와 로거뿐인 근거 |
| [ADR-0263](../../Decisions/ADR-0263-PDF페이지박스는실효치수를정수반올림한pt다.md) | PDF 페이지 박스는 실효 치수를 정수 반올림한 pt 다 | §3 INV-EX7(INV-EX5 대체) — 박스를 버림이 아니라 반올림으로 맞추는 근거와 박스 · 렌더 extent 의 어긋남 |
| [ADR-0272](../../Decisions/ADR-0272-로그는로깅포트와Android구현객체하나로내고비디버그빌드는info이상을낸다.md) | 로그는 로깅 포트와 Android 구현 객체 하나로 내고 비디버그 빌드는 info 이상을 낸다 | PDF 출력 구현이 Android 구현 객체를 직접 부르는 근거(§2.2) |
| [ADR-0321](../../Decisions/ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) | 앱 패키지 아래의 폴더를 모듈로 삼고 모듈 안에서 층을 나눈다 | PDF 출력 구현이 Android 구현 객체를 직접 부르는 것(§2.2)은 함수를 가진 `object` 를 직접 쓰지 않는 규칙을 어기는 지금의 상태이고 구조 검사의 예외 목록에 있다 |
| [ADR-0314](../../Decisions/ADR-0314-렌더회귀의호스트화소비교와무허용오차.md) | 렌더 회귀는 호스트에서 기준 그림과 화소 단위로 비교하고 허용 오차를 두지 않는다 | 포트 구현이 그린 쪽을 호스트에서 이전 결과와 비교하고, 플랫폼 PDF 기록기가 쓴 파일(폰트 임베딩 · 벡터)은 그 비교에 들지 않는 근거(§4) |

---

## 8. 관련 코드 위치 [계약]

| 목적 | 경로 |
|---|---|
| PDF 출력 포트 | `app/src/main/java/com/starpiece/typen/domain/export/PdfExporter.kt` |
| 포트 구현 · 페이지 박스 산출 | `app/src/main/java/com/starpiece/typen/presentation/export/PdfExporterImpl.kt` |
| 격리 스택 조립 | `core/rendering/src/main/kotlin/com/starpiece/typen/core/rendering/assembly/RenderStackAssembler.kt` |
| 형식 상수 · PDF 래스터 DPI · 페이지 박스 정책 | `app/src/main/java/com/starpiece/typen/presentation/export/PdfFormat.kt` |
| EMU → 정수 point 반올림 환산 | `core/document/src/main/kotlin/com/starpiece/typen/core/document/geometry/CoordinateSystem.kt` |
| DI 결선 | `app/src/main/java/com/starpiece/typen/di/PresentationModule.kt` |
| 진입점 — Library | `app/src/main/java/com/starpiece/typen/data/library/LocalLibraryRepository.kt` |
| 진입점 — Editor | `app/src/main/java/com/starpiece/typen/presentation/compose/screens/editor/EditorScreenHost.kt`(선택기) · `app/src/main/java/com/starpiece/typen/presentation/saf/SafDocumentTransfers.kt`(포트 호출) |
| 단위 테스트 (스택 조립 · 재-layout · 조립 단일성 · 페이지 박스 · 결선) | `core/rendering/src/test/kotlin/com/starpiece/typen/core/rendering/assembly/` · `app/src/test/java/com/starpiece/typen/presentation/export/` |
| 교차 매체 줄바꿈 사슬 가드 | `app/src/test/java/com/starpiece/typen/di/CrossMediaLayoutChainGuardTest.kt` |
| 기기 테스트 (PDF 산출 검증) | `app/src/androidTest/java/com/starpiece/typen/presentation/export/PdfExporterInstrumentedTest.kt` |
