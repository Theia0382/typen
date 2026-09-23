package com.starpiece.docunote.presentation.compose.screens

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.displayBoundsEmu
import com.starpiece.docunote.domain.editor.RevealArea
import com.starpiece.docunote.domain.editor.RevealTarget
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightBand

/**
 * [resolveRevealGeometry] 가 산출하는 기하 — 뷰포트 이동([bandPageId]/[bandRect])과 강조
 * 표시([bands]) 가 각각 소비하는 형태로 나뉜다.
 *
 * @property bandPageId [com.starpiece.docunote.presentation.rendering.ViewportCalculator.computeBringIntoViewTransform]
 *   의 `pageId` 인자로 그대로 넘어가는 대상 Page 식별자.
 * @property bandRect 같은 호출의 `rectPageLocal` 인자 — page-local EMU 절대 rect. 여러
 *   [RevealArea.ParagraphSpan] fragment 에 걸친 경우 **첫 fragment** 의 rect 합집합이다(D2=A
 *   「위 정렬 우선」과 같은 방향).
 * @property bands [com.starpiece.docunote.presentation.compose.screens.layers.RevealHighlightLayer]
 *   가 그리는 강조 rect 묶음 전체 — [bandRect] 와 달리 여러 Page/fragment 에 걸친 영역을 전부 싣는다.
 */
internal data class RevealGeometry(
    val bandPageId: PageId,
    val bandRect: RectEMU,
    val bands: List<RevealHighlightBand>
)

/**
 * [RevealTarget] 을 뷰포트 이동·강조 표시가 바로 소비할 수 있는 [RevealGeometry] 로 해상한다.
 *
 * [document] 는 **재계산 후 문서**(호출자의 현재 문서)다 — [RevealTarget.ownerPageId] 는
 * 재계산을 지나도 불변인 PermanentPage id 이므로(C-D2) 이 문서에 대한 질의로 항상 유효하게
 * 남는다. 실제 표시 페이지(EphemeralPage 일 수 있다)와 line rect 는 이 문서에 대한 별도 질의로만
 * 해상된다 — [document] 가 재계산 전 문서면 그 질의 자체가 성립하지 않는다.
 *
 * Compose·Android 의존 0 — 인자 세 개만으로 결정되는 top-level 순수 함수라 실 [LayoutEngine] 로
 * 단위 테스트된다([RevealGeometryResolverTest]).
 *
 * | [RevealTarget.area] | 해상 |
 * |---|---|
 * | [RevealArea.Overlays] | [document] 에 [RevealTarget.ownerPageId] 페이지가 있으면 각 element 의 표시 rect([com.starpiece.docunote.domain.document.model.displayBoundsEmu]) 합집합을 band 로 |
 * | [RevealArea.ParagraphSpan] | [LayoutEngine.resolveSelectionBounds] 로 fragment 를 얻어, band = 첫 fragment 의 rect 합집합, bands = 전 fragment |
 * | [RevealArea.WholePage] | [document] 에서 페이지를 찾아 [LayoutEngine.computeContentArea] 로 본문 영역 rect 를 band 로 |
 *
 * @param target 뷰포트 추종·강조가 향할 되돌림 대상.
 * @param document 재계산 후 문서(호출자의 현재 문서).
 * @param layoutEngine page-local rect 해상에 쓰는 [LayoutEngine] 인스턴스.
 * @return 해상된 [RevealGeometry], 또는 `null`(대상 페이지 소멸 · selection 해상 실패 등 — 호출자는
 *   이 갈래를 "이동·강조 없음" 으로 처리한다).
 */
internal fun resolveRevealGeometry(
    target: RevealTarget,
    document: Document,
    layoutEngine: LayoutEngine
): RevealGeometry? {
    return when (val area = target.area) {
        is RevealArea.Overlays -> {
            document.pages.find { it.id == target.ownerPageId } ?: return null
            val rects = area.elements.map { it.displayBoundsEmu() }
            val bandRect = rects.reduce { acc, rect -> acc.union(rect) }
            RevealGeometry(
                bandPageId = target.ownerPageId,
                bandRect = bandRect,
                bands = listOf(RevealHighlightBand(target.ownerPageId, rects))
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
            val firstFragment = fragments.firstOrNull() ?: return null
            if (firstFragment.rects.isEmpty()) return null
            val bandRect = firstFragment.rects.reduce { acc, rect -> acc.union(rect) }
            RevealGeometry(
                bandPageId = firstFragment.pageId,
                bandRect = bandRect,
                bands = fragments.map { RevealHighlightBand(it.pageId, it.rects) }
            )
        }

        RevealArea.WholePage -> {
            val page = document.pages.find { it.id == target.ownerPageId } ?: return null
            val contentArea = layoutEngine.computeContentArea(page.pageSettings)
            RevealGeometry(
                bandPageId = target.ownerPageId,
                bandRect = contentArea,
                bands = listOf(RevealHighlightBand(target.ownerPageId, listOf(contentArea)))
            )
        }
    }
}
