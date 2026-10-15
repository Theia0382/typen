# ADR-0258: 편집 엔진 공개 인터페이스는 프로덕션 소비자가 쓰는 멤버로 한정하고 Undo · Redo 는 명령 실행으로만 들어간다

| 항목 | 내용 |
|---|---|
| 상태 | Accepted |
| 결정일 | 2026-10-15 |
| 이슈 | DOCUNOTE-327 |
| 관련 모듈 | Text Editor (`EditorEngine` 공개 인터페이스), Element Control (`EditorViewModel` — 호출 멤버 무변경) |
| 대체 | — |

## Context

편집 엔진의 공개 인터페이스 `EditorEngine`(`domain/editor`)은 멤버가 16개였다. 프로덕션에서 이 인터페이스를 부르는 곳은 `EditorViewModel` 하나이고, 그 소비자가 쓰는 멤버는 10개다 — 명령 실행 `execute`, Undo 그룹 4개(`beginUndoGroup` · `commitUndoGroup` · `cancelUndoGroup` · `isUndoGroupActive`), `canUndo` · `canRedo`, 레이아웃 엔진 재바인딩 `rebindLayoutEngine`, 선택 텍스트 추출 `extractSelectedText`, 전체 선택 활성 술어 `canSelectPageText`.

나머지 6개는 프로덕션 호출이 없었다. `undo` · `redo` 는 화면의 되돌리기가 `EditorCommand.Undo` · `Redo` 를 `execute` 로 보내고 그 실행 갈래가 내부에서 부르는 경로로만 쓰였다. caret 화면 좌표 질의 `queryCaretScreenPosition` 과 선택 경계 질의 `querySelectionBounds` 는 화면이 `LayoutEngine` 의 질의를 직접 부르게 된 뒤 테스트만 쓰는 위임으로 남았다. 선택 인지 표시 페이지 `resolveDisplayPageId` 는 페이지 단위 명령의 대상이 사이드바 하이라이트 페이지로 바뀌며 마지막 프로덕션 소비자를 잃었다. 좌표 → 커서 매핑 `resolveCursorAtPoint` 와 `resolveDisplayPageId` 는 엔진 구현 안에서는 계속 쓰인다(좌표 커서 이동의 목표 해상, 전체 선택 범위 산출).

이 6개 멤버는 테스트 17파일(직접 구현한 테스트 대역 3개 포함)이 쓰고 있었고, 소비자가 사라질 때 인터페이스에서 함께 빠지지 않아 남은 표면이었다. 유일한 소비자가 실행과 질의를 모두 쓰므로, 레이아웃 엔진처럼 역할 인터페이스로 나눠도 한 역할만 받는 소비자가 생기지 않는다.

## Decision Drivers

- 인터페이스 분리 — 공개 인터페이스는 소비자가 실제로 쓰는 멤버만 담는다
- 테스트 전용 공개 표면 금지 — [ADR-0051](/Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙) 조건 1 은 테스트를 위해 새 seam 을 만드는 상황의 원칙이다. 이 결정은 소비자를 잃어 테스트만 쓰게 된 기존 표면에 같은 기준을 유추해 적용한다
- 명령 실행 단일 진입 — 사용자 변경은 `execute` 하나로 들어간다는 명령 dispatch keystone 을 Undo · Redo 에도 같게 한다
- 역할 분리의 수혜자 — 한 역할만 받는 소비자가 없으면 역할 인터페이스를 두지 않는다([ADR-0256](/Decisions/ADR-0256-LayoutEngine은역할인터페이스의합성으로두고소비자는쓰는역할타입만받는다) 5항과 같은 기준)

## Considered Options

- A: 16멤버 유지 — 구현만 분해한다
- B: 실행 · 질의 역할 인터페이스 + 합성 — 한 역할만 받는 소비자가 없고 미사용 6멤버도 남는다
- C: 미사용 질의 4개만 내리고 `undo` · `redo` 는 남긴다 — 같은 기준을 둘에만 적용하지 않는다
- D: 미사용 6멤버를 모두 내린다

## Decision Outcome

채택: **D** (사용자 확정).

1. `EditorEngine` 의 멤버는 `execute` · `extractSelectedText` · `canSelectPageText` · `beginUndoGroup` · `commitUndoGroup` · `cancelUndoGroup` · `isUndoGroupActive` · `canUndo` · `canRedo` · `rebindLayoutEngine` 10개다. 남는 멤버의 시그니처와 default body 는 바꾸지 않는다
2. Undo · Redo 의 진입은 `execute(…, EditorCommand.Undo)` · `execute(…, EditorCommand.Redo)` 하나다. 되돌리기 실행은 엔진 구현 내부의 이력 협력 객체가 맡는다
3. caret 화면 좌표와 선택 경계 질의는 편집 엔진 인터페이스가 제공하지 않는다 — 소비자가 `LayoutEngine` 의 텍스트 기하 질의를 직접 부른다(엔진 구현이 4항의 표시 페이지 해상과 지점 기반 선택(`SelectWordAt` · `SelectTextUnitAt`)의 글자 위 판정에 같은 질의를 쓰는 것은 이 항과 별개다)
4. 좌표 → 커서 매핑과 선택 인지 표시 페이지 해상은 엔진 구현의 내부 함수로 남는다 — 좌표 커서 이동(`MoveCursor` · `ExtendSelection` 의 좌표 목표)과 전체 선택 범위 산출이 쓴다
5. `EditorEngine` 에 멤버를 더하는 것은 프로덕션 소비자가 그 멤버를 부를 때다

## Consequences

- (+) 인터페이스가 유일 소비자가 실제로 쓰는 표면과 같아지고, Undo · Redo 를 포함한 모든 문서 변경이 `execute` 한 곳으로 들어간다
- (+) 테스트 대역이 구현해야 할 멤버가 줄고, 소비자 없는 질의 위임이 엔진에 남지 않는다
- (−) 내린 멤버를 쓰던 테스트가 관측 경로를 바꾼다 — 좌표 매핑은 `execute(MoveCursor(Coordinate))` 결과로, caret · 선택 경계는 `LayoutEngine` 질의로, 되돌리기는 `execute(Undo)` 로 같은 사실을 본다. 편집 엔진의 질의 위임 자체를 검증하던 테스트는 주어가 사라져 함께 없어진다
- (−) editor Spec 의 인터페이스 절 · Inbound 절 · caret 좌표 질의 절 · Undo 절을 함께 고쳐야 한다

## 근거 기록

- 이슈: [DOCUNOTE-327](https://starpiecenet.atlassian.net/browse/DOCUNOTE-327) / commit: 등재 시점 topic 기점 `1e73ce513`
- 관련 결정: [ADR-0051](/Decisions/ADR-0051-테스트가요구하는프로덕션seam허용원칙)(유추 적용) · [ADR-0256](/Decisions/ADR-0256-LayoutEngine은역할인터페이스의합성으로두고소비자는쓰는역할타입만받는다)(역할 분리 수혜자 기준)
