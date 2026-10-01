package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import com.google.common.truth.Truth.assertThat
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
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.compose.toolbar.DocumentColorSnapshot
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.mockk
import kotlin.math.abs
import kotlin.math.roundToInt
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 실 production [EditorCanvas] 를 호스팅해 스포이드 그림 provider 의 등록 결선
 * (`onDocumentColorSnapshotProviderChanged`)을 실노드로 봉인한다.
 *
 * # 오라클 — 실노드
 *
 * provider 가 내는 값을 산식 재현값이 아니라 편집 캔버스의 실제 노드와 비교한다.
 * - 원점: viewport 노드([EditorCanvasTestTags.VIEWPORT_BOX])의 화면 좌표(반올림).
 * - 고를 영역: 단일 페이지(A4) 문서의 첫 페이지 앵커 노드([EditorCanvasTestTags.FIRST_PAGE_ANCHOR] —
 *   단일 페이지라 폭이 그 페이지 폭)의 root 경계를 viewport 노드 기준으로 옮기고 viewport 와 교집합한
 *   사각형. 고를 영역은 안쪽 정수화이므로 변마다 ±1px 허용.
 * - 최신값: 호스트 크기를 바꾼 뒤 provider 를 다시 부르면 새 viewport 크기의 그림 · 새 노드 위치의
 *   영역을 낸다(등록 람다가 첫 컴포지션 값에 묶이지 않는다).
 *
 * # guard-first RED
 *
 * 등록 콜백 파라미터만 받고 부르지 않는 스텁에서 provider 를 받지 못해 결선 leg 가 실패한다. 콜백을
 * 넘기지 않아도 캔버스가 뜨는 leg 는 스텁에서도 통과하는 대조다.
 *
 * 렌더 파이프라인은 [NoOpRenderingPipeline] — 이 가드는 그림 화소가 아니라 결선 · 좌표 · 크기를 잰다
 * (화소는 `DocumentColorSnapshotCaptureTest` 가 실 렌더 스택으로 잰다).
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EditorCanvasColorSnapshotProviderTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val notifications = mutableListOf<(() -> DocumentColorSnapshot?)?>()
    private var hostWidth by mutableStateOf(2000)
    private var hostHeight by mutableStateOf(1400)
    private val attached = mutableStateOf(true)

    private fun host(registerCallback: Boolean = true) {
        val document = singleA4Document()
        val viewportManager = ViewportManagerImpl()
        val positionCalculator = mockk<PositionCalculator>(relaxed = true)
        composeTestRule.setContent {
            val density = LocalDensity.current
            if (attached.value) {
                val size = Modifier.requiredSize(
                    width = with(density) { hostWidth.toDp() },
                    height = with(density) { hostHeight.toDp() }
                )
                Box(modifier = size) {
                    if (registerCallback) {
                        EditorCanvas(
                            document = document,
                            inputMode = InputMode.TextInput,
                            renderingPipeline = NoOpRenderingPipeline(),
                            viewportCalculator = viewportManager,
                            inputCoordinateResolver = viewportManager,
                            positionCalculator = positionCalculator,
                            onDocumentColorSnapshotProviderChanged = { notifications += it },
                            modifier = size
                        )
                    } else {
                        EditorCanvas(
                            document = document,
                            inputMode = InputMode.TextInput,
                            renderingPipeline = NoOpRenderingPipeline(),
                            viewportCalculator = viewportManager,
                            inputCoordinateResolver = viewportManager,
                            positionCalculator = positionCalculator,
                            modifier = size
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
    }

    private fun provider(): () -> DocumentColorSnapshot? {
        val latest = notifications.lastOrNull()
        assertWithMessage("편집 캔버스가 스포이드 그림 provider 를 등록하지 않았다").that(latest).isNotNull()
        return latest!!
    }

    private fun boundsInRoot(tag: String): Rect =
        composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** 첫 페이지 앵커를 viewport 노드 기준으로 옮겨 viewport 와 교집합한 사각형. */
    private fun expectedFirstPageRect(): Rect {
        val viewport = boundsInRoot(EditorCanvasTestTags.VIEWPORT_BOX)
        val page = boundsInRoot(EditorCanvasTestTags.FIRST_PAGE_ANCHOR)
        return page.translate(-viewport.left, -viewport.top)
            .intersect(Rect(0f, 0f, viewport.width, viewport.height))
    }

    private fun assertRectNear(actual: IntRect, expected: Rect) {
        listOf(
            "left" to (actual.left - expected.left),
            "top" to (actual.top - expected.top),
            "right" to (actual.right - expected.right),
            "bottom" to (actual.bottom - expected.bottom),
        ).forEach { (edge, diff) ->
            assertWithMessage("고를 영역 $edge 변이 첫 페이지 노드와 1px 넘게 다르다 — 실제=$actual 기대=$expected")
                .that(abs(diff)).isAtMost(1f)
        }
    }

    @Test
    fun `등록된 provider는 viewport 노드 화면 좌표를 원점으로 첫 페이지 노드 영역을 고를 영역으로 낸다`() {
        host()

        val snapshot = provider().invoke()

        assertWithMessage("provider 가 그림을 내지 못했다").that(snapshot).isNotNull()
        val viewportOrigin = composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX)
            .fetchSemanticsNode().layoutInfo.coordinates.positionOnScreen()
        assertThat(snapshot!!.originOnScreen)
            .isEqualTo(IntOffset(viewportOrigin.x.roundToInt(), viewportOrigin.y.roundToInt()))
        val viewport = boundsInRoot(EditorCanvasTestTags.VIEWPORT_BOX)
        assertThat(snapshot.bitmap.width).isEqualTo(viewport.width.roundToInt())
        assertThat(snapshot.bitmap.height).isEqualTo(viewport.height.roundToInt())
        assertThat(snapshot.pickableRects).hasSize(1)
        assertRectNear(snapshot.pickableRects.single(), expectedFirstPageRect())
    }

    @Test
    fun `호스트 크기가 바뀐 뒤 다시 부르면 새 viewport 와 노드 위치로 낸다`() {
        host()
        provider().invoke()?.bitmap?.recycle()

        composeTestRule.runOnUiThread {
            hostWidth = 1600
            hostHeight = 1200
        }
        composeTestRule.waitForIdle()
        val snapshot = provider().invoke()

        assertWithMessage("크기 변경 뒤 provider 가 그림을 내지 못했다").that(snapshot).isNotNull()
        val viewport = boundsInRoot(EditorCanvasTestTags.VIEWPORT_BOX)
        assertWithMessage("그림 폭이 새 viewport 폭이 아니다").that(snapshot!!.bitmap.width).isEqualTo(viewport.width.roundToInt())
        assertWithMessage("그림 높이가 새 viewport 높이가 아니다").that(snapshot.bitmap.height).isEqualTo(viewport.height.roundToInt())
        assertRectNear(snapshot.pickableRects.single(), expectedFirstPageRect())
    }

    @Test
    fun `컴포지션을 나가면 provider 등록을 null 로 해제한다`() {
        host()
        assertWithMessage("사전조건 — 등록된 provider 가 없다").that(notifications.lastOrNull()).isNotNull()

        composeTestRule.runOnUiThread { attached.value = false }
        composeTestRule.waitForIdle()

        assertWithMessage("이탈 뒤 마지막 통지가 null 이 아니다").that(notifications.last()).isNull()
    }

    /** 대조 — 등록 콜백을 넘기지 않아도(기본값) 편집 캔버스는 정상으로 뜬다. */
    @Test
    fun `등록 콜백을 넘기지 않아도 편집 캔버스가 뜬다`() {
        host(registerCallback = false)

        composeTestRule.onAllNodesWithTag(EditorCanvasTestTags.VIEWPORT_BOX).assertCountEquals(1)
        assertThat(notifications).isEmpty()
    }

    private fun singleA4Document(): Document {
        val run = Run(id = RunId.generate(), text = "", format = SimpleTextFormat().toTextFormat())
        val paragraph = Paragraph(id = ParagraphId.generate(), format = ParagraphFormat(), runs = listOf(run))
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings(pageSize = PageSize.A4, margins = PageMargins.DEFAULT_40MM),
            overlays = emptyList(),
            flow = TextFlow(paragraphs = listOf(paragraph)),
            ephemeralPageIds = emptyList()
        )
        return Document(id = DocumentId.generate(), pages = listOf(page), metadata = null)
    }
}
