# ADR-0148: UI 조립 Spec 의 단일 2부 구성과 화면 행동 계약의 기능 Spec 귀속

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-25 |
| 이슈 | DOCUNOTE-233 |
| 관련 모듈 | UI 조립 (앱 셸 · Editor 화면 조립), Library (화면 행동 계약), Editor (화면 행동 계약 절) |
| 대체 | — |

## Context

UI 조립 모듈(`presentation/compose` · `presentation/view` · `presentation/util`)에는 규정 문서가 없었다. 이 모듈의 경계는 세 기준점이 서로 달랐다 — 1층 모듈 지도(Overview)는 화면 조립 · 내비게이션 · 진입점 · IME 연동 · 표시 서식 유틸을 한 모듈 행으로 묶었고, 워크스페이스 구성 문서는 "Navigation / Entry" 와 "UI (공통)" 을 별도 모듈 번호로 나눴으며, Spec 신설 이슈는 Navigation 을 따로 규정할 대상으로 올렸다.

한편 Editor 화면의 행동 계약 일부(탭 패널 정적 구조와 focus, 텍스트 선택 표면, 페이지 설정 표면, 순서 조정 표면, 팔레트 최근 사용 색)는 editor Spec 의 절들이 이미 소유하고 있었고, 코드 KDoc 이 그 절 번호를 수백 회 인용한다. Library 화면(그리드 · 정렬 · 카드 메뉴 · 다이얼로그 · SAF 결선 · 빈 상태)의 행동 계약은 소유 문서가 없었다.

이 결정은 (1) UI 조립 모듈을 몇 개의 Spec 으로 규정하고 내비게이션을 어디에 둘지, (2) 기능 화면의 행동 계약을 UI 조립 Spec 과 기능 Spec 중 어디가 소유할지를 정한다.

## Decision Drivers

- **1층 지도가 모듈 경계의 정본** — 지도의 모듈 행을 나누면 "모듈 신설" 로 지도 · 문서 인덱스 · 사이드바가 연쇄 갱신된다
- **공통 규칙의 단일 거처** — CompositionLocal seam 의 fail-fast 기본값, Popup focus 처분, 명령 dispatch 경유, 저장 실패 Snackbar 채널 분리는 앱 셸과 Editor 화면이 함께 따른다
- **규모** — 앱 셸 부(내비게이션 · 진입점 약 620줄 + 테마 · 표시 유틸)는 작고, Editor 화면 조립부는 크다
- **층위** — editor Spec 은 이미 도메인 · 애플리케이션 · 표현 세 층을 품은 약 4,400줄 문서다
- **변경 지점의 일치** — 화면의 행동 계약은 그 화면이 쓰는 기능의 규칙(예: Library 정렬 기준 = 항목 수정 시각)과 함께 바뀐다
- **절 번호 보존** — KDoc 이 인용하는 editor Spec 의 화면 계약 절을 옮기면 인용이 조용히 어긋난다

## Considered Options

Spec 단위:

- A: 단일 UI 조립 Spec 2부(앱 셸 부 / Editor 화면 부), 내비게이션은 앱 셸 부의 절 — 구성 문서를 1층 지도에 맞춰 정정한다. 지도 무변경, 공통 규칙 한 곳
- B: 두 Spec(Editor 화면 조립 / 앱 셸 · 내비게이션) — 지도 행 분할로 모듈 신설 트리거가 발동하고, 공통 규칙은 한쪽이 소유하고 다른 쪽이 위임한다
- C: Editor 화면 조립은 editor Spec 이 흡수하고 앱 셸만 신설 — editor Spec 이 조립 배선까지 품어 층위가 더 흐려진다

화면 행동 계약의 소유:

- A: 기능 Spec — Library 화면은 Library Spec, Editor 화면은 editor Spec 의 해당 절. UI 조립 Spec 은 합성 · 상태 소유 · 결선만 소유하고 행동 계약은 위임한다
- B: UI 조립 Spec — 모든 화면 계약을 조립 문서에 모은다. 기능 규칙과 화면 계약이 두 문서로 갈라진다

## Decision Outcome

채택: Spec 단위 **A**, 화면 행동 계약 **A**.

- UI 조립 Spec 은 하나이며 앱 셸 부와 Editor 화면 부의 두 부로 구성하고, 부 경계는 최상위 절 번호 구간으로 고정한다. 내비게이션 · 진입점 · 외부 열기는 앱 셸 부의 절이다
- 기능 화면의 행동 계약은 그 기능의 Spec 이 소유한다. UI 조립 Spec 은 화면의 합성 구조 · 상태 소유 지도 · 명령 경로 · 결선을 소유하고 행동 계약은 기능 Spec 절로 위임한다
- 워크스페이스 구성 문서의 모듈 번호("Navigation / Entry" · "UI (공통)")는 인용 보존을 위해 유지하되, 두 모듈의 규정 문서는 UI 조립 Spec 하나를 가리킨다
- 근거: 1층 정본이 이미 한 모듈로 병합했고 앱 셸 부가 작아 B 의 이득은 분산뿐이며, C 는 editor Spec 의 층위를 더 흐린다. 화면 계약을 기능 Spec 에 두어야 기능 규칙과 화면 계약의 변경 지점이 하나가 되고, editor Spec 이 Editor 화면 계약을 소유해 온 기존 구성과 같은 원칙이 된다

## Consequences

- (+) 1층 지도 · 문서 인덱스의 모듈 구성이 바뀌지 않는다 — 지도의 문서 열만 링크로 채워진다
- (+) 공통 조립 규칙이 한 문서에 있다
- (+) Library 화면 계약이 Library 규칙과 한 문서에 있어 정렬 · 카드 문구 같은 규칙 변경이 한 곳에서 끝난다
- (−) UI 조립 Spec 은 두 부를 가진 큰 문서가 되고, Editor 화면 부는 많은 행동을 editor Spec 절로 위임하므로 전체를 보려면 두 문서를 오가야 한다
- (−) 구성 문서에서 두 모듈 번호가 하나의 규정 문서를 가리키는 비대칭이 남는다
- 새 기능 화면을 추가할 때도 같은 규칙을 따른다 — 행동 계약은 기능 Spec, 조립은 UI 조립 Spec

## 근거 기록

- Worklog: [Investigation 통합](/Worklogs/2xx/23x/DOCUNOTE-233/Iter01-Investigation-05-무문서모듈Spec신설범위와설계결함통합) (결정 항목 D2 · 방침 P7, 사용자 확정 2026-09-25) · [Planning](/Worklogs/2xx/23x/DOCUNOTE-233/Iter01-Planning-01-무문서모듈Spec6종신설과문서KDoc정정계획)
