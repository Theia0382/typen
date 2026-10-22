# ADR-0133: 첫 선택 hit 의 합성 역순과 선택 가능 후보 한정 — 손글씨는 가림막이 아니다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-09-23 |
| 이슈 | DOCUNOTE-225 |
| 관련 모듈 | Layout (overlay hit-test), Element Control (선택 해상), Gesture (첫 선택 소비) |
| 대체 | — |

## Context

페이지의 자유 배치 element 중 선택할 수 있는 것은 도형과 이미지뿐이다 — 손글씨 획에는 선택 경로가 없고, 개별 조작은 지우개가 자체 교차 판정으로만 한다. overlay hit-test 의 production 소비자는 첫 선택(빈 선택 상태의 tap · 미선택 element 의 grab · long-press) 하나이며, hit 결과가 손글씨면 선택 해상은 "선택 없음" 으로 끝난다. 손글씨 획의 hit 는 path 가 아니라 bounds 사각형으로 판정한다.

겹침 층 모델([ADR-0132](/Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화))에서 손글씨는 항상 도형·이미지 위 층이다. hit 를 "합성 순서의 정확한 역순" 으로만 두면, 손글씨 획의 bounds 안에 있는 모든 도형·이미지는 첫 tap 으로 잡을 수 없다 — 손글씨 주석을 단 이미지·도형이 선택 불가가 되고, "맨 뒤로" 로 보낸 element 를 선택 해제 뒤 그 영역에서 다시 잡을 수 없다. 한편 기존 hit 는 렌더와 다른 정렬 사본을 들고 있어, 같은 `zOrder` 끼리 겹친 지점에서 시각상 가장 아래 element 를 골랐다(동률 역전).

## Decision Drivers

- 첫 선택의 유일한 소비자에게 손글씨 hit 는 "선택 없음" 과 같다 — 손글씨를 후보에 두면 얻는 것 없이 아래 element 만 가린다.
- 순서 조정 기능과의 정합 — 사용자가 뒤로 보낸 element 를 다시 잡을 수 있어야 한다.
- hit 순서는 렌더와 같은 권위(합성 순서)를 따라야 한다 — 사본을 두면 동률에서 다시 갈린다.
- 선택 가능성(type → 조작 controller)과 hit 기하(역변환 · bounds 포함)는 서로 다른 지식이며 각자 자리에 있어야 한다.

## Considered Options

- **A: 손글씨를 가림막으로 둔다** — hit 는 합성 순서의 정확한 역순. 손글씨 bbox 안에서는 아래 도형·이미지를 첫 tap · long-press 로 선택하지 못한다.
- **B: 손글씨를 가림막으로 두지 않는다** — 선택 가능한 type(도형·이미지)만 후보로 삼아 합성 역순으로 훑는다. 손글씨는 건너뛴다.

## Decision Outcome

채택: **B**.

1. overlay hit 는 합성 순서(ADR-0132 의 단일 합성 함수)의 **역순**으로 훑는다 — 렌더와 같은 권위를 공유하므로 같은 층 동률에서는 마지막에 그려진(시각상 위) element 가 먼저 잡힌다.
2. hit 는 **소비자가 넘기는 후보 술어**를 만족하는 element 만 본다. 첫 선택의 후보 술어는 "조작 controller 를 가진 type" 이며, 그 지식을 가진 선택 해상 계층(`ElementControllerSet`)이 소유한다. hit 기하(역변환 · bounds 포함 판정)는 Layout 의 hit 함수에 그대로 남는다.
3. 후보 술어 인자에는 **기본값을 두지 않는다** — "전부 후보" 가 조용히 들어가면 손글씨 층이 그 아래 모든 도형·이미지의 첫 선택을 가린다. 누락은 컴파일 오류가 된다.
4. 이미 선택된 element 의 재-grab 이 z-order 와 무관하게 우선하는 규칙([ADR-0122](/Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정))은 그대로다 — 본 결정은 첫 선택에서 어느 element 를 고르는지만 정한다.

## Consequences

- (+) 손글씨 아래 도형·이미지를 첫 tap · long-press 로 선택할 수 있다. 뒤로 보낸 element 도 다시 잡힌다.
- (+) 같은 층 겹침에서 시각상 위 element 가 선택된다 — 렌더와 hit 가 같은 순서를 쓴다.
- (+) 선택 가능성의 정의가 한 곳(controller 사상)에만 있어, 새 선택 가능 type 을 추가하면 후보 술어가 함께 따라온다(sealed exhaustive 분기로 컴파일 강제).
- (−) "손글씨 위를 tap 했는데 아래 이미지가 잡힌다" 는 합성 순서와 다른 거동이다 — 손글씨가 선택 불가라는 사실에 기대는 결정이다.
- (−) 손글씨 선택 기능이 생기면 후보 술어(와 그 소비자별 분기)를 이 ADR 과 함께 개정해야 한다 — 그때 손글씨를 후보에 넣으면 A 의 가림 문제가 다시 선택 정책 질문이 된다.
- (−) hit 함수의 모든 소비자(테스트 포함)가 후보 술어를 명시해야 한다 — 호출 형태 변경의 기계적 비용.

## 근거 기록

- Worklog: [Iter01 Investigation 01](https://starpiecenet.atlassian.net/browse/DOCUNOTE-225) D4(Verify 가 방침에서 분리한 UX 정책) · [Iter01 Investigation 02](https://starpiecenet.atlassian.net/browse/DOCUNOTE-225) §2.4(동률 역전 실측 · 소비자 전수) · §4.5(후보 한정의 구조적 필수성) · [Iter01 Planning 01](https://starpiecenet.atlassian.net/browse/DOCUNOTE-225) §2.1.3(후보 술어 형태) · §4 P19
- 관련 결정: [ADR-0132](/Decisions/ADR-0132-overlay겹침순서의겹침층모델과구문서reader관용정규화)(합성 순서 권위) · [ADR-0122](/Decisions/ADR-0122-선택element의pageagnostic조작도달성과첫선택의페이지사각형한정)(self-body 재-grab 우선 — 무대체)
- 후속 기록 (2026-10-18): 첫 선택 후보 술어에 "그 element 의 조작 controller 가 지금 선택 중이 아님" 이 더해졌다(`ElementControllerSet.resolve` — [DOCUNOTE-324](https://starpiecenet.atlassian.net/browse/DOCUNOTE-324), topic `5dd640323`). 이 결정의 범위(미선택 element 의 첫 선택 — 선택 중인 element 는 라이브 기하의 핸들 · 본체 판정이 먼저 잡는다)를 술어로 옮긴 것이라 결정의 골자(손글씨를 가림막으로 두지 않는 후보 한정)는 그대로다. 이미지 자르기 세션처럼 커밋을 미루는 동안 커밋 전 문서 기하로 선택 중인 이미지가 다시 잡히던 것을 막는다([ADR-0276](/Decisions/ADR-0276-이미지자르기모드의회전은croprect를돌리고이미지는화면에고정하며croprect드래그는source안에서옮긴다) 결정 7).
- 후속 기록 (2026-10-20): 손글씨 획 선택이 올가미 경로로 도입됐다([DOCUNOTE-338](https://starpiecenet.atlassian.net/browse/DOCUNOTE-338) — [ADR-0299](/Decisions/ADR-0299-올가미는보이는잉크에일부라도걸친element를고르고종류필터는후보술어로만작동한다) · [ADR-0300](/Decisions/ADR-0300-묶음선택은한페이지소유이며이동은비악화벽과포인터기준페이지전환을따르고변경은다건원자명령하나다), 분석 기점 commit `3ba4c8b39`). 올가미는 탭 첫 선택과 다른 진입(올가미 입력 모드의 다각형 판정)이고 자기 후보 술어(종류 필터)를 넘기며, 탭 첫 선택의 후보 술어(조작 controller 를 가진 type — 손글씨 제외)는 그대로다. Consequences 의 "손글씨 선택 기능이 생기면 후보 술어를 이 ADR 과 함께 개정해야 한다" 는 이 처분으로 닫는다 — 손글씨를 탭 첫 선택 후보에 넣지 않았으므로 A 의 가림 문제는 다시 열리지 않는다.
