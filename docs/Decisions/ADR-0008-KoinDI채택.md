# ADR-0008: Koin DI 채택

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2025-11-19 |
| 이슈 | DOCUNOTE-73 |
| 관련 모듈 | DI / Logging, 전 모듈(배선) |
| 대체 | — |

## Context

의존성 주입은 수동 배선(Application 에서 직접 생성·전달)으로 이루어지고 있었다. 2025-11-19 DI 프레임워크 조사가 수동 DI 현황을 파악하고 Hilt 와 Koin 을 비교했다(`:13`).

비교 결과(`:25-31`): Hilt 는 compile-time 안전성이 우수하지만 빌드 시간이 15~30% 증가하고 학습 곡선이 가파르다. Koin 은 Kotlin DSL 이 직관적이고 빌드 시간 증가가 없지만 runtime DI 라 타입 체크가 약하다.

## Decision Drivers

- Kotlin DSL 친화성과 학습 비용
- 빌드 시간 (1인 프로젝트의 반복 주기)
- NavBackStackEntry 범위의 ViewModel 을 담을 custom scope 지원
- 단계적 마이그레이션 가능성 (수동 DI 를 한 번에 걷어내지 않아도 될 것)

## Considered Options

- A: Hilt — compile-time 안전, 빌드 +15~30%, 학습 곡선 가파름
- B: Koin 단계적 마이그레이션 — 조사의 권장안 (★★★★★ 85/100, `:35`)

## Decision Outcome

채택: **B — Koin**. Phase 1 에서 `DocumentRepository` 만 전환하고, 이후 Domain 엔진 · ViewModel 전체로 단계 확장한다(`:36-38`). 현재는 `EditorScope`(NavBackStackEntry-scoped) + `koinNavViewModel` 까지 사용한다.

## Consequences

- (+) 빌드 시간 증가 없이 배선을 모듈 DSL 로 선언한다
- (+) custom scope 로 Editor 화면 수명에 묶인 ViewModel 집합을 관리한다
- (−) 미등록 의존성이 컴파일이 아니라 실행 시점에 드러난다 — 2025-11-21 앱 크래시 DI 조사가 그 실례다

## 근거 기록

- Worklog: [/Worklogs/Archive/202511/19/225508-DOCUNOTE-73-design-architect-DI프레임워크조사보고서](/Worklogs/Archive/202511/19/225508-DOCUNOTE-73-design-architect-DI프레임워크조사보고서) `:13`, `:25-31`, `:35-38`
- Worklog(runtime 실패 실례): [/Worklogs/Archive/202511/21/131152-DOCUNOTE-92-design-architect-Stage8-앱크래시DI조사](/Worklogs/Archive/202511/21/131152-DOCUNOTE-92-design-architect-Stage8-앱크래시DI조사)
- `.claude/tech-stack.md` Decision Log #8 (워크스페이스 저장소)
