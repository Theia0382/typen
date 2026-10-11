package com.starpiece.docunote.presentation.compose.shape

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.screens.layers.ShapeLayer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.shape.fixtures.makeShapeElement
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import com.starpiece.docunote.domain.document.body.MemoryBodyStore
import com.google.common.truth.Truth.assertWithMessage

/**
 * ShapeLayer Compose UI 테스트
 *
 * ShapeLayer Composable이 다양한 상태에서 올바르게 렌더링되는지 검증합니다.
 * Compose Test Rule을 사용하여 ShapeLayer를 독립적으로 테스트합니다.
 *
 * 테스트 범위:
 * - liveShapeState null/non-null 시 렌더링 여부
 * - selectedShapeElement null/non-null 시 핸들 렌더링 여부
 * - 기본 레이아웃 검증 (fillMaxSize)
 *
 * 제약 사항:
 * - Canvas 내부 렌더링의 정확성은 ShapeRenderingTest에서 검증
 * - 본 테스트는 Compose 레이어 구성과 상태 전달이 올바른지 검증
 */
@RunWith(AndroidJUnit4::class)
class ShapeLayerTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    /**
     * 테스트용 ShapeRendererImpl 생성
     *
     * Instrumentation 환경의 DPI를 사용하여 ShapeRendererImpl을 생성합니다.
     */
    private fun createTestRenderer(): ShapeRendererImpl {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dpi = context.resources.displayMetrics.density * 160f
        return ShapeRendererImpl(dpi)
    }

    /** ephemeral-body render 에 전달하는 테스트용 RenderMediaContext(Screen 매체). */
    private fun testMediaContext(): RenderMediaContext {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dpi = context.resources.displayMetrics.density * 160f
        return RenderMediaContext(target = RenderTarget.Screen, dpi = dpi, bodies = MemoryBodyStore())
    }

    // ========================================================================
    // Test 1: ShapeLayer 기본 표시
    // ========================================================================

    /**
     * ShapeLayer가 Compose 트리에 정상적으로 배치되는지 검증
     *
     * Given: liveShapeState=null, selectedShapeElement=null (아무것도 그릴 필요 없음)
     * When: ShapeLayer를 Compose 트리에 배치
     * Then: ShapeLayer가 표시됨 (Canvas는 비어 있지만 레이아웃은 존재)
     */
    @Test
    fun shapeLayer_emptyState_displaysWithoutCrash() {
        val renderer = createTestRenderer()

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = { null },
                    liveShapeOwnerPageOriginContentPx = null,
                    selectedShapeElement = { null },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }

        composeTestRule.onNodeWithTag("container").assertIsDisplayed()
    }

    // ========================================================================
    // Test 2: liveShapeState 전달 시 크래시 없이 렌더링
    // ========================================================================

    /**
     * liveShapeState가 non-null일 때 ShapeLayer가 크래시 없이 렌더링
     *
     * Given: RECTANGLE 프리뷰 상태의 liveShapeState
     * When: ShapeLayer에 전달하여 렌더링
     * Then: 크래시 없이 Composable이 표시됨
     */
    @Test
    fun shapeLayer_withLiveShape_rendersWithoutCrash() {
        val renderer = createTestRenderer()
        val liveState = LiveShapeState(
            shapeType = ShapeType.RECTANGLE,
            start = PointEMU(100000, 100000),
            end = PointEMU(400000, 400000),
            style = ShapeStyle.DEFAULT,
            ownerPageId = PageId.generate()
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = { liveState },
                    liveShapeOwnerPageOriginContentPx = PointPx.ORIGIN,
                    selectedShapeElement = { null },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }

        composeTestRule.onNodeWithTag("container").assertIsDisplayed()
    }

    // ========================================================================
    // Test 3: selectedShapeElement 전달 시 핸들 렌더링
    // ========================================================================

    /**
     * selectedShapeElement가 non-null일 때 핸들이 크래시 없이 렌더링
     *
     * Given: 선택된 RECTANGLE ShapeElement
     * When: ShapeLayer에 전달하여 렌더링
     * Then: 크래시 없이 Composable이 표시됨
     */
    @Test
    fun shapeLayer_withSelectedShape_rendersHandlesWithoutCrash() {
        val renderer = createTestRenderer()
        val selectedShape = makeShapeElement(
            type = ShapeType.RECTANGLE,
            vertices = listOf(PointEMU(200000, 200000), PointEMU(600000, 600000)),
            style = ShapeStyle.DEFAULT
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = { null },
                    liveShapeOwnerPageOriginContentPx = null,
                    selectedShapeElement = { selectedShape },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }

        composeTestRule.onNodeWithTag("container").assertIsDisplayed()
    }

    // ========================================================================
    // Test 4: liveShape + selectedShape 동시 상태
    // ========================================================================

    /**
     * liveShapeState와 selectedShapeElement가 동시에 non-null인 경우
     *
     * Given: 실시간 ELLIPSE 프리뷰 + 선택된 RECTANGLE
     * When: ShapeLayer에 둘 다 전달
     * Then: 크래시 없이 렌더링 (두 상태가 동시에 표시)
     */
    @Test
    fun shapeLayer_bothLiveAndSelected_rendersWithoutCrash() {
        val renderer = createTestRenderer()

        val liveState = LiveShapeState(
            shapeType = ShapeType.ELLIPSE,
            start = PointEMU(100000, 100000),
            end = PointEMU(300000, 300000),
            style = ShapeStyle.DEFAULT,
            ownerPageId = PageId.generate()
        )

        val selectedShape = makeShapeElement(
            type = ShapeType.RECTANGLE,
            vertices = listOf(PointEMU(400000, 400000), PointEMU(700000, 700000)),
            style = ShapeStyle.DEFAULT
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = { liveState },
                    liveShapeOwnerPageOriginContentPx = PointPx.ORIGIN,
                    selectedShapeElement = { selectedShape },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }

        composeTestRule.onNodeWithTag("container").assertIsDisplayed()
    }

    // ========================================================================
    // Test 5: TransformState 적용
    // ========================================================================

    /**
     * TransformState (zoom/pan)가 적용된 상태에서 크래시 없이 렌더링
     *
     * Given: 2배 줌 + 오프셋이 적용된 TransformState
     * When: ShapeLayer에 전달하여 렌더링
     * Then: 크래시 없이 Composable이 표시됨
     */
    @Test
    fun shapeLayer_withTransformState_rendersWithoutCrash() {
        val renderer = createTestRenderer()

        val liveState = LiveShapeState(
            shapeType = ShapeType.LINE,
            start = PointEMU(100000, 100000),
            end = PointEMU(500000, 500000),
            style = ShapeStyle.DEFAULT,
            ownerPageId = PageId.generate()
        )

        val transformState = TransformState(
            scale = 2.0f,
            offsetX = 50f,
            offsetY = 30f
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = { liveState },
                    liveShapeOwnerPageOriginContentPx = PointPx.ORIGIN,
                    selectedShapeElement = { null },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = transformState,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }

        composeTestRule.onNodeWithTag("container").assertIsDisplayed()
    }

    // ========================================================================
    // Test 6: 모든 ShapeType 프리뷰 렌더링
    // ========================================================================

    /**
     * 6가지 ShapeType 각각에 대한 liveShape 프리뷰가 크래시 없이 렌더링
     *
     * Given: 각 ShapeType의 LiveShapeState
     * When: ShapeLayer에 순차적으로 전달 — 한 composition 에서 도형 종류 상태를 바꿔 다시 그린다(테스트 규칙은 한 테스트에서
     *   setContent 를 한 번만 허용한다)
     * Then: 모든 타입에서 크래시 없이 표시되고 그려짐 — 컨테이너 태그가 종류를 담으므로 태그 단언은 그 종류로 다시
     *   구성(recompose)됐음을 확인하고, 종류마다 captureToImage(draw 를 강제한다 — 테스트의 idle 은 draw 를 기다리지
     *   않는다)로 캡처한 화면에 본체 선(검정) 픽셀이 있음을 단언해 그 종류의 프리뷰가 실제로 그려졌음을 확인한다
     *   (기본 스타일의 선은 검정이고 6 종 모두 선을 그린다)
     */
    @Test
    fun shapeLayer_allShapeTypes_renderWithoutCrash() {
        val renderer = createTestRenderer()
        val current = mutableStateOf(ShapeType.entries.first())

        composeTestRule.setContent {
            val type = current.value
            MeasurementSurface("container_${type.name}") {
                ShapeLayer(
                    liveShapeState = {
                        LiveShapeState(
                            shapeType = type,
                            start = PointEMU(100000, 100000),
                            end = PointEMU(400000, 400000),
                            style = ShapeStyle.DEFAULT,
                            ownerPageId = PageId.generate()
                        )
                    },
                    liveShapeOwnerPageOriginContentPx = PointPx.ORIGIN,
                    selectedShapeElement = { null },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer_${type.name}")
                )
            }
        }

        for (type in ShapeType.entries) {
            composeTestRule.runOnIdle { current.value = type }
            composeTestRule.onNodeWithTag("container_${type.name}").assertIsDisplayed()
            assertWithMessage("${type.name} 프리뷰를 그린 화면에 본체 선 픽셀이 없다")
                .that(bodyPixelBounds("container_${type.name}")).isNotNull()
        }
    }

    // ========================================================================
    // Test 7: 선형 도형 핸들 렌더링
    // ========================================================================

    /**
     * LINE/ARROW 도형 선택 시 LINE_START/LINE_END 핸들이 크래시 없이 렌더링
     *
     * Given: 선택된 LINE ShapeElement
     * When: ShapeLayer에 전달하여 렌더링
     * Then: 크래시 없이 Composable이 표시됨
     */
    @Test
    fun shapeLayer_lineShapeHandles_rendersWithoutCrash() {
        val renderer = createTestRenderer()
        val lineShape = makeShapeElement(
            type = ShapeType.LINE,
            vertices = listOf(PointEMU(100000, 300000), PointEMU(500000, 300000)),
            style = ShapeStyle.DEFAULT
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = { null },
                    liveShapeOwnerPageOriginContentPx = null,
                    selectedShapeElement = { lineShape },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }

        composeTestRule.onNodeWithTag("container").assertIsDisplayed()
    }

    // ========================================================================
    // ephemeral-body geometry 추종 oracle
    // ========================================================================
    //
    // selectedShapeElement 의 geometry 가 바뀔 때(리사이즈) shapeEphemeralActive=true 동안
    // 실제로 래스터화되는 본체 Path 의 extent 가 신 geometry 를 추종하는지를 측정한다.
    //
    // 측정 형태: ShapeLayer 는 본체를 Modifier.fillMaxSize() 의 nativeCanvas 단일 노드로
    // 래스터화하므로 localToRoot/boundsInRoot 는 그 container extent 만 노출할 뿐 본체 Path 의 실
    // extent 를 노드 측정으로 노출하지 못한다. 그러므로 captureToImage 로 실 래스터 출력을 캡처해
    // 본체 픽셀의 bounding box 를 산출한다(forward 산식 replica 재유도 금지 — 실 렌더 출력 측정).
    //
    // 본체/핸들 분리: ShapeStyle.DEFAULT 본체 선은 검정(0xFF000000)이고, 선택 핸들·선택 테두리는
    // 전부 파랑(Color.BLUE)·흰색(Color.WHITE)이다. 따라서 "어두운(near-black) 픽셀"의 bbox 는
    // 핸들 색과 겹치지 않아 본체 Path extent 만 고립 측정한다. 핸들은 element.bounds 에서 매번 새로
    // 그려지지만 본체는 캐시된 Path 를 따르므로, 본체 검정 bbox 가 신 geometry 의 extent 를 추종하는지
    // 가 곧 캐시가 geometry 변화를 cache miss 로 흡수해 fresh Path 를 재생성하는지의 직접 측정이다.
    //
    // 좌표계: dpi 를 디바이스 무관 320f 로 고정(renderer + RenderMediaContext 동일)하고 TransformState
    // 와 ShapeElement.transform 을 IDENTITY 로 두어, EMU (0,0) 기준 도형이 픽셀 (0,0) 에서 시작한다.
    // 기대 extent 는 독립 리터럴(EMU / 914_400 * 320)로 직접 산출한다.

    /** 디바이스 무관 고정 dpi — 본체 픽셀 extent 의 독립 리터럴 기대값 산출용. */
    private val fixedDpi = 320f

    /** [fixedDpi] 고정 renderer (committed·ephemeral 공유 단일 인스턴스 모사). */
    private fun fixedRenderer(): ShapeRendererImpl = ShapeRendererImpl(dpi = fixedDpi)

    /** [fixedDpi] 고정 Screen 매체 컨텍스트. */
    private fun fixedMediaContext(): RenderMediaContext =
        RenderMediaContext(target = RenderTarget.Screen, dpi = fixedDpi, bodies = MemoryBodyStore())

    /**
     * 좌상단 (0,0) ~ (sizeEmu,sizeEmu) 정사각 RECTANGLE [ShapeElement].
     * 같은 [id] 를 유지해 리사이즈(geometry 변경) 시나리오를 모사한다.
     */
    private fun squareAt(id: ElementId, sizeEmu: Long): ShapeElement {
        val geometry = ShapeGeometry(
            vertices = listOf(PointEMU(0, 0), PointEMU(sizeEmu, sizeEmu))
        )
        return ShapeElement(
            id = id,
            bounds = RectEMU(left = 0, top = 0, right = sizeEmu, bottom = sizeEmu),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = geometry,
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
    }

    /** EMU 길이 → 픽셀 독립 기대값. 1 inch = 914_400 EMU, pixel = EMU / EMU_PER_INCH * dpi. */
    private fun emuToPixelExpected(emu: Long): Float = emu.toFloat() / 914_400f * fixedDpi

    /**
     * [tag] testTag 노드(기본 `container`)를 captureToImage 로 캡처해, 본체(검정 near-black) 픽셀의
     * bounding box 폭/높이를 반환한다. 본체 픽셀이 없으면 null.
     *
     * near-black 판정: R/G/B 가 모두 낮은 픽셀(파랑/흰색 핸들 제외). 안티에일리어싱 경계의
     * 회색을 흡수하기 위해 0.35 임계를 둔다.
     *
     * 측정 전제(모두 [fixedDpi]=320f 고정에 의존):
     * - render(본체) 후 renderHandles(선택 테두리 파랑·핸들)가 후행 드로우되지만, 본체 검정
     *   strokeWidth(2pt≈8.9px @320dpi)가 파랑 테두리보다 충분히 넓어 perimeter 양측에 검정이
     *   잔존한다 → 외곽 near-black bbox 가 본체 extent 로 보존된다. 선택 테두리는 화면 dp 규격
     *   (1.5dp)을 호출부의 `Density`(zoom 무관 화면 상수)로 역보정한 px 라 실제 디바이스 밀도에
     *   따라 달라지므로, 이 파일의 두 리사이즈 추종 테스트는 `LocalDensity` 를 `Density(2f)` 로
     *   명시 고정해(→ 테두리 3px) 이 전제를 디바이스 무관 결정론으로 만든다(3px < 8.9px, 안전).
     *   (파란 테두리는 어차피 순수 파랑(blue≈1.0)이라 near-black 판정에서 항상 배제되지만, 경계
     *   안티에일리어싱 회색 오염을 줄이기 위해 테두리를 얇게 유지한다).
     * - 캡처 surface 는 fillMaxSize container 라 측정 가능 영역이 surface 폭에 의존한다. 호출부가 기대
     *   extent + 여유 이상의 폭을 사전 확인한 뒤 bbox 를 측정한다(타깃 10인치 landscape tablet 에서 여유).
     * - container 는 불투명 흰 바탕([MeasurementSurface])이어야 한다. 투명이면 그 뒤의 바탕 · 창 배경이 함께
     *   캡처되어, 어두운 바탕(다크 모드 창 배경 등)이 본체로 세어지고 bbox 가 캡처 전체가 된다.
     */
    private fun bodyPixelBounds(tag: String = "container"): Pair<Int, Int>? {
        val image = composeTestRule.onNodeWithTag(tag).captureToImage()
        val pixelMap = image.toPixelMap()
        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var maxY = Int.MIN_VALUE
        var found = false
        for (y in 0 until pixelMap.height) {
            for (x in 0 until pixelMap.width) {
                val c = pixelMap[x, y]
                // 본체 선은 검정(R=G=B=0). 핸들 파랑(b≈1)·흰색(전채널≈1)은 배제.
                val isBody = c.alpha > 0.5f && c.red < 0.35f && c.green < 0.35f && c.blue < 0.35f
                if (isBody) {
                    found = true
                    if (x < minX) minX = x
                    if (y < minY) minY = y
                    if (x > maxX) maxX = x
                    if (y > maxY) maxY = y
                }
            }
        }
        if (!found) return null
        return (maxX - minX) to (maxY - minY)
    }

    /** 캡처된 container 비트맵 폭(px) — 큰 extent 측정 전 surface 가 충분히 넓은지 사전 확인용. */
    private fun captureWidth(): Int =
        composeTestRule.onNodeWithTag("container").captureToImage().toPixelMap().width

    /**
     * 단일 [setContent] 안에서 [MutableState] 의 selectedShapeElement 를 바꿔 ephemeral-body 를
     * 다시 렌더하고, 각 단계의 본체 픽셀 bbox 를 측정한다.
     *
     * Compose 테스트 규칙은 test 당 setContent 단 1회만 허용하므로, geometry 변경은 동일 컴포지션
     * 안의 상태 mutation 으로 구동한다(상태 변경 후 captureToImage 로 측정). renderer 인스턴스는
     * 컴포지션 외부에서 1회 생성·캡처되어 상태 mutation 간 동일 인스턴스가 유지되므로, 첫 geometry 의
     * Path 가 캐시에 잔존하는 리사이즈 상황을 모사한다 — committed·ephemeral 이 단일 인스턴스의 동일
     * 캐시를 공유하는 Editor 내부 구조와 동형이다.
     *
     * @param state 컴포지션이 관찰하는 selectedShapeElement 상태
     * @param element 새 geometry 의 ShapeElement
     */
    private fun setSelected(state: MutableState<ShapeElement>, element: ShapeElement) {
        composeTestRule.runOnUiThread { state.value = element }
        composeTestRule.waitForIdle()
    }

    /**
     * 같은 id 의 selectedShapeElement geometry 를 작은→큰 으로 바꿔 ephemeral-body 를 렌더하면,
     * 캡처된 본체 픽셀 bbox 가 신 geometry 의 픽셀 extent 를 추종해야 한다.
     *
     * 같은 id·다른 geometry 가 같은 cache 엔트리로 식별되면(geometry 미포함 key) 두 번째 render 가
     * cache HIT → 옛 작은 Path 반환 → 본체 검정 bbox 가 작은 extent 에 고정되어 신 큰 extent 단언이
     * 실패한다. geometry 를 식별 성분으로 포함하는 cache key 하에서는 geometry 변경이 구조적 cache miss
     * → fresh 큰 Path → 신 extent 를 추종한다.
     */
    @Test
    fun shapeLayer_ephemeralBody_followsGeometryResize_largerExtent() {
        val renderer = fixedRenderer()
        val media = fixedMediaContext()
        val id = ElementId.generate()

        // 작은 도형(0.5 inch = 457_200 EMU = 160 px)으로 컴포지션 시작 → Path 캐시 적재.
        // LocalDensity 를 Density(2f) 로 명시 고정 — 선택 테두리(화면 dp 규격)의 px 폭이 실제
        // 디바이스 밀도가 아닌 결정론적 값(3px)이 되어, 본체 strokeWidth(≈8.9px)와의 폭 비교
        // 전제(bodyPixelBounds KDoc)가 디바이스 무관으로 성립한다.
        val selected = mutableStateOf(squareAt(id, 457_200L))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                MeasurementSurface("container") {
                    ShapeLayer(
                        liveShapeState = { null },
                        liveShapeOwnerPageOriginContentPx = null,
                        selectedShapeElement = { selected.value },
                        shapeEphemeralActive = true,
                        ownerPageOriginContentPx = PointPx.ORIGIN,
                        mediaContext = media,
                        shapeRenderer = renderer,
                        transformState = TransformState.IDENTITY,
                        scaleProvider = { 1f },
                        modifier = Modifier.testTag("shapeLayer")
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        val smallBounds = bodyPixelBounds()
        assertThat(smallBounds).isNotNull()
        // 작은 extent 기대값 — 0.5 inch = 160 px(독립 리터럴).
        val smallExtent = emuToPixelExpected(457_200L) // 160.0 px
        assertThat(smallExtent).isWithin(0.01f).of(160f)
        assertThat(smallBounds!!.first.toFloat()).isWithin(8f).of(smallExtent)

        // 같은 id 로 큰 도형(2 inch = 1_828_800 EMU = 640 px)으로 리사이즈. 같은 renderer 재사용.
        setSelected(selected, squareAt(id, 1_828_800L))

        // 큰 extent 기대값 — 2 inch = 640 px(독립 리터럴). production 합성 key/서명 산식 재유도 없음.
        val largeExtent = emuToPixelExpected(1_828_800L) // 640.0 px
        assertThat(largeExtent).isWithin(0.01f).of(640f)

        // surface 폭이 기대 extent + 여유 이상인지 사전 확인 — 우측 변 clip 으로 인한 false-RED 방지.
        assertThat(captureWidth().toFloat()).isAtLeast(largeExtent + 16f)

        val largeBounds = bodyPixelBounds()
        assertThat(largeBounds).isNotNull()

        // 본체 검정 bbox 가 신 큰 extent 를 추종한다.
        // 본체 선 폭(2pt)·안티에일리어싱 여유 흡수를 위해 ±8px 허용.
        assertThat(largeBounds!!.first.toFloat()).isWithin(8f).of(largeExtent)
        assertThat(largeBounds.second.toFloat()).isWithin(8f).of(largeExtent)

        // 옛 작은 extent(160 px)가 아님을 추가 봉인 — stale HIT 음성 단언.
        assertThat(largeBounds.first).isGreaterThan(400)
    }

    /**
     * 리사이즈 다단계 추종 — 같은 id 로 작은→큰→작은 으로 geometry 를 바꿔 ephemeral-body 를 렌더하면
     * 매 단계 본체 픽셀 bbox 가 신 extent 를 추종해야 한다(누적 stale 0). 확대 후 축소도 옛 큰 Path 가
     * 아닌 신 작은 extent 를 반영함을 검증한다.
     */
    @Test
    fun shapeLayer_ephemeralBody_multiStageResize_tracksEachExtent() {
        val renderer = fixedRenderer()
        val media = fixedMediaContext()
        val id = ElementId.generate()

        // 1 inch = 914_400 EMU = 320 px 로 컴포지션 시작. LocalDensity 명시 고정 근거는
        // [shapeLayer_ephemeralBody_followsGeometryResize_largerExtent] 의 동일 주석 참조.
        val selected = mutableStateOf(squareAt(id, 914_400L))
        composeTestRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(2f)) {
                MeasurementSurface("container") {
                    ShapeLayer(
                        liveShapeState = { null },
                        liveShapeOwnerPageOriginContentPx = null,
                        selectedShapeElement = { selected.value },
                        shapeEphemeralActive = true,
                        ownerPageOriginContentPx = PointPx.ORIGIN,
                        mediaContext = media,
                        shapeRenderer = renderer,
                        transformState = TransformState.IDENTITY,
                        scaleProvider = { 1f },
                        modifier = Modifier.testTag("shapeLayer")
                    )
                }
            }
        }
        composeTestRule.waitForIdle()

        // 1단계: 320 px. 컴포지션 첫 적재 — stale 대상이 아니므로 음성 봉인(stale-guard) 불요(양성 단언만).
        run {
            val b = bodyPixelBounds()
            assertThat(b).isNotNull()
            assertThat(b!!.first.toFloat()).isWithin(8f).of(320f)
        }

        // 2단계: 2 inch = 1_828_800 EMU = 640 px.
        setSelected(selected, squareAt(id, 1_828_800L))
        run {
            // surface 폭이 640 + 여유 이상인지 사전 확인 — 우측 clip false-RED 방지.
            assertThat(captureWidth().toFloat()).isAtLeast(656f)
            val b = bodyPixelBounds()
            assertThat(b).isNotNull()
            assertThat(b!!.first.toFloat()).isWithin(8f).of(640f)
        }

        // 3단계(축소): 0.5 inch = 457_200 EMU = 160 px. 옛 큰 Path 가 아닌 신 작은 extent.
        setSelected(selected, squareAt(id, 457_200L))
        run {
            val b = bodyPixelBounds()
            assertThat(b).isNotNull()
            assertThat(b!!.first.toFloat()).isWithin(8f).of(160f)
            // 옛 큰 extent(640 px)가 아님을 봉인.
            assertThat(b.first).isLessThan(400)
        }
    }

    // ========================================================================
    // Test 10: 측정 바탕 비계수
    // ========================================================================

    /**
     * 픽셀 측정 화면의 바탕이 본체로 세어지지 않는다.
     *
     * Given: [MeasurementSurface](어두운 바탕 위 불투명 흰 container) 안의 빈 ShapeLayer(도형 없음)
     * When: container 를 캡처해 [bodyPixelBounds] 로 본체 픽셀을 센다
     * Then: 본체 픽셀이 없다(null) — 흰 container 가 바탕을 가리므로 어두운 바탕이 세어지지 않는다.
     *   흰 container 가 투명해지면 바탕 전체가 본체로 세어져 non-null 이 되므로, 기기 테마와 무관하게 실패한다
     */
    @Test
    fun shapeLayer_measurementSurface_backdropIsNotCountedAsBody() {
        val renderer = createTestRenderer()

        composeTestRule.setContent {
            MeasurementSurface("container") {
                ShapeLayer(
                    liveShapeState = { null },
                    liveShapeOwnerPageOriginContentPx = null,
                    selectedShapeElement = { null },
                    shapeEphemeralActive = false,
                    ownerPageOriginContentPx = PointPx.ORIGIN,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    scaleProvider = { 1f },
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }
        composeTestRule.waitForIdle()

        assertThat(bodyPixelBounds()).isNull()
    }

    /**
     * 픽셀 측정 화면 — 어두운 바탕 위에 불투명 흰 container([tag])를 둔다. [bodyPixelBounds] 는 container
     * 노드 영역만 캡처하므로 흰 바탕 위의 검정 본체만 센다. 바탕을 본체 판정 임계(0.35) 아래의 불투명 색으로
     * 일부러 깔아, container 가 투명해지면 기기 테마와 무관하게 바탕이 본체로 세어져 측정이 실패하게 한다.
     */
    @Composable
    private fun MeasurementSurface(tag: String, content: @Composable BoxScope.() -> Unit) {
        Box(Modifier.fillMaxSize().background(MEASUREMENT_BACKDROP)) {
            Box(Modifier.fillMaxSize().background(Color.White).testTag(tag), content = content)
        }
    }
}

/**
 * 측정 바탕 — 채널값 약 0.07(본체 판정 임계 0.35 미만, 불투명). 다크 모드 창 배경(DayNight 테마 night 판의
 * `colorBackground`)과 같은 값이다.
 */
private val MEASUREMENT_BACKDROP = Color(0xFF121212)
