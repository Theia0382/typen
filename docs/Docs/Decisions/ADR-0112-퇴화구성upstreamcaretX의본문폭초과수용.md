# ADR-0112: 퇴화 구성 upstream caret X 의 본문 폭 초과 수용 — 좌표 정의를 늘리지 않는다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-18 |
| 이슈 | DOCUNOTE-277 |
| 관련 모듈 | Layout, Rendering, UI 조립 (Editor) |
| 대체 | — ([ADR-0096](/Docs/Decisions/ADR-0096-퇴화구성의강제1줄진행채택) · [ADR-0102](/Docs/Decisions/ADR-0102-강제1줄1문자의페이지경계가시성과적중게이트확장) 와 같은 방향의 후속 처분) |

## Context

본문 폭이 한 글자 advance 보다 좁으면 줄바꿈기가 강제로 한 글자를 배치한다(ADR-0096). 그 줄은 글리프 자체가 이미 본문 폭 밖으로 삐져나온다. affinity 축이 도입되면서 이 줄의 **끝을 겨냥한 upstream caret** 이 새로 생겼고, 그 X 는 글리프 advance 끝이라 본문 폭을 넘는다.

사용자 가시 귀결이 둘이다 — caret 이 본문(경우에 따라 용지) 영역 밖에 그려지고, 그 사각형이 커서 추종 스크롤의 키에 그대로 들어간다. 도달 조건은 "본문 폭 < 한 글자 advance" 이며 본문 가로 20mm 보장 아래에서는 매우 큰 글자 크기에서만 성립한다.

## Decision Drivers

- 이 이슈의 설계 축은 좌표 정의를 늘리지 않는 것이다 — caret X 는 줄 안 X 산출 하나에서만 나온다.
- 같은 퇴화 구성에 대해 이 프로젝트는 이미 "적중 게이트의 x 성분이 본문 폭 초과를 계약으로 수용" 을 택했다(ADR-0102).
- 줄바꿈기 계약은 구현체의 폭 clamp 를 금지한다 — 폭을 넘는 것은 오류가 아니라 그 구성의 사실이다.
- caret X 만 clamp 하면 목표 X·적중 게이트는 clamp 하지 않으므로 caret 위치와 아래 이동 착지 열이 어긋난다.

## Considered Options

- A: 수용 — caret 은 글리프 advance 끝에 정직하게 선다.
- B: caret X clamp — 본문 폭으로 잘라 caret 을 본문 안에 둔다.
- C: 정의역 제외 — 강제 1문자 줄은 upstream 을 만들지 않는다.

## Decision Outcome

채택: **A**.

1. **caret X 에 폭 clamp 를 두지 않는다** — 퇴화 구성에서 upstream caret 은 본문 폭 밖에 그려질 수 있고 이는 계약이다.
2. **정규화 술어는 격자 상수를 보지 않는다** — 축의 유효성 판정은 offset 과 줄 목록만으로 끝나며, 본문 폭을 참조하는 예외 조항을 두지 않는다.
3. **추종 스크롤은 그 사각형을 그대로 받는다** — caret 사각형이 키이므로 본문 밖 X 도 반영된다. 이 구성에서는 글자 자체가 이미 본문 밖이라 caret 만 안으로 당기는 것이 오히려 어긋난다.

**기각 근거**: B 는 caret X 정의를 둘로 늘리고(clamp 하는 caret / clamp 하지 않는 목표 X·적중 게이트), 그 둘이 어긋나는 지점이 정확히 이 퇴화 구성이다. C 는 순수하던 정규화 술어에 격자 상수 의존을 들여오고 "모든 경계가 한 규칙" 을 다시 깬다.

## Consequences

- (+) caret X 산출이 한 곳으로 유지된다.
- (+) 적중 게이트의 기존 처분(ADR-0102)과 같은 방향이라 퇴화 구성의 규칙이 하나다.
- (−) 퇴화 구성에서 caret 이 본문 폭 밖에 그려지고 추종 스크롤이 그 x 를 반영한다. 도달 조건이 좁아 실기기 재현이 어려울 수 있다.

## 선행 결정과의 관계

- **ADR-0096 (전제)** — 강제 1줄 진행이 이 구성을 만든다.
- **ADR-0102 (동형 선례)** — 같은 구성에서 적중 게이트 x 성분의 본문 폭 초과를 계약으로 수용한 결정과 같은 처분이다.
- **ADR-0106 (전제)** — upstream caret 자체가 이 축 도입의 산물이다.

## 근거 기록

- Worklog: [Iter01 Investigation](/Worklogs/2xx/27x/DOCUNOTE-277/Iter01-Investigation-01-wrap경계커서affinity축조사와보유처결정) §5.4 · [Iter01 Planning](/Worklogs/2xx/27x/DOCUNOTE-277/Iter01-Planning-01-affinity축설계와Stage분해) §5 D12 · [Iter01 Implementation Finalize](/Worklogs/2xx/27x/DOCUNOTE-277/Iter01-Implementation-06-Finalize축적용범위확정과완료판정)
