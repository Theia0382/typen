package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.body.BodyLookup
import com.starpiece.docunote.domain.document.body.MediaBody
import com.starpiece.docunote.domain.document.body.MediaBodyKey
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.presentation.image.cache.ScreenOriginalBitmaps
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import com.starpiece.docunote.testImage
import com.starpiece.docunote.testMedia
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 실 production [EditorCanvas] 를 호스팅해 원본 비트맵 보존 범위가 화면 원본 비트맵 면([ScreenOriginalBitmaps.retain])에
 * 넘어가는 결선을 본다.
 *
 * 오라클은 문서에 둔 이미지의 원본 키 인스턴스다 — 단일 페이지 문서라 그 페이지가 가시 페이지이고, 가시 페이지의 이미지는
 * 위치와 무관하게 전부 보존 범위다. 문서를 편집으로 바꾸면(이미지 추가 · 삭제) 다음 보존 범위는 새 문서의 가시 페이지
 * 이미지여야 한다 — 효과가 처음 뜰 때의 문서에 묶이면 추가한 이미지가 빠지고 지운 이미지가 남는다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorCanvasOriginalBitmapRetentionTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private var document by mutableStateOf(documentWith(emptyList()))
    private val bitmaps = RecordingOriginalBitmaps()

    private fun host() {
        val viewportManager = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        composeTestRule.setContent {
            val density = LocalDensity.current
            val size = Modifier.requiredSize(with(density) { 2000.toDp() }, with(density) { 1400.toDp() })
            Box(modifier = size) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { viewportManager },
                    inputCoordinateResolverFor = { viewportManager },
                    positionCalculator = positionCalculator,
                    screenOriginalBitmaps = bitmaps,
                    modifier = size
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun `가시 페이지의 이미지를 보존 범위로 넘기고 편집 뒤에는 새 문서의 이미지로 넘긴다`() {
        val first = image("i1", "media/img-retention-wiring-1.png", left = 100_000)
        val second = image("i2", "media/img-retention-wiring-2.png", left = 500_000)
        val pageId = PageId.generate()
        document = documentWith(listOf(first), pageId)
        host()

        assertWithMessage("첫 문서의 보존 범위").that(bitmaps.retained.lastOrNull()).containsExactly(first.body)

        document = documentWith(listOf(first, second), pageId)
        composeTestRule.waitForIdle()
        assertWithMessage("이미지를 더한 문서의 보존 범위 — 더한 이미지가 빠졌다")
            .that(bitmaps.retained.lastOrNull()).containsExactly(first.body, second.body)

        document = documentWith(listOf(second), pageId)
        composeTestRule.waitForIdle()
        assertWithMessage("이미지를 지운 문서의 보존 범위 — 지운 이미지가 남았다")
            .that(bitmaps.retained.lastOrNull()).containsExactly(second.body)
    }

    private fun image(id: String, referenceKey: String, left: Long): ImageElement =
        testImage(
            id = ElementId(id),
            bounds = RectEMU(left, 100_000, left + 300_000, 400_000),
            zOrder = 0,
            media = testMedia(referenceKey),
            mimeType = "image/png",
        )

    private fun documentWith(overlays: List<ImageElement>, pageId: PageId = PageId.generate()): Document {
        val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM),
            overlays = overlays,
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DOCUMENT_ID, pages = listOf(page), metadata = null)
    }

    /** [retain] 에 넘어온 집합을 차례로 모으는 화면 원본 비트맵 면. */
    private class RecordingOriginalBitmaps : ScreenOriginalBitmaps {
        val retained = mutableListOf<Set<MediaBodyKey>>()
        override val readyEpoch: StateFlow<Long> = MutableStateFlow(0L)
        override fun retain(keys: Set<MediaBodyKey>) {
            retained += keys
        }
        override suspend fun awaitDecoded(bodies: Map<MediaBodyKey, MediaBody>, session: BodyLookup) = Unit
    }

    private companion object {
        val DOCUMENT_ID: DocumentId = DocumentId.generate()
    }
}
