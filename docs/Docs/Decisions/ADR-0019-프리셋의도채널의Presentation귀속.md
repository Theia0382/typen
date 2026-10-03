# ADR-0019: 프리셋 의도 채널의 Presentation 귀속 (도메인 preset 필드 비영속)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-08-02 |
| 이슈 | DOCUNOTE-203 (방향 확정) → DOCUNOTE-219 (구현) |
| 관련 모듈 | Layout, Text Editor, UI |
| 대체 | — |

## Context

`PageSizePreset`/`MarginPreset` 은 페이지 크기·여백의 표시 라벨을 파생하는 Presentation 전용 enum 이다. `PageSettings`(v2 Page-First 도메인 모델)는 `pageSize`/`margins`/`orientation` 3 필드만 가지며 두 enum 을 가리키는 `preset` 필드를 두지 않는다 — 사용자가 고른 프리셋 "의도"는 문서에 영속되지 않고, Presentation 이 현재 크기/여백 값으로부터 매번 다시 판정(`fromDimensions`/`fromMargins`)한다.

이 설계가 명시적으로 결정된 시점은 `DOCUNOTE-203` Iteration 10 이다 (결정 원문 D138 — [Iteration10 원장 30항목 원인규명 Investigation](/Worklogs/Archive/202608/02/013450-DOCUNOTE-203-architect-Iteration10-원장30항목원인규명-Investigation) §5.6). 당시 LAYOUT 탭 프리뷰 채널 검증 중 "CUSTOM 프리셋에 도달할 수 없다"는 결함(I10-29 — 같은 Worklog §5.6)이 발견됐고, 원인은 정확히 이 설계의 귀결이었다 — Presentation 이 파생값만 표시하고 명시 상태를 갖지 않아, 사용자가 "사용자 정의"를 골라도 다음 재구성에서 파생 판정이 그 선택을 즉시 덮어썼다(근본 원인 실측: [DOCUNOTE-219 Investigation](/Worklogs/2xx/21x/DOCUNOTE-219/Iter01-Investigation-01-LayoutTab사용자정의프리셋도달불가조사) §4.3). `DOCUNOTE-203` 은 수정 **방향**(D138=A)만 확정하고 실 코드 변경은 후속 이슈로 미뤘으며([Iteration10 오라클정정모델폐쇄설계 Planning](/Worklogs/Archive/202608/02/161453-DOCUNOTE-203-architect-Iteration10-오라클정정모델폐쇄설계-Planning) D138 행), `DOCUNOTE-219` 가 그 후속 이슈로서 Presentation `rememberSaveable` 명시 preset 상태를 실제로 구현했다 (commit `7f05ff1d`).

## Decision Drivers

- 실질 대안이 3 개였다 (아래 Considered Options)
- 대안 C(도메인 필드 재도입)로의 역전은 v2 Page-First 모델의 "PageSettings 는 최소 시그니처(3 필드)" 설계 규약과 `.dnote` 직렬화 스키마 양쪽에 파급되어 되돌리기 비용이 크다
- "왜 preset 선택이 저장되지 않는가 / 왜 도메인에 preset 필드가 없는가"는 이 설계를 모르는 채로 마주치면 반복적으로 물을 수밖에 없는 질문이다 — `DOCUNOTE-219` 버그 자체가 이 질문에 대한 답을 코드에서 찾지 못해 발생한 사례이며, 관련 KDoc 이 실제로 v1 시절의 허위 wire 계약 서술을 남기고 있어 오판을 유발했다 (`DOCUNOTE-219` Investigation §4.3)

## Considered Options

- **A. Presentation 명시 상태 도입**: `rememberSaveable` 로 사용자가 고른 preset 을 보유하고, 파생값은 초기 seed 로만 사용한다. 도메인·`.dnote` 무영향.
- **B. 입력 필드 상시 노출**: 프리셋 드롭다운 대신 mm 입력 필드를 항상 보여 CUSTOM 상태 자체를 없앤다. LAYOUT 패널 행 수 증가 + 프리뷰 채널의 2-stage(LAYOUT_DEFAULT/LAYOUT_CUSTOM_MARGIN) 구조·stage 수 계약에 파급되어 기각.
- **C. 도메인 preset 필드 재도입**: v1 방식으로 회귀. `PageSettings` v2 최소 시그니처 규약을 깨고 `.dnote` 스키마에 필드를 추가해야 해 UI 결함 수정 범위를 크게 넘어서 기각.

## Decision Outcome

채택: **A**. Presentation 계층에 명시 preset 상태를 두고, 도메인 `PageSettings` 는 preset 을 모른다. 이 상태는 세션(문서가 열려 있는 동안) 동안만 유효하며 문서 재로드 시 파생 판정으로 재-seed 된다.

## Consequences

- (+) `PageSettings` v2 최소 시그니처 규약과 `.dnote` 스키마가 무변경으로 유지된다
- (+) 도메인 순수성 유지 — preset 은 UI 표시 문제이지 문서 데이터가 아니다
- (−) **수용된 비용**: preset 선택은 `.dnote` 왕복을 넘지 못한다(저장 필드가 없으므로). 문서를 저장했다 다시 열면 명시 선택은 사라지고 파생 판정으로 되돌아간다 — 이 한계는 대안 B/C 기각과 함께 의도적으로 받아들인 것이며, 재로드 후 복원 요구는 이 결정과 정면으로 모순된다
- (−) Presentation 이 명시 상태를 갖지 않으면(구현 누락) 정확히 `DOCUNOTE-219` 버그가 재발한다 — 이 결정을 모르는 채 관련 코드를 수정하면 같은 결함을 다시 만들 위험이 있다. 완화책: 관련 KDoc(`PageSizePreset`/`MarginPreset`)에 비영속 정책을 명문화(commit `5e60def8`)하고, 회귀 테스트(`LayoutTabPresetDropdownTest`)로 UI 상호작용 경로를 고정했다(commit `1caaeab4` 최초 작성 → `7f05ff1d`·`9ce8a2b1` 확장)
- (−) 위 완화책에서 **회귀 가드의 실효 검출력이 확정된 시점은 commit `5d3a2b4c`** 다 — `1caaeab4`·`7f05ff1d`·`9ce8a2b1` 은 가드의 최초 작성·확장 앵커이며, 그 시점의 가드는 "CUSTOM 이 값 채널 콜백을 발화하지 않는다" 와 "clamp 결선의 **호출부**" 를 아직 검출하지 못했다(검출력 결함 3 건). 실제 검출력은 `5d3a2b4c` 가 신설한 G1-b(값 채널 격리) · G5-a/G5-b(호출부 실클릭) · T5 경계/totality 케이스에서 들어왔고, 용지 열거 완전성(CUSTOM 을 제외한 5 종이 모두 열거된다)은 commit `07494318` 이 추가로 고정했다. 이 결정을 재검토하는 독자가 완화책의 유효 범위를 앞선 커밋 기준으로 오판하지 않도록 앵커를 명시한다

## 근거 기록

- Worklog(결정 원문 — D138 옵션 표): [/Worklogs/Archive/202608/02/013450-DOCUNOTE-203-architect-Iteration10-원장30항목원인규명-Investigation](/Worklogs/Archive/202608/02/013450-DOCUNOTE-203-architect-Iteration10-원장30항목원인규명-Investigation) §5.6 (D138)
- Worklog(방향 확정 — D138=A, 별도 이슈 위임): [/Worklogs/Archive/202608/02/161453-DOCUNOTE-203-architect-Iteration10-오라클정정모델폐쇄설계-Planning](/Worklogs/Archive/202608/02/161453-DOCUNOTE-203-architect-Iteration10-오라클정정모델폐쇄설계-Planning) (D138 행)
- Worklog(구현 + 버그 근본원인 실측): [/Worklogs/2xx/21x/DOCUNOTE-219/Iter01-Investigation-01-LayoutTab사용자정의프리셋도달불가조사](/Worklogs/2xx/21x/DOCUNOTE-219/Iter01-Investigation-01-LayoutTab사용자정의프리셋도달불가조사) §4.3, §5.1
- Worklog(소급 등재 판단): [/Worklogs/2xx/21x/DOCUNOTE-219/Iter01-Planning-01-LayoutTab명시프리셋상태설계](/Worklogs/2xx/21x/DOCUNOTE-219/Iter01-Planning-01-LayoutTab명시프리셋상태설계) §5
