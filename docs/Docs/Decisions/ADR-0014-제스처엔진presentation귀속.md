# ADR-0014: 제스처 엔진 presentation 귀속 (판정 / 라우팅 / 실행 3단 분리)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-06-01 |
| 이슈 | DOCUNOTE-199 (Epic 2 sub-issue) |
| 관련 모듈 | Gesture, Element Control |
| 대체 | — |

## Context

통합 제스처 엔진의 배치는 **목표 자체가 한 번 재정의된** 결정이다.

초기 계획은 엔진을 "완전 도메인화 / 멀티플랫폼 추출 토대 / 플랫폼 독립"으로 지향했고, 직전 차수(`224210`)까지도 `InputMode` 를 도메인으로 이전하는 설계를 담고 있었다. 2026-06-01 최종정합 Planning 이 목표를 **"presentation 안 순수 함수 + androidx-free 어휘"** 로 재정의하고 도메인화 계획을 철회했다.

결정적 근거는 의존 방향이다. 엔진은 `InputMode`(presentation/input)에 의존한다. 레이어 규칙상 application·domain 은 presentation 을 import 할 수 없으므로, 엔진을 application/domain 에 배치하면 **역의존**이 발생한다. 따라서 엔진은 presentation 에 못박힌다.

동시에 "순수성"과 "물리 배치"는 직교 차원으로 분리됐다 — 엔진 어휘가 androidx/Compose 타입에 의존하지 않는 것(순수성)은 유지하되, 도메인 패키지로의 물리 이전(무결성 차원)은 불요하다고 판정했다.

## Decision Drivers

- 레이어 의존 규칙 — application/domain → presentation import 금지
- 순수 JUnit property 기반 테스트 가능성 (부작용 격리)
- 제스처 판정은 View 에 가까운 관심사이므로 도메인 모델 수준의 무결성이 필요 없다
- 미래 마우스·데스크탑 입력을 과설계 없이 흡수할 확장 자리만 남길 것

## Considered Options

- A: `domain/gesture` 배치 + `InputMode` 도메인화 (직전 차수 `224210` 의 설계)
- B: `presentation/gesture` 배치 + `InputMode` presentation/input 잔류

## Decision Outcome

채택: **B**. 부수 확정:

- **D57** — `InputMode` 도메인화 ✗ (presentation/input 잔류)
- **D54=B** — `PageLocalHit` 은 presentation/rendering 잔류. 엔진은 grab base 를 엔진-local record(`PageId` + `PointEMU`, 둘 다 domain)로 보유하며 `PageLocalHit` 을 참조하지 않는다
- **D49=B** — 엔진 어휘의 androidx import 0 유지 (`Point2D` px / `PointEMU` EMU / `PointerKind` enum 만 사용)
- **D45=B** — 엔진은 grab 신호만 내고 변형 산식은 controller 에 위임
- OCP 경계 3개 — 출력 `GestureAction` 은 입력-소스 중립 / viewport 입력을 손가락 개수가 아닌 의도로 격리 / ContextMenu 트리거를 보조 액션으로 추상

역할은 **판정(presentation/gesture) → 라우팅(presentation 어댑터) → 실행(application)** 3단으로 분리한다.

## Consequences

- (+) 엔진이 순수 함수라 전이 매트릭스를 property 기반 순수 JUnit 으로 검증할 수 있다
- (+) 미래 입력 소스는 어댑터로 흡수되고 엔진 전면 재설계가 불필요하다
- (−) "순수한데 왜 domain 이 아닌가"가 반복 질문된다 — 순수성과 배치가 직교한다는 이 판단이 코드에는 드러나지 않는다. 이 ADR 이 그 답의 소유자다
- (−) 제스처 엔진은 현재 Spec 이 없는 모듈이다 (설계 근거가 Worklog 다수에 분산) — 무문서 모듈의 결정이 원장에 먼저 오른 사례다

## 근거 기록

- Worklog(SSoT, 최종정합): [/Worklogs/Archive/202606/01/233338-DOCUNOTE-199-design-architect-Iter2-최종정합Planning](/Worklogs/Archive/202606/01/233338-DOCUNOTE-199-design-architect-Iter2-최종정합Planning) `:26`, `:59`, `:87`, `:164`, `:168`, `:178`, `:180`
- Worklog(철회된 도메인화 계획): [/Worklogs/Archive/202606/01/224210-DOCUNOTE-199-design-architect-Iter2-통합제스처엔진-Planning갱신2-InputMode도메인화](/Worklogs/Archive/202606/01/224210-DOCUNOTE-199-design-architect-Iter2-통합제스처엔진-Planning갱신2-InputMode도메인화)
- Worklog(근본 논의): [/Worklogs/Archive/202606/01/232056-DOCUNOTE-199-design-architect-Iter2-E3통합정리-여정+근본논의](/Worklogs/Archive/202606/01/232056-DOCUNOTE-199-design-architect-Iter2-E3통합정리-여정+근본논의)
- 코드 대응(대조 리비전 `refactor/DOCUNOTE-161-ui-rebuild` @ `0eb9e6e9`): `presentation/gesture/GestureEngine.kt`, `presentation/gesture/DefaultGestureEngine.kt`
