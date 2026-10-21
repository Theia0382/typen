package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.editor.fragment.FlowFragment
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * 사용자 액션을 표현하는 sealed interface — Editor 현재 single dispatch 진입점.
 *
 * **단일 dispatch 정책** — Editor spec §10.1:
 * 모든 사용자 액션은 [EditorCommand] sealed interface 의 자식으로 표현되며, ViewModel 이
 * Presentation 입력을 [EditorCommand] 로 변환한 뒤 `EditorEngine.execute(command)` 단일
 * 메서드에 dispatch 합니다. 각 [EditorCommand] dispatch 는 다음 4 단계의 단일 transaction
 * 입니다:
 * 1. 모델 변경 (Document 갱신).
 * 2. LayoutEngine 호출 (reflow / 격상 — 필요 시).
 * 3. cursor / selection state 갱신 (재매핑).
 * 4. UndoStack snapshot 추가 (Undo/Redo/RollbackToSnapshot 제외).
 *
 * **Undo/Redo/Rollback 분리** — Editor spec §11:
 * [Undo] / [Redo] / [RollbackToSnapshot] 는 다른 [EditorCommand] 와 동일한 sealed interface
 * 안 자식으로 표현되지만, EditorEngine 안에서 UndoStack snapshot 을 추가하지 않습니다.
 * - [Undo]: UndoStack 의 직전 snapshot 으로 rollback (RedoStack 에 현재 push).
 * - [Redo]: RedoStack 의 직전 snapshot 으로 forward (UndoStack 에 현재 push).
 * - [RollbackToSnapshot]: IME composing cancel path 의 단일 진입점. UndoStack / RedoStack
 *   변동 0, 단순히 모델 / cursor / selection 을 명시 snapshot 으로 복원.
 *
 * **invariant**:
 * - I-FP5 (PermanentPage 첫 char Backspace no-op): [DeleteBackward] 의 영향 범위는 cursor 의
 *   owner PermanentPage 안으로 한정 (Editor spec §4.2).
 * - I-FP3 (격상 시 PageId 승계): [AddOverlay] 가 EphemeralPage 를 PermanentPage 로 격상시킬
 *   때 PageId 가 보존됨 (Editor spec §5).
 *
 * @see EditorResult
 * @see <a href="/Specs/editor/docunote-editor-spec">Editor spec §10.1 / §11</a>
 */
sealed interface EditorCommand {

    /**
     * 텍스트 삽입 — cursor 위치에 [text] 삽입.
     *
     * cursor.charOffset 위치에 [text] 가 삽입되고, cursor 는 `text.length` 만큼 전진합니다.
     * paragraph 의 Run 컬렉션 안에서 charOffset 이 속한 Run 을 찾아 그 Run.text 안에 문자열을
     * 삽입합니다 (Run.format 보존). charOffset 이 정확히 Run 경계라면 cursor.format 정책에
     * 따라 직전 Run append 또는 새 Run 분할로 결정됩니다.
     *
     * [overrideFormat] 이 non-null 이면 cursor 위치의 기존 Run.format 대신 [overrideFormat] 으로
     * 새 Run 을 생성합니다. collapsed-selection 서식 토글 (Pending Format) 소비 시 ViewModel 이
     * 설정합니다. [overrideFormat] 이 null 이면 기존 동작 (cursor 위치 Run.format 사용) 과
     * 동일합니다.
     *
     * 비-collapsed selection 이면 `execute` 의 공통 프롤로그가 범위를 먼저 삭제한 뒤 본
     * 동작을 잇습니다(editor Spec §4.1.4 · §4.2.4).
     *
     * cursor 가 블록 수식 문단 안(수식 앞 · 뒤)이면 그 앞 · 뒤에 새 문단을 만들어 거기에 넣습니다 —
     * 블록 수식 문단에는 수식만 둡니다(editor Spec §36).
     *
     * Editor spec §4.1.
     *
     * @property text 삽입할 문자열. 빈 문자열이면 no-op.
     * @property overrideFormat 삽입 시 사용할 명시적 [TextFormat]. null 이면 cursor 위치
     *           Run.format 을 사용합니다 (기본 동작). Pending Format 소비 시 ViewModel 이
     *           [TextFormatPatch.applyTo] 로 생성한 완전한 [TextFormat] 을 전달합니다.
     */
    data class InsertText(
        val text: String,
        val overrideFormat: TextFormat? = null
    ) : EditorCommand

    /**
     * 커서 바로 앞 [removedCount] 자를 [text] 로 대체 — IME 조합 갱신(자모 → 음절, 자동 수정 등
     * 버퍼 끝 치환)의 단일 명령.
     *
     * 대체 범위는 커서 문단 안, 커서 바로 앞 [removedCount] 자다. 엔진은 그 범위를 선택으로 보고
     * 선택 위 입력 대체 경로를 그대로 탄다 — 지우기 **전** 범위 첫 글자의 서식을 잡아 두고, 범위를
     * 지운 뒤 `overrideFormat ?: 그 서식` 으로 [text] 를 넣는다(editor Spec §4.1.4). 그래서 조합 중인
     * 글자가 다음 갱신으로 바뀌어도 그 글자의 서식이 새 글자로 이어진다. 결과 커서는 대체 텍스트
     * 끝이며 선택은 collapsed 다.
     *
     * 사전조건: 선택이 collapsed · `removedCount >= 1` · [text] 비어 있지 않음 · `removedCount <=
     * cursor.charOffset`. 하나라도 어기면 모델을 바꾸지 않고 `NoOp` 이다.
     *
     * Undo: 연속 입력 묶음 대상이다([InsertText] · [DeleteBackward] 와 같음).
     *
     * @property removedCount 커서 앞에서 지울 글자 수.
     * @property text 넣을 문자열.
     * @property overrideFormat 넣을 서식. `null` 이면 대체 범위 첫 글자 서식을 잇는다. 대기 서식
     *           (선택 없이 켠 서식)을 소비할 때 ViewModel 이 그 서식 위에 대기 서식을 얹어 채운다.
     *           기본값을 두지 않는다 — 명령을 다시 만드는 쪽이 이 값을 빠뜨리고도 컴파일되는
     *           형상을 막는다.
     */
    data class ReplaceTextBeforeCursor(
        val removedCount: Int,
        val text: String,
        val overrideFormat: TextFormat?
    ) : EditorCommand

    /**
     * Backspace — cursor 직전 char 삭제.
     *
     * 영향 범위는 cursor 의 owner PermanentPage 안으로 한정됩니다 (I-FP5 강제). 영향 범위
     * 결정은 [BackspaceImpact] sealed interface 로 표현되며, [BackspaceImpact.NoOp] 케이스
     * (PermanentPage 첫 char) 에서는 모델 변경이 발생하지 않습니다.
     *
     * 블록 수식 문단의 수식 뒤에서는 수식을 지우고, 앞 문단과 병합할 자리에 블록 수식 문단이 끼면 맞은편이
     * 빈 문단일 때만 그 빈 문단을 지우고 아니면 커서만 앞 문단 쪽 경계로 옮깁니다(editor Spec §36).
     *
     * 비-collapsed selection 이면 `execute` 의 공통 프롤로그가 범위를 먼저 삭제한 뒤 본
     * 동작을 잇습니다(editor Spec §4.1.4 · §4.2.4).
     *
     * Editor spec §4.2.
     */
    data object DeleteBackward : EditorCommand

    /**
     * Delete — cursor 직후 char 삭제 (정방향 삭제).
     *
     * [DeleteBackward] 와 대칭적으로 동작합니다. cursor.charOffset == paragraph.length 분기로
     * 처리하며, 영향 범위는 owner PermanentPage 안으로 한정됩니다. 마지막 paragraph 의
     * 마지막 char 에서 Delete 는 no-op 입니다.
     *
     * 블록 수식 문단의 수식 앞에서는 수식을 지우고, 다음 문단과 병합할 자리에 블록 수식 문단이 끼면 맞은편이
     * 빈 문단일 때만 그 빈 문단을 지우고 아니면 커서만 다음 문단 쪽 경계로 옮깁니다(editor Spec §36).
     *
     * 비-collapsed selection 이면 `execute` 의 공통 프롤로그가 범위를 먼저 삭제한 뒤 본
     * 동작을 잇습니다(editor Spec §4.1.4 · §4.2.4).
     *
     * Editor spec §4.2.
     */
    data object DeleteForward : EditorCommand

    /**
     * paragraph 분할 — Enter 키. cursor 위치에서 paragraph 를 둘로 나눕니다.
     *
     * cursor 가 위치한 paragraph 의 charOffset 위치에서 paragraph 가 split 되고, 새 ParagraphId
     * 가 발급된 paragraph 가 다음 위치에 삽입됩니다. cursor 는 새 paragraph 의 charOffset == 0
     * 으로 이동합니다.
     *
     * 비-collapsed selection 이면 `execute` 의 공통 프롤로그가 범위를 먼저 삭제한 뒤 본
     * 동작을 잇습니다(editor Spec §4.1.4 · §4.2.4).
     *
     * 블록 수식 문단에서 나누면 수식 앞이면 그 앞, 수식 뒤면 그 뒤에 빈 문단이 생기고, 그 빈 문단은
     * 블록 수식 문단이 아닌 이웃 문단의 서식을 받습니다(editor Spec §36).
     *
     * Editor spec §4.3.
     */
    data object InsertParagraphBreak : EditorCommand

    /**
     * 수식 삽입 — 커서 자리에 수식 하나를 넣는다(ADR-0281).
     *
     * [piece] 는 조판이 끝난 수식 조각이다 — 명령은 엔진을 부르지 않는다(ADR-0282). [format] 은 넣을 수식 Run 의 서식이고,
     * 수식 조각의 결과는 그 글자 크기로 조판한 것이어야 유효하다(아니면 자리 표지로 그려지고 편집 화면을 다시 열 때 채워진다).
     * 커서는 넣은 수식 뒤로 간다. 비-collapsed selection 이면 `execute` 의 공통 프롤로그가 범위를 먼저 삭제한 뒤 넣는다.
     *
     * 인라인 표시 형식이면 커서 자리에 수식 Run 하나, 블록 표시 형식([com.starpiece.docunote.domain.formula.FormulaDisplay.BLOCK])
     * 이면 커서 자리에서 문단을 나눠 그 사이에 블록 수식 문단(수식 하나만 담은 문단 — 커서가 문단 머리면 그 앞, 끝이면 뒤, 빈
     * 문단이면 그 문단)을 넣는다(editor Spec §36 · ADR-0288).
     *
     * @property piece 넣을 수식 조각
     * @property format 넣을 수식 Run 의 서식
     */
    data class InsertFormula(val piece: FormulaPiece, val format: TextFormat) : EditorCommand

    /**
     * 흐름 조각 넣기 — 클립보드의 앱 전용 표현을 되살리는 붙여넣기(editor Spec §24.4 · ADR-0283).
     *
     * [fragment] 의 수식은 결과가 채워져 온다 — 명령은 조판하지 않는다(ADR-0282). 비-collapsed selection 이면 `execute` 의
     * 공통 프롤로그가 범위를 먼저 지운 뒤 넣는다. 텍스트 조각은 모두 `overrideFormat ?: 접합점 착지 서식` 하나로 넣고, 수식은
     * 조각에 실린 자기 서식을 쓴다(ADR-0294). 문단 배치는 "조각 문단마다 한 줄인 평문 붙여넣기" 와 같고 블록 수식 문단은 언제나
     * 혼자 한 문단이다(editor Spec §37). 커서는 넣은 끝 · Upstream, 선택은 collapsed 다.
     *
     * Undo: 별도 entry(연속 입력 묶음 대상이 아니다).
     *
     * @property fragment 넣을 흐름 조각
     * @property overrideFormat 텍스트 조각의 서식 — 대기 서식 소비분. null 이면 접합점 착지 서식
     */
    data class InsertFragment(val fragment: FlowFragment, val overrideFormat: TextFormat? = null) : EditorCommand

    /**
     * 수식 내용 교체 — [paragraphId] 의 [charOffset] 자리 수식 Run 의 수식 조각을 [piece] 로 바꾼다.
     *
     * [piece] 는 조판이 끝난 조각이다 — 명령은 엔진을 부르지 않는다(ADR-0282). 그 자리가 수식 Run 이 아니면 NoOp 이다.
     * 표시 형식이 같으면 Run 의 id · 서식 · 커서 · 선택은 그대로다. 표시 형식이 다르면 전환한다 — 그 수식을 지운 자리에 원 Run
     * 서식으로 [piece] 를 [InsertFormula] 와 같은 규칙으로 넣고(인라인 → 블록은 문단을 나누고, 블록 → 인라인은 빈 문단이 된 그
     * 문단에 인라인 수식), 커서는 새 수식 뒤 · 선택은 collapsed 다(editor Spec §35.1 · ADR-0289).
     *
     * @property paragraphId 수식이 든 문단
     * @property charOffset 수식 글자의 문단 안 offset
     * @property piece 새 수식 조각
     */
    data class ReplaceFormula(
        val paragraphId: ParagraphId,
        val charOffset: Int,
        val piece: FormulaPiece
    ) : EditorCommand

    /**
     * 수식 삭제 — [paragraphId] 의 [charOffset] 자리 수식 1 자를 지운다.
     *
     * 결과는 그 수식 뒤에 커서를 두고 [DeleteBackward] 한 것과 같다 — 인라인은 1 자가 빠지고, 블록 수식이면 그 문단이 빈 문단
     * (이웃 서식)이 된다(editor Spec §36.5). 커서는 지운 자리, 선택은 collapsed 다. 그 자리가 수식 Run 이 아니면 NoOp 이다.
     * 수식 편집 패널이 재편집 소스를 비운 채 닫을 때 쓴다(ADR-0289).
     *
     * @property paragraphId 수식이 든 문단
     * @property charOffset 수식 글자의 문단 안 offset
     */
    data class RemoveFormula(val paragraphId: ParagraphId, val charOffset: Int) : EditorCommand

    /**
     * TextFormat 적용 — selection 범위에 partial format 적용.
     *
     * [TextFormatPatch] 의 nullable field 만 변경되며, selection 안의 Run 들은 charOffset
     * 위치에서 split / merge 됩니다 (Run.format 변경 시 분할, 인접 Run 의 format 이 정확히
     * 동일하면 텍스트 concat + 단일 Run 으로 병합).
     *
     * Editor spec §4.3.2.
     *
     * @property patch 적용할 [TextFormatPatch] (nullable field 만 변경).
     */
    data class ApplyTextFormat(val patch: TextFormatPatch) : EditorCommand

    /**
     * 커서 바로 앞 [length] 자에 [patch] 적용 — 커서 · 선택은 그대로 둔다.
     *
     * 조합 중(IME 가 아직 확정하지 않은 글자가 있는 상태)에 툴바 서식을 바꿀 때, 그 조합 중인
     * 글자를 선택된 텍스트처럼 다뤄 서식을 곧바로 입히는 명령이다(editor Spec §4.3.3.5). 범위
     * 서식 적용과 같은 실행(Run 분할 · 병합 · reflow)을 하고, 텍스트는 바꾸지 않는다. 대기 서식은
     * 설정하지도 지우지도 않는다.
     *
     * 사전조건: 선택이 collapsed · `1 <= length <= cursor.charOffset`. 어기면 `NoOp` 이다.
     *
     * Undo: 별도 entry([ApplyTextFormat] 과 같음). 조합 중에는 조합 Undo group 에 함께 묶인다.
     *
     * @property length 커서 앞에서 서식을 입힐 글자 수.
     * @property patch 적용할 [TextFormatPatch] (nullable field 만 변경).
     */
    data class ApplyTextFormatToPrecedingText(
        val length: Int,
        val patch: TextFormatPatch
    ) : EditorCommand

    /**
     * ParagraphFormat 적용 — cursor 또는 selection 의 owner paragraph 들에 적용.
     *
     * [ParagraphFormatPatch] 의 nullable field 만 변경되며, paragraph 단위로 paragraph.format
     * 만 교체됩니다. Run 분할 / 병합은 발생하지 않습니다.
     *
     * Editor spec §4.3.1.
     *
     * @property patch 적용할 [ParagraphFormatPatch] (nullable field 만 변경).
     */
    data class ApplyParagraphFormat(val patch: ParagraphFormatPatch) : EditorCommand

    /**
     * cursor 이동 — selection 비활성 (anchor == focus).
     *
     * [target] 으로 cursor 를 이동시키고 selection 을 collapse 합니다. target 이 미해상이면
     * [CursorTarget.Coordinate] 갈래는 활성 selection 을 Document 순서 시작점으로 접고 cursor
     * 도 그 지점으로 옮기며, [CursorTarget.Direction] 갈래는 cursor 를 무변동으로 둡니다.
     *
     * Editor spec §11.1.
     *
     * @property target cursor 이동 목표 [CursorTarget].
     * @property resumesEditing 편집 세션이 없는 상태에서 편집을 시작하려고 놓는 배치(true) /
     *   편집 중의 이동(false) — 호출자가 판정해 싣는 의도 값. 엔진의 cursor 배치 산식은 두 경우
     *   같다 — 이 값은 서식 적용 의도(pendingFormat)의 해제 정책(참고: Editor spec §4.3.3.3)만 읽는다.
     *   순수 Kotlin (Android · 세션 개념 비의존).
     */
    data class MoveCursor(val target: CursorTarget, val resumesEditing: Boolean = false) : EditorCommand

    /**
     * selection 확장 — anchor 보존 + focus 이동.
     *
     * Shift+드래그 / Shift+방향키 시나리오. anchor 는 그대로 두고 focus 만 [target] 으로
     * 이동시킵니다. selection 이 collapsed 상태였다면 anchor 는 직전 cursor 위치로 고정됩니다.
     *
     * Editor spec §11.1.
     *
     * @property target focus 이동 목표 [CursorTarget].
     */
    data class ExtendSelection(val target: CursorTarget) : EditorCommand

    /**
     * 지점 기반 단어 선택 — long-press.
     *
     * [pointPageLocal] 이 가리키는 글자가 속한 단어의 경계를 산출해 selection 을 그 단어
     * 범위로 설정합니다. 단어가 없으면(공백 · 구두점 · 빈 문단 · 본문 밖) cursor 만 그
     * 지점에 배치하고 selection 은 collapse 됩니다.
     *
     * [pageId] + page-local EMU 만 싣습니다 (화면 좌표 → page-local 변환은 presentation
     * 어댑터 책임).
     *
     * editor Spec §24.1.
     *
     * @property pageId 히트 테스트 대상 [PageId].
     * @property pointPageLocal 히트 지점의 page-local EMU 좌표.
     * @property basis 지점을 해석할 문서 — 조작 때 화면에 그려져 있던 문서. `null` 이면 지금 문서([LayoutBasis]).
     */
    data class SelectWordAt(
        val pageId: PageId,
        val pointPageLocal: PointEMU,
        val basis: LayoutBasis? = null
    ) : EditorCommand

    /**
     * 지점 기반 텍스트 단위 선택 — 더블탭(문장) · 트리플탭(문단) escalation.
     *
     * [pointPageLocal] 이 가리키는 글자가 속한 [unit] 범위(문장 / 문단, `Word` 는
     * `SelectWordAt` 어휘와 결과 동등)의 경계를 산출해 selection 을 그 범위로 설정합니다.
     * 그 지점에 [unit] 범위가 없으면(공백 · 구두점 · 빈 문단 · 글자 box 밖) cursor 만 그
     * 지점에 배치하고 selection 은 collapse 됩니다.
     *
     * [pageId] + page-local EMU 만 싣습니다 (화면 좌표 → page-local 변환은 presentation
     * 어댑터 책임).
     *
     * editor Spec §24.10 / §24.1(단어 공용 게이트), ADR-0116.
     *
     * @property pageId 히트 테스트 대상 [PageId].
     * @property pointPageLocal 히트 지점의 page-local EMU 좌표.
     * @property unit 산출할 범위 단위.
     * @property basis 지점을 해석할 문서 — 조작 때 화면에 그려져 있던 문서. `null` 이면 지금 문서([LayoutBasis]).
     */
    data class SelectTextUnitAt(
        val pageId: PageId,
        val pointPageLocal: PointEMU,
        val unit: TextSelectionUnit,
        val basis: LayoutBasis? = null
    ) : EditorCommand

    /**
     * selection 의 anchor / focus 역할을 정렬 — 잡은 끝을 focus 로 만든다.
     *
     * 핸들 드래그가 "잡은 끝을 계속 움직인다"를 표현하려면 `ExtendSelection` 이 옮기는
     * focus 가 잡은 끝과 같아야 한다. [edge] 가 가리키는 Document 순서 끝(정렬 결과 —
     * `orderSelectionByDocumentPosition`)이 이미 focus 면 아무 일도 하지 않고, 아니면
     * anchor 와 focus 를 맞바꾼다 — 각 `Cursor` 인스턴스(affinity 포함)를 그대로 교환할
     * 뿐 재계산하지 않는다.
     *
     * Document 는 변경되지 않는다. cursor 는 새 focus 위치로 갱신된다.
     *
     * **NoOp 갈래**: selection 이 collapsed 이면(교환할 두 끝이 없음)
     * `"AlignSelectionFocus selection collapsed"`, [edge] 가 가리키는 끝이 이미 focus 이면
     * `"AlignSelectionFocus already focus"` 사유의 [ExecutionOutcome.NoOp] 을 반환하고
     * selection / cursor 를 입력 그대로 보존한다.
     *
     * Undo 에 기록되지 않는다(selection 만 변경, Document 무변동).
     *
     * editor Spec §24.9.
     *
     * @property edge 잡은 끝의 Document 순서 위치(시작 / 끝).
     */
    data class AlignSelectionFocus(val edge: SelectionEdge) : EditorCommand

    /**
     * selection 을 Document 순서 시작점(`PageTextSelection.anchorPoint` — 전체 선택과 같은
     * 기준점)으로 collapse 하고 cursor 도 그 지점에 둔다 — Document 무변동.
     *
     * element 선택 전이·InputMode 전환 시 활성 텍스트 selection 을 걷어내는 chrome 발 소거
     * 트리거의 단일 진입점입니다.
     *
     * editor Spec §24.5.
     */
    data object CollapseSelection : EditorCommand

    /**
     * 현재 selection 범위 삭제 — Document 갱신 + reflow.
     *
     * collapsed selection 이면 no-op. anchor / focus 를 Document 순서로 정렬한 뒤 그 범위의
     * 텍스트를 삭제하고, 커서는 범위 시작 위치(= 접합점)로 이동해 collapse 됩니다. 선택이
     * 여러 흐름(PermanentPage)에 걸쳐 있으면 흐름별 구간으로 나뉘어 각자 독립적으로
     * 지워지고, 흐름끼리는 잇지 않고 페이지 구조를 그대로 보존합니다.
     *
     * 비-collapsed selection 위 [InsertText] / [DeleteBackward] / [DeleteForward] /
     * [InsertParagraphBreak] dispatch 시 `execute` 의 공통 프롤로그가 본 명령과 동등한 삭제를
     * 먼저 수행한 뒤 본 동작을 잇습니다 (editor Spec §4.1.4 · §4.2.4).
     *
     * editor Spec §4.2.4.
     */
    data object DeleteSelection : EditorCommand

    /**
     * 전체 선택 — 무인자.
     *
     * 선택이 텍스트를 걸친 시각 페이지가 2장 이상이면 대상은 그 전 구간(첫 걸친 페이지의
     * 시작 ~ 마지막 걸친 페이지의 끝, 흐름 무관)이고, 그렇지 않으면(collapsed 포함) 선택
     * 시작점(collapsed 면 커서)의 표시 페이지 텍스트 전체입니다. 성공 시 selection 은 그
     * 범위(문단 break 는 범위 밖)로 설정되고 커서는 범위 끝(focus)에 놓입니다. 대상 범위에
     * 선택할 텍스트가 없거나 이미 전부 선택돼 있으면 no-op(document / cursor / selection 모두
     * 입력 그대로 보존).
     *
     * editor Spec §24.8.
     */
    data object SelectPageText : EditorCommand

    /**
     * overlay 추가 — EphemeralPage 격상 트리거 가능.
     *
     * [target] 이 가리키는 Page 에 [element] 를 추가합니다. 대상이 EphemeralPage 라면
     * PermanentPage 로의 격상 atomic transaction 이 발생하며 PageId 가 승계됩니다 (I-FP3).
     * 결과는 [OverlayAddResult] 로 [EditorResult.outcome] 안에서 전달됩니다.
     *
     * [target] 이 가리키는 Page 가 Document 안에 없으면(dangling) 도메인 안 폴백
     * 사다리(`resolveOverlayFallbackPage`)가 대체 [PermanentPage] 를 찾아 결과를 보존
     * 귀속합니다 — 사용자 입력을 무음 폐기하지 않습니다.
     *
     * @see <a href="/Specs/editor/docunote-editor-spec">editor Spec §5</a>
     * @property target overlay 추가 대상의 산출 권위 ([Target] 참조).
     * @property element 추가할 [PageElement] (StrokeElement / ShapeElement / ImageElement).
     */
    data class AddOverlay(val target: Target, val element: PageElement) : EditorCommand {
        /**
         * overlay 추가 대상의 산출 권위.
         *
         * - [Page] — 공급형: 명령 인자 권위. 호출자가 산출 책임을 진다 (손글씨·도형이 그려진
         *   밴드의 ownerPageId, 이미지는 배치 모드에서 사용자가 누른 페이지). Document 안에
         *   없으면(dangling) 도메인 폴백 사다리가 발동한다.
         *
         * 갈래가 하나지만 sealed 로 둔다 — 대상 산출 권위가 타입으로 드러나고, 산출 방식이 다른
         * 갈래가 생기면 [EditorEngineImpl][com.starpiece.docunote.domain.editor.EditorEngineImpl]
         * 의 대상 분기가 컴파일 오류로 처분을 요구한다(ADR-0165).
         */
        sealed interface Target {
            /** 공급형 — 명령 인자로 넘어온 [pageId] 가 권위. */
            data class Page(val pageId: PageId) : Target
        }
    }

    /**
     * overlay 제거 — 격상 트리거 0 ([AddOverlay] 비대칭 자식).
     *
     * [pageId] 의 PermanentPage 의 `overlays` 안에서 [elementId] 와 일치하는 단일 element 를
     * 제거합니다. EphemeralPage 가 대상이거나 elementId 가 존재하지 않으면 NoOp 로 처리되며
     * Document 는 무변동입니다.
     *
     * **격상 트리거 0** — Editor spec §5.4:
     * [AddOverlay] 와 비대칭적으로 본 command 는 EphemeralPage → PermanentPage 격상 트리거를
     * 갖지 않습니다. 제거는 단일 effect 이며 PermanentPage 단방향 모델에서 자연 정합입니다.
     *
     * **outcome** — `EditorResult.outcome`:
     * - [ExecutionOutcome.Success] — 정상 제거 path (mutation 발생).
     * - [ExecutionOutcome.NoOp] — Page not found / EphemeralPage 입력 (I-EP1 자명 만족) /
     *   Element not found 케이스. AddOverlay 가 [OverlayAddResult] sealed wrapper 를 사용하는
     *   것과 비대칭 — RemoveOverlay 는 격상 무관 + 단일 effect 로 신규 sealed wrapper 신설 0
     *   (YAGNI).
     *
     * **invariant**:
     * - I-EP1 (EphemeralPage.overlays.isEmpty) — EphemeralPage 입력 시 NoOp, overlays 변동 0.
     * - I-P3 (PermanentPage.overlays 안 ElementId 유일) — 단일 elementId 제거, 중복 발생 0.
     * - I-D5 (ephemeralPageIds 중복 0) — overlays 영역만 변경, 무관.
     *
     * **dispatch 정책**: Handwriting Eraser / Image delete / Shape delete 의 3 ViewModel 모두
     * 본 command 의 dispatch 단일 path 로 정합 — `setDocument` 직접 우회 path 는 SSoT 위반
     * (Undo / Redo / snapshot / autoSave 통합 손실).
     *
     * @property pageId 제거 대상 PermanentPage 의 [PageId]. EphemeralPage 입력은 NoOp.
     * @property elementId 제거 대상 element 의 [ElementId].
     * @see <a href="/Specs/editor/docunote-editor-spec">Editor spec §5.4</a>
     */
    data class RemoveOverlay(val pageId: PageId, val elementId: ElementId) : EditorCommand

    /**
     * overlay 교체 — 격상 트리거 0 ([RemoveOverlay] 대칭 자식).
     *
     * [pageId] 의 PermanentPage 의 `overlays` 안에서 [element] 의 `id` 와 일치하는 단일 element 를
     * 완성된 새 [element] 로 copy-on-write swap 합니다 (id 보존). EphemeralPage 가 대상이거나
     * 일치하는 element 가 존재하지 않으면 NoOp 로 처리되며 Document 는 무변동입니다.
     *
     * **격상 트리거 0**:
     * [RemoveOverlay] 와 대칭적으로 본 command 는 EphemeralPage → PermanentPage 격상 트리거를
     * 갖지 않습니다. 기존 overlay 의 속성 변경이며 PermanentPage 단방향 모델에서 자연 정합입니다.
     *
     * [RemoveOverlay] 가 **식별자** (elementId) 로 제거하는 것과 대칭으로, 본 command 는 **완성
     * element** 로 교체합니다 (remove = 식별자, replace = 완성 element). element 좌표 산술 (이동
     * offset / 리사이즈 종횡비 / 회전 역보정 / Shape geometry 정점 재계산 / style 교체) 은
     * Presentation·Application Layer 의 책임이며, Editor (Domain Layer) 는 element 의 좌표를
     * 해석하지 않습니다 — 호출자가 산출한 element 를 id 매칭으로 그대로 swap 할 뿐입니다 (도메인
     * 순수성).
     *
     * **outcome** — `EditorResult.outcome`:
     * - [ExecutionOutcome.Success] — 정상 교체 path (mutation 발생).
     * - [ExecutionOutcome.NoOp] — Page not found / EphemeralPage 입력 (I-EP1 자명 만족) /
     *   Element not found 케이스. RemoveOverlay 와 동형으로 신규 sealed wrapper 신설 0 (YAGNI).
     *
     * **reflow 0**: overlays 교체는 텍스트 흐름과 무관하므로 LayoutEngine reflow 호출이
     * 불필요하며, cursor / selection 은 그대로 보존됩니다.
     *
     * **invariant**:
     * - I-EP1 (EphemeralPage.overlays.isEmpty) — EphemeralPage 입력 시 NoOp, overlays 변동 0.
     * - I-P3 (PermanentPage.overlays 안 ElementId 유일) — 단일 id swap (id 보존), 중복 발생 0.
     * - I-D5 (ephemeralPageIds 중복 0) — overlays 영역만 변경, 무관.
     *
     * **dispatch 정책**: Image / Shape 의 이동 / 리사이즈 / 회전 / 스타일 변경의 ViewModel
     * 들은 완성 element 산출 후 본 command 의 dispatch 단일 path 로 정합 —
     * `setDocument` 직접 우회 path 는 SSoT 위반 (Undo / Redo / snapshot / autoSave 통합 손실).
     *
     * @property pageId 교체 대상 PermanentPage 의 [PageId]. EphemeralPage 입력은 NoOp.
     * @property element 교체할 완성된 [PageElement]. `element.id` 로 기존 element 를 식별합니다.
     * @see <a href="/Specs/editor/docunote-editor-spec">Editor spec §5.5</a>
     */
    data class ReplaceOverlay(val pageId: PageId, val element: PageElement) : EditorCommand

    /**
     * overlay 재귀속(relocate) — element 를 [fromPageId] PermanentPage 에서 [toPageId] Page 로 옮김.
     *
     * [fromPageId] PermanentPage 의 `overlays` 에서 [element] 의 `id` 일치 element 를 제거하고,
     * [toPageId] Page 의 `overlays` 에 [element] 를 추가하는 **단일 원자 transaction** 입니다.
     * [ReplaceOverlay] 가 owner page 를 가로지르지 못하는(대상 page 에 id 부재 시 NoOp) 제약을
     * 보완하여 cross-page element 이동을 단일 dispatch·단일 Undo entry 로 commit 합니다.
     *
     * # 왜 원자 command 인가 (element-부재 중간상태 원천 제거)
     *
     * [RemoveOverlay] + [AddOverlay] 2회 dispatch 조합은 첫 remove 후 element 가 문서에서 부재한
     * 중간상태를 노출하여, 선택 핸들 재정합 관찰자가 그 시점에 element 부재를 관측하고 선택을 해제하는
     * hazard 를 유발합니다. 본 command 는 remove→add 를 단일 execute transaction 안에서 수행하여
     * 중간 emit 을 원천 제거하고, 한 제스처 = 한 Undo entry 계약을 same-page [ReplaceOverlay] 와
     * 대칭으로 보존합니다.
     *
     * # element 좌표는 호출자 책임
     *
     * [element] 의 **effective 위치**(base geometry + [com.starpiece.docunote.domain.layout.model.ElementTransform])
     * 가 [toPageId] page-local 로 정합하며, cross-page 변위는 transform.offset 에 담깁니다 (base geometry /
     * vertices 는 rebase 하지 않습니다). Editor(Domain Layer)는 좌표를 해석하지 않고 id 매칭으로 이동만
     * 수행합니다(도메인 순수성 — geometry 모델·직렬화 무변경).
     *
     * # 대상 page 분기
     *
     * - [toPageId] 가 [com.starpiece.docunote.domain.document.model.PermanentPage] → `overlays`
     *   단순 append (격상 트리거 0), outcome [ExecutionOutcome.Success].
     * - [toPageId] 가 [com.starpiece.docunote.domain.document.model.EphemeralPage] → 격상 트리거
     *   발동([AddOverlay] 대칭, I-EP1 보존), outcome [ExecutionOutcome.OverlayAdded].
     *
     * **outcome** — `EditorResult.outcome`:
     * - 정상 relocate — [ExecutionOutcome.Success] (PermanentPage 대상) /
     *   [ExecutionOutcome.OverlayAdded] (EphemeralPage 격상 대상).
     * - [ExecutionOutcome.NoOp] — [fromPageId] not found / EphemeralPage / id 부재, 또는 [toPageId]
     *   not found (mutation 0, Document 무변동).
     *
     * **invariant**:
     * - I-EP1 (EphemeralPage.overlays.isEmpty) — source EphemeralPage 입력 시 NoOp; target
     *   EphemeralPage 는 격상으로 정합.
     * - I-P3 (PermanentPage.overlays 안 ElementId 유일) — 단일 remove + 단일 add (id 보존).
     *
     * @property fromPageId 제거 대상 source PermanentPage 의 [PageId]. PermanentPage 가 아니거나
     *           id 부재 시 NoOp.
     * @property toPageId 추가 대상 target Page 의 [PageId]. not found 시 NoOp.
     * @property element 재귀속할 완성된 [PageElement] (effective 위치 = base geometry +
     *           [com.starpiece.docunote.domain.layout.model.ElementTransform] 가 [toPageId] page-local 로
     *           정합; cross-page 변위는 transform.offset 에 담기고 base geometry 는 rebase 하지 않음).
     */
    data class RelocateOverlay(
        val fromPageId: PageId,
        val toPageId: PageId,
        val element: PageElement
    ) : EditorCommand

    /**
     * overlay 묶음 추가 — [elements] 를 주어진 순서대로 [target] 페이지 `overlays` 끝에 넣는다 ([AddOverlay] 의 다건판).
     *
     * 올가미 묶음 붙여넣기처럼 여러 element 를 한 번에 넣을 때 쓴다 — 한 번의 실행이라 Undo 항목이 하나이고 중간 문서가
     * emit 되지 않는다. 대상 페이지 처분은 [AddOverlay] 와 같다: EphemeralPage 면 한 번 격상해 묶음 전체를 넣고
     * (PageId 승계 — I-FP3), dangling 이면 같은 폴백 사다리로 한 페이지에 귀속한다.
     *
     * **전부 아니면 무** — [elements] 가 비었거나, 같은 id 가 둘 있거나, id 하나라도 이미 문서에 있으면(I-D6 문서 전역
     * 유일) [ExecutionOutcome.NoOp] 이고 Document 는 무변동이다.
     *
     * **outcome** — [AddOverlay] 와 같은 [ExecutionOutcome.OverlayAdded]([OverlayAddResult] 3갈래).
     *
     * @property target 추가 대상의 산출 권위 ([AddOverlay.Target] 재사용).
     * @property elements 넣을 완성 element 목록 — 이 순서가 같은 겹침 층 안 순서가 된다.
     * @see <a href="/Specs/editor/docunote-editor-spec">editor Spec §5</a>
     */
    data class AddOverlays(val target: AddOverlay.Target, val elements: List<PageElement>) : EditorCommand

    /**
     * overlay 묶음 제거 — [pageId] PermanentPage 의 `overlays` 에서 [elementIds] 전부를 뺀다 ([RemoveOverlay] 의 다건판).
     *
     * 올가미 묶음 삭제 · 잘라내기에서 쓴다. **전부 아니면 무** — [elementIds] 가 비었거나, 하나라도 그 페이지에 없거나,
     * 대상이 EphemeralPage · 부재면 [ExecutionOutcome.NoOp](Document 무변동). 격상 트리거 0.
     *
     * @property pageId 제거 대상 PermanentPage.
     * @property elementIds 뺄 element id 집합.
     */
    data class RemoveOverlays(val pageId: PageId, val elementIds: Set<ElementId>) : EditorCommand

    /**
     * overlay 묶음 교체 — [pageId] PermanentPage 에서 id 가 같은 element 를 **제자리**(리스트 위치 보존) 교체한다
     * ([ReplaceOverlay] 의 다건판 — 같은 페이지 안 묶음 이동).
     *
     * 좌표는 해석하지 않는다(완성 element 를 받는다 — [ReplaceOverlay] 와 같은 도메인 순수성). **전부 아니면 무** —
     * [elements] 가 비었거나, 같은 id 가 둘 있거나, 하나라도 그 페이지에 없거나, 대상이 EphemeralPage · 부재면
     * [ExecutionOutcome.NoOp]. 격상 트리거 0.
     *
     * @property pageId 교체 대상 PermanentPage.
     * @property elements 교체할 완성 element 목록 (`id` 로 기존 element 를 찾는다).
     */
    data class ReplaceOverlays(val pageId: PageId, val elements: List<PageElement>) : EditorCommand

    /**
     * overlay 묶음 재귀속 — [fromPageId] PermanentPage 에서 [elements] 의 id 를 빼고 [toPageId] 페이지 `overlays` 끝에
     * [elements] 를 이 순서대로 넣는 단일 원자 transaction ([RelocateOverlay] 의 다건판 — 묶음의 페이지 전환 이동).
     *
     * 대상 처분은 [RelocateOverlay] 와 같다: [toPageId] 가 PermanentPage 면 append([ExecutionOutcome.Success]),
     * EphemeralPage 면 한 번 격상해 묶음 전체를 넣는다([ExecutionOutcome.OverlayAdded] — 격상이 실패하면 원천에서도 빼지
     * 않은 채 [OverlayAddResult.PromotionFailed]). 좌표는 해석하지 않는다 —
     * [elements] 의 effective 위치가 [toPageId] page-local 로 정합해 있어야 한다.
     *
     * **전부 아니면 무** — [elements] 가 비었거나, 같은 id 가 둘 있거나, [fromPageId] 가 그 id 를 하나라도 갖지 않거나
     * (PermanentPage 아님 포함), [toPageId] 가 없거나, 둘이 같으면 [ExecutionOutcome.NoOp](Document 무변동).
     *
     * @property fromPageId 원천 PermanentPage.
     * @property toPageId 대상 페이지.
     * @property elements 재귀속할 완성 element 목록.
     */
    data class RelocateOverlays(
        val fromPageId: PageId,
        val toPageId: PageId,
        val elements: List<PageElement>
    ) : EditorCommand

    /**
     * overlay 순서 조정 — 겹침 층 안에서 element 하나를 [reorder] 만큼 옮긴다.
     *
     * [pageId] 의 PermanentPage 의 `overlays` 에서 [elementId] 를 [reorder]
     * ([com.starpiece.docunote.domain.document.OverlayReorder]) 로 옮긴 결과를
     * `overlays.reordered(elementId, reorder)`(`domain/document/OverlayReorder.kt`)로 구한다.
     * 대상의 겹침 층([com.starpiece.docunote.domain.document.model.StackingTier])은 바뀌지
     * 않는다 — 이동은 같은 겹침 층을 공유하는 이웃 범위로 한정된다.
     *
     * **이웃은 execute 시점 문서에서 해상된다** — 이 명령은 대상 id 와 연산만 싣는 의미 연산이고,
     * 이웃 스냅샷은 싣지 않는다.
     *
     * **outcome** — `EditorResult.outcome`:
     * - [ExecutionOutcome.Success] — 정상 이동 path (mutation 발생). `flow` / `pageSettings`
     *   는 인스턴스 보존, cursor / selection 은 전달값 그대로 보존.
     * - [ExecutionOutcome.NoOp] — Page not found / EphemeralPage 입력 (I-EP1 자명 만족) /
     *   `overlays.reordered(...)` 가 `null`(대상 부재 또는 이웃 부분열의 끝에 있어 그
     *   방향으로 더 옮길 곳이 없음) 인 경우. [ReplaceOverlay] 와 동형으로 신규 sealed
     *   wrapper 신설 0 (YAGNI).
     *
     * **reflow 0**: overlays 순서 조정은 텍스트 흐름과 무관하므로 LayoutEngine reflow 호출이
     * 불필요하며, cursor / selection 은 그대로 보존됩니다.
     *
     * **격상 0**: 대상은 이미 overlays 를 가진 PermanentPage 뿐이라 EphemeralPage 격상 트리거가
     * 없다 — [AddOverlay] / [RelocateOverlay] 의 EphemeralPage 대상 격상 갈래와 달리 outcome 은
     * [ExecutionOutcome.OverlayAdded] 가 되지 않는다.
     *
     * **Undo**: Success 1회 = Undo entry 1개. debounce buffer 대상이 아니다 — 같은 대상에 연속
     * dispatch 해도 명령마다 별도 entry 로 쌓인다. NoOp 은 entry 를 만들지 않는다.
     *
     * **invariant**:
     * - I-EP1 (EphemeralPage.overlays.isEmpty) — EphemeralPage 입력 시 NoOp, overlays 변동 0.
     * - I-P3 (PermanentPage.overlays 안 ElementId 유일) — 원소 재배열만 수행, 추가/제거 0.
     *
     * @property pageId 조정 대상 PermanentPage 의 [PageId]. EphemeralPage 입력은 NoOp.
     * @property elementId 이동 대상 element 의 [ElementId].
     * @property reorder 적용할 순서 연산.
     */
    data class ReorderOverlay(
        val pageId: PageId,
        val elementId: ElementId,
        val reorder: OverlayReorder
    ) : EditorCommand

    /**
     * 새 페이지 추가 — anchor 페이지 다음 위치에 빈 PermanentPage 삽입.
     *
     * [anchorPageId] 가 가리키는 PermanentPage 의 다음 위치에 빈 PermanentPage 가 삽입됩니다.
     * EphemeralPage 가 anchor 인 경우 anchor 의 부모 PermanentPage 다음 위치에 삽입됩니다
     * (Editor spec §5.4).
     *
     * @property anchorPageId 새 PermanentPage 가 삽입될 anchor [PageId].
     */
    data class InsertNewPageAfter(val anchorPageId: PageId) : EditorCommand

    /**
     * 페이지 삭제 — [pageId] 페이지를 파괴적으로 삭제 (참고: editor Spec §8.7).
     *
     * 대상은 호출자가 정한다 — 편집 화면은 사이드바가 하이라이트하는 페이지를 싣는다(참고:
     * editor Spec §8.7.1). 커서 · selection 은 대상 해상에 쓰이지 않는다. [pageId] 가 문서에 없으면
     * [ExecutionOutcome.NoOp] 이고, [pageId] 를 그대로 대상으로 삼는다 —
     * [com.starpiece.docunote.domain.document.findOwningPermanentPage] 로의 owner 정규화 폴백은
     * 없다(EphemeralPage 면 그 밴드 자체가 대상). 대상 타입에 따라 거동이 갈린다:
     *
     * - 대상이 [com.starpiece.docunote.domain.document.model.PermanentPage] 이고 자식
     *   [com.starpiece.docunote.domain.document.model.EphemeralPage] 를 보유하면, 첫 자식을
     *   [com.starpiece.docunote.domain.layout.LayoutEngine.promote] 로 격상시켜 승계한 뒤 (자식이 없어진) 원 페이지를 제거한다
     *   (자식 동반 소멸이 아니라 자식 승계).
     * - 대상이 무자식 [com.starpiece.docunote.domain.document.model.PermanentPage] 이면 그
     *   페이지만 단순 제거한다.
     * - 대상이 [com.starpiece.docunote.domain.document.model.EphemeralPage] 이면, promotion
     *   없이 그 페이지가 표시하던 owner flow 의 범위를 삭제하고 표준 reflow 로 나머지 체인을
     *   재접합한다 — 그 범위의 텍스트는 영구 삭제된다 (Undo 로만 복원).
     * - Document 의 유일 남은 page 를 대상으로 하면 [ExecutionOutcome.NoOp] (삭제 시 Document
     *   가 완전히 비게 되므로 차단 — [com.starpiece.docunote.domain.document.canDeletePage]
     *   단일 정의).
     *
     * 삭제 뒤 커서는 지워지는 범위 밖이면 같은 글자 앞에 남고(격상 · 접합으로 문단 id 가 바뀌면
     * 재사상), 범위 안이면 삭제 자리로 옮겨진다 — selection 은 그 커서에서 collapsed.
     *
     * 실패 시 [EditorResult.outcome] 은 [ExecutionOutcome.DeletePageFailed]
     * (Document / cursor / selection 무변동).
     *
     * @property pageId 삭제할 페이지.
     * @see <a href="/Specs/editor/docunote-editor-spec">editor Spec §8.7</a>
     */
    data class DeletePage(val pageId: PageId) : EditorCommand

    /**
     * Undo — UndoStack 의 직전 snapshot 으로 rollback.
     *
     * 현재 [DocumentSnapshot] 을 RedoStack 에 push 하고, UndoStack 의 직전 snapshot 으로 document 와
     * cursor 를 복원하며, selection 은 그 cursor 에서 collapsed 로 돌립니다. UndoStack 이 비어 있으면
     * no-op.
     *
     * Editor spec §11: 본 command 는 UndoStack 에 새 snapshot 을 추가
     * 하지 않습니다.
     */
    data object Undo : EditorCommand

    /**
     * Redo — RedoStack 의 직전 snapshot 으로 forward.
     *
     * 현재 [DocumentSnapshot] 을 UndoStack 에 push 하고, RedoStack 의 직전 snapshot 으로 document 와
     * cursor 를 복원하며, selection 은 그 cursor 에서 collapsed 로 돌립니다. RedoStack 이 비어 있으면
     * no-op.
     *
     * Editor spec §11: 본 command 는 UndoStack 에 새 snapshot 을 추가
     * 하지 않습니다.
     */
    data object Redo : EditorCommand

    /**
     * PageSettings 적용 — 명시 [pageId] PermanentPage 의 [PageSettings] 갱신 + 단일 PermanentPage
     * reflow.
     *
     * editor Spec §11.1 의 single dispatch 진입점 정합. EditorViewModel 의 페이지 설정 적용
     * 헬퍼가 사이드바 하이라이트 페이지의 소유 PermanentPage 를 해상해 본 command 로
     * dispatch 합니다.
     *
     * **처리 (`Formatting.applyPageSettings`)**:
     * 1. [pageId] 의 [com.starpiece.docunote.domain.document.model.Page] 검색
     *    ([com.starpiece.docunote.domain.document.findPage]) — 미발견 시 [ExecutionOutcome.NoOp]
     *    + Document 무변동.
     * 2. 대상 Page 가 [com.starpiece.docunote.domain.document.model.EphemeralPage] 인 경우
     *    [ExecutionOutcome.NoOp] + Document 무변동 (
     *    PermanentPage 만 허용. EphemeralPage 의 pageSettings 는 부모 PermanentPage 사본 — I-EP2
     *    invariant 에 의해 자식 EphemeralPage 의 pageSettings 변경은 반드시 부모 PermanentPage
     *    PageId 입력으로만 수행 가능).
     * 3. 대상 [com.starpiece.docunote.domain.document.model.PermanentPage] 의 pageSettings 를
     *    [pageSettings] 로 교체 (immutable copy-on-write — flow / ephemeralPageIds 보존). overlays 는
     *    새 페이지 사각형 기준으로 [com.starpiece.docunote.domain.document.model.translatedIntoPage] 를
     *    적용한다 — 새 치수에서 페이지 밖에 놓이게 된 도형·이미지는 같은 명령 안에서 페이지 안으로
     *    평행 이동하고(되돌리면 용지와 위치가 함께 돌아온다), 손글씨와 이미 안에 있는 element 는 같은
     *    인스턴스로 남는다.
     * 4. [com.starpiece.docunote.domain.layout.LayoutEngine.applyTextFlowChange] 호출 —
     *    `changedPermanentPageIds = setOf(pageId)` (변경 PermanentPage 만
     *    reflow, 다른 PermanentPage 의 흐름 격리 — I-FP5 정합).
     * 5. cursor / selection 보존 — pageSettings 변경은 paragraph 식별자 / charOffset 자체에는
     *    영향 0 (LayoutEngine 의 reflow 가 caret 화면 좌표 매핑을 자동 갱신).
     *
     * **invariant**:
     * - I-FP5 (흐름 격리): 본 command 의 영향 범위는 [pageId] 의 PermanentPage 안 흐름 (자기
     *   TextFlow + 자식 EphemeralPage chain) 으로 한정. 다른 PermanentPage 영향 0.
     *
     * @property pageId 적용 대상 PermanentPage 의 [PageId]. EphemeralPage 입력은 NoOp 로 처리.
     * @property pageSettings 적용할 [PageSettings] (pageSize / margins).
     */
    data class ApplyPageSettings(
        val pageId: PageId,
        val pageSettings: PageSettings
    ) : EditorCommand

    /**
     * 명시 snapshot 으로 rollback — IME composing cancel path 의 단일 진입점.
     *
     * UndoStack / RedoStack 변동 0. 단순히 모델 / cursor / selection 을 [snapshot] 으로 복원
     * 합니다. IME composing 도중 ESC / focus loss 등으로 composing 이 취소되어야 하는 경우
     * ViewModel 이 직전 commit 시점의 [DocumentSnapshot] 을 보유하다 본 command 로 dispatch
     * 합니다.
     *
     * editor Spec §11.1: 본 command 는 UndoStack 에 새 snapshot 을 추가
     * 하지 않습니다.
     *
     * @property snapshot 복원 대상 [DocumentSnapshot].
     */
    data class RollbackToSnapshot(val snapshot: DocumentSnapshot) : EditorCommand
}
