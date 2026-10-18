package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.canDeletePage
import com.starpiece.docunote.domain.document.exception.DomainInvariantViolation
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.findParagraph
import com.starpiece.docunote.domain.document.findParentPermanentPage
import com.starpiece.docunote.domain.document.findRunAtOffset
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.document.validation.DocumentValidator
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.DeletePageFailureException
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.editor.SelectionFormat
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException

/**
 * 페이지 구조 실행부 — 새 페이지 삽입 · 페이지 삭제 (editor Spec §8.1 · §8.7).
 *
 * 페이지 삭제는 파괴 명령이라 atomic 이다 — 도중의 어떤 예외도 [ExecutionOutcome.DeletePageFailed] 로
 * 착지시키고 Document / cursor / selection 을 입력 그대로 보존한다.
 *
 * @property layoutEngine 호출 시점의 엔진 공급자 — 편집 엔진의 재바인딩을 따르도록 필드에 담지 않는다.
 * @property logger 삭제 대상 관측 채널.
 */
internal class PageStructureEditing(
    private val layoutEngine: () -> LayoutEngine,
    private val logger: Logger
) {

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
     * 쓰는 것과 같은 산식이다. production 진입점은 사이드바 하이라이트 페이지의 소유
     * [PermanentPage] 를 anchor 로 넘기므로(ADR-0233), 서식 원천 문단이 anchor 페이지와 다른
     * 흐름에 있을 수 있다(커서 · 선택이 하이라이트와 다른 장에 있을 때) — 그 경우에도 이 함수는
     * 위 산식대로 서식 원천을 정한다(삽입 위치와 무관).
     *
     * @see <a href="/Decisions/ADR-0031-커서식별자계약과소비시점재해석">ADR-0031</a>
     * @see <a href="/Decisions/ADR-0137-선택중새페이지첫문단서식원천은선택시작점">ADR-0137</a>
     */
    fun insertNewPageAfter(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        anchorPageId: PageId
    ): EditorResult {
        val anchorOwnerPermanentPage: PermanentPage = document.findParentPermanentPage(anchorPageId)
            ?: return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "insert-new-page-anchor-unresolvable(${anchorPageId.raw})"
            )

        val inheritedFormat = if (selection.isCollapsed) {
            document.findParagraph(cursor.paragraphId)?.findRunAtOffset(cursor.charOffset)?.format
        } else {
            SelectionFormat.insertionBase(document, selection)
        } ?: TextFormat.DOCUMENT_DEFAULT
        val newFirstParagraph = Paragraph(
            id = ParagraphId.generate(),
            format = ParagraphFormat(),
            runs = listOf(Run(RunId.generate(), "", inheritedFormat, formula = null))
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

        val reflowedDocument = layoutEngine().applyTextFlowChange(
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
     * - [PermanentPage] → [deletePagePermanent] ((b) 자식 승계 / 무자식 단순 제거).
     * - [EphemeralPage] → (c) promotion 없는 owner flow 범위 삭제.
     *
     * # 삭제 범위와 표시 슬라이스 (EphemeralPage 대상)
     *
     * [EphemeralPage] 대상 분기 [deletePageEphemeral] 이 삭제하는 범위는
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
    fun deletePage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId
    ): EditorResult {
        val displayPage = document.findPage(targetPageId)
            ?: return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "DeletePage target unresolvable"
            )

        if (!document.canDeletePage()) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "DeletePage last-page-guard"
            )
        }

        logger.debug(
            EDITOR_ENGINE_LOG_TAG,
            "deletePage target=${targetPageId.raw.take(8)} " +
                "type=${if (displayPage is PermanentPage) "permanent" else "ephemeral"} " +
                "collapsed=${selection.isCollapsed} pages=${document.pages.size}"
        )

        return try {
            when (displayPage) {
                is PermanentPage -> deletePagePermanent(document, cursor, displayPage)
                is EphemeralPage ->
                    deletePageEphemeral(document, cursor, selection, displayPage)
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
    private fun deletePagePermanent(
        document: Document,
        cursor: Cursor,
        target: PermanentPage
    ): EditorResult {
        val promotion = target.ephemeralPageIds.firstOrNull()?.let { firstChildId ->
            layoutEngine().promote(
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
     * [deletePagePermanent] 삭제 후 커서 배치.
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
     * 전례와 동형 — 새 페이지 첫 paragraph offset 0 관례).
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
     * [deletePage] 의 대상 페이지 미발견(`DeletePage target unresolvable`)과 **구분되는 고유 문자열**이다 — 계측
     * (ADR-0029 착지점)이 갈래를 판별할 수 있어야 한다.
     *
     * @throws DomainInvariantViolation 삭제 후 [DocumentValidator.validate] 위반 시.
     */
    private fun deletePageEphemeral(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: EphemeralPage
    ): EditorResult {
        val owner = document.findParentPermanentPage(target.id)
            ?: return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "DeletePage owner unresolvable (orphan EphemeralPage)"
            )

        val span = normalizeBandForDeletion(owner.flow.paragraphs, target.flowRange)
        val deletion = deleteFlowCharRange(owner.flow.paragraphs, span)

        val updatedOwner = owner.copied(flow = TextFlow(paragraphs = deletion.newParagraphs))
        val updatedDocument = document.replacingPage(owner.id, updatedOwner)

        val reflowedDocument = layoutEngine().applyTextFlowChange(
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
}
