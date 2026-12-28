package com.starpiece.typen.core.document.testing

import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.Run
import com.starpiece.typen.core.document.model.RunId
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.model.TextFormat

/**
 * 단일 Paragraph + 단일 Run 으로 [PermanentPage] 생성.
 *
 * [PermanentPage] 가 자기 [TextFlow] 의 owner 로서 paragraph 시퀀스를 보유합니다.
 *
 * 결과 PermanentPage 의 구조:
 * - [PermanentPage.id] = [PageId.generate]
 * - [PermanentPage.pageSettings] = [PageSettings.DEFAULT] (A4 + 40mm)
 * - [PermanentPage.flow] = [TextFlow] (paragraph 1 개, [text] 를 가진 Run 1 개)
 * - [PermanentPage.ephemeralPageIds] = `emptyList()`
 * - [PermanentPage.overlays] = `emptyList()`
 *
 * 사용 예:
 * ```kotlin
 * val page = createPermanentPage("Hello World")
 * ```
 *
 * @param text Run 의 텍스트 내용 (빈 문자열 허용 — invariant I-R1 / I-R2 자연 만족)
 * @return [PermanentPage] 인스턴스
 */
fun createPermanentPage(text: String): PermanentPage {
    val run = Run(
        id = RunId.generate(),
        text = text,
        format = TextFormat()
    )
    val paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = listOf(run)
    )
    val flow = TextFlow(paragraphs = listOf(paragraph))
    return PermanentPage(
        id = PageId.generate(),
        pageSettings = PageSettings.DEFAULT,
        overlays = emptyList(),
        flow = flow,
        ephemeralPageIds = emptyList()
    )
}

/**
 * 단일 PermanentPage 문서 생성.
 *
 * 시그니처: [Document] → [PermanentPage] → [TextFlow] → [Paragraph] → [Run].
 *
 * 사용 예:
 * ```kotlin
 * val document = createSimpleDocument("Hello World")
 * ```
 *
 * @param text 문서의 텍스트 내용
 * @return [Document] 인스턴스 (PermanentPage 1 + Paragraph 1 + Run 1)
 */
fun createSimpleDocument(text: String): Document {
    val page = createPermanentPage(text)
    return Document(
        id = DocumentId.generate(),
        pages = listOf(page),
        metadata = null
    )
}
