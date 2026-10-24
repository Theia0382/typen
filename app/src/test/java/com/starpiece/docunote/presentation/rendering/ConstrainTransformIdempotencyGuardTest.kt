package com.starpiece.docunote.presentation.rendering

import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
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
import com.starpiece.docunote.domain.document.model.TextFlow
import com.starpiece.docunote.domain.editor.model.SimpleTextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [ViewportManagerImpl.constrainTransform] 의 이중 적용 동치(`f(f(x)) == f(x)`) 가드 —
 * `ViewportManagerTest` 의 ``constrainTransform overload preserves valid scale (idempotent)``
 * 와의 차이:
 *
 * 1. 기존 테스트는 **정상 입력 1 점**(scale=1.5, offset=0)의 scale 보존만 재는 단일 leg 다.
 *    본 클래스는 **교차축 X 2분기(중앙 수렴 / 끝단 여유 pan 경계) × 주축 Y 의 clamp 위치(상한 /
 *    밴드 안)** 매트릭스를 leg 마다 재현한다.
 * 2. 기존 테스트는 scale clamp 경계를 다루지 않는다. 본 클래스는 `MIN_SCALE`(0.25)·`MAX_SCALE`
 *    (4.0) **정확한 경계값**에서도 재는 2 leg 를 추가한다(단, [TransformState] 의 `init` invariant
 *    가 경계 밖 scale 생성 자체를 차단하므로 "경계값에서" 이지 "경계 밖 입력을" 이 아니다).
 * 3. 기존 테스트는 scale **보존**(`constrained.scale == input.scale`)만 잰다. 본 클래스는
 *    **이중 적용 동치**(`f(f(x)) == f(x)`, `scale`/`offsetX`/`offsetY`/`pivotX`/`pivotY` 전 필드
 *    — [TransformState] 는 data class 이므로 구조적 동등성 1 회 비교로 전 필드를 포괄한다) 를 잰다.
 *
 * 기존 테스트는 폐기하지 않는다(둘 다 존치 — 서로 다른 축의 회귀 가드).
 *
 * # 오라클
 *
 * 각 leg 의 "본 단언"(regime 이 실제로 그 leg 가 의도한 분기를 탔음을 확인하는 leg 확인 단언)은
 * pan 경계 산식의 손계산 리터럴이다 — 검증 대상 함수를 재호출해 기대값을 얻지 않는다. 산식
 * (상하 배열 — 주축 Y · 교차축 X, P = viewport 축 길이 / 2, s = scale):
 *
 * - 주축 Y: `offsetY ∈ [−P, C − P]` (C = 문서 세로 누적 길이 — 화면 중앙의 content 좌표가 문서
 *   안). 배율 무관이고 밴드가 비지 않아 중앙 수렴 갈래가 없다.
 * - 교차축 X: m = [TransformState.CROSS_AXIS_EDGE_MARGIN_FACTOR] · V (0.12 · V). `s·W + 2m ≤ V`
 *   이면 `(W − V)/2` 수렴, 아니면 `offsetX ∈ [P(1−s)/s − m/s, W − (V − P(1−s))/s + m/s]`.
 *
 * 이중 적용 동치 자체는 `once`/`twice` 두 산출물의 [TransformState] 데이터 클래스 구조적 동등성
 * 비교로, 별도 리터럴이 불필요하다(f 자신을 두 번 호출한 결과를 서로 비교하는 것이지, f 의
 * 기대값을 f 로 유도하는 것이 아니다).
 *
 * # 페이지 치수 — px 정확 EMU 환산
 *
 * `DEFAULT_DPI`(160) 에서 1px = 914_400/160 = 5_715 EMU (정수) 이므로, 모든 fixture 폭·높이를
 * px 정수로 고른다. 여유 비율 상수 0.12 는 float 로 정확히 표현되지 않아 교차축 pan 경계 리터럴은
 * 손계산 정수값과 1e-4 안쪽으로 어긋날 수 있다 — `isWithin(0.01)` 이 그 차이를 흡수한다.
 */
@RunWith(RobolectricTestRunner::class)
class ConstrainTransformIdempotencyGuardTest : BaseTest() {

    private lateinit var viewportManager: ViewportManagerImpl

    @Before
    fun setup() {
        viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
    }

    /**
     * regime 매트릭스 + scale 경계 2 leg — [x축][y축] 표기.
     *
     * | # | X (교차축) | Y (주축) | scale |
     * |---|---|---|---|
     * | 1 | 중앙 수렴 | 상한 C − P (문서가 viewport 보다 짧음) | 1.0 |
     * | 2 | 중앙 수렴 | 밴드 안 (입력 그대로) | 0.5 |
     * | 3 | 중앙 수렴 | 상한 C − P | 1.0 |
     * | 4 | pan 경계 상한 | 상한 C − P (문서가 viewport 보다 짧음) | 1.0 |
     * | 5 | pan 경계 상한 | 상한 C − P | 0.5 |
     * | 6 | pan 경계 상한 | 상한 C − P | 1.0 |
     * | 7 (scale 경계) | pan 경계 상한 | 상한 C − P | 0.25 (MIN_SCALE) |
     * | 8 (scale 경계) | pan 경계 상한 | 상한 C − P (문서가 viewport 보다 짧음) | 4.0 (MAX_SCALE) |
     * | 9 (2 page) | 중앙 수렴 | 상한 C − P | 0.25 |
     * | 10 (2 page) | 중앙 수렴 | 상한 C − P (문서가 viewport 보다 짧음) | 1.0 |
     */

    @Test
    fun `regime 1 -- X 중앙 수렴 Y 주축 상한(짧은 문서) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 800, heightPx = 300)
        val viewportSize = IntSize(width = 2000, height = 2000)
        val input = TransformState(scale = 1.0f, offsetX = -100f, offsetY = -100f)

        // X: m=0.12·2000=240, s·W+2m=800+480=1280 ≤ 2000 → 중앙 수렴 (800-2000)/2 = -600.
        // Y: P=1000, C=300 → [-1000, 300-1000=-700], 입력 -100 > -700 → 상한 -700.
        //    문서가 viewport 보다 짧아도 수렴 갈래 없이 화면 중앙이 문서 끝(300)에 머무는 데서 멈춘다.
        assertRegime(document, viewportSize, input, expectedOffsetX = -600f, expectedOffsetY = -700f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 2 -- X 중앙 수렴 Y 주축 밴드 안 -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 500, heightPx = 1200)
        val viewportSize = IntSize(width = 2000, height = 800)
        val input = TransformState(scale = 0.5f, offsetX = 50f, offsetY = 50f)

        // X: m=240, s·W+2m=250+480=730 ≤ 2000 → 중앙 수렴 (500-2000)/2 = -750.
        // Y: P=400, C=1200 → [-400, 800], 입력 50 은 밴드 안 → 50 그대로(배율 0.5 와 무관).
        assertRegime(document, viewportSize, input, expectedOffsetX = -750f, expectedOffsetY = 50f, expectedScale = 0.5f)
    }

    @Test
    fun `regime 3 -- X 중앙 수렴 Y 주축 상한 -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 500, heightPx = 2000)
        val viewportSize = IntSize(width = 2000, height = 800)
        val input = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 9999f)

        // X: m=240, s·W+2m=500+480=980 ≤ 2000 → 중앙 수렴 (500-2000)/2 = -750.
        // Y: P=400, C=2000 → [-400, 2000-400=1600] → excessive offsetY 클램프 1600.
        assertRegime(document, viewportSize, input, expectedOffsetX = -750f, expectedOffsetY = 1600f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 4 -- X pan 경계 Y 주축 상한(짧은 문서) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 2000, heightPx = 300)
        val viewportSize = IntSize(width = 800, height = 2000)
        val input = TransformState(scale = 1.0f, offsetX = 9999f, offsetY = 50f)

        // X: m=0.12·800=96, s·W+2m=2000+192 > 800 → pan, P=400,
        //    max = 2000-(800-400·0)/1+96/1 = 1296 → excessive offsetX 클램프 1296.
        // Y: P=1000, C=300 → [-1000, -700], 입력 50 → 상한 -700.
        assertRegime(document, viewportSize, input, expectedOffsetX = 1296f, expectedOffsetY = -700f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 5 -- X pan 경계 Y 주축 상한 축소 배율 -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 1000, heightPx = 1200)
        val viewportSize = IntSize(width = 400, height = 800)
        val input = TransformState(scale = 0.5f, offsetX = 9999f, offsetY = 9999f)

        // X: m=0.12·400=48, s·W+2m=500+96=596 > 400 → pan, P=200,
        //    min=200·0.5/0.5-48/0.5=104, max=1000-(400-200·0.5)/0.5+48/0.5=1000-600+96=496 →
        //    excessive offsetX 클램프 496.
        // Y: P=400, C=1200 → [-400, 800] → excessive offsetY 클램프 800 (배율 0.5 와 무관).
        assertRegime(document, viewportSize, input, expectedOffsetX = 496f, expectedOffsetY = 800f, expectedScale = 0.5f)
    }

    @Test
    fun `regime 6 -- X pan 경계 Y 주축 상한 -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 2000, heightPx = 2000)
        val viewportSize = IntSize(width = 800, height = 800)
        val input = TransformState(scale = 1.0f, offsetX = 9999f, offsetY = 9999f)

        // X: m=96, s·W+2m=2192 > 800 → pan, max=2000-800+96=1296.
        // Y: P=400, C=2000 → max=2000-400=1600.
        assertRegime(document, viewportSize, input, expectedOffsetX = 1296f, expectedOffsetY = 1600f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 7 -- scale 경계 MIN_SCALE(0-25) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 5000, heightPx = 5000)
        val viewportSize = IntSize(width = 1000, height = 1000)
        val input = TransformState(scale = TransformState.MIN_SCALE, offsetX = 99999f, offsetY = 99999f)

        // scale=0.25 는 이미 [MIN_SCALE, MAX_SCALE] 안 — coerceIn 무변경(경계값 통과).
        // X: m=0.12·1000=120, s·W+2m=1250+240=1490 > 1000 → pan, P=500,
        //    max=5000-(1000-500·0.75)/0.25+120/0.25=5000-2500+480=2980 → 클램프 2980.
        // Y: P=500, C=5000 → max=5000-500=4500 → 클램프 4500.
        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = 2980f,
            expectedOffsetY = 4500f,
            expectedScale = TransformState.MIN_SCALE
        )
    }

    @Test
    fun `regime 8 -- scale 경계 MAX_SCALE(4-0) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 500, heightPx = 500)
        val viewportSize = IntSize(width = 1000, height = 1000)
        val input = TransformState(scale = TransformState.MAX_SCALE, offsetX = 99999f, offsetY = 50f)

        // scale=4.0 은 이미 [MIN_SCALE, MAX_SCALE] 안 — coerceIn 무변경(경계값 통과).
        // X: m=120, s·W+2m=2000+240 > 1000 → pan, P=500,
        //    max=500-(1000-500·(1-4))/4+120/4=500-625+30=-95 → 클램프 -95.
        // Y: P=500, C=500 → [-500, 0], 입력 50 → 상한 0 (배율 4 와 무관).
        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = -95f,
            expectedOffsetY = 0f,
            expectedScale = TransformState.MAX_SCALE
        )
    }

    // ============================================================
    // 2 page fixture — regime 1~8 은 단일 페이지라 주축 누적 길이 C 가 첫 page 높이와 같다.
    // 아래 2 leg 은 2페이지 A4 fixture 로 C 가 누적 길이(2 × 1870.8661 + 페이지 사이 간격 54,000 / 5,715 = 9.448819 →
    // 3751.1811)임을 실측하며, 기대값은 손계산
    // 리터럴이다(함수 재호출로 기대를 만들지 않는다 — 독립 오라클).
    // ============================================================

    /**
     * 2p A4(누적 2 × 1870.8661 + 9.448819 = 3751.1811, 폭 1322.8346), viewport 2000×1000, scale=0.25 — 주축 상한
     * C − P = 3751.1811 − 500 = 3251.1811. 축소 배율에서도 주축 경계는 배율과 무관하다.
     */
    @Test
    fun `regime 9 -- 2페이지 축소 배율 Y 주축 상한 -- 이중 적용 동치`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val input = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f)

        // X: m=240, s·W+2m=330.7+480 ≤ 2000 → 중앙 수렴 (1322.8346-2000)/2 = -338.58267.
        // Y: P=500 → max = 3751.1811-500 = 3251.1811.
        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = -338.58267f,
            expectedOffsetY = 3251.1811f,
            expectedScale = 0.25f
        )
    }

    /**
     * 2p A4(누적 2 × 1870.8661 + 9.448819 = 3751.1811), viewport 2000×4000, scale=1.0 — 문서가 viewport 보다 짧아도 주축은
     * 수렴하지 않고 상한 C − P = 3751.1811 − 2000 = 1751.1811 에서 멈춘다.
     */
    @Test
    fun `regime 10 -- 2페이지 짧은 문서 Y 주축 상한 -- 이중 적용 동치`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 4000)
        val input = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 999_999f)

        // X: m=240, s·W+2m=1322.8+480 ≤ 2000 → 중앙 수렴 -338.58267.
        // Y: P=2000 → max = 3751.1811-2000 = 1751.1811.
        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = -338.58267f,
            expectedOffsetY = 1751.1811f,
            expectedScale = 1.0f
        )
    }

    // ============================================================
    // helper
    // ============================================================

    /**
     * `once = f(input)`, `twice = f(once)` 를 산출해 (a) `once` 가 leg 가 의도한 regime 리터럴과
     * 일치하는지(leg 확인 — 오라클은 문서화 산식의 손계산, 검증 대상 재호출 아님), (b) `twice == once`
     * 이중 적용 동치([TransformState] 구조적 동등성 — offset·scale·pivot 전 필드)를 단언한다.
     */
    private fun assertRegime(
        document: Document,
        viewportSize: IntSize,
        input: TransformState,
        expectedOffsetX: Float,
        expectedOffsetY: Float,
        expectedScale: Float
    ) {
        val once = viewportManager.constrainTransform(
            document = document,
            transformState = input,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertWithMessage(
            "leg 확인 — 1 회 적용 offsetX 가 손계산 리터럴과 다르다 (기대=$expectedOffsetX, " +
                "실측=${once.offsetX}) — regime 이 의도한 분기를 타지 않았을 수 있다."
        ).that(once.offsetX.toDouble()).isWithin(0.01).of(expectedOffsetX.toDouble())
        assertWithMessage(
            "leg 확인 — 1 회 적용 offsetY 가 손계산 리터럴과 다르다 (기대=$expectedOffsetY, " +
                "실측=${once.offsetY}) — regime 이 의도한 분기를 타지 않았을 수 있다."
        ).that(once.offsetY.toDouble()).isWithin(0.01).of(expectedOffsetY.toDouble())
        assertWithMessage(
            "leg 확인 — 1 회 적용 scale 이 손계산 리터럴과 다르다 (기대=$expectedScale, " +
                "실측=${once.scale})."
        ).that(once.scale.toDouble()).isWithin(0.0001).of(expectedScale.toDouble())

        val twice = viewportManager.constrainTransform(
            document = document,
            transformState = once,
            viewportSize = viewportSize,
            dpi = CoordinateSystem.DEFAULT_DPI
        )

        assertWithMessage(
            "이중 적용 동치 위반 — f(f(x)) != f(x) (once=$once, twice=$twice) — 재-clamp writer 를 " +
                "재적용해도 무해해야 한다는 안전성 전제가 깨진다."
        ).that(twice).isEqualTo(once)
    }

    private fun buildDocument(widthPx: Int, heightPx: Int): Document {
        val emuPerPx = 5_715L
        val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(
                pageSize = PageSize(
                    widthEmu = widthPx.toLong() * emuPerPx,
                    heightEmu = heightPx.toLong() * emuPerPx
                ),
                margins = PageMargins(left = 0L, top = 0L, right = 0L, bottom = 0L)
            ),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }

    /**
     * A4 portrait 2 PermanentPage Document 빌드 helper — regime 9·10 의 멀티페이지 fixture.
     * `ViewportManagerTest.buildTwoPagePortraitA4Document` 와 동형(A4 + `DEFAULT_40MM` margin).
     */
    private fun buildTwoPagePortraitA4Document(): Document {
        fun buildPage(): PermanentPage {
            val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            return PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize.A4,
                    margins = PageMargins.DEFAULT_40MM
                ),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = listOf(buildPage(), buildPage()), metadata = null)
    }
}
