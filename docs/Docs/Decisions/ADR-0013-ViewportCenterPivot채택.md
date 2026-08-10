# ADR-0013: Viewport center-pivot 채택 (origin=0 봉인 폐기)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-06-04 (재확정 2026-06-07) |
| 이슈 | DOCUNOTE-205 (도입), DOCUNOTE-201 (재확정) |
| 관련 모듈 | Layout, Rendering, Gesture |
| 대체 | — |

## Context

Viewport 변환의 pivot(변환 원점)을 화면 좌상단으로 고정할지 화면 중앙에 둘지에 대한 결정이며, **역전 이력과 그 역전이 실제로 오답 권고를 유발한 사례**를 함께 가진다.

- renderer Spec 계보의 불변식 `INV-D` 는 `TransformOrigin(0,0)` 고정을 계약으로 선언하고 있었다.
- **2026-06-04** — DOCUNOTE-205 Stage 12(commit `b3ae9727`, "EditorCanvas graphicsLayer transformOrigin → viewport 중앙 screen pivot")가 pivot 을 화면 중앙으로 전환했다. 이는 우발적 회귀가 아니라 **실기기에서 확정된 UX 버그(축소 시 페이지가 좌상단으로 collapse)를 해소한 의도적 좌표계 재정식화**다.
- **2026-06-07** — DOCUNOTE-201 1차 Investigation 이 이 이력을 모른 채 `D-201-5=A`(origin=0 회귀)를 권고했다. 근거는 stale 한 spec 의 `INV-D` 였다.
- 같은 날 **git 커밋 고고학 전용 2차 Investigation** 을 별도로 돌려 도입 지점을 `b3ae9727` 로 특정하고, 권고를 `B`(center-pivot 유지 + spec 갱신)로 뒤집었다.

오답 권고의 직접 원인은 구버전 spec 파일이 폐기 표시 없이 현행판과 같은 디렉토리에 공존한 것이다 — `INV-D` 의 의미가 두 파일에서 정반대였고 서로를 언급하지 않았다.

## Decision Drivers

- 진입 fit 과 가장자리 핀치 축소에서 scale 에 무관하게 중앙이 보존돼야 한다 (origin=0 에서는 `c = offset + P/scale` 이라 scale 마다 offset 재산출이 필요 — 205 가 band-aid 로 판정한 구조)
- 실기기에서 확인된 UX 버그를 재발시키지 않을 것
- SSoT 위계 — stale 한 spec 보다 라이브 코드가 우선하며, 코드를 spec 으로 되돌리기보다 spec 을 코드로 갱신한다

## Considered Options

- A: `origin=0` 봉인/회귀 — spec `INV-D` 명문 계약과 정합하고 provider·fraction·4-arg overload 를 동시에 소거(KISS)
- B: center-pivot 유지 + spec 갱신 — 라이브 동작 보존, `INV-D` 를 center-pivot 모델로 갱신

## Decision Outcome

채택: **B**. `INV-D` 의 origin=0 근거("centroid → offset 흡수로 비-0 불필요")는 4일 뒤 실기기 버그로 이미 반증됐다. A 는 205 가 해결한 collapse 를 재발시킬 구조적 위험을 갖는다.

## Consequences

- (+) 진입 fit·가장자리 핀치 축소에서 scale-불변 중앙이 구조적으로 보존된다
- (−) forward / inverse 5개 경로가 pivot 항을 공유한다 — 어느 하나만 origin=0 로 되돌리면 정합이 깨진다
- (−) `origin=0` 회귀는 이후에도 "spec 대로 고치는 것"처럼 보이는 함정으로 남는다. 이 ADR 이 그 함정의 명시 표지다

## 근거 기록

- commit: `b3ae9727` — `[DOCUNOTE-205] Stage 12: EditorCanvas graphicsLayer transformOrigin → viewport 중앙 screen pivot` (2026-06-04)
- Worklog(도입): [/Worklogs/Archive/202606/04/104152-DOCUNOTE-205-android-developer-Stage12-forward-pivot-전환-Implementation](/Worklogs/Archive/202606/04/104152-DOCUNOTE-205-android-developer-Stage12-forward-pivot-전환-Implementation)
- Worklog(오답 권고): [/Worklogs/Archive/202606/07/214325-DOCUNOTE-201-design-architect-정변환통합-Investigation](/Worklogs/Archive/202606/07/214325-DOCUNOTE-201-design-architect-정변환통합-Investigation) `:176`(C3 계승 선언), `:206`(D-201-5 절), `:210`(권장 A 본문)
- Worklog(고고학·역전): [/Worklogs/Archive/202606/07/223712-DOCUNOTE-201-design-architect-정변환통합-Investigation통합2](/Worklogs/Archive/202606/07/223712-DOCUNOTE-201-design-architect-정변환통합-Investigation통합2) §2, §4 (`D-201-5` 재권고 B)
- 문서 원인 실측: [/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측](/Worklogs/2xx/23x/DOCUNOTE-232/Iter01-Investigation-03-문서소비실패실측) P4
