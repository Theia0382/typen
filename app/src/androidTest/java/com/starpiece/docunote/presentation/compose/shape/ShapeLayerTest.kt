package com.starpiece.docunote.presentation.compose.shape

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.starpiece.docunote.application.viewmodel.LiveShapeState
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import com.starpiece.docunote.presentation.compose.editor.layers.ShapeLayer
import com.starpiece.docunote.presentation.rendering.RenderMediaContext
import com.starpiece.docunote.presentation.rendering.RenderTarget
import com.starpiece.docunote.presentation.shape.fixtures.makeShapeElement
import com.starpiece.docunote.presentation.shape.rendering.ShapeRendererImpl
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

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
 *
 * 패턴 참조: InteractiveHandwritingCanvasTest (presentation/handwriting/compose/)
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
        return RenderMediaContext(target = RenderTarget.Screen, dpi = dpi)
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
                    liveShapeState = null,
                    selectedShapeElement = null,
                    shapeEphemeralActive = false,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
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
            style = ShapeStyle.DEFAULT
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = liveState,
                    selectedShapeElement = null,
                    shapeEphemeralActive = false,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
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
                    liveShapeState = null,
                    selectedShapeElement = selectedShape,
                    shapeEphemeralActive = false,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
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
            style = ShapeStyle.DEFAULT
        )

        val selectedShape = makeShapeElement(
            type = ShapeType.RECTANGLE,
            vertices = listOf(PointEMU(400000, 400000), PointEMU(700000, 700000)),
            style = ShapeStyle.DEFAULT
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = liveState,
                    selectedShapeElement = selectedShape,
                    shapeEphemeralActive = false,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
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
            style = ShapeStyle.DEFAULT
        )

        val transformState = TransformState(
            scale = 2.0f,
            offsetX = 50f,
            offsetY = 30f
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize().testTag("container")) {
                ShapeLayer(
                    liveShapeState = liveState,
                    selectedShapeElement = null,
                    shapeEphemeralActive = false,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = transformState,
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
     * When: ShapeLayer에 순차적으로 전달
     * Then: 모든 타입에서 크래시 없이 표시됨
     */
    @Test
    fun shapeLayer_allShapeTypes_renderWithoutCrash() {
        val renderer = createTestRenderer()

        for (type in ShapeType.entries) {
            composeTestRule.setContent {
                Box(modifier = Modifier.fillMaxSize().testTag("container_${type.name}")) {
                    ShapeLayer(
                        liveShapeState = LiveShapeState(
                            shapeType = type,
                            start = PointEMU(100000, 100000),
                            end = PointEMU(400000, 400000),
                            style = ShapeStyle.DEFAULT
                        ),
                        selectedShapeElement = null,
                        shapeEphemeralActive = false,
                        mediaContext = testMediaContext(),
                        shapeRenderer = renderer,
                        transformState = TransformState.IDENTITY,
                        modifier = Modifier.testTag("shapeLayer_${type.name}")
                    )
                }
            }

            composeTestRule.onNodeWithTag("container_${type.name}").assertIsDisplayed()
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
                    liveShapeState = null,
                    selectedShapeElement = lineShape,
                    shapeEphemeralActive = false,
                    mediaContext = testMediaContext(),
                    shapeRenderer = renderer,
                    transformState = TransformState.IDENTITY,
                    modifier = Modifier.testTag("shapeLayer")
                )
            }
        }

        composeTestRule.onNodeWithTag("container").assertIsDisplayed()
    }
}
