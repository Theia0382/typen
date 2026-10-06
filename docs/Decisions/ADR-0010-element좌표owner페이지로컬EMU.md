# ADR-0010: element geometry = owner page-local 절대 EMU

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-07-07 (복귀 확정, 후속 정합 2026-07-10) |
| 이슈 | DOCUNOTE-207 |
| 관련 모듈 | Layout, Element Control, Rendering, Gesture |
| 대체 | — |

## Context

PageElement(Stroke / Shape / Image)의 geometry 를 어느 좌표 공간에 저장할지는 **실제로 한 번 전환됐다가 되돌아온** 결정이다.

- 초기 — element geometry 는 owner page 기준 page-local 절대 EMU 다.
- **Iteration 1 (2026-07-07)** — DOCUNOTE-207 이 element 이동 정합을 위해 content-global 로 원자 전환했다 (Stage 1 변환 메서드 신설 → Stage 2 프레임스킵 게이트 폐기 → Stage 3 원자 전환).
- **회귀** — 실기기에서 첫 page 에 그린 도형이 두 번째 page 에 표시되고(증상 A), 조작하면 page 사이를 진동했다(증상 B). **단위 테스트는 2339/2339 GREEN 이었다** — round-trip 테스트가 실 렌더 정합을 가드하지 못한 false-green.
- **Iteration 2 조사** — content-global DELTA 산술 자체는 정합하며, 회귀는 전환이 *드러낸* 세 개의 독립 결함(F1 ephemeral 렌더가 owner pageTop 미가산 / F2 grab seed 의 owner·band 좌표계 불일치 / F3 생성 시 band-local geometry 에 owner 각인)에서 왔음을 특정했다. 세 결함은 전환 이전에도 존재했으나 per-page clamp 와 프레임스킵 게이트가 은폐하고 있었다.
- 결론적으로 owner page-local 절대 EMU 로 복귀하고, 경계 결함 3건을 각각 고쳤다.

## Decision Drivers

- 실기기 element 조작·렌더 정합 (자동 테스트 GREEN 이 정합을 보장하지 못한 실측)
- element 가 소속 page 와 함께 이동·재배치될 때 geometry 가 불변이어야 한다
- 산식 단순성보다 렌더/조작 두 경로의 좌표 공간 일치가 우선

## Considered Options

- A: owner page-local 절대 EMU 유지 + 경계 결함 개별 수정
- B: content-global 절대 EMU 전환 (Iteration 1 이 실제 채택해 구현까지 마쳤다가 되돌린 안)

## Decision Outcome

채택: **A**. element geometry 는 owner page 기준 page-local 절대 EMU 다. 조작 중 좌표 승격이 필요한 경우에도 저장 표현은 page-local 을 유지한다.

## Consequences

- (+) page 재배치·분할·병합에서 element geometry 가 불변으로 남는다
- (−) 렌더 경로가 비대칭으로 남는다 — committed 렌더는 owner `pageTop` 을 가산하고, 조작 중 ephemeral 렌더는 owner pageTop 을 별도로 주입받아야 한다. 이 비대칭이 owner ≠ band 회귀(F1/F2/F3)의 구조적 원천이다
- (−) round-trip 단위 테스트만으로는 이 계약을 가드할 수 없다 — 실 렌더 좌표를 관측하는 가드가 별도로 필요하다

## 근거 기록

- Worklog(전환): [/Worklogs/Archive/202607/07/142725-DOCUNOTE-207-android-developer-Stage1content-global변환메서드신설-Implementation](/Worklogs/Archive/202607/07/142725-DOCUNOTE-207-android-developer-Stage1content-global변환메서드신설-Implementation), [/Worklogs/Archive/202607/07/144124-DOCUNOTE-207-android-developer-Stage3content-global원자전환-Implementation](/Worklogs/Archive/202607/07/144124-DOCUNOTE-207-android-developer-Stage3content-global원자전환-Implementation)
- Worklog(회귀 근본 원인·복귀): [/Worklogs/Archive/202607/07/171027-DOCUNOTE-207-design-architect-Iteration2회귀element좌표공간content-global전환-Investigation](/Worklogs/Archive/202607/07/171027-DOCUNOTE-207-design-architect-Iteration2회귀element좌표공간content-global전환-Investigation) §1.1~1.2
- Worklog(3 Iteration 통합): [/Worklogs/Archive/202607/10/160454-DOCUNOTE-207-design-architect-ownerNotBand-element이동정합-3Iteration통합-Iteration](/Worklogs/Archive/202607/10/160454-DOCUNOTE-207-design-architect-ownerNotBand-element이동정합-3Iteration통합-Iteration)
