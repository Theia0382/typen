package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.layout.model.RectEMU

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
     * Page-local EMU 절대 rect — overlay(손글씨 / 도형 / 이미지) 변경이 만든 영역이다.
     * 여러 overlay 가 함께 바뀌었으면 각 bounds 의 합집합이다.
     *
     * @property rect 강조·추종 대상 rect (page-local 절대 EMU)
     */
    data class Bounds(val rect: RectEMU) : RevealArea

    /**
     * 문단 범위 — 텍스트 변경이 만든 영역이다. 실제 rect 는 재계산 후 문서에 대한 레이아웃
     * 질의로 해상한다(문단이 표시되는 페이지가 EphemeralPage 일 수 있으므로 이 시점에는
     * page-local rect 를 직접 담지 않는다).
     *
     * @property startParagraphId 범위 시작 문단 id (문서 순서 기준)
     * @property startCharOffset 시작 문단 안 char offset
     * @property endParagraphId 범위 끝 문단 id (문서 순서 기준)
     * @property endCharOffset 끝 문단 안 char offset
     */
    data class ParagraphSpan(
        val startParagraphId: ParagraphId,
        val startCharOffset: Int,
        val endParagraphId: ParagraphId,
        val endCharOffset: Int
    ) : RevealArea

    /**
     * 영역이 정의되지 않는 변경(페이지 신설·삭제·[com.starpiece.docunote.domain.document.model.PageSettings]
     * 변경) — 대상 페이지의 본문 영역 전체를 강조·추종 대상으로 삼는다.
     */
    data object WholePage : RevealArea
}
