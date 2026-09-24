package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.SelectionFragment

/**
 * Editor 의 public API — ViewModel 이 호출하는 진입점.
 *
 * Editor spec §13.1 정합. Page-First Domain Model 의 Editor Layer 인터페이스.
 *
 * # 책임
 *
 * 본 인터페이스는 [EditorCommand] 의 dispatch / Undo / Redo, cursor / selection 의 화면 좌표
 * query / Hit Test 매핑, 선택 텍스트 추출 질의, 재-layout 채택 시 협력자([LayoutEngine]) 참조
 * 재바인딩을 정의합니다. 모든 mutation 결과는 새 [Document] / [Cursor] / [Selection]
 * 인스턴스로 반환됩니다 (immutable copy 패턴).
 *
 * # 단일 transaction 정책
 *
 * 단일 [EditorCommand] dispatch = 단일 transaction 입니다. 한 transaction 안에서:
 *   1. 모델 변경 (Document 의 새 인스턴스 산출)
 *   2. [LayoutEngine] 호출 (격상 / Split / Merge / reflow / EphemeralPage 자동 생성·소멸)
 *   3. cursor / selection 재매핑 (PageId / paragraphId / charOffset 보정)
 *   4. UndoStack snapshot 적재 (buffering window — [CursorPolicy.insertBufferWindowMs] 정합)
 *
 * 4 단계가 모두 atomic — 중간 실패 시 [Document] 는 dispatch 직전 인스턴스로 롤백되며
 * [EditorResult.outcome] 으로 실패 사유를 ViewModel 에 보고합니다.
 *
 * # immutable copy 정책
 *
 * 모든 mutation 메서드는 새 [Document] / [Cursor] / [Selection] 인스턴스를 [EditorResult] 로
 * 반환합니다 (구조적 sharing — 변경되지 않은 하위 element 는 인스턴스 보존). 호출자 (ViewModel)
 * 는 직전 인스턴스와 referential equality (`===`) 비교로 mutation 발생 여부를 판단할 수 있습니다.
 *
 * # Domain Layer 순수성
 *
 * 본 인터페이스 + 모든 시그니처 타입 ([Document] / [Cursor] / [Selection] / [EditorCommand] /
 * [EditorResult] / [PageId] / [PointEMU] / [CaretPosition] / [SelectionFragment]) 은 Domain Layer
 * 위치 — `android.*` / `androidx.*` 의존 0.
 *
 * @see EditorEngineImpl
 * @see EditorCommand
 * @see EditorResult
 * @see CursorPolicy
 * @see <a href="/Docs/Specs/editor/docunote-editor-spec">Editor spec §13.1</a>
 */
interface EditorEngine {

    /**
     * [EditorCommand] 를 실행하여 모델 / cursor / selection 을 변경한 결과 반환.
     *
     * 단일 사용자 액션 = 단일 transaction (Editor spec §13.1). 본 메서드는 다음 4 단계를
     * atomic 하게 수행합니다:
     *   1. [command] 에 따른 모델 변경 (새 [Document] 인스턴스 산출).
     *   2. [LayoutEngine] 호출 — 격상 / Split / Merge / reflow / EphemeralPage 자동 생성·소멸.
     *   3. cursor / selection 재매핑 — PageId / paragraphId / charOffset 보정.
     *   4. UndoStack snapshot 적재 — buffering window 정합.
     *
     * 4 단계 중 어느 단계라도 실패하면 [Document] / [Cursor] / [Selection] 은 dispatch 직전
     * 인스턴스로 롤백되며, [EditorResult.outcome] 의 [ExecutionOutcome.PromotionFailed] /
     * [ExecutionOutcome.BackspaceNoOp] / [ExecutionOutcome.NoOp] 등으로 사유를 보고합니다.
     *
     * 예외 — 커서 상하 이동([CursorTarget.Direction]의 Up/Down)이 [LayoutEngine.resolveVerticalNeighbor]
     * 로 조회하는 표시 슬라이스가 불변식을 위반한 경우(entry 부재 / 시각 라인 EMPTY)는 이 outcome
     * 강등 대상이 아니라 [LayoutEngine.resolveCaretPosition] 과 같은 fail-loud(예외 전파)입니다.
     * 문단 자체가 Document 안에 없는 경우는 이 경로에 도달하지 않습니다 — 선행하는
     * [LayoutEngine.locateVisualLine] 이 먼저 null 을 반환해 [ExecutionOutcome.NoOp] 으로 강등됩니다.
     *
     * @param document dispatch 직전 [Document] 인스턴스.
     * @param cursor dispatch 직전 [Cursor].
     * @param selection dispatch 직전 [Selection].
     * @param command 실행할 [EditorCommand].
     * @return 새 [Document] / [Cursor] / [Selection] + [ExecutionOutcome] 을 담은 [EditorResult].
     */
    fun execute(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): EditorResult

    /**
     * Undo 적용 — UndoStack 의 직전 snapshot 으로 rollback + [LayoutEngine.layoutDocument] 전체 재계산.
     *
     * 처리 (Editor spec §13.1):
     *   1. UndoStack 의 top snapshot pop.
     *   2. snapshot 의 [DocumentSnapshot.document] / [DocumentSnapshot.cursor] 로 rollback하며,
     *      selection 은 그 cursor 에서 collapsed 로 돌립니다.
     *   3. [LayoutEngine.layoutDocument] 호출 — 전체 layout 재계산 (EphemeralPage chain 갱신).
     *   4. RedoStack 에 현재 [currentDocument] / [currentCursor] / [currentSelection] snapshot push.
     *
     * UndoStack 이 비어 있으면 [EditorResult.outcome] 은 [ExecutionOutcome.NoOp] 이고,
     * [EditorResult.document] / [EditorResult.cursor] / [EditorResult.selection] 은 입력 인자
     * 그대로 (변경 없음) 반환됩니다.
     *
     * [EditorCommand.RollbackToSnapshot] 은 [DocumentSnapshot] 전량(selection 포함)을 그대로
     * 복원하지만, [undo] / [redo] 는 selection 을 복원하지 않고 rollback 된 cursor 에서
     * collapsed 로 접습니다 — 되돌리기·다시 실행은 사용자가 세워둔 선택을 되살리지 않는다는
     * 정책입니다 (`/Docs/Decisions/ADR-0080-텍스트선택수명의맥락이탈트리거확장`).
     *
     * **[EditorResult.revealTarget]**:
     * 복원 직전 [currentDocument] 와 복원 직후(재계산 전) snapshot 문서의 identity diff 로
     * 산출된 [RevealTarget] 을 싣습니다(`/Docs/Decisions/ADR-0129-되돌림지점의산출권위를복원전후문서identitydiff로`) —
     * UndoStack empty(NoOp) 인 경우는 `null` 입니다.
     *
     * @param currentDocument 현재 [Document] 인스턴스 (RedoStack snapshot push 용).
     * @param currentCursor 현재 [Cursor] (RedoStack snapshot push 용).
     * @param currentSelection 현재 [Selection] (RedoStack snapshot push 용).
     * @return rollback 결과 [EditorResult] (UndoStack empty 면 입력 그대로 + NoOp outcome,
     *   그 외에는 [EditorResult.revealTarget] 이 채워집니다).
     */
    fun undo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult

    /**
     * Redo 적용 — RedoStack 의 직전 snapshot 으로 rollback + [LayoutEngine.layoutDocument] 전체 재계산.
     *
     * [undo] 와 대칭 — RedoStack 의 top snapshot pop + UndoStack 에 현재 snapshot push. snapshot 의
     * [DocumentSnapshot.document] / [DocumentSnapshot.cursor] 로 forward하며, selection 은 그
     * cursor 에서 collapsed 로 돌립니다.
     *
     * RedoStack 이 비어 있거나, [execute] 가 호출되어 RedoStack 이 비워진 상태에서는
     * [EditorResult.outcome] 이 [ExecutionOutcome.NoOp] 이고 입력 인자 그대로 반환됩니다.
     *
     * selection 을 복원하지 않고 collapsed 로 접는 근거는 [undo] KDoc 참조.
     *
     * **[EditorResult.revealTarget]**: [undo] 와 완전 대칭 — 전후 비교는 방향을 모르므로
     * 같은 diff 산출로 양방향이 성립합니다. RedoStack empty(NoOp) 인 경우는 `null` 입니다.
     *
     * @param currentDocument 현재 [Document] 인스턴스 (UndoStack snapshot push 용).
     * @param currentCursor 현재 [Cursor] (UndoStack snapshot push 용).
     * @param currentSelection 현재 [Selection] (UndoStack snapshot push 용).
     * @return rollback 결과 [EditorResult] (RedoStack empty 면 입력 그대로 + NoOp outcome,
     *   그 외에는 [EditorResult.revealTarget] 이 채워집니다).
     */
    fun redo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult

    /**
     * cursor 의 화면 좌표 query — ViewModel / Renderer 가 caret 위치 산출 시 호출.
     *
     * 내부적으로 [LayoutEngine.resolveCaretPosition] 으로 위임됩니다. cursor 가 가리키는
     * paragraph / charOffset 이 현재 [Document] 의 layout 안에서 매핑 불가능한 경우 null 을
     * 반환합니다 (예: 직전 mutation 이후 LayoutEngine 호출 누락 / paragraph 가 Document 에서
     * 제거됨).
     *
     * 현재 프로덕션 호출부는 없다 — [LayoutEngine] 재바인딩·caret 해상 계약의 관측 표면으로
     * 존치하며, 재바인딩 가드 테스트가 이 계약의 소비자다.
     *
     * @param document 현재 [Document] 인스턴스.
     * @param cursor 화면 좌표 query 대상 [Cursor].
     * @return caret 의 화면 좌표 [CaretPosition], 매핑 불가 시 null.
     */
    fun queryCaretScreenPosition(document: Document, cursor: Cursor): CaretPosition?

    /**
     * selection 의 화면 좌표 list query — ViewModel / Renderer 가 selection rendering 시 호출.
     *
     * 내부적으로 [LayoutEngine.resolveSelectionBounds] 으로 위임됩니다. selection 이 cross-line
     * / cross-paragraph / cross-page 인 경우 각 line / page 단위 [SelectionFragment] 로 분할되어
     * list 로 반환됩니다. selection 이 [Selection.isCollapsed] 인 경우 빈 list 가 반환됩니다.
     *
     * @param document 현재 [Document] 인스턴스.
     * @param selection 화면 좌표 query 대상 [Selection].
     * @return selection 영역의 [SelectionFragment] list (collapsed 면 empty list).
     */
    fun querySelectionBounds(document: Document, selection: Selection): List<SelectionFragment>

    /**
     * selection 범위의 plain text 추출 — 복사 등 텍스트 소비 시 호출.
     *
     * [selection] 이 [Selection.isCollapsed] 이면 빈 문자열을 반환합니다. cross-paragraph
     * selection 은 문단 경계를 `"\n"` 으로 join 합니다. selection 이 여러 PermanentPage(흐름)에
     * 걸치면 흐름 경계도 같은 `"\n"` 1자로 이어지고, 문단이 없는 흐름은 아무것도 보태지
     * 않습니다(editor Spec §24.2).
     *
     * editor Spec §24.2 / §13.5(Inbound).
     *
     * @param document 현재 [Document] 인스턴스.
     * @param selection 추출 대상 [Selection].
     * @return selection 범위의 plain text (collapsed 면 `""`).
     */
    fun extractSelectedText(document: Document, selection: Selection): String

    /**
     * 사용자 좌표 → cursor 매핑 — 탭 / 클릭으로 cursor 이동 시 호출.
     *
     * 내부적으로 [LayoutEngine.hitTestText] 로 위임됩니다. 매핑 결과는 [Cursor] 의 논리 위치
     * (`paragraphId` / `charOffset`) 와 시각 축 `affinity` 로 표현되며 (축은 hit 결과의 것을
     * 그대로 승계합니다), [pageId] 는 hit test 대상 Page 를 지정하는
     * 입력일 뿐 결과 [Cursor] 는 페이지 정체를 보유하지 않습니다. 사용자 입력 좌표
     * [pointPageLocal] 가 paragraph 의 char range 안에 정확히 매핑되지 않는 경우 (예: 빈 영역
     * 클릭) null 을 반환합니다.
     *
     * @param document 현재 [Document] 인스턴스.
     * @param pageId hit test 대상 Page 의 [PageId] (PermanentPage / EphemeralPage 모두 가능).
     * @param pointPageLocal Page-local EMU 좌표 (PageSettings.pageSize 안 좌표).
     * @return 매핑 가능하면 새 [Cursor], 매핑 불가 시 null.
     */
    fun resolveCursorAtPoint(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): Cursor?

    // =================================================================================
    // Composing group 위임 API
    // =================================================================================

    /**
     * IME composing group 시작 — 이후 mutation 을 단일 Undo entry 로 묶음.
     *
     * IME composing (한글 자모 조합 등) 시작 시점에 호출합니다. 이후 [execute] 를 통한
     * mutation 들이 내부 [UndoStack] 의 group 인프라에 의해 단일 Undo entry 로 합쳐집니다.
     *
     * group 이 이미 활성이면 기존 group 을 암묵 확정한 후 새 group 을 시작합니다.
     *
     * default implementation 은 no-op — 기존 테스트 호환.
     *
     * @see UndoStack.beginGroup
     */
    fun beginUndoGroup() { /* default no-op */ }

    /**
     * IME composing group 확정 — 보존된 첫 snapshot 을 UndoStack 에 단일 entry 로 push.
     *
     * IME composing commit (자모 조합 완료) 시점에 호출합니다. group 이 비활성이면 no-op.
     * group 내 push 가 한 번도 발생하지 않았으면 (빈 group) UndoStack push 없이 group 만
     * 해제합니다.
     *
     * default implementation 은 no-op — 기존 테스트 호환.
     *
     * @see UndoStack.commitGroup
     */
    fun commitUndoGroup() { /* default no-op */ }

    /**
     * IME composing group 취소 — 보존된 첫 snapshot 반환, UndoStack 변동 없음.
     *
     * IME composing cancel (tap 등에 의한 composing 중단) 시점에 호출합니다. 호출자
     * (ViewModel) 는 반환된 snapshot 으로 [EditorCommand.RollbackToSnapshot] 을 dispatch
     * 하여 composing 시작 이전 상태로 복원합니다.
     *
     * group 이 비활성이면 null 반환.
     *
     * default implementation 은 null 반환 — 기존 테스트 호환.
     *
     * @return group 의 첫 push snapshot (composing 시작 직전 상태), group 비활성 또는 빈
     *   group 이면 null.
     * @see UndoStack.cancelGroup
     */
    fun cancelUndoGroup(): DocumentSnapshot? = null

    /**
     * Composing group 활성 여부.
     *
     * ViewModel 이 composing 상태를 동기화할 때 사용합니다. [beginUndoGroup] 호출 후
     * [commitUndoGroup] / [cancelUndoGroup] 호출 전까지 true.
     *
     * default implementation 은 false — 기존 테스트 호환.
     */
    val isUndoGroupActive: Boolean get() = false

    /**
     * Undo 가능 여부 — UndoStack 이 비어 있지 않으면 true.
     *
     * ViewModel 이 Undo UI 버튼 enabled / disabled 를 결정할 때 매 stack-mutating dispatch
     * 직후 재조회합니다. UI 표시 편의 표면이며 transaction semantics 변경이 아닙니다.
     *
     * default implementation 은 false — 기존 fake / mockk 테스트 호환.
     *
     * @see UndoStack.canUndo
     */
    val canUndo: Boolean get() = false

    /**
     * Redo 가능 여부 — RedoStack 이 비어 있지 않으면 true.
     *
     * ViewModel 이 Redo UI 버튼 enabled / disabled 를 결정할 때 매 stack-mutating dispatch
     * 직후 재조회합니다. UI 표시 편의 표면이며 transaction semantics 변경이 아닙니다.
     *
     * default implementation 은 false — 기존 fake / mockk 테스트 호환.
     *
     * @see UndoStack.canRedo
     */
    val canRedo: Boolean get() = false

    /**
     * 재-layout 채택 시 편집 엔진이 질의·reflow 에 쓰는 [LayoutEngine] 참조를 신규 인스턴스로
     * 바꾼다.
     *
     * Undo/Redo 히스토리 · 조합 그룹 · [Logger] 는 그대로 승계됩니다. 호출자는
     * `EditorViewModel.adoptRelayout` 이 유일하며, 재바인딩 뒤 최초 질의 전에 그 엔진이
     * `layoutDocument` 한 [Document] 가 설치되어야 합니다 (호출자 규율 —
     * `EditorViewModel.adoptRelayout` 이 순서를 고정).
     *
     * default body 를 두지 않습니다 — 무동작 fallback 은 구세대 참조 잔존과 같은 결함입니다
     * (ADR-0061 의 default 정책과 같은 근거). Main 스레드 한정.
     *
     * @param layoutEngine 새로 채택된 [LayoutEngine] 인스턴스.
     */
    fun rebindLayoutEngine(layoutEngine: LayoutEngine)

    /**
     * 전체 선택 가능 여부 — [EditorCommand.SelectPageText] 의 no-op 판정과 여집합인 활성 술어
     * 단일 정의.
     *
     * [document] / [cursor] / [selection] 으로부터 대상 범위(선택이 걸친 시각 페이지가 2장
     * 이상이면 그 전 구간, 아니면 표시 페이지 하나)를 산출해, 그 범위가 존재하고 아직 전부
     * 선택돼 있지 않으면 true 를 반환합니다.
     *
     * default implementation 은 false — 기존 fake / mockk 테스트 호환 ([canUndo] / [canRedo] 와
     * 같은 근거).
     */
    fun canSelectPageText(document: Document, cursor: Cursor, selection: Selection): Boolean = false

    /**
     * 선택 인지 표시 페이지 — collapsed selection 이면 커서, 아니면 Document 순서 시작점
     * (선택 anchor) 을 대상으로 해상한다(editor Spec §24.8). default null 은 fake 호환(해상
     * 실패 취급, 참고: editor Spec §8.7.1).
     */
    fun resolveDisplayPageId(document: Document, cursor: Cursor, selection: Selection): PageId? = null
}
