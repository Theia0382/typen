package com.starpiece.docunote.presentation.rendering

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.TextGeometryQuery
import com.starpiece.docunote.domain.layout.TextViewportAnchor
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.domain.layout.model.PointEMU

/**
 * 화면 중앙 page 앵커 [page] 에서 내용 기준 앵커를 만든다 — 페이지 명령 뒤 화면 유지가 "보던 글"
 * 을 다시 화면 중앙에 두기 위한 캡처(ADR-0234).
 *
 * [page] 지점을 [LayoutEngine.hitTestText] 로 글자 위치에 대응시키고, 그 글자의 caret 사각형
 * ([LayoutEngine.resolveCaretPosition]) 왼쪽 위에서 [page] 지점까지의 차이를 함께 담는다. 새 좌표
 * 산식은 없다 — 두 질의와 page-local EMU 뺄셈뿐이다.
 *
 * null 갈래:
 * - hit 실패 — 화면 중앙이 텍스트 적중 게이트 밖 여백이거나 빈 슬라이스.
 * - caret 해상 실패, 또는 caret 이 [page] 와 다른 페이지로 해상(글자가 페이지 경계 offset 이라 다음
 *   장에 그려지는 경우) — 차이를 같은 페이지 좌표로 구할 수 없다.
 *
 * @param document 명령 직전 [Document].
 * @param layoutEngine 그 문서를 배치한 [TextGeometryQuery](편집 화면의 같은 세대 엔진 인스턴스).
 * @param page 화면 중앙의 page-local 앵커.
 * @return 내용 기준 앵커, 또는 null.
 */
internal fun captureTextViewportAnchor(
    document: Document,
    layoutEngine: TextGeometryQuery,
    page: ViewportAnchor
): TextViewportAnchor? {
    val hit = layoutEngine.hitTestText(document, page.pageId, page.point) ?: return null
    val caret = layoutEngine.resolveCaretPosition(document, hit.paragraphId, hit.charOffset, hit.affinity)
        ?: return null
    if (caret.pageId != page.pageId) return null
    return TextViewportAnchor(
        paragraphId = hit.paragraphId,
        charOffset = hit.charOffset,
        affinity = hit.affinity,
        offsetFromCaret = PointEMU(page.point.x - caret.rect.left, page.point.y - caret.rect.top)
    )
}

/**
 * 내용 기준 앵커 [text] 를 [document] 에서 다시 해상해 page-local 앵커로 만든다 — 그 글자가 지금
 * 그려지는 페이지와, 그 caret 사각형 왼쪽 위에 원래 차이를 더한 지점.
 *
 * caret 해상이 실패하면(문단 소멸 등) null — 호출자는 page 앵커로 배치한다.
 *
 * @param document 명령 뒤 [Document].
 * @param layoutEngine 그 문서를 배치한 [TextGeometryQuery].
 * @param text 명령 직전에 캡처한 내용 기준 앵커.
 * @return 다시 해상한 [ViewportAnchor], 또는 null.
 */
internal fun resolveTextViewportAnchor(
    document: Document,
    layoutEngine: TextGeometryQuery,
    text: TextViewportAnchor
): ViewportAnchor? {
    val caret = layoutEngine.resolveCaretPosition(document, text.paragraphId, text.charOffset, text.affinity)
        ?: return null
    val pageIndex = document.pages.indexOfFirst { it.id == caret.pageId }
    if (pageIndex < 0) return null
    return ViewportAnchor(
        pageId = caret.pageId,
        pageIndex = pageIndex,
        point = PointEMU(caret.rect.left + text.offsetFromCaret.x, caret.rect.top + text.offsetFromCaret.y)
    )
}
