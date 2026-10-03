# ADR-0056: 저장 실패 Snackbar 의 상주 표출 계약 (action 은 continuation 을 재개하지 않는다)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-08-31 |
| 이슈 | DOCUNOTE-249 |
| 관련 모듈 | UI 조립 (Editor) |
| 대체 | — |

## Context

Editor 의 세션 내 저장 실패는 하단 Snackbar 로 통지되며, 그 안의 action("지금 저장")이 사용자 개시 1회 수동 저장의 1차 동선이다([ADR-0048](/Docs/Decisions/ADR-0048-사용자개시1회수동저장액션도입)). 종전 구현은 action 탭이 Snackbar 를 소거(라이브러리 continuation 재개)한 뒤 저장 완주를 기다려 최신 상태를 재평가하고, 같은 실패면 다시 표출하는 "표출 세션 루프" 로 action 재공급을 달성했다.

실기기 검증에서 이 재표출이 결함 조건으로 실현됐다. 라이브러리는 `showSnackbar` 호출마다 새 항목으로 취급해 등장 애니메이션(지연 + 페이드 인, 중심 기준 축소 0.8→1.0)을 재생하고, Compose 히트테스트는 투명도를 보지 않고 레이어 변환의 역행렬로 좌표를 사상한다. 지속 실패 국면에서 같은 자리를 반복 탭하는 사용자의 탭은 약 225ms 동안 축소 전 정착 위치에서 우측으로 밀려, action 바로 오른쪽에 간격 없이 붙은 dismiss(X)로 결정론적으로 사상됐다. 사용자 의도와 무관한 dismiss 가 같은 편집분의 재시도 수단을 닫았다.

재표출을 없애는 방법은 표출을 재생성하지 않는 것뿐이다. 라이브러리에는 표시 중 갱신 API 가 없으나, host 의 content 슬롯과 `SnackbarVisuals`·`showSnackbar(visuals)` 는 공개 확장점이다.

## Decision Drivers

- 원인 제거 — 오탭 창은 "재시도마다 재생성" 의 부산물이며, 탭을 삼키거나 X 를 없애는 안은 증상만 가린다.
- 안정 상주 계약([ADR-0053](/Docs/Decisions/ADR-0053-표출정체성과억제해제정체성의분리계약))의 완결 — "1회 표출로 안정 상주" 가 재공급을 재표출로 구현한 선택에 의해 225ms 씩 깨져 왔다.
- 선행 계약 무역전 — 실행 수명([ADR-0050](/Docs/Decisions/ADR-0050-사용자개시저장의장수명scope실행계약))·억제 축(ADR-0053)·표면 이중화([ADR-0054](/Docs/Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개))를 그대로 두고 표출 기구만 바꾼다.
- BOM 내성 — 라이브러리 비공개 상수(애니메이션 시간·축소율)를 복제하지 않는다.

## Considered Options

- A: **상주 표출** — host content 를 앱이 소유하고 action 은 hoist 된 위임을 직접 실행한다(continuation 미재개). 재시도 결과는 상태 투영 스트림이 표출에 반영한다.
- B: **actionable 시 dismiss 제거** — 오탭 결과는 사라지나 재표출·창·닫기 불가가 남는다.
- C: **등장 구간 포인터 게이트** — 창 안 탭을 소비한다. 비공개 상수 결합 또는 미실측 측정 경로, 정착 후 인접 오탭은 못 막는다.
- D: **수용** — 절차·문서만 보강한다.

## Decision Outcome

채택: **A**. 계약은 네 지점이 분담한다.

1. **표출 descriptor** — 표출 seam 이 투영 `Show` 로부터 만드는 값(`SaveFailureSnackbarVisuals` — 문면·action 라벨·dismiss affordance·무기한)이며 `Show` 의 순수 함수다. 투영은 프레임워크 무의존을 유지한다.
2. **공유 host content** — `when (visuals)` 2분기: 이 descriptor 면 앱 content(action 은 hoist 위임 직접 호출, `enabled` 는 host 가 투영 actionable 로 산출해 하향, X 는 라이브러리 기본 배치 그대로 `dismiss()`), 그 외(재진입 마커 등)는 라이브러리 기본 렌더. content 는 descriptor 와 하향된 활성값만 읽고 상태를 해석하거나 문면을 재조립하지 않는다.
3. **seam** — `showSnackbar(visuals)` 1회. 반환은 dismiss(X·접근성 semantics) 또는 상류 취소뿐이며 action 복귀 경로가 없다. dismiss 억제·재무장(ADR-0053)은 그대로다.
4. **재시도 결과 반영** — 성공은 투영 `Hide` 로 소거, 같은 확정값 재실패는 접혀 인스턴스 유지, 다른 확정값은 새 표출로 교체. 문면·action 가용성이 바뀌는 교체와 dismiss 후 재무장 재표출에는 등장 창이 남는다 — 이 계약이 없애는 것은 "재시도 실패·동일 확정값에서의 재생성" 이다.

## Consequences

- (+) 재시도 실패 경로에서 표출 재생성이 0 이 되어 등장 창의 결정론적 오탭이 소멸하고, 안정 상주 계약이 action 경로까지 완결된다.
- (+) seam 에서 저장 완주 대기·프레임 배리어·재평가 가드가 사라진다 — 위임 실행 지점이 host content 로 옮겨가고 위임처는 여전히 단일 hoist 다.
- (+) 공개 API 만 사용한다.
- (−) 표출 descriptor(개시 시점 동결)와 action 활성(재구성마다 라이브)이 서로 다른 시간축을 갖는다 — Saving·미확정 구간의 일시 비활성은 의도된 완충이며 방벽은 저장 뮤텍스다.
- (−) X 와 action 의 무간격 인접(라이브러리 기본 배치)은 유지된다 — 정착 상태의 경계 인접 오탭은 **수용된 잔여**이며, 그 국면의 재시도 수단은 AppBar Error 팝업(ADR-0054)과 재무장(ADR-0053)이 담당한다.
- (−) 표출 교체 경로에는 등장 창이 남는다 — 표출 정체성은 문면과 action 가용성으로 이뤄지고 문면은 스냅샷 보존 판정을 담으므로, 지속 실패 중 보존 판정이 뒤집히면 새 표출로 교체되며 그 등장 구간의 오탭 성질이 그대로 재현된다. 이 계약이 없애는 것은 재시도 실패·동일 확정값에서의 재생성이지 모든 재생성이 아니다 — 교체 경로의 회수 수단 역시 AppBar Error 팝업이다.
- (−) 표출 렌더 소유가 라이브러리 기본 content 에서 앱으로 옮겨져 시각 동등성(바깥 여백·action 색·닫기 아이콘·문면) 유지 책임이 앱에 생긴다.
- 실행 하네스는 라이브러리 `performAction()` 합성이 아니라 실 host content 의 클릭으로 탭을 재현해야 한다 — 전자는 프로덕션에 없는 경로다.

## 근거 기록

- Worklog: [Iter04 Investigation](/Worklogs/2xx/24x/DOCUNOTE-249/Iter04-Investigation-01-재표출애니메이션창X오탭조사) §2.3~§2.6(물리 실측)·§3.1(기전 A/B)·§5.2(기계적 성립)·§6.1 D20 · [Iter04 Planning](/Worklogs/2xx/24x/DOCUNOTE-249/Iter04-Planning-01-상주표출계약과억제기준선전진설계) §2.1~§2.7
- 사용자 확정: 2026-08-31 (D20 = Option A, D21 = Option A′ — X 존치·배치 분리 미도입·기전 B 수용)
- 관련 결정: [ADR-0048](/Docs/Decisions/ADR-0048-사용자개시1회수동저장액션도입) · [ADR-0050](/Docs/Decisions/ADR-0050-사용자개시저장의장수명scope실행계약) · [ADR-0053](/Docs/Decisions/ADR-0053-표출정체성과억제해제정체성의분리계약) · [ADR-0054](/Docs/Decisions/ADR-0054-저장실패재시도표면의이중화AppBar팝업중개) — 전부 무역전 · [ADR-0057](/Docs/Decisions/ADR-0057-억제기준선의표출기간추적) (이 계약이 넓힌 국면을 처리하는 결정)
