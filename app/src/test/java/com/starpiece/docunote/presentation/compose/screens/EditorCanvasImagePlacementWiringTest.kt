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
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.PendingImagePlacement
import com.starpiece.docunote.application.viewmodel.PlacementGhost
import com.starpiece.docunote.application.viewmodel.element.ElementTransformMode
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.compose.screens.components.ImagePlacementBannerTestTags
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

/**
 * 편집 캔버스의 이미지 배치 모드 결선 — 실 [EditorCanvas] 호스팅.
 *
 * 배치 모드의 권위([ImageViewModel.pendingPlacement])가 non-null 인 동안 캔버스가 안내 배너를 합성하고 그 취소
 * 버튼이 [ImageViewModel.cancelPlacement] 로 이어지는지를 잰다. 배너 컴포저블 자신의 문구 · 콜백은
 * [com.starpiece.docunote.presentation.compose.screens.components.ImagePlacementBannerTest] 가 잰다 — 이 파일은
 * 캔버스 결선(합성 조건 · 취소 진입점)을 맡는다.
 *
 * # fixture
 *
 * 두 페이지 문서(254 × 254 mm · 127 × 254 mm). 배너는 페이지와 무관하게 캔버스 상단 중앙에 뜬다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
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

        host(document, RecordingInputCoordinateResolver(ViewportManagerImpl()), imageViewModel)

        composeTestRule.onNodeWithTag(ImagePlacementBannerTestTags.BANNER).assertIsDisplayed()
        composeTestRule.onNodeWithTag(ImagePlacementBannerTestTags.CANCEL).performClick()
        composeTestRule.waitForIdle()

        verify(exactly = 1) { imageViewModel.cancelPlacement() }
    }

    @Test
    fun `배치 모드 아님 - 대기 이미지가 없으면 안내 배너를 합성하지 않는다`() {
        val document = twoPageDocument()
        val imageViewModel = imageViewModel(pending = null, ghost = null)

        host(document, RecordingInputCoordinateResolver(ViewportManagerImpl()), imageViewModel)

        composeTestRule.onAllNodesWithTag(ImagePlacementBannerTestTags.BANNER).assertCountEquals(0)
        verify(exactly = 0) { imageViewModel.cancelPlacement() }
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
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculator = recording.delegate,
                    inputCoordinateResolver = recording,
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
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
        }

    private fun pendingImage() = PendingImagePlacement(
        referenceKey = "media/img-pending.png",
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
