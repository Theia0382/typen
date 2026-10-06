# ADR-0198: Worklog 의 비공개 설정 저장소 이전과 문서 트리 평탄화 — 메인 문서의 Worklog 링크는 Jira 이슈로, 문서 도구는 tools 로, 문서 인덱스는 Home 으로

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-06 |
| 이슈 | DOCUNOTE-334 |
| 관련 모듈 | 저장소 구성 (Worklog 위치 · 문서 트리 · 문서 도구 위치), 문서 체계 (링크 형식 · 진입점과 문서 인덱스 · ADR 근거 기록 · 문서 게이트 · ADR 원장 생성기), 에이전트 운영 절차 (workflow skill · worktree skill) |
| 대체 | [ADR-0183](/Decisions/ADR-0183-단일코드저장소통합과Wiki단방향미러) 의 Decision Outcome 4항 링크 기준 · 로컬 대응, 끝 문단의 `docs/Docs/` 이름 겹침 감수, 귀결의 `docs/` 아래 구성 부분 대체 · [ADR-0185](/Decisions/ADR-0185-IssueWorklog의merge전topic작성과시험merge측정) 의 Decision Outcome 1항 Issue Worklog 커밋 위치, Consequences 첫 항, 귀결의 conflict 해소 Worklog 를 merge commit 에 담는 자리 부분 대체 |

## Context

코드 저장소의 `docs/` 는 GitLab Wiki 트리 전체다 — 설계 · 정의 문서(`docs/Docs/`), 작업 기록(`docs/Worklogs/`), 진입점(`Home` · `_Sidebar` · 문서 인덱스 `Docs.md`). GitLab Wiki 는 `dev` 의 `docs/` 를 그대로 게시하는 미러다. 작업 기록은 3,968 파일로 작업 트리 약 103 MB(문서 쪽 약 12 MB)이고, worktree 마다 함께 풀린다.

작업 기록의 독자는 에이전트 작업 절차와 사용자뿐이다. 사용자는 작업 기록이 프로젝트 저장소 · Wiki 에 있을 이유가 없고, Jira 에 작업 기록 링크를 거는 효용도 낮다고 판단했다(2026-10-06).

메인 문서는 작업 기록을 링크한다 — 작업 기록 트리 밖에서 `/Worklogs/…` 를 대상으로 하는 마크다운 링크가 541개(ADR 근거 기록 490 · Archives 42 · 가이드 3 · 진입점 4 · 문서 게이트 자체 시험 견본 1 · 테스트 KDoc 1)이고, 줄을 넘긴 링크 · `<a href>` · 옛 파일시스템 경로 · 상대 경로 형식이 5개 더 있다. 541개 중 529개는 대상 경로에 이슈 키가 있다.

작업 기록을 빼면 `docs/` 아래 문서 디렉터리는 `Docs/` 하나만 남아, 이름 겹침을 감수하고 둔 `docs/Docs/` 중첩의 이유가 사라진다. 그런데 `docs/Docs/` 에는 문서 게이트 · ADR 원장 생성기 · baseline 이 함께 있어, 트리를 그대로 올리면 Wiki 루트에 스크립트가 게시된다.

이슈 종결 순서는 Issue Worklog 를 merge 전에 topic 브랜치에 커밋하는 것이었다 — 근거는 `dev` 직접 커밋 금지였다. 작업 기록이 코드 저장소 밖으로 가면 그 근거는 사라진다.

## Decision Drivers

- 공개 저장소 · Wiki 에는 프로젝트 문서만 둔다 — 작업 기록은 독자(에이전트 절차 · 사용자)가 있는 곳에 둔다
- 작업 기록은 불변 기록이다 — 옮겨도 내용(내부 링크 포함)은 고치지 않는다
- 메인 문서에 깨진 링크가 남지 않는다 — 문서 게이트 G1 의 링크 무결성, 게이트 밖인 Archives 와 코드 KDoc 포함
- 문서 이력 보존 — 문서 파일 이동은 rename 으로 남겨 `git log` · `blame` 을 잇는다
- 평탄화 전 기점의 병행 topic 브랜치가 있어도 ADR 번호 배정이 겹치지 않는다

## Considered Options

- 작업 기록 위치 — A: 현행(코드 저장소 `docs/Worklogs/`) / B: 비공개 설정 저장소 `.claude/worklogs/` / C: 별도 비공개 저장소 / D: 로컬 미추적
- 기존 작업 기록 — A: 경로를 보존해 옮긴 뒤 메인 트리에서 지운다 / B: 메인 트리에서 지우기만 한다(메인 git 이력에만 남긴다)
- 메인 문서에 남은 작업 기록 링크 — A: 대상의 Jira 이슈 링크(라벨 유지) / B: 링크를 걷고 라벨만 평문
- 평탄화 뒤 문서 도구 위치 — A: `docs/` 루트 / B: `tools/`
- 문서 인덱스 `Docs.md` — A: Home 과 따로 유지 / B: Home 에 합친다
- Issue Worklog 커밋 위치가 바뀐 뒤의 종결 순서 — A: 최종 승인 → Issue Worklog → merge → Jira 유지 / B: merge 뒤 Issue Worklog(merge SHA 를 적을 수 있다)

## Decision Outcome

채택: 위치 **B** · 기존 **A** · 링크 **A**(이슈 키를 특정할 수 없으면 B) · 도구 **B** · 인덱스 **B** · 순서 **A** (사용자 확정 — 2026-10-06 확정 방향, 승인 게이트 ① D1 = B · D2 = B. 순서는 Planning 방침).

1. 작업 기록(단계 Worklog · Merge Worklog · Issue Worklog · 이슈 인덱스 · 이슈 인덱스 생성기)은 비공개 설정 저장소 `.claude/worklogs/` 에 둔다. 블록 산식 경로와 파일명 규약은 그대로다. 커밋은 비공개 저장소에 자기 경로만 명시해 한다
2. 기존 작업 기록은 경로를 보존해 내용 무수정으로 옮긴다 — `docs/Worklogs/X` → `.claude/worklogs/X`, `docs/Worklogs.md` → `.claude/worklogs/Worklogs.md`. 메인 트리에서는 지운다(메인 git 이력에는 남는다). 옮긴 작업 기록 안의 링크는 `/Worklogs/X` → `.claude/worklogs/X`, `/Docs/X` → `docs/X`, `/Docs` → `docs/Home.md` 로 읽는다. 이슈 인덱스 생성기가 만드는 링크도 `/Worklogs/…` 형식을 유지한다
3. 메인 저장소의 문서(현행 · ADR · Archives)와 코드 KDoc 에 작업 기록 링크를 두지 않는다. 기존 링크는 대상 경로의 이슈 키로 `https://starpiecenet.atlassian.net/browse/DOCUNOTE-N` 링크로 바꾼다. 문서의 라벨은 그대로 두고, 코드 KDoc 의 라벨에는 이슈 키와 기록 이름을 더해 그 자리에서 무엇을 가리키는지 읽히게 한다. 대상에서 이슈 키를 특정할 수 없으면 링크를 걷고 라벨만 남긴다. ADR 근거 기록은 이슈 링크와 commit SHA 로 적는다
4. `docs/Docs/` 를 `docs/` 로 평탄화한다. 링크는 Gollum 절대 형식(확장자 없음)을 유지하고 기준은 `docs/` 루트다 — `/X` 는 로컬 `docs/X.md` 다. 이 링크 경로 정정은 현행 문서 · ADR · Archives 사료 전부에 적용한다. 종결된 ADR 의 비링크 경로 서술과 사료의 문안은 고치지 않는다 — 결정 · 기록 당시의 서술이다
5. 문서 게이트 · ADR 원장 생성기 · baseline 은 `tools/` 에 둔다 — Wiki 트리 `docs/` 에는 문서만 있다
6. 문서 인덱스 `Docs.md` 는 Home 에 합친다 — 진입점은 Home · _Sidebar 둘이고, 문서 위계 · 문서 갱신 트리거 파생본 · 현행 문서 전량 표는 Home 에 있다
7. 이슈 종결 순서는 사용자 최종 승인 → Issue Worklog → merge → Jira 완료 그대로다. Issue Worklog 는 비공개 설정 저장소에 커밋한다. 순서를 유지하는 근거는 Issue Worklog 가 merge 직전 상태(사용자 최종 승인, `dev` 에 topic 을 시험 merge 한 상태의 문서 게이트 결과)를 기록하는 종결 기록이라는 데 있다. merge commit SHA 는 Jira 완료 코멘트가 갖는다

위치 C 는 셋에서 하나로 줄인 저장소 수를 다시 늘리고, D 는 버전 관리와 백업이 없다. B 는 이미 버전 관리되는 비공개 저장소이고 작업 기록을 쓰고 읽는 에이전트 절차(skill · memory)가 같은 곳에 있다. 기존분 B 는 작업 절차가 읽는 곳에 과거 기록이 없게 만든다. 링크 B 는 근거가 어느 이슈인지의 도달 경로를 끊는다. 도구 A 는 Wiki 루트에 스크립트를 게시한다. 인덱스 A 는 위계 서술을 Home(요약)과 문서 인덱스(상세)에 나눈 채 두고, B 는 진입 문서를 하나로 모으는 대신 문서 게이트의 인덱스 기준(G2 진입점 · G7 등재 표)을 Home 으로 옮긴다. 순서 B 는 merge SHA 를 Issue Worklog 에 적을 수 있지만 merge 직전 상태의 종결 기록이라는 성격을 잃는다.

## Consequences

- (+) 공개 저장소 · Wiki 에 작업 기록이 없다 — worktree 마다 풀리던 작업 기록 약 103 MB 가 빠진다
- (+) `docs/` 루트가 Wiki 루트이자 문서 체계 루트다 — 이름 겹침이 없다
- (+) 작업 기록과 이슈 인덱스가 그것을 쓰는 에이전트 절차 · memory 와 같은 저장소에 있다
- (−) 작업 기록과 코드 · 문서 변경이 서로 다른 저장소 이력에 있다 — 단계 Worklog 는 topic commit SHA 를 적어 잇고, Issue Worklog 와 conflict 해소 Worklog 는 merge commit 안에 들어가지 않는다
- (−) 메인 문서 독자는 근거 작업 기록을 열 수 없다 — Jira 이슈와 commit 까지 도달한다. 옮긴 작업 기록의 내부 링크는 2항의 해석으로 읽는다(GitLab Wiki 화면에서는 깨진다)
- (−) 비공개 설정 저장소가 한 번에 약 30 MB(압축) 커진다
- (−) GitLab Wiki 의 작업 기록 페이지가 사라지고 `Docs/…` 페이지 경로가 바뀐다 — 외부 북마크와 과거 Jira 코멘트의 Wiki 작업 기록 링크가 깨진다
- (−) 평탄화 전 기점의 topic 브랜치를 merge 할 때 정리가 따른다 — 그 브랜치가 더한 작업 기록을 비공개 저장소로 옮겨 메인에서 지우고, 새로 쓴 `/Docs/…` · 작업 기록 링크를 새 형식으로 맞춘다. `Decisions.md` 는 거의 모든 줄의 링크가 바뀌어 rename 으로 잡히지 않으므로 그 브랜치가 원장을 고쳤으면 modify/delete 충돌이 된다(시험 merge 실측)
- 귀결: ADR 번호 배정(`--next`)은 작업 트리와 모든 로컬 브랜치에서 평탄화 전후 두 배치(`docs/Docs/Decisions/` · `docs/Decisions/`)를 함께 본다 — 평탄화 전 기점의 브랜치에 등재된 ADR 을 놓치지 않는다. 번호 배정 규약 자체([ADR-0184](/Decisions/ADR-0184-병행이슈ADR번호의전브랜치스캔배정))는 그대로다
- 귀결: Archives 사료의 링크도 경로를 맞춘다. 구버전 문서를 Archives 로 옮길 때 깨진 링크를 고쳐 쓰지 않은 처분([ADR-0016](/Decisions/ADR-0016-설계문서무버전단일파일체제) 3항)은 그 이동의 처분으로 그대로다 — 이번에는 사료와 그 링크 대상이 함께 옮겨지는 경로 체계 변경이고, 사용자 수용 기준(메인 문서의 링크가 새 경로로 정합)이 사료를 포함한다
- 귀결: [ADR-0183](/Decisions/ADR-0183-단일코드저장소통합과Wiki단방향미러) 의 저장소 구성 · `docs/` 디렉터리 · 단방향 미러 · 비공개 저장소 · worktree · memory 결정과 4항의 Gollum 절대 형식 유지, [ADR-0185](/Decisions/ADR-0185-IssueWorklog의merge전topic작성과시험merge측정) 의 종결 순서 · 2항 유효분 · 3항, [ADR-0182](/Decisions/ADR-0182-ADR본문수정가능범위) 의 종결 시점(Issue Worklog 커밋)은 그대로다

## 근거 기록

- 이슈: [DOCUNOTE-334](https://starpiecenet.atlassian.net/browse/DOCUNOTE-334) — Iter01 Investigation 01 §2 현황 실측 · §7 결정 항목과 방침, Iter01 Planning 01 §1 확정 결정 · §2 설계 · §9 Verify 소견(시험 merge 실측 포함). 작업 기록은 비공개 설정 저장소에 있다
- 확정 경로: 사용자 확정 방향(2026-10-06 — 새 위치 비공개 설정 저장소 · 기존분 이전 후 삭제 · 남은 링크는 Jira 이슈로 · `docs/Docs` 를 `docs` 로 병합) → 승인 게이트 ① D1 = B · D2 = B · C-1 답(병행 이슈 DOCUNOTE-289 종결 뒤 이 이슈 merge) → Planning 방침(종결 순서 유지 근거 · 종결 ADR 비링크 서술 유지 · 이슈 인덱스 링크 접두 고정)
- 관련 결정: [ADR-0182](/Decisions/ADR-0182-ADR본문수정가능범위) (ADR 링크 경로 정정은 형식 정정 — 그대로) · [ADR-0184](/Decisions/ADR-0184-병행이슈ADR번호의전브랜치스캔배정) (번호 배정 — 그대로) · [ADR-0016](/Decisions/ADR-0016-설계문서무버전단일파일체제) (3항 — 그대로)
