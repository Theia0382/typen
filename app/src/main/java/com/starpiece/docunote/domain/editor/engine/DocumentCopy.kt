package com.starpiece.docunote.domain.editor.engine

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.TextFlow

// 편집 엔진의 immutable copy-on-write 보조.
//
// Document / PermanentPage / TextFlow / Paragraph / Run 은 모두 `class`(data class 아님)이므로 자동
// `copy()` 가 없다. 편집 엔진은 바뀐 부분만 새 인스턴스로 만들고 바뀌지 않은 element 인스턴스는
// 그대로 넘겨 구조적 sharing 을 유지한다. 이 파일의 보조는 그 재조립을 한 곳에 모은다 — 모델
// 클래스에 API 를 더하지 않는 편집 엔진 내부 보조다.

/**
 * [pageId] 의 [Page] 를 [newPage] 로 교체한 새 [Document] — 다른 page 인스턴스와 id · metadata 는
 * 그대로다.
 */
internal fun Document.replacingPage(pageId: PageId, newPage: Page): Document {
    val newPages = pages.map { if (it.id == pageId) newPage else it }
    return Document(
        id = id,
        pages = newPages,
        metadata = metadata
    )
}

/**
 * 바꿀 필드만 넘겨 새 [PermanentPage] 를 만든다 — 넘기지 않은 필드는 이 page 의 값(같은 인스턴스)
 * 그대로다. [PermanentPage.id] 는 언제나 승계한다.
 */
internal fun PermanentPage.copied(
    pageSettings: PageSettings = this.pageSettings,
    overlays: List<PageElement> = this.overlays,
    flow: TextFlow = this.flow,
    ephemeralPageIds: List<PageId> = this.ephemeralPageIds
): PermanentPage = PermanentPage(
    id = id,
    pageSettings = pageSettings,
    overlays = overlays,
    flow = flow,
    ephemeralPageIds = ephemeralPageIds
)

/** 문단 서식만 [format] 으로 바꾼 [Paragraph] — id · Run 열은 그대로다. */
internal fun Paragraph.withFormat(format: ParagraphFormat): Paragraph = Paragraph(id = id, format = format, runs = runs)

/**
 * 흐름 안 [index] 위치의 [Paragraph] 를 [paragraph] 로 교체한 새 [PermanentPage].
 */
internal fun PermanentPage.replacingParagraph(index: Int, paragraph: Paragraph): PermanentPage {
    val newParagraphs = flow.paragraphs.toMutableList().apply {
        set(index, paragraph)
    }
    return copied(flow = TextFlow(paragraphs = newParagraphs.toList()))
}
