package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.OverlayReorder
import com.starpiece.docunote.domain.document.findOwnerPageId
import com.starpiece.docunote.domain.document.findOwningPermanentPage
import com.starpiece.docunote.domain.document.findPage
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.EphemeralPage
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.reordered
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.editor.EditorResult
import com.starpiece.docunote.domain.editor.ExecutionOutcome
import com.starpiece.docunote.domain.editor.OverlayAddResult
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.exception.PromotionFailureException
import com.starpiece.docunote.domain.layout.model.PromotionResult

/**
 * overlay 실행부 — 추가 · 제거 · 교체 · 재배치 · 겹침 순서 (editor Spec §5 · §28), 그리고 그 다건판(묶음 추가 · 제거 ·
 * 교체 · 재귀속 — editor Spec §38). 다건판은 전부 아니면 무다 — 한 element 라도 조건을 어기면 Document 무변동 NoOp.
 *
 * # 격상 트리거 (I-FP3)
 *
 * EphemeralPage 위에 overlay(Stroke / Shape / Image)를 추가하거나 재배치하면 그 시점 [LayoutEngine] 의
 * 격상 atomic transaction 이 발동해 EphemeralPage 가 PermanentPage 로 교체되며 PageId 가 그대로
 * 승계된다(I-FP3). 격상 대상의 시작 경계가 paragraph 가운데를 가로지르면([LayoutEngine.promote] 의
 * Step 1) 그 paragraph 는 좌 / 우 두 ParagraphId 로 물리 split 되므로, cursor / selection 이 그
 * paragraph 를 가리키고 있었다면 [LayoutEngine.promote] 가 반환하는 `splitMappings` 로
 * [remapCursorAfterPromotion] 이 재매핑한다. split 대상이 아니었던 paragraph 는 인스턴스가 보존되어
 * 커서도 무변경으로 유효하다.
 *
 * 격상 transaction 이 invariant 위반(I-P3 ElementId 충돌 등)으로 실패하면 [PromotionFailureException]
 * 을 catch 해 Document 를 무변동으로 보존하고 [OverlayAddResult.PromotionFailed] outcome 으로 보고한다.
 * 제거 · 교체 · 겹침 순서는 격상 트리거가 없다(EphemeralPage 대상은 NoOp — I-EP1).
 *
 * @property layoutEngine 호출 시점의 엔진 공급자 — 편집 엔진의 재바인딩을 따르도록 필드에 담지 않는다.
 * @property logger stale 명령 인자 pageId 가 폴백 경로로 흡수될 때의 관측 채널.
 */
internal class OverlayEditing(
    private val layoutEngine: () -> LayoutEngine,
    private val logger: Logger
) {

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
    fun add(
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
                    ?: return noOpResult(
                        document = document,
                        cursor = cursor,
                        selection = selection,
                        reason = "add-overlay-target-unresolvable(${target.pageId.raw})"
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
     * [add] 의 폴백 사다리 — 명령 인자의 pageId 가 Document 안에 없을 때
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
                EDITOR_ENGINE_LOG_TAG,
                "AddOverlay target ${danglingPageId.raw} dangling — fallback to " +
                    "${fallback.id.raw} (byCursor=${byCursor != null})"
            )
        }
        return fallback
    }

    /**
     * Editor Spec §5.4 — [EditorCommand.RemoveOverlay] 본문 구체화.
     *
     * # 정책 — 격상 트리거 0 ([add] 비대칭)
     *
     * [add] 와 비대칭적으로 본 helper 는 EphemeralPage → PermanentPage 격상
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
     * 5. [replacingPage] 로 Document 갱신.
     * 6. cursor / selection 보존 — overlays 변경은 텍스트 흐름과 무관 (LayoutEngine reflow
     *    호출 불필요).
     *
     * # outcome
     *
     * 정상 path 는 [ExecutionOutcome.Success] (mutation 발생 — Undo 기록 판정
     * [mutatesForUndo] 가 자연 record). NoOp path 3종 (Page not found / EphemeralPage 입력 / Element not found) 은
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
    fun remove(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        targetElementId: ElementId
    ): EditorResult {
        return withOverlayPage(document, cursor, selection, targetPageId) { targetPermanentPage ->
            removeOverlayFromPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPermanentPage,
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
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "Element not found: ${targetElementId.raw}"
            )
        }
        val updatedOverlays = targetPermanentPage.overlays.filter { it.id != targetElementId }
        val updatedPermanentPage = targetPermanentPage.copied(overlays = updatedOverlays)
        val updatedDocument = document.replacingPage(targetPermanentPage.id, updatedPermanentPage)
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
     * # 정책 — 격상 트리거 0 ([remove] 대칭)
     *
     * [remove] 와 대칭적으로 본 helper 는 EphemeralPage → PermanentPage 격상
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
     * 정상 path 는 [ExecutionOutcome.Success] (mutation 발생 — Undo 기록 판정
     * [mutatesForUndo] 가 자연 record). NoOp path 3종 (Page not found / EphemeralPage 입력 / Element not found) 은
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
    fun replace(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        newElement: PageElement
    ): EditorResult {
        return withOverlayPage(document, cursor, selection, targetPageId) { targetPermanentPage ->
            replaceOverlayInPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPermanentPage,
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
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "Element not found: ${newElement.id.raw}"
            )
        }
        val updatedOverlays = targetPermanentPage.overlays.map {
            if (it.id == newElement.id) newElement else it
        }
        val updatedPermanentPage = targetPermanentPage.copied(overlays = updatedOverlays)
        val updatedDocument = document.replacingPage(targetPermanentPage.id, updatedPermanentPage)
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
    fun reorder(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        targetElementId: ElementId,
        reorder: OverlayReorder
    ): EditorResult {
        return withOverlayPage(document, cursor, selection, targetPageId) { targetPermanentPage ->
            reorderOverlayInPermanentPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetPermanentPage = targetPermanentPage,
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
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "Element not reorderable: ${targetElementId.raw} ($reorder)"
            )
        }
        val updatedPermanentPage = targetPermanentPage.copied(overlays = reorderedOverlays)
        val updatedDocument = document.replacingPage(targetPermanentPage.id, updatedPermanentPage)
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
     * [EditorCommand.RemoveOverlay] → [EditorCommand.AddOverlay] 2회 dispatch 조합은 첫 remove 후
     * element 부재 중간상태를 노출하여 선택 재정합 관찰자의 deselect hazard 를 유발합니다. 본 helper 는
     * remove→add 를 단일 [com.starpiece.docunote.domain.editor.EditorEngine.execute] transaction 안에서
     * 수행하므로 중간 emit 이 없고, single dispatch = single Undo entry 계약을 same-page
     * [EditorCommand.ReplaceOverlay] 와 대칭으로 보존합니다.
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
     *      ([EditorCommand.AddOverlay] 대칭, I-EP1 보존), [ExecutionOutcome.OverlayAdded]. 격상이 실패하면
     *      3 의 제거도 함께 버리고 입력 Document 그대로 [OverlayAddResult.PromotionFailed] 다.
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
     *   단일 add(target, id 보존). 유일 호출부(application 의 `ElementTransformController.finishTransform`)가
     *   ephemeralOwner != committedOwner 로 gate 하므로 from != to 가 보장된다.
     * - I-D5 (ephemeralPageIds 중복 0): overlays 영역만 변경, 무관.
     *
     * @see EditorCommand.RelocateOverlay
     */
    fun relocate(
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
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "Relocate source invalid (not owning PermanentPage): ${fromPageId.raw}"
            )
        }
        // target 존재 검증을 remove 전에 수행 — 존재하지 않으면 source 를 훼손하지 않는다.
        val targetPage: Page? = document.findPage(toPageId)
        if (targetPage == null) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "Relocate target page not found: ${toPageId.raw}"
            )
        }

        // 1) source 에서 element 제거 (copy-on-write).
        val sourceAfterRemove = fromPage.copied(overlays = fromPage.overlays.filter { it.id != element.id })
        val documentAfterRemove = document.replacingPage(fromPage.id, sourceAfterRemove)

        // 2) target 에 element 추가 (PermanentPage append / EphemeralPage 격상).
        return when (targetPage) {
            is PermanentPage -> {
                val targetAfterAdd = targetPage.copied(overlays = targetPage.overlays + element)
                val updatedDocument = documentAfterRemove.replacingPage(targetPage.id, targetAfterAdd)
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
                newOverlay = element,
                documentOnFailure = document
            )
        }
    }

    /**
     * [EditorCommand.AddOverlays] 본문 — [newOverlays] 를 순서대로 대상 페이지 끝에 넣는다(묶음 붙여넣기).
     *
     * 대상 해상 · 폴백 사다리 · 격상은 [add] 와 같다(EphemeralPage 는 한 번 격상 — [promoteEphemeralPage]). 다만 전부
     * 아니면 무다: [newOverlays] 가 비었거나, 목록 안에 같은 id 가 둘 있거나, 하나라도 이미 문서 어느 페이지에 있으면
     * (I-D6 — 문서 전역 유일) NoOp 이고 Document 는 무변동이다. 대상 해상보다 먼저 검사하므로 NoOp 은 폴백 관측을
     * 남기지 않는다.
     *
     * @see EditorCommand.AddOverlays
     */
    fun addAll(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        target: EditorCommand.AddOverlay.Target,
        newOverlays: List<PageElement>
    ): EditorResult {
        if (newOverlays.isEmpty() || !newOverlays.hasDistinctIds() ||
            newOverlays.any { document.findOwnerPageId(it.id) != null }
        ) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "add-overlays-invalid(count=${newOverlays.size})"
            )
        }
        val targetPage: Page = when (target) {
            is EditorCommand.AddOverlay.Target.Page ->
                document.findPage(target.pageId)
                    ?: resolveOverlayFallbackPage(
                        document = document,
                        cursor = cursor,
                        danglingPageId = target.pageId
                    )
                    ?: return noOpResult(
                        document = document,
                        cursor = cursor,
                        selection = selection,
                        reason = "add-overlays-target-unresolvable(${target.pageId.raw})"
                    )
        }
        return when (targetPage) {
            is PermanentPage -> EditorResult(
                document = document.replacingPage(
                    targetPage.id,
                    targetPage.copied(overlays = targetPage.overlays + newOverlays)
                ),
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.OverlayAdded(OverlayAddResult.AddedToPermanent)
            )
            is EphemeralPage -> promoteEphemeralPage(
                document = document,
                cursor = cursor,
                selection = selection,
                targetEphemeralPage = targetPage,
                newOverlay = null,
                appended = newOverlays
            )
        }
    }

    /**
     * [EditorCommand.RemoveOverlays] 본문 — [targetElementIds] 전부를 대상 PermanentPage 에서 뺀다(묶음 삭제 · 잘라내기).
     *
     * 페이지 해상은 [remove] 와 같다([withOverlayPage] — 부재 · EphemeralPage 는 NoOp). 집합이 비었거나 하나라도 그
     * 페이지에 없으면 NoOp(Document 무변동).
     *
     * @see EditorCommand.RemoveOverlays
     */
    fun removeAll(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        targetElementIds: Set<ElementId>
    ): EditorResult {
        return withOverlayPage(document, cursor, selection, targetPageId) { targetPermanentPage ->
            val ownedIds = targetPermanentPage.overlays.mapTo(HashSet()) { it.id }
            if (targetElementIds.isEmpty() || !ownedIds.containsAll(targetElementIds)) {
                noOpResult(
                    document = document,
                    cursor = cursor,
                    selection = selection,
                    reason = "remove-overlays-not-all-owned(count=${targetElementIds.size})"
                )
            } else {
                EditorResult(
                    document = document.replacingPage(
                        targetPermanentPage.id,
                        targetPermanentPage.copied(
                            overlays = targetPermanentPage.overlays.filter { it.id !in targetElementIds }
                        )
                    ),
                    cursor = cursor,
                    selection = selection,
                    outcome = ExecutionOutcome.Success
                )
            }
        }
    }

    /**
     * [EditorCommand.ReplaceOverlays] 본문 — id 가 같은 element 를 제자리 교체한다(같은 페이지 묶음 이동).
     *
     * 리스트 위치를 보존하므로 겹침 층 안 순서가 바뀌지 않는다. 페이지 해상은 [replace] 와 같다. 목록이 비었거나, 같은 id
     * 가 둘 있거나, 하나라도 그 페이지에 없으면 NoOp(Document 무변동).
     *
     * @see EditorCommand.ReplaceOverlays
     */
    fun replaceAll(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        newElements: List<PageElement>
    ): EditorResult {
        return withOverlayPage(document, cursor, selection, targetPageId) { targetPermanentPage ->
            val byId = newElements.associateBy { it.id }
            val ownedIds = targetPermanentPage.overlays.mapTo(HashSet()) { it.id }
            if (newElements.isEmpty() || byId.size != newElements.size || !ownedIds.containsAll(byId.keys)) {
                noOpResult(
                    document = document,
                    cursor = cursor,
                    selection = selection,
                    reason = "replace-overlays-not-all-owned(count=${newElements.size})"
                )
            } else {
                EditorResult(
                    document = document.replacingPage(
                        targetPermanentPage.id,
                        targetPermanentPage.copied(overlays = targetPermanentPage.overlays.map { byId[it.id] ?: it })
                    ),
                    cursor = cursor,
                    selection = selection,
                    outcome = ExecutionOutcome.Success
                )
            }
        }
    }

    /**
     * [EditorCommand.RelocateOverlays] 본문 — [elements] 를 [fromPageId] 에서 빼고 [toPageId] 끝에 순서대로 넣는 단일 원자
     * transaction(묶음의 페이지 전환 이동).
     *
     * 처리는 [relocate] 와 같다 — target 존재를 원천 수정 전에 검사하고, target 이 EphemeralPage 면 한 번 격상해 묶음
     * 전체를 넣는다(격상이 실패하면 원천 제거까지 버린 입력 Document 그대로 [OverlayAddResult.PromotionFailed]). 목록이 비었거나, 같은 id 가 둘 있거나, [fromPageId] 가 PermanentPage 가 아니거나 id 를 하나라도
     * 갖지 않거나, [toPageId] 가 없거나, 둘이 같으면 NoOp(Document 무변동). 좌표는 해석하지 않는다.
     *
     * @see EditorCommand.RelocateOverlays
     */
    fun relocateAll(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        fromPageId: PageId,
        toPageId: PageId,
        elements: List<PageElement>
    ): EditorResult {
        val movedIds = elements.mapTo(HashSet()) { it.id }
        val fromPage: Page? = document.findPage(fromPageId)
        if (elements.isEmpty() || movedIds.size != elements.size || fromPageId == toPageId ||
            fromPage !is PermanentPage || !fromPage.overlays.mapTo(HashSet()) { it.id }.containsAll(movedIds)
        ) {
            return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "relocate-overlays-source-invalid(${fromPageId.raw})"
            )
        }
        val targetPage: Page = document.findPage(toPageId)
            ?: return noOpResult(
                document = document,
                cursor = cursor,
                selection = selection,
                reason = "relocate-overlays-target-not-found(${toPageId.raw})"
            )

        val documentAfterRemove = document.replacingPage(
            fromPage.id,
            fromPage.copied(overlays = fromPage.overlays.filter { it.id !in movedIds })
        )
        return when (targetPage) {
            is PermanentPage -> EditorResult(
                document = documentAfterRemove.replacingPage(
                    targetPage.id,
                    targetPage.copied(overlays = targetPage.overlays + elements)
                ),
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.Success
            )
            is EphemeralPage -> promoteEphemeralPage(
                document = documentAfterRemove,
                cursor = cursor,
                selection = selection,
                targetEphemeralPage = targetPage,
                newOverlay = null,
                appended = elements,
                documentOnFailure = document
            )
        }
    }

    /** 목록 안 element id 가 서로 다른가 — 다건 명령의 I-P3 사전 검사. */
    private fun List<PageElement>.hasDistinctIds(): Boolean = mapTo(HashSet()) { it.id }.size == size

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
        val updatedPermanentPage = targetPermanentPage.copied(overlays = updatedOverlays)
        val updatedDocument = document.replacingPage(targetPermanentPage.id, updatedPermanentPage)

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
     * [documentOnFailure] + [OverlayAddResult.PromotionFailed] outcome 으로 보고. cursor / selection
     * 도 무변동. 부분 성공 상태는 atomic transaction 성격상 불가능 — 모든 stage 변경이 폐기됨.
     *
     * # cascading reflow
     *
     * [LayoutEngine.promote] 본문이 atomic transaction 의 마지막 step 으로 cascading reflow
     * (`applyTextFlowChange`) 를 직접 수행하므로 본 helper 에서 추가 reflow 호출 불필요.
     *
     * @param documentOnFailure 격상 실패 시 돌려줄 Document — 명령의 입력 Document. 재배치는 원천 제거를 마친 중간
     *   Document 를 [document] 로 넘기므로 이 값으로 원천 제거까지 버린다(추가는 [document] 와 같다).
     */
    private fun promoteEphemeralPageAndAddOverlay(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetEphemeralPage: EphemeralPage,
        newOverlay: PageElement,
        documentOnFailure: Document = document
    ): EditorResult = promoteEphemeralPage(
        document = document,
        cursor = cursor,
        selection = selection,
        targetEphemeralPage = targetEphemeralPage,
        newOverlay = newOverlay,
        appended = emptyList(),
        documentOnFailure = documentOnFailure
    )

    /**
     * 격상 transaction 공통부 — [LayoutEngine.promote] 로 [targetEphemeralPage] 를 격상하고(그 안에서 [newOverlay] 추가),
     * 격상된 PermanentPage 끝에 [appended] 를 순서대로 덧붙인 뒤 cursor / selection 을 재매핑한다.
     *
     * 단건 추가는 `newOverlay = element, appended = []`, 다건 추가는 `newOverlay = null, appended = elements` 로 부른다 —
     * 격상 본체([LayoutEngine.promote])의 overlay 인자는 nullable 하나라 다건은 순수 구조 격상 뒤 같은 transaction 안에서
     * 덧붙인다. EphemeralPage 의 overlays 는 늘 비어 있으므로(I-EP1) 두 형태의 결과 overlays 순서는 같다.
     * [PromotionFailureException] 이면 [documentOnFailure](명령의 입력 Document) · cursor · selection 그대로
     * [OverlayAddResult.PromotionFailed] — 재배치가 앞서 마친 원천 제거도 함께 버려 전부 아니면 무다.
     */
    private fun promoteEphemeralPage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetEphemeralPage: EphemeralPage,
        newOverlay: PageElement?,
        appended: List<PageElement>,
        documentOnFailure: Document = document
    ): EditorResult {
        val promotionResult: PromotionResult = try {
            layoutEngine().promote(
                document = document,
                ephemeralPageId = targetEphemeralPage.id,
                newOverlay = newOverlay
            )
        } catch (promotionFailure: PromotionFailureException) {
            return EditorResult(
                document = documentOnFailure,
                cursor = cursor,
                selection = selection,
                outcome = ExecutionOutcome.OverlayAdded(
                    OverlayAddResult.PromotionFailed(cause = promotionFailure)
                )
            )
        }
        val promotedDocument = if (appended.isEmpty()) {
            promotionResult.document
        } else {
            val promotedPage = promotionResult.document.findPage(targetEphemeralPage.id) as PermanentPage
            promotionResult.document.replacingPage(
                promotedPage.id,
                promotedPage.copied(overlays = promotedPage.overlays + appended)
            )
        }

        val remappedCursor = remapCursorAfterPromotion(
            cursor = cursor,
            splitMappings = promotionResult.splitMappings,
            document = promotedDocument
        )
        val remappedSelection = Selection(
            anchor = remapCursorAfterPromotion(
                cursor = selection.anchor,
                splitMappings = promotionResult.splitMappings,
                document = promotedDocument
            ),
            focus = remapCursorAfterPromotion(
                cursor = selection.focus,
                splitMappings = promotionResult.splitMappings,
                document = promotedDocument
            )
        )

        return EditorResult(
            document = promotedDocument,
            cursor = remappedCursor,
            selection = remappedSelection,
            outcome = ExecutionOutcome.OverlayAdded(
                OverlayAddResult.PromotedAndAdded(promotedPageId = targetEphemeralPage.id)
            )
        )
    }

    /**
     * 제거 · 교체 · 겹침 순서의 대상 페이지 해상 — [targetPageId] 의 [Page] 가 없으면
     * `NoOp("Page not found: <raw>")`, [EphemeralPage] 면 `NoOp("EphemeralPage has no overlays — I-EP1")`
     * (EphemeralPage 는 overlay 를 갖지 않는다 — invariant I-EP1), [PermanentPage] 면 [action] 의 결과다.
     * 세 명령 모두 격상 트리거가 없다.
     */
    private fun withOverlayPage(
        document: Document,
        cursor: Cursor,
        selection: Selection,
        targetPageId: PageId,
        action: (PermanentPage) -> EditorResult
    ): EditorResult = when (val targetPage = document.findPage(targetPageId)) {
        null -> noOpResult(
            document = document,
            cursor = cursor,
            selection = selection,
            reason = "Page not found: ${targetPageId.raw}"
        )
        is EphemeralPage -> noOpResult(
            document = document,
            cursor = cursor,
            selection = selection,
            reason = "EphemeralPage has no overlays — I-EP1"
        )
        is PermanentPage -> action(targetPage)
    }
}
