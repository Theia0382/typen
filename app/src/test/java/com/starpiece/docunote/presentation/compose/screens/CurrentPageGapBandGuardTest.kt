package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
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
import com.starpiece.docunote.domain.layout.PageFlowAxis
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.ViewportAnchor
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportCalculator
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * G5 — 현재 페이지 파생이 입력 소속과 같은 간격 중간점 경계를 쓰는지 가드한다.
 *
 * 실 [EditorCanvas] 를 단독 호스팅하고(mdpi — 캔버스 500 × 250 px, 화면 중앙 (250, 125)), 초기 배치만 정해진
 * 변환(배율 1, 화면 중앙 content y = [centerContentY])으로 바꾼 계산기를 넘겨 `onCurrentPageChanged` 를 관측한다.
 * 배율 1 에서 content = screen + offset 이라 offsetY = 중앙 content y − 125 다.
 *
 * A4 세로 3 쪽, dpi 160: 1 쪽 아래 변 1870.8661, 2 쪽 원점 1880.3150, 간격 중간점 1875.5906(손 산출 독립값 —
 * `10,692,000 / 5,715`, 간격 1.5 mm = `54,000 / 5,715` = 9.4488 · 절반 4.7244). 중앙이 간격 위 절반이면 1 쪽, 아래 절반이면 2 쪽 — 아래 절반은 뷰포트
 * 앵커 캡처(최근접 해상)가 고르는 page 와 같다(`PageGapGeometryGuardTest` G4).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, qualifiers = "mdpi")
class CurrentPageGapBandGuardTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `G5 화면 중앙이 간격 아래 절반이면 현재 페이지는 뒤 page 다`() {
        val (document, recorded) = hostWithCenterAt(centerContentY = 1875.65f)

        assertWithMessage("간격 아래 절반 중앙의 현재 페이지").that(recorded.lastOrNull()).isEqualTo(document.pages[1].id)
    }

    @Test
    fun `G5 화면 중앙이 간격 위 절반이면 현재 페이지는 앞 page 다`() {
        val (document, recorded) = hostWithCenterAt(centerContentY = 1875.53f)

        assertWithMessage("간격 위 절반 중앙의 현재 페이지").that(recorded.lastOrNull()).isEqualTo(document.pages[0].id)
    }

    @Test
    fun `G5 대조 — 화면 중앙이 2 쪽 안이면 현재 페이지는 2 쪽이다`() {
        val (document, recorded) = hostWithCenterAt(centerContentY = 2500f)

        assertWithMessage("2 쪽 안 중앙의 현재 페이지").that(recorded.lastOrNull()).isEqualTo(document.pages[1].id)
    }

    private fun hostWithCenterAt(centerContentY: Float): Pair<Document, List<PageId>> {
        val document = a4Document(pageCount = 3)
        val real = ViewportManagerImpl(PageFlowAxis.VERTICAL)
        val calculator = object : ViewportCalculator by real {
            override fun computeInitialTransform(
                document: Document,
                viewportSize: IntSize,
                dpi: Float,
                anchor: ViewportAnchor?
            ): TransformState = TransformState(scale = 1f, offsetX = 0f, offsetY = centerContentY - 125f)
        }
        val recorded = mutableListOf<PageId>()

        composeTestRule.setContent {
            Box(modifier = Modifier.requiredSize(width = 500.dp, height = 250.dp)) {
                TestEditorCanvas(
                    document = document,
                    inputMode = InputMode.TextInput,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculatorFor = { calculator },
                    inputCoordinateResolverFor = { real },
                    onCurrentPageChanged = { recorded.add(it) }
                )
            }
        }
        composeTestRule.waitForIdle()
        return document to recorded
    }

    private fun a4Document(pageCount: Int): Document {
        val pages = (1..pageCount).map {
            val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
            val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
            PermanentPage(
                id = PageId.generate(),
                pageSettings = PageSettings(
                    pageSize = PageSize(widthEmu = 7_560_000L, heightEmu = 10_692_000L),
                    margins = PageMargins.DEFAULT_40MM
                ),
                overlays = emptyList(),
                flow = TextFlow(paragraphs = listOf(paragraph)),
                ephemeralPageIds = emptyList()
            )
        }
        return Document(id = DocumentId.generate(), pages = pages, metadata = null)
    }
}
