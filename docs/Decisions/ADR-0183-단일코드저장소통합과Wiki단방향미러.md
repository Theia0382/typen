# ADR-0183: 단일 코드 저장소 통합 — Wiki 전체 이력의 docs 이전 · GitLab Wiki 단방향 미러 · 루트 안 비공개 설정 저장소

| 항목 | 내용 |
|---|---|
| 상태 | Accepted (Decision Outcome 4항의 링크 기준 · 로컬 대응(`/Docs/…` · `/Worklogs/…`, `/Docs/X` → `docs/Docs/X.md`), 끝 문단의 `docs/Docs/` 이름 겹침 감수, 귀결의 `docs/` 아래 구성(`Docs/` · `Worklogs/` · 진입점) — [ADR-0198](/Docs/Decisions/ADR-0198-Worklog비공개저장소이전과문서트리평탄화) 로 부분 대체 · 1 ~ 3 · 5 ~ 7항과 4항의 Gollum 절대 형식 유지는 유효) |
| 결정일 | 2026-10-03 |
| 이슈 | DOCUNOTE-329 |
| 관련 모듈 | 저장소 구성, 에이전트 운영 절차 (workflow · structure 규범 · worktree skill · workflow skill), 문서 체계 |
| 대체 | — |

## Context

작업이 세 저장소로 나뉘어 있었다 — 워크스페이스(에이전트 설정 `.claude/` · `CLAUDE.md`, 개인 원격), 코드(`docunote/docunote`), Wiki(`docunote/docunote.wiki` — 설계 문서와 Worklog). 2026-09-01 이후 커밋 메시지의 이슈 키로 세면 워크스페이스 24 · 코드 33 · Wiki 38 이슈가 손댔고, 이슈 하나가 저장소 2~3개에 커밋했다. 워크스페이스 저장소가 코드 저장소를 감싸는 중첩 구조라 일부 도구가 세션 루트의 저장소를 코드 저장소가 아니라 워크스페이스 저장소로 인식했다. Wiki 는 `main` 단일 브랜치를 모든 세션이 공유해, 한 이슈의 문서 변경과 코드 변경이 서로 다른 이력에 흩어졌다(코드 커밋 2,634 · Wiki 커밋 3,553 — Wiki 커밋 중 3,342개가 `[DOCUNOTE-nnn]` 형식). 코드 저장소에는 CI 설정이 없다. 에이전트의 Bash 실행 환경(sandbox)은 쓰기 범위를 세션 루트와 임시 디렉터리로 한정한다.

## Decision Drivers

- 한 이슈의 코드 · 문서 변경이 한 브랜치 · 한 이력에 있어야 한다 — `git log --grep DOCUNOTE-nnn` 한 번으로 함께 보인다
- 세션 루트에서 git 도구가 코드 저장소 하나만 인식해야 한다
- 문서 이력 보존 — 문서의 `git log` · `blame` 이 Wiki 최초 커밋까지 이어져야 한다
- GitLab Wiki 열람 화면 유지 — CI 없이
- 에이전트 설정은 공개하지 않고 버전 관리한다
- Worklog 불변 원칙과 문서 게이트를 건드리지 않는다
- sandbox 쓰기 범위가 세션 루트 안이다

## Considered Options

- 저장소 구성 — A: 세 저장소 유지 / B: 워크스페이스 루트를 코드 저장소 루트로 삼고 Wiki 를 이력째 코드 저장소로 가져오며, `.claude/` 는 루트 안 별도 git 디렉터리의 비공개 저장소로 둔다. 이슈 생성 전 사용자 논의에서 다른 구성안(subtree · 스냅샷 가져오기 · Pages · submodule · git-crypt 류)은 그 단계에서 기각됐다 — 안별 비교 기록은 Worklog 에 없다
- Wiki 를 가져올 디렉터리 — A `wiki/`(미러 대상 트리를 이름으로 구분) / B `docs/`(관례적 이름 — `docs/Docs/` 이름 겹침, 기존 `docs/recovery/` 가 미러에 섞임) / C `docs/wiki/`(한 단계 깊어짐)
- 문서 링크 형식 — A Gollum 절대 링크 현행 유지 / B 참조 문서만 상대 경로로 변환 / C Worklog 포함 전부 변환(Worklog 불변 원칙의 예외 필요, 절대 링크 약 22,200개)

## Decision Outcome

채택: 구성 **B** · 디렉터리 **B `docs/`** · 링크 **A**.

1. 워크스페이스 루트 `/path/to/Docunote` 자체가 코드 저장소 루트다 — 경로가 그대로라 세션 · memory · sandbox 설정 경로가 유지된다
2. Wiki 의 전체 이력을 경로 재작성(`git-filter-repo --to-subdirectory-filter docs`)으로 코드 저장소 `docs/` 아래로 가져와 `--allow-unrelated-histories` merge 로 합친다. 커밋 hash 는 새로 생기고 옛 hash 는 Wiki 저장소에서 계속 유효하다. 코드 저장소에 따로 있던 `docs/recovery/` 절차서는 동결 사료로 `docs/Docs/Archives/QA/` 에 옮기고, Wiki 의 `.gitignore`(`__pycache__/` · `*.pyc`)는 루트 `.gitignore` 가 대신하므로 지운다
3. GitLab Wiki 는 단방향 미러 게시 대상이다 — 로컬 스크립트가 `dev` 의 `docs` tree 를 Wiki 원격 `main` 의 자식 커밋으로 만들어 push 한다(사용자 실행). 가져온 뒤에는 Wiki 저장소에 직접 커밋하지 않고, 미러는 원격 `main` 의 tree 가 마지막으로 게시한 tree 와 같은지 점검해 다르면 중단한다
4. 문서 링크는 Gollum 절대 형식(`/Docs/…` · `/Worklogs/…`, 확장자 없음)을 유지한다. 읽는 화면은 GitLab Wiki 이고, 로컬에서는 `/Docs/X` → `docs/Docs/X.md` 로 대응한다
5. `.claude/` · `CLAUDE.md` · `.mcp.json` 은 루트 안 `.claude.git` 을 git 디렉터리로 쓰는(`core.worktree` = 루트) 비공개 저장소가 추적한다. 공개 `.gitignore` 가 이들과 `.envrc` 를 무시하고, `.claude.git` 은 코드 저장소의 `.git/info/exclude` 로 제외한다
6. 이슈별 worktree 는 루트 안 `.worktrees/{ISSUE}/` 에 둔다 — sandbox 쓰기 범위 안
7. 에이전트 memory 는 `.claude/memory` 에 둔다(설정 `autoMemoryDirectory` 의 절대 경로)

`docs/` 는 관례적 이름을 따른 사용자 선택이다 — `docs/Docs/` 이름 겹침을 감수하고, 원래 Wiki 밖에 있던 `docs/recovery/` 가 문서 체계(`Docs/` · `Worklogs/`) 밖 Wiki 페이지로 게시되는 문제는 그 절차서를 Archives 로 옮겨 없앤다. 링크를 유지하는 것은 미러로 GitLab Wiki 가 계속 읽는 화면으로 남아 기존 링크가 그대로 동작하고, 수정 0 으로 Worklog 불변 원칙 · 문서 게이트의 링크 검사를 건드리지 않기 때문이다.

## Consequences

- (+) 이슈의 코드 · 문서가 한 topic 브랜치에 쌓여 merge 한 번으로 들어가고, 이력 하나에서 검색된다
- (+) 세션 루트에서 git 도구가 코드 저장소 하나만 본다
- (+) 문서의 `git log` · `blame` 이 Wiki 최초 커밋까지 이어진다 (가져오기 시험: 커밋 6,188 = 2,634 + 3,553 + merge 1, 뿌리 2)
- (−) 진행 중 이슈의 Worklog · 문서는 merge 와 미러 push 전까지 GitLab Wiki 화면에 없다 — 로컬 편집기로 읽는다
- (−) GitLab 저장소 파일 화면에서는 문서 링크가 깨진다(Wiki 기준 절대 경로) — 그 화면은 diff · 리뷰 용도로 한정한다
- (−) 코드 원격 첫 push 에 커밋 3,555개 · 약 40 MiB 가 더해지고, worktree 마다 `docs/` 작업 트리 약 112 MB 가 더해진다
- (−) 루트 기본 검색이 `.gitignore` 를 따라 `.claude/` 를 빼고 `docs/` 를 넣는다 — 에이전트 지시는 검색 경로를 명시한다
- (−) 루트의 공개 `.gitignore` 가 비공개 저장소에도 적용되어 새 비공개 파일은 `git add -f` 로만 추가된다 — 커밋 스크립트가 비공개 허용 목록으로 새 파일을 열거해 담는다
- (−) 가져오기부터 첫 미러까지 Wiki 저장소가 동결된다 — 그 사이 Wiki 직접 커밋은 미러 점검이 막는다
- 귀결: 공개 `.gitignore` 의 `!.*` 행은 `.git/info/exclude` 를 무효로 만들므로 지운다. `docs/` 아래에는 Wiki 문서 체계(`Docs/` · `Worklogs/` · 진입점)만 둔다 — 옛 `docs/recovery/real-device-verification.md` 는 `Docs/Archives/QA/recovery-chain-real-device-verification.md` 사료가 된다
- 귀결: Wiki `main` 공유가 사라져 병행 이슈의 ADR 번호가 merge 전까지 서로 보이지 않는다 — [ADR-0184](/Docs/Decisions/ADR-0184-병행이슈ADR번호의전브랜치스캔배정). merge 뒤 dev 에 쓰던 Issue Worklog 는 dev 직접 커밋이 된다 — [ADR-0185](/Docs/Decisions/ADR-0185-IssueWorklog의merge전topic작성과시험merge측정)

## 근거 기록

- Worklog: [DOCUNOTE-329 Iter01 Investigation](/Worklogs/3xx/32x/DOCUNOTE-329/Iter01-Investigation-01-저장소통합조사) §1.2 확정 사항 · §2 현황 실측 · §3 가져오기 · 미러 시험 · §4.1 · §4.2 / [Iter01 Planning](/Worklogs/3xx/32x/DOCUNOTE-329/Iter01-Planning-01-저장소통합설계) §1 · §2
- 확정 경로: 이슈 생성 전 사용자 확정(확정-1 ~ 확정-9) → 승인 게이트 ① D1 = B(`docs/`) · D2 = A(현행 유지) · C-1 답(진행 중 Worklog 는 로컬 편집기에서 읽는다)
