# Specs — 모듈 Spec 인덱스

모듈 Spec 은 각 모듈이 **무엇을 보장하는가**를 규정하는 Reference 문서다. 도메인당 파일 하나이며, 개정 이력의 정본은 git 이력이다. 결정의 이유는 [ADR 원장](/Docs/Decisions)이 소유하고, 모듈 경계와 책임 분배는 [Overview](/Docs/Overview) 의 모듈 지도가 소유한다.

작성 규약: [Spec 템플릿](/Docs/Specs/spec-template)

## 도메인별 현행 Spec

Status 와 등급 표기는 **다른 축**이다. Status 는 문서가 스스로 밝힌 발행 상태이고, 등급 표기는 절 단위로 코드와의 일치 여부를 밝혔는지다. 인용 자격을 정하는 것은 뒤쪽이다.

| 도메인 | 현행 문서 | Status | 등급 표기 |
|---|---|---|---|
| dnote | [.dnote 파일 형식 Spec](/Docs/Specs/dnote/dnote-format-spec) | Stable | **도입** (절 75개 전건 표기) |
| domain-model | [Domain Model Spec](/Docs/Specs/domain-model/docunote-domain-model-spec) | Stable | **도입** (절 56개 전건 표기) |
| editor | [Editor Spec](/Docs/Specs/editor/docunote-editor-spec) | Draft | **도입** (절 225개 전건 표기) |
| gesture | [Gesture Spec](/Docs/Specs/gesture/docunote-gesture-spec) | Draft | **도입** (절 42개 전건 표기) |
| handwriting | [Handwriting Spec](/Docs/Specs/handwriting/docunote-handwriting-spec) | Draft | **도입** (절 54개 전건 표기) |
| image | [Image Spec](/Docs/Specs/image/docunote-image-spec) | Draft | **도입** (절 54개 전건 표기) |
| layout-engine | [LayoutEngine Spec](/Docs/Specs/layout-engine/docunote-layout-engine-spec) | Stable | **도입** (절 81개 전건 표기) |
| renderer | [Renderer Spec](/Docs/Specs/renderer/docunote-renderer-spec) | Draft | **도입** (전건 표기) |
| shape | [Shape Spec](/Docs/Specs/shape/docunote-shape-spec) | Draft | **도입** (절 38개 전건 표기) |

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

각 도메인의 파일은 위 표의 하나뿐이다. 이전 버전 파일은 [Archives/Specs](/Docs/Archives/Specs) 에 동결 보존되어 있으며, 사료일 뿐 현행 규범이 아니다. 과거 개정 내역이 필요하면 사료가 아니라 현행 파일의 git 이력을 본다.

## Spec 이 없는 코드 모듈

아래 모듈은 현재 어떤 Spec 도 규정하지 않는다. 공백은 지도에 있어야 발견되므로 명시한다 — Spec 신설은 2층 확산 대상이다. 모듈 구획과 코드 패키지의 정본은 [Overview](/Docs/Overview) §4.2 모듈 표이며, 이 표는 그 표의 "문서 없음" 행을 그대로 옮긴 것이다.

| 모듈 | 코드 패키지 |
|---|---|
| UI 조립 (화면 조립 · 내비게이션 · 진입점 · IME 연동) — 탭 패널 정적 구조·Editor 화면 focus 계약은 editor Spec §18·§19, 저장 실패 스냅샷 복구의 재진입 게이트·표출 계약은 §21, 텍스트 선택 표면(선택 하이라이트 레이어 · 텍스트 컨텍스트 메뉴)은 §24, IME 배치 경계와 앱 버퍼 정합(기대 에코 억제 · 모델 관측 재동기)은 §25, 색상 팔레트 최근 사용 색(팝업 행의 표시 · 탭 커밋 · 커스텀 피커 절 닫힘 기록)은 §29 가 규정 — 그 외 문서 없음 | `presentation/compose`, `presentation/view`, `presentation/util` |
| Export (PDF) | `domain/export`, `presentation/export` |
| Library (다중 문서 관리) — 저장 실패 스냅샷 복구 사슬의 재진입 게이트·표출 계약은 editor Spec §21 이 규정, 그 외 문서 없음 | `domain/library`, `data/library`, `presentation/library` |
| 저장·직렬화 구현 (wire 형식만 dnote Spec 소관) | `data/serializer`, `data/file`, `data/repository` |
| 사용자 설정 (앱 전역 설정 영속) — 팔레트 최근 사용 색의 표시·기록·영속 계약은 editor Spec §29 가 규정, 그 외 문서 없음 | `domain/preferences`, `data/preferences`, `application/preferences` |
| DI·로깅 기반 | `di`, `domain/common/logging`, `presentation/logging` |
