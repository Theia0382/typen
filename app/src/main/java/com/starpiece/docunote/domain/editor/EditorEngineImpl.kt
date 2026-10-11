package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.NoOpLogger
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.canDeletePage
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.findNextNonEmptyFlowPermanentPage
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.findPreviousNonEmptyFlowPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.findRunIndexAtOffset
import com.starpiece.docunote.domain.document.flowSegmentsBetween
import com.starpiece.docunote.domain.document.model.translatedIntoPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.FlowRange
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.model.textLength
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.plainText
import com.starpiece.docunote.domain.document.reordered
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.exception.MergeFailureException
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.exception.SplitFailureException
import com.starpiece.docunote.domain.layout.model.CaretPosition
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PromotionResult
import com.starpiece.docunote.domain.layout.model.SelectionFragment
import com.starpiece.docunote.domain.layout.model.TextHitResult
import com.starpiece.docunote.domain.layout.model.VerticalDirection

/**
 * [EditorCommand.MoveCursor]`(CursorTarget.Coordinate(..))` 의 target 이 `LayoutEngine.hitTestText`
 * 로 매핑되지 않을 때 [ExecutionOutcome.NoOp.reason] 에 실리는 리터럴.
 *
 * [CursorTarget.Direction] 의 미지원 조합(Word/Paragraph/Page granularity 등)도 같은
 * `executeMoveCursor` 경로에서 `NoOp` 로 귀결되지만, 그 갈래는 방향키 조작마다 반복 발생할 수 있어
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
 * Editor Spec §4 ~ §10 알고리즘의 표준 구현체.
 *
 * spec §4 (사용자 입력 → 모델 변경 명령):
 *   - §4.1 [executeInsertText] — cursor 위치에 [EditorCommand.InsertText.text] 삽입.
 *   - §4.2 [executeDeleteBackward] / [executeDeleteForward] — Backspace / Delete (I-FP5 강제).
 *   - editor Spec §4.2.4 [executeDeleteSelection] — 선택 범위 삭제 (잘라내기 · 선택 위 입력 대체 공용 코어).
 *   - editor Spec §4.1.4 [executeReplaceTextBeforeCursor] — 커서 앞 N자 대체. 범위는
 *     [precedingTextSelection], 실행은 선택 위 입력 대체 경로(지우기 전 범위 첫 글자 서식) 재사용.
 *   - §4.3.2 [executeApplyTextFormat] — selection 안 Run 분할 + format 적용.
 *   - [executeApplyTextFormatToPrecedingText] — 커서 앞 N자에 [executeApplyTextFormat] 적용,
 *     커서 · 선택은 입력 그대로.
 *   - §4.3.1 [executeApplyParagraphFormat] — paragraph format 단일 교체.
 *
 * spec §5 (overlay 추가 + 격상 트리거):
 *   - §5 [executeAddOverlay] — PermanentPage 단순 추가 vs EphemeralPage 격상 트리거 분기.
 *     EphemeralPage 대상 시 [LayoutEngine.promote] 호출 (atomic 6-step transaction) +
 *     [PromotionFailureException] catch.
 *
 * spec §6 + §23 + §3.3 / §10 / §11 (identifier-based lookup):
 *   - §23 [executeMoveCursor] / [executeExtendSelection] — cursor 이동 + selection 확장.
 *   - §6.1 reflow 후 cursor / selection 은 [Cursor.paragraphId] 로 그대로 안정 추적됩니다 —
 *     페이지 정체는 소비 시점에 [findOwningPermanentPage] 또는 [LayoutEngine.resolveCaretPosition]
 *     으로 산출합니다 (ADR-0031, ADR-0037).
 *   - [executeExtendSelection] — selection 은 PermanentPage 경계를 넘어 확장된다(참고: editor Spec §6.3).
 *     anchor 의 paragraph 가 어느 PermanentPage 에도 없을 때만 [degradeCursorUnresolvable] 로
 *     강등된다.
 *   - §3.3 / §10 / §11 [queryCaretScreenPosition] / [querySelectionBounds] / [resolveCursorAtPoint]
 *     — LayoutEngine 위임 (paragraphId / charOffset SSoT 식별자 lookup).
 *
 * editor Spec §24 (텍스트 선택 표면 — long-press 단어 선택 / 단어·문장·문단 부재 caret 배치 /
 * 전체 선택):
 *   - editor Spec §24.10 / §24.1(단어 공용 게이트) [executeSelectTextUnit] —
 *     [isPointOnGlyphAt] 로 글자 위 판별 후 [TextBoundaryResolver] 위임으로 단어 / 문장 /
 *     문단 경계 조회 + selection 확립, 범위 부재 시 caret 배치
 *     ([ExecutionOutcome.WordAbsentCaretPlaced] / [ExecutionOutcome.TextUnitAbsentCaretPlaced]).
 *     [executeSelectWordAt] 은 `unit = Word` 위임(어휘만 분리, 로직 사본 없음).
 *   - §24.2 [extractSelectedText] — [SelectionText] 위임 선택 plain text 추출.
 *   - editor Spec §24.5 [executeCollapseSelection] — selection 을 Document 순서 시작점으로 접음 (context menu
 *     dismiss 등).
 *   - editor Spec §24.8 [executeSelectPageText] — 전체 선택. 대상 범위 산출은 [resolveSelectAllRange]
 *     (걸친 시각 페이지 2장 이상이면 [PageTextSelection.spannedRange], 아니면 [resolvePageTextRange]
 *     → [PageTextSelection.rangeOf]) 위임, 활성 술어([canSelectPageText])와 같은 합성을 공유.
 *
 * spec §8.1 + §4.1 변형:
 *   - §8.1 [executeInsertNewPageAfter] — anchor 페이지 직후에 빈 PermanentPage 삽입.
 *     anchorPage 가 EphemeralPage 면 부모 PermanentPage 다음 위치 (자식 chain 직후) 에
 *     배치 (I-D4 정합 — [computeInsertIndexAfter]).
 *   - §4.1 변형 [executeInsertParagraphBreak] — Enter 키 시나리오. cursor 위치에서 paragraph
 *     를 두 paragraph 로 split. leftPart 는 원본 [ParagraphId] 승계, rightPart 는 새
 *     [ParagraphId] 발급 + 동일 [com.starpiece.docunote.domain.document.model.ParagraphFormat]
 *     보존 ([splitParagraphAtCharOffset]). cursor 는 rightPart 의 charOffset 0 으로 이동.
 *
 * 참고: editor Spec §9 · §11.1:
 *   - editor Spec §11.1 [executeRollbackToSnapshot] — IME composing cancel path 의 단일 진입점.
 *     명시 [DocumentSnapshot] 으로 모델 / cursor / selection 을 복원하고 LayoutEngine 에
 *     전체 재계산을 위임 ([LayoutEngine.layoutDocument]). UndoStack / RedoStack 변동 0.
 *     [EditorCommand.RollbackToSnapshot] 으로 dispatch.
 *
 * spec §10:
 *   - §10 [undo] / [redo] — UndoStack 의 직전 / forward snapshot 으로 rollback.
 *     [LayoutEngine.layoutDocument] 전체 재계산 위임 (incremental cascading 만으로는 임의
 *     시점으로의 jump rollback 결과 표현 불가).
 *   - §10 [executeUndo] / [executeRedo] — [execute] 의 [EditorCommand.Undo] /
 *     [EditorCommand.Redo] 분기 본문. [undo] / [redo] 메서드로 위임.
 *   - §10 [shouldRecordUndo] — [execute] 결과의 mutation 발생 여부 판정. mutation 이 발생한
 *     command 만 [UndoStack.push] (분기 stack 정책 — RedoStack 자동 비움).
 *
 * # debounce buffering — command 유형별 분기
 *
 * [execute] 의 UndoStack push 경로에서 [isBufferable] 로 command 유형별 debounce 대상 여부를
 * 판정하여 [UndoStack.push] 의 `bufferable` 파라미터로 전달합니다.
 * - **bufferable = true**: [EditorCommand.InsertText] / [EditorCommand.DeleteBackward] /
 *   [EditorCommand.DeleteForward] / [EditorCommand.ReplaceTextBeforeCursor] — 연속 타이핑을 단일
 *   Undo entry 로 묶습니다. 단, 선택 대체 프롤로그가 적용된 dispatch(비-collapsed selection 위
 *   앞의 세 명령)는 원 command 의 debounce 성향과 무관하게 false 로 전달되어 앞뒤 타이핑 chain 을
 *   끊습니다 (참고: editor Spec §10.2.2). [EditorCommand.ReplaceTextBeforeCursor] 는 커서 앞 범위를
 *   실행부 안에서 선택 대체 경로로 지우지만 dispatch 시점의 selection 은 collapsed 라 이 강등을
 *   받지 않는다 — 직전 타이핑 · 선택 대체 entry 에 그대로 흡수된다.
 * - **bufferable = false**: 서식 변경 / 구조 변경 명령 — 각각 별도 Undo entry 로 기록합니다.
 *
 * # 격상 트리거 detection (I-FP3 강제)
 *
 * 사용자가 EphemeralPage 위에 overlay (Stroke / Shape / Image) 를 추가하면 LayoutEngine 의
 * 격상 atomic transaction 이 발동되어 EphemeralPage 가 PermanentPage 로 교체되며 PageId 가
 * 그대로 승계됩니다 (I-FP3). 격상 대상의 시작 경계가 paragraph 가운데를 가로지르면
 * ([LayoutEngine.promote] 의 Step 1) 그 paragraph 는 좌/우 두 [ParagraphId] 로 물리 split
 * 되므로, cursor / selection 의 [Cursor.paragraphId] 가 split 대상이었다면 그대로 유효하지
 * 않습니다 — [LayoutEngine.promote] 가 반환하는 `splitMappings` 로 [remapCursorAfterPromotion]
 * 이 재매핑을 수행합니다. split 대상이 아니었던 paragraph 는 인스턴스가 격상 시 그대로
 * 보존되므로 [Cursor.paragraphId] / [Cursor.charOffset] 도 무변경으로 유효합니다.
 *
 * 격상 atomic transaction 이 invariant 위반 (I-P3 ElementId 충돌 등) 으로 실패하면
 * [PromotionFailureException] 이 throw 되며, 본 구현체는 이를 catch 하여 Document 를 무변동
 * 상태로 보존하고 [OverlayAddResult.PromotionFailed] outcome 으로 ViewModel 에 보고합니다.
 *
 * # cross-PermanentPage Backspace 차단 (I-FP5 강제)
 *
 * cursor 가 owner PermanentPage 의 첫 paragraph 의 charOffset == 0 인 상태에서 Backspace 는
 * [BackspaceImpact.NoOp] 으로 결정되며 Document 무변동 + [ExecutionOutcome.BackspaceNoOp]
 * 으로 ViewModel 에 보고. cross-PermanentPage 의 paragraph 병합은 명시 사용자 정책으로만
 * 허용 (Editor Spec §4.2.3).
 *
 * # identifier-based lookup
 *
 * Editor 의 query 메서드 ([queryCaretScreenPosition] / [querySelectionBounds] /
 * [resolveCursorAtPoint]) 는 모두 [Cursor.paragraphId] / [Cursor.charOffset] SSoT 식별자만으로
 * [LayoutEngine] 에 위임합니다. [Cursor] 자신은 페이지 정체를 보유하지 않으며, 화면 표시
 * PageId 가 필요한 소비자는 호출 결과의
 * [com.starpiece.docunote.domain.layout.model.CaretPosition.pageId] 를 권위 응답으로 삼습니다 —
 * reflow / 격상 후 외부 참조 (cursor / selection) 가 paragraphId 만으로 안정 추적됩니다.
 *
 * cross-PermanentPage selection 은 clamp 없이 그대로 확장된다(참고: editor Spec §6.3, ADR-0134) — focus 는
 * [resolveCursorTarget] 의 해상값을 그대로 싣고, anchor 의 paragraph 가 어느 PermanentPage 에도
 * 없을 때만 [ExecutionOutcome.NoOp] 으로 강등한다.
 *
 * # immutable copy-on-write 정책
 *
 * Document / PermanentPage / TextFlow / Paragraph / Run 은 모두 `class` (data class 아님 —
) 이므로 자동 `.copy()` 가 없습니다. 본 클래스는 명시 생성자 호출로
 * immutable copy-on-write 패턴을 구현합니다 — 변경되지 않은 element 인스턴스는 그대로
 * 보존되어 구조적 sharing 이 유지됩니다.
 *
 * # Domain Layer 순수성
 *
 * 본 클래스 + 모든 시그니처 / 구현 타입은 Domain Layer 위치 — `android.*` / `androidx.*`
 * 의존 0. IME composing 은 Compose BasicTextField 의 onValueChange path 가 처리.
 *
 * # 협력자 재바인딩
 *
 * 본 클래스의 가변 상태는 [layoutEngine] 참조 하나뿐입니다 — 세션 상태 (goal X 등) 는 여전히
 * 갖지 않으며 (ADR-0062), [execute] 는 (입력, 현재 협력자) 로 결정됩니다. 참조는
 * [rebindLayoutEngine] 에서만 바뀌고, 그 호출은 재-layout 채택 (`EditorViewModel.adoptRelayout`)
 * 에서만 일어납니다. 모든 메서드는 Main 스레드 (`viewModelScope` · composition) 에서만
 * 호출되고, 그 위에서 [execute] 본문에 suspend 지점이 없어 명령 실행이 재바인딩과
 * 인터리브하지 않으므로 동기화를 두지 않습니다 — 전제는 `EditorViewModel` 의 suspend 진입점
 * 0 이며, 그것이 깨지면 이 계약도 함께 재검토합니다.
 *
 * @property layoutEngine reflow / 격상 / Split / Merge / EphemeralPage 자동 생성·소멸 책임.
 *                        재-layout 채택 시 [rebindLayoutEngine] 으로 교체됩니다.
 * @property undoStack Undo / Redo snapshot LIFO 보관소. mutation 발생 직전의 [DocumentSnapshot]
 *                     이 자동 push 됩니다. default [DefaultUndoStack].
 * @property logger stale 명령 인자 pageId 가 폴백 경로로 흡수될 때의 관측 채널 (예:
 *                  [executeAddOverlay] 의 폴백 사다리). default [NoOpLogger] — logger 를
 *                  넘기지 않는 조립은 관측 없이 동작한다.
 *
 * @see EditorEngine
 * @see UndoStack
 * @see <a href="/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
 * @see <a href="/Specs/editor/docunote-editor-spec">Editor Spec §4</a>
 */
class EditorEngineImpl(
    private var layoutEngine: LayoutEngine,
    private val undoStack: UndoStack = DefaultUndoStack(),
    private val logger: Logger = NoOpLogger
) : EditorEngine {

    /**
     * editor Spec §4.1.4 / §4.2.4 — 선택 대체 프롤로그를 거친 뒤 command 를 dispatch 한다.
     *
     * 비-collapsed selection 위 [EditorCommand.InsertText] / [EditorCommand.DeleteBackward] /
     * [EditorCommand.DeleteForward] / [EditorCommand.InsertParagraphBreak] 는 [replaceSelectionIfNeeded]
     * 가 먼저 선택 범위를 삭제([executeDeleteSelection] 완전 실행 — reflow 포함)하고, 그
     * 결과 위에서 [continueAfterReplacement] 가 본 동작을 잇는다. 그 외 경우([SelectionReplacement.NotApplicable])
     * 는 [executeCommand] 로 그대로 위임한다.
     *
     * UndoStack push 는 최종 결과의 outcome 으로 1 회만 일어난다 — 프롤로그가 적용된
     * dispatch 는 삭제 + 본 동작을 합쳐 단일 Undo entry 를 만든다(선택 대체 자체가 별도
     * entry 를 만들지 않는다). `UndoStack.push` 의 `bufferable` 인자는 선택이 실제로
     * 대체됐으면([SelectionReplacement.Applied]) 원 command 의 debounce 성향과 무관하게
     * false 다 — 직전 타이핑 entry 로의 흡수를 끊는다(참고: editor Spec §10.2.2).
     */
    override fun execute(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): EditorResult {
        val previousSnapshot = DocumentSnapshot(
            document = document,
            cursor = cursor,
            selection = selection
        )
        val replacement = replaceSelectionIfNeeded(document, cursor, selection, command)
        val result: EditorResult = when (replacement) {
            SelectionReplacement.NotApplicable ->
                executeCommand(document, cursor, selection, command)
            is SelectionReplacement.Aborted -> replacement.result
            is SelectionReplacement.Applied -> continueAfterReplacement(replacement, command)
        }

        if (shouldRecordUndo(command, result.outcome)) {
            val applied = replacement is SelectionReplacement.Applied
            val debounced = isBufferable(command)
            undoStack.push(
                previousSnapshot,
                bufferable = debounced && !applied,
                chainable = debounced && (!applied || chainsAfterReplacement(command))
            )
        }

        return result
    }

    /**
     * 선택 대체 뒤 후속 타이핑 흡수를 허용하는 명령 — 본 동작이 텍스트를 더하는 둘.
     * 「삽입 계열」의 정의처는 editor Spec §4.1.4 이며 이 함수는 그 어휘를 옮겨 적는다.
     *
     * `InsertParagraphBreak` 는 `isBufferable` 이 false 라 `chainable` 산식에서 먼저 단락되므로
     * **실효 변화가 0** 이고, 따라서 이 arm 의 포함 여부는 자동 오라클로 반증되지 않는다(방어적
     * 열거 — 계약 문면과의 대칭을 위해 남긴다).
     *
     * [EditorCommand.ReplaceTextBeforeCursor] 도 텍스트를 더하지만 넣지 않는다 — 이 판정은 이번
     * 명령 자신이 최상위 선택 대체 프롤로그로 실행됐을 때(`applied`)만 읽히는데, 그 명령은
     * 사전조건이 collapsed selection 이고 프롤로그의 대체 대상도 아니어서 `applied` 가 언제나
     * false 다(넣어도 실효 0).
     */
    private fun chainsAfterReplacement(command: EditorCommand): Boolean =
        command is EditorCommand.InsertText || command === EditorCommand.InsertParagraphBreak

    /**
     * [execute] dispatch 본체 — command 유형별 실행부로 분기.
     *
     * [replaceSelectionIfNeeded] 가 [SelectionReplacement.NotApplicable] 을 반환한 경우
     * (collapsed selection, 또는 대체 대상이 아닌 command)에만 도달한다.
     */
    private fun executeCommand(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): EditorResult = when (command) {
        is EditorCommand.InsertText -> executeInsertText(
            document, cursor, command.text, command.overrideFormat
        )
        EditorCommand.DeleteBackward -> executeDeleteBackward(document, cursor)
        EditorCommand.DeleteForward -> executeDeleteForward(document, cursor)
        is EditorCommand.ReplaceTextBeforeCursor ->
            executeReplaceTextBeforeCursor(document, cursor, selection, command)
        is EditorCommand.ApplyTextFormat ->
            executeApplyTextFormat(document, cursor, selection, command.patch)
        is EditorCommand.ApplyTextFormatToPrecedingText ->
            executeApplyTextFormatToPrecedingText(document, cursor, selection, command)
        is EditorCommand.ApplyParagraphFormat ->
            executeApplyParagraphFormat(document, cursor, selection, command.patch)
        is EditorCommand.ApplyPageSettings ->
            executeApplyPageSettings(
                document = document,
                cursor = cursor,
                selection = selection,
                pageId = command.pageId,
                pageSettings = command.pageSettings
            )
        is EditorCommand.AddOverlay -> executeAddOverlay(
            document = document,
            cursor = cursor,
            selection = selection,
            target = command.target,
            newOverlay = command.element
        )
        is EditorCommand.RemoveOverlay -> executeRemoveOverlay(
            document = document,
            cursor = cursor,
            selection = selection,
            targetPageId = command.pageId,
            targetElementId = command.elementId
        )
        is EditorCommand.ReplaceOverlay -> executeReplaceOverlay(
            document = document,
            cursor = cursor,
            selection = selection,
            targetPageId = command.pageId,
            newElement = command.element
        )
        is EditorCommand.RelocateOverlay -> executeRelocateOverlay(
            document = document,
            cursor = cursor,
            selection = selection,
            fromPageId = command.fromPageId,
            toPageId = command.toPageId,
            element = command.element
        )
        is EditorCommand.ReorderOverlay -> executeReorderOverlay(
            document = document,
            cursor = cursor,
            selection = selection,
            targetPageId = command.pageId,
            targetElementId = command.elementId,
            reorder = command.reorder
        )
        is EditorCommand.MoveCursor -> executeMoveCursor(document, cursor, selection, command.target)
        is EditorCommand.ExtendSelection ->
            executeExtendSelection(document, cursor, selection, command.target)

        is EditorCommand.SelectWordAt ->
            executeSelectWordAt(document, cursor, selection, command.pageId, command.pointPageLocal)
        is EditorCommand.SelectTextUnitAt ->
            executeSelectTextUnit(
                document, cursor, selection, command.pageId, command.pointPageLocal, command.unit
            )
        is EditorCommand.AlignSelectionFocus ->
            executeAlignSelectionFocus(document, cursor, selection, command.edge)
        EditorCommand.CollapseSelection ->
            executeCollapseSelection(document, cursor, selection)
        EditorCommand.DeleteSelection ->
            executeDeleteSelection(document, cursor, selection)
        EditorCommand.SelectPageText ->
            executeSelectPageText(document, cursor, selection)

        is EditorCommand.InsertNewPageAfter ->
            executeInsertNewPageAfter(document, cursor, selection, command.anchorPageId)
        EditorCommand.InsertParagraphBreak ->
            executeInsertParagraphBreak(document, cursor)

        EditorCommand.SplitPageAtCursor ->
            executeSplitPageAtCursor(document, cursor, selection)
        is EditorCommand.MergeAdjacentPages ->
            executeMergeAdjacentPages(
                document = document,
                cursor = cursor,
                selection = selection,
                anchorPermanentPageId = command.anchorPermanentPageId,
                mergedPermanentPageId = command.mergedPermanentPageId
            )

        is EditorCommand.DeletePage ->
            executeDeletePage(document, cursor, selection, command.pageId)

        is EditorCommand.RollbackToSnapshot ->
            executeRollbackToSnapshot(command.snapshot)

        EditorCommand.Undo -> executeUndo(document, cursor, selection)
        EditorCommand.Redo -> executeRedo(document, cursor, selection)
    }

    /**
     * 선택 대체 판정 — [replaceSelectionIfNeeded] 의 반환 타입. [execute] 의 선택 대체 프롤로그와
     * 커서 앞 범위를 선택으로 만들어 같은 경로를 타는 [executeReplaceTextBeforeCursor] 가 읽는다.
     */
    private sealed interface SelectionReplacement {
        /** collapsed selection, 또는 대체 대상이 아닌 command — [executeCommand] 로 그대로 위임. */
        data object NotApplicable : SelectionReplacement

        /** 선택 삭제가 실패([ExecutionOutcome.NoOp] 강등)해 본 동작 전체를 그 결과로 강등. */
        data class Aborted(val result: EditorResult) : SelectionReplacement

        /** 선택 삭제가 성공 — [deletion] 위에서 본 동작을 이어야 한다. */
        data class Applied(val deletion: EditorResult, val inheritedFormat: TextFormat?) : SelectionReplacement
    }

    /**
     * editor Spec §4.1.4 — [command] 가 선택 대체 대상이고 [selection] 이 비-collapsed 면
     * [executeDeleteSelection] 을 완전 실행(reflow 포함)해 [SelectionReplacement.Applied] /
     * [SelectionReplacement.Aborted] 로 판정한다. 그 외에는 [SelectionReplacement.NotApplicable].
     *
     * 대체 대상은 [EditorCommand.InsertText]`(text 가 빈 문자열이 아닐 때)` /
     * [EditorCommand.DeleteBackward] / [EditorCommand.DeleteForward] /
     * [EditorCommand.InsertParagraphBreak] 넷뿐이다 — 빈 [EditorCommand.InsertText] 를
     * 배제하는 이유는 "문서는 바뀌었는데 push 0" 구멍을 막기 위해서다([executeInsertText]
     * 의 기존 빈 텍스트 NoOp 계약을 그대로 유지).
     *
     * base 서식([SelectionFormat.insertionBase])은 **삭제 전** [document] 에서 캡처한다 —
     * 삭제 후 접합 문단에서 캡처하면 head 좌측 조각(선택 앞 문자)의 서식이 된다.
     */
    private fun replaceSelectionIfNeeded(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand
    ): SelectionReplacement {
        if (selection.isCollapsed) return SelectionReplacement.NotApplicable
        val replaces = when (command) {
            is EditorCommand.InsertText -> command.text.isNotEmpty()
            EditorCommand.DeleteBackward,
            EditorCommand.DeleteForward,
            EditorCommand.InsertParagraphBreak -> true
            else -> false
        }
        if (!replaces) return SelectionReplacement.NotApplicable
        val inheritedFormat = SelectionFormat.insertionBase(document, selection)
        val deletion = executeDeleteSelection(document, cursor, selection)
        return if (deletion.outcome == ExecutionOutcome.Success) {
            SelectionReplacement.Applied(deletion, inheritedFormat)
        } else {
            SelectionReplacement.Aborted(deletion)
        }
    }

    /**
     * editor Spec §4.1.4 — [SelectionReplacement.Applied] 위에서 원 [command] 의 본 동작을
     * 잇는다.
     *
     * | command | 본 동작 | 서식 |
     * |---|---|---|
     * | [EditorCommand.InsertText] | 접합점에 삽입 | `command.overrideFormat ?: replacement.inheritedFormat` |
     * | [EditorCommand.InsertParagraphBreak] | 접합점에서 문단 분리 | `seedFormat = replacement.inheritedFormat` |
     * | [EditorCommand.DeleteBackward] / [EditorCommand.DeleteForward] | 없음(항등) | — |
     *
     * DeleteBackward / DeleteForward 가 항등인 이유 — 선택 삭제가 이미 "선택 범위 삭제" 라는
     * 완결된 동작이며, 그 위에 앞/뒤 1글자를 추가로 지우면 사용자 의도(선택 삭제 하나)를
     * 벗어난다.
     *
     * continuation 이 [ExecutionOutcome.Success] 가 아닌 경우(접합점 문단 미해상 — 구조상
     * 도달 불가)는 [ExecutionOutcome.Success] 로 승격하고 경고 로그를 남긴다 — document 는
     * 이미 선택 삭제로 변경됐으므로 [ExecutionOutcome.Success] 가 정직한 outcome 이다.
     */
    private fun continueAfterReplacement(
        replacement: SelectionReplacement.Applied,
        command: EditorCommand
    ): EditorResult {
        val deletion = replacement.deletion
        val continued = when (command) {
            is EditorCommand.InsertText -> executeInsertText(
                deletion.document,
                deletion.cursor,
                command.text,
                command.overrideFormat ?: replacement.inheritedFormat
            )
            EditorCommand.InsertParagraphBreak -> executeInsertParagraphBreak(
                deletion.document,
                deletion.cursor,
                seedFormat = replacement.inheritedFormat
            )
            EditorCommand.DeleteBackward, EditorCommand.DeleteForward -> deletion
            else -> throw IllegalStateException(
                "selection replacement applied to non-replaceable command: $command"
            )
        }
        if (continued.outcome == ExecutionOutcome.Success) return continued
        logger.warning(
            TAG,
            "selection replacement: continuation degraded (${continued.outcome}) " +
                "— document already mutated, outcome promoted"
        )
        return continued.copy(outcome = ExecutionOutcome.Success)
    }

    /**
     * [EditorCommand.ReplaceTextBeforeCursor] — 커서 바로 앞 `removedCount` 자를 `text` 로 대체한다.
     *
     * 커서 앞 범위를 [precedingTextSelection] 으로 선택으로 만든 뒤, 그 선택 위의
     * [EditorCommand.InsertText] 와 똑같이 선택 대체 경로를 탄다 — [replaceSelectionIfNeeded] 가
     * 지우기 **전** 범위 첫 글자의 서식([SelectionFormat.insertionBase])을 잡고 범위를 지우며,
     * [continueAfterReplacement] 가 `overrideFormat ?: 그 서식` 으로 넣는다(editor Spec §4.1.4).
     * 대체 서식 산식 · 빈 문단 carrier 정리 · reflow 를 따로 두지 않는다.
     *
     * 사전조건(선택 collapsed · `text` 비어 있지 않음 · 범위가 커서 문단 안)을 어기면 모델을 바꾸지
     * 않는 `NoOp` 이다. 선택 삭제가 강등되면(`Aborted`) 그 outcome 을 싣되 커서 · 선택은 입력
     * 그대로 돌린다 — 내부에서 만든 범위 선택이 밖으로 새지 않는다.
     */
    private fun executeReplaceTextBeforeCursor(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand.ReplaceTextBeforeCursor
    ): EditorResult {
        val span = precedingTextSelection(cursor, command.removedCount)
        if (!selection.isCollapsed || command.text.isEmpty() || span == null) {
            return noOpResult(
                document,
                cursor,
                selection,
                "ReplaceTextBeforeCursor precondition unmet " +
                    "(collapsed=${selection.isCollapsed}, removedCount=${command.removedCount}, " +
                    "textEmpty=${command.text.isEmpty()}, charOffset=${cursor.charOffset})"
            )
        }
        val insertion = EditorCommand.InsertText(command.text, command.overrideFormat)
        return when (val replacement = replaceSelectionIfNeeded(document, cursor, span, insertion)) {
            is SelectionReplacement.Applied -> continueAfterReplacement(replacement, insertion)
            is SelectionReplacement.Aborted -> replacement.result.copy(cursor = cursor, selection = selection)
            SelectionReplacement.NotApplicable -> noOpResult(
                document,
                cursor,
                selection,
                "ReplaceTextBeforeCursor: selection replacement not applicable"
            )
        }
    }

    /**
     * [EditorCommand.ApplyTextFormatToPrecedingText] — 커서 바로 앞 `length` 자에 `patch` 를 적용한다.
     *
     * 커서 앞 범위를 [precedingTextSelection] 으로 선택으로 만든 뒤 범위 서식 적용
     * [executeApplyTextFormat] 을 그대로 쓰고, 결과의 커서 · 선택만 입력 그대로(collapsed)
     * 되돌린다 — 텍스트와 커서 위치는 바뀌지 않는다. 사전조건(선택 collapsed · 범위가 커서 문단 안)을
     * 어기면 `NoOp` 이다.
     */
    private fun executeApplyTextFormatToPrecedingText(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        command: EditorCommand.ApplyTextFormatToPrecedingText
    ): EditorResult {
        val span = precedingTextSelection(cursor, command.length)
        if (!selection.isCollapsed || span == null) {
            return noOpResult(
                document,
                cursor,
                selection,
                "ApplyTextFormatToPrecedingText precondition unmet " +
                    "(collapsed=${selection.isCollapsed}, length=${command.length}, " +
                    "charOffset=${cursor.charOffset})"
            )
        }
        return executeApplyTextFormat(document, cursor, span, command.patch)
            .copy(cursor = cursor, selection = selection)
    }

    /**
     * spec §10 — UndoStack 의 직전 snapshot 으로 rollback.
     *
     * # 알고리즘
     *
     * 1. [UndoStack.undo] 호출 — top snapshot pop + RedoStack 으로 이동.
     * 2. UndoStack 이 비어 있으면 (return null) [EditorResult.outcome] 은
     *    [ExecutionOutcome.NoOp], [EditorResult.document] / [EditorResult.cursor] /
     *    [EditorResult.selection] 은 입력 인자 그대로 (변경 없음) 반환.
     * 3. [LayoutEngine.layoutDocument] 호출 — snapshot 의 Document 를 입력으로 전체 재계산
     *    (EphemeralPage chain / lineLayout / boundary cache 일관 갱신). incremental cascading
     *    만으로는 임의 시점으로의 jump rollback 결과 표현 불가.
     * 4. cursor 는 snapshot 의 cursor 를 그대로 보존, selection 은 그 cursor 에서 collapsed 로
     *    돌린다 — 되돌리기는 문서와 커서만 되돌린다.
     * 5. [computeRevealTarget] 로 되돌림 지점을 산출해 [EditorResult.revealTarget] 에 싣는다
     *    (2항의 empty 갈래는 `null`).
     *
     * # 되돌림 지점 산출의 인자 (계약)
     *
     * `before` 는 [currentDocument], `after` 는 **3항의 재계산을 거치지 않은** snapshot 문서다
     * — 3항이 산출한 문서를 `after` 로 넘기지 않는다. [LayoutEngine.layoutDocument] 는 자식
     * chain 을 보유한 페이지를 전량 새 인스턴스로 재생성하므로(내용은 그대로), 그 산출물을
     * 넘기면 실제로는 안 바뀐 페이지까지 "래퍼 인스턴스만 다르면 변경이 아니다" 라는 단
     * 하나의 규칙에 의존해 걸러야 한다. snapshot 문서를 넘기면 그 의존이 실제로 재계산 세대가
     * 어긋난 페이지로 한정된다 — 두 선택이 같은 결과를 내더라도 부담이 다르다.
     *
     * # outcome
     *
     * 본 dispatch 는 사용자 의도된 모델 변경이 아닌 "rollback" 이지만, ViewModel 관점에서는
     * 모델 / cursor / selection 이 갱신되는 정상 dispatch 이므로 [ExecutionOutcome.Success]
     * 를 반환합니다 (UndoStack empty 케이스만 [ExecutionOutcome.NoOp]).
     *
     * @param currentDocument 현재 [Document] (UndoStack empty 시 그대로 반환) — 되돌림 지점
     *   산출의 `before` 인자이기도 하다.
     * @param currentCursor 현재 [Cursor] (UndoStack empty 시 그대로 반환).
     * @param currentSelection 현재 [Selection] (UndoStack empty 시 그대로 반환).
     * @return rollback 결과 [EditorResult] (empty 면 입력 그대로 + NoOp outcome +
     *   [EditorResult.revealTarget] `null`).
     */
    override fun undo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult {
        // Editor Spec §10 — 호출자가 mutation 직후 state 를 capture 하여 UndoStack 에 주입한다.
        // currentSnapshot 을 RedoStack 에 push 하여 Undo↔Redo round-trip forward semantics 를 보장한다.
        val currentSnapshot = DocumentSnapshot(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection
        )
        val snapshot = undoStack.undo(currentSnapshot) ?: return EditorResult(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection,
            outcome = ExecutionOutcome.NoOp("UndoStack empty")
        )
        val recalculatedDocument = layoutEngine.layoutDocument(snapshot.document)
        return EditorResult(
            document = recalculatedDocument,
            cursor = snapshot.cursor,
            selection = Selection.collapsed(snapshot.cursor),
            outcome = ExecutionOutcome.Success,
            revealTarget = computeRevealTarget(before = currentDocument, after = snapshot.document)
        )
    }

    /**
     * spec §10 — RedoStack 의 직전 snapshot 으로 forward.
     *
     * [undo] 와 대칭 — [UndoStack.redo] 호출 + [LayoutEngine.layoutDocument] 전체 재계산.
     * RedoStack 이 비어 있으면 [ExecutionOutcome.NoOp] + 입력 인자 그대로 반환.
     *
     * [EditorResult.revealTarget] 산출도 [undo] 와 완전 대칭이다 — `before` 는
     * [currentDocument], `after` 는 재계산을 거치지 않은 snapshot 문서이며(그 인자 선택의
     * 근거는 [undo] KDoc 의 "되돌림 지점 산출의 인자" 절), 전후 비교는 방향을 모르므로 같은
     * 산출 하나로 양방향이 성립한다. RedoStack empty 갈래는 `null` 이다.
     *
     * # RedoStack 이 비워지는 케이스
     *
     * - [UndoStack.push] 호출 시 자동 비움 (분기 stack 정책 — Redo branch 0).
     * - 즉, 사용자가 Undo 후 새 mutation 을 발생시키면 직전 Redo branch 가 폐기됩니다.
     *
     * @param currentDocument 현재 [Document] (RedoStack empty 시 그대로 반환) — 되돌림 지점
     *   산출의 `before` 인자이기도 하다.
     * @param currentCursor 현재 [Cursor] (RedoStack empty 시 그대로 반환).
     * @param currentSelection 현재 [Selection] (RedoStack empty 시 그대로 반환).
     * @return forward 결과 [EditorResult] (empty 면 입력 그대로 + NoOp outcome +
     *   [EditorResult.revealTarget] `null`).
     */
    override fun redo(
        currentDocument: Document,
        currentCursor: Cursor,
        currentSelection: Selection
    ): EditorResult {
        // Editor Spec §10 — 호출자가 mutation 직전 state 를 capture 하여 RedoStack 에 주입한다.
        // currentSnapshot 을 UndoStack 에 push 하여 Undo↔Redo round-trip backward semantics 를 보장한다.
        val currentSnapshot = DocumentSnapshot(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection
        )
        val snapshot = undoStack.redo(currentSnapshot) ?: return EditorResult(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection,
            outcome = ExecutionOutcome.NoOp("RedoStack empty")
        )
        val recalculatedDocument = layoutEngine.layoutDocument(snapshot.document)
        return EditorResult(
            document = recalculatedDocument,
            cursor = snapshot.cursor,
            selection = Selection.collapsed(snapshot.cursor),
            outcome = ExecutionOutcome.Success,
            revealTarget = computeRevealTarget(before = currentDocument, after = snapshot.document)
        )
    }

    /**
     * [EditorCommand.Undo] 분기 본문 — [undo] 메서드로 위임.
     */
    private fun executeUndo(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult = undo(document, cursor, selection)

    /**
     * [EditorCommand.Redo] 분기 본문 — [redo] 메서드로 위임.
     */
    private fun executeRedo(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult = redo(document, cursor, selection)

    /**
     * [execute] 의 결과가 UndoStack 에 push 되어야 하는지 판정.
     *
     * # 정책 — mutation 발생 여부 판정
     *
     * - **push 0** (Undo / Redo / Rollback 은 push 하지 않음):
     *   - [EditorCommand.Undo] / [EditorCommand.Redo] / [EditorCommand.RollbackToSnapshot] —
     *     본 명령들은 stack 자체를 조작하므로 push 시 무한 loop / 부정합 발생.
     *   - [EditorCommand.MoveCursor] / [EditorCommand.ExtendSelection] — cursor / selection
     *     만 변경, Document mutation 0. Undo/Redo 대상이 아님 (사용자 액션 직관 정합).
     *   - [EditorCommand.SelectWordAt] / [EditorCommand.SelectTextUnitAt] /
     *     [EditorCommand.AlignSelectionFocus] / [EditorCommand.CollapseSelection] /
     *     [EditorCommand.SelectPageText] — selection 만 변경, Document mutation 0. 위와
     *     동일 사유로 push 0.
     *
     * - **push 1** (mutation 발생 가능 명령):
     *   - [EditorCommand.InsertText] / [EditorCommand.DeleteBackward] /
     *     [EditorCommand.DeleteForward] / [EditorCommand.DeleteSelection] /
     *     [EditorCommand.ApplyTextFormat] / [EditorCommand.ApplyParagraphFormat] /
     *     [EditorCommand.InsertNewPageAfter] / [EditorCommand.InsertParagraphBreak] —
     *     outcome 이 [ExecutionOutcome.Success] 인 케이스에만 push.
     *   - [EditorCommand.AddOverlay] — outcome 이 [ExecutionOutcome.OverlayAdded] 인 케이스
     *     에만 push (mutation 발생 — AddedToPermanent / PromotedAndAdded 모두 포함).
     *     [com.starpiece.docunote.domain.editor.OverlayAddResult.PromotionFailed] 케이스도
     *     [ExecutionOutcome.OverlayAdded] 로 wrapping 되지만 Document 무변동 — 그러나 본
     *     단순화 정책에서는 outcome class 동등성으로만 판정 (PromotionFailed 도 push).
     *
     * - **push 0** (mutation 0 인 outcome):
     *   - [ExecutionOutcome.NoOp] — empty text / unresolvable target 등 mutation 0 케이스.
     *   - [ExecutionOutcome.BackspaceNoOp] — I-FP5 강제 no-op.
     *   - [ExecutionOutcome.PromotionFailed] — Document 무변동.
     *   - [ExecutionOutcome.SplitFailed] — Split atomic transaction 실패, Document 무변동.
     *   - [ExecutionOutcome.MergeFailed] — Merge atomic transaction 실패, Document 무변동.
     *   - [ExecutionOutcome.DeletePageFailed] — DeletePage atomic transaction 실패, Document
     *     무변동.
     *   - [ExecutionOutcome.WordSelected] — selection 만 변경, Document 무변동.
     *   - [ExecutionOutcome.WordAbsentCaretPlaced] — cursor 만 변경, Document 무변동.
     *   - [ExecutionOutcome.TextUnitSelected] — selection 만 변경, Document 무변동.
     *   - [ExecutionOutcome.TextUnitAbsentCaretPlaced] — cursor 만 변경, Document 무변동.
     *
     * @param command dispatch 된 [EditorCommand].
     * @param outcome [execute] 결과의 [ExecutionOutcome].
     * @return push 해야 하면 true, 아니면 false.
     */
    private fun shouldRecordUndo(
        command: EditorCommand,
        outcome: ExecutionOutcome
    ): Boolean {
        // Undo / Redo / RollbackToSnapshot 은 push 0.
        when (command) {
            EditorCommand.Undo,
            EditorCommand.Redo,
            is EditorCommand.RollbackToSnapshot -> return false
            // cursor / selection 만 변경하는 명령 — Document mutation 0.
            is EditorCommand.MoveCursor,
            is EditorCommand.ExtendSelection,
            is EditorCommand.SelectWordAt,
            is EditorCommand.SelectTextUnitAt,
            is EditorCommand.AlignSelectionFocus,
            EditorCommand.CollapseSelection,
            EditorCommand.SelectPageText -> return false
            else -> Unit
        }

        // mutation 발생 가능 명령 — outcome 으로 판정.
        return when (outcome) {
            ExecutionOutcome.Success -> true
            is ExecutionOutcome.OverlayAdded -> true
            is ExecutionOutcome.NoOp,
            is ExecutionOutcome.BackspaceNoOp,
            is ExecutionOutcome.PromotionFailed,
            is ExecutionOutcome.SplitFailed,
            is ExecutionOutcome.MergeFailed,
            is ExecutionOutcome.DeletePageFailed,
            ExecutionOutcome.WordSelected,
            ExecutionOutcome.WordAbsentCaretPlaced,
            is ExecutionOutcome.TextUnitSelected,
            is ExecutionOutcome.TextUnitAbsentCaretPlaced -> false
        }
    }

    /**
     * [EditorCommand] 별 debounce buffering 대상 여부를 판정.
     *
     * 연속 타이핑 (텍스트 삽입 / 삭제) 은 짧은 시간 안에 여러 mutation 이 발생하므로
     * [UndoStack.push] 의 debounce 메커니즘을 활용하여 단일 Undo entry 로 묶습니다.
     * 서식 변경 / 구조 변경 (Enter, 페이지 분할 등) 은 각각 별도 Undo entry 로 기록하여
     * 사용자가 개별 동작 단위로 Undo 할 수 있도록 합니다.
     *
     * push 대상이 아닌 command (Undo / Redo / RollbackToSnapshot / MoveCursor /
     * ExtendSelection / SelectWordAt / SelectTextUnitAt / AlignSelectionFocus /
     * CollapseSelection / SelectPageText) 는 [shouldRecordUndo] 에서 이미 걸러지므로 본 함수에
     * 도달하지 않습니다. 방어적으로 false 를 반환합니다 (만약 도달하더라도 별도 entry 로 push —
     * 안전 방향).
     *
     * @param command 판정 대상 [EditorCommand].
     * @return true 이면 debounce 대상 (연속 push 시 skip 가능), false 이면 별도 entry 생성.
     */
    private fun isBufferable(command: EditorCommand): Boolean = when (command) {
        // 연속 입력 — debounce 대상.
        is EditorCommand.InsertText -> true
        EditorCommand.DeleteBackward -> true
        EditorCommand.DeleteForward -> true
        is EditorCommand.ReplaceTextBeforeCursor -> true

        // 구조 변경 — 별도 Undo entry.
        EditorCommand.InsertParagraphBreak -> false
        is EditorCommand.ApplyTextFormat -> false
        is EditorCommand.ApplyTextFormatToPrecedingText -> false
        is EditorCommand.ApplyParagraphFormat -> false
        is EditorCommand.ApplyPageSettings -> false
        is EditorCommand.AddOverlay -> false
        is EditorCommand.RemoveOverlay -> false
        is EditorCommand.ReplaceOverlay -> false
        is EditorCommand.RelocateOverlay -> false
        is EditorCommand.ReorderOverlay -> false
        is EditorCommand.InsertNewPageAfter -> false
        EditorCommand.SplitPageAtCursor -> false
        is EditorCommand.MergeAdjacentPages -> false
        is EditorCommand.DeletePage -> false
        EditorCommand.DeleteSelection -> false

        // push 대상 아님 — shouldRecordUndo 에서 걸러지므로 도달하지 않음. 방어적 false.
        EditorCommand.Undo -> false
        EditorCommand.Redo -> false
        is EditorCommand.RollbackToSnapshot -> false
        is EditorCommand.MoveCursor -> false
        is EditorCommand.ExtendSelection -> false
        is EditorCommand.SelectWordAt -> false
        is EditorCommand.SelectTextUnitAt -> false
        is EditorCommand.AlignSelectionFocus -> false
        EditorCommand.CollapseSelection -> false
        EditorCommand.SelectPageText -> false
    }

    // =================================================================================
    // editor Spec §24 — 텍스트 선택 표면: SelectWordAt / SelectTextUnitAt / CollapseSelection /
    // extractSelectedText / DeleteSelection(선택 범위 삭제 코어) / SelectPageText(전체 선택)
    // =================================================================================

    /**
     * editor Spec §24.1 — 지점 기반 단어 선택. [executeSelectTextUnit] 의 `unit = Word` 위임
     * — long-press 어휘([EditorCommand.SelectWordAt])를 유지하기 위한 얇은 래퍼일 뿐, 범위
     * 산출 로직은 [executeSelectTextUnit] 하나뿐이다(사본 없음).
     */
    private fun executeSelectWordAt(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): EditorResult = executeSelectTextUnit(
        document, cursor, selection, pageId, pointPageLocal, TextSelectionUnit.Word
    )

    /**
     * editor Spec §24.10 / §24.1(단어 공용 게이트) — 지점 기반 텍스트 단위 선택.
     * [EditorCommand.SelectWordAt] (long-press,
     * `unit = Word`) 과 [EditorCommand.SelectTextUnitAt] (더블탭 `Sentence` · 트리플탭
     * `Paragraph`) 의 공용 실행부다.
     *
     * [pointPageLocal] 을 [LayoutEngine.hitTestText] 로 hit test 한 후, 그 위치가 실제 글자
     * box 안이면([isPointOnGlyphAt] — 세 단위가 공유하는 게이트, ADR-0116) [TextBoundaryResolver]
     * 로 [unit] 에 대응하는 범위(단어 / 문장 / 문단)를 산출해 selection 을 그 범위로 설정한다.
     * hit test 실패(적중 게이트 밖(텍스트 extent 밖 여백) / page 미발견 / 빈 슬라이스) 또는
     * hit 된 paragraph 가 Document 에서 발견되지 않으면 입력을 그대로 보존한
     * [ExecutionOutcome.NoOp] 을 반환한다. 범위가 없으면(공백 · 구두점 · 빈 문단 · 글자 box
     * 밖) cursor 만 그 지점에 배치하고 selection 을 collapse 한다 — outcome 은 [unit] 이
     * [TextSelectionUnit.Word] 면 [ExecutionOutcome.WordSelected] /
     * [ExecutionOutcome.WordAbsentCaretPlaced], 그 외(`Sentence`/`Paragraph`)면
     * [ExecutionOutcome.TextUnitSelected] / [ExecutionOutcome.TextUnitAbsentCaretPlaced] 로
     * 갈린다(어휘 보존, ADR-0116).
     */
    private fun executeSelectTextUnit(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        pageId: PageId,
        pointPageLocal: PointEMU,
        unit: TextSelectionUnit
    ): EditorResult {
        val hit = layoutEngine.hitTestText(document, pageId, pointPageLocal)
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(SELECT_WORD_AT_UNRESOLVABLE_REASON)
            )
        val paragraph = document.findParagraph(hit.paragraphId)
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(SELECT_WORD_AT_UNRESOLVABLE_REASON)
            )
        val hitCursor = Cursor(hit.paragraphId, hit.charOffset, hit.affinity)
        val onGlyph = isPointOnGlyphAt(document, pageId, hit, pointPageLocal)
        val range = if (onGlyph) {
            when (unit) {
                TextSelectionUnit.Word ->
                    TextBoundaryResolver.wordRangeAt(paragraph.plainText(), hit.charOffset)
                TextSelectionUnit.Sentence ->
                    TextBoundaryResolver.sentenceRangeAt(paragraph.plainText(), hit.charOffset)
                TextSelectionUnit.Paragraph ->
                    TextBoundaryResolver.paragraphRange(paragraph.plainText())
            }
        } else {
            null
        }
        if (range == null) {
            return EditorResult(
                document = document,
                cursor = hitCursor,
                selection = Selection.collapsed(hitCursor),
                outcome = textUnitAbsentOutcome(unit)
            )
        }
        val anchor = Cursor(hit.paragraphId, range.start)
        val focus = Cursor(hit.paragraphId, range.endExclusive)
        return EditorResult(
            document = document,
            cursor = focus,
            selection = Selection(anchor = anchor, focus = focus),
            outcome = textUnitSelectedOutcome(unit)
        )
    }

    /** [unit] 에 대응하는 "범위 선택됨" outcome — [TextSelectionUnit.Word] 는 어휘 보존. */
    private fun textUnitSelectedOutcome(unit: TextSelectionUnit): ExecutionOutcome =
        when (unit) {
            TextSelectionUnit.Word -> ExecutionOutcome.WordSelected
            TextSelectionUnit.Sentence, TextSelectionUnit.Paragraph ->
                ExecutionOutcome.TextUnitSelected(unit)
        }

    /** [unit] 에 대응하는 "범위 부재, caret 배치" outcome — [TextSelectionUnit.Word] 는 어휘 보존. */
    private fun textUnitAbsentOutcome(unit: TextSelectionUnit): ExecutionOutcome =
        when (unit) {
            TextSelectionUnit.Word -> ExecutionOutcome.WordAbsentCaretPlaced
            TextSelectionUnit.Sentence, TextSelectionUnit.Paragraph ->
                ExecutionOutcome.TextUnitAbsentCaretPlaced(unit)
        }

    /**
     * editor Spec §24.9 — [EditorCommand.AlignSelectionFocus] 실행부.
     *
     * [selection] 을 Document 순서로 정렬(`orderSelectionByDocumentPosition`)해 [edge] 가
     * 가리키는 끝(시작 / 끝)을 얻는다. 그 끝이 이미 [Selection.focus] 면 정렬할 것이 없어
     * `NoOp`. 아니면 anchor / focus 를 그대로 맞바꾼다 — 각 `Cursor` 인스턴스(affinity 포함)를
     * 재계산 없이 교환할 뿐이다. Document 는 무변동이며 cursor 는 새 focus 로 갱신된다.
     */
    private fun executeAlignSelectionFocus(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        edge: SelectionEdge
    ): EditorResult {
        if (selection.isCollapsed) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("AlignSelectionFocus selection collapsed")
            )
        }
        val ordered = orderSelectionByDocumentPosition(document, selection)
        val target = if (edge == SelectionEdge.Start) ordered.start else ordered.end
        if (selection.focus.samePositionAs(target)) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("AlignSelectionFocus already focus")
            )
        }
        val newFocus = selection.anchor
        val newAnchor = selection.focus
        return EditorResult(
            document = document,
            cursor = newFocus,
            selection = Selection(anchor = newAnchor, focus = newFocus),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * [hit] 의 charOffset 이 가리키는 글자의 실제 selection box 안에 [pointPageLocal] 이 있는지
     * 판정 — "본문 빈 공간" 위 long-press 를 caret 배치로 귀결시키는 술어다.
     *
     * `[hit.charOffset, hit.charOffset + 1)` 구간의 [LayoutEngine.resolveSelectionBounds] 로
     * 그 글자의 box 를 얻고, 같은 [pageId] fragment 의 rect 중 하나라도 점을 포함하면 글자
     * 위로 판정한다. 마지막 줄 아래(Y 밖) · 줄 끝 오른쪽(빈 range → rect 없음) · wrap 줄 끝
     * (다음 글자가 다음 줄) · 빈 문단 · 들여쓰기 왼쪽 여백이 모두 이 검사 하나로 걸러진다.
     */
    private fun isPointOnGlyphAt(
        document: Document,
        pageId: PageId,
        hit: TextHitResult,
        pointPageLocal: PointEMU
    ): Boolean {
        val fragments = layoutEngine.resolveSelectionBounds(
            document = document,
            startParagraphId = hit.paragraphId,
            startCharOffset = hit.charOffset,
            endParagraphId = hit.paragraphId,
            endCharOffset = hit.charOffset + 1
        )
        val rects = fragments.filter { it.pageId == pageId }.flatMap { it.rects }
        return rects.any { it.contains(pointPageLocal.x, pointPageLocal.y) }
    }

    /**
     * editor Spec §24.5 — selection 을 Document 순서 시작점으로 collapse(cursor 도 그 지점).
     * 기준점은 [PageTextSelection.anchorPoint] — 전체 선택과 같은 함수이므로 collapse
     * 전후 [resolveDisplayPageId] 가 불변이다. Document 무변동.
     *
     * 이미 collapsed 인 selection 에 호출되면 [ExecutionOutcome.NoOp] 를 반환한다(변경 없음).
     *
     * [executeMoveCursor] 의 [CursorTarget.Coordinate] 미해상 arm 이 비-collapsed 입력에 한해
     * 이 함수에 위임한다.
     */
    private fun executeCollapseSelection(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult {
        if (selection.isCollapsed) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("CollapseSelection selection already collapsed")
            )
        }
        val landing = PageTextSelection.anchorPoint(document, cursor, selection)
        return EditorResult(
            document = document,
            cursor = landing,
            selection = Selection.collapsed(landing),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * editor Spec §4.2.4 — 현재 selection 범위 삭제.
     *
     * collapsed selection · 어느 끝점이든 미해상 · offset 상한 초과는 [ExecutionOutcome.NoOp]
     * 로 강등한다. 선택이 하나의 흐름(PermanentPage) 안이면 그 구간만 지우고, 여러 흐름에
     * 걸쳐 있으면 [com.starpiece.docunote.domain.document.flowSegmentsBetween] 이 분해한
     * 구간마다 독립적으로 [deleteFlowCharRange] 를 적용한다 — 흐름끼리는 잇지 않고 페이지
     * 구조를 그대로 보존하며, reflow 는 바뀐 흐름 전부를 한 번의
     * [LayoutEngine.applyTextFlowChange] 로 요청한다(흐름 격리, ADR-0134 3항). 흐름 경계만
     * 덮어 실제 삭제 구간이 없는 선택은 입력 문서 인스턴스를 그대로 돌리는
     * [ExecutionOutcome.Success] 다(ADR-0134 6항). 성공 시 커서는 언제나 정렬된
     * 시작점(= 시작 흐름 구간의 접합점과 같은 값, [deleteFlowCharRange] 와 동형)에 놓이고
     * selection 은 그 지점에서 collapse 된다 — 시작 흐름의 구간이 버려져도 같은 식이 성립한다.
     *
     * 끝점 해상은 [orderSelectionEndpoints] 의 non-null 반환에 기대지 않고 본 함수가 각각
     * [findOwningPermanentPage] 로 명시 검사한다 — 정렬 helper 의 동일 문단 단축 갈래는 owner
     * 해상을 하지 않고도 non-null 을 돌리므로, 그 값을 그대로 `!!` 하면 파괴 연산이 dispatch
     * 코루틴으로 NPE 를 새게 한다.
     */
    private fun executeDeleteSelection(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult {
        if (selection.isCollapsed) {
            return noOpResult(document, cursor, selection, "DeleteSelection with collapsed selection")
        }
        val ordered = orderSelectionEndpoints(document, selection)
            ?: return degradeCursorUnresolvable(document, cursor, selection, selection.anchor.paragraphId, "DeleteSelection")
        val (start, end) = ordered
        val (startOwner, startIndex) = document.findOwningPermanentPage(start.paragraphId)
            ?: return degradeCursorUnresolvable(document, cursor, selection, start.paragraphId, "DeleteSelection")
        val (endOwner, endIndex) = document.findOwningPermanentPage(end.paragraphId)
            ?: return degradeCursorUnresolvable(document, cursor, selection, end.paragraphId, "DeleteSelection")
        val startLength = startOwner.flow.paragraphs[startIndex].textLength()
        val endLength = endOwner.flow.paragraphs[endIndex].textLength()
        if (start.charOffset !in 0..startLength || end.charOffset !in 0..endLength) {
            return noOpResult(document, cursor, selection, "DeleteSelection offset out of paragraph range")
        }
        val segments = document.flowSegmentsBetween(
            startParagraphId = start.paragraphId,
            startCharOffset = start.charOffset,
            endParagraphId = end.paragraphId,
            endCharOffset = end.charOffset
        ) ?: return degradeCursorUnresolvable(document, cursor, selection, start.paragraphId, "DeleteSelection")

        val nonEmptySegments = segments.filterNot {
            it.startParaIndex == it.endParaIndex && it.startCharOffset == it.endCharOffset
        }
        val newCursor = Cursor(start.paragraphId, start.charOffset)
        if (nonEmptySegments.isEmpty()) {
            // 흐름 경계만 덮은 선택(구간이 전부 비어 있음) — 실 삭제가 없으므로 입력
            // document 인스턴스를 그대로 돌린다.
            return EditorResult(
                document = document,
                cursor = newCursor,
                selection = Selection.collapsed(newCursor),
                outcome = ExecutionOutcome.Success
            )
        }

        var updatedDocument = document
        val changedOwnerIds = mutableSetOf<PageId>()
        val invalidatedParagraphIds = mutableSetOf<ParagraphId>()
        for (segment in nonEmptySegments) {
            val deletion = deleteFlowCharRange(
                segment.owner.flow.paragraphs,
                FlowCharSpan(segment.startParaIndex, segment.startCharOffset, segment.endParaIndex, segment.endCharOffset)
            )
            val updatedOwner = PermanentPage(
                id = segment.owner.id,
                pageSettings = segment.owner.pageSettings,
                overlays = segment.owner.overlays,
                flow = TextFlow(paragraphs = deletion.newParagraphs),
                ephemeralPageIds = segment.owner.ephemeralPageIds
            )
            updatedDocument = replacePage(updatedDocument, segment.owner.id, updatedOwner)
            changedOwnerIds += segment.owner.id
            invalidatedParagraphIds += deletion.invalidatedParagraphIds
        }

        val reflowed = layoutEngine.applyTextFlowChange(
            updatedDocument,
            changedPermanentPageIds = changedOwnerIds,
            invalidatedParagraphIds = invalidatedParagraphIds
        )
        return EditorResult(
            document = reflowed,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * 선택 인지 표시 페이지. collapsed 면 커서, 아니면 Document 순서 시작점
     * ([PageTextSelection.anchorPoint])의 표시 페이지를 [LayoutEngine.resolveCaretPosition] 으로
     * 해상한다(editor Spec §24.8). 전체 선택([resolveSelectAllRange])과 그 활성 술어
     * [canSelectPageText] 가 쓰는 합성 지점이다 — 페이지 삭제는 이 질의를 쓰지 않고 명령이 실은
     * 페이지를 대상으로 삼는다(editor Spec §8.7.1).
     */
    override fun resolveDisplayPageId(document: Document, cursor: Cursor, selection: Selection): PageId? {
        val point = PageTextSelection.anchorPoint(document, cursor, selection)
        return layoutEngine.resolveCaretPosition(document, point.paragraphId, point.charOffset, point.affinity)
            ?.pageId
    }

    /**
     * editor Spec §24.8 — anchor point(collapsed 면 [cursor], 아니면 정렬 start)의 표시 페이지
     * 텍스트 범위. 해상 실패 · 텍스트 없음이면 `null`. [resolveSelectAllRange] 의 낙하 갈래로만
     * 쓰인다.
     */
    private fun resolvePageTextRange(document: Document, cursor: Cursor, selection: Selection): Selection? =
        resolveDisplayPageId(document, cursor, selection)?.let { PageTextSelection.rangeOf(document, it) }

    /**
     * editor Spec §24.8 — 전체 선택([EditorCommand.SelectPageText]) 대상 범위. [selection] 이
     * 텍스트를 걸친 시각 페이지가 2장 이상이면(흐름 무관) 그 전 구간([PageTextSelection.spannedRange]),
     * 아니면 표시 페이지 하나([resolvePageTextRange]) — ADR-0136.
     *
     * [executeSelectPageText] 와 [canSelectPageText] 의 유일 합성 지점이다 — 같은 합성을 다른
     * 곳에서 다시 조립하지 않는다.
     */
    private fun resolveSelectAllRange(document: Document, cursor: Cursor, selection: Selection): Selection? =
        PageTextSelection.spannedRange(document, selection) ?: resolvePageTextRange(document, cursor, selection)

    /**
     * editor Spec §24.8 — 전체 선택 본문.
     *
     * 대상 범위에 선택할 텍스트가 없거나(범위 해상 실패) 이미 전부 선택돼 있으면
     * [ExecutionOutcome.NoOp] — document / cursor / selection 모두 입력 그대로 보존한다.
     * 성공 시 selection 은 산출된 범위(anchor = 시작, focus = 끝) 그대로이고 커서는 focus 에
     * 놓인다([executeSelectWordAt] / [executeExtendSelection] 과 같은 처분).
     */
    private fun executeSelectPageText(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult {
        val range = resolveSelectAllRange(document, cursor, selection)
            ?: return noOpResult(document, cursor, selection, "SelectPageText no selectable text on display page")
        if (PageTextSelection.isFullySelected(document, selection, range)) {
            return noOpResult(document, cursor, selection, "SelectPageText already fully selected")
        }
        return EditorResult(
            document = document,
            cursor = range.focus,
            selection = range,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * editor Spec §24.8 — [EditorCommand.SelectPageText] 활성 술어. [resolveSelectAllRange] 로
     * 산출한 범위가 존재하고 아직 전부 선택돼 있지 않으면 true.
     */
    override fun canSelectPageText(document: Document, cursor: Cursor, selection: Selection): Boolean =
        resolveSelectAllRange(document, cursor, selection)?.let { !PageTextSelection.isFullySelected(document, selection, it) }
            ?: false

    /**
     * editor Spec §24.2 / §13.1 — selection 범위의 plain text 추출.
     *
     * collapsed 면 즉시 `""`. 아니면 [orderSelectionByDocumentPosition] 으로 anchor/focus 를
     * Document 순서로 정렬한 후 [SelectionText.extract] 순수 함수에 위임한다.
     */
    override fun extractSelectedText(document: Document, selection: Selection): String {
        if (selection.isCollapsed) return ""
        val ordered = orderSelectionByDocumentPosition(document, selection)
        return SelectionText.extract(document, ordered.start, ordered.end)
    }

    // =================================================================================
    // 참고: editor Spec §9 · §11.1 — RollbackToSnapshot (IME composing cancel path)
    // =================================================================================

    /**
     * editor Spec §11.1 · §10.4 — 명시 [snapshot] 으로 rollback. IME composing cancel path 의 단일 진입점.
     *
     * UndoStack 외부 동작:
     * 본 메서드는 UndoStack / RedoStack 에 새 entry 를 push 하지 않습니다. composing 시작
     * 시점에 보존된 [DocumentSnapshot] 을 그대로 모델 / cursor / selection 에 복원합니다.
     *
     * **LayoutEngine 전체 재계산**:
     * composing 중에는 갱신마다 삽입([EditorCommand.InsertText]) · 커서 앞 대체
     * ([EditorCommand.ReplaceTextBeforeCursor]) 가 dispatch 되므로 incremental cascading reflow
     * 만으로는 임의 시점으로의 jump rollback 결과를 표현할 수 없습니다. 따라서 본 메서드는 [LayoutEngine.layoutDocument] 로 전체
     * 재계산을 위임하여 EphemeralPage chain / lineLayout / boundary cache 를 일관 갱신합니다.
     *
     * **outcome**:
     * 본 dispatch 는 사용자 의도된 모델 변경이 아닌 "취소 동작" 이지만, ViewModel 관점
     * 에서는 모델 / cursor / selection 이 갱신되는 정상 dispatch 이므로
     * [ExecutionOutcome.Success] 를 반환합니다.
     *
     * **[EditorResult.revealTarget] 은 언제나 `null`**:
     * [undo]/[redo] 와 재계산 위임 형태가 같지만, 본 메서드는 한글 조합 취소마다 dispatch
     * 되는 경로이므로 뷰포트 추종·강조 신호를 싣지 않습니다 — 신호가 새면 조합 중 화면이
     * 튀어 입력이 망가집니다. 사용자 되돌림([undo]/[redo])과 조합 취소는 같은 복원 형태를
     * 쓰지만 다른 사건입니다.
     *
     * @param snapshot 복원 대상 [DocumentSnapshot] — composing 시작 시점에 보존된 (Document, Cursor, Selection).
     * @return [snapshot] 의 모델 / cursor / selection 을 그대로 보유한 [EditorResult]
     *   ([EditorResult.revealTarget] 은 `null`).
     */
    private fun executeRollbackToSnapshot(snapshot: DocumentSnapshot): EditorResult {
        val recalculatedDocument = layoutEngine.layoutDocument(snapshot.document)
        return EditorResult(
            document = recalculatedDocument,
            cursor = snapshot.cursor,
            selection = snapshot.selection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * spec §3.3 / §10 / §13.1 — caret 화면 좌표 query.
     *
     * **식별자 기반 lookup 계약**: cursor 의 [Cursor.paragraphId] · [Cursor.charOffset] ·
     * [Cursor.affinity] 만으로 LayoutEngine 에 query 합니다. [Cursor] 는 페이지 정체를 보유하지
     * 않으며 query 결과의 [CaretPosition.pageId] 가 표시 페이지의 유일 권위입니다 (ADR-0031,
     * ADR-0037).
     *
     * 프로덕션 호출 0 — 재바인딩 가드 테스트(`EditorEngineImplRebindLayoutEngineGuardTest` 등)가
     * 이 계약의 소비자다. 프로덕션 caret 경로는 `EditorCanvas` → `LayoutEngine.resolveCaretPosition`
     * 로 직결되며 이 함수를 거치지 않는다.
     *
     * @return [LayoutEngine.resolveCaretPosition] 결과. paragraph 가 Document 에서 제거된 경우 null.
     */
    override fun queryCaretScreenPosition(document: Document, cursor: Cursor): CaretPosition? =
        layoutEngine.resolveCaretPosition(
            document = document,
            paragraphId = cursor.paragraphId,
            charOffset = cursor.charOffset,
            affinity = cursor.affinity
        )

    /**
     * spec §10 / §13.1 — selection 영역 query.
     *
     * **identifier-based lookup**: selection 의 anchor / focus [Cursor.paragraphId]
     * 와 [Cursor.charOffset] 만으로 LayoutEngine 에 query 합니다. anchor 와 focus 의 정렬은
     * Document 안 paragraph 순서를 기준으로 [orderSelectionByDocumentPosition] 으로 사전 결정.
     *
     * @return collapsed selection 이면 emptyList, 그 외에는 [LayoutEngine.resolveSelectionBounds]
     *         결과 (line / page 단위 [SelectionFragment] list).
     */
    override fun querySelectionBounds(
        document: Document,
        selection: Selection
    ): List<SelectionFragment> {
        if (selection.isCollapsed) return emptyList()
        val ordered = orderSelectionByDocumentPosition(document, selection)
        return layoutEngine.resolveSelectionBounds(
            document = document,
            startParagraphId = ordered.start.paragraphId,
            startCharOffset = ordered.start.charOffset,
            endParagraphId = ordered.end.paragraphId,
            endCharOffset = ordered.end.charOffset
        )
    }

    /**
     * spec §11 / §13.1 — 사용자 좌표 → cursor 매핑.
     *
     * Page-local EMU 좌표 [pointPageLocal] 를 [LayoutEngine.hitTestText] 로 paragraph / char 에
     * 매핑한 후 [Cursor] 로 변환 — 논리 위치와 함께 hit 결과의 시각 축(`affinity`)을 그대로
     * 싣는다. hit test 가 실패하면 null 반환 (Page 미발견 /
     * 적중 게이트 밖(텍스트 extent 밖 여백) / EphemeralPage orphan / 빈 슬라이스 — 게이트 안
     * 빈 영역은 마지막 표시 line 으로 clamp 되어 hit 한다).
     *
     * **identifier-based lookup 정합** — hit test 결과의 [com.starpiece.docunote.domain.layout.model.TextHitResult.paragraphId]
     * 와 [com.starpiece.docunote.domain.layout.model.TextHitResult.charOffset] 가 SSoT 식별자다.
     * [pageId] 는 hit test 입력(어느 Page 안에서 히트테스트할지)일 뿐 결과 [Cursor] 는 페이지
     * 정체를 보유하지 않는다.
     *
     * 결과·미스(Page 미발견 / 적중 게이트 밖(텍스트 extent 밖 여백) / EphemeralPage orphan /
     * 빈 슬라이스) 두 출구를 모두 `logger.debug` 로 채록한다.
     */
    override fun resolveCursorAtPoint(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU
    ): Cursor? {
        val hitResult = layoutEngine.hitTestText(
            document = document,
            pageId = pageId,
            pointPageLocal = pointPageLocal
        )
        if (hitResult == null) {
            logger.debug(
                TAG,
                "CursorAtPoint page=${pageId.raw.take(8)} pt=(${pointPageLocal.x},${pointPageLocal.y}) " +
                    "to=null engine=${identityHex(layoutEngine)}"
            )
            return null
        }
        val cursor = Cursor(
            paragraphId = hitResult.paragraphId,
            charOffset = hitResult.charOffset,
            affinity = hitResult.affinity
        )
        logger.debug(
            TAG,
            "CursorAtPoint page=${pageId.raw.take(8)} pt=(${pointPageLocal.x},${pointPageLocal.y}) " +
                "to=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset},aff=${cursor.affinity}) " +
                "line=${hitResult.lineIndex} engine=${identityHex(layoutEngine)}"
        )
        return cursor
    }

    /**
     * 문단 식별자가 어느 PermanentPage 에도 해상되지 않는 국면의 공통 강등 (ADR-0031 규정 4 전반부 이행).
     *
     * 발화 자체가 새 결함의 신호다 — ADR-0037 이 유일 잔존 live 생산자(promote 미재매핑)를
     * 소거했으므로 본 경로는 도달 불가 국면의 방어선이다. document / cursor 는 무변동으로
     * 반환된다 (DeletePage 3중 catch 선례 [executeDeletePage] 와 동형). selection 은 호출자가
     * 전달한 값 그대로 반환되며, selection 인자를 갖지 못하는 명령부(InsertText /
     * DeleteBackward / DeleteForward / InsertParagraphBreak 계열)는 그 명령의 기존 NoOp 반환과
     * 동형으로 `Selection.collapsed(cursor)` 를 전달한다.
     *
     * @param unresolvedParagraphId 실제로 해상에 실패한 문단 id. [cursor] 의 것이 아닐 수 있다
     *   (backspace impact 문단 / selection 끝점) — 사유 문자열·warning 은 이 값을 각인한다.
     * @param commandName 강등을 유발한 명령 이름 — warning 로그의 진단 맥락.
     * @see <a href="/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약">ADR-0037</a>
     */
    private fun degradeCursorUnresolvable(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        unresolvedParagraphId: ParagraphId,
        commandName: String
    ): EditorResult {
        logger.warning(
            TAG,
            "cursor-paragraph-unresolvable(${unresolvedParagraphId.raw}) in $commandName " +
                "— degraded to NoOp (ADR-0031 규정 4)"
        )
        return EditorResult(
            document = document,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.NoOp("cursor-paragraph-unresolvable(${unresolvedParagraphId.raw})")
        )
    }

    /**
     * [document] / [cursor] / [selection] 을 입력 그대로 보존한 [ExecutionOutcome.NoOp] 결과
     * 구성 축약 — 신규 실행부([executeDeleteSelection] / [executeSelectPageText])의 NoOp 강등
     * 반복을 줄인다.
     *
     * 기존 실행부 각지의 인라인 `EditorResult(..., ExecutionOutcome.NoOp(...))` 구성은
     * 파일 전역 churn 이라 본 헬퍼로 일괄 치환하지 않는다 — 신규 코드만 사용한다.
     */
    private fun noOpResult(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        reason: String
    ): EditorResult = EditorResult(
        document = document,
        cursor = cursor,
        selection = selection,
        outcome = ExecutionOutcome.NoOp(reason)
    )

    // =================================================================================
    // §4.1 — InsertText
    // =================================================================================

    /**
     * spec §4.1 — cursor 위치에 [text] 삽입.
     *
     * 1. 빈 [text] → no-op 반환 ([ExecutionOutcome.NoOp]).
     * 2. Domain Layer SSoT —
     *    [text] 안 `'\n'` 포함 시 [executeInsertTextWithLineBreaks] 위임 (Domain Layer SSoT
     *    `\n` → paragraph break 분기).
     * 3. cursor.paragraphId owner PermanentPage 검색.
     * 4. paragraph 안 Run 컬렉션에 charOffset 위치에서 [text] 삽입 ([insertIntoParagraph]).
     * 5. 새 PermanentPage / 새 Document 생성 (immutable copy-on-write).
     * 6. [LayoutEngine.applyTextFlowChange] 호출 — reflow / EphemeralPage 자동 생성·소멸.
     * 7. cursor 를 `text.length` 만큼 전진.
     *
     * @param overrideFormat non-null 이면 cursor 위치의 기존 Run.format 대신 이 format 으로
     *        새 Run 을 생성합니다 (Pending Format 소비). null 이면 착지 Run 의 format 을 따릅니다.
     */
    private fun executeInsertText(
        document: Document,
        cursor: Cursor,
        text: String,
        overrideFormat: TextFormat? = null
    ): EditorResult {
        if (text.isEmpty()) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.NoOp(INSERT_TEXT_EMPTY_REASON)
            )
        }

        // Domain Layer SSoT: newline 감지 시 paragraph split 자동 수행.
        // text 안 '\n' 포함 시 split + 순차 dispatch 위임. 미포함 시 본 path 보존 (재귀 무한 loop
        // 회피 정합 — 분기 가드 정합).
        if ('\n' in text) {
            return executeInsertTextWithLineBreaks(document, cursor, text, overrideFormat)
        }

        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "InsertText"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val updatedParagraph = insertIntoParagraph(originalParagraph, cursor.charOffset, text, overrideFormat)
        val landed = updatedParagraph.findRunAtOffset(cursor.charOffset + 1)?.format
        logger.debug(
            TAG,
            "insertText landed: case=${if (overrideFormat != null) "override" else "inherit"} " +
                "len=${text.length} bold=${landed?.bold} italic=${landed?.italic} underline=${landed?.underline}"
        )
        val updatedPermanentPage = replaceParagraph(ownerPermanentPage, paragraphIndex, updatedParagraph)
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(cursor.paragraphId)
        )

        // ADR-0106 — 꽉 찬 비말단 줄 끝에 문자를 입력한 직후 caret 은 upstream(방금 친 글자 바로
        // 뒤)에 그린다. 엔진은 라인 격자를 모르므로 무조건 Upstream 을 싣고, 그 offset 이
        // 실제 wrap 경계가 아니면 소비 질의의 정규화가 Downstream 과 같은 결과로 되돌린다.
        //
        // 외부 선례와 반대 방향인 이유: CodeMirror 는 입력 직후 assoc 를 0 으로 리셋해 축을
        // 버린다. 그 편집기는 줄 끝이 공백 접힘·소프트 랩 옵션에 따라 "글자가 없는 자리" 일 수
        // 있어 앞 줄 끝을 고집할 근거가 약하지만, 우리 격자는 char-fill 이라 모든 wrap 경계가
        // 의미 있는 글자 바로 뒤다 — 방금 친 글자가 보이는 자리에 caret 을 두는 것이 사용자
        // 관측과 일치한다.
        val newCursor = cursor.copy(charOffset = cursor.charOffset + text.length, affinity = CursorAffinity.Upstream)
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * `\n` 포함 [text] 의 split + 순차 dispatch.
     *
     * # 배경
     *
     * 텍스트 안 `'\n'` 을 문단 분리로 바꾸는 책임은 Domain Layer 의 이 경로가 단독으로 가진다.
     * 외부 진입점 (Soft IME `commitText("\n")` / 외장 키보드 `onPreviewKeyEvent` Enter / paste)
     * 무관 단일 진입점 정합 — SRP / SSoT / DIP / DRY.
     *
     * # 알고리즘
     *
     * 1. [text].split('\n') 산출 — N+1 segments (N = `'\n'` count).
     * 2. 각 segment 순차 dispatch:
     *    - `segment.isNotEmpty()` → [executeInsertText] 재귀 호출 (segment 안 `'\n'` 0 — 분기
     *      가드로 무한 loop 회피).
     *    - 마지막 segment 가 아니라면 [executeInsertParagraphBreak] 호출 (paragraph break).
     * 3. 각 단계 atomic — Document / cursor 갱신 후 다음 단계 입력으로 전달.
     *
     * # overrideFormat 전파 정책 (삽입 시작점 한정 + carrier 승계)
     *
     * Pending Format 은 "다음 입력에 적용할 서식"의 transient state 이므로 [overrideFormat] 은
     * 삽입 시작점에만 적용된다 — 첫 segment 가 비어있지 않으면 그 segment 의 [executeInsertText]
     * 가 소비하고, 첫 segment 가 비어있으면(override 가 소비될 삽입이 없음) 첫
     * [executeInsertParagraphBreak] 호출의 `seedFormat` 으로 대신 전달한다. 이후 segment 의
     * 서식은 override 가 아니라 [executeInsertParagraphBreak] 의 분할 산식이 결정한다 — 매
     * break 가 분리 지점의 실효 서식(직전 Run 또는 기존 carrier)을 다음 문단의 carrier 로
     * 시드하므로, override 없이도 분리 지점 서식이 자연히 다음 segment 로 이어진다.
     * 예: "Hello\nWorld" + overrideFormat=Bold → "Hello" (Bold) + Break(seed=직전 Run=Bold) +
     * "World" (Bold 승계). "\nHello" + overrideFormat=Bold → Break(seed=Bold) + "Hello" (Bold
     * carrier 착지).
     *
     * # 예시
     *
     * - `text == "\n"` → split == ["", ""] → InsertParagraphBreak 단독 (segment 0 empty skip;
     *   index<size-1 → break, seedFormat=overrideFormat; segment 1 empty skip; index==size-1 →
     *   no break).
     * - `text == "Hello\nWorld"` → InsertText("Hello", override) + InsertParagraphBreak(seed=null,
     *   분할 산식이 "Hello" 의 format 을 승계) + InsertText("World", override=null).
     * - `text == "\nHello"` → InsertParagraphBreak(seed=override) + InsertText("Hello",
     *   override=null — carrier 가 override 서식으로 착지).
     * - `text == "Hello\n"` → InsertText("Hello") + InsertParagraphBreak(seed=null).
     * - `text == "\n\n"` → InsertParagraphBreak(seed=overrideFormat) +
     *   InsertParagraphBreak(seed=null — carrier 승계 연쇄).
     * - `text == "A\nB\nC"` → InsertText("A") + Break(seed=null) + InsertText("B") +
     *   Break(seed=null) + InsertText("C").
     *
     * # outcome 정책
     *
     * 모든 sub-step 의 outcome 가운데 마지막 non-NoOp outcome 으로 합성. 모든 step 이 NoOp 인
     * 케이스는 본 helper 진입 자체가 `'\n' in text` 조건을 통과한 경우뿐인데, 이 경우 split
     * 결과 segments.size >= 2 이므로 최소 1 회의 [executeInsertParagraphBreak] 가 dispatch 되어
     * mutation 이 발생합니다 — 따라서 결과 outcome 은 [ExecutionOutcome.Success] 로 단일화.
     *
     * @param document 현재 [Document].
     * @param cursor 현재 [Cursor].
     * @param text 삽입 text — 호출자는 `'\n' in text` 가 true 임을 보장 (분기 가드 정합).
     * @param overrideFormat Pending Format 소비용 명시 format. 삽입 시작점(첫 segment 또는
     *        첫 break 의 carrier 시드)에만 적용.
     * @return 최종 [EditorResult] — 모든 sub-step 누적 결과.
     */
    private fun executeInsertTextWithLineBreaks(
        document: Document,
        cursor: Cursor,
        text: String,
        overrideFormat: TextFormat? = null
    ): EditorResult {
        val segments = text.split('\n')
        var currentDocument = document
        var currentCursor = cursor
        var currentSelection = Selection.collapsed(cursor)
        var lastOutcome: ExecutionOutcome = ExecutionOutcome.Success

        segments.forEachIndexed { index, segment ->
            // 1. segment 가 non-empty 면 InsertText 처리 (재귀 — '\n' 미포함 보장).
            if (segment.isNotEmpty()) {
                // overrideFormat 은 첫 segment (index == 0) 에만 적용.
                val segmentOverrideFormat = if (index == 0) overrideFormat else null
                val insertResult = executeInsertText(
                    currentDocument, currentCursor, segment, segmentOverrideFormat
                )
                currentDocument = insertResult.document
                currentCursor = insertResult.cursor
                currentSelection = insertResult.selection
                lastOutcome = insertResult.outcome
            }
            // 2. 마지막 segment 가 아니면 InsertParagraphBreak 처리.
            if (index < segments.size - 1) {
                // 첫 segment 가 비어 overrideFormat 이 삽입으로 소비되지 못한 경우에 한해
                // 첫 break 의 carrier 시드로 대신 전달한다 (ADR-0041 / editor Spec §20.3 —
                // override 전달 시 그 값 우선).
                val breakSeedFormat = if (index == 0 && segments[0].isEmpty()) overrideFormat else null
                val breakResult =
                    executeInsertParagraphBreak(currentDocument, currentCursor, breakSeedFormat)
                currentDocument = breakResult.document
                currentCursor = breakResult.cursor
                currentSelection = breakResult.selection
                lastOutcome = breakResult.outcome
            }
        }

        return EditorResult(
            document = currentDocument,
            cursor = currentCursor,
            selection = currentSelection,
            outcome = lastOutcome
        )
    }

    /**
     * paragraph 안 [charOffset] 위치에 [text] 를 삽입한 새 [Paragraph] 반환.
     *
     * # 알고리즘 (overrideFormat == null 일 때 — 착지 Run 서식 승계)
     *
     * 1. paragraph 가 빈 runs (`isEmpty()`) → 새 Run 1 개로 생성된 paragraph 반환
     *    ([TextFormat.DOCUMENT_DEFAULT] 방어 폴백 — carrier 불변식 성립 후에는 무 carrier
     *    legacy 문단에서만 이 경로에 도달한다).
     * 2. charOffset 이 속한 Run 검색 — Run 의 누적 char offset 으로 식별.
     * 3. 식별된 Run 안 local offset 위치에 [text] 삽입 — Run.format 보존.
     * 4. 착지 Run 은 [findRunIndexAtOffset] (editor Spec §20.2 F · editor Spec §20.6 착지) 로 정한다 —
     *    경계에서는 직전 Run, 선두 carrier 는 offset 0 에서 자연 착지한다. carrier 예외
     *    분기는 두지 않는다 — 경계 정책이 이미 그 형상을 포섭한다.
     * 5. 삽입 결과에서 text 가 빈 Run(carrier) 을 전량 제거한다.
     *
     * # 알고리즘 (overrideFormat != null 일 때 — Pending Format 소비)
     *
     * 1. paragraph 가 빈 runs → 새 Run(text, format=overrideFormat) 생성.
     * 2. charOffset 위치에서 기존 Run 을 분할하고, 분할 지점에 새 Run(text, format=overrideFormat)
     *    삽입. [mergeAdjacentSameFormatRuns] 호출로 불필요한 Run 분할 정리.
     *
     * @param overrideFormat non-null 이면 cursor 위치의 기존 Run.format 대신 이 format 으로
     *        새 Run 을 생성합니다 (Pending Format 소비). null 이면 착지 Run 의 format 을 따릅니다.
     */
    private fun insertIntoParagraph(
        paragraph: Paragraph,
        charOffset: Int,
        text: String,
        overrideFormat: TextFormat? = null
    ): Paragraph {
        // Case 1: paragraph 가 빈 runs — 첫 입력 시 새 Run 으로 생성.
        if (paragraph.runs.isEmpty()) {
            require(charOffset == 0) {
                "charOffset must be 0 for empty paragraph, was $charOffset"
            }
            val newRun = Run(
                id = RunId.generate(),
                text = text,
                format = overrideFormat ?: TextFormat.DOCUMENT_DEFAULT
            )
            return Paragraph(
                id = paragraph.id,
                format = paragraph.format,
                runs = listOf(newRun)
            )
        }

        // Case 2A: overrideFormat 이 non-null 이면 Run 분할 + 새 Run 삽입.
        if (overrideFormat != null) {
            return insertWithOverrideFormat(paragraph, charOffset, text, overrideFormat)
        }

        // Case 2B: overrideFormat == null — 착지 Run 은 Run 조회 SSoT 와 같은 함수로 정한다
        //   (editor Spec §20.2 F · editor Spec §20.6 착지). 경계에서는 직전 Run, 선두 carrier 는 offset 0
        //   의 첫 Run 이다.
        val landingIndex = paragraph.findRunIndexAtOffset(charOffset)
            ?: error("unreachable: runs.isEmpty() handled by Case 1")
        val runStart = paragraph.runs.take(landingIndex).sumOf { it.text.length }
        val landing = paragraph.runs[landingIndex]
        val localOffset = charOffset - runStart
        require(localOffset in 0..landing.text.length) {
            "charOffset $charOffset out of paragraph range [0, ${paragraph.textLength()}]"
        }
        val updatedRun = Run(
            id = landing.id,
            text = landing.text.substring(0, localOffset) + text + landing.text.substring(localOffset),
            format = landing.format
        )
        val updatedRuns = paragraph.runs.toMutableList().apply { this[landingIndex] = updatedRun }

        // 삽입 결과에서 text 가 빈 Run 을 전량 제거한다 — 문단당 carrier 는 입력을 받아 실
        // Run 이 되거나(위 착지) 이 정리로 제거된다. 삽입 text 는 non-empty 가 보장되므로
        // (executeInsertText 의 NoOp 가드) 결과가 통째로 비는 경우는 없다.
        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = updatedRuns.filter { it.text.isNotEmpty() }
        )
    }

    /**
     * [overrideFormat] 이 non-null 일 때의 삽입 로직 — charOffset 위치에서 기존 Run 분할 + 새 Run 삽입.
     *
     * # 알고리즘
     *
     * charOffset 위치에서 기존 runs 를 split 하고, 분할 지점에 새 Run(text, format=overrideFormat)
     * 을 삽입합니다. 삽입 후 빈 Run(carrier) 을 먼저 제거하고 그 다음 [mergeAdjacentSameFormatRuns]
     * 를 호출합니다 — 이 순서가 중요합니다: 서로 같은 format 의 두 Run 사이에 이질 carrier 가
     * 남아 있으면 병합이 성립하지 않으므로, carrier 제거를 병합보다 먼저 적용해 overrideFormat
     * 이 인접 Run.format 과 동일한 경우의 불필요한 Run 분할이 정리되도록 합니다.
     *
     * # 경계 케이스
     *
     * - charOffset == 0 (paragraph 시작): 새 Run 을 runs 앞에 삽입.
     * - charOffset == paragraphLength (paragraph 끝): 새 Run 을 runs 뒤에 삽입.
     * - charOffset 이 Run 경계: 해당 경계에서 새 Run 삽입 (Run 분할 불필요).
     * - charOffset 이 Run 내부: Run 을 분할하고 그 사이에 새 Run 삽입.
     */
    private fun insertWithOverrideFormat(
        paragraph: Paragraph,
        charOffset: Int,
        text: String,
        overrideFormat: TextFormat
    ): Paragraph {
        val newRun = Run(id = RunId.generate(), text = text, format = overrideFormat)
        val resultRuns = mutableListOf<Run>()
        var cumulativeOffset = 0
        var newRunInserted = false

        for ((runIndex, currentRun) in paragraph.runs.withIndex()) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (!newRunInserted && charOffset in runStart..runEnd) {
                val localOffset = charOffset - runStart
                val isLastRun = runIndex == paragraph.runs.size - 1
                val isAtEndBoundary = charOffset == runEnd

                if (localOffset == 0) {
                    // Run 시작 경계 — 새 Run 을 앞에 삽입.
                    resultRuns.add(newRun)
                    resultRuns.add(currentRun)
                    newRunInserted = true
                } else if (isAtEndBoundary && !isLastRun) {
                    // Run 끝 경계 (마지막 Run 아님) — 현재 Run 뒤에 새 Run 삽입.
                    resultRuns.add(currentRun)
                    resultRuns.add(newRun)
                    newRunInserted = true
                } else {
                    // Run 내부 또는 마지막 Run 끝 — 분할 후 새 Run 삽입.
                    if (localOffset > 0) {
                        resultRuns.add(
                            Run(
                                id = currentRun.id,
                                text = currentRun.text.substring(0, localOffset),
                                format = currentRun.format
                            )
                        )
                    }
                    resultRuns.add(newRun)
                    if (localOffset < currentRun.text.length) {
                        resultRuns.add(
                            Run(
                                id = RunId.generate(),
                                text = currentRun.text.substring(localOffset),
                                format = currentRun.format
                            )
                        )
                    }
                    newRunInserted = true
                }
            } else {
                resultRuns.add(currentRun)
            }
            cumulativeOffset = runEnd
        }

        // charOffset == paragraphLength (모든 Run 끝 뒤) 인데 위 loop 에서 처리되지 않은 경우.
        if (!newRunInserted) {
            resultRuns.add(newRun)
        }

        // 빈 Run 필터를 병합보다 먼저 적용한다 — 서로 같은 format 의 두 Run 사이에 낀 이질
        // carrier 가 병합을 가로막는 상태를 없앤다 (editor Spec §20.4, mergeAdjacentSameFormatRuns
        // 는 인접 동일 format 만 병합하므로 carrier 가 남아 있으면 그 병합이 성립하지 않는다).
        val mergedRuns = mergeAdjacentSameFormatRuns(resultRuns.filter { it.text.isNotEmpty() })
        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = mergedRuns
        )
    }

    // =================================================================================
    // editor Spec §4.2(목표 설계 — 참고) — DeleteBackward / DeleteForward (I-FP5 강제)
    // =================================================================================

    /**
     * spec §4.2 — Backspace 처리.
     *
     * [resolveBackspaceImpactRange] 의 결과 [BackspaceImpact] 분기:
     *   - [BackspaceImpact.WithinParagraph] → paragraph 안 char 삭제 ([deleteWithinParagraph]).
     *   - [BackspaceImpact.MergeWithPreviousParagraph] → 직전 paragraph 와 병합 ([mergeWithPreviousParagraph]).
     *   - [BackspaceImpact.NoOp] → I-FP5 강제 no-op (Document 무변동 + BackspaceNoOp outcome).
     *   - [BackspaceImpact.None] → cursor 가 유효 paragraph 에 매핑되지 않음 → [degradeCursorUnresolvable]
     *     로 NoOp 강등 (ADR-0031 규정 4 전반부).
     */
    private fun executeDeleteBackward(document: Document, cursor: Cursor): EditorResult {
        val impact = resolveBackspaceImpactRange(document, cursor)
        return when (impact) {
            is BackspaceImpact.WithinParagraph ->
                deleteWithinParagraph(document, cursor, impact)
            is BackspaceImpact.MergeWithPreviousParagraph ->
                mergeWithPreviousParagraph(document, cursor, impact)
            BackspaceImpact.NoOp -> EditorResult(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.BackspaceNoOp(
                    reason = "first-char-of-permanent-page (I-FP5 enforced)"
                )
            )
            BackspaceImpact.None ->
                degradeCursorUnresolvable(
                    document = document,
                    cursor = cursor,
                    selection = Selection.collapsed(cursor),
                    unresolvedParagraphId = cursor.paragraphId,
                    commandName = "DeleteBackward"
                )
        }
    }

    /**
     * spec §4.2 — Delete (정방향 삭제) 처리. [executeDeleteBackward] 의 대칭.
     *
     * 1. cursor 가 paragraph 끝 + 마지막 paragraph + 마지막 PermanentPage → no-op.
     * 2. cursor 가 paragraph 끝 + 같은 PermanentPage 의 다음 paragraph 존재 → 다음 paragraph 와 병합.
     * 3. cursor 가 paragraph 끝 + PermanentPage 의 마지막 paragraph + 다음 PermanentPage 존재 → no-op
     *    (I-FP5 강제 — cross-PermanentPage 병합 차단, Backspace 와 대칭).
     * 4. cursor 가 paragraph 중간 → paragraph 안 char 삭제.
     */
    private fun executeDeleteForward(document: Document, cursor: Cursor): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "DeleteForward"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val currentParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]
        val paragraphLength = currentParagraph.runs.sumOf { it.text.length }

        // Case A: paragraph 중간 — 단순 char 삭제.
        if (cursor.charOffset < paragraphLength) {
            val updatedParagraph = deleteCharAtOffset(currentParagraph, cursor.charOffset)
            val updatedPermanentPage = replaceParagraph(ownerPermanentPage, paragraphIndex, updatedParagraph)
            val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)
            val reflowedDocument = layoutEngine.applyTextFlowChange(
                document = updatedDocument,
                changedPermanentPageIds = setOf(ownerPermanentPage.id),
                invalidatedParagraphIds = setOf(cursor.paragraphId)
            )
            return EditorResult(
                document = reflowedDocument,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.Success
            )
        }

        // cursor 가 paragraph 끝 (charOffset == paragraphLength).
        val isLastParagraphInPage = paragraphIndex == ownerPermanentPage.flow.paragraphs.lastIndex

        // Case B: paragraph 끝 + 같은 PermanentPage 안 다음 paragraph 존재 → 다음 paragraph 와 병합.
        if (!isLastParagraphInPage) {
            val nextParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex + 1]
            val mergedParagraph = mergeParagraphContent(currentParagraph, nextParagraph)
            val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
                set(paragraphIndex, mergedParagraph)
                removeAt(paragraphIndex + 1)
            }
            val updatedPermanentPage = PermanentPage(
                id = ownerPermanentPage.id,
                pageSettings = ownerPermanentPage.pageSettings,
                overlays = ownerPermanentPage.overlays,
                flow = TextFlow(paragraphs = newParagraphs.toList()),
                ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
            )
            val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)
            val reflowedDocument = layoutEngine.applyTextFlowChange(
                document = updatedDocument,
                changedPermanentPageIds = setOf(ownerPermanentPage.id),
                invalidatedParagraphIds = setOf(currentParagraph.id, nextParagraph.id)
            )
            // cursor 는 mergedParagraph (currentParagraph.id) 의 paragraphLength 위치 보존.
            return EditorResult(
                document = reflowedDocument,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                outcome = ExecutionOutcome.Success
            )
        }

        // Case C: paragraph 끝 + PermanentPage 의 마지막 paragraph → I-FP5 강제 no-op.
        // (Backspace 의 NoOp 과 대칭 — cross-PermanentPage 병합은 명시 사용자 정책으로만 허용)
        return EditorResult(
            document = document,
            cursor = cursor,
            selection = Selection.collapsed(cursor),
            outcome = ExecutionOutcome.BackspaceNoOp(
                reason = "last-char-of-permanent-page (I-FP5 enforced for DeleteForward)"
            )
        )
    }

    /**
     * Backspace 의 영향 범위 결정 — cursor 의 owner PermanentPage 안으로 한정 (I-FP5 강제).
     *
     * # 분기
     *
     * - cursor.charOffset > 0 → [BackspaceImpact.WithinParagraph]
     * - cursor.charOffset == 0 + paragraphIndex > 0 → [BackspaceImpact.MergeWithPreviousParagraph]
     * - cursor.charOffset == 0 + paragraphIndex == 0 → [BackspaceImpact.NoOp] (PermanentPage
     *   첫 char — I-FP5 강제)
     * - cursor.paragraphId 가 어떤 PermanentPage 에도 속하지 않음 → [BackspaceImpact.None]
     */
    private fun resolveBackspaceImpactRange(
        document: Document,
        cursor: Cursor
    ): BackspaceImpact {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return BackspaceImpact.None
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second

        if (cursor.charOffset > 0) {
            return BackspaceImpact.WithinParagraph(
                pageId = ownerPermanentPage.id,
                paragraphId = cursor.paragraphId
            )
        }

        // cursor.charOffset == 0
        if (paragraphIndex > 0) {
            val previousParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex - 1]
            return BackspaceImpact.MergeWithPreviousParagraph(
                pageId = ownerPermanentPage.id,
                previousParagraphId = previousParagraph.id,
                currentParagraphId = cursor.paragraphId
            )
        }

        // cursor 가 owner PermanentPage 의 첫 paragraph 의 charOffset == 0 — I-FP5 강제 no-op.
        // cross-PermanentPage 의 paragraph 병합은 명시 사용자 정책으로만 허용 (spec §4.2.2).
        return BackspaceImpact.NoOp
    }

    /**
     * paragraph 안 char 삭제 — cursor.charOffset - 1 위치 char 삭제.
     */
    private fun deleteWithinParagraph(
        document: Document,
        cursor: Cursor,
        impact: BackspaceImpact.WithinParagraph
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(impact.paragraphId)
            ?: return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = impact.paragraphId,
                commandName = "DeleteBackward"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val updatedParagraph = deleteCharAtOffset(originalParagraph, cursor.charOffset - 1)
        val updatedPermanentPage = replaceParagraph(ownerPermanentPage, paragraphIndex, updatedParagraph)
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(impact.paragraphId)
        )

        // 삭제 뒤 caret 은 항상 그 자리의 downstream 자리다(ADR-0106) — 삭제는 wrap 경계를
        // 만드는 입력이 아니라 없애는 입력이라 Upstream 을 실을 근거가 없다.
        val newCursor = cursor.copy(charOffset = cursor.charOffset - 1, affinity = CursorAffinity.Downstream)
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * 직전 paragraph 와 현재 paragraph 병합 — paragraph break 삭제 + Run 컬렉션 합산.
     *
     * 병합 후 cursor 는 직전 paragraph 의 끝 (= 직전 paragraph 의 paragraphLength) 으로 이동.
     */
    private fun mergeWithPreviousParagraph(
        document: Document,
        cursor: Cursor,
        impact: BackspaceImpact.MergeWithPreviousParagraph
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(impact.previousParagraphId)
            ?: return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = impact.previousParagraphId,
                commandName = "DeleteBackward"
            )
        val ownerPermanentPage = ownerLookup.first
        val previousIndex = ownerLookup.second
        val previousParagraph = ownerPermanentPage.flow.paragraphs[previousIndex]
        val currentParagraph = ownerPermanentPage.flow.paragraphs[previousIndex + 1]

        require(currentParagraph.id == impact.currentParagraphId) {
            "Adjacent paragraph mismatch: expected ${impact.currentParagraphId.raw}, " +
                "found ${currentParagraph.id.raw}"
        }

        val previousLength = previousParagraph.runs.sumOf { it.text.length }
        val mergedParagraph = mergeParagraphContent(previousParagraph, currentParagraph)

        val newParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            set(previousIndex, mergedParagraph)
            removeAt(previousIndex + 1)
        }
        val updatedPermanentPage = PermanentPage(
            id = ownerPermanentPage.id,
            pageSettings = ownerPermanentPage.pageSettings,
            overlays = ownerPermanentPage.overlays,
            flow = TextFlow(paragraphs = newParagraphs.toList()),
            ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(previousParagraph.id, currentParagraph.id)
        )

        // cursor 는 병합된 paragraph (previousParagraph.id 보존) 의 previousLength 위치로 이동.
        val newCursor = Cursor(
            paragraphId = previousParagraph.id,
            charOffset = previousLength
        )
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * paragraph 안 [absoluteCharOffset] 위치 1 char 삭제 — Run 단위 분할.
     *
     * 삭제 결과 문단이 완전히 비면(삭제 대상 Run 이 그 문단의 유일 Run 이었던 경우) 빈
     * Run 을 제거하지 않고 그 Run 의 (id, format) 을 그대로 잔류시켜 carrier 로 삼는다 —
     * 이후 같은 위치의 입력이 삭제 직전 서식을 승계하도록 하는 문단 서식 운반체다. 문단이
     * 비지 않는 삭제(다른 Run 잔존)는 현행대로 빈 Run 을 제거한다.
     */
    private fun deleteCharAtOffset(paragraph: Paragraph, absoluteCharOffset: Int): Paragraph {
        var cumulativeOffset = 0
        val updatedRuns = mutableListOf<Run>()
        var deleted = false
        var deletedRun: Run? = null

        for (currentRun in paragraph.runs) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (!deleted && absoluteCharOffset in runStart until runEnd) {
                val localOffset = absoluteCharOffset - runStart
                val updatedText = currentRun.text.substring(0, localOffset) +
                    currentRun.text.substring(localOffset + 1)
                if (updatedText.isNotEmpty()) {
                    updatedRuns.add(
                        Run(
                            id = currentRun.id,
                            text = updatedText,
                            format = currentRun.format
                        )
                    )
                } else {
                    // updatedText 가 비면 이 Run 을 carrier 후보로 포착 (문단이 완전히
                    // 빌 때만 잔류시킨다 — 아래 resultRuns 산출부).
                    deletedRun = currentRun
                }
                deleted = true
            } else {
                updatedRuns.add(currentRun)
            }

            cumulativeOffset = runEnd
        }

        require(deleted) {
            "absoluteCharOffset $absoluteCharOffset out of paragraph range [0, $cumulativeOffset)"
        }

        val resultRuns = if (updatedRuns.isEmpty()) {
            val carrierSource = requireNotNull(deletedRun) {
                "deleteCharAtOffset: empty result without a deleted run to carry format from"
            }
            listOf(Run(id = carrierSource.id, text = "", format = carrierSource.format))
        } else {
            updatedRuns.toList()
        }

        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = resultRuns
        )
    }

    /**
     * 두 paragraph 의 Run 컬렉션을 병합 — paragraph break 가 삭제된 효과.
     *
     * 결과 paragraph 의 id / format 은 [head] 의 값을 보존합니다 (병합 시 head paragraph
     * 가 살아남는 정책 — Backspace / DeleteForward, 그리고 범위 삭제 코어 접합 양쪽에서 동일).
     *
     * concat 결과의 Run 구성에 따라 세 갈래로 정규화한 뒤, 그 산출에 [mergeAdjacentSameFormatRuns]
     * 를 적용해 인접한 동일 format Run 을 추가로 합칩니다(빈 Run 필터는 걸지 않음 — carrier
     * 시드가 있는 산출은 이미 1개 이하이므로 파괴되지 않습니다):
     * - text 가 있는 Run 이 하나라도 있으면 빈 Run(carrier) 을 전량 제거한다 — 병합된
     *   문단에는 실 텍스트만 남는다.
     * - concat 결과가 전부 빈 Run(carrier) 뿐이면 [head] 의 carrier 를 우선 보존해 1개만
     *   남긴다 — 병합 생존자가 head 이므로 head 의 문단 서식 운반체가 이긴다.
     * - concat 결과가 빈 리스트이면(양쪽 모두 무 carrier legacy 문단) 그대로 빈 리스트를
     *   유지한다 — carrier 를 갖지 않는 legacy 문단끼리의 병합 관측을 그대로 유지한다.
     *
     * 인접 동일 format 병합은 Backspace / DeleteForward / 범위 삭제 코어 접합 세 호출자
     * 공통 정규화다 — 단일 Run 문단끼리의 병합이 같은 서식이었을 때 편집 반복마다 동일
     * format Run 이 단조 증가하는 것을 막는다.
     */
    private fun mergeParagraphContent(head: Paragraph, tail: Paragraph): Paragraph {
        val combined = head.runs + tail.runs
        val nonEmptyRuns = combined.filter { it.text.isNotEmpty() }
        val normalizedRuns = when {
            nonEmptyRuns.isNotEmpty() -> nonEmptyRuns
            combined.isNotEmpty() -> combined.take(1)
            else -> combined
        }
        return Paragraph(
            id = head.id,
            format = head.format,
            runs = mergeAdjacentSameFormatRuns(normalizedRuns)
        )
    }

    // =================================================================================
    // §4.3.2 — ApplyTextFormat (selection 안 Run 분할 + format 적용)
    // =================================================================================

    /**
     * spec §4.3.2 — selection 범위에 [TextFormatPatch] 적용.
     *
     * # 정책
     *
     * - selection 이 collapsed 면 cursor 위치에 cursor.format 만 갱신 (모델 변경 0). 본 구현
     *   은 단순화를 위해 [ExecutionOutcome.NoOp] 으로 보고 (cursor 의 format 은 별도 state
     *   로 ViewModel 에서 보존, 후속 정책 변경 시 정밀화).
     * - selection 이 단일 PermanentPage(흐름) 안 + 동일 paragraph 면 그 paragraph 안 selection
     *   범위의 Run 들을 split / merge 하며 patch 적용.
     * - selection 이 단일 PermanentPage 안 + 다른 paragraph 면 시작 paragraph (start) /
     *   끝 paragraph (end) / 중간 paragraph 들 모두에 patch 적용 (각 paragraph 안 영향
     *   범위 별).
     * - selection 이 여러 PermanentPage(흐름)에 걸치면
     *   [com.starpiece.docunote.domain.document.flowSegmentsBetween] 이 분해한 구간마다
     *   위와 같은 규칙을 독립적으로 적용하고, 영향받은 흐름 전체를 한 번의
     *   [LayoutEngine.applyTextFlowChange] 로 reflow 한다 — 흐름끼리는 잇지 않는다(흐름 격리,
     *   ADR-0134 4항).
     */
    private fun executeApplyTextFormat(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        patch: TextFormatPatch
    ): EditorResult {
        if (selection.isCollapsed) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "ApplyTextFormat with collapsed selection (cursor.format pending)"
                )
            )
        }

        val orderedEndpoints = orderSelectionEndpoints(document, selection)
            ?: return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = selection,
                unresolvedParagraphId = selection.anchor.paragraphId,
                commandName = "ApplyTextFormat"
            )
        val (orderedStart, orderedEnd) = orderedEndpoints
        val segments = document.flowSegmentsBetween(
            startParagraphId = orderedStart.paragraphId,
            startCharOffset = orderedStart.charOffset,
            endParagraphId = orderedEnd.paragraphId,
            endCharOffset = orderedEnd.charOffset
        ) ?: return degradeCursorUnresolvable(
            document = document,
            cursor = cursor,
            selection = selection,
            unresolvedParagraphId = orderedStart.paragraphId,
            commandName = "ApplyTextFormat"
        )

        var updatedDocument = document
        val changedOwnerIds = mutableSetOf<PageId>()
        val invalidatedParagraphIds = mutableSetOf<ParagraphId>()
        for (segment in segments) {
            val paragraphs = segment.owner.flow.paragraphs
            val newParagraphs = paragraphs.mapIndexed { index, paragraph ->
                if (index < segment.startParaIndex || index > segment.endParaIndex) {
                    paragraph
                } else {
                    val rangeStart = if (index == segment.startParaIndex) segment.startCharOffset else 0
                    val rangeEnd = if (index == segment.endParaIndex) {
                        segment.endCharOffset
                    } else {
                        paragraph.runs.sumOf { it.text.length }
                    }
                    applyTextFormatToRange(paragraph, rangeStart, rangeEnd, patch)
                }
            }
            val updatedOwner = PermanentPage(
                id = segment.owner.id,
                pageSettings = segment.owner.pageSettings,
                overlays = segment.owner.overlays,
                flow = TextFlow(paragraphs = newParagraphs),
                ephemeralPageIds = segment.owner.ephemeralPageIds
            )
            updatedDocument = replacePage(updatedDocument, segment.owner.id, updatedOwner)
            changedOwnerIds += segment.owner.id
            invalidatedParagraphIds += newParagraphs
                .filterIndexed { index, paragraph -> paragraph !== paragraphs[index] }
                .map { it.id }
        }

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = changedOwnerIds,
            invalidatedParagraphIds = invalidatedParagraphIds
        )

        return EditorResult(
            document = reflowedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * paragraph 안 [startOffset, endOffset) 범위에 [patch] 적용 — Run 분할 + format 변경 +
     * 인접 동일 format Run 병합.
     *
     * zero-length carrier Run(`text.isEmpty()`)은 `runStart in startOffset..endOffset` 로
     * 범위 판정한다 (양끝 포함) — 일반 Run 의 `[runStart, runEnd)` 반열림 판정과 다르다. 텍스트가
     * 없는 위치를 반열림 구간이 항상 범위 밖으로 흘려, 비어있지 않은 문단 선두의 carrier(Run
     * 경계 중간 Enter 가 남긴 것)가 범위 서식 적용에서 매번 제외되고 stale 서식으로 남아
     * `findRunAtOffset(0)` 조회·차기 offset 0 삽입과 어긋나는 결함을 막는다 (editor Spec §20.4).
     *
     * `startOffset == endOffset` 는 원칙적으로 NoOp 이지만, 문단 전체가 carrier 뿐이어서
     * (0, 0) 범위로 호출되는 경우(다중 문단 선택의 빈 중간 문단)에는 예외적으로 위 zero-length
     * 분기까지 진행해 patch 를 적용한다.
     */
    private fun applyTextFormatToRange(
        paragraph: Paragraph,
        startOffset: Int,
        endOffset: Int,
        patch: TextFormatPatch
    ): Paragraph {
        require(startOffset <= endOffset) {
            "startOffset ($startOffset) must be <= endOffset ($endOffset)"
        }
        if (startOffset == endOffset && paragraph.runs.none { it.text.isEmpty() }) return paragraph

        var cumulativeOffset = 0
        val splitRuns = mutableListOf<Run>()

        for (currentRun in paragraph.runs) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length

            if (currentRun.text.isEmpty()) {
                // zero-length carrier — 분할 대상 텍스트가 없으므로 위치 포함 여부만 판정한다.
                if (runStart in startOffset..endOffset) {
                    splitRuns.add(
                        Run(id = currentRun.id, text = "", format = patch.applyTo(currentRun.format))
                    )
                } else {
                    splitRuns.add(currentRun)
                }
            } else if (runEnd <= startOffset || runStart >= endOffset) {
                // Run 이 적용 범위 밖 — 변경 없음.
                splitRuns.add(currentRun)
            } else {
                // Run 이 적용 범위와 겹침 — 최대 3 분할 (before / target / after).
                val localStart = (startOffset - runStart).coerceAtLeast(0)
                val localEnd = (endOffset - runStart).coerceAtMost(currentRun.text.length)

                if (localStart > 0) {
                    splitRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = currentRun.text.substring(0, localStart),
                            format = currentRun.format
                        )
                    )
                }
                splitRuns.add(
                    Run(
                        id = currentRun.id,
                        text = currentRun.text.substring(localStart, localEnd),
                        format = patch.applyTo(currentRun.format)
                    )
                )
                if (localEnd < currentRun.text.length) {
                    splitRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = currentRun.text.substring(localEnd),
                            format = currentRun.format
                        )
                    )
                }
            }

            cumulativeOffset = runEnd
        }

        // 인접 동일 format Run 병합.
        val mergedRuns = mergeAdjacentSameFormatRuns(splitRuns)

        return Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = mergedRuns
        )
    }

    /**
     * 인접 Run 의 format 이 정확히 동일하면 텍스트 concat + 단일 Run 으로 병합 (spec §4.3.1).
     *
     * 병합된 Run 의 id 는 head Run 의 id 를 보존합니다.
     */
    private fun mergeAdjacentSameFormatRuns(runs: List<Run>): List<Run> {
        if (runs.size < 2) return runs.toList()

        val merged = mutableListOf<Run>()
        var pendingRun = runs[0]

        for (i in 1 until runs.size) {
            val nextRun = runs[i]
            if (pendingRun.format == nextRun.format) {
                pendingRun = Run(
                    id = pendingRun.id,
                    text = pendingRun.text + nextRun.text,
                    format = pendingRun.format
                )
            } else {
                merged.add(pendingRun)
                pendingRun = nextRun
            }
        }
        merged.add(pendingRun)
        return merged.toList()
    }

    // =================================================================================
    // §4.3.1 — ApplyParagraphFormat (paragraph 단위 format 단일 교체)
    // =================================================================================

    /**
     * spec §4.3.1 — cursor 또는 selection 의 owner paragraph 들에 [ParagraphFormatPatch] 적용.
     *
     * Run 분할 / 병합은 발생하지 않습니다 (paragraph-level 속성이므로 Run 영향 0).
     *
     * selection 이 collapsed 면 cursor 의 owner paragraph 1 개에만 적용한다. 비-collapsed 면
     * cursor 를 보지 않고 [com.starpiece.docunote.domain.document.flowSegmentsBetween] 이
     * 분해한 구간(한 흐름 안이면 1개, 여러 PermanentPage(흐름)에 걸치면 흐름마다 1개)마다 그
     * 구간의 시작 paragraph index 부터 끝 paragraph index 까지(끝 char offset 이 0 이어도
     * 끝 paragraph 포함)를 독립적으로 적용하고, 영향받은 흐름 전체를 한 번의
     * [LayoutEngine.applyTextFlowChange] 로 reflow 한다 — 흐름끼리는 잇지 않는다(흐름 격리,
     * ADR-0134 4항).
     */
    private fun executeApplyParagraphFormat(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        patch: ParagraphFormatPatch
    ): EditorResult {
        if (selection.isCollapsed) {
            val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
                ?: return degradeCursorUnresolvable(
                    document = document,
                    cursor = cursor,
                    selection = selection,
                    unresolvedParagraphId = cursor.paragraphId,
                    commandName = "ApplyParagraphFormat"
                )
            val ownerPermanentPage = ownerLookup.first
            val targetParagraphIds = setOf(cursor.paragraphId)

            val newParagraphs = ownerPermanentPage.flow.paragraphs.map { paragraph ->
                if (paragraph.id in targetParagraphIds) {
                    Paragraph(
                        id = paragraph.id,
                        format = applyParagraphFormatPatch(paragraph.format, patch),
                        runs = paragraph.runs
                    )
                } else {
                    paragraph
                }
            }

            val updatedPermanentPage = PermanentPage(
                id = ownerPermanentPage.id,
                pageSettings = ownerPermanentPage.pageSettings,
                overlays = ownerPermanentPage.overlays,
                flow = TextFlow(paragraphs = newParagraphs),
                ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
            )
            val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

            val reflowedDocument = layoutEngine.applyTextFlowChange(
                document = updatedDocument,
                changedPermanentPageIds = setOf(ownerPermanentPage.id),
                invalidatedParagraphIds = targetParagraphIds
            )

            return EditorResult(
                document = reflowedDocument,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.Success
            )
        }

        val orderedEndpoints = orderSelectionEndpoints(document, selection)
            ?: return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = selection,
                unresolvedParagraphId = selection.anchor.paragraphId,
                commandName = "ApplyParagraphFormat"
            )
        val (orderedStart, orderedEnd) = orderedEndpoints
        val segments = document.flowSegmentsBetween(
            startParagraphId = orderedStart.paragraphId,
            startCharOffset = orderedStart.charOffset,
            endParagraphId = orderedEnd.paragraphId,
            endCharOffset = orderedEnd.charOffset
        ) ?: return degradeCursorUnresolvable(
            document = document,
            cursor = cursor,
            selection = selection,
            unresolvedParagraphId = orderedStart.paragraphId,
            commandName = "ApplyParagraphFormat"
        )

        var updatedDocument = document
        val changedOwnerIds = mutableSetOf<PageId>()
        val invalidatedParagraphIds = mutableSetOf<ParagraphId>()
        for (segment in segments) {
            val paragraphs = segment.owner.flow.paragraphs
            val targetIds = paragraphs.subList(segment.startParaIndex, segment.endParaIndex + 1)
                .map { it.id }
                .toSet()
            val newParagraphs = paragraphs.map { paragraph ->
                if (paragraph.id in targetIds) {
                    Paragraph(
                        id = paragraph.id,
                        format = applyParagraphFormatPatch(paragraph.format, patch),
                        runs = paragraph.runs
                    )
                } else {
                    paragraph
                }
            }
            val updatedOwner = PermanentPage(
                id = segment.owner.id,
                pageSettings = segment.owner.pageSettings,
                overlays = segment.owner.overlays,
                flow = TextFlow(paragraphs = newParagraphs),
                ephemeralPageIds = segment.owner.ephemeralPageIds
            )
            updatedDocument = replacePage(updatedDocument, segment.owner.id, updatedOwner)
            changedOwnerIds += segment.owner.id
            invalidatedParagraphIds += targetIds
        }

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = changedOwnerIds,
            invalidatedParagraphIds = invalidatedParagraphIds
        )

        return EditorResult(
            document = reflowedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    // =================================================================================
    // Editor Spec §8.6 ApplyPageSettings
    // =================================================================================

    /**
     * Editor Spec §8.6 — [pageId] PermanentPage 의 [PageSettings] 갱신 + 단일 PermanentPage
     * reflow.
     *
     * # 알고리즘
     *
     * 1. [pageId] 의 [Page] 검색 ([com.starpiece.docunote.domain.document.findPage]) — 미발견 시
     *    [ExecutionOutcome.NoOp] + Document 무변동.
     * 2. 대상 Page 가 [com.starpiece.docunote.domain.document.model.EphemeralPage] 인 경우
     *    [ExecutionOutcome.NoOp] + Document 무변동 (
     *    PermanentPage 만 허용).
     * 3. 대상 [PermanentPage] 의 pageSettings 를 [pageSettings] 로 교체 (immutable
     *    copy-on-write — flow / ephemeralPageIds 보존). overlays 는 새 페이지 사각형 기준으로
     *    [translatedIntoPage] 를 적용한다 — 새 치수에서 페이지 밖에 놓이게 된 도형·이미지는 같은 명령
     *    안에서 페이지 안으로 평행 이동하고(되돌리면 용지와 위치가 함께 돌아온다), 손글씨와 이미 안에
     *    있는 element 는 같은 인스턴스로 남는다. 아무것도 옮기지 않으면 원래 목록 인스턴스를 그대로 쓴다.
     * 4. [LayoutEngine.applyTextFlowChange] 호출 — `changedPermanentPageIds = setOf(pageId)`
     *    (변경 PermanentPage 만 reflow).
     * 5. cursor / selection 보존 — pageSettings 변경은 paragraph 식별자 / charOffset 자체에는
     *    영향 0.
     *
     * # invariant
     *
     * - I-FP5 (흐름 격리): 본 메서드의 reflow 영향 범위는 [pageId] 의 PermanentPage 안 흐름 (자기
     *   TextFlow + 자식 EphemeralPage chain) 으로 한정. 다른 PermanentPage 영향 0.
     *
     * # outcome
     *
     * - [ExecutionOutcome.Success] — PermanentPage 입력 + pageSettings 적용 성공.
     * - [ExecutionOutcome.NoOp] — pageId 미발견 또는 EphemeralPage 입력 .
     */
    private fun executeApplyPageSettings(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        pageId: PageId,
        pageSettings: PageSettings
    ): EditorResult {
        val page: Page = document.findPage(pageId) ?: return EditorResult(
            document = document,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.NoOp("page-not-found: ${pageId.raw}")
        )

        // PermanentPage 만 허용 (EphemeralPage 입력은 NoOp)
        if (page is EphemeralPage) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "ephemeral-page-input-not-supported: ${pageId.raw}"
                )
            )
        }

        val targetPermanentPage = page as PermanentPage

        // 자기 pageSettings 교체 — immutable copy-on-write (flow / ephemeralPageIds 보존). 새 치수에서
        // 페이지 밖에 놓이게 된 도형·이미지는 페이지 안으로(손글씨 · 이미 안인 element 는 같은 인스턴스).
        val newPageRect = pageSettings.pageSize.toRectEMU()
        val placedOverlays = targetPermanentPage.overlays.map { it.translatedIntoPage(newPageRect) }
        val overlays = if (placedOverlays.indices.all { placedOverlays[it] === targetPermanentPage.overlays[it] }) {
            targetPermanentPage.overlays
        } else {
            placedOverlays
        }
        val updatedPermanentPage = PermanentPage(
            id = targetPermanentPage.id,
            pageSettings = pageSettings,
            overlays = overlays,
            flow = targetPermanentPage.flow,
            ephemeralPageIds = targetPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, targetPermanentPage.id, updatedPermanentPage)

        // 변경 PermanentPage 만 reflow (다른 PermanentPage 영향 0 — I-FP5 정합).
        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(targetPermanentPage.id)
        )

        // pageSettings 변경은 paragraphId / charOffset 자체에 영향 0 — cursor / selection 보존.
        return EditorResult(
            document = reflowedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    // =================================================================================
    // editor Spec §5(목표 설계 — 참고) — AddOverlay (PermanentPage 단순 추가 vs EphemeralPage 격상 트리거)
    // =================================================================================

    /**
     * spec §5 — [target] 이 산출하는 [Page] 에 [newOverlay] 추가.
     *
     * # target 산출 (공급형)
     *
     * [EditorCommand.AddOverlay.Target.Page] — 손글씨 / 도형은 획이 떨어진 band 의 ownerPageId
     * 를, 이미지는 배치 모드에서 사용자가 누른 페이지를 dispatch 시점에 이미 확정해 전달합니다
     * — 문서 안에 유효하면 **재해석 없이 그대로** 사용합니다(명령 인자 권위 — cursor 재해석으로
     * 대체하면 오히려 귀속이 어긋납니다).
     *
     * # 폴백 사다리 (ADR-0031 규정 4 후반부)
     *
     * 명령 인자의 pageId 가 Document 안에 없으면(dangling — 선행 명령이 그 페이지를 없앤 뒤의
     * dispatch) [resolveOverlayFallbackPage] 가 순서대로 시도합니다 — ① [cursor] 소유
     * [PermanentPage] → ② 문서의 첫 [PermanentPage] → ③ 폴백도 불가하면 [ExecutionOutcome.NoOp].
     * 폴백 산출은 항상 [PermanentPage] 이므로 격상(promote) 부작용이 없습니다. 폴백이 발동하면
     * [logger] 로 관측을 남깁니다(무음 보존 — Snackbar 는 띄우지 않습니다).
     *
     * # 분기 (targetPage 확정 후)
     *
     * 1. [PermanentPage] 면 → [addOverlayToPermanentPage] 로 overlays 에 단순 append (격상
     *    트리거 0).
     * 2. [EphemeralPage] 면 → [promoteEphemeralPageAndAddOverlay] 로 [LayoutEngine.promote]
     *    atomic 6-step transaction 호출 (격상 트리거 발동). PageId 가 승계되어 cursor /
     *    selection 재매핑 불필요 (I-FP3).
     *
     * # 격상 실패 처리
     *
     * [LayoutEngine.promote] 가 [PromotionFailureException] throw 시 본 구현체가 catch 하여
     * Document 를 무변동 상태로 보존 + [OverlayAddResult.PromotionFailed] outcome 으로 ViewModel
     * 에 보고. cursor / selection 도 무변동.
     *
     * @param target overlay 추가 대상의 산출 권위 (공급형).
     * @param newOverlay 추가할 [PageElement] (StrokeElement / ShapeElement / ImageElement 모두
     *                   동일 path).
     * @see <a href="/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
     * @see <a href="/Decisions/ADR-0037-커서페이지식별자소거와소비시점산출계약">ADR-0037</a>
     */
    private fun executeAddOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: EditorCommand.AddOverlay.Target,
        newOverlay: PageElement
    ): EditorResult {
        val targetPage: Page = when (target) {
            is EditorCommand.AddOverlay.Target.Page ->
                document.findPage(target.pageId)
                    ?: resolveOverlayFallbackPage(
                        document = document,
                        cursor = cursor,
                        danglingPageId = target.pageId
                    )
                    ?: return EditorResult(
                        document = document,
                        cursor = cursor,
                        selection = selection,
                        outcome = ExecutionOutcome.NoOp(
                            "add-overlay-target-unresolvable(${target.pageId.raw})"
                        )
                    )
        }
        return when (targetPage) {
            is PermanentPage -> addOverlayToPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPage,
                newOverlay = newOverlay
            )
            is EphemeralPage -> promoteEphemeralPageAndAddOverlay(
                document = document,
                cursor = cursor,
                selection = selection,
                targetEphemeralPage = targetPage,
                newOverlay = newOverlay
            )
        }
    }

    /**
     * [executeAddOverlay] 의 폴백 사다리 — 명령 인자의 pageId 가 Document 안에 없을 때
     * (dangling) 대체 [PermanentPage] 를 산출한다.
     *
     * # 사다리 (이 순서 자체가 재해석 정책)
     *
     * 1. [cursor] 의 [Cursor.paragraphId] 소유 [PermanentPage] — [findOwningPermanentPage].
     * 2. 위가 없으면 Document 의 첫 [PermanentPage].
     * 3. 둘 다 없으면(Document 에 [PermanentPage] 가 전무) `null` — 호출부가 [ExecutionOutcome.NoOp]
     *    으로 강등한다.
     *
     * 폴백이 발동하면(반환값이 non-null) [logger] 에 [danglingPageId] 원문(`raw`)과 폴백 대상
     * [PageId] 를 남긴다 — 이 발동은 항상 이례 상태이므로 무음으로 흡수하지 않는다. warning
     * 메시지는 `AddOverlay target <raw> dangling — fallback to <raw> (byCursor=<bool>)` 형태로
     * 고정이다(`AddOverlayStaleTargetGuardTest` 가 `raw` · `byCursor=` 포함을 단언한다).
     *
     * @param danglingPageId Document 안에 없는 명령 인자 pageId.
     * @return 폴백 대상 [PermanentPage], 또는 Document 에 PermanentPage 가 전무하면 `null`.
     */
    private fun resolveOverlayFallbackPage(
        document: Document,
        cursor: Cursor,
        danglingPageId: PageId
    ): PermanentPage? {
        val byCursor = document.findOwningPermanentPage(cursor.paragraphId)?.first
        val fallback = byCursor
            ?: document.pages.filterIsInstance<PermanentPage>().firstOrNull()
        if (fallback != null) {
            logger.warning(
                TAG,
                "AddOverlay target ${danglingPageId.raw} dangling — fallback to " +
                    "${fallback.id.raw} (byCursor=${byCursor != null})"
            )
        }
        return fallback
    }

    /**
     * Editor Spec §5.4 — [EditorCommand.RemoveOverlay] 본문 구체화.
     *
     * # 정책 — 격상 트리거 0 ([executeAddOverlay] 비대칭)
     *
     * [executeAddOverlay] 와 비대칭적으로 본 helper 는 EphemeralPage → PermanentPage 격상
     * 트리거를 갖지 않습니다 (Editor Spec §5.4). 제거는 단일 effect 이며 PermanentPage
     * 단방향 모델에서 자연 정합입니다.
     *
     * # 처리 path (Editor Spec §5.4 의사코드 정합)
     *
     * 1. [Document.findPage] 로 [targetPageId] 의 Page 검색 — 미발견 시 [ExecutionOutcome.NoOp]
     *    + Document 무변동.
     * 2. 대상이 [EphemeralPage] 인 경우 [ExecutionOutcome.NoOp] + Document 무변동
     *    (overlays.isEmpty 자명 만족 — invariant I-EP1).
     * 3. 대상 [PermanentPage] 의 overlays 안에 [targetElementId] 미존재 시
     *    [ExecutionOutcome.NoOp] + Document 무변동.
     * 4. overlays 안 [targetElementId] 일치 element 를 [List.filter] 로 제거한 새 overlays 로
     *    immutable copy-on-write — [PermanentPage.id] / [PermanentPage.flow] /
     *    [PermanentPage.pageSettings] / [PermanentPage.ephemeralPageIds] 보존.
     * 5. [replacePage] 로 Document 갱신.
     * 6. cursor / selection 보존 — overlays 변경은 텍스트 흐름과 무관 (LayoutEngine reflow
     *    호출 불필요).
     *
     * # outcome
     *
     * 정상 path 는 [ExecutionOutcome.Success] (mutation 발생 — [shouldRecordUndo] 가 자연
     * record). NoOp path 3종 (Page not found / EphemeralPage 입력 / Element not found) 은
     * 별도 reason 문자열로 보고합니다.
     *
     * # invariant 자명 만족
     *
     * - I-EP1 (EphemeralPage.overlays.isEmpty): EphemeralPage 입력 시 NoOp, overlays 변동 0.
     * - I-P3 (PermanentPage.overlays 안 ElementId 유일): 단일 elementId 제거 — 중복 발생 0.
     * - I-D5 (ephemeralPageIds 중복 0): overlays 영역만 변경, 무관.
     * - I-FP3 (격상 시 PageId 보존): 격상 트리거 0 — 무관.
     *
     * @see EditorCommand.RemoveOverlay
     * @see <a href="/Specs/editor/docunote-editor-spec">Editor Spec §5.4</a>
     */
    private fun executeRemoveOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        targetElementId: ElementId
    ): EditorResult {
        val targetPage: Page? = document.findPage(targetPageId)
        if (targetPage == null) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("Page not found: ${targetPageId.raw}")
            )
        }
        return when (targetPage) {
            is EphemeralPage -> EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("EphemeralPage has no overlays — I-EP1")
            )
            is PermanentPage -> removeOverlayFromPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPage,
                targetElementId = targetElementId
            )
        }
    }

    /**
     * [PermanentPage] 의 `overlays` 에서 [targetElementId] 일치 element 제거.
     *
     * overlays 안에 [targetElementId] 가 존재하지 않으면 NoOp (Document 무변동). 존재 시
     * [List.filter] 로 제거한 새 overlays 로 immutable copy-on-write. [PermanentPage.id] /
     * [PermanentPage.flow] / [PermanentPage.pageSettings] / [PermanentPage.ephemeralPageIds] 는
     * 모두 보존됩니다.
     *
     * overlays 변경은 텍스트 흐름과 무관하므로 [LayoutEngine.applyTextFlowChange] 호출 불필요
     * (cursor / selection 보존).
     */
    private fun removeOverlayFromPermanentPage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPermanentPage: PermanentPage,
        targetElementId: ElementId
    ): EditorResult {
        if (targetPermanentPage.overlays.none { it.id == targetElementId }) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("Element not found: ${targetElementId.raw}")
            )
        }
        val updatedOverlays = targetPermanentPage.overlays.filter { it.id != targetElementId }
        val updatedPermanentPage = PermanentPage(
            id = targetPermanentPage.id,
            pageSettings = targetPermanentPage.pageSettings,
            overlays = updatedOverlays,
            flow = targetPermanentPage.flow,
            ephemeralPageIds = targetPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, targetPermanentPage.id, updatedPermanentPage)
        return EditorResult(
            document = updatedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * Editor Spec §5.5 — [EditorCommand.ReplaceOverlay] 본문 구체화.
     *
     * # 정책 — 격상 트리거 0 ([executeRemoveOverlay] 대칭)
     *
     * [executeRemoveOverlay] 와 대칭적으로 본 helper 는 EphemeralPage → PermanentPage 격상
     * 트리거를 갖지 않습니다 (Editor Spec §5.5). 기존 overlay 의 속성 변경이며 PermanentPage
     * 단방향 모델에서 자연 정합입니다.
     *
     * # 처리 path (Editor Spec §5.5 의사코드 정합)
     *
     * 1. [Document.findPage] 로 [targetPageId] 의 Page 검색 — 미발견 시 [ExecutionOutcome.NoOp]
     *    + Document 무변동.
     * 2. 대상이 [EphemeralPage] 인 경우 [ExecutionOutcome.NoOp] + Document 무변동
     *    (overlays.isEmpty 자명 만족 — invariant I-EP1).
     * 3. 대상 [PermanentPage] 는 [replaceOverlayInPermanentPage] 로 위임.
     *
     * # outcome
     *
     * 정상 path 는 [ExecutionOutcome.Success] (mutation 발생 — [shouldRecordUndo] 가 자연
     * record). NoOp path 3종 (Page not found / EphemeralPage 입력 / Element not found) 은
     * 별도 reason 문자열로 보고합니다.
     *
     * # invariant 자명 만족
     *
     * - I-EP1 (EphemeralPage.overlays.isEmpty): EphemeralPage 입력 시 NoOp, overlays 변동 0.
     * - I-P3 (PermanentPage.overlays 안 ElementId 유일): 단일 id swap (id 보존) — 중복 발생 0.
     * - I-D5 (ephemeralPageIds 중복 0): overlays 영역만 변경, 무관.
     * - I-FP3 (격상 시 PageId 보존): 격상 트리거 0 — 무관.
     * - I-PE1 (element bounds width / height > 0): newElement 는 이미 완성된 [PageElement]
     *   이며 bounds 양수는 element 생성 시점 ([com.starpiece.docunote.domain.document.model.ShapeElement]
     *   / [com.starpiece.docunote.domain.document.model.ImageElement] /
     *   [com.starpiece.docunote.domain.document.model.StrokeElement] init) 에 강제되므로 engine
     *   재검증이 불필요합니다.
     *
     * @see EditorCommand.ReplaceOverlay
     * @see <a href="/Specs/editor/docunote-editor-spec">Editor Spec §5.5</a>
     */
    private fun executeReplaceOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        newElement: PageElement
    ): EditorResult {
        val targetPage: Page? = document.findPage(targetPageId)
        if (targetPage == null) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("Page not found: ${targetPageId.raw}")
            )
        }
        return when (targetPage) {
            is EphemeralPage -> EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("EphemeralPage has no overlays — I-EP1")
            )
            is PermanentPage -> replaceOverlayInPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPage,
                newElement = newElement
            )
        }
    }

    /**
     * [PermanentPage] 의 `overlays` 에서 [newElement] 의 `id` 일치 element 를 교체.
     *
     * overlays 안에 [newElement] 의 `id` 와 일치하는 element 가 존재하지 않으면 NoOp (Document
     * 무변동). 존재 시 id 일치 element 만 [newElement] 로 교체한 새 overlays 로 immutable
     * copy-on-write (id 보존). [PermanentPage.id] / [PermanentPage.flow] /
     * [PermanentPage.pageSettings] / [PermanentPage.ephemeralPageIds] 는 모두 보존됩니다.
     *
     * overlays 변경은 텍스트 흐름과 무관하므로 [com.starpiece.docunote.domain.layout.LayoutEngine.applyTextFlowChange]
     * 호출 불필요 (cursor / selection 보존).
     */
    private fun replaceOverlayInPermanentPage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPermanentPage: PermanentPage,
        newElement: PageElement
    ): EditorResult {
        if (targetPermanentPage.overlays.none { it.id == newElement.id }) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("Element not found: ${newElement.id.raw}")
            )
        }
        val updatedOverlays = targetPermanentPage.overlays.map {
            if (it.id == newElement.id) newElement else it
        }
        val updatedPermanentPage = PermanentPage(
            id = targetPermanentPage.id,
            pageSettings = targetPermanentPage.pageSettings,
            overlays = updatedOverlays,
            flow = targetPermanentPage.flow,
            ephemeralPageIds = targetPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, targetPermanentPage.id, updatedPermanentPage)
        return EditorResult(
            document = updatedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * [EditorCommand.ReorderOverlay] 본문 — 대상 page 조회 후 [reorderOverlayInPermanentPage]
     * 로 위임.
     */
    private fun executeReorderOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        targetElementId: ElementId,
        reorder: OverlayReorder
    ): EditorResult {
        val targetPage: Page? = document.findPage(targetPageId)
        if (targetPage == null) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("Page not found: ${targetPageId.raw}")
            )
        }
        return when (targetPage) {
            is EphemeralPage -> EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("EphemeralPage has no overlays — I-EP1")
            )
            is PermanentPage -> reorderOverlayInPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPage,
                targetElementId = targetElementId,
                reorder = reorder
            )
        }
    }

    /**
     * [PermanentPage] 의 `overlays` 에서 [targetElementId] 를 [reorder] 만큼 옮긴다.
     *
     * `overlays.reordered(targetElementId, reorder)`(`domain/document/OverlayReorder.kt`)가
     * `null` 이면(대상 부재, 또는 같은 겹침 층 이웃 부분열의 끝에 있어 그 방향으로 더 옮길
     * 곳이 없음) NoOp — Document 는 입력 인스턴스 그대로 반환합니다(mutation 0). 아니면 그
     * 결과로 `overlays` 만 교체한 새 [PermanentPage] 로 immutable copy-on-write 하고, [PermanentPage.id] /
     * [PermanentPage.flow] / [PermanentPage.pageSettings] / [PermanentPage.ephemeralPageIds]
     * 는 모두 보존됩니다.
     *
     * overlays 재배열은 텍스트 흐름과 무관하므로
     * [com.starpiece.docunote.domain.layout.LayoutEngine.applyTextFlowChange] 호출이 불필요
     * (cursor / selection 보존).
     */
    private fun reorderOverlayInPermanentPage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPermanentPage: PermanentPage,
        targetElementId: ElementId,
        reorder: OverlayReorder
    ): EditorResult {
        val reorderedOverlays = targetPermanentPage.overlays.reordered(targetElementId, reorder)
        if (reorderedOverlays == null) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "Element not reorderable: ${targetElementId.raw} ($reorder)"
                )
            )
        }
        val updatedPermanentPage = PermanentPage(
            id = targetPermanentPage.id,
            pageSettings = targetPermanentPage.pageSettings,
            overlays = reorderedOverlays,
            flow = targetPermanentPage.flow,
            ephemeralPageIds = targetPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, targetPermanentPage.id, updatedPermanentPage)
        return EditorResult(
            document = updatedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * [EditorCommand.RelocateOverlay] 본문 — element 를 [fromPageId] 에서 제거하고 [toPageId] 에
     * 추가하는 단일 원자 transaction.
     *
     * # 왜 원자인가
     *
     * [RemoveOverlay] → [AddOverlay] 2회 dispatch 조합은 첫 remove 후 element 부재 중간상태를
     * 노출하여 선택 재정합 관찰자의 deselect hazard 를 유발합니다. 본 helper 는 remove→add 를
     * 단일 [execute] transaction 안에서 수행하므로 중간 emit 이 없고, single dispatch = single Undo
     * entry 계약을 same-page [ReplaceOverlay] 와 대칭으로 보존합니다.
     *
     * # 처리 path
     *
     * 1. [fromPageId] 가 [PermanentPage] 이고 `overlays` 에 [element] 의 id 가 존재해야 함 —
     *    아니면 [ExecutionOutcome.NoOp] + Document 무변동 (mutation 0).
     * 2. [toPageId] 가 존재해야 함 — 아니면 [ExecutionOutcome.NoOp] (source 무변동, remove 미수행).
     * 3. source PermanentPage 에서 [element] 제거 (copy-on-write) → 중간 Document.
     * 4. target 분기:
     *    - [PermanentPage] → `overlays` 단순 append (격상 트리거 0), [ExecutionOutcome.Success].
     *    - [EphemeralPage] → [promoteEphemeralPageAndAddOverlay] 로 격상 트리거 발동
     *      ([AddOverlay] 대칭, I-EP1 보존), [ExecutionOutcome.OverlayAdded].
     *
     * # 좌표 무해석 (도메인 순수성)
     *
     * [element] 의 **effective 위치**(base geometry + [com.starpiece.docunote.domain.layout.model.ElementTransform])
     * 가 [toPageId] page-local 로 정합하며, cross-page 변위는 transform.offset 에 담긴다 (base
     * geometry/vertices 는 rebase 하지 않는다). 본 helper 는 좌표를 해석하지 않고 id 매칭 이동만 수행합니다.
     *
     * # invariant 자명 만족
     *
     * - I-EP1 (EphemeralPage.overlays.isEmpty): source EphemeralPage 는 NoOp; target
     *   EphemeralPage 는 격상으로 정합.
     * - I-P3 (PermanentPage.overlays 안 ElementId 유일): from != to 전제하 단일 remove(source) +
     *   단일 add(target, id 보존). 유일 호출부([finishTransform])가 ephemeralOwner != committedOwner
     *   로 gate 하므로 from != to 가 보장된다.
     * - I-D5 (ephemeralPageIds 중복 0): overlays 영역만 변경, 무관.
     *
     * @see EditorCommand.RelocateOverlay
     */
    private fun executeRelocateOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        fromPageId: PageId,
        toPageId: PageId,
        element: PageElement
    ): EditorResult {
        val fromPage: Page? = document.findPage(fromPageId)
        // source 는 element 를 현재 소유한 PermanentPage 여야 한다.
        if (fromPage !is PermanentPage || fromPage.overlays.none { it.id == element.id }) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "Relocate source invalid (not owning PermanentPage): ${fromPageId.raw}"
                )
            )
        }
        // target 존재 검증을 remove 전에 수행 — 존재하지 않으면 source 를 훼손하지 않는다.
        val targetPage: Page? = document.findPage(toPageId)
        if (targetPage == null) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("Relocate target page not found: ${toPageId.raw}")
            )
        }

        // 1) source 에서 element 제거 (copy-on-write).
        val sourceAfterRemove = PermanentPage(
            id = fromPage.id,
            pageSettings = fromPage.pageSettings,
            overlays = fromPage.overlays.filter { it.id != element.id },
            flow = fromPage.flow,
            ephemeralPageIds = fromPage.ephemeralPageIds
        )
        val documentAfterRemove = replacePage(document, fromPage.id, sourceAfterRemove)

        // 2) target 에 element 추가 (PermanentPage append / EphemeralPage 격상).
        return when (targetPage) {
            is PermanentPage -> {
                val targetAfterAdd = PermanentPage(
                    id = targetPage.id,
                    pageSettings = targetPage.pageSettings,
                    overlays = targetPage.overlays + element,
                    flow = targetPage.flow,
                    ephemeralPageIds = targetPage.ephemeralPageIds
                )
                val updatedDocument = replacePage(documentAfterRemove, targetPage.id, targetAfterAdd)
                EditorResult(
                    document = updatedDocument,
                    cursor = cursor,
                    selection = selection,
                    outcome = ExecutionOutcome.Success
                )
            }
            is EphemeralPage -> promoteEphemeralPageAndAddOverlay(
                document = documentAfterRemove,
                cursor = cursor,
                selection = selection,
                targetEphemeralPage = targetPage,
                newOverlay = element
            )
        }
    }

    /**
     * [PermanentPage] 에 [newOverlay] 단순 append — 격상 트리거 0.
     *
     * # 정책
     *
     * `overlays` 는 텍스트 흐름 (TextFlow) 과 무관하므로 [LayoutEngine.applyTextFlowChange]
     * 호출 불필요 (paragraph layout / cascading reflow 영향 0). 새 [PermanentPage] 인스턴스
     * 는 immutable copy-on-write 로 생성되며 [PermanentPage.id] / [PermanentPage.flow] /
     * [PermanentPage.ephemeralPageIds] / [PermanentPage.pageSettings] 는 모두 보존됩니다.
     *
     * # cursor / selection 영향
     *
     * overlay 추가는 텍스트 흐름과 무관하므로 cursor / selection 모두 그대로 보존됩니다.
     */
    private fun addOverlayToPermanentPage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPermanentPage: PermanentPage,
        newOverlay: PageElement
    ): EditorResult {
        val updatedOverlays = targetPermanentPage.overlays + newOverlay
        val updatedPermanentPage = PermanentPage(
            id = targetPermanentPage.id,
            pageSettings = targetPermanentPage.pageSettings,
            overlays = updatedOverlays,
            flow = targetPermanentPage.flow,
            ephemeralPageIds = targetPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, targetPermanentPage.id, updatedPermanentPage)

        return EditorResult(
            document = updatedDocument,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent)
        )
    }

    /**
     * [EphemeralPage] 격상 트리거 발동 — [LayoutEngine.promote] atomic 6-step transaction 호출.
     *
     * # 격상 결과 — PageId 승계 (I-FP3) + paragraphId 재매핑
     *
     * 격상 후 PermanentPage 의 [PageId] 는 격상 전 [EphemeralPage.id] 와 동일합니다 (I-FP3).
     * [LayoutEngine.promote] 가 시작 경계에서 paragraph 를 split 했다면 (`splitMappings` 비어
     * 있지 않음) cursor / selection 의 [Cursor.paragraphId] 가 그 paragraph 를 가리키던 경우
     * 재발급된 좌/우 [ParagraphId] 로 [remapCursorAfterPromotion] 이 재매핑합니다. split 대상이
     * 아니었던 paragraph 는 인스턴스가 보존되므로 재매핑 없이 그대로 유효합니다.
     *
     * # 격상 실패 처리
     *
     * [LayoutEngine.promote] 가 [PromotionFailureException] throw 시 본 helper 가 catch 하여
     * Document 무변동 + [OverlayAddResult.PromotionFailed] outcome 으로 보고. cursor / selection
     * 도 무변동. 부분 성공 상태는 atomic transaction 성격상 불가능 — 모든 stage 변경이 폐기됨.
     *
     * # cascading reflow
     *
     * [LayoutEngine.promote] 본문이 atomic transaction 의 마지막 step 으로 cascading reflow
     * (`applyTextFlowChange`) 를 직접 수행하므로 본 helper 에서 추가 reflow 호출 불필요.
     */
    private fun promoteEphemeralPageAndAddOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetEphemeralPage: EphemeralPage,
        newOverlay: PageElement
    ): EditorResult {
        val promotionResult: PromotionResult = try {
            layoutEngine.promote(
                document = document,
                ephemeralPageId = targetEphemeralPage.id,
                newOverlay = newOverlay
            )
        } catch (promotionFailure: PromotionFailureException) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.OverlayAdded(
                    OverlayAddResult.PromotionFailed(cause = promotionFailure)
                )
            )
        }

        val remappedCursor = remapCursorAfterPromotion(
            cursor = cursor,
            splitMappings = promotionResult.splitMappings,
            document = promotionResult.document
        )
        val remappedSelection = Selection(
            anchor = remapCursorAfterPromotion(
                cursor = selection.anchor,
                splitMappings = promotionResult.splitMappings,
                document = promotionResult.document
            ),
            focus = remapCursorAfterPromotion(
                cursor = selection.focus,
                splitMappings = promotionResult.splitMappings,
                document = promotionResult.document
            )
        )

        return EditorResult(
            document = promotionResult.document,
            cursor = remappedCursor,
            selection = remappedSelection,
            outcome = ExecutionOutcome.OverlayAdded(
                OverlayAddResult.PromotedAndAdded(promotedPageId = targetEphemeralPage.id)
            )
        )
    }

    /**
     * [LayoutEngine.promote] 의 `splitMappings` 로 [cursor] 의 [Cursor.paragraphId] 를
     * 재매핑한다 — `splitMappings` 에 없는(= split 대상이 아니었던) [cursor] 는 그대로 반환.
     *
     * split 경계 정확 일치(`charOffset == leftLength`)는 좌측 말미와 우측 선두가 같은 문서
     * 위치이므로 **우측(격상 페이지 선두, offset 0)** 으로 수렴한다 — promote 직전 caret 이
     * 렌더되던 자식 밴드와 promote 직후 caret 위치가 시각 연속이도록 하는 규약 (표시 권위의
     * `charOffset == lastFitCharInPara` → 자식 밴드 수렴 규약과 동일 방향).
     *
     * [splitMappings] 의 값은 항상 `[좌측, 우측]` 2 원소로 가정한다 — promote 는 격상 대상
     * paragraph 부터 flow 끝까지로 추출 범위를 넓혀(`widenedFlowRange`, `endCharInPara = 0`)
     * 호출하므로 단일 paragraph 3 분할(좌/가운데/우) 분기에 도달하지 않는다. 이 가정은
     * `require` 로 강제한다.
     *
     * @param cursor 재매핑 대상 [Cursor] (promote 이전 문서 기준 [Cursor.paragraphId]).
     * @param splitMappings [PromotionResult.splitMappings] — 원 [ParagraphId] → [좌측, 우측]
     *                       재발급 id.
     * @param document 격상 완료 [Document] ([PromotionResult.document]) — 재발급 paragraph 의
     *                  길이 조회에 사용.
     * @return 재매핑된 [Cursor], 또는 매핑 대상이 아니면 [cursor] 그대로.
     * @throws IllegalArgumentException [splitMappings] 의 매핑 값이 2 원소가 아닌 경우 — 위
     *   가정 위반은 내부 불변식 오류다.
     * @throws IllegalStateException 좌측 재발급 paragraph 가 [document] 에 없는 경우 — promote 가
     *   발급한 id 는 반환 Document 에 반드시 존재하므로, 유효 문서에서는 도달 불가능한 내부
     *   불변식 방어선이다.
     */
    private fun remapCursorAfterPromotion(
        cursor: Cursor,
        splitMappings: Map<ParagraphId, List<ParagraphId>>,
        document: Document
    ): Cursor {
        val sides = splitMappings[cursor.paragraphId] ?: return cursor
        require(sides.size == 2) {
            "remapCursorAfterPromotion: expected [left, right] 2-element split for " +
                "${cursor.paragraphId.raw}, was ${sides.size}"
        }
        val (leftId, rightId) = sides[0] to sides[1]
        val leftLength = document.findParagraph(leftId)?.textLength()
            ?: error(
                "remapCursorAfterPromotion: split left paragraph ${leftId.raw} not found in " +
                    "promoted Document"
            )
        return if (cursor.charOffset < leftLength) {
            // affinity 는 승계(명시 없음) — leftPart 는 원 격자의 접두라 wrap 경계가
            // 그대로 보존된다.
            cursor.copy(paragraphId = leftId)
        } else {
            // 우측(격상 페이지 선두, offset 0)은 항상 downstream — 그 자리는 문단 시작이라
            // upstream(앞 문단 끝) 의미가 성립하지 않는다.
            cursor.copy(
                paragraphId = rightId,
                charOffset = cursor.charOffset - leftLength,
                affinity = CursorAffinity.Downstream
            )
        }
    }

    // =================================================================================
    // §8.1 — InsertNewPageAfter (anchor 페이지 직후 빈 PermanentPage 삽입)
    // =================================================================================

    /**
     * spec §8.1 — [anchorPageId] 가 가리키는 anchor 페이지 직후에 빈 [PermanentPage] 삽입.
     *
     * # 알고리즘
     *
     * 1. [anchorPageId] 의 anchor owner [PermanentPage] 를
     *    [com.starpiece.docunote.domain.document.findParentPermanentPage] 로 단일 조회 —
     *    [anchorPageId] 가 [PermanentPage] 자신이면 그대로, [EphemeralPage] 면 그 부모.
     *    [anchorPageId] 가 Document 에 없거나 orphan EphemeralPage 면 [ExecutionOutcome.NoOp]
     *    으로 강등한다 — anchor 는 명령 인자로 전달되므로, Document 안에 없는 인자를 다른
     *    위치로 재해석하는 폴백은 의미론을 갖지 않기 때문이다.
     * 2. anchor owner 의 [com.starpiece.docunote.domain.document.model.PageSettings] 를 사본으로
     *    가져와 새 [PermanentPage] 의 PageSettings 로 사용 (spec §8.1.1).
     * 3. 새 [PermanentPage] 생성 — 빈 [TextFlow] (단일 빈 [Paragraph] 1 개, [selection] 이
     *    collapsed 면 [cursor] 문단의 실효 서식(zero-length carrier Run 1 개,
     *    [Cursor.paragraphId] 문단의 [findRunAtOffset] 결과), 비-collapsed 면
     *    [SelectionFormat.insertionBase] 를 문자 서식 운반체로 시드 — 승계 원천을 찾지 못하면
     *    [TextFormat.DOCUMENT_DEFAULT] 로 낙하한다).
     * 4. anchor owner 의 자식 [EphemeralPage] chain 직후 위치 ([computeInsertIndexAfter]) 에
     *    새 [PermanentPage] 삽입 — I-D4 (Document.pages 안 자식 EphemeralPage chain 의 sequence
     *    순서 일관성) 정합.
     * 5. [LayoutEngine.applyTextFlowChange] 호출 — `changedPermanentPageIds` 에 새 [PermanentPage]
     *    의 [PageId] 만 포함 (다른 PermanentPage 영향 0 — 새 페이지의 빈 흐름은 자체 boundary
     *    만족).
     * 6. cursor 를 새 [PermanentPage] 의 첫 paragraph 의 charOffset 0 으로 이동 (spec §8.1.2).
     *    selection 도 그 cursor 위치로 collapse.
     *
     * # I-D4 정합 — anchor owner 의 자식 EphemeralPage chain 직후 위치
     *
     * Document.pages 의 배치 규약은 PermanentPage 직후에 그 자식 EphemeralPage 들이 [PermanentPage.ephemeralPageIds]
     * 의 sequence 순서로 연속 배치되는 것 (I-D4) 입니다. 새 [PermanentPage] 는 anchor owner 의
     * 마지막 자식 EphemeralPage 의 직후 (자식이 0 개면 anchor owner 의 직후) 에 삽입되어야
     * 자식 EphemeralPage 들의 sequence 가 깨지지 않습니다 — [computeInsertIndexAfter] 가 그
     * 위치를 계산합니다.
     *
     * # 새 문단 서식 승계 원천 — [anchorPageId] 무관, 선택 시작점(선택이 없으면 [cursor])이 SSoT
     *
     * 새 [PermanentPage] 첫 문단의 문자 서식 승계 원천은 [anchorPageId] 의 위치와 무관하게
     * [selection] 하나로 정해진다 — [anchorPageId] 는 새 페이지의 **삽입 위치**만 결정하고,
     * 서식 승계와는 무관하다. [selection] 이 collapsed 면 [cursor] 가 가리키는 문단의 실효
     * 서식이고, 비-collapsed 면 [SelectionFormat.insertionBase] — 선택 위 Enter·타이핑 대체가
     * 쓰는 것과 같은 산식이다. production 진입점도 같은 기준점(선택 시작점, 선택이 없으면
     * 커서)의 소유 [PermanentPage] 를 anchor 로 넘기므로, 서식 원천 문단은 언제나 anchor
     * 페이지의 흐름에 속한다(ADR-0135).
     * [EditorCommand.InsertNewPageAfter] 자체는 anchor 를 독립 인자로 받으므로 형식상
     * anchor 가 그 기준점의 소유 페이지와 다른 호출이 가능하다 — 그 경우에도 이 함수는
     * 위 산식대로 서식 원천을 정한다(삽입 위치와 무관).
     *
     * @see <a href="/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
     * @see <a href="/Decisions/ADR-0137-선택중새페이지첫문단서식원천은선택시작점">ADR-0137</a>
     */
    private fun executeInsertNewPageAfter(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        anchorPageId: PageId
    ): EditorResult {
        val anchorOwnerPermanentPage: PermanentPage = document.findParentPermanentPage(anchorPageId)
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "insert-new-page-anchor-unresolvable(${anchorPageId.raw})"
                )
            )

        val inheritedFormat = if (selection.isCollapsed) {
            document.findParagraph(cursor.paragraphId)?.findRunAtOffset(cursor.charOffset)?.format
        } else {
            SelectionFormat.insertionBase(document, selection)
        } ?: TextFormat.DOCUMENT_DEFAULT
        val newFirstParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "", inheritedFormat))
        )
        val newPermanentPage = PermanentPage(
            id = PageId.generate(),
            pageSettings = anchorOwnerPermanentPage.pageSettings,
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(newFirstParagraph)),
            ephemeralPageIds = emptyList()
        )

        val insertIndex = computeInsertIndexAfter(document, anchorOwnerPermanentPage)
        val updatedPages = document.pages.toMutableList().apply {
            add(insertIndex, newPermanentPage)
        }
        val updatedDocument = Document(
            id = document.id,
            pages = updatedPages.toList(),
            metadata = document.metadata
        )

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(newPermanentPage.id)
        )

        val newCursor = Cursor(
            paragraphId = newFirstParagraph.id,
            charOffset = 0
        )
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * Document.pages 안에서 [anchorOwnerPermanentPage] 와 그 자식 [EphemeralPage] chain 의
     * 직후 위치 (`anchorIndex + 1 + ephemeralChildCount`) 반환.
     *
     * # I-D4 정합 (Document.pages 자식 EphemeralPage sequence 일관성)
     *
     * I-D4 는 Document.pages 안에서 PermanentPage 직후에 그 [PermanentPage.ephemeralPageIds]
     * 안 PageId 들이 sequence 순서로 연속 배치됨을 보증합니다. 따라서 anchor owner 의 자식
     * chain 직후 위치 = `anchorIndex + 1 + anchorOwnerPermanentPage.ephemeralPageIds.size`
     * 으로 자연 결정됩니다.
     *
     * 자식 EphemeralPage 가 0 개면 새 PermanentPage 는 anchor owner 직후에 삽입되며, 자식
     * EphemeralPage 가 N 개면 마지막 자식 직후에 삽입됩니다.
     *
     * @throws IllegalArgumentException [anchorOwnerPermanentPage] 가 Document.pages 안에 없는 경우.
     */
    private fun computeInsertIndexAfter(
        document: Document,
        anchorOwnerPermanentPage: PermanentPage
    ): Int {
        val anchorIndex = document.pages.indexOfFirst { it.id == anchorOwnerPermanentPage.id }
        require(anchorIndex >= 0) {
            "anchorOwnerPermanentPage ${anchorOwnerPermanentPage.id.raw} not found in Document " +
                "(Editor Spec §8.1)"
        }
        return anchorIndex + 1 + anchorOwnerPermanentPage.ephemeralPageIds.size
    }

    // =================================================================================
    // §4.1 변형 — InsertParagraphBreak (Enter 키 — paragraph 분할)
    // =================================================================================

    /**
     * spec §4.1 변형 — Enter 키 시나리오. cursor 위치에서 paragraph 를 두 paragraph 로 split.
     *
     * # 알고리즘
     *
     * 1. cursor.paragraphId 의 owner [PermanentPage] 를 lookup
     *    ([com.starpiece.docunote.domain.document.findOwningPermanentPage]).
     * 2. cursor 가 가리키는 paragraph 를 [splitParagraphAtCharOffset] 로 두 paragraph 로 분할.
     *    leftPart 는 원본 [ParagraphId] 승계, rightPart 는 새 [ParagraphId] 발급.
     *    [com.starpiece.docunote.domain.document.model.ParagraphFormat] 은 양쪽 paragraph 모두
     *    원본 값을 보존.
     * 3. owner [PermanentPage] 의 `flow.paragraphs` 안 paragraphIndex 위치를 leftPart 로 교체 +
     *    paragraphIndex + 1 위치에 rightPart 삽입 (immutable copy-on-write).
     * 4. [LayoutEngine.applyTextFlowChange] 호출 — `invalidatedParagraphIds` 에 leftPart 의
     *    [ParagraphId] (원본 보존) 와 rightPart 의 [ParagraphId] (신규) 두 개 모두 포함.
     * 5. cursor 를 rightPart 의 charOffset 0 으로 이동. [Cursor] 는 페이지 정체를 보유하지
     *    않으므로 별도 재해석 없이 (rightPart.id, 0) 로 직접 조립한다 — 표시 페이지가 필요한
     *    소비자는 [LayoutEngine.resolveCaretPosition] 을 소비 시점에 호출한다.
     *
     * # 빈 문단 문자 서식 carrier 시드
     *
     * split 조립 직후, reflow 이전에 좌우 빈 part 에 문자 서식 carrier(zero-length [Run])를
     * 시드한다. 승계 기준은 분할 전 원본 paragraph 에 대한
     * `originalParagraph.[com.starpiece.docunote.domain.document.findRunAtOffset]([cursor].charOffset)`
     * 이다 (경계 정책 — offset 이 정확히 Run 경계면 직전 Run, `charOffset == 0` 이면 첫 Run).
     *
     * - **leftPart** (charOffset == 0 으로 비는 경우): `runs.isEmpty()` 이고 원본 승계값이
     *   non-null 이면 그 값으로 carrier 를 시드한다 — [seedFormat] 은 적용하지 않는다
     *   (override 는 커서를 따라가는 rightPart 전용 의도이고 leftPart 는 커서가 떠나는 쪽이다).
     * - **rightPart** (charOffset == paragraphLength 로 비는 경우, 또는 Run 경계 중간 분할로
     *   비어있지 않게 남는 경우): 유효 서식 = `[seedFormat] ?: 원본 승계값`. `runs.isEmpty()`
     *   이면 그 값으로 carrier 를 시드한다. `runs`가 비어있지 않더라도 그 선두 Run 의 format 이
     *   유효 서식과 다르면(Run 경계 중간 Enter) 선두에 carrier 를 조건부로 시드한다 — Run 내부
     *   분할이거나 이미 같은 서식이면 무변경.
     * - 원본 paragraph 가 빈 runs (승계 원천 없음, legacy)면 시드를 생략한다.
     *
     * @param seedFormat non-null 이면 rightPart 시드에 원본 승계값보다 우선 적용한다
     *   ([executeInsertTextWithLineBreaks] 가 첫 segment 가 빈 override 소비 실패분을 전달하는
     *   전용 경로 — 공개 명령 경로는 항상 null).
     *
     * # invariant 정합
     *
     * - **I-PA2** ([Paragraph.runs] 안 [com.starpiece.docunote.domain.document.model.RunId] 유일):
     *   leftPart / rightPart 모두 [splitParagraphAtCharOffset] 가 boundary 에서 split 시 새
     *   RunId 발급 (Run 가로지름 시), 그 외에는 원본 RunId 보존 — 결과 paragraph 안에서 RunId
     *   유일성 보장. carrier 시드가 발급하는 RunId 도 [RunId.generate] 로 신규 발급되어 유일성을
     *   해치지 않는다.
     * - **I-D7** ([ParagraphId] Document 안 유일): rightPart 는 [ParagraphId.generate] 로 신규
     *   발급 (Document 차원에서 유일). leftPart 는 원본 [ParagraphId] 승계 — 호출 직전 Document
     *   에 1 회만 등장하던 paragraph 가 split 후에도 1 회만 등장 (I-TF4 / I-D7 정합).
     */
    private fun executeInsertParagraphBreak(
        document: Document,
        cursor: Cursor,
        seedFormat: TextFormat? = null
    ): EditorResult {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = Selection.collapsed(cursor),
                unresolvedParagraphId = cursor.paragraphId,
                commandName = "InsertParagraphBreak"
            )
        val ownerPermanentPage = ownerLookup.first
        val paragraphIndex = ownerLookup.second
        val originalParagraph = ownerPermanentPage.flow.paragraphs[paragraphIndex]

        val (splitLeftPart, splitRightPart) =
            splitParagraphAtCharOffset(originalParagraph, cursor.charOffset)
        val inheritedFormat = originalParagraph.findRunAtOffset(cursor.charOffset)?.format
        val leftPart = if (splitLeftPart.runs.isEmpty() && inheritedFormat != null) {
            Paragraph(
                id = splitLeftPart.id,
                format = splitLeftPart.format,
                runs = listOf(Run(id = RunId.generate(), text = "", format = inheritedFormat))
            )
        } else {
            splitLeftPart
        }
        val rightFormat = seedFormat ?: inheritedFormat
        val rightPart = when {
            rightFormat == null -> splitRightPart
            splitRightPart.runs.isEmpty() -> Paragraph(
                id = splitRightPart.id,
                format = splitRightPart.format,
                runs = listOf(Run(id = RunId.generate(), text = "", format = rightFormat))
            )
            splitRightPart.runs.first().format != rightFormat -> Paragraph(
                id = splitRightPart.id,
                format = splitRightPart.format,
                runs = listOf(Run(id = RunId.generate(), text = "", format = rightFormat)) +
                    splitRightPart.runs
            )
            else -> splitRightPart
        }

        val updatedParagraphs = ownerPermanentPage.flow.paragraphs.toMutableList().apply {
            set(paragraphIndex, leftPart)
            add(paragraphIndex + 1, rightPart)
        }
        val updatedPermanentPage = PermanentPage(
            id = ownerPermanentPage.id,
            pageSettings = ownerPermanentPage.pageSettings,
            overlays = ownerPermanentPage.overlays,
            flow = TextFlow(paragraphs = updatedParagraphs.toList()),
            ephemeralPageIds = ownerPermanentPage.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, ownerPermanentPage.id, updatedPermanentPage)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(ownerPermanentPage.id),
            invalidatedParagraphIds = setOf(leftPart.id, rightPart.id)
        )

        // cursor 는 rightPart 의 charOffset 0 으로 이동 — Cursor 는 페이지 정체를 보유하지
        // 않으므로 표시 페이지 재해석 없이 직접 조립한다. 문단 머리(offset 0)는 어느 격자에서도
        // wrap 경계가 아니므로 시각 축은 기본값 Downstream 이다.
        val newCursor = Cursor(
            paragraphId = rightPart.id,
            charOffset = 0
        )
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    // =================================================================================
    // §8.4 — SplitPageAtCursor (페이지 나누기 — cursor 위치에서 PermanentPage 분할)
    // =================================================================================

    /**
     * `SplitPageAtCursor` 진입 재해석 결과 — `cursor.paragraphId`(SSoT) 로부터 권위 산출한 값
     * 묶음. `Cursor` 는 페이지 정체를 보유하지 않으므로 소유·표시 페이지를 소비 시점에
     * 산출한다 (ADR-0031).
     *
     * @property anchorPermanent paragraph 를 보유한 [PermanentPage] (소유권 권위 —
     *   [com.starpiece.docunote.domain.document.findOwningPermanentPage]).
     * @property cursorParaIndexInAnchor [anchorPermanent].flow.paragraphs 안 cursor paragraph
     *   의 index. anchor 정의상 소유 페이지이므로 항상 0 이상.
     * @property splitOriginPageId 표시 페이지 (권위 — [LayoutEngine.resolveCaretPosition]).
     *   query 가 `null` 을 반환하면 [anchorPermanent] 로 폴백한다 — anchor 는 splitOrigin
     *   자격(PermanentPage 자신)을 구조적으로 충족하므로 이 폴백은 항상 유효한 값이다.
     */
    private data class SplitEntryResolution(
        val anchorPermanent: PermanentPage,
        val cursorParaIndexInAnchor: Int,
        val splitOriginPageId: PageId
    )

    /**
     * `SplitPageAtCursor` 진입부 재해석 — `cursor.paragraphId`(SSoT) 로부터 anchor(paragraph
     * 소유 [PermanentPage])와 표시 페이지([SplitEntryResolution.splitOriginPageId])를 각각
     * 산출한다.
     *
     * anchor 는 [com.starpiece.docunote.domain.document.findOwningPermanentPage] 기성 lookup
     * 으로 산출한다 — paragraph 가 Document 안에 없으면 `null` 을 반환하며, 호출자는 이를 split
     * 진입 최종 국면([ExecutionOutcome.SplitFailed])으로 강등한다. 표시 페이지는
     * [LayoutEngine.resolveCaretPosition] 의 권위 산출값을 그대로 쓴다.
     *
     * @return 재해석 결과, 또는 `null` (`cursor.paragraphId` 가 Document 안에 없는 최종 국면).
     */
    private fun resolveSplitEntry(document: Document, cursor: Cursor): SplitEntryResolution? {
        val (anchor, paraIndex) = document.findOwningPermanentPage(cursor.paragraphId)
            ?: return null
        val caret = layoutEngine.resolveCaretPosition(
            document = document,
            paragraphId = cursor.paragraphId,
            charOffset = cursor.charOffset,
            affinity = CursorAffinity.Downstream
        )
        return SplitEntryResolution(
            anchorPermanent = anchor,
            cursorParaIndexInAnchor = paraIndex,
            splitOriginPageId = caret?.pageId ?: anchor.id
        )
    }

    /**
     * spec §8.4 — cursor 위치에서 anchor [PermanentPage] 를 두 [PermanentPage] 로 분할.
     *
     * # 알고리즘 (spec §8.4.1 정합)
     *
     * 0. **진입 재해석** — [resolveSplitEntry] 로 `cursor.paragraphId`(SSoT) 로부터 anchor
     *    (paragraph 소유 [PermanentPage])와 splitOriginPageId(표시 페이지)를 각각 권위
     *    산출한다. `Cursor` 는 페이지 정체를 보유하지 않으므로 소유·표시 페이지 모두
     *    소비 시점에 재해석한 값을 쓴다(ADR-0031). 재해석이
     *    `null` (paragraphId 가 Document 안에 없는 최종 국면) 이면 즉시
     *    [ExecutionOutcome.SplitFailed] 로 반환한다 (Document / cursor / selection 무변동).
     *
     * 1. **paragraph 경계 정렬** — `cursor.charOffset` 분기:
     *    - **paragraph 끝 (`charOffset == paragraphLength`)** : 분할은 cursor 의 paragraph
     *      *다음* paragraph 부터. `splitParaIndex = cursorParaIndexInAnchor + 1`.
     *    - **paragraph 시작 (`charOffset == 0`)** : 분할은 cursor 의 paragraph 부터.
     *      `splitParaIndex = cursorParaIndexInAnchor`.
     *    - **paragraph 중간 (`0 < charOffset < paragraphLength`)** : paragraph 자체를
     *      [splitParagraphAtCharOffset] 로 둘로 split (leftPart 는 원본 [ParagraphId] 승계,
     *      rightPart 는 새 [ParagraphId.generate] + [com.starpiece.docunote.domain.document.model.ParagraphFormat]
     *      보존). 결과 paragraphs 의 cursor 위치 paragraph 는 leftPart 로 교체되고
     *      rightPart 가 그 다음 위치에 삽입됨. `splitParaIndex = cursorParaIndexInAnchor + 1`
     *      (rightPart 의 위치). 정렬은 anchor 의 flow.paragraphs 를 1개 늘리는 반면 자식
     *      flowRange 는 원형 승계하므로, 이 분기에서는 **항상**
     *      [LayoutEngine.applyTextFlowChange] 로 자식 flowRange 를 재정합한다 (`ADR-0023`
     *      I-PP3 정합 — anchor 가 오버플로 자식([PermanentPage.ephemeralPageIds])을 보유한
     *      경우 재정합 없이는 Step 3 staged validation 위반. 자식이 없으면 재정합은 no-op 에
     *      준한다). 재정합은 문단↔페이지 대응을 바꿀 수 있으므로 splitOrigin 도 이 분기에서는
     *      항상 재정합 후 문서 위에서 재산출한다 — 재산출 기준 위치는 정렬 후 캐럿의 실제
     *      표시 위치인 **leftPart 말미** `(leftPart.id, cursor.charOffset)` 이다 (폴백 정책은
     *      Step 0 과 동일).
     *
     * 2. **trivial split 차단** — `splitParaIndex <= 0` (head split — 분할 결과
     *    전반부가 빈 PermanentPage) 또는 `splitParaIndex >= anchor.flow.paragraphs.size`
     *    (tail split — 분할 결과 후반부가 빈 PermanentPage) 인 경우 [LayoutEngine.split]
     *    호출 없이 [ExecutionOutcome.NoOp] 으로 즉시 반환 (Document / cursor / selection
     *    무변동).
     *
     * 3. **LayoutEngine.split 위임 (atomic transaction)** — `(document, anchorPermanentPageId,
     *    splitParaIndex, splitOriginPageId, cursorCharOffset)` 5-tuple 인자로 호출.
     *    splitOriginPageId 는 paragraph 경계(끝/시작) 정렬이면 Step 0 재해석의 권위
     *    산출값을, mid-paragraph 정렬(재정합 동반)이면 Step 1 의 재산출값(leftPart 말미
     *    기준)을 쓴다 — 함께 넘기는 `cursorCharOffset` 이 leftPart 안 offset 이므로 두 인자는
     *    같은 문단을 가리켜야 한다.
     *    [SplitFailureException] catch 시 [ExecutionOutcome.SplitFailed] 으로 입력 그대로
     *    반환 (atomic 보수적 보장) — 자식 EphemeralPage 의 flowRange 를 `splitParaIndex` 가
     *    straddle 하는 경우가 이 경로의 대표 사례다 (기성 Editor↔LayoutEngine 경계 정렬
     *    사전조건, 재해석으로 해소되지 않음).
     *
     * 4. **cursor 이동** — 새 PermanentPage `P'` 의 첫 paragraph 의 charOffset
     *    0 으로 이동. `P'` 식별은 [findSplitTargetPermanent] 가 수행 (anchor 의 자식
     *    EphemeralPage chain 직후 첫 PermanentPage 가 새 P').
     *
     * 5. **selection 해제** — `Selection.collapsed(newCursor)` 로 selection 을 새 cursor
     *    하나로 접는다 (참고: editor Spec §8.4.3).
     *
     * # cursor 소비 정책
     *
     * `Cursor` 는 페이지 정체를 보유하지 않는다 — 소유 페이지·표시 페이지 모두
     * `cursor.paragraphId` 로부터 소비 시점에 재해석한 값을 사용한다 (ADR-0031).
     *
     * # invariant 정합
     *
     * - **I-FP1** (PermanentPage 단조 증가) : 새 `P'` 의 PageId 는 [LayoutEngine.split] 안
     *   [PageId.generate] 로 발급 — Document 안 단조증가 보장.
     * - **I-FP3** (PageSettings 보존) : 분할 결과 두 PermanentPage 모두 anchor 의
     *   pageSettings 보존 — [LayoutEngine.split] 책임.
     * - **I-D7** (ParagraphId Document 안 유일) : paragraph 중간 split 시 rightPart 는
     *   [ParagraphId.generate] 로 신규 발급, leftPart 는 원본 ParagraphId 승계 — Document
     *   차원 paragraphId 충돌 0.
     *
     * @see <a href="/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
     */
    private fun executeSplitPageAtCursor(
        document: Document,
        cursor: Cursor,
        selection: Selection
    ): EditorResult {
        // Step 0 — 진입 재해석 (paragraphId 로부터 anchor·표시 페이지 권위 산출 — ADR-0031).
        val resolution = resolveSplitEntry(document, cursor)
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.SplitFailed(
                    SplitFailureException(
                        "Split failed at entry: cursor.paragraphId ${cursor.paragraphId.raw} " +
                            "not found in Document (stale cursor)"
                    )
                )
            )
        val anchorPermanent = resolution.anchorPermanent
        val cursorParaIndexInAnchor = resolution.cursorParaIndexInAnchor

        // Step 1 — paragraph 경계 정렬.
        val paragraph: Paragraph = anchorPermanent.flow.paragraphs[cursorParaIndexInAnchor]
        val paragraphLength = paragraph.runs.sumOf { it.text.length }

        val splitParaIndex: Int
        val alignedDocument: Document
        val anchorAfterAlignment: PermanentPage
        // splitOrigin — paragraph 경계(끝/시작) 정렬이면 Step 0 재해석 값을 그대로 쓰고,
        // mid-paragraph 정렬 분기에서는 재정합 후 문서 위에서 항상 재산출한다 (아래 §2.6).
        var splitOriginPageId = resolution.splitOriginPageId
        when {
            cursor.charOffset == paragraphLength -> {
                // paragraph 끝 — 분할은 cursor 의 paragraph 다음 paragraph 부터.
                splitParaIndex = cursorParaIndexInAnchor + 1
                alignedDocument = document
                anchorAfterAlignment = anchorPermanent
            }
            cursor.charOffset == 0 -> {
                // paragraph 시작 — 분할은 cursor 의 paragraph 부터.
                splitParaIndex = cursorParaIndexInAnchor
                alignedDocument = document
                anchorAfterAlignment = anchorPermanent
            }
            else -> {
                // paragraph 중간 — paragraph 자체 split 선행.
                val (leftPart, rightPart) = splitParagraphAtCharOffset(paragraph, cursor.charOffset)
                val updatedParagraphs = anchorPermanent.flow.paragraphs.toMutableList().apply {
                    set(cursorParaIndexInAnchor, leftPart)
                    add(cursorParaIndexInAnchor + 1, rightPart)
                }
                val updatedAnchor = PermanentPage(
                    id = anchorPermanent.id,
                    pageSettings = anchorPermanent.pageSettings,
                    overlays = anchorPermanent.overlays,
                    flow = TextFlow(paragraphs = updatedParagraphs.toList()),
                    ephemeralPageIds = anchorPermanent.ephemeralPageIds
                )
                splitParaIndex = cursorParaIndexInAnchor + 1

                // 재정합 — mid-paragraph 정렬은 anchor.flow.paragraphs 를 1개 늘리지만
                // ephemeralPageIds(자식 flowRange)는 원형 승계한다. anchor 가 오버플로 자식을
                // 보유하면 늘어난 flow 와 승계된 flowRange 사이에 일시 어긋남이 생겨
                // LayoutEngine.split 의 staged validation(ADR-0023 I-PP3)을 위반할 수 있다
                // (§2.6). applyTextFlowChange 로 자식 flowRange 를 fit 기준으로 재산출해
                // 어긋남을 해소한다.
                val reconsolidated = layoutEngine.applyTextFlowChange(
                    document = replacePage(document, anchorPermanent.id, updatedAnchor),
                    changedPermanentPageIds = setOf(anchorPermanent.id)
                )
                alignedDocument = reconsolidated
                // 재정합 후 anchor 재조회 — [LayoutEngine.applyTextFlowChange] 계약상 자식
                // EphemeralPage chain 만 생성/소멸하고 PermanentPage 는 보존되므로 조회는
                // 성공한다. 그럼에도 fail-loud 조회(`first {}` / `as`)를 쓰지 않는 것은
                // ADR-0031 의 소비자 작성 규칙이다 — 조회 실패는 정렬 전 인스턴스로 안전하게
                // 흡수한다(그 경우 flow.paragraphs 수가 같아 Step 2 판정도 동일하다).
                anchorAfterAlignment = reconsolidated.pages
                    .firstOrNull { it.id == anchorPermanent.id } as? PermanentPage
                    ?: updatedAnchor

                // splitOrigin 재산출 — 재정합 reflow 는 자식 chain 길이·문단↔페이지 대응을
                // 바꿀 수 있어 Step 0 산출값(정렬 전 문서 기준)을 무효화할 수 있으므로 재정합
                // 후 문서 위에서 다시 산출한다(질의가 null 이면 anchor 로 폴백 — 위 재조회와 같은
                // ADR-0031 소비자 작성 규칙).
                //
                // 재산출 인자는 `(leftPart.id, cursor.charOffset)` — rightPart 가 아니다.
                // 정렬 후 캐럿의 실제 표시 위치는 leftPart 말미이며(leftPart 는 원본
                // ParagraphId 를 승계하고 길이가 정확히 cursor.charOffset 이다), 다음 세 축이
                // 모두 이 선택으로만 정합한다:
                //   - splitOriginPageId 는 LayoutEngineImpl.split Step 4 의 국면 판별(자식-origin
                //     분배 생략 / anchor-origin 경계 정규형 / mid) 입력이다(ADR-0033). rightPart
                //     기준이면 실제로는 anchor-origin(leftPart 가 표시하는) 분할이 자식-origin
                //     국면으로 오판되어, 분배 판정 자체가 생략되면서 anchor 의 overlay 가
                //     이관돼야 할 것도 전량 anchor 에 그대로 남는다.
                //   - LayoutEngine 의 `paragraphIdAtSplitCursor` 는 분할선 직전 문단
                //     (`splitParaIndex - 1` = leftPart)을 캐럿 문단으로 가정한다.
                //   - Step 3 이 함께 넘기는 `cursorCharOffset` 은 `cursor.charOffset` 이며
                //     이는 leftPart 안에서만 유효한 offset 이다(rightPart 길이를 넘을 수 있다).
                splitOriginPageId = layoutEngine.resolveCaretPosition(
                    document = reconsolidated,
                    paragraphId = leftPart.id,
                    charOffset = cursor.charOffset,
                    affinity = CursorAffinity.Downstream
                )?.pageId ?: anchorPermanent.id
            }
        }

        // Step 2 — Trivial split 차단 (head / tail trivial split 무의미).
        // 판정 대상은 정렬 후 anchor 다. mid-paragraph 재정합은 자식 flowRange 만 재산출하고
        // anchor 의 flow.paragraphs 수는 바꾸지 않으므로([LayoutEngine.applyTextFlowChange]
        // 계약), 이는 재판정이 아니라 정렬 결과에 대한 단일 판정이다.
        if (splitParaIndex <= 0 || splitParaIndex >= anchorAfterAlignment.flow.paragraphs.size) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "trivial-split-at-anchor-boundary (splitParaIndex=$splitParaIndex, " +
                        "anchor.flow.paragraphs.size=${anchorAfterAlignment.flow.paragraphs.size})"
                )
            )
        }

        // Step 3 — LayoutEngine.split atomic transaction 호출.
        // 경계 분할 정규형 인코딩(ADR-0033) — anchor-origin 문단 끝 분기만
        // cursorCharOffset=0 으로 재인코딩해 전달한다. 자식-origin 문단 끝은 재인코딩하지
        // 않는다 — straddling 문단(자식이 분할 경계를 걸치는 국면)에서 무조건 재인코딩하면
        // Step 1 게이트가 (문단, 0) 을 부모로 해석해 SplitFailed 로 회귀한다(ADR-0031 커서 재해석
        // 계약의 역전에 해당).
        val engineCursorCharOffset: Int =
            if (cursor.charOffset == paragraphLength && splitOriginPageId == anchorPermanent.id) {
                0
            } else {
                cursor.charOffset
            }
        val newDocument: Document = try {
            layoutEngine.split(
                document = alignedDocument,
                permanentPageId = anchorPermanent.id,
                splitParaIndex = splitParaIndex,
                splitOriginPageId = splitOriginPageId,
                cursorCharOffset = engineCursorCharOffset
            )
        } catch (e: SplitFailureException) {
            // 입력 그대로 반환 (atomic 보수적 보장).
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.SplitFailed(e)
            )
        }

        // Step 4 — cursor 이동 — 새 PermanentPage P' 첫 paragraph 의 charOffset 0.
        val newPermanentPage = findSplitTargetPermanent(newDocument, anchorPermanent.id)
        val firstParagraphInNewPermanent = newPermanentPage.flow.paragraphs.firstOrNull()
            ?: error(
                "New PermanentPage ${newPermanentPage.id.raw} after split has empty " +
                    "flow.paragraphs (Editor Spec §8.4.1 step 4)"
            )
        val newCursor = Cursor(
            paragraphId = firstParagraphInNewPermanent.id,
            charOffset = 0
        )

        // Step 5 — selection 해제 (참고: editor Spec §8.4.3).
        val newSelection = Selection.collapsed(newCursor)

        return EditorResult(
            document = newDocument,
            cursor = newCursor,
            selection = newSelection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * [LayoutEngine.split] 후 새로 발급된 PermanentPage `P'` 식별.
     *
     * # 식별 알고리즘
     *
     * `Document.pages` 안에서 anchor [PermanentPage] 의 위치를 찾은 뒤, 그 직후 위치부터
     * 순회하며 첫 [PermanentPage] 를 반환합니다. anchor 의 자식 [EphemeralPage] chain
     * (만약 분할 결과 anchor 에 잔존한다면) 을 자연 건너뛰며 새 PermanentPage 에 도달합니다.
     *
     * # 가정
     *
     * - [LayoutEngine.split] 의 atomic transaction 후 anchor PermanentPage 가 Document 안에
     *   여전히 존재 (PageId 보존 — spec §8.4.2).
     * - anchor 직후에 새 PermanentPage `P'` 가 삽입됨 (anchor 의 자식 chain 직후 위치, I-D4
     *   정합).
     *
     * @throws IllegalStateException anchor 가 Document 안에 없거나 anchor 직후 PermanentPage
     *                               가 발견되지 않은 경우 (spec §8.4.2 정합 위반).
     */
    private fun findSplitTargetPermanent(
        document: Document,
        originalPermanentPageId: PageId
    ): PermanentPage {
        val anchorIndex = document.pages.indexOfFirst { it.id == originalPermanentPageId }
        check(anchorIndex >= 0) {
            "Anchor PermanentPage ${originalPermanentPageId.raw} not found after split " +
                "(Editor Spec §8.4.2)"
        }
        for (index in (anchorIndex + 1) until document.pages.size) {
            val candidate = document.pages[index]
            if (candidate is PermanentPage) {
                return candidate
            }
        }
        error(
            "New PermanentPage not found after anchor ${originalPermanentPageId.raw} in split " +
                "result (Editor Spec §8.4.2)"
        )
    }

    /**
     * paragraph 를 [charOffset] 위치에서 두 paragraph 로 split.
     *
     * # 결과 paragraph 시그니처
     *
     * - **leftPart** : 원본 [Paragraph.id] 승계, 원본 [Paragraph.format] 보존, runs = paragraph
     *   의 [0, charOffset) 에 해당하는 Run subset.
     * - **rightPart** : [ParagraphId.generate] 로 새 발급, 원본 [Paragraph.format] 보존,
     *   runs = paragraph 의 [charOffset, end) 에 해당하는 Run subset.
     *
     * # Run 분할 정책
     *
     * - charOffset 이 정확히 Run 경계 (cumulativeOffset == charOffset) 이면 그 Run 은 leftPart
     *   또는 rightPart 중 한 쪽에 통째로 배치 — Run.id 보존, 새 RunId 발급 0.
     * - charOffset 이 Run 중간이면 그 Run 을 두 Run 으로 split — leftRun / rightRun 모두 새
     *   [com.starpiece.docunote.domain.document.model.RunId] 발급 (Paragraph.init 의 I-PA2
     *   유일성 강제 + 직관적 식별자 정책 — `LayoutEngineImpl.splitRunsAtCharOffset` 와 arm 순서
     *   (`runEnd <= charOffset` 우선)까지 동형).
     *
     * # 빈 paragraph 분할
     *
     * paragraph 가 빈 [Paragraph.runs] (`runs.isEmpty()`) 이면 charOffset 은 0 만 허용되며
     * leftPart / rightPart 모두 빈 runs 의 paragraph 가 됩니다. charOffset != 0 인 경우
     * fail-loud ([IllegalArgumentException]).
     *
     * # paragraph boundary 케이스 (charOffset == 0 / charOffset == paragraphLength)
     *
     * - charOffset == 0 → 길이 > 0 인 Run 은 전부 rightPart 로 (`runStart >= 0`); **선두
     *   zero-length Run 은 첫 arm `runEnd <= charOffset` (`0 <= 0`) 으로 leftPart 에 귀속**된다.
     * - charOffset == paragraphLength → leftPart 의 runs = 원본 runs 전체 (말미 zero-length Run
     *   도 같은 첫 arm 으로 leftPart 귀속), rightPart 의 runs = empty.
     *
     * @param paragraph 분할 대상 [Paragraph].
     * @param charOffset paragraph 안 split 위치 (`0 <= charOffset <= paragraphLength`).
     * @return Pair<leftPart, rightPart>.
     */
    private fun splitParagraphAtCharOffset(
        paragraph: Paragraph,
        charOffset: Int
    ): Pair<Paragraph, Paragraph> {
        val paragraphLength = paragraph.runs.sumOf { it.text.length }
        require(charOffset in 0..paragraphLength) {
            "charOffset $charOffset out of paragraph range [0, $paragraphLength] " +
                "(paragraph=${paragraph.id.raw})"
        }

        val leftRuns = mutableListOf<Run>()
        val rightRuns = mutableListOf<Run>()
        var cumulativeOffset = 0

        for (currentRun in paragraph.runs) {
            val runStart = cumulativeOffset
            val runEnd = cumulativeOffset + currentRun.text.length
            when {
                // Run 이 split 위치보다 완전히 좌측 — Run.id 보존하여 leftRuns 로 이동.
                runEnd <= charOffset -> leftRuns.add(currentRun)
                // Run 이 split 위치보다 완전히 우측 — Run.id 보존하여 rightRuns 로 이동.
                runStart >= charOffset -> rightRuns.add(currentRun)
                // Run 이 split 위치를 가로지름 — leftRun / rightRun 새 RunId 발급 + format 보존.
                else -> {
                    val localSplitOffset = charOffset - runStart
                    leftRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = currentRun.text.substring(0, localSplitOffset),
                            format = currentRun.format
                        )
                    )
                    rightRuns.add(
                        Run(
                            id = RunId.generate(),
                            text = currentRun.text.substring(localSplitOffset),
                            format = currentRun.format
                        )
                    )
                }
            }
            cumulativeOffset = runEnd
        }

        val leftPart = Paragraph(
            id = paragraph.id,
            format = paragraph.format,
            runs = leftRuns.toList()
        )
        val rightPart = Paragraph(
            id = ParagraphId.generate(),
            format = paragraph.format,
            runs = rightRuns.toList()
        )
        return leftPart to rightPart
    }

    // =================================================================================
    // §8.5 — MergeAdjacentPages (페이지 합치기 — anchor / merged 두 PermanentPage 결합)
    // =================================================================================

    /**
     * spec §8.5 — 인접한 두 [PermanentPage] 를 결합 — `anchorPermanent` 가 `mergedPermanent` 의
     * paragraphs 를 흡수하고, `mergedPermanent` 는 Document 에서 제거됩니다.
     *
     * # 알고리즘 (spec §8.5 정합)
     *
     * 1. **type 검증 (단순 안전망)** — `anchorPermanentPageId` / `mergedPermanentPageId` 가
     *    Document 안에서 [PermanentPage] 인스턴스로 lookup 되지 않으면 [ExecutionOutcome.NoOp]
     *    으로 즉시 반환 (Document / cursor / selection 무변동). 본 type 검증은 Editor 측의
     *    cheap pre-check 일 뿐이며, 인접성 / paragraphId 충돌 / pageSettings 정합 검증은
     *    [LayoutEngine.merge] atomic transaction 의 단독 책임이다.
     *
     * 2. **cursor 위치 식별 (사전 준비)** — cursor 가 anchor / merged PermanentPage 소유
     *    (자체이거나 그 자식 EphemeralPage 안)인지 [isCursorWithinPermanent] 로 판정. 원본
     *    `cursor.paragraphId` / `cursor.charOffset` 은 사후 cursor 갱신 시 paragraph 추적의
     *    근거로 보존.
     *
     * 3. **LayoutEngine.merge 위임 (atomic transaction)** — `(document, anchorPermanentPageId,
     *    mergedPermanentPageId)` 3 인자로 호출. [MergeFailureException] catch 시
     *    [ExecutionOutcome.MergeFailed] 으로 입력 그대로 반환 (atomic 보수적
     *    보장).
     *
     * 4. **cursor 갱신** — `Cursor` 는 페이지 정체를 보유하지 않으므로 세 분기 모두
     *    `paragraphId` / `charOffset` 을 그대로 보존한다. merged 분기는 논리 위치만 재조립하므로
     *    시각 축은 기본값 `Downstream` 으로 돌아간다 — 축은 힌트라 소비 질의가 그 시점 격자에서
     *    다시 판정한다.
     *    - cursor 가 **anchor 안** : 그대로 유지.
     *    - cursor 가 **merged 안** : `paragraphId` / `charOffset` 보존 재조립 — merged 의
     *      paragraphs 들이 anchor.flow.paragraphs 끝에 append 되므로 동일 paragraphId 로
     *      자동 추적됨.
     *    - cursor 가 **둘 다 아님** : 그대로 유지 (다른 PermanentPage 의 cursor 는 영향 0).
     *
     * 5. **selection 해제** — `Selection.collapsed(newCursor)` 로 selection 을 새 cursor
     *    하나로 접는다 (참고: editor Spec §8.5).
     *
     * # invariant 정합
     *
     * - **I-FP3** (PageSettings 보존) : 결합 결과 anchor 의 [PermanentPage.pageSettings] 가
     *   유지됨 — [LayoutEngine.merge] 책임.
     * - **I-TF3** (ParagraphId 유일성) : 결합 후 paragraphs 안 ParagraphId 충돌 0 —
     *   [LayoutEngine.merge] 의 atomic transaction 검증 책임이다. 충돌 시
     *   [MergeFailureException] throw → 본 메서드가 catch + [ExecutionOutcome.MergeFailed].
     */
    private fun executeMergeAdjacentPages(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        anchorPermanentPageId: PageId,
        mergedPermanentPageId: PageId
    ): EditorResult {
        // Step 1 — anchor / merged type 검증 (단순 안전망).
        val anchorPermanent: PermanentPage = document.findPage(anchorPermanentPageId) as? PermanentPage
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "anchor-not-permanent-page (anchorPermanentPageId=${anchorPermanentPageId.raw})"
                )
            )
        val mergedPermanent: PermanentPage = document.findPage(mergedPermanentPageId) as? PermanentPage
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp(
                    "merged-not-permanent-page (mergedPermanentPageId=${mergedPermanentPageId.raw})"
                )
            )

        // Step 2 — cursor 위치 식별 (사전 준비).
        val cursorWasInAnchorPermanent = isCursorWithinPermanent(document, cursor, anchorPermanent)
        val cursorWasInMergedPermanent = isCursorWithinPermanent(document, cursor, mergedPermanent)
        val savedCursorParaId = cursor.paragraphId
        val savedCursorOffset = cursor.charOffset

        // Step 3 — LayoutEngine.merge atomic transaction 호출.
        val newDocument: Document = try {
            layoutEngine.merge(
                document = document,
                anchorPermanentPageId = anchorPermanent.id,
                mergedPermanentPageId = mergedPermanent.id
            )
        } catch (e: MergeFailureException) {
            // 입력 그대로 반환 (atomic 보수적 보장).
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.MergeFailed(e)
            )
        }

        // Step 4 — cursor 갱신. Cursor 는 페이지 정체를 보유하지 않으므로 세 분기 모두
        // paragraphId / charOffset 을 그대로 보존한다.
        val newCursor: Cursor = when {
            cursorWasInAnchorPermanent -> {
                // anchor 안 → 그대로 유지.
                cursor
            }
            cursorWasInMergedPermanent -> {
                // merged 안 → paragraphId / charOffset 보존 재조립 (merged 의 paragraphs 들이
                // anchor.flow.paragraphs 끝에 append 되므로 동일 paragraphId 로 자동 추적됨).
                // 논리 위치만 재조립하므로 시각 축은 기본값 Downstream 이다.
                Cursor(
                    paragraphId = savedCursorParaId,
                    charOffset = savedCursorOffset
                )
            }
            else -> {
                // cursor 가 anchor / merged 둘 다 아님 (다른 PermanentPage) — 그대로.
                cursor
            }
        }

        // Step 5 — selection 해제 (참고: editor Spec §8.5).
        val newSelection = Selection.collapsed(newCursor)

        return EditorResult(
            document = newDocument,
            cursor = newCursor,
            selection = newSelection,
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * cursor 가 [permanent] 소유(자체이거나 그 자식 [EphemeralPage] 안)인지 검사.
     *
     * # 판정 규칙
     *
     * `Cursor` 는 페이지 정체를 보유하지 않으므로
     * [com.starpiece.docunote.domain.document.findOwningPermanentPage] 로
     * `cursor.paragraphId` 의 소유 [PermanentPage] 를 소비 시점에 산출해 [permanent] 와
     * 비교한다 — `permanent` 자체이면(anchor / merged 자체) `true`. 자식 EphemeralPage 안의
     * paragraph 도 소유 lookup 이 그 부모 PermanentPage 를 반환하므로 동일하게 `true`.
     *
     * # spec 정합
     *
     * §8.5 정합 — cursor 가 merged PermanentPage 안에 위치한 모든 케이스 (PermanentPage 자체 +
     * 자식 EphemeralPage) 를 동일하게 처리하여 결합 후 anchor 로의 cursor 추적을 단일 정책으로
     * 수렴시킨다.
     */
    private fun isCursorWithinPermanent(
        document: Document,
        cursor: Cursor,
        permanent: PermanentPage
    ): Boolean = document.findOwningPermanentPage(cursor.paragraphId)?.first?.id == permanent.id

    // =================================================================================
    // 참고: editor Spec §8.7 — DeletePage (지정 페이지를 파괴적으로 삭제)
    // =================================================================================

    /**
     * 참고: editor Spec §8.7 — DeletePage (지정 페이지를 파괴적으로 삭제).
     *
     * # 대상 해상 (owner 폴백 없음)
     *
     * 대상은 명령이 실은 [targetPageId] 그대로다 — [cursor] · [selection] 은 대상 해상에 쓰지 않는다
     * (편집 화면은 사이드바 하이라이트 페이지를 싣는다, editor Spec §8.7.1). [findOwningPermanentPage]
     * 로의 owner 정규화 폴백은 없다 — 대상이 EphemeralPage 면 그 밴드 자체가 대상이며 owner
     * PermanentPage 로 대체되지 않는다 (owner 로 대체하면 파괴 범위가 무음으로 확대된다).
     * [targetPageId] 가 문서에 없으면 (명령을 싣고 dispatch 하는 사이 페이지가 사라진 경우 등)
     * [ExecutionOutcome.NoOp] 로 즉시 종료한다 — 파괴 연산은 대상이 불확실하면 실행하지 않는다.
     *
     * # 삭제 뒤 커서
     *
     * 커서가 지워지는 범위 밖이면 같은 글자 앞에 남는다 — 경로별 재사상은
     * [resolveDeletePagePermanentCursor] · [remapCursorAfterFlowRangeDeletion]. 범위 안이면 삭제
     * 자리로 옮긴다. selection 은 그 커서에서 collapsed 다 (editor Spec §8.7.5).
     *
     * # 마지막 페이지 가드
     *
     * [Document.canDeletePage] 가 false 면 (Document 의 유일 남은 page 가 대상) 삭제를 진행하지
     * 않고 [ExecutionOutcome.NoOp] 로 종료한다 — 술어 정의는 [Document.canDeletePage] 단일
     * 소유다 (버튼 enabled 파생 상태도 동일 함수를 호출 — 이중 방어 + 단일 정의).
     *
     * # 대상 타입 분기
     *
     * - [PermanentPage] → [executeDeletePagePermanent] ((b) 자식 승계 / 무자식 단순 제거).
     * - [EphemeralPage] → (c) promotion 없는 owner flow 범위 삭제.
     *
     * # 삭제 범위와 표시 슬라이스 (EphemeralPage 대상)
     *
     * [EphemeralPage] 대상 분기 [executeDeletePageEphemeral] 이 삭제하는 범위는
     * [EphemeralPage.flowRange] — 모델이 보유한 raw char 범위이며, 화면이 그리는 표시 슬라이스
     * (`LayoutEngine.computePageTextSlice` 의 스냅 산출)가 아니다. 이 스냅이 적용되지 않으므로
     * 삭제 범위와 표시 범위의 일치는 정렬 입력(production 의 fit 사슬은 line 경계로 정규화된
     * `(P, e_k)` 또는 `(P+1, 0)` 만 산출한다 — layout-engine Spec §3.4.2 규칙 1)에서만 성립하며,
     * 말미 경계 자식(`flowRange` 가 이전 문단의 말미 char 를 가리키는 계약 방어선 형상 — 현행
     * production fit 은 산출하지 않는다)은 문자 0 개와 문단 구분 1 개만 덮어 삭제 결과가 실질적으로
     * 문단 병합이 된다 (layout-engine Spec §3.4.2 소비자 절).
     *
     * # atomic 보장
     *
     * 전량 local 조립 — 도중 [PromotionFailureException] / [DomainInvariantViolation] **또는 그
     * 밖의 어떤 예외**가 발생해도 [DeletePageFailureException] 으로 감싸
     * [ExecutionOutcome.DeletePageFailed] 로 보고하고 Document / cursor / selection 은 입력
     * 그대로 보존한다. 파괴 명령의 내부 불변식 파손(방어적 `error(...)` / `check(...)`)이
     * catch 를 벗어나면 `dispatch` 코루틴에서 크래시로 착지해 실패 표면화(Snackbar)·관측성
     * 채록이 함께 우회되므로, 세 갈래를 모두 outcome 으로 착지시킨다. 원인 예외는 cause 사슬에
     * 보존되어 `Throwable.invariantIdOrNull`
     * ([com.starpiece.docunote.domain.document.exception]) 이 근본 invariant ID 를 추출한다.
     */
    private fun executeDeletePage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId
    ): EditorResult {
        val displayPage = document.findPage(targetPageId)
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("DeletePage target unresolvable")
            )

        if (!document.canDeletePage()) {
            return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("DeletePage last-page-guard")
            )
        }

        logger.debug(
            TAG,
            "deletePage target=${targetPageId.raw.take(8)} " +
                "type=${if (displayPage is PermanentPage) "permanent" else "ephemeral"} " +
                "collapsed=${selection.isCollapsed} pages=${document.pages.size}"
        )

        return try {
            when (displayPage) {
                is PermanentPage -> executeDeletePagePermanent(document, cursor, displayPage)
                is EphemeralPage ->
                    executeDeletePageEphemeral(document, cursor, selection, displayPage)
            }
        } catch (e: PromotionFailureException) {
            EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.DeletePageFailed(
                    DeletePageFailureException(
                        message = "DeletePage failed during child promotion: ${e.message}",
                        cause = e
                    )
                )
            )
        } catch (e: DomainInvariantViolation) {
            EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.DeletePageFailed(
                    DeletePageFailureException(
                        message = "DeletePage failed validation: ${e.message}",
                        cause = e
                    )
                )
            )
        } catch (e: Exception) {
            // 방어적 fail-loud(내부 불변식 파손 — error(...) / check(...))도 outcome 으로
            // 착지시킨다. 여기서 새면 dispatch 코루틴 크래시가 되어 Snackbar 표면화와 실패
            // 채록(ADR-0029 단일 착지점)이 함께 우회된다.
            EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.DeletePageFailed(
                    DeletePageFailureException(
                        message = "DeletePage failed: ${e.message}",
                        cause = e
                    )
                )
            )
        }
    }

    /**
     * spec §8.7 (b)/(무자식) — 대상이 [PermanentPage] 인 경우의 삭제 본문.
     *
     * [target] 이 자식 [EphemeralPage] 를 보유하면 첫 자식을 [LayoutEngine.promote] 로
     * 격상시켜 승계한 뒤 (자식 승계) 그 결과 자식 0 이 된 [target] 을 제거한다.
     * [LayoutEngine.promote] 는 격상 대상 자식 이후의 후행 형제 전량도 함께 이관하므로
     * (`[E.start, flow 끝)` 추출), [target] 이 자식을 몇 개 보유했든 첫 자식 1 회 격상 호출로
     * 자식 0 상태에 도달한다. 무자식 [target] 이면 격상 없이 곧바로 제거한다.
     *
     * # 삭제 후 reflow 불요 논증
     *
     * [LayoutEngine.promote] 의 마지막 step 이 부모·promoted 축을 이미 cascading reflow 했고,
     * 무자식 페이지 제거는 생존 페이지의 흐름을 변경하지 않는다 (I-FP5 흐름 격리) — 제거
     * 이후 별도 `applyTextFlowChange` 호출이 불필요하다.
     *
     * @throws PromotionFailureException [LayoutEngine.promote] atomic transaction 실패 시.
     * @throws DomainInvariantViolation 삭제 후 [DocumentValidator.validate] 위반 시.
     */
    private fun executeDeletePagePermanent(
        document: Document,
        cursor: Cursor,
        target: PermanentPage
    ): EditorResult {
        val promotion = target.ephemeralPageIds.firstOrNull()?.let { firstChildId ->
            layoutEngine.promote(
                document = document,
                ephemeralPageId = firstChildId,
                newOverlay = null
            )
        }
        val documentAfterPromotion = promotion?.document ?: document

        // target 재취득 — (b) 경로라면 promote 가 자식 0 + 자기 fit 단락만 남긴 상태.
        val refreshedTarget = documentAfterPromotion.findPage(target.id) as? PermanentPage
            ?: error(
                "DeletePage: target ${target.id.raw} missing or retyped after promote " +
                    "(editor Spec §8.7)"
            )

        // 제거 전 슬롯 인덱스 기록 — 커서 정책(resolveDeletePagePermanentCursor)이 이 인덱스를
        // 소비한다.
        val slotIndex = documentAfterPromotion.pages.indexOfFirst { it.id == refreshedTarget.id }
        check(slotIndex >= 0) {
            "DeletePage: target ${refreshedTarget.id.raw} not found in Document.pages before removal"
        }

        // target 제거 — 자식 0 이므로 단일 원소 제거로 I-D4 무영향.
        val prunedDocument = Document(
            id = documentAfterPromotion.id,
            pages = documentAfterPromotion.pages.filterNot { it.id == refreshedTarget.id },
            metadata = documentAfterPromotion.metadata
        )

        DocumentValidator.validate(prunedDocument)

        val carriedCursor = promotion?.let {
            remapCursorAfterPromotion(cursor, it.splitMappings, documentAfterPromotion)
        } ?: cursor
        val newCursor = resolveDeletePagePermanentCursor(prunedDocument, slotIndex, carriedCursor)
        return EditorResult(
            document = prunedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * [executeDeletePagePermanent] 삭제 후 커서 배치.
     *
     * [carriedCursor] 는 삭제 전 커서를 격상 split 으로 재사상한 값이다([remapCursorAfterPromotion]
     * — 격상이 없었으면 원 커서). 그 문단이 [prunedDocument] 에 남아 있으면 커서는 지워지는 범위
     * 밖이므로 그대로 돌려준다 — 경로 1 이 지우는 문단은 격상 뒤 target 에 남은 fit 문단뿐이고,
     * 다른 PermanentPage 의 문단(I-FP5)과 격상된 꼬리(split 재발급 id 또는 원 id)는 결과 문서에
     * 남기 때문이다.
     *
     * 지워진 문단이면 "파괴된 콘텐츠 직후 지점" 규칙을 따른다:
     * [slotIndex] (제거된 target 이 제거 전 페이지 목록 안에서 차지하던 위치) 가 제거 후
     * [prunedDocument] 의 page 개수 이상이면 target 이 마지막 page 였다는 뜻 — 문서 끝으로
     * 이동 ([resolveDocumentEndCursor]). 아니면 그 슬롯을 승계한 페이지 ((b) 경로라면 promoted
     * 페이지, 무자식 경로라면 다음 형제) 의 첫 paragraph offset 0 으로 이동한다 ([InsertNewPageAfter]
     * / [SplitPageAtCursor] 전례와 동형 — Insert 시 새 페이지 첫 paragraph offset 0 관례).
     *
     * @throws IllegalStateException 승계 페이지를 찾을 수 없거나 그 페이지에 paragraph 가 없는
     *         경우 — Page-First invariant (I-D2 / I-D4, [LayoutEngine.promote] 후행 조건) 상
     *         도달 불가한 방어적 fail-loud.
     */
    private fun resolveDeletePagePermanentCursor(
        prunedDocument: Document,
        slotIndex: Int,
        carriedCursor: Cursor
    ): Cursor {
        if (prunedDocument.findParagraph(carriedCursor.paragraphId) != null) return carriedCursor
        if (slotIndex >= prunedDocument.pages.size) {
            return resolveDocumentEndCursor(prunedDocument)
                ?: error("DeletePage: document end unresolvable after removing last page")
        }
        val succeedingPage = prunedDocument.pages[slotIndex]
        val succeedingPermanentPage = when (succeedingPage) {
            is PermanentPage -> succeedingPage
            is EphemeralPage -> prunedDocument.findParentPermanentPage(succeedingPage.id)
                ?: error(
                    "DeletePage: succeeding EphemeralPage ${succeedingPage.id.raw} is orphan " +
                        "after removal (editor Spec §8.7)"
                )
        }
        val firstParagraph = succeedingPermanentPage.flow.paragraphs.firstOrNull()
            ?: error(
                "DeletePage: succeeding PermanentPage ${succeedingPermanentPage.id.raw} has no " +
                    "paragraphs (editor Spec §8.7)"
            )
        return Cursor(
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
    }

    // =================================================================================
    // §8.7 (c) — DeletePage EphemeralPage 분기 (promotion 없는 owner flow 범위 삭제)
    // =================================================================================

    /**
     * spec §8.7 (c) — 대상이 [EphemeralPage] 인 경우의 삭제 본문.
     *
     * "promotion 없이"는 최종 상태에 신규 [PermanentPage] 를 만들지 않는다는 결과
     * 모델 규정이다. [target] 은 자체 paragraph 를 보유하지 않는 owner [PermanentPage] flow
     * 의 파생 표시 슬라이스([EphemeralPage.flowRange] 기반)이므로, "삭제"의 실현은 owner
     * flow 에서 해당 표시 범위의 콘텐츠를 삭제하고([deleteFlowCharRange]) 체인 재계산을 표준
     * reflow([LayoutEngine.applyTextFlowChange] — Auto-Disposal + Auto-Creation)에 위임하는
     * 것이다. [target] 을 [Document.pages] 에서 직접 제거하는 실현은 하지 않는다 — autoCreate
     * 가 즉시 재생성하고 I-PP3/I-PP4 cover 가 깨진다.
     *
     * # 결과 flow 비지 않음 논증
     *
     * 자식 보유 페이지의 첫 자식 start 는 항상 `(0,0)` 초과(Auto-Creation 전제)이므로
     * `target.flowRange` 의 start ≥ 첫 자식 start > `(0,0)`. 따라서 owner 의 fit 선두 구간이
     * 항상 잔존하고, [deleteFlowCharRange] 의 결과 paragraph 리스트가 비지 않는다 —
     * 선행 break 소비 경로(그 helper 의 동명 절)에서도 소비 대상이 fit 선두 구간 안의
     * paragraph 이므로 그 paragraph 자신이 잔존한다.
     *
     * # orphan fail-safe
     *
     * [Document.findParentPermanentPage] 가 null 이면 (I-D3 위반 — 유효한 Document 에서는
     * 도달 불가한 방어적 분기) [ExecutionOutcome.NoOp] 으로 즉시 종료한다. reason 문자열은
     * [executeDeletePage] 의 대상 페이지 미발견(`DeletePage target unresolvable`)과 **구분되는 고유 문자열**이다 — 계측
     * (ADR-0029 착지점)이 갈래를 판별할 수 있어야 한다.
     *
     * @throws DomainInvariantViolation 삭제 후 [DocumentValidator.validate] 위반 시.
     */
    private fun executeDeletePageEphemeral(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: EphemeralPage
    ): EditorResult {
        val owner = document.findParentPermanentPage(target.id)
            ?: return EditorResult(
                document = document,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.NoOp("DeletePage owner unresolvable (orphan EphemeralPage)")
            )

        val span = normalizeBandForDeletion(owner.flow.paragraphs, target.flowRange)
        val deletion = deleteFlowCharRange(owner.flow.paragraphs, span)

        val updatedOwner = PermanentPage(
            id = owner.id,
            pageSettings = owner.pageSettings,
            overlays = owner.overlays,
            flow = TextFlow(paragraphs = deletion.newParagraphs),
            ephemeralPageIds = owner.ephemeralPageIds
        )
        val updatedDocument = replacePage(document, owner.id, updatedOwner)

        val reflowedDocument = layoutEngine.applyTextFlowChange(
            document = updatedDocument,
            changedPermanentPageIds = setOf(owner.id),
            invalidatedParagraphIds = deletion.invalidatedParagraphIds
        )

        DocumentValidator.validate(reflowedDocument)

        // Cursor 는 페이지 정체를 보유하지 않으므로 owner flow 의 문단 좌표로 직접 재사상한다 —
        // 표시 페이지 재해석(및 그 실패 시 fail-loud)이 필요 없다.
        val newCursor = remapCursorAfterFlowRangeDeletion(
            cursor = cursor,
            ownerParagraphs = owner.flow.paragraphs,
            span = span,
            joinPoint = deletion.joinPoint
        )
        return EditorResult(
            document = reflowedDocument,
            cursor = newCursor,
            selection = Selection.collapsed(newCursor),
            outcome = ExecutionOutcome.Success
        )
    }

    /**
     * [executeDeletePageEphemeral] 삭제 후 커서 — 삭제 전 [cursor] 를 [deleteFlowCharRange] 결과의
     * 문단 좌표로 옮긴다.
     *
     * [deleteFlowCharRange] 는 [span] 시작 문단 앞의 문단과 끝 문단 뒤의 문단을 id 그대로 두고,
     * 시작 문단의 head 잔여와 끝 문단의 tail 잔여를 head 의 id 로 접합한다. 따라서 커서 위치
     * `(p, c)`(owner flow 문단 인덱스 · 문단 안 offset)에 따라:
     *
     * - 커서 문단이 owner flow 밖이거나 `(p, c)` 가 [span] 시작보다 앞 → 그대로.
     * - `(p, c)` 가 [span] 안 또는 끝 경계 → [joinPoint] (지워진 범위의 커서는 삭제 자리로).
     * - `p` 가 끝 문단이고 `c` 가 끝 offset 뒤 → 접합 문단의 `joinPoint.charOffset + (c − 끝 offset)`
     *   (tail 잔여가 head 뒤에 붙는다). affinity 는 승계한다.
     * - `p` 가 끝 문단 뒤 → 그대로.
     *
     * [span] 이 flow 끝까지면(`endParaIndex == ownerParagraphs.size` — 선행 break 소비 정규화 포함)
     * 끝 문단 · 그 뒤 갈래에 도달하지 않는다.
     *
     * @param cursor 삭제 전 커서.
     * @param ownerParagraphs 삭제 전 owner flow 의 문단 리스트.
     * @param span [deleteFlowCharRange] 에 넘긴 정규화 범위.
     * @param joinPoint [deleteFlowCharRange] 의 접합 지점.
     * @return 삭제 후 문서 기준 커서.
     */
    private fun remapCursorAfterFlowRangeDeletion(
        cursor: Cursor,
        ownerParagraphs: List<Paragraph>,
        span: FlowCharSpan,
        joinPoint: JoinPoint
    ): Cursor {
        val joinCursor = Cursor(paragraphId = joinPoint.paragraphId, charOffset = joinPoint.charOffset)
        val p = ownerParagraphs.indexOfFirst { it.id == cursor.paragraphId }
        if (p < 0) return cursor
        val c = cursor.charOffset
        val beforeStart = p < span.startParaIndex || (p == span.startParaIndex && c < span.startCharInPara)
        if (beforeStart) return cursor
        val withinOrAtEnd = p < span.endParaIndex || (p == span.endParaIndex && c <= span.endCharInPara)
        if (withinOrAtEnd) return joinCursor
        if (p == span.endParaIndex) {
            return cursor.copy(
                paragraphId = joinPoint.paragraphId,
                charOffset = joinPoint.charOffset + (c - span.endCharInPara)
            )
        }
        return cursor
    }

    /**
     * [deleteFlowCharRange] 결과 — 삭제 후 paragraph 리스트 / 접합점 / Tier-1 캐시 무효화 대상.
     *
     * @property newParagraphs 삭제·접합 완료된 paragraph 리스트 (owner flow 전체 교체용).
     * @property joinPoint 삭제 접합 지점 — [executeDeletePageEphemeral] 이 커서 착지에 사용한다.
     * @property invalidatedParagraphIds runs 가 바뀐 단락 id 집합 — [LayoutEngine.applyTextFlowChange]
     *   에 명시 전달한다. `LineLayoutCache.Key` 의 `contentHash` 가 콘텐츠 변경을 자동으로
     *   반영해 무효화 없이도 (거의 항상) miss 로 재계산되므로, 이 명시 전달은 stale entry 의
     *   eager evict(LRU 위생)가 실질 역할이다.
     */
    private data class DeleteFlowRangeResult(
        val newParagraphs: List<Paragraph>,
        val joinPoint: JoinPoint,
        val invalidatedParagraphIds: Set<ParagraphId>
    )

    /**
     * [deleteFlowCharRange] 접합 지점 — 삭제 후 커서가 착지할 paragraph / charOffset.
     */
    private data class JoinPoint(val paragraphId: ParagraphId, val charOffset: Int)

    /**
     * [deleteFlowCharRange] 코어 입력 — owner flow 안 char-level `[start, end)` 범위를
     * owner-local paragraph 인덱스 좌표계로 표현한 정규화 완료 값 타입.
     *
     * [endParaIndex] == paragraphs.size 는 "flow 끝(접합 상대 없음)" 을 뜻한다. [FlowRange]
     * 와 필드 형상은 같지만 정규화 여부가 다르다 — [FlowRange] 는 [EphemeralPage] 의 wire
     * 표현(정규화 전)이고, 본 타입은 [deleteFlowCharRange] 가 그대로 소비할 수 있는(정규화
     * 완료) 코어 입력이다.
     */
    private data class FlowCharSpan(
        val startParaIndex: Int,
        val startCharInPara: Int,
        val endParaIndex: Int,
        val endCharInPara: Int
    )

    /**
     * [range] 를 [deleteFlowCharRange] 가 소비할 [FlowCharSpan] 으로 정규화한다 — DeletePage
     * 전용 정규화이며, 선택 범위 삭제 등 다른 호출자는 이 정규화를 거치지 않고 자신의
     * 좌표계에서 [FlowCharSpan] 을 직접 구성한다.
     *
     * 삭제 범위가 paragraph 경계에서 시작하면 그 경계 앞의 break 는 범위 밖이고, 범위 안의
     * break 는 뒤쪽 경계에서 소비된다. [range] 가 flow 끝까지인 케이스(뒤쪽에 소비할 break 가
     * 없음)에서 시작점이 paragraph 경계(`startCharInPara == 0`)이면, 순수 문자열 의미론대로
     * 처리할 경우 **빈 runs 의 잔여 paragraph 하나가 flow 말미에 남는다**. 빈 paragraph 는
     * `LineBreaker` 가 높이 있는 빈 줄 1개로 처리하므로, 삭제 전 정확히 포화 상태였던 owner
     * 는 그 빈 줄 때문에 다시 넘치고 Auto-Creation 이 [EphemeralPage] 를 즉시 재생성한다 —
     * 페이지 수가 줄지 않고, 같은 밴드를 다시 삭제해도 동일 상태로 수렴해 **영구히 지울 수
     * 없는 페이지**가 된다(참고: editor Spec §8.7.4).
     *
     * 따라서 이 조합(flow 끝 ∧ `startCharInPara == 0` ∧ `startParaIndex > 0`)에 한해 삭제
     * 시작점을 선행 paragraph 의 끝으로 정규화해 **선행 break 를 대신 소비**한다 —
     * `startParaIndex > 0` 일 때만 적용하며 (0 이면 flow 전체 삭제가 되어 결과 flow 가 비므로
     * 방어적으로 기존 처리를 유지한다. 자식 보유 페이지의 첫 자식 start 는 항상 `(0,0)` 초과라
     * 유효 Document 에서는 도달하지 않는다), 이때 head 잔여는 선행 paragraph 자신(내용
     * 무변경, id 보존)이고 접합점은 그 끝 offset 이다.
     *
     * @param paragraphs owner [PermanentPage.flow] 의 paragraph 리스트.
     * @param range [EphemeralPage.flowRange] 좌표계(owner paragraph 인덱스 기준)의 삭제 대상 범위.
     * @return [deleteFlowCharRange] 가 소비할 정규화된 [FlowCharSpan].
     */
    private fun normalizeBandForDeletion(paragraphs: List<Paragraph>, range: FlowRange): FlowCharSpan {
        val atFlowEnd = range.endParaIndex == paragraphs.size
        val consumePrecedingBreak =
            atFlowEnd && range.startCharInPara == 0 && range.startParaIndex > 0
        return if (consumePrecedingBreak) {
            val precedingIndex = range.startParaIndex - 1
            FlowCharSpan(
                startParaIndex = precedingIndex,
                startCharInPara = paragraphs[precedingIndex].runs.sumOf { it.text.length },
                endParaIndex = range.endParaIndex,
                endCharInPara = range.endCharInPara
            )
        } else {
            FlowCharSpan(
                startParaIndex = range.startParaIndex,
                startCharInPara = range.startCharInPara,
                endParaIndex = range.endParaIndex,
                endCharInPara = range.endCharInPara
            )
        }
    }

    /**
     * [paragraphs] 안에서 [span] (char-level `[start, end)`, owner-local paragraph 인덱스
     * 좌표계) 에 해당하는 콘텐츠를 삭제하고, 삭제 범위 앞뒤로 남은 잔여를 단일 paragraph 로
     * 접합한다.
     *
     * 정규화 없는 순수 코어다 — 호출자가 이미 정규화한 좌표([span])를 그대로 소비한다.
     * DeletePage 전용 선행 break 소비 정규화는 [normalizeBandForDeletion] 이 호출 전에
     * 담당한다.
     *
     * # 조립
     *
     * [splitParagraphAtCharOffset] 을 시작 paragraph(`span.startParaIndex`)에
     * `span.startCharInPara` 로, 끝 paragraph(`span.endParaIndex`)에 `span.endCharInPara`
     * 로 각 1회 적용해 head 잔여(좌측 보존)와 tail 잔여(우측 보존)를 추출하고, 중간 paragraph
     * 전량을 드롭한 뒤 head 잔여와 tail 잔여를 [mergeParagraphContent] 로 접합한다. 접합
     * paragraph 의 id / format 은 head 의 값을 승계한다 (신규 run 수술 0 — 기성 helper
     * 재사용, [splitParagraphAtCharOffset] 이 이미 leftPart 에서 원본 id 를 보존한다).
     *
     * # 경계 케이스
     *
     * 1. `startCharInPara > 0 ∧ endCharInPara > 0` — 양측 mid-paragraph split.
     * 2. `startCharInPara == 0` — head 잔여가 빈 runs (시작 paragraph 전체가 삭제 범위에 포함).
     * 3. `endCharInPara == 0 ∧ endParaIndex < paragraphs.size` — 끝 경계 paragraph 전체가
     *    tail 로 접합.
     * 4. `endParaIndex == paragraphs.size` (flow 끝) — 접합 상대 없음, head 잔여만 남는다.
     *
     * `startParaIndex == endParaIndex` (단일 paragraph 안에서만 삭제 — 그 paragraph 가 단일
     * 페이지에 fit 하지 못해 char range 로 slice 된 경우) 도 별도 분기 없이 위 조립으로
     * 자연히 처리된다 — 두 split 이 동일 원본 paragraph 위에서 각각 독립 수행되기 때문이다.
     *
     * # 캐시 무효화
     *
     * 삭제 효과는 항상 접합 paragraph(head 의 id 승계) 한 곳으로 수렴한다 — 그 앞의
     * paragraph 들은 무변경, 그 뒤(중간 + 끝 경계 paragraph)는 리스트에서 완전히 제거되므로
     * 무효화 대상이 아니다. 따라서 [DeleteFlowRangeResult.invalidatedParagraphIds] 는 항상
     * 접합 paragraph id 단일 원소 집합이다 — `LineLayoutCache.Key` 의 `contentHash` 로 이미
     * 자동 miss 되므로 이 값의 실질 역할은 stale entry 의 eager evict(LRU 위생)다(선행 break
     * 소비 경로에서는 그 paragraph 의 runs 가 실제로는 무변경이라 더 무해하다).
     *
     * @param paragraphs owner [PermanentPage.flow] 의 paragraph 리스트.
     * @param span 삭제 대상 owner-local char-level 범위 — 정규화 완료([normalizeBandForDeletion] 참고).
     * @return [DeleteFlowRangeResult].
     */
    private fun deleteFlowCharRange(
        paragraphs: List<Paragraph>,
        span: FlowCharSpan
    ): DeleteFlowRangeResult {
        val atFlowEnd = span.endParaIndex == paragraphs.size
        val startParaIndex = span.startParaIndex
        val startCharInPara = span.startCharInPara

        val startParagraph = paragraphs[startParaIndex]
        val (headRemainder, _) = splitParagraphAtCharOffset(startParagraph, startCharInPara)

        val rawJoined: Paragraph
        if (atFlowEnd) {
            // 케이스 4 — flow 끝. 접합 상대 없음, 중간~끝 paragraph 전량 드롭.
            rawJoined = headRemainder
        } else {
            val endParagraph = paragraphs[span.endParaIndex]
            val (_, tailRemainder) = splitParagraphAtCharOffset(endParagraph, span.endCharInPara)
            rawJoined = mergeParagraphContent(headRemainder, tailRemainder)
        }

        // 접합 결과 문단이 완전히 비면(atFlowEnd 의 접합 상대 없는 분기 / 접합 분기 양쪽
        // 공통) 삭제 시작점의 실효 서식으로 carrier 를 시드한다 — 이후 같은 위치의 재입력이
        // 삭제된 텍스트의 선두 서식을 승계하도록 한다. legacy(무 carrier) 형상에서
        // startParagraph 에 해당 offset 의 Run 이 없으면 시드를 생략한다.
        val joined = if (rawJoined.runs.isEmpty()) {
            val inheritedFormat = startParagraph.findRunAtOffset(startCharInPara)?.format
            if (inheritedFormat != null) {
                Paragraph(
                    id = rawJoined.id,
                    format = rawJoined.format,
                    runs = listOf(Run(RunId.generate(), "", inheritedFormat))
                )
            } else {
                rawJoined
            }
        } else {
            rawJoined
        }

        val newParagraphs = if (atFlowEnd) {
            paragraphs.subList(0, startParaIndex) + joined
        } else {
            paragraphs.subList(0, startParaIndex) +
                joined +
                paragraphs.subList(span.endParaIndex + 1, paragraphs.size)
        }

        return DeleteFlowRangeResult(
            newParagraphs = newParagraphs,
            joinPoint = JoinPoint(paragraphId = joined.id, charOffset = startCharInPara),
            invalidatedParagraphIds = setOf(joined.id)
        )
    }

    // =================================================================================
    // helper — Document / PermanentPage / Paragraph 의 immutable copy-on-write.
    // =================================================================================

    /**
     * Document 안 [pageId] 에 해당하는 [Page] 를 [newPage] 로 교체한 새 [Document] 반환.
     */
    private fun replacePage(document: Document, pageId: PageId, newPage: Page): Document {
        val newPages = document.pages.map { if (it.id == pageId) newPage else it }
        return Document(
            id = document.id,
            pages = newPages,
            metadata = document.metadata
        )
    }

    /**
     * PermanentPage 안 [paragraphIndex] 위치의 [Paragraph] 를 [newParagraph] 로 교체한
     * 새 [PermanentPage] 반환.
     */
    private fun replaceParagraph(
        permanentPage: PermanentPage,
        paragraphIndex: Int,
        newParagraph: Paragraph
    ): PermanentPage {
        val newParagraphs = permanentPage.flow.paragraphs.toMutableList().apply {
            set(paragraphIndex, newParagraph)
        }
        return PermanentPage(
            id = permanentPage.id,
            pageSettings = permanentPage.pageSettings,
            overlays = permanentPage.overlays,
            flow = TextFlow(paragraphs = newParagraphs.toList()),
            ephemeralPageIds = permanentPage.ephemeralPageIds
        )
    }

    /**
     * [ParagraphFormat] 에 [ParagraphFormatPatch] 적용 — nullable field 만 교체.
     */
    private fun applyParagraphFormatPatch(
        format: ParagraphFormat,
        patch: ParagraphFormatPatch
    ): ParagraphFormat = format.copy(
        alignment = patch.alignment ?: format.alignment,
        leftIndent = patch.leftIndent ?: format.leftIndent,
        rightIndent = patch.rightIndent ?: format.rightIndent,
        firstLineIndent = patch.firstLineIndent ?: format.firstLineIndent,
        lineSpacing = patch.lineSpacing ?: format.lineSpacing,
        spaceBefore = patch.spaceBefore ?: format.spaceBefore,
        spaceAfter = patch.spaceAfter ?: format.spaceAfter
    )

    /**
     * selection 의 anchor / focus 를 Document 의 paragraph 순서로 정렬 — 작은 쪽이 start.
     *
     * 동일 paragraph 면 charOffset 비교(단축 갈래 — owner 해상을 하지 않고도 non-null 을
     * 반환하므로, 파괴 연산 호출자는 이 non-null 을 owner 해상 보장으로 여기지 말고 각자
     * [com.starpiece.docunote.domain.document.findOwningPermanentPage] 로 명시 재검사해야
     * 한다). 다른 paragraph 면 [orderSelectionByDocumentPositionOrNull] 에 위임한다 — 그
     * 변형이 anchor / focus 각각의 Document 전역 paragraph index([absoluteParagraphIndex])를
     * 한 번씩만 구해 어느 한쪽이라도 미해상(어느 PermanentPage 에도 없음)이면 `null` 을
     * 돌려주므로, 본 함수는 정렬 산식도 null 검사용 index 계산도 이중 정의하지 않는다(SSoT).
     * anchor / focus 중 하나라도 미해상이면 `null` — 정렬 helper 는 명령 결과를 모르므로(SRP),
     * 강등은 호출자가 [degradeCursorUnresolvable] 로 수행한다 (ADR-0031 규정 4 전반부).
     */
    private fun orderSelectionEndpoints(
        document: Document,
        selection: Selection
    ): Pair<Cursor, Cursor>? {
        if (selection.anchor.paragraphId == selection.focus.paragraphId) {
            return if (selection.anchor.charOffset <= selection.focus.charOffset) {
                selection.anchor to selection.focus
            } else {
                selection.focus to selection.anchor
            }
        }

        val ordered = orderSelectionByDocumentPositionOrNull(document, selection) ?: return null
        return ordered.start to ordered.end
    }

    // =================================================================================
    // §6 — cursor / selection 위치 보존 + §23 — MoveCursor / ExtendSelection
    // =================================================================================

    /**
     * spec §23.1 — cursor 이동 명령 본문.
     *
     * [target] 으로 cursor 를 이동시키고 selection 을 collapse. target 이 매핑 불가능한 경우
     * (예: empty Document / out-of-bounds 좌표) Document 는 무변동이고 [ExecutionOutcome.NoOp]
     * 를 반환하지만, cursor / selection 의 처분은 target 종류별로 갈린다 — [CursorTarget.Coordinate]
     * 가 미해상이고 [selection] 이 비-collapsed 면 그 selection 을 [executeCollapseSelection] 에
     * 위임해 Document 순서 시작점으로 접고(editor Spec §24.5) cursor 도 그 지점, 이미 collapsed
     * 면 cursor / selection 무변동. [CursorTarget.Direction] 이 미해상이면(Word/Paragraph/Page
     * granularity 미지원 조합 등) cursor 는 무변동 + selection 은 그 cursor 로 collapse —
     * 문서 시작/끝 도달 형상이라 focus 가 그 자리에 남는 것이 방향키 관례(→ 이동은 selection
     * 의 끝을 옮긴다)와 일치하며, 이 갈래까지 Document 순서 시작점 착지로 넓히면 그 관례가
     * 깨진다(의도적 비대칭).
     *
     * `NoOp.reason` 은 갈래별로 구분된다 — [CursorTarget.Coordinate] 는
     * [MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON], 그 외 갈래는
     * [MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON]. 관측 계층이 저빈도 Coordinate 갈래만 채록하고
     * 방향키 반복 조작의 고빈도 NoOp 은 배제할 수 있게 하기 위한 구분이다.
     */
    private fun executeMoveCursor(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: CursorTarget
    ): EditorResult {
        val resolved = resolveCursorTarget(document, cursor, target)
        if (resolved == null) {
            return if (target is CursorTarget.Coordinate && !selection.isCollapsed) {
                // 히트는 성립했으나 텍스트로 해상되지 않은 tap 이 활성 선택을 접는 갈래 — 착지
                // 규약은 executeCollapseSelection 이 단독 소유한다(editor Spec §24.5). outcome
                // 만 이 갈래의 reason 으로 덮는다.
                executeCollapseSelection(document, cursor, selection)
                    .copy(outcome = ExecutionOutcome.NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON))
            } else {
                EditorResult(
                    document = document,
                    cursor = cursor,
                    selection = Selection.collapsed(cursor),
                    outcome = ExecutionOutcome.NoOp(
                        if (target is CursorTarget.Coordinate) {
                            MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON
                        } else {
                            MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON
                        }
                    )
                )
            }
        }
        return EditorResult(
            document = document,
            cursor = resolved.cursor,
            selection = Selection.collapsed(resolved.cursor),
            outcome = ExecutionOutcome.Success,
            goalXInContent = resolved.goalXInContent
        )
    }

    /**
     * spec §23.6 — selection 확장 명령 본문 (Shift+드래그 / Shift+방향키 시나리오).
     *
     * anchor 는 보존하고 focus 만 [target] 으로 이동한다. 이동 결과 selection 이
     * PermanentPage(흐름) 경계를 넘어도 clamp 하지 않는다(참고: editor Spec §6.3, ADR-0134) — anchor 의
     * paragraph 가 어느 PermanentPage 에도 없을 때만(promote 재매핑 누락 등 방어선)
     * [degradeCursorUnresolvable] 로 강등한다.
     *
     * [resolveCursorTarget] 을 [executeMoveCursor] 와 공유하므로 focus 의 해상(흐름 경계 너머
     * 착지·`Direction(Up/Down, Line)` 의 수직 이웃 포함)과 결과 goal X 는 같은 target 의 커서
     * 이동과 같다 — 수직 이동이면 해상된 goal X 를 그대로 싣는다(ADR-0087).
     */
    private fun executeExtendSelection(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: CursorTarget
    ): EditorResult {
        val resolved = resolveCursorTarget(document, cursor, target) ?: return EditorResult(
            document = document,
            cursor = cursor,
            selection = selection,
            outcome = ExecutionOutcome.NoOp("ExtendSelection target unresolvable")
        )
        val newFocus = resolved.cursor
        val tentativeSelection = Selection(anchor = selection.anchor, focus = newFocus)

        if (document.findOwningPermanentPage(selection.anchor.paragraphId) == null) {
            return degradeCursorUnresolvable(
                document = document,
                cursor = cursor,
                selection = selection,
                unresolvedParagraphId = selection.anchor.paragraphId,
                commandName = "ExtendSelection"
            )
        }

        return EditorResult(
            document = document,
            cursor = newFocus,
            selection = tentativeSelection,
            outcome = ExecutionOutcome.Success,
            goalXInContent = resolved.goalXInContent
        )
    }

    /**
     * [resolveCursorTarget] 의 반환 — 새 [Cursor] + 수직 이동(Up/Down)의 실효 목표 X.
     *
     * [goalXInContent] 는 [MoveDirection.Up] / [MoveDirection.Down] 해상 결과에서만 non-null 이며
     * (캡처 또는 clamp 후 보존값), 그 외 방향 / [CursorTarget.Coordinate] 는 항상 `null` 이다.
     */
    private data class ResolvedTarget(val cursor: Cursor, val goalXInContent: Long? = null)

    /**
     * [CursorTarget] → 새 [Cursor] + goal X 매핑.
     *
     * - [CursorTarget.Coordinate] → [resolveCursorAtPoint] (LayoutEngine.hitTestText 위임).
     * - [CursorTarget.Direction] → [resolveDirectionalCursor] (granularity 별 단위 이동).
     */
    private fun resolveCursorTarget(
        document: Document,
        cursor: Cursor,
        target: CursorTarget
    ): ResolvedTarget? = when (target) {
        is CursorTarget.Coordinate -> resolveCursorAtPoint(
            document = document,
            pageId = target.pageId,
            pointPageLocal = target.pointPageLocal
        )?.let { ResolvedTarget(it) }
        is CursorTarget.Direction -> resolveDirectionalCursor(
            document = document,
            cursor = cursor,
            direction = target.direction,
            granularity = target.granularity,
            goalXInContent = target.goalXInContent
        )
    }

    /**
     * Direction / Granularity 단위 이동.
     *
     * # 지원 케이스
     *
     * - [MoveDirection.Left] / [MoveDirection.Right] + [MoveGranularity.Character] : 단일 char
     *   이동. paragraph 경계에서는 같은 흐름(PermanentPage) 의 인접 paragraph 로, 흐름 경계에서는
     *   인접 PermanentPage(빈 flow 는 건너뜀) 의 첫 / 마지막 paragraph 로 넘어간다.
     * - [MoveDirection.Up] / [MoveDirection.Down] + [MoveGranularity.Line] : 시각 라인(wrap 라인)
     *   단위 상하 이동 — [LayoutEngine.locateVisualLine] / [LayoutEngine.resolveVerticalNeighbor]
     *   로 목표 X(goal X) 를 보존하며 이웃 라인을 찾는다. `PermanentPage` 흐름 경계도 내부에서
     *   횡단한다. 문서 최상단에서 Up / 최하단에서 Down 은 그 시각 라인의 시작 / 끝으로 clamp.
     * - [MoveDirection.LineStart] / [MoveDirection.LineEnd] : 현재 시각 라인의 시작 / 끝 caret
     *   상한 ([LayoutEngine.locateVisualLine] 위임 — granularity 는 보지 않는다).
     * - [MoveDirection.ParagraphStart] : 현재 paragraph 시작 (charOffset == 0).
     * - [MoveDirection.ParagraphEnd] : 현재 paragraph 끝 (charOffset == paragraphLength).
     * - [MoveDirection.DocumentStart] : 첫 PermanentPage 의 첫 paragraph 의 charOffset == 0.
     * - [MoveDirection.DocumentEnd] : 마지막 PermanentPage 의 마지막 paragraph 의 charOffset == paragraphLength.
     *
     * # 현재 미지원 케이스
     *
     * granularity 를 실제로 게이트하는 방향은 두 곳뿐이다 — 나머지 방향(LineStart/LineEnd,
     * ParagraphStart/ParagraphEnd, DocumentStart/DocumentEnd)은 granularity 를 소비하지 않는다.
     *
     * - [MoveDirection.Left] / [MoveDirection.Right] : [MoveGranularity.Character] 이외
     *   granularity 는 모두 null. [EditorCommand.SelectWordAt] 의 [TextBoundaryResolver]
     *   (BreakIterator) 산식이 단어 경계의 SSoT이며, 방향키 Word 단위 이동은 여전히 미지원.
     * - [MoveDirection.Up] / [MoveDirection.Down] : [MoveGranularity.Line] 이외 granularity 는
     *   모두 null (Paragraph/Page 단위 수직 이동은 현재 미지원).
     *
     * 위 미지원 케이스는 모두 null 반환 — [executeMoveCursor] / [executeExtendSelection] 가
     * [ExecutionOutcome.NoOp] 으로 보고합니다 (사용자 입력 유실 방지 — 모델 무변동).
     */
    private fun resolveDirectionalCursor(
        document: Document,
        cursor: Cursor,
        direction: MoveDirection,
        granularity: MoveGranularity,
        goalXInContent: Long?
    ): ResolvedTarget? = when (direction) {
        MoveDirection.Left -> resolveLeftDirectionalCursor(document, cursor, granularity)?.let { ResolvedTarget(it) }
        MoveDirection.Right -> resolveRightDirectionalCursor(document, cursor, granularity)?.let { ResolvedTarget(it) }
        MoveDirection.LineStart -> resolveLineEdgeCursor(document, cursor, MoveDirection.LineStart)
        MoveDirection.LineEnd -> resolveLineEdgeCursor(document, cursor, MoveDirection.LineEnd)
        // 문단 시작은 항상 downstream(ADR-0106) — 그 자리에 앞 라인 끝의 의미가 없다.
        MoveDirection.ParagraphStart -> ResolvedTarget(
            cursor.copy(charOffset = 0, affinity = CursorAffinity.Downstream)
        )
        MoveDirection.ParagraphEnd -> resolveParagraphEndCursor(document, cursor)?.let { ResolvedTarget(it) }
        MoveDirection.DocumentStart -> resolveDocumentStartCursor(document)?.let { ResolvedTarget(it) }
        MoveDirection.DocumentEnd -> resolveDocumentEndCursor(document)?.let { ResolvedTarget(it) }
        MoveDirection.Up -> resolveVerticalCursor(document, cursor, VerticalDirection.Up, granularity, goalXInContent)
        MoveDirection.Down -> resolveVerticalCursor(document, cursor, VerticalDirection.Down, granularity, goalXInContent)
    }

    /**
     * 현재 시각 라인(wrap 라인)의 시작 / 끝 caret 상한 — [MoveDirection.LineStart] /
     * [MoveDirection.LineEnd] 공용 구현. granularity 는 보지 않는다(현재 시각 라인 자체가
     * 대상이라 Word/Character 구분이 무의미).
     *
     * [LayoutEngine.locateVisualLine] 이 null(문단이 Document 안에 없거나 charOffset 이 속한 라인
     * 격자 밖 — 방어 경로)이면 [ExecutionOutcome.NoOp]
     * 로 강등한다 — 결과·null 두 출구를 모두 `logger.debug` 로 채록한다.
     */
    private fun resolveLineEdgeCursor(
        document: Document,
        cursor: Cursor,
        direction: MoveDirection
    ): ResolvedTarget? {
        val location = layoutEngine.locateVisualLine(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
        if (location == null) {
            logger.debug(
                TAG,
                "LineMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                    "outcome=NoOp(visualLine=null) engine=${identityHex(layoutEngine)}"
            )
            return null
        }
        // LineStart 는 라인 시작(항상 그 라인 자신 — Downstream 고정), LineEnd 는 I-EE8
        // 상한(lineEndCaretOffset)과 그 자리의 압축 affinity(ADR-0108·ADR-0106) 를 그대로 싣는다.
        val newCharOffset: Int
        val newAffinity: CursorAffinity
        if (direction == MoveDirection.LineStart) {
            newCharOffset = location.lineStartCharOffset
            newAffinity = CursorAffinity.Downstream
        } else {
            newCharOffset = location.lineEndCaretOffset
            newAffinity = location.lineEndAffinity
        }
        val newCursor = cursor.copy(charOffset = newCharOffset, affinity = newAffinity)
        logger.debug(
            TAG,
            "LineMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                "to=(p=${newCursor.paragraphId.raw.take(8)},off=${newCursor.charOffset},aff=${newCursor.affinity}) " +
                "line=${location.lineIndex} engine=${identityHex(layoutEngine)}"
        )
        return ResolvedTarget(newCursor)
    }

    /**
     * spec §23.1 — 시각 라인(wrap 라인) 단위 상하 이동. [MoveGranularity.Line] 만 열려 있다(다른
     * granularity 는 null → NoOp — Word/Paragraph/Page 단위 상하 이동은 현재 미지원).
     *
     * 1. [LayoutEngine.locateVisualLine] 으로 현재 커서가 놓인 시각 라인을 구한다 — 문단이
     *    Document 안에 없으면 null(NoOp, ADR-0031 강등 동형).
     * 2. [goalXInContent] 가 주어지면 그대로, 아니면 현재 라인의 caret X 를 새로 캡처한다.
     * 3. [LayoutEngine.resolveVerticalNeighbor] 로 그 방향의 이웃 시각 라인을 찾는다 — 표시
     *    페이지 전환(부모↔자식 EphemeralPage, PermanentPage 흐름)을 내부에서 횡단한다.
     * 4. 이웃이 없으면(문서 끝) 현재 시각 라인의 시작(Up) / 끝(Down) 으로 clamp 한다 — 결과가
     *    현재 커서와 같아도 [ExecutionOutcome.Success] 로 돌려 goal X 슬롯이 유지되게 한다.
     *
     * goal X 는 이웃 탐색 성공이든 clamp 든 항상 결과에 실린다 — 호출자가 다음 수직 이동에
     * 그대로 넘기면 열이 보존된다.
     *
     * 두 출구를 모두 `logger.debug` 로 채록한다 — 정상 출구(이웃 hit 또는
     * clamp)와 [LayoutEngine.locateVisualLine] null 조기 출구를 별도 형식으로 남겨, granularity
     * 게이트(키보드 경로에서 도달 불가)와 구분한다.
     */
    private fun resolveVerticalCursor(
        document: Document,
        cursor: Cursor,
        direction: VerticalDirection,
        granularity: MoveGranularity,
        goalXInContent: Long?
    ): ResolvedTarget? {
        if (granularity != MoveGranularity.Line) return null
        val location = layoutEngine.locateVisualLine(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
        if (location == null) {
            logger.debug(
                TAG,
                "VerticalMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                    "outcome=NoOp(visualLine=null) engine=${identityHex(layoutEngine)}"
            )
            return null
        }
        val goalX = goalXInContent ?: location.xInContent
        val neighbor = layoutEngine.resolveVerticalNeighbor(
            document = document,
            paragraphId = cursor.paragraphId,
            charOffset = cursor.charOffset,
            affinity = cursor.affinity,
            direction = direction,
            goalXInContent = goalX
        )
        // clamp 갈래(neighbor null, 문서 끝)는 현재 라인의 시작(Up, Downstream 고정) /
        // I-EE8 상한(Down, 그 자리의 압축 affinity)으로 착지한다 — ADR-0108·ADR-0106.
        val clampCharOffset: Int
        val clampAffinity: CursorAffinity
        if (direction == VerticalDirection.Up) {
            clampCharOffset = location.lineStartCharOffset
            clampAffinity = CursorAffinity.Downstream
        } else {
            clampCharOffset = location.lineEndCaretOffset
            clampAffinity = location.lineEndAffinity
        }
        val newCursor = neighbor?.let { Cursor(it.paragraphId, it.charOffset, it.affinity) }
            ?: cursor.copy(charOffset = clampCharOffset, affinity = clampAffinity)
        val landedLineIndex = neighbor?.lineIndex ?: location.lineIndex
        logger.debug(
            TAG,
            "VerticalMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                "to=(p=${newCursor.paragraphId.raw.take(8)},off=${newCursor.charOffset},aff=${newCursor.affinity}) " +
                "line=$landedLineIndex neighbor=${if (neighbor != null) "hit" else "null(clamp)"} " +
                "goalX=$goalX engine=${identityHex(layoutEngine)}"
        )
        return ResolvedTarget(newCursor, goalX)
    }

    /**
     * 왼쪽 방향 이동 — Character granularity 만 지원.
     *
     * - cursor.charOffset > 0 → charOffset 1 감소 (paragraph 안 단순 이동).
     * - cursor.charOffset == 0 + 직전 paragraph 존재 (같은 PermanentPage 안) → 그 끝 (charOffset == previousLength).
     * - cursor.charOffset == 0 + owner PermanentPage 의 첫 paragraph →
     *   [com.starpiece.docunote.domain.document.findPreviousNonEmptyFlowPermanentPage] 로 빈 flow
     *   PermanentPage 를 건너뛴 첫 PermanentPage 를 찾아 그 마지막 paragraph 의 끝으로 이동한다.
     *   Document 처음까지 없으면 null.
     * - granularity != Character → null (이 경로는 Character 단위만 해상한다).
     */
    private fun resolveLeftDirectionalCursor(
        document: Document,
        cursor: Cursor,
        granularity: MoveGranularity
    ): Cursor? {
        if (granularity != MoveGranularity.Character) return null

        if (cursor.charOffset > 0) {
            // ADR-0106 — Left/Right 는 스톨 없이 offset ±1, 산출은 항상 downstream.
            return cursor.copy(charOffset = cursor.charOffset - 1, affinity = CursorAffinity.Downstream)
        }

        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId) ?: return null
        val paragraphs = ownerLookup.first.flow.paragraphs
        val paragraphIndex = ownerLookup.second
        if (paragraphIndex > 0) {
            val previousParagraph = paragraphs[paragraphIndex - 1]
            return Cursor(
                paragraphId = previousParagraph.id,
                charOffset = previousParagraph.runs.sumOf { it.text.length }
            )
        }

        // owner PermanentPage 의 첫 paragraph — 인접 PermanentPage 로 흐름 횡단 (빈 flow 건너뜀).
        val previousPage = document.findPreviousNonEmptyFlowPermanentPage(ownerLookup.first.id) ?: return null
        val previousParagraph = previousPage.flow.paragraphs.last()
        return Cursor(
            paragraphId = previousParagraph.id,
            charOffset = previousParagraph.runs.sumOf { it.text.length }
        )
    }

    /**
     * 오른쪽 방향 이동 — Character granularity 만 지원.
     *
     * - cursor.charOffset < paragraphLength → charOffset 1 증가.
     * - cursor.charOffset == paragraphLength + 다음 paragraph 존재 (같은 PermanentPage 안) → 그 시작.
     * - cursor.charOffset == paragraphLength + owner PermanentPage 의 마지막 paragraph →
     *   [com.starpiece.docunote.domain.document.findNextNonEmptyFlowPermanentPage] 로 빈 flow
     *   PermanentPage 를 건너뛴 다음 PermanentPage 를 찾아 그 첫 paragraph 의 시작으로 이동한다.
     *   Document 끝까지 없으면 null.
     * - granularity != Character → null (이 경로는 Character 단위만 해상한다).
     */
    private fun resolveRightDirectionalCursor(
        document: Document,
        cursor: Cursor,
        granularity: MoveGranularity
    ): Cursor? {
        if (granularity != MoveGranularity.Character) return null

        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId) ?: return null
        val paragraphs = ownerLookup.first.flow.paragraphs
        val paragraphIndex = ownerLookup.second
        val currentParagraph = paragraphs[paragraphIndex]
        val paragraphLength = currentParagraph.runs.sumOf { it.text.length }

        if (cursor.charOffset < paragraphLength) {
            // ADR-0106 — Left/Right 는 스톨 없이 offset ±1, 산출은 항상 downstream.
            return cursor.copy(charOffset = cursor.charOffset + 1, affinity = CursorAffinity.Downstream)
        }

        if (paragraphIndex < paragraphs.lastIndex) {
            val nextParagraph = paragraphs[paragraphIndex + 1]
            return Cursor(paragraphId = nextParagraph.id, charOffset = 0)
        }

        // owner PermanentPage 의 마지막 paragraph — 인접 PermanentPage 로 흐름 횡단 (빈 flow 건너뜀).
        val nextPage = document.findNextNonEmptyFlowPermanentPage(ownerLookup.first.id) ?: return null
        val nextParagraph = nextPage.flow.paragraphs.first()
        return Cursor(paragraphId = nextParagraph.id, charOffset = 0)
    }

    /**
     * 현재 paragraph 의 끝 (charOffset == paragraphLength) 으로 이동.
     */
    private fun resolveParagraphEndCursor(document: Document, cursor: Cursor): Cursor? {
        val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId) ?: return null
        val currentParagraph = ownerLookup.first.flow.paragraphs[ownerLookup.second]
        val paragraphLength = currentParagraph.runs.sumOf { it.text.length }
        // ADR-0106 — ParagraphEnd 는 항상 downstream (Left/Right/ParagraphStart 와 동일 규약).
        return cursor.copy(charOffset = paragraphLength, affinity = CursorAffinity.Downstream)
    }

    /**
     * 첫 PermanentPage 의 첫 paragraph 의 charOffset == 0 으로 이동.
     *
     * Document 에 PermanentPage 가 0 개거나 첫 PermanentPage 의 paragraph 가 0 개면 null.
     */
    private fun resolveDocumentStartCursor(document: Document): Cursor? {
        val firstPermanentPage = document.pages.filterIsInstance<PermanentPage>().firstOrNull()
            ?: return null
        val firstParagraph = firstPermanentPage.flow.paragraphs.firstOrNull() ?: return null
        return Cursor(
            paragraphId = firstParagraph.id,
            charOffset = 0
        )
    }

    /**
     * 마지막 PermanentPage 의 마지막 paragraph 의 charOffset == paragraphLength 로 이동.
     *
     * Document 에 PermanentPage 가 0 개거나 마지막 PermanentPage 의 paragraph 가 0 개면 null.
     */
    private fun resolveDocumentEndCursor(document: Document): Cursor? {
        val lastPermanentPage = document.pages.filterIsInstance<PermanentPage>().lastOrNull()
            ?: return null
        val lastParagraph = lastPermanentPage.flow.paragraphs.lastOrNull() ?: return null
        val paragraphLength = lastParagraph.runs.sumOf { it.text.length }
        return Cursor(
            paragraphId = lastParagraph.id,
            charOffset = paragraphLength
        )
    }

    // =================================================================================
    // Composing group 위임 — UndoStack 의 group API 를 EditorEngine 표면에 노출
    // =================================================================================

    /**
     * [UndoStack.beginGroup] 으로 위임 — IME composing group 시작.
     */
    override fun beginUndoGroup() = undoStack.beginGroup()

    /**
     * [UndoStack.commitGroup] 으로 위임 — IME composing group 확정.
     */
    override fun commitUndoGroup() = undoStack.commitGroup()

    /**
     * [UndoStack.cancelGroup] 으로 위임 — IME composing group 취소 + 첫 snapshot 반환.
     */
    override fun cancelUndoGroup(): DocumentSnapshot? = undoStack.cancelGroup()

    /**
     * [UndoStack.isGroupActive] 으로 위임 — composing group 활성 여부.
     */
    override val isUndoGroupActive: Boolean get() = undoStack.isGroupActive

    /**
     * [UndoStack.canUndo] 로 위임 — Undo 스택 비어 있지 않으면 true.
     */
    override val canUndo: Boolean get() = undoStack.canUndo

    /**
     * [UndoStack.canRedo] 로 위임 — Redo 스택 비어 있지 않으면 true.
     */
    override val canRedo: Boolean get() = undoStack.canRedo

    /**
     * 재-layout 채택 시 [layoutEngine] 참조를 [layoutEngine] 파라미터로 교체한다 (클래스 KDoc
     * "협력자 재바인딩" 절 참조). 동일 인스턴스 재바인딩도 그대로 대입한다 — 분기를 두지 않는
     * 이유는 "재바인딩이 일어났는가" 의 로그 판정을 흐리지 않기 위해서다.
     */
    override fun rebindLayoutEngine(layoutEngine: LayoutEngine) {
        val previous = this.layoutEngine
        this.layoutEngine = layoutEngine
        logger.debug(TAG, "LayoutEngine rebound: from=${identityHex(previous)} to=${identityHex(layoutEngine)}")
    }

    private companion object {
        /** [logger] 관측 태그 — 클래스 단순명(선례: `EditorViewModel.TAG`). */
        private const val TAG = "EditorEngineImpl"
    }
}
