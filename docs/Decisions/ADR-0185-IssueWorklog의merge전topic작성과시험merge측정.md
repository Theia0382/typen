# ADR-0185: 이슈 종결 순서 — Issue Worklog 는 merge 전 topic 브랜치에서, 라인 커버리지는 시험 merge 상태에서

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 2항의 라인 커버리지 측정과 `dev` 기준 문서 게이트의 수단(detached 임시 worktree), 귀결 두 항(conflict 시 라인 커버리지 측정 · 보고 자리, 라인 커버리지 측정 시점 · 방법의 유지 서술) — [ADR-0186](/Docs/Decisions/ADR-0186-라인커버리지정기측정폐지와계측범위한정) 로 부분 대체 · 1항의 Issue Worklog 커밋 위치("topic 브랜치 커밋"), Consequences 첫 항(Issue Worklog 가 merge commit 안에 들어간다), 귀결의 conflict 해소 Worklog 를 merge commit 에 담는 자리 — [ADR-0198](/Docs/Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화) 로 부분 대체 · 1항의 종결 순서, 2항의 "`dev` 에 topic 을 합친 상태에서 문서 게이트를 돌린다", 3항은 유효) |
| 결정일 | 2026-10-03 |
| 이슈 | DOCUNOTE-329 |
| 관련 모듈 | 에이전트 운영 절차 (workflow skill 의 Issue Worklog 단계 · worktree skill close · testing skill), 테스트 체계 |
| 대체 | [ADR-0160](/Docs/Decisions/ADR-0160-라인커버리지의비게이트측정과이슈종결단계측정시점) Decision Outcome 3항의 **측정 대상**("merge 된 상태")을 merge 할 상태(dev 에 topic 을 시험 merge 한 상태)로 부분 대체 — 시험 merge 가 conflict 로 멈춘 경우의 측정 · 보고 자리 포함 (3항의 측정 단계(최종 승인 뒤 종결 단계)와 1 · 2 · 4 · 5항은 유효하므로 ADR-0160 은 Accepted 로 남는다) |

## Context

이슈 종결 순서는 사용자 최종 승인 → topic 브랜치 merge → Issue Worklog → Jira 완료였다. Issue Worklog 는 Wiki 저장소 `main` 에 커밋했고, 라인 커버리지는 Issue Worklog 단계에서 merge commit 을 detached 임시 worktree 로 꺼내 측정했다 — 라인 커버리지 결정의 3항이 "이슈 종결의 Issue Worklog 단계에서 merge 된 상태를 측정" 이라고 정했기 때문이다. 문서를 코드 저장소 `docs/` 로 옮긴 뒤([ADR-0183](/Docs/Decisions/ADR-0183-단일코드저장소통합과Wiki단방향미러))에는 merge 뒤에 쓰는 Issue Worklog 가 `dev` 직접 커밋이 된다. `dev` · `main` 직접 커밋은 금지다 — topic 브랜치만 `--no-ff` merge 로 들어간다.

## Decision Drivers

- `dev` 직접 커밋 금지 유지
- 라인 커버리지 측정값이 그 이슈의 판정에 끼어들지 않는다는 원칙 유지 — 측정은 사용자 최종 승인 뒤
- 측정하는 tree 가 실제로 `dev` 에 들어갈 상태와 같아야 한다

## Considered Options

- A: merge 뒤 Issue Worklog 를 `dev` 에 직접 커밋하는 예외를 둔다
- B: merge 전에 topic 브랜치에서 Issue Worklog 를 커밋하고, merge 가 그것을 함께 들인다

## Decision Outcome

채택: **B**.

1. 종결 순서 = 사용자 최종 승인 → Issue Worklog(topic 브랜치 커밋) → merge → Jira 완료
2. 라인 커버리지와 `dev` 기준 문서 게이트는 `dev` 에 topic 을 시험 merge 한 detached 임시 worktree 에서 잰다. merge 직전 `dev` 가 그대로면 실제 merge 결과와 같은 tree 다. 측정은 여전히 사용자 최종 승인 뒤의 Issue Worklog 단계라 판정에 끼어들지 않는다
3. merge commit SHA 는 Issue Worklog 에 쓰지 않고 Jira 완료 코멘트에 적는다

A 는 직접 커밋 금지 규약에 상시 예외를 내고, 이슈마다 Issue Worklog 커밋 하나가 topic merge 밖에서 `dev` 이력에 따로 섞인다.

## Consequences

- (+) `dev` 직접 커밋이 없다 — Issue Worklog 가 이슈의 merge commit 안에 함께 들어간다
- (+) 측정하는 tree 는 merge 직전 `dev` 가 그대로인 한 실제 merge 결과와 같다
- (−) Issue Worklog 커밋 뒤 merge 전에 다른 이슈가 `dev` 에 merge 되면 측정 tree 가 실제 merge 와 달라진다 — merge 는 주 checkout 에서 직렬이고 Issue Worklog 직후 merge 해 구간을 줄인다
- (−) merge commit SHA 가 Issue Worklog 에 없다 — Jira 완료 코멘트가 잇는다
- 귀결: 시험 merge 가 conflict 로 멈추면 conflict 는 실제 merge(worktree close)에서 해소하고, 그 이슈의 라인 커버리지는 해소 뒤 merge commit 전에 도는 전체 build/test 실행에서 재어 conflict 해소 Worklog 에 싣는다. 그 Worklog 는 진행 중 merge 에 넣어 merge commit 에 담는다
- 귀결: 이 결정이 바꾸는 것은 ADR-0160 3항의 측정 대상 문면과 conflict 경우의 측정 · 보고 자리뿐이다 — 비게이트(2항), 최종 승인 뒤 종결 단계에서 잰다는 측정 시점(3항), 측정 방법의 소유(4항)는 그대로다

## 근거 기록

- Worklog: [DOCUNOTE-329 Iter01 Investigation](/Worklogs/3xx/32x/DOCUNOTE-329/Iter01-Investigation-01-저장소통합조사) §1.2 확정-8 · §4.5 P7 · §9 ADR 판정 / [Iter01 Planning](/Worklogs/3xx/32x/DOCUNOTE-329/Iter01-Planning-01-저장소통합설계) §2.10 · §4 P7 · §6
- 확정 경로: 이슈 생성 전 사용자 확정(확정-8 — 종결 순서 변경: Issue Worklog 를 merge 전에 topic 브랜치에서 작성)
- 관련 결정: [ADR-0160](/Docs/Decisions/ADR-0160-라인커버리지의비게이트측정과이슈종결단계측정시점) (라인 커버리지의 비게이트 측정 — 3항 측정 대상을 이 결정이 부분 대체)
