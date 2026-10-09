package com.starpiece.docunote.presentation.compose.screens.editor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StrokeElement
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.LayoutEngineImpl
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.cache.LayoutCacheConfig
import com.starpiece.docunote.domain.layout.fixtures.MockSingleLineBreaker
import com.starpiece.docunote.domain.layout.fixtures.MockTextMeasurement
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.EditorCanvas
import com.starpiece.docunote.presentation.compose.screens.EditorCanvasTestTags
import com.starpiece.docunote.presentation.compose.screens.layers.CursorLayerTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.mockk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.testCreateStroke

/**
 * DOCUNOTE-252 커서 추종 스크롤 — [EditorCanvas] 직접 호스팅 guard-first 가드(D1~D6). 추종 결선이
 * 완료된 현재, 이 가드들은 GREEN 이며 실패는 프로덕션 추종·래치 동작의 회귀를 뜻한다.
 *
 * # 조립 경계 (DP-5 동형 — [EphemeralIdReflowNotificationGuardTest] 조립 재사용)
 *
 * Koin·[PageNavigationGuardHarness] 를 경유하지 않는다. `layoutEngine` 은 실 [LayoutEngineImpl]
 * (측정은 [MockTextMeasurement]/[MockSingleLineBreaker] — 모든 paragraph 를 정확히 1 줄로
 * 취급해 line-wrap 변수를 소거한다). `cursor` 는 [androidx.compose.runtime.MutableState] 로 두어
 * 커서 변화를 프레임 단위로 구동한다. `editorViewModel = null` 이라 [EditorInputLayer] 는
 * 호스팅되지 않는다(3-파라미터 `handwritingViewModel`/`cursor`/`editorViewModel` 동시 non-null 인
 * `EditorInputLayer` 진입 게이트) — 이 클래스는 gesture 를 전혀 쓰지 않고 state 대입으로만
 * 구동한다. [PageNavigationGuardHarness.hostEditor] 를 경유하지 않으므로 그 헬퍼가 여는
 * density=1.0 전제도 이 클래스는 스스로 봉인한다 — 각 leg 가 `setContent` 직후
 * [PageNavigationGuardHarness.assertDensityIsOne] 을 호출한다.
 *
 * # 판별자 — CONTENT_ANCHOR
 *
 * 폭([EditorCanvasTestTags.CONTENT_ANCHOR] 의 `localToRoot` size.width) 은 D1/D2 의 fit-scale
 * 래치 판별자, root Y 는 D3~D5 의 추종 판별자다. 페이지 기하는 [PageNavigationGuardHarness] 의
 * 400×900px(zero margin) 를 그대로 재사용한다(값만 참조 — 조립은 독립).
 *
 * # 진입 배치 · pan 경계 (scale 1)
 *
 * 진입 배치는 첫 page 세로 중앙 — offsetY = `(900 − viewportH)/2`(viewportH 1000 에서 −50) — 이고,
 * 세로 pan 경계는 `[−viewportH/2, cumulative − viewportH/2]`(화면 세로 중앙이 문서 안)다. 추종
 * 정렬값은 문서 안 밴드면 대개 이 경계 안이라 문서 첫 줄도 여백 p 를 남긴 채 정렬된다.
 *
 * # D5 전반의 arming 판별력 부재
 *
 * D5 전반("cursor 초기값을 이미 화면 밖(page[2]) 에 둔 마운트가 초기 배치(첫 page 세로 중앙)로 시작한다")은
 * 마운트 arming(규칙 2)을 실제로 제거한 대조군에서도 GREEN 으로 측정됐다 — 규칙 5(측정 게이트)가
 * 먼저 걸려, 이 direct-hosting 하네스에서는 첫 관측이 미측정 프레임에 오면 규칙 2 유무와 무관하게
 * write 가 없기 때문이다. 즉 D5 전반은 arming 판별자가 아니며 초기 배치 회귀의 안전망 역할만
 * 한다 — 판별력 복구(하네스 재설계)는 실기기 확인으로 이관한다.
 *
 * @see PageNavigationGuardHarness
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "mdpi")
class CaretFollowLatchGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val pageWidthPx = PageNavigationGuardHarness.PAGE_WIDTH_PX
    private val pageHeightPx = PageNavigationGuardHarness.PAGE_HEIGHT_PX

    private fun newLayoutEngine(): LayoutEngineImpl = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(singleLineHeight = 50_000L),
        cacheConfig = LayoutCacheConfig.default()
    )

    private fun px(emu: Long): Float = emu / PageNavigationGuardHarness.EMU_PER_PX.toFloat()

    /**
     * R11 공유 질의 봉인 — 같은 [layoutEngine] 인스턴스에 재질의한다. (a) rect.top == 0(첫 문단
     * 첫 줄) 전제를 단언하고 (b) lineHeight 를 실패 메시지에 남긴다.
     */
    private fun queryCaretRect(layoutEngine: LayoutEngine, document: Document, cursor: Cursor): RectEMU {
        val caret = layoutEngine.resolveCaretPosition(document, cursor.paragraphId, cursor.charOffset, cursor.affinity)
            ?: error("전제 — caret 해상 실패(cursor=$cursor)")
        val lineHeightEmu = caret.rect.bottom - caret.rect.top
        assertWithMessage(
            "전제(R11 공유 질의 봉인 a) — caret rect.top 이 0(첫 문단 첫 줄) 이 아니다(실측 top=" +
                "${caret.rect.top}, lineHeight=$lineHeightEmu EMU = ${px(lineHeightEmu)}px)"
        ).that(caret.rect.top).isEqualTo(0L)
        return caret.rect
    }

    private fun contentAnchorRoot(): Offset = composeTestRule
        .onNodeWithTag(EditorCanvasTestTags.CONTENT_ANCHOR)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero)

    /**
     * viewport(VIEWPORT_BOX) 의 root 기준 Y — Compose 테스트 root 컨테이너가 이 클래스의
     * `Box(requiredSize(...))` 를 root 원점(0,0)에 놓지 않을 수 있어([PageNavigationGuardHarness
     * .measureViewportRect] 를 hostEditor 계열이 쓰는 이유와 동형 사유 — 실측 없이 rootY=0 을
     * 전제하면 안 된다), offsetY=0 기준선을 이 값으로 매 테스트가 직접 실측한다.
     */
    private fun viewportRootY(): Float = composeTestRule
        .onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
        .fetchSemanticsNode().layoutInfo.coordinates.localToRoot(Offset.Zero).y

    /**
     * CONTENT_ANCHOR 의 화면(root) 상 실제 폭 — [PageNavigationGuardHarness.contentAnchorWidth]
     * 로 위임한다 (scale 1.0 → 400, scale 0.71556 → 286.22 로 실측 확인된 판별자, 상세 근거는
     * 하네스 KDoc 참조).
     */
    private fun contentAnchorWidth(): Float =
        PageNavigationGuardHarness.contentAnchorWidth(composeTestRule)

    /** 진입 배치 offsetY — 첫 page 세로 중앙(scale 1): `(PAGE_HEIGHT_PX − viewportH)/2`. */
    private fun entryOffsetY(viewportHeight: Float): Float = (pageHeightPx - viewportHeight) / 2f

    /** [EditorCanvasTestTags.VIEWPORT_BOX] 의 layout 단계 실측 높이(px) — D3/D5 의 1000f 손계산 리터럴 전제 검증용. */
    private fun viewportHeightPx(): Float = composeTestRule
        .onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
        .fetchSemanticsNode().size.height.toFloat()

    // ============================================================
    // D1 / D2 — fit-scale 래치 쌍
    // ============================================================

    @Test
    fun `D1 래치 — 추종 후 Box 리사이즈가 초기 center 를 재적용하지 않는다`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page0 = document.pages[0] as PermanentPage
        val page2 = document.pages[2] as PermanentPage

        var cursorState by mutableStateOf<Cursor?>(Cursor(paragraphId = page0.flow.paragraphs.first().id, charOffset = 0))
        var boxHeightPx by mutableStateOf(1000f)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = boxHeightPx.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursorState,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        // 여백 전제(C26) — p_L(=0.04×1000=40) 산식이 가정하는 scale=1 을 이 시점에서 봉인한다.
        PageNavigationGuardHarness.assertFitScaleIsOne(Rect(0f, 0f, 500f, 1000f))

        val viewportTop = viewportRootY()
        val rootBefore = contentAnchorRoot()
        // 초기 배치 offsetY = (900 − 1000)/2 = −50 → rootY = viewportTop + 50.
        val expectedEntryRootY = viewportTop - entryOffsetY(1000f)
        assertWithMessage(
            "전제 — 초기 배치 offsetY 가 −50(첫 page 세로 중앙) 이 아니다(viewportTop=$viewportTop, " +
                "기대 rootY=$expectedEntryRootY, 실측 rootY=${rootBefore.y})"
        ).that(rootBefore.y.toDouble()).isWithin(1.0).of(expectedEntryRootY.toDouble())

        // 추종 — 이 대입이 offsetY = 1800 + h − 1000 + 40 으로 이동시키고(p_L=0.04×1000=40 여백
        //   반영) userHasTransformed 를 래치한다.
        cursorState = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)
        composeTestRule.waitForIdle()
        val rect = queryCaretRect(layoutEngine, document, cursorState!!)
        val hPx = px(rect.bottom - rect.top)

        // Box 높이 리사이즈 — 래치가 성립했다면 초기 center 재적용을 막아 폭이 400 그대로여야 한다.
        boxHeightPx = 700f
        composeTestRule.waitForIdle()

        val widthAfter = contentAnchorWidth()
        assertWithMessage(
            "D1 — 추종 래치 부재로 Box 리사이즈가 초기 center 를 재적용했다(폭=$widthAfter, 기대 400, " +
                "h(px)=$hPx)"
        ).that(widthAfter.toDouble()).isWithin(1.0).of(400.0)
    }

    @Test
    fun `D2 무래치 — 여백 밴드 안 no-op 후 Box 리사이즈는 여전히 초기 center 를 재적용한다`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page0 = document.pages[0] as PermanentPage
        val page1 = document.pages[1] as PermanentPage

        var cursorState by mutableStateOf<Cursor?>(Cursor(paragraphId = page0.flow.paragraphs.first().id, charOffset = 0))
        var boxHeightPx by mutableStateOf(1200f)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = boxHeightPx.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursorState,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        // 여백 전제(C26) — p_L(=0.04×1200=48) 산식이 가정하는 scale=1 을 이 시점에서 봉인한다.
        PageNavigationGuardHarness.assertFitScaleIsOne(Rect(0f, 0f, 500f, 1200f))

        cursorState = Cursor(paragraphId = page1.flow.paragraphs.first().id, charOffset = 0)
        composeTestRule.waitForIdle()
        val rect = queryCaretRect(layoutEngine, document, cursorState!!)
        val hPx = px(rect.bottom - rect.top)
        // 술어가 "가시" 가 아니라 "여백 밴드 안" 이라, 이 전제도 진입 배치(offsetY = (900 − 1200)/2
        //   = −150)의 여백 밴드 [−150 + p_L, −150 + 1200 − p_L] = [−102, 1002](content px) 두 항으로
        //   재유도한다.
        assertWithMessage(
            "전제 — 밴드 top($pageHeightPx) 이 여백 밴드 top(-102) 이상이어야 한다"
        ).that(pageHeightPx).isAtLeast(-102f)
        assertWithMessage(
            "전제 — 밴드 [$pageHeightPx, ${pageHeightPx + hPx}] 가 여백 밴드 [-102, 1002] 안에 있어야 한다" +
                "(여백 밴드 안 no-op 전제, h=$hPx)"
        ).that(pageHeightPx + hPx).isAtMost(1002f)

        // 리사이즈 — Box 700. 이 지점의 p_L 은 0.04×700=28 이지만 heightFit=700×0.92/900≈0.71556<1
        //   이라 fitScale 은 더 이상 1 이 아니다(assertFitScaleIsOne 은 여기서 실패한다) — 이
        //   리사이즈의 목적은 오직 폭 재-fit 관측(무래치 재-fit)이며 여백 전제와 무관하다.
        boxHeightPx = 700f
        composeTestRule.waitForIdle()

        // 유도 과정(주석 전용, 오라클 값 아님) — heightFit = 700*MARGIN_FACTOR/900 ≈ 0.71556
        //   (< widthFit 500*MARGIN_FACTOR/400=1.15, < DEFAULT_SCALE 1.0) → expectedWidth =
        //   400*0.71556 ≈ 286.22. 오라클 자체는 이 손계산 리터럴로 고정한다(프로덕션 상수
        //   재유도 금지 — 값 사본이 아니라 손계산 실측치). Box 700 리사이즈 값이라 초기 높이
        //   1200 재배치와 무관하게 불변 — 286.4 로 "정정" 하면 RED 다.
        val expectedWidth = 286.22f
        val widthAfter = contentAnchorWidth()
        assertWithMessage(
            "D2 — 무래치 재-fit 폭이 기대($expectedWidth) 와 다르다(실측=$widthAfter) — 규칙 6" +
                "(여백 밴드 안 no-op) 은 자명 GREEN 이어야 한다(D1 과 쌍)."
        ).that(widthAfter.toDouble()).isWithin(1.0).of(expectedWidth.toDouble())
    }

    // ============================================================
    // D7 — IME 축 vs 분할화면 축 분리 (D12=B). 두 leg 은 동일 기하 축소(Box 1200→930)를 재는
    //   대조쌍이다 — imeShrinkPx 만 다르다. a 는 축소가 IME 원천(basis 불변 → 초기 center
    //   재적용 억제)이고, b 는 분할화면 원천(basis 도 함께 줄어 재-fit 이 살아 있어야 한다) 이다.
    //   R35 프레임 스큐는 이 leg(D7-a) 의 판별 범위 밖(실기기 M9″ 전용) — 이 테스트는 basis 값을
    //   직접 주입해 정적으로 검증하므로 애니메이션 프레임 간 스큐를 재현하지 않는다.
    // ============================================================

    @Test
    fun `D7-a IME 축 — Box 높이 1200에서 930으로 축소되며 imeShrinkPx 가 270이면 초기 center 가 재적용되지 않는다`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page0 = document.pages[0] as PermanentPage

        val cursorState = Cursor(paragraphId = page0.flow.paragraphs.first().id, charOffset = 0)
        var boxHeightPx by mutableStateOf(1200f)
        // 마운트 시점 0 — 실기기의 "축소와 imeShrinkPx 증분이 같은 프레임에서 함께 반영" 을
        //   재현하려면 마운트는 IME 없는 상태(0)여야 한다. 이후 리사이즈와 함께 270 으로 올린다.
        var imeShrinkPxState by mutableStateOf(0)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = boxHeightPx.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursorState,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    imeShrinkPx = { imeShrinkPxState }
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        // 여백 전제(C26) — basis(마운트 시점 1200+0=1200)가 실제 Box 높이(1200)와 일치하므로
        //   scale=1 전제가 D2 와 동형으로 성립한다.
        PageNavigationGuardHarness.assertFitScaleIsOne(Rect(0f, 0f, 500f, 1200f))

        // IME 표출 — 축소(1200→930)와 imeShrinkPx 증분(270)이 같은 리컴포지션에서 함께
        //   반영된다(basis = 930+270 = 1200, 마운트 시점과 불변).
        boxHeightPx = 930f
        imeShrinkPxState = 270
        composeTestRule.waitForIdle()

        val widthAfter = contentAnchorWidth()
        assertWithMessage(
            "D7-a — IME 축 재-fit 억제 실패(폭=$widthAfter, 기대 400.0) — basis(930+270=1200) 는 " +
                "축소 전후 마운트 시점(1200)과 동일해야 초기 center 가 재적용되지 않는다."
        ).that(widthAfter.toDouble()).isWithin(1.0).of(400.0)
    }

    @Test
    fun `D7-b 분할 축 대조군 — 동일 기하 축소는 imeShrinkPx 미주입 시 초기 center 를 재적용한다`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page0 = document.pages[0] as PermanentPage

        val cursorState = Cursor(paragraphId = page0.flow.paragraphs.first().id, charOffset = 0)
        var boxHeightPx by mutableStateOf(1200f)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = boxHeightPx.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursorState,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    // 분할화면 원천 — 캔버스가 IME 증분을 받지 않는다(기본값과 동치, 대조 목적상 명시).
                    imeShrinkPx = { 0 }
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        PageNavigationGuardHarness.assertFitScaleIsOne(Rect(0f, 0f, 500f, 1200f))

        // 리사이즈 — Box 930, imeShrinkPx 는 0 그대로라 basis 도 930 으로 함께 줄어든다.
        boxHeightPx = 930f
        composeTestRule.waitForIdle()

        // 유도 과정(주석 전용, 오라클 값 아님) — heightFit = 930*MARGIN_FACTOR/900 ≈ 0.95067
        //   (< widthFit 500*0.92/400=1.15, < DEFAULT_SCALE 1.0) → expectedWidth = 400*0.95067
        //   ≈ 380.27. 오라클 자체는 이 손계산 리터럴로 고정한다(프로덕션 상수 재유도 금지).
        val expectedWidth = 380.27f
        val widthAfter = contentAnchorWidth()
        assertWithMessage(
            "D7-b — 분할 축 대조군 재-fit 실패(폭=$widthAfter, 기대 $expectedWidth) — imeShrinkPx " +
                "미주입 축소는 D7-a 와 달리 재-fit 이 살아 있어야 한다."
        ).that(widthAfter.toDouble()).isWithin(1.0).of(expectedWidth.toDouble())
    }

    // ============================================================
    // D3 — D5=A 모드 게이트
    // ============================================================

    @Test
    fun `D3 D5=A 모드 게이트 — 모드 전환은 비발화, TextInput 복귀 후 키 변화는 추종한다`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page0 = document.pages[0] as PermanentPage
        val page2 = document.pages[2] as PermanentPage
        val page2Cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)

        var cursorState by mutableStateOf<Cursor?>(Cursor(paragraphId = page0.flow.paragraphs.first().id, charOffset = 0))
        var inputModeState by mutableStateOf<InputMode>(InputMode.ShapeDrawing)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = 1000.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = inputModeState,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursorState,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        val viewportTop = viewportRootY()
        assertWithMessage("전제 — VIEWPORT_BOX 실측 높이가 1000 이 아니다(실측=${viewportHeightPx()})")
            .that(viewportHeightPx()).isEqualTo(1000f)
        // 여백 전제(C26) — p_L(=0.04×1000=40) 산식이 가정하는 scale=1 을 봉인한다.
        PageNavigationGuardHarness.assertFitScaleIsOne(Rect(0f, 0f, 500f, 1000f))

        // 손글씨 모드에서 커서를 page[2] 로 옮긴다 — caret 은 렌더되지 않지만(비-TextInput),
        //   게이트(규칙 4)가 있다면 발화하지 않아야 한다.
        cursorState = page2Cursor
        composeTestRule.waitForIdle()
        // 진입 배치 offsetY = (900 − 1000)/2 = −50 → rootY = viewportTop + 50.
        val entryRootY = viewportTop - entryOffsetY(1000f)
        val rootAfterHandwritingCursorMove = contentAnchorRoot()
        assertWithMessage(
            "전제/자명 GREEN — 손글씨 모드에서 커서 이동만으로는 추종이 발화하지 않아야 한다(진입 offsetY=-50" +
                " 유지 기대, viewportTop=$viewportTop, 실측 rootY=${rootAfterHandwritingCursorMove.y})"
        ).that(rootAfterHandwritingCursorMove.y.toDouble()).isWithin(1.0).of(entryRootY.toDouble())

        // TextInput 복귀 — 모드 전환 자체는 비발화(D5=A 문면).
        inputModeState = InputMode.TextInput
        composeTestRule.waitForIdle()
        val rootAfterModeReturn = contentAnchorRoot()
        assertWithMessage(
            "자명 GREEN — TextInput 복귀(모드 전환 자체)는 추종을 발화하지 않아야 한다(기대 rootY=" +
                "$entryRootY, 실측 rootY=${rootAfterModeReturn.y})"
        ).that(rootAfterModeReturn.y.toDouble()).isWithin(1.0).of(entryRootY.toDouble())

        // 이후 키 변화(charOffset+1) — 후반.
        val rect = queryCaretRect(layoutEngine, document, page2Cursor)
        val hPx = px(rect.bottom - rect.top)
        cursorState = page2Cursor.copy(charOffset = 1)
        composeTestRule.waitForIdle()

        // bottom 정렬 + p_L(=0.04×1000=40) — 여백 밴드 아래로 이탈.
        val expectedOffsetY = 2 * pageHeightPx + hPx - 1000f + 40f
        val expectedRootY = viewportTop - expectedOffsetY
        val rootAfterKeyChange = contentAnchorRoot()
        assertWithMessage(
            "D3 후반 — TextInput 복귀 후 caret 키 변화(charOffset+1)에 추종이 발화하지 않았다(기대 " +
                "rootY=$expectedRootY, 실측=${rootAfterKeyChange.y})"
        ).that(rootAfterKeyChange.y.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // D4 — 점프 후 첫 입력 (AC3-b)
    // ============================================================

    @Test
    fun `D4 점프 후 첫 입력 — 점프 자체는 비발화, 이후 커서 변화가 추종한다`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page0 = document.pages[0] as PermanentPage
        val page2 = document.pages[2] as PermanentPage

        // 마운트 커서 = page2 첫 문단(D1 동형 — 규칙 2 arming 은 마운트에서 이 키로 소진된다).
        //   "후반"에서 page0 첫 문단으로 바꿔야 caretFollowKey 가 실제로 변화해 effect 가
        //   재시작한다 — 마운트 커서를 page0 으로 두면 "후반"이 같은 값 재대입이 되어(data class
        //   구조적 동등성상 mutableStateOf 가 무변경으로 취급) effect 가 전혀 재시작하지 않는다.
        var cursorState by mutableStateOf<Cursor?>(Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0))
        var pageJumpRequestState by mutableStateOf<PageId?>(null)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = 1000.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursorState,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null,
                    pageJumpRequest = pageJumpRequestState,
                    onPageJumpHandled = { pageJumpRequestState = null }
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        val viewportTop = viewportRootY()

        // 점프가 caret 키(rect)를 바꾸지 않는다는 사실은 queryCaretRect 가 불변 document 값과
        //   변하지 않은 cursorState 만 읽는 순수 질의라 정의상 성립한다(별도 단언은 판별력 0 —
        //   vacuous) — 판별력은 아래 점프 offsetY 손계산 리터럴 단언이 담당한다.
        queryCaretRect(layoutEngine, document, cursorState!!)

        pageJumpRequestState = page2.id
        composeTestRule.waitForIdle()

        // 손계산 — JUMP-Y = pageTop(2)=1800 + (900-1000)/2 = 1750. 세로 pan 경계
        //   [−500, 2700 − 500 = 2200] 안이라 clamp 비접촉 — 마지막 page 도 세로 중앙.
        val expectedJumpOffsetY = 1750f
        val expectedRootYAfterJump = viewportTop - expectedJumpOffsetY
        val rootAfterJump = contentAnchorRoot()
        assertWithMessage(
            "전반 자명 GREEN — 점프 offsetY 가 손계산(page[2] 세로 중앙 1750) 과 다르다(viewportTop=" +
                "$viewportTop, rootY 기대=$expectedRootYAfterJump, 실측=${rootAfterJump.y})"
        ).that(rootAfterJump.y.toDouble()).isWithin(1.0).of(expectedRootYAfterJump.toDouble())

        // 후반 — 커서를 page[0] 첫 문단으로 변경. top 정렬 offsetY = px(rect.top) − p_L = 0 − 40 = −40
        //   (세로 pan 하한 −500 보다 높아 여백이 그대로 남는다). 점프값(1750)과의 판별이 이 leg 의
        //   실제 판별력이다.
        cursorState = Cursor(paragraphId = page0.flow.paragraphs.first().id, charOffset = 0)
        composeTestRule.waitForIdle()

        val expectedRootYAfterCursorChange = viewportTop - (-40f)
        val rootAfterCursorChange = contentAnchorRoot()
        assertWithMessage(
            "D4 후반 — 점프 후 첫 커서 변화(page0 첫 문단)에 추종이 발화하지 않았다(기대 offsetY=-40 →" +
                " rootY=$expectedRootYAfterCursorChange, 실측=${rootAfterCursorChange.y})"
        ).that(rootAfterCursorChange.y.toDouble()).isWithin(1.0).of(expectedRootYAfterCursorChange.toDouble())
    }

    // ============================================================
    // D5 — 마운트 arming (AC3-e)
    // ============================================================

    @Test
    fun `D5 마운트 arming — 초기 배치가 첫 관측을 소유하고 이후 키 변화가 추종한다`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page2 = document.pages[2] as PermanentPage
        val page2Cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)

        var cursorState by mutableStateOf<Cursor?>(page2Cursor)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = 1000.dp)) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursorState,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)
        val viewportTop = viewportRootY()
        assertWithMessage("전제 — VIEWPORT_BOX 실측 높이가 1000 이 아니다(실측=${viewportHeightPx()})")
            .that(viewportHeightPx()).isEqualTo(1000f)
        // 여백 전제(C26) — p_L(=0.04×1000=40) 산식이 가정하는 scale=1 을 봉인한다.
        PageNavigationGuardHarness.assertFitScaleIsOne(Rect(0f, 0f, 500f, 1000f))

        // 전반 — 마운트 시점 커서가 이미 page[2](화면 밖) 라도 초기 배치(첫 page 세로 중앙,
        //   offsetY = (900 − 1000)/2 = −50)로 시작해야 한다.
        //   마운트 arming(규칙 2)을 실제로 제거한 대조군에서도 이 단언은 GREEN 으로 측정됐다 —
        //   규칙 5(측정 게이트)가 먼저 걸려 규칙 2 유무와 무관한 안전망이다(클래스 KDoc 참조).
        val rootAfterMount = contentAnchorRoot()
        val entryRootY = viewportTop - entryOffsetY(1000f)
        assertWithMessage(
            "D5 전반 — 마운트 직후 offsetY 가 -50(rootY=$entryRootY) 이 아니다(실측=" +
                "${rootAfterMount.y}) — 규칙 2(arming) 회귀 시 page[2] 밴드로 따라간다."
        ).that(rootAfterMount.y.toDouble()).isWithin(1.0).of(entryRootY.toDouble())

        // 후반 — charOffset+1. bottom 정렬 + p_L(=0.04×1000=40).
        val rect = queryCaretRect(layoutEngine, document, page2Cursor)
        val hPx = px(rect.bottom - rect.top)
        cursorState = page2Cursor.copy(charOffset = 1)
        composeTestRule.waitForIdle()

        val expectedOffsetY = 2 * pageHeightPx + hPx - 1000f + 40f
        val expectedRootY = viewportTop - expectedOffsetY
        val rootAfterKeyChange = contentAnchorRoot()
        assertWithMessage(
            "D5 후반 — 마운트 이후 첫 키 변화(charOffset+1)에 추종이 발화하지 않았다(기대 rootY=" +
                "$expectedRootY, 실측=${rootAfterKeyChange.y})"
        ).that(rootAfterKeyChange.y.toDouble()).isWithin(1.0).of(expectedRootY.toDouble())
    }

    // ============================================================
    // D6 — R15 비-TextInput 무해
    // ============================================================

    @Test
    fun `D6 R15 비-TextInput 무해 — overlay 추가에 크래시 0 · rootY 불변 · caret 노드 부재`() {
        val layoutEngine = newLayoutEngine()
        val document = layoutEngine.layoutDocument(PageNavigationGuardHarness.buildStaticDocument(3))
        val page2 = document.pages[2] as PermanentPage
        val cursor = Cursor(paragraphId = page2.flow.paragraphs.first().id, charOffset = 0)

        var documentState by mutableStateOf(document)
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)

        composeTestRule.setContent {
            Box(Modifier.requiredSize(width = 500.dp, height = 1000.dp)) {
                EditorCanvas(
                    document = documentState,
                    inputMode = InputMode.ShapeDrawing,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    handwritingViewModel = null,
                    cursor = cursor,
                    editorViewModel = null,
                    layoutEngine = layoutEngine,
                    shapeViewModel = null,
                    imageViewModel = null,
                    elementControllers = null,
                    shapeRenderer = null,
                    imageRenderer = null
                )
            }
        }
        composeTestRule.waitForIdle()
        PageNavigationGuardHarness.assertDensityIsOne(composeTestRule)

        val rootBefore = contentAnchorRoot()
        assertWithMessage("caret 노드가 부재해야 한다").that(
            composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS).fetchSemanticsNodes()
        ).isEmpty()

        val overlayStroke = testCreateStroke(
            points = listOf(
                StrokePoint(x = 0L, y = 0L, pressure = 0.5f),
                StrokePoint(x = 5_000L, y = 5_000L, pressure = 0.5f)
            ),
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2f
        )
        val page0 = documentState.pages[0] as PermanentPage
        val overlaidPage0 = PermanentPage(
            id = page0.id,
            pageSettings = page0.pageSettings,
            overlays = page0.overlays + overlayStroke,
            flow = page0.flow,
            ephemeralPageIds = page0.ephemeralPageIds
        )
        documentState = Document(
            id = documentState.id,
            pages = documentState.pages.map { if (it.id == page0.id) overlaidPage0 else it },
            metadata = documentState.metadata
        )
        composeTestRule.waitForIdle()

        val rootAfter = contentAnchorRoot()
        assertWithMessage(
            "D6 — overlay 추가 후 rootY 가 바뀌었다(불변 기대, 실측 전=${rootBefore.y} 후=" +
                "${rootAfter.y})"
        ).that(rootAfter.y.toDouble()).isWithin(1.0).of(rootBefore.y.toDouble())
        assertWithMessage("caret 노드가 부재해야 한다").that(
            composeTestRule.onAllNodesWithTag(CursorLayerTestTags.CARET_CANVAS).fetchSemanticsNodes()
        ).isEmpty()
    }
}
