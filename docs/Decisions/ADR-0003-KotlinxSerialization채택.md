# ADR-0003: Kotlinx Serialization 채택 (Gson 폐기)

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2025-10-14 |
| 이슈 | — |
| 관련 모듈 | Document Management |
| 대체 | — |

## Context

문서 직렬화 라이브러리는 **한 번 채택됐다가 7일 만에 역전된 결정**이다.

- 2025-10-07 문서관리 모듈 LLD 초판은 §7 을 통째로 "Gson over kotlinx.serialization" 이라는 제목으로 두고 **Gson 을 명시 채택**했다(`:303-308`). 근거는 "성숙도 및 안정성 — Gson 은 오래되고 검증된 라이브러리"였다.
- 2025-10-14 LLD v0.2 가 "Gson → Kotlinx Serialization 으로 변경"을 기록한다(`:55`, `:108` Kotlinx Serialization 채택, `:201` 선택 이유).

**역전은 설계 문서 수준이며 구현이 Gson 으로 간 적은 없다** — LLD v0.2 는 "Gson 은 v0.1 설계 문서에만 언급되었고 실제로는 미사용"이라고 기록한다(`:203`).

현행 문서만 보면 Gson 이 한때 정식 채택안이었다는 사실이 드러나지 않는다.

## Decision Drivers

- Kotlin 전용 라이브러리로 reflection 사용 최소화 · 컴파일 타임 타입 안전성
- `.dnote` 스키마 진화 대응 (`ignoreUnknownKeys` 기반 forward 호환)
- 대용량 문서의 stream 처리 (`encodeToStream` / `decodeFromStream`)
- 향후 Kotlin Multiplatform 확장 여지

## Considered Options

- A: Gson (LLD 초판이 실제로 채택했던 안 — 성숙도·안정성 근거)
- B: Kotlinx Serialization

## Decision Outcome

채택: **B — Kotlinx Serialization**. `.dnote` 의 `manifest.json` / `document.json` 직렬화 전체가 이 라이브러리로 수행된다.

## Consequences

- (+) 커스텀 serializer 로 스키마 역호환을 명시적으로 관리할 수 있다 (`FontFamilySerializer` 의 String ↔ enum 변환)
- (+) `ignoreUnknownKeys = true` 로 상위 버전 `.dnote` 를 Loose 호환 로드한다
- (−) reflection 기반 자유도가 없어 부모 참조 복원 등은 별도 처리를 요구한다 (LLD v0.2 `:118`)

## 근거 기록

- Worklog(초판, Gson 채택): [/Worklogs/Archive/202510/07/183613-design-architect-문서관리모듈LLD작성](/Worklogs/Archive/202510/07/183613-design-architect-문서관리모듈LLD작성) `:303-308`
- Worklog(역전, Kotlinx 전환): [/Worklogs/Archive/202510/14/093422-Claude-문서관리모듈-LLD-v0.2-작성](/Worklogs/Archive/202510/14/093422-Claude-문서관리모듈-LLD-v0.2-작성) `:55`, `:108`, `:201`, `:203`(Gson 코드 미반영 기록)
- `.claude/tech-stack.md` Decision Log #2 (워크스페이스 저장소)
