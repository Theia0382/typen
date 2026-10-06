# ADR-0012: 명령 dispatch SSoT (keystone ②)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-05-31 |
| 이슈 | DOCUNOTE-161 (Epic 2) |
| 관련 모듈 | Element Control, Text Editor, UI |
| 대체 | — |

## Context

Editor UI 전면 재구축(Epic 2)이 확정한 두 keystone 계약 중 나머지 하나다.

재구축 이전에는 도형·이미지 변형과 스타일 변경이 서로 다른 caller 에서 각자 상태를 갱신했다. 이렇게 되면 (a) Undo/Redo 가 어떤 변경을 하나의 group 으로 묶을지 판단할 지점이 없고, (b) 같은 의미의 조작이 경로마다 다른 부수효과(자동 저장 트리거·레이아웃 무효화)를 갖게 된다.

Epic 분해는 이 계약을 sub-issue **E2**(`EditorCommand.ReplaceOverlay` 신설 + transform/style caller 7개 dispatch 정합)로 두고, 조작 path 재정비(E3)의 **출발점**으로 배치했다.

## Decision Drivers

- Undo / Redo 의 group commit 이 성립하려면 상태 변경이 단일 관문을 통과해야 한다
- 자동 저장·레이아웃 무효화 같은 부수효과가 조작 경로별로 갈라지면 안 된다
- 제스처 엔진의 판정 결과가 실행으로 넘어가는 경계를 하나로 두어야 3단 분리(판정/라우팅/실행)가 닫힌다

## Considered Options

- A: caller 가 각자 도메인 상태를 직접 갱신 (재구축 이전 형태)
- B: `EditorViewModel` 의 명령 dispatch 를 단일 관문(SSoT)으로 두고 모든 상태 변경을 `EditorCommand` 로 표현

## Decision Outcome

채택: **B**. 모든 편집·변형·스타일 변경은 `EditorCommand` 로 표현되어 `EditorViewModel.dispatch` 단일 관문을 통과한다. 제스처 엔진은 판정만 하고, 실행은 Application 계층이 명령으로 수행한다.

## Consequences

- (+) Undo/Redo group commit 과 debounce 버퍼링이 단일 지점에서 성립한다
- (+) 조작의 종류가 늘어도 부수효과 배선은 한 곳에서만 관리된다
- (−) 신규 조작마다 명령 타입 확장이 필요하다 — 가벼운 UI 상태 변경까지 명령으로 만들 유인이 생기므로 명령/뷰 상태의 경계 판단이 상시 필요하다

## 근거 기록

- Worklog(조사): [/Worklogs/Archive/202605/31/182913-DOCUNOTE-161-design-architect-Inv2명령dispatch정합](/Worklogs/Archive/202605/31/182913-DOCUNOTE-161-design-architect-Inv2명령dispatch정합)
- Worklog(Epic 분해, keystone ② = E2): [/Worklogs/Archive/202605/31/193811-DOCUNOTE-161-design-architect-PlanningB-subissue분해](/Worklogs/Archive/202605/31/193811-DOCUNOTE-161-design-architect-PlanningB-subissue분해) `:21`, `:29`, `:62`
- 코드 대응(대조 리비전 `refactor/DOCUNOTE-161-ui-rebuild` @ `0eb9e6e9`): `domain/editor/EditorCommand.kt`
