package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.displayBoundsEmu
import com.starpiece.docunote.domain.editor.RevealArea
import com.starpiece.docunote.domain.editor.RevealTarget
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.model.CursorAffinity
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.layers.RevealBandShape
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightBand
import com.starpiece.docunote.presentation.compose.screens.layers.revealBandShapes

/**
 * [RevealGeometry.resolution] — [resolveRevealGeometry] 가 어느 [RevealArea] 갈래·경로로
 * 기하를 해상했는지. `EditorCanvas` 는 이 값으로 붕괴 폴백 해상([TEXT_COLLAPSED_FALLBACK])만
 * 따로 채록해(`"reveal geometry fallback "`) 기하 미해상(`null` — `"reveal geometry unresolved "`)
 * 채록과 구별하고, 가드는 이 값으로 해상 경로를 단언한다.
 */
internal enum class RevealResolution {
    /** [RevealArea.Overlays] 갈래. */
    OVERLAY,

    /** [RevealArea.ParagraphSpan] 갈래 — 표시 fragment 를 정상 해상(비-붕괴). */
    TEXT_SPAN,

    /** [RevealArea.ParagraphSpan] 갈래 — fragment 가 하나도 없는 붕괴 span 의 caret 줄 폴백. */
    TEXT_COLLAPSED_FALLBACK,

    /** [RevealArea.WholePage] 갈래. */
    WHOLE_PAGE
}

/**
 * [resolveRevealGeometry] 가 산출하는 기하 — 뷰포트 이동([bandPageId]/[bandRect])과 강조
 * 표시([bands]) 가 각각 소비하는 형태로 나뉜다.
 *
 * @property bandPageId [com.starpiece.docunote.presentation.rendering.ViewportCalculator.computeBringIntoViewTransform]
 *   의 `pageId` 인자로 그대로 넘어가는 대상 Page 식별자.
 * @property bandRect 같은 호출의 `rectPageLocal` 인자 — page-local EMU 절대 rect. 여러
 *   [RevealArea.ParagraphSpan] fragment 에 걸친 경우 **첫 fragment** 의 rect 합집합이다
 *   (renderer Spec §20.3 「둘 다 이탈 = 위 정렬 우선」과 같은 방향).
 * @property bands [com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightLayer]
 *   가 그리는 강조 rect 묶음 전체 — [bandRect] 와 달리 여러 Page/fragment 에 걸친 영역을 전부 싣는다.
 * @property resolution 해상 경로 — [RevealResolution] 참조.
 */
internal data class RevealGeometry(
    val bandPageId: PageId,
    val bandRect: RectEMU,
    val bands: List<RevealHighlightBand>,
    val resolution: RevealResolution
)

/**
 * [RevealTarget] 을 뷰포트 이동·강조 표시가 바로 소비할 수 있는 [RevealGeometry] 로 해상한다.
 *
 * [document] 는 **재계산 후 문서**(호출자의 현재 문서)다 — [RevealTarget.ownerPageId] 는
 * 재계산을 지나도 불변인 PermanentPage id 이므로 이 문서에 대한 질의로 항상 유효하게
 * 남는다. 실제 표시 페이지(EphemeralPage 일 수 있다)와 line rect 는 이 문서에 대한 별도 질의로만
 * 해상된다 — [document] 가 재계산 전 문서면 그 질의 자체가 성립하지 않는다.
 *
 * Compose·Android 의존 0 — 인자 세 개만으로 결정되는 top-level 순수 함수라 실 [LayoutEngine] 로
 * 단위 테스트된다([RevealGeometryResolverTest]).
 *
 * | [RevealTarget.area] | 해상 |
 * |---|---|
 * | [RevealArea.Overlays] | [RevealArea.Overlays.overflowChildIndex] 가 있으면 [RevealTarget.ownerPageId] 페이지의 그 순번 오버플로 자식을 표시 page 로(해상 실패 시 `null`), 없으면 [RevealTarget.ownerPageId] 자신. 그 page 가 [document] 에 있으면 각 element 의 표시 rect([com.starpiece.docunote.domain.document.model.displayBoundsEmu]) 합집합을 [RevealGeometry.bandRect] 로, [com.starpiece.docunote.presentation.compose.screens.layers.revealBandShapes] 가 분류한 종류별 형상을 [RevealGeometry.bands] 로 |
 * | [RevealArea.ParagraphSpan] | [TextGeometryQuery.resolveSelectionBounds] 로 fragment 를 얻어, 있으면 band = 첫 fragment 의 rect 합집합·bands = 전 fragment(`TEXT_SPAN` — fragment 수에 상한이 없다: 큰 변경은 전 fragment 를 강조하고 첫 fragment 로 착지한다), 하나도 없으면(붕괴) caret 줄 × 측정 폭 폴백(`TEXT_COLLAPSED_FALLBACK` — [resolveCollapsedParagraphSpanFallback]) |
 * | [RevealArea.WholePage] | [document] 에서 페이지를 찾아 [TextGeometryQuery.computeContentArea] 로 본문 영역 rect 를 band 로 |
 *
 * @param target 뷰포트 추종·강조가 향할 되돌림 대상.
 * @param document 재계산 후 문서(호출자의 현재 문서).
 * @param layoutEngine page-local rect 해상에 쓰는 [TextGeometryQuery] (엔진 인스턴스).
 * @return 해상된 [RevealGeometry], 또는 `null` — [RevealArea.Overlays]·[RevealArea.WholePage] 는 대상
 *   페이지가 [document] 에 없거나([RevealArea.Overlays.overflowChildIndex] 가 있는 경우 그 순번의
 *   오버플로 자식이 소유 [PermanentPage] 안에 없거나 소유 페이지 자체가 [PermanentPage] 가 아닐 때
 *   포함), [RevealArea.ParagraphSpan] 은 붕괴 폴백의 caret 이 해상되지 않거나(문단 id 소멸 포함)
 *   caret 페이지가 없을 때뿐이다. fragment 가 0 개인 붕괴 span 은 `null` 이 아니라 폴백으로 해상된다.
 *   호출자는 `null` 을 "이동·강조 없음" 으로 처리한다.
 */
internal fun resolveRevealGeometry(
    target: RevealTarget,
    document: Document,
    layoutEngine: TextGeometryQuery
): RevealGeometry? {
    return when (val area = target.area) {
        is RevealArea.Overlays -> {
            val ownerPage = document.pages.find { it.id == target.ownerPageId } ?: return null
            val displayPageId = if (area.overflowChildIndex != null) {
                (ownerPage as? PermanentPage)?.ephemeralPageIds?.getOrNull(area.overflowChildIndex)
                    ?: return null // 오버플로 자식 순번 해상 실패 — 소유 페이지로 대체하지 않는 진짜 미해상.
            } else {
                target.ownerPageId
            }
            if (displayPageId != target.ownerPageId) {
                document.pages.find { it.id == displayPageId } ?: return null
            }
            val rects = area.elements.map { it.displayBoundsEmu() }
            val bandRect = rects.reduce { acc, rect -> acc.union(rect) }
            RevealGeometry(
                bandPageId = displayPageId,
                bandRect = bandRect,
                bands = listOf(RevealHighlightBand(displayPageId, revealBandShapes(area.elements))),
                resolution = RevealResolution.OVERLAY
            )
        }

        is RevealArea.ParagraphSpan -> {
            val fragments = layoutEngine.resolveSelectionBounds(
                document = document,
                startParagraphId = area.startParagraphId,
                startCharOffset = area.startCharOffset,
                endParagraphId = area.endParagraphId,
                endCharOffset = area.endCharOffset
            )
            val firstFragment = fragments.firstOrNull()
            if (firstFragment == null) {
                resolveCollapsedParagraphSpanFallback(area, document, layoutEngine)
            } else {
                val bandRect = firstFragment.rects.reduce { acc, rect -> acc.union(rect) }
                RevealGeometry(
                    bandPageId = firstFragment.pageId,
                    bandRect = bandRect,
                    bands = fragments.map { fragment ->
                        RevealHighlightBand(fragment.pageId, fragment.rects.map { RevealBandShape.Rect(it) })
                    },
                    resolution = RevealResolution.TEXT_SPAN
                )
            }
        }

        RevealArea.WholePage -> {
            val page = document.pages.find { it.id == target.ownerPageId } ?: return null
            val contentArea = layoutEngine.computeContentArea(page.pageSettings)
            RevealGeometry(
                bandPageId = target.ownerPageId,
                bandRect = contentArea,
                bands = listOf(
                    RevealHighlightBand(target.ownerPageId, listOf(RevealBandShape.Rect(contentArea)))
                ),
                resolution = RevealResolution.WHOLE_PAGE
            )
        }
    }
}

/**
 * 붕괴 [RevealArea.ParagraphSpan](문자 0 개로 접혀 표시 fragment 를 하나도 못 만드는 대상 —
 * 삭제의 되돌림·문단 분할과 병합의 되돌림·빈 문단 서식의 되돌림)의 밴드 폴백. 자리는 범위
 * 시작(삭제 지점)의 caret 이며 [CursorAffinity.Downstream] 으로 질의한다 — 삭제 지점이
 * soft-wrap 경계면 다음 줄의 시작이 자리다.
 *
 * **폭은 이전 세대, 높이·위치는 현재 세대** — [RevealArea.ParagraphSpan.removedRuns] 는
 * `before` 문서에서 온 텍스트(세대 무관, 문자열의 성질)이고, [TextGeometryQuery.resolveCaretPosition]
 * 의 caret rect 는 [document](재계산 후, 현재 세대)에 대한 질의다. 두 세대를 섞지 않는 이
 * 분리가 "이전 레이아웃 rect 를 그대로 쓰는" 세대 발산(overlay 되돌림 band 가 변환 이전
 * `bounds` 를 읽어 표시 위치와 어긋나던 결함과 동류)을 차단한다.
 *
 * 측정 폭이 `0` 이하(빈 `removedRuns` 포함 — 예: 문단 분할·병합, 빈 문단 서식의 되돌림)면 본문 폭을 그대로
 * 쓴다. 그 외에는 측정 폭을 본문 폭 상한으로 clamp 한다("본문 폭 상한"). 그 결과 `right <= left`
 * 로 퇴화하면(극단 입력) 폭 0 이하 밴드를 만들지 않도록 본문 영역 전체로 대체한다.
 *
 * 밴드 페이지는 `caret.pageId`(표시 페이지 — [com.starpiece.docunote.domain.document.model.EphemeralPage]
 * 일 수 있다)다. [RevealTarget.ownerPageId](항상 PermanentPage)가 아니다.
 *
 * @return 해상된 [RevealGeometry], 또는 `null`(caret 미해상 · 대상 페이지 소멸).
 */
private fun resolveCollapsedParagraphSpanFallback(
    area: RevealArea.ParagraphSpan,
    document: Document,
    layoutEngine: TextGeometryQuery
): RevealGeometry? {
    val caret = layoutEngine.resolveCaretPosition(
        document = document,
        paragraphId = area.startParagraphId,
        charOffset = area.startCharOffset,
        affinity = CursorAffinity.Downstream
    ) ?: return null
    val page = document.pages.find { it.id == caret.pageId } ?: return null
    val contentArea = layoutEngine.computeContentArea(page.pageSettings)

    val measured = layoutEngine.measureRunsWidth(area.removedRuns)
    val width = if (measured <= 0L) contentArea.width else minOf(measured, contentArea.width)

    val rawLeft = caret.rect.left
    val rawRight = (rawLeft + width).coerceAtMost(contentArea.right)
    val (left, right) = if (rawRight <= rawLeft) {
        contentArea.left to contentArea.right
    } else {
        rawLeft to rawRight
    }
    val band = RectEMU(left = left, top = caret.rect.top, right = right, bottom = caret.rect.bottom)
    return RevealGeometry(
        bandPageId = caret.pageId,
        bandRect = band,
        bands = listOf(RevealHighlightBand(caret.pageId, listOf(RevealBandShape.Rect(band)))),
        resolution = RevealResolution.TEXT_COLLAPSED_FALLBACK
    )
}
