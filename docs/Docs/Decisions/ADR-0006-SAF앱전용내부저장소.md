# ADR-0006: SAF 기반 외부 I/O + 앱 전용 내부 저장소

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-04-29 (SAF 최초 채택 2025-10-13) |
| 이슈 | DOCUNOTE-137 (내부 저장소 단일화), DOCUNOTE-134 (불일치 표면화) |
| 관련 모듈 | Document Management, Library |
| 대체 | — |

## Context

저장 위치 정책은 두 단계로 확정됐다.

1. **SAF 채택 (2025-10-13)** — 저장·불러오기 기능 설계에서 Storage Access Framework 를 파일 접근 수단으로 채택했다(`§2.1`). Android 11+ Scoped Storage 대응상 권한이 불필요하고, 사용자가 위치를 명시 선택하는 방식이다.
2. **내부 저장소 단일화 (2026-04-28~29)** — 이후 앱이 관리하는 `.dnote` 실 파일은 `getExternalFilesDir` 에, 인덱스는 `filesDir` 에 저장되는 **불일치**가 생겼다. 2026-04-28 인덱스 영속화 조사가 이를 P1 결정 항목으로 표면화했고(`:92` "불일치 존재 → P1 결정 항목", `:157` 옵션 표), DOCUNOTE-137 Library CRUD 에서 앱 전용 내부 저장소 `filesDir/library/` 단일화 + 외부 노출 차단으로 확정됐다.

## Decision Drivers

- 앱이 관리하는 문서의 무결성 — 사용자·외부 도구의 임의 일괄 조작을 차단해야 인덱스와 실 파일이 어긋나지 않는다
- Android 11+ Scoped Storage 대응 (저장소 권한 불필요)
- 사용자 명시 동의로만 외부 노출 (Import / Export 시점에만)

## Considered Options

- A: 외부 앱 전용 디렉토리(`getExternalFilesDir`) 유지 — 사용자가 파일 매니저로 직접 접근 가능
- B: 앱 전용 내부 저장소(`filesDir/library/`) 단일화 + 외부 I/O 는 SAF 로만

## Decision Outcome

채택: **B**. 라이브러리 실체는 `filesDir/library/` 에만 존재하고, 외부와의 입출력은 SAF(OpenDocument / CreateDocument)를 거친 Import / Export 로 한정한다. 인덱스 `library_index.json` 도 같은 위치에 둔다.

## Consequences

- (+) 저장소 권한이 불필요하고 앱 데이터가 시스템 샌드박스로 보호된다
- (+) 인덱스와 실 파일이 같은 저장 영역에 있어 자가 복구(스캔 기반)가 성립한다
- (−) 사용자가 파일 매니저·ADB 로 `.dnote` 에 직접 접근할 수 없다 — 반출은 반드시 Export 를 거쳐야 한다

## 근거 기록

- Worklog(SAF 최초 채택): [/Worklogs/Archive/202510/13/200012-design-architect-저장불러오기기능설계보고서](/Worklogs/Archive/202510/13/200012-design-architect-저장불러오기기능설계보고서) `§2.1`
- Worklog(불일치 표면화): [/Worklogs/Archive/202604/28/123814-DOCUNOTE-134-design-architect-인덱스영속화조사](/Worklogs/Archive/202604/28/123814-DOCUNOTE-134-design-architect-인덱스영속화조사) `:92`, `:157`
- Worklog(내부 저장소 단일화): [/Worklogs/Archive/202604/28/231919-DOCUNOTE-137-design-architect-CRUDInvestigation전체](/Worklogs/Archive/202604/28/231919-DOCUNOTE-137-design-architect-CRUDInvestigation전체), [/Worklogs/Archive/202604/29/005039-DOCUNOTE-137-design-architect-통합Worklog](/Worklogs/Archive/202604/29/005039-DOCUNOTE-137-design-architect-통합Worklog)
- `.claude/tech-stack.md` Decision Log #5 (워크스페이스 저장소)
