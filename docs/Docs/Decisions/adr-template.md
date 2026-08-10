# ADR 템플릿 — 아키텍처 결정 기록 작성 규약

ADR(Architecture Decision Record)은 "왜 그렇게 결정했는가"를 소유하는 기록이다. 무엇을 보장하는가는 2층 [Spec](/Docs/Specs) 이, 결정의 이유는 이 원장이 담당한다.

새 결정을 등재할 때는 아래 [템플릿 본문](#템플릿-본문)을 복사해 `{…}` 를 치환하고, 같은 작업에서 [ADR 인덱스](/Docs/Decisions)에 행을 추가한다.

## 작성 규율

- **번호**: `ADR-NNNN` 4자리. 전 프로젝트 전역 유일하며 영구히 재사용하지 않는다. 파일명은 `ADR-NNNN-{한글영숫자요약}.md` (Worklog 요약과 같은 문자 집합 — 공백·특수문자 금지).
- **등재 기준**: 실질 대안이 2개 이상이었고, 다음 중 하나 이상에 해당하는 결정만 등재한다 — 되돌리기 비쌈 / 모듈 횡단 규약 / 6개월 뒤 이유를 묻게 될 결정. 지역적 구현 선택은 등재하지 않는다 (쓰기만 하고 읽히지 않는 원장 방지).
- **라이프사이클**: `Accepted → Superseded by ADR-NNNN` 또는 `Deprecated`. `proposed` 상태는 두지 않는다 — 등재 시점이 사용자 확정 직후이므로 작성 시 이미 Accepted 다.
- **불변 규율**: Accepted ADR 의 본문은 불변이다. 결정이 뒤집히면 기존 ADR 을 고치지 않고 새 ADR 을 작성한 뒤, 구 ADR 의 **상태 행과 대체 행만** 갱신한다. 이 두 행의 갱신은 불변 원칙의 명시 예외이며, 원장이 낡는 유일한 경로(superseded 미표시)를 막는 장치다.
- **인덱스 동시 갱신**: ADR 파일 신설·상태 전이는 [ADR 인덱스](/Docs/Decisions)의 행 추가·갱신과 항상 같은 작업에서 수행한다.
- **자기완결**: Context 는 이 파일만 읽어도 이해되게 쓴다. 다른 문서를 열어야 성립하는 서술을 두지 않는다.

### 소급 등재 규약

과거 결정을 사후 등재할 때만 적용한다.

1. **공란 대신 명시적 부재 표기**: 당시 기록이 확인되지 않는 절(Considered Options / Decision Drivers / Consequences 등)은 비워 두거나 그럴듯하게 채우지 않고 **"확인 불가 — 당시 기록 없음"** 이라고 적는다. Context·Consequences 의 각 사실 주장에는 Worklog 경로 또는 commit SHA 를 병기하고, 1차 근거를 찾지 못한 항목은 그 사실을 본문에 명기한다. 추정 서술은 금지한다.
2. **등재 기준의 한정 적용**: 소급분은 "실질 대안 2개 이상"을 사후 입증할 수 없는 경우가 많다. 소급분에 한해 기준을 **"지금도 유효하고, 되돌리기 비싸거나 모듈 횡단"** 으로 한정 적용하며, 그 판정 근거를 인덱스의 등재 사유로 남긴다.

### MADR 대비 축약

- Confirmation(결정 준수 검증) 절은 선택 사항으로 둔다 — 준수 검증은 테스트와 문서 게이트가 담당한다.
- Pros/Cons 상세 표는 Considered Options 의 한 줄 요약으로 축약한다.

## 템플릿 본문

````markdown
# ADR-{NNNN}: {결정을 명사구로 — 예: 자체 벡터 브러시 엔진 채택}

| 항목 | 내용 |
|---|---|
| 상태 | Accepted / Superseded by [ADR-{MMMM}](/Docs/Decisions/ADR-{MMMM}-{요약}) / Deprecated |
| 결정일 | {YYYY-MM-DD} |
| 이슈 | DOCUNOTE-{xxx} (해당 없으면 —) |
| 관련 모듈 | {모듈 태그, 복수 가능} |
| 대체 | Supersedes [ADR-{LLLL}](/Docs/Decisions/ADR-{LLLL}-{요약}) (없으면 —) |

## Context
{결정을 강제한 상황·문제. 3~10줄, 자기완결 — 이 파일만 읽어도 이해되게}

## Decision Drivers
- {결정을 민 힘 — 품질 목표·제약·실측 근거}

## Considered Options
- A: {…}
- B: {…}

## Decision Outcome
채택: {옵션}. {핵심 근거 1~3줄}

## Consequences
- (+) {…}
- (−) {…}

## 근거 기록
- Worklog: [{경로}](/Worklogs/…) / commit: {SHA} (소급분은 확인 가능한 범위만)
````
