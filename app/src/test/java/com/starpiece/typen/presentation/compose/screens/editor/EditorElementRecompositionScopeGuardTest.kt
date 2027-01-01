package com.starpiece.typen.presentation.compose.screens.editor

import com.starpiece.typen.document.Emu
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.application.viewmodel.HandwritingViewModel
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.application.viewmodel.PendingImagePlacement
import com.starpiece.typen.application.viewmodel.PlacementGhost
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.application.viewmodel.element.ElementTransformMode
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.StackingTier
import com.starpiece.typen.document.model.domain.testing.ImageLodForTest
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.CropRotationDrag
import com.starpiece.typen.core.rendering.ImageRenderer
import com.starpiece.typen.core.rendering.ViewportManagerImpl
import com.starpiece.typen.core.rendering.testing.NoOpRenderingPipeline
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.presentation.compose.screens.TestEditorCanvas
import com.starpiece.typen.presentation.compose.screens.layers.BoundaryHighlightLayerTestTags
import com.starpiece.typen.presentation.input.InputMode
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTrace

/**
 * 프레임마다 새 값이 나오는 element 쪽 상태(선택 element 드래그 · 도형 그리기 미리보기 · 펜 획 점 · 이미지 배치 고스트 · 자르기 모드 회전 핸들 끌기 ·
 * 페이지 벽 막힘 상태)가
 * 편집 화면 루트 · 본문(`EditorScreenBody`) · 콘텐츠 캔버스와 그 안의 콘텐츠 레이어 스코프(`EditorContentLayers` — 자기 재구성
 * 구간을 따로 남긴다)를 다시 구성하지 않는다.
 *
 * 그 값들은 그리는 레이어가 그리기 단계에서 읽고, 상위 composition 은 전이 값(id · 패널 스타일 · owner 페이지)만 파생
 * 상태로 구독한다. 상위가 원값을 본문에서 읽으면 드래그 · 그리기의 프레임마다 그 본문 전체가 다시 구성되어 120Hz 프레임
 * 예산을 잠식한다.
 *
 * # 관측
 *
 * 세 재구성 스코프는 본문 맨 앞에 재구성 trace 구간(`Typen:composeEditorScreen` · `…ScreenContent` ·
 * `…Canvas` — 앱 상수와 독립인 리터럴)을 남긴다. Robolectric `ShadowTrace` 의 완료 구간 수를 측정 창 앞뒤로 세어 그
 * 차이를 본다. 실 [EditorScreenHost] 조립([PageNavigationGuardHarness])에 touch 를 주입한다 — 이동 한 번마다
 * `performTouchInput` 을 따로 부르고 사이마다 idle 을 기다려, 이동마다 프레임이 돈다(한 블록에 여러 이동을 넣으면 한
 * 번의 재구성으로 합쳐질 수 있다).
 *
 * # 측정 창
 *
 * 누름 → 이동 1 회(창 밖 — grab · 그리기 시작의 mode 전이와 touch slop 을 소화한다. 이 전이의 재구성은 정상이다) →
 * **이동 [K] 회(창)** → 뗌(창 밖 — 확정 dispatch 의 재구성은 정상이다). 오라클은 창 안 증가 수 0(수기 리터럴)이다.
 *
 * # 대조
 *
 * - 창 밖 첫 이동(mode 전이)에서 캔버스 구간이 1 이상 늘어난다 — 계수기가 이 하네스에서 실제로 센다(공허한 0 차단).
 *   펜 획은 시작이 mode 전이가 아니고, 도형 그리기는 미리보기 시작의 파생을 콘텐츠 레이어 스코프가 읽어 캔버스를 다시
 *   구성하지 않으므로, 둘은 확정(문서 변경) 뒤 캔버스 구간 증가로 같은 것을 보인다
 * - 창 안에서 대상 상태가 실제로 이동마다 바뀌었다 — 선택 element 값 · 획 점 수 · 도형 미리보기 끝점 · 고스트
 *
 * # 관측하지 않는 것
 *
 * 레이어가 그리기 단계 읽기로 실제로 다시 그리는지 — Robolectric 에서 Compose `Canvas` 의 draw 람다는 실행되지 않는다.
 * 그 근거는 실기기 검증이다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w1280dp-h1280dp-land-mdpi")
class EditorElementRecompositionScopeGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Before
    fun setUp() {
        ShadowTrace.reset()
    }

    @Test
    fun `도형 몸통 끌기의 프레임은 루트 · content · 캔버스를 다시 구성하지 않는다`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithShape()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val shapeViewModel = resolve<ShapeViewModel>(store)

        val window = dragWindow(downAt = elementCenterRoot(fixture.elementCenterPageLocalPx)) {
            shapeViewModel.selectedShapeElement.value
        }

        assertWithMessage("전제 — 끌기 동안 도형이 조작 중이어야 한다")
            .that(shapeViewModel.shapeMode.value).isEqualTo(ElementTransformMode.MOVING)
        window.assertContrastAndNoRecomposition(stateLabel = "선택 도형 값")
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * 도형 몸통을 오른쪽 벽 너머로 민 채(창 밖 첫 이동 +300 px — 도형 오른쪽 250 px 이 페이지 폭 400 px 을 넘는다) 아래로
     * 미끄러뜨리면, 막힘 상태의 접촉 경계가 이동마다 바뀐다. 그 프레임들도 상위 재구성 스코프를 다시 구성하지 않는다. 경계 막힘
     * 하이라이트 레이어가 편집 캔버스에 마운트되어 있다.
     */
    @Test
    fun `도형을 페이지 벽 너머로 끄는 프레임은 막힘 상태가 바뀌어도 루트 · content · 캔버스를 다시 구성하지 않는다`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithShape()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val shapeViewModel = resolve<ShapeViewModel>(store)

        val window = dragWindow(
            downAt = elementCenterRoot(fixture.elementCenterPageLocalPx),
            warmUp = Offset(300f, 40f),
            step = Offset(0f, STEP_PX)
        ) {
            shapeViewModel.shapeBoundaryBlock.value
        }

        assertWithMessage("전제 — 끄는 동안 도형이 오른쪽 벽에 막혀 있어야 한다")
            .that(shapeViewModel.shapeBoundaryBlock.value?.sides?.right).isTrue()
        composeTestRule.onNodeWithTag(BoundaryHighlightLayerTestTags.CANVAS).assertExists()
        window.assertContrastAndNoRecomposition(stateLabel = "도형 막힘 상태")
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `이미지 몸통 끌기의 프레임은 루트 · content · 캔버스를 다시 구성하지 않는다`() {
        val fixture = PageNavigationGuardHarness.buildStaticDocumentWithImage()
        PageNavigationGuardHarness.startTestKoin(fixture.document)
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val imageViewModel = resolve<ImageViewModel>(store)

        val window = dragWindow(downAt = elementCenterRoot(fixture.elementCenterPageLocalPx)) {
            imageViewModel.selectedImageElement.value
        }

        assertWithMessage("전제 — 끌기 동안 이미지가 조작 중이어야 한다")
            .that(imageViewModel.imageMode.value).isEqualTo(ElementTransformMode.MOVING)
        window.assertContrastAndNoRecomposition(stateLabel = "선택 이미지 값")
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `펜 획의 점마다 루트 · content · 캔버스를 다시 구성하지 않는다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(pageCount = 1))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val handwritingViewModel = resolve<HandwritingViewModel>(store)
        composeTestRule.onNodeWithContentDescription("그리기").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("손글씨 입력 모드").performClick()
        composeTestRule.waitForIdle()

        val downAt = Offset(
            PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + PageNavigationGuardHarness.PAGE_WIDTH_PX / 2f,
            PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 300f
        )
        val window = dragWindow(downAt = downAt) { handwritingViewModel.liveStroke.value?.points?.size }

        // 획 시작은 mode 전이가 아니라 창 밖 첫 이동에 캔버스 재구성이 없다 — 계수기 대조는 획 확정(문서 변경)으로 한다
        window.assertContrastAndNoRecomposition(stateLabel = "진행 중 획의 점 수", warmUpRecomposedSection = null)
        val beforeUp = sectionCounts().getValue(CANVAS)
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
        assertWithMessage("대조 — 획 확정(문서 변경)에서 캔버스 구간이 늘지 않았다(계수기가 이 하네스에서 세지 않는다)")
            .that(sectionCounts().getValue(CANVAS) - beforeUp).isAtLeast(1)
    }

    @Test
    fun `도형 그리기 드래그의 프레임은 루트 · content · 캔버스를 다시 구성하지 않는다`() {
        PageNavigationGuardHarness.startTestKoin(PageNavigationGuardHarness.buildStaticDocument(pageCount = 1))
        val store = PageNavigationGuardHarness.hostEditor(composeTestRule)
        val shapeViewModel = resolve<ShapeViewModel>(store)
        composeTestRule.onNodeWithContentDescription("삽입").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
            .onFirst().performClick()
        composeTestRule.waitForIdle()

        val downAt = Offset(
            PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + 100f,
            PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + 300f
        )
        val window = dragWindow(downAt = downAt) { shapeViewModel.liveShapeState.value?.end }

        // 미리보기 시작(mode 전이)의 owner 페이지 id 파생은 콘텐츠 레이어 스코프가 읽는다 — 창 밖 첫 이동의 재구성은 그 구간에 선다
        window.assertContrastAndNoRecomposition(stateLabel = "도형 미리보기의 끝점", warmUpRecomposedSection = CONTENT_LAYERS)
        composeTestRule.onRoot().performTouchInput { up() }
        composeTestRule.waitForIdle()
    }

    /**
     * 배치 고스트 — 편집 화면 조립에서 배치 모드에 들어가려면 시스템 이미지 선택기 결과(content URI)가 필요해, 실
     * [EditorCanvas] 를 단독 호스팅하고 고스트 흐름에 프레임마다 새 고스트(같은 페이지 · 옮긴 위치 · 새 id — 끌기 중
     * [ImageViewModel.updatePlacementGhost] 가 내는 값의 형태)를 직접 내보낸다. 루트는 이 조립에 없으므로 캔버스 구간만 센다.
     */
    @Test
    @Config(qualifiers = "mdpi")
    fun `배치 고스트를 끄는 프레임은 콘텐츠 캔버스를 다시 구성하지 않는다`() {
        val document = Document.createEmpty()
        val pageId = document.pages.first().id
        val ghost = MutableStateFlow<PlacementGhost?>(null)
        val imageViewModel = mockk<ImageViewModel>(relaxed = true) {
            every { imageMode } returns MutableStateFlow(ElementTransformMode.IDLE)
            every { selectedImageElement } returns MutableStateFlow(null)
            every { imageEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
            every { pendingPlacement } returns MutableStateFlow(
                PendingImagePlacement(
                    body = testMedia("media/ghost-guard.png").key,
                    lod = ImageLodForTest,
                    mimeType = "image/png",
                    natural = RectEMU(Emu(0L), Emu(0L), Emu(914_400L), Emu(914_400L))
                )
            )
            every { placementGhost } returns ghost
            every { imageBoundaryBlock } returns MutableStateFlow(null)
        }
        hostCanvas(document, imageViewModel)

        fun ghostAt(step: Int) = PlacementGhost(
            pageId = pageId,
            element = testImage(
                id = ElementId.generate(),
                bounds = RectEMU(Emu(100_000L * step), Emu(100_000L), Emu(100_000L * step + 914_400L), Emu(1_014_400L)),
                zOrder = StackingTier.GRAPHICS.zOrder,
                media = testMedia("media/ghost-guard.png"),
                mimeType = "image/png"
            )
        )

        // 창 밖 — 고스트가 처음 생기는 프레임(페이지 id 가 null → 페이지)은 정상적인 재구성이다
        val beforeFirst = canvasCount()
        val layersBeforeFirst = contentLayersCount()
        ghost.value = ghostAt(1)
        composeTestRule.waitForIdle()
        val afterFirst = canvasCount()
        val layersAfterFirst = contentLayersCount()

        val emitted = mutableListOf<PlacementGhost>()
        for (step in 2 until 2 + K) {
            val next = ghostAt(step)
            ghost.value = next
            emitted += next
            composeTestRule.waitForIdle()
        }
        val afterWindow = canvasCount()
        val layersAfterWindow = contentLayersCount()

        assertWithMessage("대조 — 고스트가 처음 생기는 프레임에 캔버스 구간이 늘지 않았다(계수기가 이 조립에서 세지 않는다)")
            .that(afterFirst - beforeFirst).isAtLeast(1)
        assertWithMessage("대조 — 창 안에서 고스트가 $K 번 바뀌지 않았다").that(emitted.distinct()).hasSize(K)
        assertWithMessage("대조 — 고스트가 처음 생기는 프레임에 콘텐츠 레이어 구간이 늘지 않았다(계수기가 이 조립에서 세지 않는다)")
            .that(layersAfterFirst - layersBeforeFirst).isAtLeast(1)
        assertWithMessage("창 안 캔버스 구간 증가 — 고스트를 끄는 프레임이 콘텐츠 캔버스를 다시 구성했다")
            .that(afterWindow - afterFirst).isEqualTo(0)
        assertWithMessage("창 안 콘텐츠 레이어 구간 증가 — 고스트를 끄는 프레임이 콘텐츠 레이어를 다시 구성했다")
            .that(layersAfterWindow - layersAfterFirst).isEqualTo(0)
    }

    @Test
    @Config(qualifiers = "mdpi")
    fun `자르기 모드 회전 핸들을 끄는 프레임은 콘텐츠 캔버스를 다시 구성하지 않는다`() {
        val document = Document.createEmpty()
        val pageId = document.pages.first().id
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(100_000L), Emu(100_000L), Emu(1_014_400L), Emu(1_014_400L)),
            zOrder = StackingTier.GRAPHICS.zOrder,
            media = testMedia("media/crop-rotate-guard.png"),
            mimeType = "image/png"
        )
        val mode = MutableStateFlow(ElementTransformMode.CROPPING)
        val drag = MutableStateFlow<CropRotationDrag?>(null)
        val imageViewModel = mockk<ImageViewModel>(relaxed = true) {
            every { imageMode } returns mode
            every { selectedImageElement } returns MutableStateFlow(image)
            every { imageEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(pageId)
            every { pendingPlacement } returns MutableStateFlow(null)
            every { placementGhost } returns MutableStateFlow(null)
            every { imageBoundaryBlock } returns MutableStateFlow(null)
            every { cropRotationDrag } returns drag
        }
        hostCanvas(document, imageViewModel)

        val windowStart = canvasCount()
        val layersWindowStart = contentLayersCount()
        val emitted = mutableListOf<CropRotationDrag>()
        for (step in 1..K) {
            val next = CropRotationDrag(grabHalfHeightEmu = Emu(457_200L + step * 1_000L))
            drag.value = next
            emitted += next
            composeTestRule.waitForIdle()
        }
        val afterWindow = canvasCount()
        val layersAfterWindow = contentLayersCount()

        // 창 밖 대조 — mode 전이(자르기 끝)는 캔버스를 다시 구성한다(계수기가 이 조립에서 센다).
        drag.value = null
        mode.value = ElementTransformMode.SELECTED
        composeTestRule.waitForIdle()
        val afterModeChange = canvasCount()

        assertWithMessage("대조 — 창 안에서 회전 끌기 표시 입력이 $K 번 바뀌지 않았다").that(emitted.distinct()).hasSize(K)
        assertWithMessage("대조 — mode 전이에 캔버스 구간이 늘지 않았다(계수기가 이 조립에서 세지 않는다)")
            .that(afterModeChange - afterWindow).isAtLeast(1)
        assertWithMessage("창 안 캔버스 구간 증가 — 회전 핸들을 끄는 프레임이 콘텐츠 캔버스를 다시 구성했다")
            .that(afterWindow - windowStart).isEqualTo(0)
        assertWithMessage("창 안 콘텐츠 레이어 구간 증가 — 회전 핸들을 끄는 프레임이 콘텐츠 레이어를 다시 구성했다")
            .that(layersAfterWindow - layersWindowStart).isEqualTo(0)
    }

    // ==================== 측정 창 ====================

    /** 측정 창 앞뒤의 구간 수와 대상 상태 값 — [assertContrastAndNoRecomposition] 이 판정한다. */
    private class DragWindow(
        val beforeDown: Map<String, Int>,
        val windowStart: Map<String, Int>,
        val windowEnd: Map<String, Int>,
        val stateSamples: List<Any?>,
    ) {
        /**
         * @param warmUpRecomposedSection 창 밖 첫 이동(mode 전이)이 다시 구성하는 스코프의 구간 — 그 구간이 늘었음을 계수기
         *   대조로 단언한다. null 인 조작(펜 획 — 획 시작은 mode 전이가 아니다)은 호출자가 다른 대조를 둔다.
         */
        fun assertContrastAndNoRecomposition(stateLabel: String, warmUpRecomposedSection: String? = CANVAS) {
            if (warmUpRecomposedSection != null) {
                val warmUp = windowStart.getValue(warmUpRecomposedSection) - beforeDown.getValue(warmUpRecomposedSection)
                assertWithMessage(
                    "대조 — 창 밖 첫 이동(mode 전이)에서 $warmUpRecomposedSection 구간이 늘지 않았다(계수기가 이 하네스에서 세지 않는다)"
                ).that(warmUp).isAtLeast(1)
            }
            assertWithMessage("대조 — 창 안에서 $stateLabel 이(가) 이동마다 바뀌지 않았다(표본 $stateSamples)")
                .that(stateSamples.filterNotNull().distinct()).hasSize(K + 1)
            val grown = windowEnd.mapValues { (name, end) -> end - windowStart.getValue(name) }
            assertWithMessage("창 안 재구성 구간 증가(구간별) — 프레임 단위 상태가 상위 재구성 스코프를 다시 구성했다")
                .that(grown).isEqualTo(mapOf(SCREEN to 0, SCREEN_CONTENT to 0, CANVAS to 0, CONTENT_LAYERS to 0))
        }
    }

    /**
     * [downAt] 을 누르고 창 밖 이동 1 회([warmUp]) 뒤 [K] 회([step]씩) 이동하며, 창 시작 · 각 이동 뒤 [sample] 을 기록한다.
     * 손은 떼지 않는다(호출자가 단언 뒤 뗀다 — 뗌의 확정 재구성이 창에 섞이지 않게).
     */
    private fun dragWindow(
        downAt: Offset,
        warmUp: Offset = Offset(60f, 40f),
        step: Offset = Offset(STEP_PX, 0f),
        sample: () -> Any?
    ): DragWindow {
        val beforeDown = sectionCounts()
        composeTestRule.onRoot().performTouchInput { down(downAt) }
        composeTestRule.onRoot().performTouchInput { moveBy(warmUp) }
        composeTestRule.waitForIdle()
        val windowStart = sectionCounts()
        val samples = mutableListOf(sample())
        repeat(K) {
            composeTestRule.onRoot().performTouchInput { moveBy(step) }
            composeTestRule.waitForIdle()
            samples += sample()
        }
        return DragWindow(beforeDown, windowStart, sectionCounts(), samples)
    }

    private fun elementCenterRoot(pageLocal: Offset): Offset = Offset(
        PageNavigationGuardHarness.contentAnchorRootX(composeTestRule) + pageLocal.x,
        PageNavigationGuardHarness.contentAnchorRootY(composeTestRule) + pageLocal.y
    )

    private fun sectionCounts(): Map<String, Int> {
        val completed = ShadowTrace.getPreviousSections().toList()
        return listOf(SCREEN, SCREEN_CONTENT, CANVAS, CONTENT_LAYERS).associateWith { name -> completed.count { it == name } }
    }

    private fun canvasCount(): Int = ShadowTrace.getPreviousSections().count { it == CANVAS }

    private fun contentLayersCount(): Int = ShadowTrace.getPreviousSections().count { it == CONTENT_LAYERS }

    private inline fun <reified T> resolve(store: ViewModelStore): T =
        store.keys().mapNotNull { key -> store.get(key) as? T }.singleOrNull()
            ?: error("ViewModelStore 안 ${T::class.simpleName} 을 정확히 1개 찾지 못했다 (keys=${store.keys()})")

    private fun hostCanvas(document: Document, imageViewModel: ImageViewModel) {
        composeTestRule.setContent {
            val density = LocalDensity.current
            val size = Modifier.requiredSize(
                width = with(density) { CANVAS_VIEWPORT_PX.toDp() },
                height = with(density) { CANVAS_VIEWPORT_PX.toDp() }
            )
            Box(modifier = size) {
                TestEditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { ViewportManagerImpl(it) },
                    inputCoordinateResolverFor = { ViewportManagerImpl(it) },
                    imageViewModel = imageViewModel,
                    imageRenderer = mockk<ImageRenderer>(relaxed = true),
                    modifier = size
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private companion object {
        /** 측정 창의 이동 횟수. */
        const val K = 5

        /** 창 안 이동 한 번의 거리(px) — touch slop 은 창 밖 첫 이동이 소화한다. */
        const val STEP_PX = 12f

        /** 고스트 단독 호스팅의 viewport 한 변(px) — Robolectric 기본 창(320 × 470 dp, mdpi) 안에 든다. */
        const val CANVAS_VIEWPORT_PX = 300

        const val SCREEN = "Typen:composeEditorScreen"
        const val SCREEN_CONTENT = "Typen:composeEditorScreenContent"
        const val CANVAS = "Typen:composeEditorCanvas"
        const val CONTENT_LAYERS = "Typen:composeEditorContentLayers"
    }
}
