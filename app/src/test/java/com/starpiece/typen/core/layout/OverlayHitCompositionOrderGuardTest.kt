package com.starpiece.typen.core.layout

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.core.document.model.Document
import com.starpiece.typen.core.document.model.DocumentId
import com.starpiece.typen.core.document.model.ElementId
import com.starpiece.typen.core.document.model.ImageElement
import com.starpiece.typen.core.document.model.PageElement
import com.starpiece.typen.core.document.model.PageId
import com.starpiece.typen.core.document.model.PageMargins
import com.starpiece.typen.core.document.model.PageSettings
import com.starpiece.typen.core.document.model.PageSize
import com.starpiece.typen.core.document.model.ParagraphFormat
import com.starpiece.typen.core.document.model.Paragraph
import com.starpiece.typen.core.document.model.ParagraphId
import com.starpiece.typen.core.document.model.PermanentPage
import com.starpiece.typen.core.document.model.ShapeElement
import com.starpiece.typen.core.document.model.TextFlow
import com.starpiece.typen.core.document.geometry.ElementTransform
import com.starpiece.typen.core.document.geometry.PointEMU
import com.starpiece.typen.core.document.geometry.RectEMU
import com.starpiece.typen.core.document.shape.ShapeGeometry
import com.starpiece.typen.core.document.shape.ShapeStyle
import com.starpiece.typen.core.document.shape.ShapeType
import org.junit.Test
import com.starpiece.typen.core.document.testing.testMedia
import com.starpiece.typen.core.document.testing.testImage
import com.starpiece.typen.core.layout.cache.LayoutCacheConfig
import com.starpiece.typen.core.layout.testing.MockSingleLineBreaker
import com.starpiece.typen.core.layout.testing.MockTextMeasurement
import com.starpiece.typen.core.layout.testing.TestFormulaFonts
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * `LayoutEngineImpl.hitTestOverlay` 동률 zOrder 정렬 안정성 가드 — 같은 겹침 층(zOrder) 안
 * 두 element 가 같은 점에 겹칠 때, 합성 순서(`inCompositionOrder` — zOrder 오름차순 stable)의
 * 역순에서 **리스트 마지막 원소**가 hit 됨을 실측한다.
 *
 * # pre-fix RED 근거
 *
 * 합성 순서 함수 도입 전 구현은 zOrder 키 `sortedByDescending`(stable descending) 뒤
 * `firstOrNull` 이었다 — stable sort 는 입력 동률 원소의 **상대 순서를 보존**하므로, descending 정렬에서 동률
 * 원소는 오름차순(입력 순서 그대로)으로 남는다. 즉 `[A, B]`(둘 다 zOrder 0)는 정렬 후에도
 * `[A, B]` 이고 `firstOrNull` 은 A 를 반환한다 — "합성 순서 최상위(리스트 마지막)" 의도와 반대다.
 */
class OverlayHitCompositionOrderGuardTest {

    private fun newEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    private fun pageSettings(): PageSettings = PageSettings(
        pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 10_000_000L),
        margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
    )

    private fun emptyParagraph(): Paragraph = Paragraph(
        id = ParagraphId.generate(),
        format = ParagraphFormat(),
        runs = emptyList()
    )

    private fun shape(bounds: RectEMU, zOrder: Int): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = zOrder,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(
            vertices = listOf(PointEMU(bounds.left, bounds.top), PointEMU(bounds.right, bounds.bottom))
        ),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    private fun image(bounds: RectEMU, zOrder: Int): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = bounds,
        zOrder = zOrder,
        media = testMedia("media/guard-test-image"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )

    /**
     * 결선 헬퍼 — 단언 줄과 분리된 유일한 `hitTestOverlay` 호출 지점. 후보 술어는
     * `{ true }`(전 후보 허용)로 두어 합성 순서 동률만 관찰한다.
     */
    private fun hit(overlays: List<PageElement>, point: PointEMU): PageElement? {
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = pageSettings(),
            overlays = overlays,
            flow = TextFlow(listOf(emptyParagraph())),
            ephemeralPageIds = emptyList()
        )
        val document = Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
        return newEngine().hitTestOverlay(document, page.id, point) { true }
    }

    @Test
    fun `G-S2-1 동률 zOrder 0 인 도형 두 개가 겹치면 리스트 마지막 원소가 hit 된다`() {
        val bounds = RectEMU(left = 100, top = 100, right = 500, bottom = 500)
        val a = shape(bounds = bounds, zOrder = 0)
        val b = shape(bounds = bounds, zOrder = 0)

        val result = hit(listOf(a, b), PointEMU(x = 300, y = 300))

        assertThat(result).isSameInstanceAs(b)
    }

    @Test
    fun `G-S2-2 동률 zOrder 0 인 도형과 이미지가 겹치면 리스트 마지막(이미지) 이 hit 된다`() {
        val bounds = RectEMU(left = 100, top = 100, right = 500, bottom = 500)
        val s = shape(bounds = bounds, zOrder = 0)
        val i = image(bounds = bounds, zOrder = 0)

        val result = hit(listOf(s, i), PointEMU(x = 300, y = 300))

        assertThat(result).isSameInstanceAs(i)
    }
}
