package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * Editor 의 public API — ViewModel 이 호출하는 진입점.
 *
 * Editor spec §13.1 정합. Page-First Domain Model 의 Editor Layer 인터페이스.
 *
 * # 책임
 *
 * 본 인터페이스는 [EditorCommand] 의 dispatch(Undo / Redo 도 [EditorCommand.Undo] /
 * [EditorCommand.Redo] 명령으로 들어온다), IME 조합 Undo 그룹, Undo / Redo 가능 여부, 선택 조각
 * 추출 · 전체 선택 활성 질의, 재-layout 채택 시 협력자([LayoutEngine]) 참조 재바인딩을 정의합니다 —
 * 프로덕션 소비자(`EditorViewModel`)가 쓰는 멤버만 둡니다. caret · 선택 영역의 화면 좌표는 화면이
 * [LayoutEngine] 질의로 직접 산출하고, 좌표 → 커서 매핑은 좌표를 실은 명령(좌표 목표의
 * [EditorCommand.MoveCursor] · [EditorCommand.ExtendSelection], 지점 기반 [EditorCommand.SelectWordAt] ·
 * [EditorCommand.SelectTextUnitAt])의 실행 안에서 구현이 해상합니다. 모든 mutation 결과는 새 [Document] /
 * [Cursor] / [Selection] 인스턴스로 반환됩니다 (immutable copy 패턴).
 *
 * # 단일 transaction 정책
 *
 * 단일 [EditorCommand] dispatch = 단일 transaction 입니다. 한 transaction 안에서:
 *   1. 모델 변경 (Document 의 새 인스턴스 산출)
 *   2. [LayoutEngine] 호출 (격상 / reflow / EphemeralPage 자동 생성·소멸)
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
 * [EditorResult] / [DocumentSnapshot]) 은 Domain Layer 위치 — `android.*` / `androidx.*` 의존 0.
 *
 * @see EditorEngineImpl
 * @see EditorCommand
 * @see EditorResult
 * @see CursorPolicy
 * @see <a href="/Specs/editor/docunote-editor-spec">Editor spec §13.1</a>
 */
interface EditorEngine {

    /**
     * [EditorCommand] 를 실행하여 모델 / cursor / selection 을 변경한 결과 반환.
     *
     * 단일 사용자 액션 = 단일 transaction (Editor spec §13.1). 본 메서드는 다음 4 단계를
     * atomic 하게 수행합니다:
     *   1. [command] 에 따른 모델 변경 (새 [Document] 인스턴스 산출).
     *   2. [LayoutEngine] 호출 — 격상 / reflow / EphemeralPage 자동 생성·소멸.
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
     * selection 범위의 흐름 조각 추출 — 복사 · 잘라내기의 유일한 원천.
     *
     * 문단마다 텍스트 · 인라인 수식 조각, 또는 블록 수식 하나를 담는다. 문단 경계와 흐름 경계(selection 이 여러
     * PermanentPage 에 걸칠 때)는 모두 문단 경계 하나이고, 문단이 없는 흐름은 아무것도 보태지 않는다. 클립보드 평문은
     * [FlowFragment.plainText] 가 이 조각에서 만든다(editor Spec §24.2).
     *
     * editor Spec §24.2 / §13.5(Inbound).
     *
     * @param document 현재 [Document] 인스턴스.
     * @param selection 추출 대상 [Selection].
     * @return selection 범위의 조각. collapsed 이거나 범위를 해상하지 못하면 null.
     */
    fun extractSelectedFragment(document: Document, selection: Selection): FlowFragment?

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
     * @param owner group 을 여는 쪽 — 기본은 IME 조합(수식 편집 패널은 [UndoGroupOwner.FORMULA_PANEL], 지우개 문지르기는
     *   [UndoGroupOwner.ERASER])
     * @see UndoStack.beginGroup
     */
    fun beginUndoGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING) { /* default no-op */ }

    /**
     * IME composing group 확정 — 보존된 첫 snapshot 을 UndoStack 에 단일 entry 로 push.
     *
     * IME composing commit (자모 조합 완료) 시점에 호출합니다. group 이 비활성이면 no-op.
     * group 내 push 가 한 번도 발생하지 않았으면 (빈 group) UndoStack push 없이 group 만
     * 해제합니다.
     *
     * default implementation 은 no-op — 기존 테스트 호환.
     *
     * @param owner 닫는 쪽 — 활성 group 의 소유자가 다르면 no-op
     * @see UndoStack.commitGroup
     */
    fun commitUndoGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING) { /* default no-op */ }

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
     * @param owner 취소하는 쪽 — 활성 group 의 소유자가 다르면 null
     * @see UndoStack.cancelGroup
     */
    fun cancelUndoGroup(owner: UndoGroupOwner = UndoGroupOwner.COMPOSING): DocumentSnapshot? = null

    /**
     * Undo group 활성 여부 — 소유자([UndoGroupOwner])와 무관하게 group 이 열려 있으면 true.
     *
     * ViewModel 이 composing 상태를 동기화할 때 사용합니다. [beginUndoGroup] 호출 후
     * [commitUndoGroup] / [cancelUndoGroup] 호출 전까지 true.
     *
     * default implementation 은 false — 기존 테스트 호환.
     */
    val isUndoGroupActive: Boolean get() = false

    /**
     * 열린 Undo group 의 소유자 — group 이 없으면 null.
     *
     * 같은 소유자의 group 이 이미 열려 있는지 가를 때 쓴다(지우개 문지르기 — 한 문지르기 안에서 여러 번 지워도 group 을 다시
     * 열지 않는다). 소유자와 무관한 활성 여부는 [isUndoGroupActive].
     *
     * default implementation 은 null — 기존 fake / mockk 테스트 호환.
     *
     * @see UndoStack.activeGroupOwner
     */
    val activeUndoGroupOwner: UndoGroupOwner? get() = null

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
     * 지점 아래 수식 — [pageId] page-local [point] 아래 글자가 수식이면 그 자리, 아니면 null.
     *
     * "지점 아래 글자" 는 단위 선택([EditorCommand.SelectWordAt] · [EditorCommand.SelectTextUnitAt])이 수식 하나를 고르는 판정과
     * 같은 산식이다(글자 box 포함, 수식 폭 절반 뒤에 붙은 hit 는 그 수식 box 안이면 그 수식). [basis] 가 있으면 그 문서(조작 때
     * 화면에 그려져 있던 문서)의 레이아웃으로 해석한다. 수식 편집 패널의 수식 tap 재편집이 쓴다(ADR-0290).
     *
     * default implementation 은 null — 기존 fake / mockk 테스트 호환.
     */
    fun formulaAt(document: Document, pageId: PageId, point: PointEMU, basis: LayoutBasis? = null): FormulaTarget? = null
}
