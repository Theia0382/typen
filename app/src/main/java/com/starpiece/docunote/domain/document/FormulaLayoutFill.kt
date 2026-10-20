package com.starpiece.docunote.domain.document

import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.FormulaPiece
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.formula.FormulaFontIdentity
import com.starpiece.docunote.domain.formula.FormulaRequest
import com.starpiece.docunote.domain.formula.FormulaTypesetResult
import com.starpiece.docunote.domain.formula.FormulaTypesetter

/**
 * 문서 안 수식 Run 의 조판 결과 채움 — 레이아웃 · 편집 명령 밖에서 조판 포트를 부르는 문서 단위 변환.
 *
 * 조판 결과는 문서에 저장되는 그림의 정본이라 무효 판정 키가 어긋날 때만 다시 조판한다(ADR-0280). 문서에 든 수식 중 결과가
 * 없거나 무효인 것을 채우는 자리는 편집 화면 열기 · 복구 읽기뿐이고(ADR-0287), 글자 크기를 바꾸는 서식 명령은 크기가 바뀐
 * 수식만 그 명령 안에서 다시 조판한다(ADR-0282). 문서에 들어가기 전의 클립보드 조각은 붙여넣기 준비가 같은 판정 · 조판
 * ([filledPiece])으로 채운다(ADR-0295). 조판에 실패한 수식은 결과 없음으로 남는다 — 실패 상태는 저장하지 않는다.
 *
 * # identity 보존
 *
 * 바뀐 수식이 없는 문단 · 페이지 · 문서는 같은 인스턴스를 그대로 돌려준다. overlay element 는 언제나 같은 인스턴스로 옮긴다 —
 * 획 · 이미지 element 의 원본 키가 인스턴스 정체성이라 새로 만들면 열린 문서의 본문 저장소에서 찾지 못한다.
 */
object FormulaLayoutFill {

    /**
     * 결과가 없거나 무효인 수식을 조판해 채운 문서 — 수식이 없거나 모두 유효하면 [document] 그대로.
     *
     * 유효 판정은 [com.starpiece.docunote.domain.document.model.FormulaPiece.validLayout] 이고, [fonts] 의 폰트 digest 는
     * 결과가 있는 수식을 판정할 때만 읽는다. 레이아웃 · 편집 명령 안에서 부르지 않는다(작업 스레드).
     *
     * @param beforeEach 수식 하나를 조판하기 전마다 부른다 — 호출자의 취소 확인 자리(던지면 그대로 전파)
     * @throws InterruptedException 조판을 기다리는 중 호출 스레드가 인터럽트된 경우(포트 계약)
     */
    fun fillInvalid(
        document: Document,
        typesetter: FormulaTypesetter,
        fonts: FormulaFontIdentity,
        beforeEach: () -> Unit = {},
    ): Document {
        var changed = false
        val pages = document.pages.map { page ->
            if (page !is PermanentPage) return@map page
            val paragraphs = page.flow.paragraphs.map { paragraph ->
                fillParagraph(paragraph) { run ->
                    val piece = run.formula ?: return@fillParagraph run
                    val filled = filledPiece(piece, run.format.fontSize, typesetter, fonts, beforeEach)
                    if (filled === piece) run else run.withFormula(filled)
                }
            }
            if (paragraphs.indices.all { paragraphs[it] === page.flow.paragraphs[it] }) return@map page
            changed = true
            PermanentPage(
                id = page.id,
                pageSettings = page.pageSettings,
                overlays = page.overlays,
                flow = TextFlow(paragraphs = paragraphs),
                ephemeralPageIds = page.ephemeralPageIds
            )
        }
        return if (changed) Document(id = document.id, pages = pages, metadata = document.metadata) else document
    }

    /**
     * 수식 Run [run] 을 그 Run 의 글자 크기로 다시 조판한 Run — 성공이면 결과 교체, 실패면 결과 없음. 텍스트 Run 은 그대로.
     *
     * 결과 없는 수식이 다시 실패하면(결과 없음 → 결과 없음) [run] 을 그대로 돌려준다 — 바뀐 것이 없는 Run 을 새로 만들어
     * 문단 · 페이지 · 문서 인스턴스를 바꾸지 않는다.
     *
     * @throws InterruptedException 조판을 기다리는 중 호출 스레드가 인터럽트된 경우(포트 계약)
     */
    fun retypeset(run: Run, typesetter: FormulaTypesetter): Run {
        val piece = run.formula ?: return run
        val typeset = typesetPiece(piece, run.format.fontSize, typesetter)
        return if (typeset === piece) run else run.withFormula(typeset)
    }

    /**
     * 글자 크기 [fontSizeHalfPoints] 에서 결과가 유효한 [piece] — 유효하면 [piece] 그대로, 결과가 없거나 무효면 그 크기로 조판한
     * 조각(실패면 결과 없음). 결과 없는 조각이 다시 실패하면 [piece] 그대로다.
     *
     * 유효 판정은 [com.starpiece.docunote.domain.document.model.FormulaPiece.validLayout] 이고 [fonts] 의 폰트 digest 는 결과가 있을
     * 때만 읽는다. 문서 채움([fillInvalid])과 붙여넣기 준비의 조각 채움이 이 판정 · 조판을 함께 쓴다. 레이아웃 · 편집 명령 안에서
     * 부르지 않는다(작업 스레드).
     *
     * @param beforeTypeset 조판하기 직전에 부른다 — 호출자의 취소 확인 자리(던지면 그대로 전파)
     * @throws InterruptedException 조판을 기다리는 중 호출 스레드가 인터럽트된 경우(포트 계약)
     */
    fun filledPiece(
        piece: FormulaPiece,
        fontSizeHalfPoints: Int,
        typesetter: FormulaTypesetter,
        fonts: FormulaFontIdentity,
        beforeTypeset: () -> Unit = {},
    ): FormulaPiece {
        if (piece.validLayout(fontSizeHalfPoints) { fonts.fontDigest } != null) return piece
        beforeTypeset()
        return typesetPiece(piece, fontSizeHalfPoints, typesetter)
    }

    /** [piece] 를 [fontSizeHalfPoints] 로 조판한 조각 — 성공이면 결과 교체, 실패면 결과 없음. 결과 없는 조각이 다시 실패하면 [piece] 그대로. */
    private fun typesetPiece(piece: FormulaPiece, fontSizeHalfPoints: Int, typesetter: FormulaTypesetter): FormulaPiece {
        val result = typesetter.typeset(FormulaRequest(piece.source, piece.display, fontSizeHalfPoints))
        val layout = (result as? FormulaTypesetResult.Success)?.layout
        if (layout == null && piece.layout == null) return piece
        return piece.withLayout(layout)
    }

    /** 문서 안에 수식 Run 이 하나라도 있는가. */
    fun containsFormula(document: Document): Boolean = document.pages.any { page ->
        page is PermanentPage && page.flow.paragraphs.any { paragraph -> paragraph.runs.any { it.isFormula } }
    }

    /** [paragraph] 의 Run 마다 [transform] 을 적용한 문단 — 바뀐 Run 이 없으면 [paragraph] 그대로. */
    internal inline fun fillParagraph(paragraph: Paragraph, transform: (Run) -> Run): Paragraph {
        var changed = false
        val runs = paragraph.runs.map { run -> transform(run).also { if (it !== run) changed = true } }
        return if (changed) Paragraph(id = paragraph.id, format = paragraph.format, runs = runs) else paragraph
    }
}
