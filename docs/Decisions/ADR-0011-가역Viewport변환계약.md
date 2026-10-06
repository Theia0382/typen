# ADR-0011: 가역 Viewport 변환 계약 (keystone ①)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-05-31 |
| 이슈 | DOCUNOTE-161 (Epic 2), 구현 DOCUNOTE-201 |
| 관련 모듈 | Layout, Rendering |
| 대체 | — |

## Context

Editor UI 전면 재구축(Epic 2)의 Phase A 조사 5단계는 재구축 전체가 딛고 설 **2개의 keystone 계약**을 확정했다. 그 하나가 좌표·변환 계약이다.

당시 문제는 정변환(content → screen)의 권위가 여러 지점에 흩어져 있었다는 것이다. 호출부마다 자체 산식을 보유하면 zoom·pan·pivot 항 중 하나만 어긋나도 화면과 히트테스트가 서로 다른 좌표를 믿게 되고, 그 어긋남은 화면상 미세 오차로만 나타나 자동 테스트를 통과한다.

Epic 분해는 이 계약을 sub-issue **E5**(TransformState 정변환 단일 권위 통합 + 가역성/시각 회귀)로 두고, 계약 문서 sub-issue(E1)를 그 선행으로 배치했다.

## Decision Drivers

- 화면 표시 좌표와 입력 히트테스트 좌표가 같은 산식에서 나와야 한다
- forward / inverse 가 서로의 역이어야 한다 (round-trip 가역성)
- 120Hz 목표 — 변환은 프레임마다 실행되므로 단일 경로로 수렴해야 최적화 지점도 하나가 된다

## Considered Options

- A: 호출부 분산 산식 유지 (각 소비처가 필요한 변환을 직접 계산)
- B: `TransformState` 를 정변환 단일 권위로 통합하고, forward/inverse 가역성을 계약으로 강제

## Decision Outcome

채택: **B**. 정변환의 유일 권위는 `TransformState` 이며, 모든 소비처(렌더 합성·입력 좌표 해석·컬링)는 이 권위를 소비한다. 신규 변환 클래스·레이어를 별도로 도입하지 않는다. 가역성은 property 기반 단위 테스트로 기계 강제한다.

## Consequences

- (+) 가역성이 테스트로 상시 강제된다 (`domain/layout/TransformStateRoundTripPropertyTest.kt`)
- (+) pivot 모델 변경(ADR-0013)이 단일 지점 변경으로 전 경로에 전파된다
- (−) 계약의 정본이 renderer Spec §8.5~8.6 에 있는데 **"왜 renderer Spec 인가"가 어느 문서에도 없다** — 조사 실측에서 이 계약에 도달하기까지 문서 11개·9,567줄을 거쳤다

## 근거 기록

- Worklog(조사): [/Worklogs/Archive/202605/31/185843-DOCUNOTE-161-design-architect-Inv4표현path좌표변환](/Worklogs/Archive/202605/31/185843-DOCUNOTE-161-design-architect-Inv4표현path좌표변환)
- Worklog(Epic 분해, keystone ① = E5): [/Worklogs/Archive/202605/31/193811-DOCUNOTE-161-design-architect-PlanningB-subissue분해](/Worklogs/Archive/202605/31/193811-DOCUNOTE-161-design-architect-PlanningB-subissue분해) `:20-21`, `:32`, `:107`
- Worklog(구현 종결): [/Worklogs/Archive/202606/08/114226-DOCUNOTE-201-design-architect-정변환통합-Iteration](/Worklogs/Archive/202606/08/114226-DOCUNOTE-201-design-architect-정변환통합-Iteration)
- 도달 비용 실측: [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측) 시나리오 B
