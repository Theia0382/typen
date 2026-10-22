package com.starpiece.docunote.presentation.compose.screens.layers

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.TestBodies
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.BodyUnavailableException
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.body.StrokeBody
import com.starpiece.docunote.domain.document.body.StrokeBodyKey
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.ParagraphFormat
import com.starpiece.docunote.domain.document.model.ParagraphId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.RunId
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.handwriting.rendering.BrushPathBuilder
import com.starpiece.docunote.presentation.rendering.PageViewport
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.rendering.ShapeRenderer
import com.starpiece.docunote.presentation.rendering.StrokePathGenerator
import com.starpiece.docunote.presentation.rendering.strokePointsToDraw
import com.starpiece.docunote.testStroke
import io.mockk.mockk
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 획 강조 글로우의 면 경로 미리 펼침([revealGlowFillPath])과 그 결선([buildRevealDrawItems] 의 획 갈래 — 획 원점 기준 경로 ·
 * 재사용 저장소 · 위치 운반)을 실 Skia(NATIVE 그래픽)로 본다 — 기본 LEGACY 모드는 `Paint.getFillPath` 를 흉내 내지 않아
 * 펼친 경로가 비어 나온다.
 *
 * 오라클은 손으로 계산한 리터럴이다. `Path.computeBounds` 는 제어점 bounds 라, 둥근 끝 · 꺾임의 원호 제어점(축 정렬 입력에서
 * 끝점 ± 반폭의 모서리)까지 넣어 계산했다. dpi 72 — EMU 12,700 = 1 px, 1 pt = 1 px.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RevealGlowFillPathTest : BaseTest() {

    private val dpi = 72f

    private fun bounds(path: Path): RectF = RectF().also { path.computeBounds(it, true) }

    private fun assertBounds(actual: RectF, left: Float, top: Float, right: Float, bottom: Float) {
        assertThat(actual.left).isWithin(0.01f).of(left)
        assertThat(actual.top).isWithin(0.01f).of(top)
        assertThat(actual.right).isWithin(0.01f).of(right)
        assertThat(actual.bottom).isWithin(0.01f).of(bottom)
    }

    private fun line(): Path = Path().apply { moveTo(0f, 0f); lineTo(100f, 0f) }

    private fun square(left: Float, top: Float, right: Float, bottom: Float): Path = Path().apply {
        moveTo(left, top); lineTo(right, top); lineTo(right, bottom); lineTo(left, bottom); close()
    }

    /** [path] 를 반투명(알파 128)으로 채워 그린 비트맵 — [dx] · [dy] 만큼 옮겨 그린다. */
    private fun render(path: Path, width: Int, height: Int, dx: Float = 0f, dy: Float = 0f): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.translate(dx, dy)
        canvas.drawPath(path, Paint().apply { isAntiAlias = true; style = Paint.Style.FILL; color = Color.argb(128, 0, 0, 0) })
        return bitmap
    }

    private fun alphaAt(bitmap: Bitmap, x: Int, y: Int): Int = Color.alpha(bitmap.getPixel(x, y))

    // ------------------------------------------------------------------ 면 펼침 기하

    @Test
    fun `a stroke style line is spread into a fill path with round ends of half the width`() {
        val input = line()

        val fill = revealGlowFillPath(input, Paint.Style.STROKE, strokeWidthPx = 10f)

        assertThat(fill.isEmpty).isFalse()
        assertBounds(bounds(fill), -5f, -5f, 105f, 5f)
        // 입력 경로는 바뀌지 않는다.
        assertBounds(bounds(input), 0f, 0f, 100f, 0f)
    }

    @Test
    fun `fill and stroke spreads a closed outline outward by half the width`() {
        val fill = revealGlowFillPath(square(0f, 0f, 10f, 10f), Paint.Style.FILL_AND_STROKE, strokeWidthPx = 4f)

        assertBounds(bounds(fill), -2f, -2f, 12f, 12f)
    }

    @Test
    fun `the precision scale does not change the spread geometry`() {
        val atOne = bounds(revealGlowFillPath(line(), Paint.Style.STROKE, 10f, precisionScale = 1f))
        val atFour = bounds(revealGlowFillPath(line(), Paint.Style.STROKE, 10f, precisionScale = 4f))

        assertBounds(atFour, atOne.left, atOne.top, atOne.right, atOne.bottom)
    }

    // ------------------------------------------------------------------ 겹침 한 번 칠함

    @Test
    fun `a self crossing center path is painted once where it crosses`() {
        // X 자 — (0, 0) → (40, 40) → (40, 0) → (0, 40). 두 대각선이 (20, 20) 에서 겹친다.
        val x = Path().apply { moveTo(0f, 0f); lineTo(40f, 40f); lineTo(40f, 0f); lineTo(0f, 40f) }
        val bitmap = render(revealGlowFillPath(x, Paint.Style.STROKE, 6f), 60, 60, dx = 10f, dy = 10f)

        val band = alphaAt(bitmap, 20, 20) // 첫 대각선 띠 안 (10, 10)
        val crossing = alphaAt(bitmap, 30, 30) // 교차점 (20, 20)
        assertThat(band).isGreaterThan(100)
        assertThat(abs(crossing - band)).isAtMost(1)
        // 대조 — 단순 직선의 띠 안도 같은 알파다.
        val straight = render(revealGlowFillPath(line(), Paint.Style.STROKE, 6f), 120, 20, dx = 10f, dy = 10f)
        assertThat(abs(alphaAt(straight, 60, 10) - band)).isAtMost(1)
    }

    @Test
    fun `a pressure pen like outline is painted once where its fill and its border overlap`() {
        // 볼록하지 않은 닫힌 outline(실 필압 펜 outline 처럼) — L 자 (10, 10) → (50, 10) → (50, 20) → (20, 20) → (20, 50) →
        //   (10, 50). FILL_AND_STROKE 의 테두리 띠(x 8 ~ 12)와 안쪽 채움이 겹친다. 볼록 outline 은 Skia 가 바깥 윤곽 하나만
        //   내어 채우기 규칙과 무관해지므로, 겹침 한 번 칠함을 가리려면 볼록하지 않아야 한다.
        val outline = Path().apply {
            moveTo(10f, 10f); lineTo(50f, 10f); lineTo(50f, 20f); lineTo(20f, 20f); lineTo(20f, 50f); lineTo(10f, 50f); close()
        }
        val bitmap = render(revealGlowFillPath(outline, Paint.Style.FILL_AND_STROKE, 4f), 60, 60)

        val inside = alphaAt(bitmap, 15, 35)
        val border = alphaAt(bitmap, 10, 35)
        assertThat(inside).isGreaterThan(100)
        assertThat(abs(border - inside)).isAtMost(1)
    }

    // ------------------------------------------------------------------ 획 갈래 결선 (buildRevealDrawItems)

    private val pageId = PageId.generate()
    private val page = PermanentPage(
        id = pageId,
        pageSettings = PageSettings(
            pageSize = PageSize(widthEmu = 10_000_000L, heightEmu = 100_000_000L),
            margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
        ),
        overlays = emptyList(),
        flow = TextFlow(
            listOf(Paragraph(ParagraphId.generate(), ParagraphFormat(), listOf(Run(RunId.generate(), "Body", TextFormat()))))
        ),
        ephemeralPageIds = emptyList()
    )
    private val viewports = listOf(PageViewport(page, PointPx(0f, 0f)))

    /** 수평 획 (0, 0) → (1,270,000, 0) EMU — dpi 72 에서 (0, 0) → (100, 0) px. */
    private fun horizontalStroke(penType: PenType, baseWidth: Float): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = RectEMU(0L, 0L, 1_270_000L, 1L),
        zOrder = 0,
        penType = penType,
        color = 0xFF000000.toInt(),
        baseWidth = baseWidth,
        points = listOf(StrokePoint(x = 0L, y = 0L, pressure = 0.5f), StrokePoint(x = 1_270_000L, y = 0L, pressure = 0.5f))
    )

    private fun glowOf(stroke: StrokeElement): RevealDrawItem.GlowItem {
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(stroke)))
        return buildRevealDrawItems(listOf(band), viewports, dpi, bodies = TestBodies.store, glowCache = RevealGlowPathCache()).single() as RevealDrawItem.GlowItem
    }

    @Test
    fun `pen glow is the ink width plus the margin with round ends`() {
        // PEN 폭 배율 1 × baseWidth 2 + 여유 6 = 8 px → 반폭 4, 둥근 끝.
        assertBounds(bounds(glowOf(horizontalStroke(PenType.PEN, 2f)).fillPath), -4f, -4f, 104f, 4f)
    }

    @Test
    fun `highlighter glow is its triple ink width plus the margin`() {
        // HIGHLIGHTER 폭 배율 3 × baseWidth 2 = 6 + 여유 6 = 12 px → 반폭 6.
        assertBounds(bounds(glowOf(horizontalStroke(PenType.HIGHLIGHTER, 2f)).fillPath), -6f, -6f, 106f, 6f)
    }

    @Test
    fun `pressure pen glow fills the outline and spreads half the margin outside it`() {
        val stroke = horizontalStroke(PenType.PRESSURE_PEN, 20f)
        val outline = BrushPathBuilder.buildPath(
            strokePointsToDraw(stroke, TestBodies.store, lodAllowed = true), PenType.PRESSURE_PEN, 20f, StrokePathGenerator(dpi), Path()
        )!!
        val outlineTop = bounds(outline).top
        val bitmap = render(glowOf(stroke).fillPath, 140, 80, dx = 20f, dy = 40f)

        // outline 가운데(50, 0) — 채움 몫.
        assertThat(alphaAt(bitmap, 70, 40)).isGreaterThan(100)
        // outline 윗변에서 2 px 바깥은 글로우 안(편측 3 px), 4.5 px 바깥은 밖.
        assertThat(alphaAt(bitmap, 70, (40 + outlineTop - 2f).toInt())).isGreaterThan(100)
        assertThat(alphaAt(bitmap, 70, (40 + outlineTop - 4.5f).toInt())).isEqualTo(0)
    }

    // ------------------------------------------------------------------ 재사용 · 위치 (획 원점 기준 경로)

    /** 원본을 하나도 돌려주지 않는 조회 — 화면이 LOD 로 그리는 상태. */
    private val noBodies = object : BodyLookup {
        override fun peek(key: StrokeBodyKey): StrokeBody? = null
        override fun peek(key: MediaBodyKey): MediaBody? = null
        override suspend fun require(key: StrokeBodyKey): StrokeBody = throw BodyUnavailableException(key.raw)
        override suspend fun require(key: MediaBodyKey): MediaBody = throw BodyUnavailableException(key.raw)
    }

    /** PEN 수평 획 — bounds 좌상단 (127,000, 0) EMU = (10, 0) px, 점은 상대 (0, 0) → (1,270,000, 0) = 100 px. */
    private fun penStrokeAtTen(): StrokeElement = testStroke(
        id = ElementId.generate(),
        bounds = RectEMU(127_000L, 0L, 1_397_000L, 1L),
        zOrder = 0,
        penType = PenType.PEN,
        color = 0xFF000000.toInt(),
        baseWidth = 2f,
        points = listOf(StrokePoint(x = 127_000L, y = 0L, pressure = 0.5f), StrokePoint(x = 1_397_000L, y = 0L, pressure = 0.5f))
    )

    private fun glowWith(stroke: StrokeElement, cache: RevealGlowPathCache, bodies: BodyLookup = TestBodies.store): RevealDrawItem.GlowItem {
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(stroke)))
        return buildRevealDrawItems(listOf(band), viewports, dpi, bodies, cache).single() as RevealDrawItem.GlowItem
    }

    @Test
    fun `glow path is in stroke local coordinates and the item carries the stroke origin`() {
        val glow = glowWith(penStrokeAtTen(), RevealGlowPathCache())

        // 형상은 원점 0 획의 펜 글로우(위 펜 leg)와 같다 — 위치는 항이 운반한다.
        assertBounds(bounds(glow.fillPath), -4f, -4f, 104f, 4f)
        assertThat(glow.strokeOriginContentPx).isEqualTo(PointPx(10f, 0f))
    }

    @Test
    fun `a moved stroke reuses the same glow path and only its origin moves`() {
        val cache = RevealGlowPathCache()
        val stroke = penStrokeAtTen()
        val before = glowWith(stroke, cache)

        // (254,000, 127,000) EMU = (20, 10) px 옮김 — bounds 만 옮기고 원본 키 · LOD 는 그대로다.
        val after = glowWith(stroke.translated(254_000L, 127_000L), cache)

        assertThat(after.fillPath).isSameInstanceAs(before.fillPath)
        assertThat(after.strokeOriginContentPx).isEqualTo(PointPx(30f, 10f))
    }

    @Test
    fun `a stroke whose original arrives after its lod gets a newly spread glow path`() {
        val cache = RevealGlowPathCache()
        val stroke = penStrokeAtTen()
        val fromLod = glowWith(stroke, cache, bodies = noBodies)

        val fromBody = glowWith(stroke, cache, bodies = TestBodies.store)

        assertThat(fromBody.fillPath).isNotSameInstanceAs(fromLod.fillPath)
    }

    @Test
    fun `a moved stroke glow is drawn at its new place`() {
        val cache = RevealGlowPathCache()
        val stroke = penStrokeAtTen()
        glowWith(stroke, cache)
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(stroke.translated(254_000L, 127_000L))))
        val items = buildRevealDrawItems(listOf(band), viewports, dpi, TestBodies.store, cache)

        val bitmap = Bitmap.createBitmap(160, 40, Bitmap.Config.ARGB_8888)
        drawRevealHighlightContent(
            Canvas(bitmap), items, factor = 1f, peakArgb = 0xFF000000.toInt(), Paint(), mockk<ShapeRenderer>(relaxed = true),
            RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = TestBodies.store)
        )

        // 글로우는 획 원점 (30, 10) 에서 x 26 ~ 134 · y 6 ~ 14(반폭 4, 둥근 끝).
        assertThat(alphaAt(bitmap, 80, 10)).isGreaterThan(200)
        assertThat(alphaAt(bitmap, 130, 10)).isGreaterThan(200)
        assertThat(alphaAt(bitmap, 80, 17)).isEqualTo(0)
        assertThat(alphaAt(bitmap, 23, 10)).isEqualTo(0)
        // 양 끝 자리 — 왼쪽 둥근 끝 안(28)은 칠해지고 오른쪽 끝 밖(138)은 비었다. 획 원점이 두 번 더해져 10 px 오른쪽(x 36 ~ 144)에
        //   그려지면 두 단언이 모두 뒤집힌다.
        assertThat(alphaAt(bitmap, 28, 10)).isGreaterThan(200)
        assertThat(alphaAt(bitmap, 138, 10)).isEqualTo(0)
    }

    @Test
    fun `eraser stroke still falls back to its display rect`() {
        val band = RevealHighlightBand(pageId, revealBandShapes(listOf(horizontalStroke(PenType.ERASER, 2f))))
        val items = buildRevealDrawItems(listOf(band), viewports, dpi, bodies = TestBodies.store, glowCache = RevealGlowPathCache())

        assertThat(items.single()).isInstanceOf(RevealDrawItem.RectItem::class.java)
    }
}
