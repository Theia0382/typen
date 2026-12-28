# ADR-0001: 클린 아키텍처 + MVVM 채택

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (계층을 앱 전체의 최상위 구분으로 두는 배치 — [ADR-0316](ADR-0316-최상위를Gradle모듈로나누고계층은모듈안에둔다.md) 로 부분 대체. 네 계층(Presentation · Application · Domain · Data)의 이름과 구성 — [ADR-0321](ADR-0321-앱패키지아래의폴더를모듈로삼고모듈안에서층을나눈다.md) 로 부분 대체. 안쪽으로만 의존하는 방향과 MVVM 은 유효하다) |
| 결정일 | 2025-10-07 (확인 가능한 최초 기록일) |
| 이슈 | — |
| 관련 모듈 | 전 모듈 |
| 대체 | — |

## Context

Docunote 는 텍스트 편집·손글씨 입력·Canvas 렌더·파일 I/O 가 한 화면에서 동시에 동작하는 앱이다. 계층 경계가 없으면 편집 로직이 Canvas 를 직접 호출하고 렌더가 파일 포맷을 직접 알게 되어, 어느 한쪽 변경이 나머지 전부를 흔든다.

프로젝트 최초 설계 시점(2025-10-07)에 레이어 구조가 확정됐다. 이 날 HLD 0.3 → 0.10 이 연속 작성됐고 모듈별 LLD(레이아웃·문서관리·UI) 작성이 이어졌다. 다만 **당시 Worklog 는 채택된 구조의 서술만 담고 있고, 기각된 대안의 비교 기록은 확인되지 않는다**. 현재 이 결정을 기록한 유일한 원장 후보는 워크스페이스 `.claude/tech-stack.md` Decision Log #6 이며, 그 항목에도 대안·날짜·근거 문서 링크가 없다.

## Decision Drivers

- 도메인 계층 단위 테스트 커버리지 목표 (60%+) — 순수 JVM 테스트가 가능해야 한다
- 렌더·직렬화·편집 로직의 독립 교체 가능성
- Android 프레임워크 의존을 상위 계층에 격리 (도메인 모델을 플랫폼 무관하게 유지)

## Considered Options

- 확인 불가 — 당시 기록 없음. (`.claude/tech-stack.md` Decision Log #6 은 채택안과 근거만 기재하며 기각 대안을 담지 않는다.)

## Decision Outcome

채택: **Presentation → Application → Domain ← Data 4계층 + MVVM**. 상위 계층만 하위 계층에 의존하고, Data 는 Domain 이 정의한 인터페이스를 구현한다. Domain 계층은 Android 의존을 갖지 않으며, Domain/Data 인터페이스는 플랫폼 무관하게 정의한다.

## Consequences

- (+) 도메인·데이터 로직을 순수 JVM 단위 테스트로 검증할 수 있다
- (+) 구현체 교체가 인터페이스 경계에서 끝난다 (예: 모듈은 `DocumentRepository` 에 의존하고 `.dnote` 구현을 모른다)
- (−) 단순한 조작도 4계층을 통과하는 배선 비용을 치른다
- (−) 계층 규칙은 컴파일러가 강제하지 않는다 — 위반 검출이 리뷰·문서 게이트에 의존한다

## 근거 기록

- `.claude/tech-stack.md` Decision Log #6 (워크스페이스 저장소) — **대안 비교의 1차 근거는 이 항목 외에 없다**
- 초기 HLD 작성 Worklog: /Worklogs/Archive/202510/07/121941-design-architect-HLD0.3버전작성
- 초기 모듈 LLD 작성 Worklog: /Worklogs/Archive/202510/07/182641-design-architect-레이아웃모듈LLD작성
