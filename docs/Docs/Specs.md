# Specs — 모듈 Spec 인덱스

모듈 Spec 은 각 모듈이 **무엇을 보장하는가**를 규정하는 Reference 문서다. 도메인당 파일 하나이며, 개정 이력의 정본은 git 이력이다. 결정의 이유는 [ADR 원장](/Docs/Decisions)이 소유하고, 모듈 경계와 책임 분배는 [Overview](/Docs/Overview) 의 모듈 지도가 소유한다.

작성 규약: [Spec 템플릿](/Docs/Specs/spec-template)

## 도메인별 현행 Spec

| 도메인 | 현행 문서 | Status |
|---|---|---|
| dnote | [.dnote 파일 형식 Spec](/Docs/Specs/dnote/dnote-format-spec) | Stable |
| domain-model | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | Stable |
| editor | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) | Draft |
| handwriting | [Handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec) | 미표기(legacy) |
| image | [Image Spec](/Docs/Specs/image/docunote-image-spec) | 미표기(legacy) |
| layout-engine | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | Stable |
| renderer | [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) | Draft |
| shape | [Shape Spec](/Docs/Specs/shape/docunote-shape-spec) | 미표기(legacy) |

### Status 의 뜻

| 값 | 뜻 |
|---|---|
| `Stable` | 안정 규범. 절 등급 표기를 갖춘 문서에서는 `[계약]` 절을 구현 근거로 인용할 수 있다 |
| `Draft` | 개정 진행 중. 인용 전 해당 절의 등급 표기를 확인한다 |
| `미표기(legacy)` | 절 등급 표기(§0 표기 규약)가 아직 도입되지 않은 문서 — 문서 단위로 "전면 미검증" 취급하며, 개정 대기 상태다 |

`미표기(legacy)` 는 **`[계약]` 등급으로 인용할 자격이 없다**는 뜻이며, 코드 KDoc 이 이미 담고 있는 Spec 조항 인용을 무효화하지 않는다 — 그 인용들은 참고 등급으로 유효하다.

각 도메인의 파일은 위 표의 하나뿐이다. 이전 버전 파일은 [Archives/Specs](/Docs/Archives/Specs) 에 동결 보존되어 있으며, 사료일 뿐 현행 규범이 아니다. 과거 개정 내역이 필요하면 사료가 아니라 현행 파일의 git 이력을 본다.

## Spec 이 없는 코드 모듈

아래 모듈은 현재 어떤 Spec 도 규정하지 않는다. 공백은 지도에 있어야 발견되므로 명시한다 — Spec 신설은 2층 확산 대상이다.

| 모듈 | 코드 패키지 |
|---|---|
| 제스처 엔진 | `presentation/gesture` |
| UI 조립 (화면 조립 순서·내비게이션) | `presentation/compose` |
| Export (PDF) | `domain/export`, `presentation/export` |
| Library (다중 문서 관리) | `domain/library`, `data/library` |
| Navigation | `presentation/compose/navigation` |
| 직렬화 구현 (wire 형식은 dnote Spec 소관) | `data/serializer` |
