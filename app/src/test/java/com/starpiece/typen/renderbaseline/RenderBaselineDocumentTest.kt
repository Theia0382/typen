package com.starpiece.typen.renderbaseline

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.core.document.formula.FormulaDisplay
import com.starpiece.typen.core.document.model.FontFamily
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.StackingTier
import com.starpiece.typen.core.document.model.StrokeElement
import com.starpiece.typen.core.document.model.TextAlignment
import com.starpiece.typen.core.document.shape.FillType
import com.starpiece.typen.core.document.shape.LineCap
import com.starpiece.typen.core.document.shape.LineDash
import com.starpiece.typen.core.document.shape.LineJoin
import com.starpiece.typen.core.document.shape.ShapeType
import com.starpiece.typen.core.document.stroke.PenType
import com.starpiece.typen.core.formula.TypstFormulaTypesetter
import com.starpiece.typen.core.formula.testing.HostFormulaFonts
import com.starpiece.typen.core.storage.serializer.OpenMode
import com.starpiece.typen.core.storage.testing.testTypenSerializer
import com.starpiece.typen.platform.logging.api.NoOpLogger
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import com.starpiece.typen.core.formula.engine.FormulaRecordDecoder
import com.starpiece.typen.core.formula.engine.TypstNativeBinding

/**
 * 렌더 기준 문서가 비교할 거리를 다 담고 있는지 — 그리는 종류가 하나라도 빠지면 그 종류의 렌더가 바뀌어도 [RenderBaselineTest] 가
 * 모른다. element 종류([PageElement])나 종류를 정하는 enum 에 값이 늘면 여기서 실패해 기준 문서에 넣게 한다.
 *
 * 문서를 다시 쓰는 실행([RenderBaselineUpdate.DOCUMENT])이면 먼저 문서를 쓰고 같은 검사를 거친 뒤 skipped 로 끝난다. 실제 수식
 * 엔진을 쓰므로 Robolectric 없이 돈다.
 */
class RenderBaselineDocumentTest {

    private val opened = testTypenSerializer().open(RenderBaselineFiles.document, OpenMode.EDIT)
    private val pages = opened.document.pages.filterIsInstance<PermanentPage>()
    private val paragraphs = pages.flatMap { it.flow.paragraphs }
    private val runs = paragraphs.flatMap { it.runs }
    private val overlays = pages.flatMap { it.overlays }

    @After
    fun closeAndReportUpdate() {
        opened.close()
        assumeTrue("기준 문서를 다시 썼다 — 이어서 기준 그림을 갱신한다", RenderBaselineFiles.update != RenderBaselineUpdate.DOCUMENT)
    }

    @Test
    fun `그리는 종류가 모두 들어 있다`() {
        val formats = runs.map { it.format }
        assertCovers(FontFamily.entries, formats.map { it.fontFamily })
        assertCovers(TextAlignment.entries, paragraphs.map { it.format.alignment })
        assertCovers(FormulaDisplay.entries, runs.mapNotNull { it.formula?.display })
        assertThat(formats.any { it.bold }).isTrue()
        assertThat(formats.any { it.italic }).isTrue()
        assertThat(formats.any { it.underline }).isTrue()
        assertThat(formats.any { it.strikethrough }).isTrue()
        assertThat(paragraphs.any { it.format.lineSpacing != 1f }).isTrue()

        assertCovers(PageElement::class.sealedSubclasses, overlays.map { it::class })
        assertCovers(StackingTier.entries, overlays.map { StackingTier.of(it) })
        // 지우개는 획으로 저장되지 않는다
        assertCovers(PenType.entries - PenType.ERASER, overlays.filterIsInstance<StrokeElement>().map { it.penType })

        val shapes = overlays.filterIsInstance<ShapeElement>()
        assertCovers(ShapeType.entries, shapes.map { it.shapeType })
        assertCovers(LineDash.entries, shapes.map { it.style.lineStyle.dashPattern })
        assertCovers(LineCap.entries, shapes.map { it.style.lineStyle.capStyle })
        assertCovers(LineJoin.entries, shapes.map { it.style.lineStyle.joinStyle })
        assertCovers(FillType.entries, shapes.map { it.style.fillStyle.type })
        assertThat(shapes.any { it.transform.rotation != 0f }).isTrue()

        val images = overlays.filterIsInstance<ImageElement>()
        assertThat(images.any { it.transform.rotation != 0f }).isTrue()
        assertThat(images.any { it.style.border != null }).isTrue()
        assertThat(images.any { it.style.crop != null }).isTrue()

        assertWithMessage("용지 크기").that(pages.map { it.pageSettings.pageSize }.toSet()).hasSize(3)
    }

    /** 결과가 없거나 무효인 수식은 자리 표지로 그려진다 — 그 그림이 기준이 되지 않게 한다. */
    @Test
    fun `수식은 모두 지금 폰트에 유효한 조판 결과를 담고 있다`() {
        val formulas = runs.filter { it.isFormula }
        assertThat(formulas).isNotEmpty()
        val invalid = formulas.filter { it.formula!!.validLayout(it.format.fontSize) { HostFormulaFonts.fontDigest } == null }
        assertWithMessage("조판 결과가 유효하지 않은 수식").that(invalid.map { it.formula!!.source }).isEmpty()
    }

    private fun <T> assertCovers(all: Collection<T>, used: Collection<T>) =
        assertWithMessage("기준 문서에 없는 종류").that(all - used.toSet()).isEmpty()

    companion object {
        @BeforeClass
        @JvmStatic
        fun rewriteDocument() {
            if (RenderBaselineFiles.update != RenderBaselineUpdate.DOCUMENT) return
            writeRenderBaselineDocument(
                RenderBaselineFiles.document, TypstFormulaTypesetter(HostFormulaFonts, NoOpLogger, timeoutMillis = TypstFormulaTypesetter.DEFAULT_TIMEOUT_MILLIS, engine = TypstNativeBinding(), decoder = FormulaRecordDecoder()), HostFormulaFonts,
            )
        }
    }
}
