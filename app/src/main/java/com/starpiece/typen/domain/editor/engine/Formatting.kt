package com.starpiece.typen.domain.editor.engine

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.FormulaLayoutFill
import com.starpiece.typen.document.FormulaTypesetter
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.EphemeralPage
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.LayoutEngine
import com.starpiece.typen.domain.editor.Cursor
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorResult
import com.starpiece.typen.domain.editor.ExecutionOutcome
import com.starpiece.typen.domain.editor.ParagraphFormatPatch
import com.starpiece.typen.domain.editor.ParagraphFormatTargets
import com.starpiece.typen.domain.editor.Selection
import com.starpiece.typen.domain.editor.TextFormatPatch
import com.starpiece.typen.domain.editor.orderSelectionEndpoints
import com.starpiece.typen.domain.editor.paragraphFormatTargets
import com.starpiece.typen.domain.editor.precedingTextSelection
import com.starpiece.typen.platform.logging.api.Logger
import com.starpiece.typen.document.layout.ElementPageTranslation

/**
 * 서식 실행부 — 선택 범위 문자 서식 · 커서 앞 N자 문자 서식 · 문단 서식 · 페이지 설정 (editor Spec
 * §4.3 · §8.6).
 *
 * 문단 Run 의 분할 · 서식 적용 · 인접 동일 서식 병합 산식은 [ParagraphRunEdits.applyTextFormat] 이
 * 맡는다. 여러 흐름(PermanentPage)에 걸친 선택은 흐름마다 독립 적용하고 한 번의 reflow 로 묶는다(흐름
 * 격리, ADR-0134 4항).
 *
 * @property layoutEngine 호출 시점의 엔진 공급자 — 편집 엔진의 재바인딩을 따르도록 필드에 담지 않는다.
 * @property formulaTypesetter 글자 크기 서식이 크기가 바뀐 수식을 명령 안에서 다시 조판하는 포트(ADR-0282).
 * @property logger 강등 관측 채널.
 * @property pageTranslation 용지 변경이 페이지 밖에 놓이게 된 도형 · 이미지를 페이지 안으로 들이는 연산.
 */
internal class Formatting(
    private val layoutEngine: () -> LayoutEngine,
    formulaTypesetter: FormulaTypesetter,
    private val logger: Logger,
    private val pageTranslation: ElementPageTranslation,
) {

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
     *   [com.starpiece.typen.document.model.Document.flowSegmentsBetween] 이 분해한 구간마다
     *   위와 같은 규칙을 독립적으로 적용하고, 영향받은 흐름 전체를 한 번의
     *   [LayoutEngine.applyTextFlowChange] 로 reflow 한다 — 흐름끼리는 잇지 않는다(흐름 격리,
     *   ADR-0134 4항).
     */
    fun applyTextFormat(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        patch: TextFormatPatch
    ): EditorResult {
        if (selection.isCollapsed) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "ApplyTextFormat with collapsed selection (cursor.format pending)"
            )
        }

        val orderedEndpoints = orderSelectionEndpoints(document, selection)
            ?: return degradeCursorUnresolvable(
                logger = logger,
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
            logger = logger,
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
                    retypesetResizedFormulas(
                        before = paragraph,
                        after = ParagraphRunEdits.applyTextFormat(paragraph, rangeStart, rangeEnd, patch)
                    )
                }
            }
            val updatedOwner = segment.owner.copied(flow = TextFlow(paragraphs = newParagraphs))
            updatedDocument = updatedDocument.replacingPage(segment.owner.id, updatedOwner)
            changedOwnerIds += segment.owner.id
            invalidatedParagraphIds += newParagraphs
                .filterIndexed { index, paragraph -> paragraph !== paragraphs[index] }
                .map { it.id }
        }

        val reflowedDocument = layoutEngine().applyTextFlowChange(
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
     * 서식 적용 전 [before] · 뒤 [after] 문단에서 글자 크기가 바뀐 수식 Run 만 새 크기로 다시 조판한 문단.
     *
     * 수식은 실제 크기로 조판하므로(크기가 무효 판정 키에 든다) 크기가 바뀐 수식의 저장 결과는 무효다. 레이아웃은 엔진을 부르지
     * 않으므로 이 명령 안에서 조판을 끝낸다 — 글자 크기 서식은 편집 명령이 엔진을 부르는 유일한 예외다(ADR-0282). 실패한
     * 수식은 결과 없음으로 남는다. 크기가 그대로인 수식(색 · 굵게 등만 바뀜)은 엔진을 부르지 않는다. 수식 Run 은 서식
     * 적용에서 id 를 유지하므로 id 로 전후를 맞춘다.
     */
    private fun retypesetResizedFormulas(before: Paragraph, after: Paragraph): Paragraph {
        if (after === before) return after
        val sizesBefore = before.runs.filter { it.isFormula }.associate { it.id to it.format.fontSize }
        if (sizesBefore.isEmpty()) return after
        return after.mapRuns { run ->
            val sizeBefore = sizesBefore[run.id]
            if (run.isFormula && sizeBefore != null && sizeBefore != run.format.fontSize) {
                formulaFill.retypeset(run)
            } else {
                run
            }
        }
    }

    /**
     * [EditorCommand.ApplyTextFormatToPrecedingText] — 커서 바로 앞 `length` 자에 `patch` 를 적용한다.
     *
     * 커서 앞 범위를 [precedingTextSelection] 으로 선택으로 만든 뒤 범위 서식 적용
     * [applyTextFormat] 을 그대로 쓰고, 결과의 커서 · 선택만 입력 그대로(collapsed)
     * 되돌린다 — 텍스트와 커서 위치는 바뀌지 않는다. 사전조건(선택 collapsed · 범위가 커서 문단 안)을
     * 어기면 `NoOp` 이다.
     */
    fun applyTextFormatToPrecedingText(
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
        return applyTextFormat(document, cursor, span, command.patch)
            .copy(cursor = cursor, selection = selection)
    }

    /**
     * spec §4.3.1 — cursor 또는 selection 의 owner paragraph 들에 [ParagraphFormatPatch] 적용.
     *
     * Run 분할 / 병합은 발생하지 않습니다 (paragraph-level 속성이므로 Run 영향 0).
     *
     * selection 이 collapsed 면 cursor 의 owner paragraph 1 개에만 적용한다. 비-collapsed 면
     * cursor 를 보지 않고 문단 서식 대상 범위([paragraphFormatTargets] — 툴바 문단 서식 표시와
     * 같은 정의: 흐름마다 시작 paragraph 부터 끝 paragraph 까지, 끝 char offset 이 0 이어도
     * 끝 paragraph 포함)에 흐름별로 독립 적용하고, 영향받은 흐름 전체를 한 번의
     * [LayoutEngine.applyTextFlowChange] 로 reflow 한다 — 흐름끼리는 잇지 않는다(흐름 격리,
     * ADR-0134 4항).
     */
    fun applyParagraphFormat(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        patch: ParagraphFormatPatch
    ): EditorResult {
        if (selection.isCollapsed) {
            val ownerLookup = document.findOwningPermanentPage(cursor.paragraphId)
                ?: return degradeCursorUnresolvable(
                    logger = logger,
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

            val updatedPermanentPage = ownerPermanentPage.copied(flow = TextFlow(paragraphs = newParagraphs))
            val updatedDocument = document.replacingPage(ownerPermanentPage.id, updatedPermanentPage)

            val reflowedDocument = layoutEngine().applyTextFlowChange(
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

        val targets = when (val resolved = paragraphFormatTargets(document, selection)) {
            is ParagraphFormatTargets.Resolved -> resolved.targets
            is ParagraphFormatTargets.Unresolved -> return degradeCursorUnresolvable(
                logger = logger,
                document = document,
                cursor = cursor,
                selection = selection,
                unresolvedParagraphId = resolved.paragraphId,
                commandName = "ApplyParagraphFormat"
            )
        }

        var updatedDocument = document
        val changedOwnerIds = mutableSetOf<PageId>()
        val invalidatedParagraphIds = mutableSetOf<ParagraphId>()
        for (target in targets) {
            val paragraphs = target.owner.flow.paragraphs
            val targetIds = paragraphs.slice(target.paraIndices)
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
            val updatedOwner = target.owner.copied(flow = TextFlow(paragraphs = newParagraphs))
            updatedDocument = updatedDocument.replacingPage(target.owner.id, updatedOwner)
            changedOwnerIds += target.owner.id
            invalidatedParagraphIds += targetIds
        }

        val reflowedDocument = layoutEngine().applyTextFlowChange(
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
     * [ParagraphFormat] 에 [ParagraphFormatPatch] 적용 — nullable field 만 교체.
     */
    private fun applyParagraphFormatPatch(
        format: ParagraphFormat,
        patch: ParagraphFormatPatch
    ): ParagraphFormat = format.copy(
        alignment = patch.alignment ?: format.alignment,
        leftIndent = patch.leftIndent.let { if (it == null) format.leftIndent else Emu(it) },
        rightIndent = patch.rightIndent.let { if (it == null) format.rightIndent else Emu(it) },
        firstLineIndent = patch.firstLineIndent.let { if (it == null) format.firstLineIndent else Emu(it) },
        lineSpacing = patch.lineSpacing ?: format.lineSpacing,
        spaceBefore = patch.spaceBefore.let { if (it == null) format.spaceBefore else Emu(it) },
        spaceAfter = patch.spaceAfter.let { if (it == null) format.spaceAfter else Emu(it) }
    )

    /**
     * Editor Spec §8.6 — [pageId] PermanentPage 의 [PageSettings] 갱신 + 단일 PermanentPage
     * reflow.
     *
     * # 알고리즘
     *
     * 1. [pageId] 의 [Page] 검색 ([com.starpiece.typen.document.model.Document.findPage]) — 미발견 시
     *    [ExecutionOutcome.NoOp] + Document 무변동.
     * 2. 대상 Page 가 [com.starpiece.typen.document.model.EphemeralPage] 인 경우
     *    [ExecutionOutcome.NoOp] + Document 무변동 (
     *    PermanentPage 만 허용).
     * 3. 대상 [PermanentPage] 의 pageSettings 를 [pageSettings] 로 교체 (immutable
     *    copy-on-write — flow / ephemeralPageIds 보존). overlays 는 새 페이지 사각형 기준으로
     *    [ElementPageTranslation.translatedIntoPage] 를 적용한다 — 새 치수에서 페이지 밖에 놓이게 된 도형·이미지는 같은 명령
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
    fun applyPageSettings(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        pageId: PageId,
        pageSettings: PageSettings
    ): EditorResult {
        val page: Page = document.findPage(pageId) ?: return noOpResult(
            document = document,
            cursor = cursor,
            selection = selection,
            reason = "page-not-found: ${pageId.raw}"
        )

        // PermanentPage 만 허용 (EphemeralPage 입력은 NoOp)
        if (page is EphemeralPage) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "ephemeral-page-input-not-supported: ${pageId.raw}"
            )
        }

        val targetPermanentPage = page as PermanentPage

        // 자기 pageSettings 교체 — immutable copy-on-write (flow / ephemeralPageIds 보존). 새 치수에서
        // 페이지 밖에 놓이게 된 도형·이미지는 페이지 안으로(손글씨 · 이미 안인 element 는 같은 인스턴스).
        val newPageRect = pageSettings.pageSize.toRectEMU()
        val placedOverlays = targetPermanentPage.overlays.map { pageTranslation.translatedIntoPage(it, newPageRect) }
        val overlays = if (placedOverlays.indices.all { placedOverlays[it] === targetPermanentPage.overlays[it] }) {
            targetPermanentPage.overlays
        } else {
            placedOverlays
        }
        val updatedPermanentPage = targetPermanentPage.copied(
            pageSettings = pageSettings,
            overlays = overlays
        )
        val updatedDocument = document.replacingPage(targetPermanentPage.id, updatedPermanentPage)

        // 변경 PermanentPage 만 reflow (다른 PermanentPage 영향 0 — I-FP5 정합).
        val reflowedDocument = layoutEngine().applyTextFlowChange(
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

    /** 크기가 바뀐 수식을 다시 조판하는 채움 — [formulaTypesetter] 로 조판한다. */
    private val formulaFill = FormulaLayoutFill.create(formulaTypesetter)
}
