package com.starpiece.docunote.presentation.compose.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.application.viewmodel.HandwritingViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageMargins
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PageSize
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.Cursor
import com.starpiece.docunote.domain.editor.Selection
import com.starpiece.docunote.domain.handwriting.model.PenConfig
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.compose.screens.layers.InkPreviewLayer
import com.starpiece.docunote.presentation.compose.screens.layers.resolveOwnerPageClipPx
import com.starpiece.docunote.presentation.input.InputMode
import com.starpiece.docunote.presentation.layout.ViewportPivot
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.ViewportManagerImpl
import com.starpiece.docunote.presentation.rendering.fixtures.NoOpRenderingPipeline
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * D3 손글씨 축 — 원천(wiring) 봉인. [presentation.compose.screens.layers.InkPreviewLayer] 의 owner
 * pageTop 산출점([InputCoordinateResolver.pageTopContentPx])이 캐럿의 표시 페이지가 아니라
 * **그린 밴드**(드래그가 시작된 page)로 호출됨을, 실 [EditorCanvas] 호스팅 + 실 pointer 주입으로
 * 봉인한다.
 *
 * # 오라클 설계
 *
 * - **실 산출 경로 구동(직접 주입 우회 금지)**: [RecordingInputCoordinateResolver] 로 실
 *   [ViewportManagerImpl] 을 감싸 EditorCanvas 가 실제 호출한 `pageTopContentPx` 의 (pageId,
 *   반환값) 쌍을 캡처한다.
 * - **실 pointer pump**: 실 [HandwritingViewModel] + 실 `EditorInputLayer`(EditorCanvas 내부 배선)
 *   를 캐럿(P0)과 다른 band(P1)에 down→move 주입으로 구동한다 — [ElementCreationAttributionTest]
 *   가 이미 pre-fix 코드로 "owner = 그린 밴드" 계약을 동일 방식으로 표현함을 Planning 이 실측
 *   확인했다.
 * - **code-produced 단언만**: 캡처된 call 중 P1(그린 band) 로의 호출 존재 + P0(캐럿) 로의 호출
 *   부재를 단언한다 — fixture 상수 간 비교(항진)는 쓰지 않는다.
 *
 * # 터치 좌표 산출 (테스트 setup 전용 — SUT 오라클과 무관)
 *
 * EditorCanvas 는 LaunchedEffect(Unit) 에서 `viewportCalculator.computeInitialTransform(document,
 * viewportSize, dpi)` 로 초기 [com.starpiece.docunote.domain.layout.TransformState] 를 산출한다
 * (`EditorCanvas.kt` :506-510). 본 테스트는 **동일 [ViewportManagerImpl] 인스턴스**로 동일 인자를
 * 미리 호출해 그 결과를 재현하고, [com.starpiece.docunote.domain.layout.TransformState.contentToScreen]
 * (production forward 함수, pivot = [ViewportPivot.center] — EditorCanvas 의
 * `transformOriginScreenXProvider`/`YProvider` 와 동일 SSoT)으로 "P1 밴드 안 content 점"을 실제
 * 주입할 screen 점으로 정변환한다. 이 계산은 **터치 주입 좌표를 구하는 테스트 하네스 설정**이며,
 * 단언 자체(캡처된 pageId 가 P1 인가)는 forward 산식과 무관한 별도 오라클이다 — 오라클 재유도가
 * 아니다.
 *
 * # pre-fix RED
 *
 * pre-fix [presentation.compose.screens.layers.InkPreviewLayer] 는 `pageViewports.firstOrNull
 * { it.page.id == targetPageId }` (targetPageId = 당시 Cursor 가 보유하던 pageId 필드) 로
 * owner 를 결정하며
 * [InputCoordinateResolver.pageTopContentPx] 를 전혀 호출하지 않는다. shape/imageViewModel 을
 * null 로 두면 EditorCanvas 의 다른 `pageTopContentPx` 호출 경로(선택 도형/이미지 owner 항)도
 * 열리지 않으므로, pre-fix 상태에서는 캡처가 **0 건**이다 — "P1 로 호출됨" 단언이 구조적으로
 * 실패(RED)한다. pre-fix 소스 전문 / 실행 명령·SHA / 실패 출력 전문은 Stage 4 Worklog 에 채록한다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [33])
class InkPreviewLayerOwnerPageTopWiringTest : BaseTest() {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val dpi = CoordinateSystem.DEFAULT_DPI
    private val viewportWidthPx = 2000
    private val viewportHeightPx = 3200

    @Test
    fun editorCanvas_wiresInkPreviewOwnerPageTop_forDragStartedOnNonCursorBand() {
        val document = twoA5PageDoc()
        val page0Id = document.pages[0].id
        val page1Id = document.pages[1].id
        val paragraph0 = (document.pages[0] as PermanentPage).flow.paragraphs.first()
        val cursor = Cursor(paragraphId = paragraph0.id, charOffset = 0)

        val documentFlow = MutableStateFlow(document)
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns documentFlow.asStateFlow()
        // documentVersion 도 명시 stub — relaxed mock 의 제네릭 StateFlow<Long> 기본 반환값은
        //   Long 이 아니라 EditorCanvas 의 rememberAwaitingCommit(문서 버전 산술) 에서
        //   ClassCastException 을 낸다(실측).
        every { editorViewModel.documentVersion } returns MutableStateFlow(0L).asStateFlow()
        // P111 — EditorInputLayer 손글씨 pre-gate 의 디버그 로그 분기가 이 레이어에 첫 VM
        //   selection read 를 만든다(D19/D23=A). 위 documentVersion 과 같은 이유로 relaxed
        //   mock 이 StateFlow<Selection> 반환을 유도하지 못한다. 이 클래스에서 pointer down 을
        //   주입해 손글씨 갈래에 도달하는 케이스는 이 테스트뿐이라 여기에만 둔다.
        every { editorViewModel.selection } returns MutableStateFlow(Selection.collapsed(cursor))
        val handwritingViewModel = HandwritingViewModel(editorViewModel)

        val delegate = ViewportManagerImpl()
        val recording = RecordingInputCoordinateResolver(delegate)

        // P1 밴드(P0 높이를 넘어선 content 지점)를 실제 주입 screen 점으로 정변환 — production
        //   forward 함수 재사용(테스트 setup, 오라클 아님. KDoc 참조).
        val viewportSize = IntSize(viewportWidthPx, viewportHeightPx)
        val transformState = delegate.computeInitialTransform(document, viewportSize, dpi)
        val pivot = ViewportPivot.center(viewportSize)
        val page0HeightPx = CoordinateSystem.emuToPixel(PageSize.A5.heightEmu, dpi)
        val (screenX, screenY) = transformState.contentToScreen(
            contentX = 100f,
            contentY = page0HeightPx + 100f,
            transformOriginX = pivot.x,
            transformOriginY = pivot.y
        )

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidthPx.toDp() },
                    height = with(density) { viewportHeightPx.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.ShapeDrawing,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculator = delegate,
                    inputCoordinateResolver = recording,
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    handwritingViewModel = handwritingViewModel,
                    cursor = cursor,
                    editorViewModel = editorViewModel,
                    fingerAsPenEnabled = true,
                    penConfig = PenConfig(penType = PenType.PEN),
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidthPx.toDp() },
                        height = with(density) { viewportHeightPx.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(EditorCanvasTestTags.VIEWPORT_BOX).performTouchInput {
            down(Offset(screenX, screenY))
            moveBy(Offset(5f, 5f))
            up()
        }
        composeTestRule.waitForIdle()

        // P1(그린 band) 로 pageTopContentPx 호출이 존재 — InkPreviewLayer 의 owner remember-블록이
        //   liveStroke.ownerPageId 로 resolver 를 호출했다는 원천 증거.
        assertThat(recording.pageTopCalls.any { it.pageId == page1Id }).isTrue()
        // P0(캐럿) 로의 호출은 없음 — cursor 소스 회귀 차단.
        assertThat(recording.pageTopCalls.any { it.pageId == page0Id }).isFalse()
    }

    /**
     * cursor 게이트 회귀 가드(증상 2 해소의 배선 축) — [EditorCanvas] 의 [InkPreviewLayer] 진입
     * 조건은 `handwritingViewModel != null` 단독이며 `cursor` 는 조건이 아니다. 캐럿이 아예 없는
     * 상태(`cursor = null`)에서도 진행 중 stroke 의 owner 로 resolver 가 호출됨을 봉인한다.
     *
     * 다른 wiring 가드는 cursor 를 non-null 로 호스팅하므로, 누군가 게이트를
     * `handwritingViewModel != null && cursor != null` 로 되돌려도 그쪽은 GREEN 을 유지한다 —
     * 이 케이스만이 그 회귀를 잡는다. `cursor = null` 이면 `EditorInputLayer` 자체가 placement
     * 되지 않으므로(같은 파일 EditorCanvas 의 별도 게이트) pointer 주입이 아니라
     * [HandwritingViewModel.startLiveStroke] 직접 구동으로 각인한다.
     */
    @Test
    fun editorCanvas_wiresInkPreviewOwnerPageTop_whenCursorIsNull() {
        val document = twoA5PageDoc()
        val page1Id = document.pages[1].id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        every { editorViewModel.documentVersion } returns MutableStateFlow(0L).asStateFlow()
        val handwritingViewModel = HandwritingViewModel(editorViewModel)

        val delegate = ViewportManagerImpl()
        val recording = RecordingInputCoordinateResolver(delegate)

        composeTestRule.setContent {
            val density = LocalDensity.current
            Box(
                modifier = Modifier.requiredSize(
                    width = with(density) { viewportWidthPx.toDp() },
                    height = with(density) { viewportHeightPx.toDp() }
                )
            ) {
                EditorCanvas(
                    document = document,
                    inputMode = InputMode.ShapeDrawing,
                    renderingPipeline = NoOpRenderingPipeline(),
                    viewportCalculator = delegate,
                    inputCoordinateResolver = recording,
                    positionCalculator = mockk<PositionCalculator>(relaxed = true),
                    handwritingViewModel = handwritingViewModel,
                    cursor = null,
                    editorViewModel = editorViewModel,
                    fingerAsPenEnabled = true,
                    penConfig = PenConfig(penType = PenType.PEN),
                    modifier = Modifier.requiredSize(
                        width = with(density) { viewportWidthPx.toDp() },
                        height = with(density) { viewportHeightPx.toDp() }
                    )
                )
            }
        }
        composeTestRule.waitForIdle()

        handwritingViewModel.startLiveStroke(page1Id, StrokePoint(x = 0L, y = 0L, pressure = 1.0f))
        handwritingViewModel.continueLiveStroke(StrokePoint(x = 1000L, y = 1000L, pressure = 1.0f))
        composeTestRule.waitForIdle()

        assertThat(recording.pageTopCalls.any { it.pageId == page1Id }).isTrue()
    }

    /**
     * [inkPreview_ownerPageTopNull_skipsPreview] 의 양성 대조 — 동일 하네스에서 resolver 가
     * non-null 을 돌려주면 같은 tag 의 Canvas 노드가 **존재**한다. 이 대조가 없으면 skip 가드의
     * 노드 부재 단언이 "어떤 조건에서도 Canvas 를 구성하지 않는" 회귀(modifier 미전달·tag 미적용)
     * 아래서도 통과하는 vacuous 오라클이 된다.
     */
    @Test
    fun inkPreview_ownerPageTopResolved_composesPreviewCanvas() {
        val document = Document.createEmpty()
        val ownerId = document.pages.first().id

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        val handwritingViewModel = HandwritingViewModel(editorViewModel)

        val resolver = mockk<InputCoordinateResolver>(relaxed = true)
        every { resolver.pageTopContentPx(any(), any(), any()) } returns 0f

        val tag = "ink_preview_canvas"
        composeTestRule.setContent {
            InkPreviewLayer(
                handwritingViewModel = handwritingViewModel,
                document = document,
                inputCoordinateResolver = resolver,
                dpi = dpi,
                penConfig = PenConfig(penType = PenType.PEN),
                positionCalculator = mockk<PositionCalculator>(relaxed = true),
                modifier = Modifier.testTag(tag)
            )
        }
        composeTestRule.waitForIdle()

        handwritingViewModel.startLiveStroke(ownerId, StrokePoint(x = 0L, y = 0L, pressure = 1.0f))
        handwritingViewModel.continueLiveStroke(StrokePoint(x = 1000L, y = 1000L, pressure = 1.0f))
        composeTestRule.waitForIdle()

        verify { resolver.pageTopContentPx(document, ownerId, dpi) }
        composeTestRule.onNodeWithTag(tag).assertExists()
    }

    /**
     * P3 skip 정합(배선 축) — [InputCoordinateResolver.pageTopContentPx] 가 `null`(owner page 가
     * document 에 없는 병적 일시 상태)을 반환하면 [InkPreviewLayer] 는 draw Canvas 노드 자체를
     * 구성하지 않는다 — `0f` fallback 부활의 배선 축 회귀 가드. 판별력은 위 양성 대조
     * ([inkPreview_ownerPageTopResolved_composesPreviewCanvas])가 세운다.
     */
    @Test
    fun inkPreview_ownerPageTopNull_skipsPreview() {
        val document = Document.createEmpty()
        val unknownOwner = PageId.generate() // document 에 없는 page — resolver 가 null 반환.

        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document).asStateFlow()
        val handwritingViewModel = HandwritingViewModel(editorViewModel)

        val resolver = mockk<InputCoordinateResolver>(relaxed = true)
        every { resolver.pageTopContentPx(any(), any(), any()) } returns null

        val tag = "ink_preview_canvas"
        composeTestRule.setContent {
            InkPreviewLayer(
                handwritingViewModel = handwritingViewModel,
                document = document,
                inputCoordinateResolver = resolver,
                dpi = dpi,
                penConfig = PenConfig(penType = PenType.PEN),
                positionCalculator = mockk<PositionCalculator>(relaxed = true),
                modifier = Modifier.testTag(tag)
            )
        }
        composeTestRule.waitForIdle()

        handwritingViewModel.startLiveStroke(unknownOwner, StrokePoint(x = 0L, y = 0L, pressure = 1.0f))
        handwritingViewModel.continueLiveStroke(StrokePoint(x = 1000L, y = 1000L, pressure = 1.0f))
        composeTestRule.waitForIdle()

        // resolver 는 unknownOwner 로 호출됐다(owner 해석 자체는 시도됨) — 그러나 null 반환이라
        //   Canvas 노드가 구성되지 않는다(`?: return` 이 Canvas(...) 호출 이전에 위치).
        verify { resolver.pageTopContentPx(document, unknownOwner, dpi) }
        composeTestRule.onNodeWithTag(tag).assertDoesNotExist()
    }

    // ==================== resolveOwnerPageClipPx (Y2, ADR-0127 P9) ====================

    /**
     * [resolveOwnerPageClipPx] 가 **owner 의** page 사각형을 고르는지(혼합 용지 — band 가 아닌
     * owner) 판별한다. 문서는 `[A4, A5]` 순서라, page-index 로 band 를 잘못 참조하는 결함이면
     * page[1] 조회가 A4 값을 반환해 이 리터럴과 어긋난다 — 상수 반환 stub 로는 통과 불가.
     */
    @Test
    fun resolveOwnerPageClipPx_forA5Page_returnsA5RectAtDpi72() {
        val document = mixedA4A5Doc()
        val dpi72 = 72f

        val clip = resolveOwnerPageClipPx(document, document.pages[1].id, dpi72)

        assertThat(clip).isNotNull()
        assertThat(clip!!.left).isWithin(0.001f).of(0f)
        assertThat(clip.top).isWithin(0.001f).of(0f)
        assertThat(clip.right).isWithin(0.001f).of(419.5276f)
        assertThat(clip.bottom).isWithin(0.001f).of(595.2756f)
    }

    /** 같은 문서의 page[0](A4) 는 page[1](A5) 과 다른 값을 반환한다 — band 무관 owner 선택 판별. */
    @Test
    fun resolveOwnerPageClipPx_forA4Page_returnsA4RectAtDpi72() {
        val document = mixedA4A5Doc()
        val dpi72 = 72f

        val clip = resolveOwnerPageClipPx(document, document.pages[0].id, dpi72)

        assertThat(clip).isNotNull()
        assertThat(clip!!.left).isWithin(0.001f).of(0f)
        assertThat(clip.top).isWithin(0.001f).of(0f)
        assertThat(clip.right).isWithin(0.001f).of(595.2756f)
        assertThat(clip.bottom).isWithin(0.001f).of(841.8898f)
    }

    /** owner page 가 [document] 에 없으면 `null` — 호출자([InkPreviewLayer])의 skip 계약(P3). */
    @Test
    fun resolveOwnerPageClipPx_forUnknownPageId_returnsNull() {
        val document = mixedA4A5Doc()
        val unknownOwner = PageId.generate()

        val clip = resolveOwnerPageClipPx(document, unknownOwner, 72f)

        assertThat(clip).isNull()
    }

    /** page[0]=A4·page[1]=A5 혼합 용지 문서 — Y2 legs 공용 fixture. */
    private fun mixedA4A5Doc(): Document {
        val page0 = pageWith(PageId.generate(), PageSize.A4)
        val page1 = pageWith(PageId.generate(), PageSize.A5)
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page0, page1), metadata = null)
    }

    private fun pageWith(pageId: PageId, size: PageSize): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = size,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }

    // ==================== 지원 타입 / fixture ====================

    /** 실 [ViewportManagerImpl] 을 감싸 [pageTopContentPx] 호출을 캡처하는 데코레이터(실 산출 위임). */
    private class RecordingInputCoordinateResolver(
        private val delegate: ViewportManagerImpl
    ) : InputCoordinateResolver by delegate {

        data class PageTopCall(val pageId: PageId, val result: Float?)

        val pageTopCalls = mutableListOf<PageTopCall>()

        override fun pageTopContentPx(document: Document, pageId: PageId, dpi: Float): Float? {
            val result = delegate.pageTopContentPx(document, pageId, dpi)
            pageTopCalls.add(PageTopCall(pageId, result))
            return result
        }
    }

    private fun twoA5PageDoc(): Document {
        val page0 = a5Page(PageId.generate())
        val page1 = a5Page(PageId.generate())
        return Document(id = DocumentId.generate(), pages = listOf<Page>(page0, page1), metadata = null)
    }

    private fun a5Page(pageId: PageId): PermanentPage {
        val base = Document.createEmpty().pages.first() as PermanentPage
        return PermanentPage(
            id = pageId,
            pageSettings = PageSettings(
                pageSize = PageSize.A5,
                margins = PageMargins(top = 0L, right = 0L, bottom = 0L, left = 0L)
            ),
            overlays = emptyList(),
            flow = base.flow,
            ephemeralPageIds = emptyList()
        )
    }
}
