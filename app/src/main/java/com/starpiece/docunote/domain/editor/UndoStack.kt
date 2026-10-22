package com.starpiece.docunote.domain.editor

/**
 * Editor 의 Undo / Redo stack — [DocumentSnapshot] 의 LIFO 보관소.
 *
 * # 책임
 *
 * [com.starpiece.docunote.domain.document.model.Document] / [Cursor] / [Selection] 의 immutable
 * snapshot 을 stack 으로 보관 — Document 는 Kotlin data class 의 구조적 공유 (변경되지 않은
 * paragraph / Run / overlay 등 하위 element 인스턴스가 보존됨) 로 reference 보유만으로 충분
 * (얕은 복제 비용).
 *
 * # Composing group API
 *
 * IME composing (한글 자모 조합 등) 중 여러 mutation command 가 발생하더라도 단일 Undo entry
 * 로 묶기 위한 group 인프라를 제공합니다. 수식 편집 패널 세션 · 지우개 문지르기도 같은 group 으로 묶습니다 — group 은
 * 하나뿐이고, 연 쪽([UndoGroupOwner])만 확정 · 취소합니다.
 *
 * - [beginGroup]: group 시작 마킹. 이후 [push] 호출의 첫 snapshot 만 group 복원 지점으로
 *   보존하고 나머지는 폐기.
 * - [commitGroup]: group 종료. 보존된 첫 snapshot 을 undoStack 에 단일 entry 로 push.
 * - [cancelGroup]: group 취소. 보존된 첫 snapshot 반환 (호출자가 RollbackToSnapshot 으로
 *   복원). undoStack 변동 없음.
 * - [isGroupActive] · [activeGroupOwner]: group 활성 여부 · 소유자 query.
 *
 * # Debounce buffering
 *
 * 비-composing 연속 입력 (영문 타이핑 등) 에서 짧은 시간 안에 연속되는 mutation 을 단일
 * Undo entry 로 묶는 time-based merge 를 제공합니다. 흡수 여부는 두 독립 축으로 결정됩니다 —
 * 이번 [push] 의 [bufferable] (전방: 이번 push 가 흡수될 수 있는가) 과 직전 push 가 남긴
 * chainable (후방: 그 entry 로 후속 흡수를 허용하는가) 이 모두 참이고 buffer window 내이면
 * skip. 서식/구조 변경 등은 [bufferable] = false 로 호출하여 그 push 자체를 별도 entry로
 * 강제하고, 선택 대체처럼 흡수는 막되(barrier-before) 후속 흡수는 허용하려면 chainable 만
 * true 로 남깁니다.
 *
 * # 분기 stack 정책 (Redo branch 0)
 *
 * [push] 호출 시 [redo] 로 forward 가능했던 RedoStack 은 자동 비움. 사용자가 Undo 후
 * 새로운 mutation 을 발생시키면 직전 Redo branch 가 폐기되고 단일 history line 이 유지
 * 됩니다 (분기 history 미지원).
 *
 * # immutable 보장
 *
 * 본 인터페이스의 모든 인자 / 반환값 ([DocumentSnapshot]) 은 immutable 데이터 클래스 입니다.
 * 호출자 (EditorEngineImpl) 가 stack 에 push 한 인스턴스를 외부에서 변경하지 못하므로 stack
 * 의 entry 는 push 시점의 모델 / cursor / selection state 를 영구 보존합니다.
 *
 * # Domain Layer 순수성
 *
 * 본 인터페이스 + 모든 시그니처 타입 ([DocumentSnapshot]) 은 Domain Layer 위치 — `android.*` /
 * `androidx.*` 의존 0. 표준 구현 [DefaultUndoStack] 은 `java.util.ArrayDeque` (JVM 표준) 만
 * 사용하므로 Domain Layer 순수성이 보존됩니다.
 *
 * # currentSnapshot 외부 주입
 *
 * [undo] / [redo] 는 호출자 (EditorEngineImpl) 가 호출 직전 모델 / cursor / selection 의
 * 현재 state 를 [DocumentSnapshot] 으로 capture 하여 인자로 주입합니다:
 *
 * - [undo] : `currentSnapshot` = mutation **직후** state → RedoStack 으로 push. 반환값 = pop 한
 *   mutation **직전** state (backward target).
 * - [redo] : `currentSnapshot` = mutation **직전** state → UndoStack 으로 push. 반환값 = pop 한
 *   mutation **직후** state (forward target).
 *
 * @see DefaultUndoStack
 * @see DocumentSnapshot
 * @see EditorCommand.Undo
 * @see EditorCommand.Redo
 */
interface UndoStack {

    /**
     * 새 [snapshot] 을 UndoStack 에 push — RedoStack 자동 비움.
     *
     * **분기 stack 정책**: push 호출 시 RedoStack 은 자동 비워집니다. 사용자가 Undo 후 새
     * mutation 을 발생시키면 직전 Redo branch 가 폐기되고 단일 history line 이 유지됩니다.
     *
     * **Group 활성 시**: group 이 활성이면 첫 push 의 snapshot 만 group 복원 지점으로 보존하고
     * 이후 push 는 undoStack 에 직접 push 하지 않습니다. RedoStack 은 여전히 비워집니다.
     *
     * **Debounce (두 축)**: group 이 비활성일 때 이번 push 가 직전 entry 로 흡수될지는 두
     * 독립된 축으로 결정됩니다 — 이번 push 의 [bufferable] (전방: 흡수될 수 있는가) 와 직전
     * push 가 남긴 chainable 상태 (후방: 흡수를 허용했는가) 가 모두 참이고 시간 간격이 buffer
     * window 미만이어야 skip(흡수) 됩니다. 그 외에는 별도 entry 로 push.
     *
     * **호출 시점**: `EditorEngine.execute(command)` 의 분기에서 mutation 이 발생한 결과를
     * 산출하기 직전 — 명령 dispatch 직전의 (Document, Cursor, Selection) state 를 capture 한
     * [DocumentSnapshot] 을 push. [EditorCommand.Undo] /
     * [EditorCommand.Redo] / [EditorCommand.RollbackToSnapshot] 는 push 하지 않습니다.
     *
     * @param snapshot push 할 [DocumentSnapshot] (mutation 발생 직전의 모델 / cursor / selection).
     * @param bufferable  이번 push 가 직전 entry 로 흡수될 수 있는가(window 안 · 직전이
     *   chainable 일 때). false 면 새 entry 를 강제한다(barrier-before).
     * @param chainable   이번 push 가 만든(또는 유지한) entry 로 **후속** bufferable push 가
     *   흡수될 수 있는가. false 면 사슬을 여기서 끊는다(barrier-after). 기본값은 [bufferable] —
     *   지정하지 않으면 종전 한 축 의미와 정확히 같다.
     */
    fun push(snapshot: DocumentSnapshot, bufferable: Boolean = true, chainable: Boolean = bufferable)

    /**
     * UndoStack 의 top entry 를 pop 하여 backward 대상 snapshot 을 반환 — [currentSnapshot] 은
     * RedoStack 으로 push (호출자가 mutation 직후의 외부 state 를 주입).
     *
     * # currentSnapshot 외부 주입
     *
     * Redo 는 mutation 직후 state 로 forward 해야 하므로, **호출자가 mutation 직후의 현재
     * state (`currentSnapshot`) 를 인자로 주입**하면 본 메서드는 그 인자를 RedoStack 에 push 하여
     * forward semantics 를 보장합니다.
     *
     * **호출 시점**: `UndoHistory.undo(currentDocument, currentCursor, currentSelection)` 본문([EditorCommand.Undo] 실행) —
     * 호출 직전 호출자는 `DocumentSnapshot(currentDocument, currentCursor, currentSelection)` 으로
     * mutation 직후의 state 를 capture 한 후 본 메서드의 인자로 전달.
     *
     * **반환값 semantics**: UndoStack 에서 pop 한 snapshot — mutation **직전** state (backward
     * target). 호출자 (EditorEngineImpl) 는 본 snapshot 의 [DocumentSnapshot.document] /
     * [DocumentSnapshot.cursor] 로 document / cursor 를 복원하며, selection 은 그 cursor 에서
     * collapsed 로 돌립니다.
     *
     * **stack empty 처리**: UndoStack 이 비어 있으면 null 반환 + [currentSnapshot] 은 무시
     * (RedoStack push 0). 호출자는 [EditorResult.outcome] 으로 [ExecutionOutcome.NoOp] 를 반환합니다.
     *
     * @param currentSnapshot mutation **직후** state ([Document] + [Cursor] + [Selection] capture).
     *   stack 이 비어 있지 않을 때 RedoStack 으로 push 됨 (forward semantics).
     * @return backward 대상 [DocumentSnapshot] (mutation 직전), stack 비어 있으면 null.
     */
    fun undo(currentSnapshot: DocumentSnapshot): DocumentSnapshot?

    /**
     * RedoStack 의 top entry 를 pop 하여 forward 대상 snapshot 을 반환 — [currentSnapshot] 은
     * UndoStack 으로 push (호출자가 mutation 직전의 외부 state 를 주입).
     *
     * # currentSnapshot 외부 주입
     *
     * [undo] 와 대칭 — **호출자가 mutation 직전의 현재 state (`currentSnapshot`) 를 인자로
     * 주입**하면 본 메서드는 그 인자를 UndoStack 에 push 하여 backward semantics 를 보장합니다.
     *
     * **호출 시점**: `UndoHistory.redo(currentDocument, currentCursor, currentSelection)` 본문([EditorCommand.Redo] 실행) —
     * 호출 직전 호출자는 `DocumentSnapshot(currentDocument, currentCursor, currentSelection)` 으로
     * mutation 직전의 state 를 capture 한 후 본 메서드의 인자로 전달.
     *
     * **반환값 semantics**: RedoStack 에서 pop 한 snapshot — mutation **직후** state (forward
     * target). 호출자 (EditorEngineImpl) 는 본 snapshot 의 document / cursor 로 복원하며, selection
     * 은 그 cursor 에서 collapsed 로 돌립니다.
     *
     * **stack empty 처리**: RedoStack 이 비어 있으면 null 반환 + [currentSnapshot] 은 무시
     * (UndoStack push 0). [push] 가 호출되어 RedoStack 이 자동 비워진 직후라면 항상 null 입니다.
     *
     * @param currentSnapshot mutation **직전** state ([Document] + [Cursor] + [Selection] capture).
     *   stack 이 비어 있지 않을 때 UndoStack 으로 push 됨 (backward semantics).
     * @return forward 대상 [DocumentSnapshot] (mutation 직후), RedoStack 비어 있으면 null.
     */
    fun redo(currentSnapshot: DocumentSnapshot): DocumentSnapshot?

    /**
     * UndoStack / RedoStack 양쪽을 모두 비움.
     *
     * **호출 시점**: 문서 새로 열기 / 새 문서 생성 등 history 를 처음 상태로 reset 해야 하는
     * 사용자 액션. 본 메서드 호출 후 [canUndo] / [canRedo] 는 모두 false 를 반환합니다.
     */
    fun clear()

    /**
     * Undo 가능 여부 — UndoStack 이 비어 있지 않으면 true.
     *
     * ViewModel 이 Undo UI 버튼의 enabled / disabled state 를 결정할 때 사용. 본 property 는
     * stack 의 즉시 상태를 반영하므로 외부 캐싱 없이 직접 호출 가능합니다.
     */
    val canUndo: Boolean

    /**
     * Redo 가능 여부 — RedoStack 이 비어 있지 않으면 true.
     *
     * ViewModel 이 Redo UI 버튼의 enabled / disabled state 를 결정할 때 사용. [push] 호출 후
     * 직접 호출하면 항상 false (분기 stack 정책 — RedoStack 자동 비움).
     */
    val canRedo: Boolean

    // =================================================================================
    // Composing group API
    // =================================================================================

    /**
     * Composing group 시작 — 이후 [push] 호출의 첫 snapshot 만 group 복원 지점으로 보존.
     *
     * IME composing (한글 자모 조합 등) 시작 시점에 호출합니다. group 이 이미 활성이면
     * 기존 group 을 [commitGroup] 으로 암묵 확정한 후 새 group 을 시작합니다 (이중 begin
     * 방어).
     *
     * group 활성 중에는 debounce buffering 이 무시됩니다 (group 이 debounce 보다 우선).
     *
     * [owner] 는 group 을 연 쪽이다 — [commitGroup] · [cancelGroup] 은 같은 소유자일 때만 group 을 닫는다. 다른 소유자의
     * group 이 열려 있으면 그것을 먼저 암묵 확정한다.
     *
     * @param owner group 을 여는 쪽 — 기본은 IME 조합
     */
    fun beginGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING)

    /**
     * Composing group 확정 — 보존된 첫 snapshot 을 undoStack 에 단일 entry 로 push.
     *
     * IME composing commit (자모 조합 완료) 시점에 호출합니다. group 이 비활성이면 no-op.
     * group 내 push 가 한 번도 발생하지 않았으면 (= 빈 group) undoStack push 없이 group 만
     * 해제합니다.
     *
     * group 확정과 동시에 barrier-after 를 함께 확정합니다 — 이후 첫 [push] 는 (그 push 가
     * bufferable 이더라도) 이 entry 로 흡수되지 않고 별도 entry 를 생성합니다. 빈 group 도
     * entry 만 만들지 않을 뿐 barrier 는 동일하게 확정됩니다 (조합 세션이 열렸다 닫힌 사실
     * 자체가 입력 경계).
     *
     * 활성 group 의 소유자가 [owner] 와 다르면 no-op 이다 — 뒤늦은 조합 끝 알림이 수식 편집 패널의 group 을 닫지 못한다.
     *
     * @param owner 닫는 쪽 — 기본은 IME 조합
     */
    fun commitGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING)

    /**
     * Composing group 취소 — 보존된 첫 snapshot 반환, undoStack 변동 없음.
     *
     * IME composing cancel (tap 등에 의한 composing 중단) 시점에 호출합니다. 호출자
     * (EditorEngineImpl) 는 반환된 snapshot 으로 [EditorCommand.RollbackToSnapshot] 을
     * dispatch 하여 composing 시작 이전 상태로 복원합니다.
     *
     * group 이 비활성이면 null 반환. group 내 push 가 한 번도 발생하지 않았으면 null 반환
     * + group 해제.
     *
     * 활성 group 의 소유자가 [owner] 와 다르면 아무것도 하지 않고 null 이다.
     *
     * @param owner 취소하는 쪽 — 기본은 IME 조합
     * @return group 의 첫 push snapshot (composing 시작 직전 상태), group 비활성 · 다른 소유자 · 빈
     *   group 이면 null.
     */
    fun cancelGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING): DocumentSnapshot?

    /** 활성 group 의 소유자 — group 이 없으면 null. */
    val activeGroupOwner: UndoGroupOwner?

    /**
     * Composing group 활성 여부 — 소유자와 무관하게 group 이 열려 있으면 true.
     *
     * EditorViewModel 이 composing 상태를 동기화할 때 사용합니다. [beginGroup] 호출 후
     * [commitGroup] / [cancelGroup] / [clear] 호출 전까지 true.
     */
    val isGroupActive: Boolean get() = activeGroupOwner != null
}

/**
 * Undo group 을 연 쪽 — group 은 하나뿐이라 소유자가 다른 쪽의 확정 · 취소를 막는다.
 */
enum class UndoGroupOwner {
    /** IME 조합(한글 자모 조합 등) — 조합 하나를 Undo 1 단위로 묶는다. */
    COMPOSING,

    /** 수식 편집 패널 — 패널을 연 동안의 반영 전체를 Undo 1 단위로 묶는다(ADR-0289). */
    FORMULA_PANEL,

    /** 지우개 — 한 번의 문지르기(내림 ~ 끝)에서 지운 획 전체를 Undo 1 단위로 묶는다(ADR-0297). */
    ERASER,
}
