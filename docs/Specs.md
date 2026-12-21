# Specs — 모듈 Spec 인덱스

모듈 Spec 은 각 모듈이 **무엇을 보장하는가**를 규정하는 Reference 문서다. 도메인당 파일 하나이며, 개정 이력의 정본은 git 이력이다. 결정의 이유는 [ADR 원장](Decisions.md)이 소유하고, 모듈 경계와 책임 분배는 [Overview](Overview.md) 의 모듈 지도가 소유한다.

작성 규약: [Spec 템플릿](Specs/spec-template.md)

## 도메인별 현행 Spec

Status 와 등급 표기는 **다른 축**이다. Status 는 문서가 스스로 밝힌 발행 상태이고, 등급 표기는 절 단위로 코드와의 일치 여부를 밝혔는지다. 인용 자격을 정하는 것은 뒤쪽이다.

| 도메인 | 현행 문서 | Status | 등급 표기 |
|---|---|---|---|
| dnote | [.dnote 파일 형식 Spec](Specs/dnote/dnote-format-spec.md) | Stable | **도입** (절 85개 전건 표기) |
| domain-model | [Domain Model Spec](Specs/domain-model/docunote-domain-model-spec.md) | Stable | **도입** (절 61개 전건 표기) |
| editor | [Editor Spec](Specs/editor/docunote-editor-spec.md) | Draft | **도입** (절 235개 전건 표기) |
| export | [Export Spec](Specs/export/docunote-export-spec.md) | Draft | **도입** (절 17개 전건 표기) |
| foundation | [Foundation Spec](Specs/foundation/docunote-foundation-spec.md) | Draft | **도입** (절 19개 전건 표기) |
| formula | [수식 Spec](Specs/formula/docunote-formula-spec.md) | Draft | **도입** (절 28개 전건 표기) |
| gesture | [Gesture Spec](Specs/gesture/docunote-gesture-spec.md) | Draft | **도입** (절 42개 전건 표기) |
| handwriting | [Handwriting Spec](Specs/handwriting/docunote-handwriting-spec.md) | Draft | **도입** (절 55개 전건 표기) |
| image | [Image Spec](Specs/image/docunote-image-spec.md) | Draft | **도입** (절 66개 전건 표기) |
| layout-engine | [LayoutEngine Spec](Specs/layout-engine/docunote-layout-engine-spec.md) | Stable | **도입** (절 87개 전건 표기) |
| library | [Library Spec](Specs/library/docunote-library-spec.md) | Draft | **도입** (절 60개 전건 표기) |
| preferences | [사용자 설정 Spec](Specs/preferences/docunote-preferences-spec.md) | Draft | **도입** (절 21개 전건 표기) |
| renderer | [Renderer Spec](Specs/renderer/docunote-renderer-spec.md) | Draft | **도입** (전건 표기) |
| shape | [Shape Spec](Specs/shape/docunote-shape-spec.md) | Draft | **도입** (절 39개 전건 표기) |
| storage | [Storage Spec](Specs/storage/docunote-storage-spec.md) | Draft | **도입** (절 38개 전건 표기) |
| ui-assembly | [UI 조립 Spec](Specs/ui-assembly/docunote-ui-assembly-spec.md) | Draft | **도입** (절 79개 전건 표기) |

### 두 열의 뜻

| 열 | 값 | 뜻 |
|---|---|---|
| Status | `Stable` | 문서가 자신을 안정 규범으로 밝힘 |
| Status | `Draft` | 문서가 자신을 개정 진행 중으로 밝힘 |
| Status | `미표기` | 문서에 Status 메타 행이 없음 |
| 등급 표기 | `도입` | `§0 표기 규약` + 절 등급 마커를 전건 갖춤. `[계약]` 절을 구현 근거로 인용할 수 있다 |
| 등급 표기 | `부분 도입` | `§0 표기 규약` + **일부 절만** 등급 마커 보유. 표기된 `[계약]` 절만 인용할 수 있고, 무표기 절은 `미도입` 과 같이 전면 미검증으로 취급한다 |
| 등급 표기 | `§0 만 보유` | 규약 절만 있고 절 마커가 없음 — 인용 자격은 `미도입` 과 같다 |
| 등급 표기 | `미도입` | 절 단위 검증 이력이 없음. **문서 전체를 "전면 미검증" 으로 취급한다** |

위 표의 문서는 전부 전건 표기를 갖췄다. 이는 코드 KDoc 이 담고 있는 Spec 조항 인용을 무효화하지 않는다.

각 도메인의 파일은 위 표의 하나뿐이다. 이전 버전 파일은 [Archives/Specs](Archives/Specs.md) 에 동결 보존되어 있으며, 사료일 뿐 현행 규범이 아니다. 과거 개정 내역이 필요하면 사료가 아니라 현행 파일의 git 이력을 본다.

## Spec 이 없는 코드 모듈

[Overview](Overview.md) §4.2 모듈 표에서 문서 열이 "문서 없음" 인 모듈을 여기에 옮겨 적는다. 공백은 지도에 있어야 발견된다 — Spec 신설은 2층 확산 대상이다.

**현재 해당 모듈은 없다** — 모듈 표의 모든 모듈이 위 표의 Spec 을 가진다.
