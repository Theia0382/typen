package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.common.logging.identityHex
import com.starpiece.docunote.domain.document.findNextNonEmptyFlowPermanentPage
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findPreviousNonEmptyFlowPermanentPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.LayoutBasis
import com.starpiece.docunote.domain.editor.MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON
import com.starpiece.docunote.domain.editor.MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON
import com.starpiece.docunote.domain.editor.MoveDirection
import com.starpiece.docunote.domain.editor.MoveGranularity
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.VerticalDirection

/**
 * 커서 이동 · 선택 확장 실행부 — 좌표(탭) · 방향키(문자 · 시각 라인 · 행 끝 · 문단 끝 · 문서 끝) 단위
 * (editor Spec §23 · §6).
 *
 * # 식별자 기반 lookup
 *
 * 결과 [Cursor] 는 `paragraphId` · `charOffset` · `affinity` 만 갖고 페이지 정체를 보유하지 않는다 —
 * 표시 페이지가 필요한 소비자는 소비 시점에 `LayoutEngine.resolveCaretPosition` 의 `pageId` 를 권위
 * 응답으로 삼는다(ADR-0031 · ADR-0037). reflow · 격상 뒤에도 커서 · 선택은 paragraphId 만으로 안정
 * 추적된다.
 *
 * 흐름(PermanentPage) 경계를 넘는 선택은 clamp 없이 그대로 확장된다(참고: editor Spec §6.3,
 * ADR-0134) — focus 는 [resolveCursorTarget] 의 해상값을 그대로 싣고, anchor 의 paragraph 가 어느
 * PermanentPage 에도 없을 때만 [ExecutionOutcome.NoOp] 으로 강등한다.
 *
 * @property layoutEngine 호출 시점의 질의 엔진 공급자 — 히트 테스트 · 시각 라인 · 상하 이웃만 쓰는
 *   질의 소비자라 [TextGeometryQuery] 를 받는다. 편집 엔진의 재바인딩을 따르도록 필드에 담지 않는다.
 * @property logger 이동 결과 관측 채널.
 * @property selectionEditing 좌표 미해상 탭이 활성 선택을 접는 갈래의 착지 규약 소유자.
 */
internal class CursorNavigation(
    private val layoutEngine: () -> TextGeometryQuery,
    private val logger: Logger,
    private val selectionEditing: SelectionEditing
) {

    /**
     * spec §23.1 — cursor 이동 명령 본문.
     *
     * [target] 으로 cursor 를 이동시키고 selection 을 collapse. target 이 매핑 불가능한 경우
     * (예: empty Document / out-of-bounds 좌표) Document 는 무변동이고 [ExecutionOutcome.NoOp]
     * 를 반환하지만, cursor / selection 의 처분은 target 종류별로 갈린다 — [CursorTarget.Coordinate]
     * 가 미해상이고 [selection] 이 비-collapsed 면 그 selection 을 [SelectionEditing.collapseSelection] 에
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
    fun moveCursor(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: CursorTarget
    ): EditorResult {
        val resolved = resolveCursorTarget(document, cursor, target)
        if (resolved == null) {
            return if (target is CursorTarget.Coordinate && !selection.isCollapsed) {
                // 히트는 성립했으나 텍스트로 해상되지 않은 tap 이 활성 선택을 접는 갈래 — 착지
                // 규약은 SelectionEditing.collapseSelection 이 단독 소유한다(editor Spec §24.5). outcome
                // 만 이 갈래의 reason 으로 덮는다.
                selectionEditing.collapseSelection(document, cursor, selection)
                    .copy(outcome = ExecutionOutcome.NoOp(MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON))
            } else {
                noOpResult(
                    document = document,
                    cursor = cursor,
                    selection = Selection.collapsed(cursor),
                    reason = if (target is CursorTarget.Coordinate) {
                        MOVE_CURSOR_COORDINATE_UNRESOLVABLE_REASON
                    } else {
                        MOVE_CURSOR_TARGET_UNRESOLVABLE_REASON
                    }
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
     * [resolveCursorTarget] 을 [moveCursor] 와 공유하므로 focus 의 해상(흐름 경계 너머
     * 착지·`Direction(Up/Down, Line)` 의 수직 이웃 포함)과 결과 goal X 는 같은 target 의 커서
     * 이동과 같다 — 수직 이동이면 해상된 goal X 를 그대로 싣는다(ADR-0087).
     */
    fun extendSelection(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: CursorTarget
    ): EditorResult {
        val resolved = resolveCursorTarget(document, cursor, target) ?: return noOpResult(
            document = document,
            cursor = cursor,
            selection = selection,
            reason = "ExtendSelection target unresolvable"
        )
        val newFocus = resolved.cursor
        val tentativeSelection = Selection(anchor = selection.anchor, focus = newFocus)

        if (document.findOwningPermanentPage(selection.anchor.paragraphId) == null) {
            return degradeCursorUnresolvable(
                logger = logger,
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
            pointPageLocal = target.pointPageLocal,
            basis = target.basis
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
     * 위 미지원 케이스는 모두 null 반환 — [moveCursor] / [extendSelection] 가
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
        val location = layoutEngine().locateVisualLine(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
        if (location == null) {
            logger.debug(
                EDITOR_ENGINE_LOG_TAG,
                "LineMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                    "outcome=NoOp(visualLine=null) engine=${identityHex(layoutEngine())}"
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
            EDITOR_ENGINE_LOG_TAG,
            "LineMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                "to=(p=${newCursor.paragraphId.raw.take(8)},off=${newCursor.charOffset},aff=${newCursor.affinity}) " +
                "line=${location.lineIndex} engine=${identityHex(layoutEngine())}"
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
        val location = layoutEngine().locateVisualLine(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
        if (location == null) {
            logger.debug(
                EDITOR_ENGINE_LOG_TAG,
                "VerticalMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                    "outcome=NoOp(visualLine=null) engine=${identityHex(layoutEngine())}"
            )
            return null
        }
        val goalX = goalXInContent ?: location.xInContent
        val neighbor = layoutEngine().resolveVerticalNeighbor(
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
            EDITOR_ENGINE_LOG_TAG,
            "VerticalMove dir=$direction from=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset}) " +
                "to=(p=${newCursor.paragraphId.raw.take(8)},off=${newCursor.charOffset},aff=${newCursor.affinity}) " +
                "line=$landedLineIndex neighbor=${if (neighbor != null) "hit" else "null(clamp)"} " +
                "goalX=$goalX engine=${identityHex(layoutEngine())}"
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
     * [basis] 가 있으면 좌표를 그 문서(조작 때 화면에 그려져 있던 문서)의 레이아웃으로 해석한다 — 규칙은
     * [resolveTextHit] 하나(결과 문단의 글자가 지금 문서와 같을 때만 기준 해석, 아니면 지금 문서로 다시 해석).
     *
     * 결과·미스(Page 미발견 / 적중 게이트 밖(텍스트 extent 밖 여백) / EphemeralPage orphan /
     * 빈 슬라이스) 두 출구를 모두 `logger.debug` 로 채록한다(해석 문서 갈래 `basis=` 포함).
     */
    fun resolveCursorAtPoint(
        document: Document,
        pageId: PageId,
        pointPageLocal: PointEMU,
        basis: LayoutBasis? = null
    ): Cursor? {
        val resolution = resolveTextHit(layoutEngine(), document, basis, pageId, pointPageLocal)
        val hitResult = resolution.hit
        if (hitResult == null) {
            logger.debug(
                EDITOR_ENGINE_LOG_TAG,
                "CursorAtPoint page=${pageId.raw.take(8)} pt=(${pointPageLocal.x},${pointPageLocal.y}) " +
                    "to=null basis=${resolution.kind.name.lowercase()} engine=${identityHex(layoutEngine())}"
            )
            return null
        }
        val cursor = Cursor(
            paragraphId = hitResult.paragraphId,
            charOffset = hitResult.charOffset,
            affinity = hitResult.affinity
        )
        logger.debug(
            EDITOR_ENGINE_LOG_TAG,
            "CursorAtPoint page=${pageId.raw.take(8)} pt=(${pointPageLocal.x},${pointPageLocal.y}) " +
                "to=(p=${cursor.paragraphId.raw.take(8)},off=${cursor.charOffset},aff=${cursor.affinity}) " +
                "line=${hitResult.lineIndex} basis=${resolution.kind.name.lowercase()} engine=${identityHex(layoutEngine())}"
        )
        return cursor
    }
}
