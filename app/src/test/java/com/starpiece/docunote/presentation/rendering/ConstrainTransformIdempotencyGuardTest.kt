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
 * `ViewportManagerTest.kt:305-319` (``constrainTransform overload preserves valid scale
 * (idempotent)``) 와의 차이:
 *
 * 1. 기존 테스트는 **정상 입력 1 점**(scale=1.5, offset=0)의 scale 보존만 재는 단일 leg 다.
 *    본 클래스는 **X 2분기(중앙 수렴 / pan 경계) × Y 3분기(문서 전체 중앙(단일 페이지 fixture 라 값 동일) / degenerate band /
 *    pan 경계) regime 매트릭스** 6 leg 를 각각 재현한다.
 * 2. 기존 테스트는 scale clamp 경계를 다루지 않는다. 본 클래스는 `MIN_SCALE`(0.25)·`MAX_SCALE`
 *    (4.0) **정확한 경계값**에서도 재는 2 leg 를 추가한다(단, [TransformState] 의 `init` invariant
 *    가 경계 밖 scale 생성 자체를 차단하므로 — `ViewportManagerTest.kt:66-74` — "경계값에서" 이지
 *    "경계 밖 입력을" 이 아니다).
 * 3. 기존 테스트는 scale **보존**(`constrained.scale == input.scale`)만 잰다. 본 클래스는
 *    **이중 적용 동치**(`f(f(x)) == f(x)`, `scale`/`offsetX`/`offsetY`/`pivotX`/`pivotY` 전 필드
 *    — [TransformState] 는 data class 이므로 구조적 동등성 1 회 비교로 전 필드를 포괄한다) 를 잰다.
 *
 * 기존 테스트는 폐기하지 않는다(둘 다 존치 — 서로 다른 축의 회귀 가드).
 *
 * # 오라클
 *
 * 각 leg 의 "본 단언"(regime 이 실제로 그 leg 가 의도한 분기를 탔음을 확인하는 leg 확인 단언)은
 * `ViewportManagerImpl.constrainTransform` 문서화된 산식(`ViewportManager.kt:252-322` KDoc)의
 * 손계산 리터럴이다 — 검증 대상 함수를 재호출해 기대값을 얻지 않는다. 이중 적용 동치 자체는
 * `once`/`twice` 두 산출물의 [TransformState] 데이터 클래스 구조적 동등성 비교로, 별도 리터럴이
 * 불필요하다(f 자신을 두 번 호출한 결과를 서로 비교하는 것이지, f 의 기대값을 f 로 유도하는
 * 것이 아니다).
 *
 * # 페이지 치수 — px 정확 EMU 환산
 *
 * `DEFAULT_DPI`(160) 에서 1px = 914_400/160 = 5_715 EMU (정수) 이므로, 모든 fixture 폭·높이를
 * px 정수로 고르면 EMU 환산·역환산이 부동소수 오차 없이 정확하다 — 각 leg 의 손계산도 정수/단순
 * 이진분수(½·¼·¾) 연산만으로 구성해(부동소수 정밀도 손실 없음) `isWithin` 관용 오차를 명목상으로만
 * 둔다.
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
     * | # | X | Y | scale |
     * |---|---|---|---|
     * | 1 | 중앙 수렴 | 문서 전체 중앙(단일 페이지 fixture 라 값 동일) | 1.0 |
     * | 2 | 중앙 수렴 | degenerate band | 0.5 |
     * | 3 | 중앙 수렴 | pan 경계 | 1.0 |
     * | 4 | pan 경계 | 문서 전체 중앙(단일 페이지 fixture 라 값 동일) | 1.0 |
     * | 5 | pan 경계 | degenerate band | 0.5 |
     * | 6 | pan 경계 | pan 경계 | 1.0 |
     * | 7 (scale 경계) | pan 경계 | pan 경계 | 0.25 (MIN_SCALE) |
     * | 8 (scale 경계) | pan 경계 | 문서 전체 중앙(단일 페이지 fixture 라 값 동일) | 4.0 (MAX_SCALE) |
     */

    @Test
    fun `regime 1 -- X 중앙 수렴 Y 문서 전체 중앙(단일 페이지 fixture 라 값 동일) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 800, heightPx = 300)
        val viewportSize = IntSize(width = 2000, height = 2000)
        val input = TransformState(scale = 1.0f, offsetX = -100f, offsetY = -100f)

        // X: content(800) < viewport(2000) → 중앙 수렴 (800-2000)/2 = -600.
        // Y: cumulative(300) < viewport(2000) → 문서 전체 중앙(단일 페이지 fixture 라 값 동일) (300-2000)/2 = -850.
        assertRegime(document, viewportSize, input, expectedOffsetX = -600f, expectedOffsetY = -850f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 2 -- X 중앙 수렴 Y degenerate band -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 500, heightPx = 1200)
        val viewportSize = IntSize(width = 2000, height = 800)
        val input = TransformState(scale = 0.5f, offsetX = 50f, offsetY = 50f)

        // X: visibleW=2000/0.5=4000, content(500)<4000 → 중앙 수렴 (500-2000)/2 = -750.
        // Y: minOffsetY=400*0.5/0.5=400, maxOffsetY=1200-(800-400*0.5)/0.5=1200-1200=0
        //    → min(400) > max(0) → degenerate → 문서 전체 중앙(단일 페이지 fixture 라 값 동일) (1200-800)/2 = 200.
        assertRegime(document, viewportSize, input, expectedOffsetX = -750f, expectedOffsetY = 200f, expectedScale = 0.5f)
    }

    @Test
    fun `regime 3 -- X 중앙 수렴 Y pan 경계 -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 500, heightPx = 2000)
        val viewportSize = IntSize(width = 2000, height = 800)
        val input = TransformState(scale = 1.0f, offsetX = 50f, offsetY = 9999f)

        // X: visibleW=2000, content(500)<2000 → 중앙 수렴 (500-2000)/2 = -750.
        // Y: cumulative(2000)≥viewport(800) → pan, minOffsetY=0, maxOffsetY=2000-800=1200 →
        //    excessive offsetY 클램프 1200.
        assertRegime(document, viewportSize, input, expectedOffsetX = -750f, expectedOffsetY = 1200f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 4 -- X pan 경계 Y 문서 전체 중앙(단일 페이지 fixture 라 값 동일) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 2000, heightPx = 300)
        val viewportSize = IntSize(width = 800, height = 2000)
        val input = TransformState(scale = 1.0f, offsetX = 9999f, offsetY = 50f)

        // X: visibleW=800, content(2000)≥800 → pan, minOffsetX=0, maxOffsetX=2000-800=1200 →
        //    excessive offsetX 클램프 1200.
        // Y: cumulative(300)<viewport(2000) → 문서 전체 중앙(단일 페이지 fixture 라 값 동일) (300-2000)/2 = -850.
        assertRegime(document, viewportSize, input, expectedOffsetX = 1200f, expectedOffsetY = -850f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 5 -- X pan 경계 Y degenerate band -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 1000, heightPx = 1200)
        val viewportSize = IntSize(width = 400, height = 800)
        val input = TransformState(scale = 0.5f, offsetX = 9999f, offsetY = 9999f)

        // X: visibleW=400/0.5=800, content(1000)≥800 → pan, pivotX=200,
        //    minOffsetX=200*0.5/0.5=200, maxOffsetX=1000-(400-200*0.5)/0.5=1000-600=400 →
        //    excessive offsetX 클램프 400.
        // Y: minOffsetY=400*0.5/0.5=400, maxOffsetY=1200-(800-400*0.5)/0.5=1200-1200=0
        //    → degenerate → 문서 전체 중앙(단일 페이지 fixture 라 값 동일) (1200-800)/2 = 200.
        assertRegime(document, viewportSize, input, expectedOffsetX = 400f, expectedOffsetY = 200f, expectedScale = 0.5f)
    }

    @Test
    fun `regime 6 -- X pan 경계 Y pan 경계 -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 2000, heightPx = 2000)
        val viewportSize = IntSize(width = 800, height = 800)
        val input = TransformState(scale = 1.0f, offsetX = 9999f, offsetY = 9999f)

        // X: visibleW=800, content(2000)≥800 → pan, minOffsetX=0, maxOffsetX=2000-800=1200.
        // Y: cumulative(2000)≥viewport(800) → pan, minOffsetY=0, maxOffsetY=2000-800=1200.
        // 양축 모두 excessive offset → 클램프 1200.
        assertRegime(document, viewportSize, input, expectedOffsetX = 1200f, expectedOffsetY = 1200f, expectedScale = 1.0f)
    }

    @Test
    fun `regime 7 -- scale 경계 MIN_SCALE(0-25) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 5000, heightPx = 5000)
        val viewportSize = IntSize(width = 1000, height = 1000)
        val input = TransformState(scale = TransformState.MIN_SCALE, offsetX = 99999f, offsetY = 99999f)

        // scale=0.25 는 이미 [MIN_SCALE, MAX_SCALE] 안 — coerceIn 무변경(경계값 통과).
        // X/Y 대칭(정사각 content·viewport): visibleW=1000/0.25=4000, content(5000)≥4000 → pan,
        //   pivot=500, minOffset=500*0.75/0.25=1500, maxOffset=5000-(1000-500*0.75)/0.25
        //   =5000-2500=2500 → excessive offset 클램프 2500 (양축 동형).
        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = 2500f,
            expectedOffsetY = 2500f,
            expectedScale = TransformState.MIN_SCALE
        )
    }

    @Test
    fun `regime 8 -- scale 경계 MAX_SCALE(4-0) -- 이중 적용 동치`() {
        val document = buildDocument(widthPx = 500, heightPx = 500)
        val viewportSize = IntSize(width = 1000, height = 1000)
        val input = TransformState(scale = TransformState.MAX_SCALE, offsetX = 99999f, offsetY = 50f)

        // scale=4.0 은 이미 [MIN_SCALE, MAX_SCALE] 안 — coerceIn 무변경(경계값 통과).
        // X: visibleW=1000/4=250, content(500)≥250 → pan, pivotX=500,
        //    minOffsetX=500*(1-4)/4=-375, maxOffsetX=500-(1000-500*(-3))/4=500-625=-125 →
        //    excessive offsetX 클램프 -125.
        // Y: cumulative(500)<viewport(1000, raw — scale 무관) → 문서 전체 중앙(단일 페이지 fixture 라 값 동일) (500-1000)/2=-250.
        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = -125f,
            expectedOffsetY = -250f,
            expectedScale = TransformState.MAX_SCALE
        )
    }

    // ============================================================
    // D8 — 축소 degeneracy 밴드 수렴값(문서 전체 세로 중앙)의 이중 적용 동치 (신설 (e)).
    //
    // regime 1~8 은 전건 단일 페이지 fixture([buildDocument]) 라 D8 이 바꾼 멀티페이지 수렴값
    // 산식을 실측하지 못한다(단일 페이지는 cumulative == firstPage 라 값이 우연히 같다). 아래
    // 2 leg 은 2페이지 A4 fixture 로 퇴화 갈래·raw 갈래 각각에서 f(f(x)) == f(x) 를 실측하며,
    // 기대값은 `ViewportManagerTest`의 D8 신설 (a)·(c) 리터럴과 교차한다(함수 재호출로 기대를
    // 만들지 않는다 — 독립 오라클).
    // ============================================================

    /**
     * 신설 (e)-① 퇴화 갈래(scale-dependent degenerate band) 멱등 — 2p A4(cumulative
     * 3741.7322), viewport 2000×1000, scale=0.25. 수렴값 = (3741.7322−1000)/2 = 1370.8661
     * (`ViewportManagerTest`
     * `constrainTransform degenerate band shows whole document with symmetric screen margin`
     * (a) 리터럴과 교차). `once` 가 이미 수렴 상수이므로 `twice` 는 그대로 항등이어야 한다.
     */
    @Test
    fun `regime 9 -- 퇴화 갈래 문서 전체 중앙 수렴값 -- 이중 적용 동치`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 1000)
        val input = TransformState(scale = 0.25f, offsetX = 0f, offsetY = 999_999f)

        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = -338.58267f,
            expectedOffsetY = 1370.8661f,
            expectedScale = 0.25f
        )
    }

    /**
     * 신설 (e)-② raw 갈래(`cumulativeContentHeightPx < viewportHeightPx`, scale 무관) 멱등 —
     * 2p A4(cumulative 3741.7322), viewport 2000×4000, scale=1.0. 수렴값 =
     * (3741.7322−4000)/2 = −129.1339 (`ViewportManagerTest`
     * `constrainTransform raw branch multipage converges to document center with symmetric margin`
     * (c) 리터럴과 교차).
     */
    @Test
    fun `regime 10 -- raw 갈래 문서 전체 중앙 수렴값 -- 이중 적용 동치`() {
        val document = buildTwoPagePortraitA4Document()
        val viewportSize = IntSize(width = 2000, height = 4000)
        val input = TransformState(scale = 1.0f, offsetX = 0f, offsetY = 999_999f)

        assertRegime(
            document,
            viewportSize,
            input,
            expectedOffsetX = -338.58267f,
            expectedOffsetY = -129.1339f,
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
            "이중 적용 동치 위반 — f(f(x)) != f(x) (once=$once, twice=$twice) — 재-clamp effect 를 " +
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
     * A4 portrait 2 PermanentPage Document 빌드 helper — regime 9·10(D8 신설 (e))의 멀티페이지
     * 수렴값 fixture. `ViewportManagerTest.buildTwoPagePortraitA4Document` 와 동형(A4 +
     * `DEFAULT_40MM` margin) — 두 파일이 같은 fixture 로 같은 리터럴을 교차 검증한다.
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
