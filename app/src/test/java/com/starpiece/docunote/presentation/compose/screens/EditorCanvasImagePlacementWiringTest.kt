package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.PendingImagePlacement
import com.starpiece.docunote.application.viewmodel.PlacementGhost
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.StackingTier
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.components.ModeHintBannerTestTags
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ImageRenderer
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.docunote.testMedia
import com.starpiece.docunote.testImage
import com.starpiece.docunote.ImageLodForTest

/**
 * 편집 캔버스의 이미지 배치 모드 결선 — 실 [EditorCanvas] 호스팅.
 *
 * 배치 모드의 권위([ImageViewModel.pendingPlacement])가 non-null 인 동안 캔버스가 안내 배너를 합성하고 그 취소
 * 버튼이 [ImageViewModel.cancelPlacement] 로 이어지는지, 배치 고스트가 있으면 고스트 페이지의 content 원점을
 * [InputCoordinateResolver.pageOriginContentPx] 로 그 페이지에 대해 구하는지를 잰다. 배너 컴포저블 자신의 문구 ·
 * 콜백은 [com.starpiece.docunote.presentation.compose.components.ModeHintBannerTest] 가, 고스트
 * 그리기 본문과 dim 구멍 산출은 [com.starpiece.docunote.presentation.compose.screens.layers.ImagePlacementLayersTest]
 * 가 잰다 — 이 파일은 그 사이의 캔버스 결선(합성 조건 · 취소 진입점 · 고스트 원점 산출)을 맡는다.
 *
 * 이 하네스는 Compose draw 단계를 실행하지 않으므로 고스트 · dim 의 픽셀은 관측하지 않는다(실기기 몫). 고스트
 * 원점은 실 [ViewportManagerImpl] 을 감싼 기록 resolver 가 캡처한 (페이지, 반환값)으로 잰다 — 테스트가 원점을
 * 넣지 않는다.
 *
 * # fixture
 *
 * 두 페이지 문서 — 첫 페이지 254 × 254 mm, 둘째 페이지 127 × 254 mm. Robolectric 기본 density 1.0 에서 캔버스의
 * 화면 dpi 는 160 이라 1 inch(914,400 EMU) = 160 px 이고, 첫 페이지는 1,600 × 1,600 px, 둘째 페이지는
 * 800 × 1,600 px 다. 편집 화면은 각 페이지를 문서 최대 폭(1,600 px) 중심축에 가로 중앙 정렬하고 세로는 이웃한
 * 페이지 사이 간격 1.5mm(54,000 EMU × 160 / 914,400 = 9.448819 px)를 두고 누적하므로 둘째 페이지 원점은
 * ((1,600 − 800) / 2, 1,600 + 9.448819) = (400, 1,609.4488) 이다(손 계산 리터럴). 화면 dpi 의 EMU
 * 환산은 Float 곱이라 원점은 0.01 px 허용 오차로 잰다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class EditorCanvasImagePlacementWiringTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    // Robolectric 기본 창(320 × 470 dp, density 1.0) 안에 들어가는 viewport — 창보다 크면 requiredSize 가 캔버스를
    //   창 가운데로 밀어 상단 배너가 창 밖(음수 top)에 놓여 표시 단언이 성립하지 않는다.
    private val viewportWidth = 300
    private val viewportHeight = 400

    @Test
    fun `배치 모드 - 대기 이미지가 있으면 안내 배너가 뜨고 취소 버튼이 배치 취소로 이어진다`() {
        val document = twoPageDocument()
        val imageViewModel = imageViewModel(pending = pendingImage(), ghost = null)

        host(document, RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL)), imageViewModel)

        composeTestRule.onNodeWithTag(ModeHintBannerTestTags.BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ModeHintBannerTestTags.CANCEL).performClick()
        composeTestRule.waitForIdle()

        verify(exactly = 1) { imageViewModel.cancelPlacement() }
    }

    @Test
    fun `배치 모드 아님 - 대기 이미지가 없으면 안내 배너를 합성하지 않는다`() {
        val document = twoPageDocument()
        val imageViewModel = imageViewModel(pending = null, ghost = null)

        host(document, RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL)), imageViewModel)

        composeTestRule.onAllNodesWithTag(ModeHintBannerTestTags.BANNER).assertCountEquals(0)
        verify(exactly = 0) { imageViewModel.cancelPlacement() }
    }

    @Test
    fun `배치 고스트 - 고스트 페이지의 content 원점을 그 페이지로 구한다`() {
        val document = twoPageDocument()
        val secondPage = document.pages[1].id
        val ghost = PlacementGhost(
            pageId = secondPage,
            element = testImage(
                id = ElementId.generate(),
                bounds = RectEMU(914_400L, 914_400L, 1_828_800L, 1_828_800L),
                zOrder = StackingTier.GRAPHICS.zOrder,
                media = testMedia("media/img-pending.png"),
                mimeType = "image/png"
            )
        )
        val recording = RecordingInputCoordinateResolver(ViewportManagerImpl(PageFlowAxis.VERTICAL))

        host(document, recording, imageViewModel(pending = pendingImage(), ghost = ghost))

        val ghostCall = recording.originCalls.firstOrNull { it.pageId == secondPage }
        assertThat(ghostCall).isNotNull()
        val origin = ghostCall!!.result
        assertThat(origin).isNotNull()
        assertThat(origin!!.x).isWithin(0.01f).of(400f)
        assertThat(origin.y).isWithin(0.01f).of(1_600f + 9.448819f)
    }

    // ==================== 호스팅 / fixture ====================

    private fun host(
        document: Document,
        recording: RecordingInputCoordinateResolver,
        imageViewModel: ImageViewModel
    ) {
        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidth.toDp() },
                    height = with(density) { viewportHeight.toDp() }
                )
            ) {
                TestEditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { recording.delegate },
                    inputCoordinateResolverFor = { recording },
                    imageViewModel = imageViewModel,
                    imageRenderer = mockk<ImageRenderer>(relaxed = true),
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidth.toDp() },
                        height = with(density) { viewportHeight.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun imageViewModel(pending: PendingImagePlacement?, ghost: PlacementGhost?): ImageViewModel =
        mockk(relaxed = true) {
            every { imageMode } returns MutableStateFlow(ElementTransformMode.IDLE)
            every { selectedImageElement } returns MutableStateFlow(null)
            every { imageEphemeralOwnerPageId } returns MutableStateFlow<PageId?>(null)
            every { pendingPlacement } returns MutableStateFlow(pending)
            every { placementGhost } returns MutableStateFlow(ghost)
            every { imageBoundaryBlock } returns MutableStateFlow(null)
        }

    private fun pendingImage() = PendingImagePlacement(
        body = testMedia("media/img-pending.png").key,
        lod = ImageLodForTest,
        mimeType = "image/png",
        natural = RectEMU(0L, 0L, 914_400L, 914_400L)
    )

    private fun twoPageDocument(): Document {
        val base = Document.createEmpty().pages.first() as PermanentPage
        fun page(widthEmu: Long) = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize(widthEmu = widthEmu, heightEmu = 9_144_000L)),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(
            id = DocumentId.generate(),
            pages = listOf(page(9_144_000L), page(4_572_000L)),
            metadata = null
        )
    }

    /** 실 [ViewportManagerImpl] 을 감싸 [InputCoordinateResolver.pageOriginContentPx] 호출을 캡처한다(실 산출 위임). */
    private class RecordingInputCoordinateResolver(
        val delegate: ViewportManagerImpl
    ) : InputCoordinateResolver by delegate {

        data class OriginCall(val pageId: PageId, val result: PointPx?)

        val originCalls = mutableListOf<OriginCall>()

        override fun pageOriginContentPx(document: Document, pageId: PageId, dpi: Float): PointPx? =
            delegate.pageOriginContentPx(document, pageId, dpi).also { originCalls += OriginCall(pageId, it) }
    }
}
