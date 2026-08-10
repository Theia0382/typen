# ADR-0002: Jetpack Compose 전면 전환

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2025-11-05 |
| 이슈 | DOCUNOTE-52 |
| 관련 모듈 | UI, Rendering, Library, Navigation |
| 대체 | — |

## Context

초기 UI 는 Android View 기반이었다 (Activity + 커스텀 View + XML 레이아웃). 2025-11-05 에 Compose 전면 마이그레이션 타당성 분석이 수행됐다.

이 분석 문서는 **자기 자신의 결론을 문서 안에서 한 번 뒤집은 기록**을 함께 담고 있다 — 원본 결론은 "Jetpack Compose 전면 마이그레이션은 권장하지 않음"(`:59-60`)이었고, 120Hz 달성 가능성과 업계 동향을 재검토한 뒤 "전면 마이그레이션을 강력히 권장함"(`:39-40`, 수정된 권장 사항 `:327`)으로 정정됐다. 최종 문서만 읽으면 이 정정 과정이 결론 아래에 남아 있으나, 원본 오류 근거(120Hz 달성 불가 판단)가 무엇이었는지는 이 문서를 직접 열어야만 보인다.

## Decision Drivers

- 선언형 UI 로 인한 코드량·상태 관리 복잡도 감소
- Material 3 디자인 시스템 적용 용이성
- Android 공식 권장 프레임워크 방향 (`:280`)
- 120Hz 목표가 Compose 로 달성 가능한지 — 원본 결론을 뒤집은 핵심 쟁점 (`:191`)

## Considered Options

- A: Android View 유지 (커스텀 View + XML)
- B: Jetpack Compose 전면 전환

## Decision Outcome

채택: **B — Compose 전면 전환**. Library / Editor / Dialog / AppBar 전 화면과 Canvas 레이어까지 Compose 로 구성한다.

## Consequences

- (+) Library·Editor 전 화면이 Compose 로 통일되고 Canvas 레이어도 Compose Canvas 를 쓴다
- (+) Compose Navigation 으로 화면 라우팅·deep link 를 단일 그래프에서 관리한다
- (−) 실시간 손글씨 렌더가 recomposition 경계와 결합해, 이후 실시간 렌더링 경로 재조사가 반복됐다 (예: [/Worklogs/Archive/202511/25/130034-DOCUNOTE-50-design-architect-실시간렌더링조사](/Worklogs/Archive/202511/25/130034-DOCUNOTE-50-design-architect-실시간렌더링조사))

## 근거 기록

- Worklog: [/Worklogs/Archive/202511/05/173312-DOCUNOTE-52-design-architect-Compose-마이그레이션-타당성-분석](/Worklogs/Archive/202511/05/173312-DOCUNOTE-52-design-architect-Compose-마이그레이션-타당성-분석)
- `.claude/tech-stack.md` Decision Log #1 (워크스페이스 저장소)
