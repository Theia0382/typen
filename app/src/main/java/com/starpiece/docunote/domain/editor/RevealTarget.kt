package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.Run

/**
 * Undo / Redo 복원이 만든 변경 지점 — 뷰포트 추종·강조가 향할 자리를 나타낸다.
 *
 * [ownerPageId] 는 언제나 [com.starpiece.docunote.domain.document.model.PermanentPage] 의
 * id 다 — PermanentPage id 는 재계산([com.starpiece.docunote.domain.layout.LayoutEngine.layoutDocument])
 * 을 지나도 불변이므로, 복원 직후(재계산 전) 문서로 산출한 이 id 가 재계산 후 문서에서도
 * 항상 유효하게 남는다. [area] 가 가리키는 실제 표시 페이지(EphemeralPage 일 수 있다)와
 * 화면 좌표는 재계산 후 문서에 대한 별도 질의로 해상한다.
 *
 * @property ownerPageId 대상 PermanentPage 의 id
 * @property area 대상 페이지 안 강조·추종 영역
 *
 * @see computeRevealTarget
 * @see RevealArea
 */
data class RevealTarget(val ownerPageId: PageId, val area: RevealArea)

/**
 * [RevealTarget.area] 의 세 형태 — 변경 지점을 산출한 근거에 따라 갈린다.
 *
 * @see RevealTarget
 */
sealed interface RevealArea {

    /**
     * overlay(손글씨 / 도형 / 이미지) 변경이 만든 영역 — 바뀐 element 자체(무엇이 바뀌었는가,
     * identity)를 그대로 실어 나른다. 표시 rect·표시 형상 같은 기하 지식은 여기서 계산하지
     * 않는다 — 그 산출은 presentation 층(`resolveRevealGeometry` / `revealBandShapes`)의
     * 몫이다. domain 은 "무엇이 바뀌었는가"만 말한다.
     *
     * @property elements 바뀐 element 목록(추가/삭제/이동·스타일 변경 — [PageElement.bounds]
     *   가 변환 이전 base rect 라 이동은 `bounds` 가 아니라
     *   [com.starpiece.docunote.domain.document.model.ShapeElement.transform] /
     *   [com.starpiece.docunote.domain.document.model.ImageElement.transform] 누적으로
     *   표현된다). 비어 있지 않다 — 빈 list 는 이 갈래를 만들지 않는다.
     * @property overflowChildIndex 변경 요소가 표시되던 자리가 [RevealTarget.ownerPageId]
     *   페이지의 오버플로 자식(`PermanentPage.ephemeralPageIds` 의 0 기반 순번)일 때 그 순번,
     *   소유 페이지 자신이 표시 자리면 `null`(기본값). 강등(격상의 역방향 — 오버플로 자식이
     *   [com.starpiece.docunote.domain.document.model.EphemeralPage] 로 되돌아가 그 위 overlay
     *   가 소유 [com.starpiece.docunote.domain.document.model.PermanentPage] 로만 대상을 낼 수
     *   있게 된 경우)에서만 쓰인다. **식별자가 아니라 순번**이다 —
     *   [com.starpiece.docunote.domain.document.model.EphemeralPage] 의 id 는 재계산
     *   ([com.starpiece.docunote.domain.layout.LayoutEngine.layoutDocument])마다 재발급될 수
     *   있어 그대로 대상에 실으면 표시 시점에 무동작으로 삼켜지지만, 오버플로 자식 chain 은
     *   결정론적으로 재구성되므로 순번은 재계산을 넘어 유효하다.
     */
    data class Overlays(val elements: List<PageElement>, val overflowChildIndex: Int? = null) : RevealArea

    /**
     * 문단 범위 — 텍스트 변경이 만든 영역이다. 실제 rect 는 재계산 후 문서에 대한 레이아웃
     * 질의로 해상한다(문단이 표시되는 페이지가 EphemeralPage 일 수 있으므로 이 시점에는
     * page-local rect 를 직접 담지 않는다).
     *
     * @property startParagraphId 범위 시작 문단 id (문서 순서 기준)
     * @property startCharOffset 시작 문단 안 char offset
     * @property endParagraphId 범위 끝 문단 id (문서 순서 기준)
     * @property endCharOffset 끝 문단 안 char offset
     * @property removedRuns 변경된 문단들의 **before 측** [Run] 전체(문서 순서). span 이 덮는
     *   after 문단이 전부 0 자일 때(붕괴 — 표시 rect 해상이 fragment 를 못 만드는 유일한
     *   소비 갈래)는 정확히 "이 되돌림으로 사라진 텍스트"와 같다. 비붕괴 갈래에서도 실리지만
     *   소비되지 않는다 — **붕괴 폴백의 폭 측정 입력으로만** 쓰인다. 기본값 `emptyList()`.
     */
    data class ParagraphSpan(
        val startParagraphId: ParagraphId,
        val startCharOffset: Int,
        val endParagraphId: ParagraphId,
        val endCharOffset: Int,
        val removedRuns: List<Run> = emptyList()
    ) : RevealArea

    /**
     * 영역이 정의되지 않는 변경(페이지 신설·삭제·[com.starpiece.docunote.domain.document.model.PageSettings]
     * 변경) — 대상 페이지의 본문 영역 전체를 강조·추종 대상으로 삼는다.
     */
    data object WholePage : RevealArea
}
