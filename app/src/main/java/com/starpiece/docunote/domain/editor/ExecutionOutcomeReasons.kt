package com.starpiece.docunote.domain.editor

// 편집 엔진이 [ExecutionOutcome.NoOp.reason] 에 싣는 리터럴과 그 판정 술어 — 관측 계층(application ·
// presentation)이 갈래를 판별할 때 리터럴을 복제하지 않고 이 선언을 참조한다.

/**
 * [EditorCommand.MoveCursor]`(CursorTarget.Coordinate(..))` 의 target 이 `LayoutEngine.hitTestText`
 * 로 매핑되지 않을 때 [ExecutionOutcome.NoOp.reason] 에 실리는 리터럴.
 *
 * [CursorTarget.Direction] 의 미지원 조합(Word/Paragraph/Page granularity 등)도 같은
 * 커서 이동 실행 경로에서 `NoOp` 로 귀결되지만, 그 갈래는 방향키 조작마다 반복 발생할 수 있어
 * [MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON] 이라는 다른 문자열을 쓴다 — 관측 계층
 * (`EditorViewModel.applyResult`)이 Coordinate 갈래만 골라 채록하려면 두 갈래의 reason 이
 * 달라야 하기 때문이다. 두 레이어(domain/application)가 각자 리터럴을 복제하지 않도록 이
 * 상수를 단일 정의(SSoT)로 공유한다.
 */
const val MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON = "MoveCursor Coordinate target unresolvable"

/**
 * [EditorCommand.MoveCursor]`(CursorTarget.Coordinate)` 가 히트 실패로 NoOp 종료됐는지의 단일
 * 술어 — reason 문자열 비교의 유일 지점. 이 술어가 true 인 [ExecutionOutcome.NoOp] 은 착지가
 * 찍은 지점이 아니므로(활성 selection 이 있었다면 Document 순서 시작점으로 접힌 결과다) 포인터
 * 배치 판별의 신호원으로 쓰인다.
 */
fun ExecutionOutcome.isMoveCursorCoordinateUnresolvable(): Boolean =
    this is ExecutionOutcome.NoOp && reason == MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON

/**
 * [EditorCommand.MoveCursor] 의 Coordinate 이외 갈래([CursorTarget.Direction] 등)에서 target 이
 * 매핑되지 않을 때 [ExecutionOutcome.NoOp.reason] 에 실리는 리터럴.
 *
 * [MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON] 과 대칭으로 두어, 관측 계층의 갈래 판별 가드가
 * production 리터럴을 복제하지 않고 이 상수를 참조하게 한다 (한쪽만 상수화하면 그 짝의 가드가
 * 하드코딩 리터럴에 결합돼 production 변경을 조용히 놓친다).
 */
const val MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON = "MoveCursor target unresolvable"

/**
 * [EditorCommand.SelectWordAt] 의 target 이 `LayoutEngine.hitTestText` 로 매핑되지 않거나
 * (적중 게이트 밖(텍스트 extent 밖 여백) · page 미발견 · 빈 슬라이스) hit 된 paragraph 가
 * Document 안에서 발견되지 않을 때 [ExecutionOutcome.NoOp.reason] 에 실리는 리터럴.
 */
const val SELECT_WORD_AT_UNRESOLVABLE_REASON = "SelectWordAt target unresolvable"

/**
 * [EditorCommand.InsertText]`(text = "")` 가 [ExecutionOutcome.NoOp.reason] 에 싣는 리터럴.
 *
 * IME 조합 흐름에서 고빈도로 발생해(빈 커밋 텍스트) 관측 계층이 신호 대 잡음비를 지키려 이
 * 갈래만 따로 걸러낸다 — [MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON] /
 * [MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON] 과 같은 이유로, 두 레이어(domain/application)가
 * 각자 리터럴을 복제하지 않도록 이 상수를 단일 정의(SSoT)로 공유한다.
 */
const val INSERT_TEXT_EMPTY_REASON = "InsertText with empty text"

/**
 * 블록 수식 문단 경계의 Backspace · Delete 가 문단을 잇지 않고 커서만 이웃 쪽 경계로 옮겼을 때
 * [ExecutionOutcome.BackspaceNoOp.reason] 에 싣는 리터럴 — 이으면 블록 수식과 글자가 한 문단에 섞인다(I-PA4).
 */
const val BLOCK_FORMULA_BOUNDARY_REASON = "block-formula-boundary (caret stepped)"

/**
 * [EditorCommand.ReplaceFormula] 의 자리가 수식 Run 이 아닐 때(텍스트 · 문단 미발견 · 범위 밖) [ExecutionOutcome.NoOp.reason] 에
 * 싣는 리터럴. 표시 형식이 다른 조각은 NoOp 이 아니라 전환이다.
 */
const val REPLACE_FORMULA_NOT_FORMULA_REASON = "ReplaceFormula target is not a formula"

/**
 * [EditorCommand.RemoveFormula] 의 자리가 수식 Run 이 아닐 때(텍스트 · 문단 미발견 · 범위 밖) [ExecutionOutcome.NoOp.reason] 에
 * 싣는 리터럴.
 */
const val REMOVE_FORMULA_NOT_FORMULA_REASON = "RemoveFormula target is not a formula"
