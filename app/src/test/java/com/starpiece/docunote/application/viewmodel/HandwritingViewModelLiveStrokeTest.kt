package com.starpiece.docunote.application.viewmodel

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.handwriting.model.PenType
import com.starpiece.docunote.domain.handwriting.model.StrokePoint
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/**
 * [HandwritingViewModel] 손글씨 생성(creation) owner SSoT 단위 가드 — D3/P2 봉인.
 *
 * # 검증 축
 *
 * [HandwritingViewModel.startLiveStroke] 이 각인한 owner([LiveStrokeState.ownerPageId])만이
 * [HandwritingViewModel.endLiveStroke] 의 [EditorCommand.AddOverlay] dispatch target 으로 흐름을
 * 봉인한다. [com.starpiece.docunote.presentation.compose.screens.layers.ElementCreationAttributionTest]
 * 가 실 `EditorInputLayer` pointer pump 로 "owner=band 각인" 원천을 봉인하는 것과 달리, 본 test 는
 * 그 관측 지점 이동(§2.10.5)으로 벌어지는 seam — "각인된 상태 owner 가 커밋 dispatch 까지 실제로
 * 흐르는가" — 을 ViewModel 단위로 봉인한다. [ShapeViewModelCommitOwnerTest] 의 도형 축 대칭.
 *
 * # 비검증 영역
 *
 * [HandwritingViewModelEraserTest] 가 다루는 eraseStrokeElementsAt path 는 본 test 영역 밖 —
 * startLiveStroke/continueLiveStroke/endLiveStroke/cancelLiveStroke(AddOverlay) path 만 다룬다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HandwritingViewModelLiveStrokeTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var handwritingViewModel: HandwritingViewModel

    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(emptyDocument())
        every { editorViewModel.document } returns documentFlow.asStateFlow()

        handwritingViewModel = HandwritingViewModel(editorViewModel)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * startLiveStroke(ownerPageId, …) 으로 각인한 owner 가 endLiveStroke() 의 AddOverlay dispatch
     * target 으로 그대로 흐른다 — targetPageId 인자 없는 endLiveStroke 이 각인된 상태만을 소비함을
     * 봉인한다.
     */
    @Test
    fun `startLiveStroke 각인 owner 로 endLiveStroke 이 AddOverlay dispatch`() {
        val ownerPageId = PageId.generate()

        handwritingViewModel.startLiveStroke(ownerPageId, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))

        val captured = slot<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        val element = handwritingViewModel.endLiveStroke(
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2.0f
        )

        verify(exactly = 1) { editorViewModel.dispatch(any<EditorCommand.AddOverlay>()) }
        assertEquals(ownerPageId, captured.captured.pageId)
        assertEquals(element, captured.captured.element)
        // 종료 후 상태 reset.
        assertNull(handwritingViewModel.liveStroke.value)
    }

    /**
     * 두 번 연속 그리기(owner 가 다른 page 로 바뀌는 시나리오) — 매 endLiveStroke 이 그 회차의
     * startLiveStroke 각인값만을 소비하고 이전 각인값이 잔존하지 않음을 봉인한다.
     */
    @Test
    fun `연속 그리기 — 각 endLiveStroke 은 직전 startLiveStroke 각인값만 소비`() {
        val firstOwner = PageId.generate()
        val secondOwner = PageId.generate()

        val captured = mutableListOf<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) } answers {
            captured.add(firstArg<EditorCommand.AddOverlay>())
        }

        handwritingViewModel.startLiveStroke(firstOwner, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))
        handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), 2.0f)

        handwritingViewModel.startLiveStroke(secondOwner, strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))
        handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), 2.0f)

        assertEquals(2, captured.size)
        assertEquals(firstOwner, captured[0].pageId)
        assertEquals(secondOwner, captured[1].pageId)
    }

    /**
     * startLiveStroke 없이 endLiveStroke() 호출 시 dispatch 0 — 상태 null 이면 no-op(현행 보존).
     */
    @Test
    fun `startLiveStroke 없이 endLiveStroke 호출 시 dispatch 0`() {
        val element = handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), 2.0f)

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.AddOverlay>()) }
        assertNull(element)
    }

    /**
     * cancelLiveStroke 후 endLiveStroke 은 상태가 이미 null 이므로 dispatch 0 + null 반환.
     */
    @Test
    fun `cancelLiveStroke 후 endLiveStroke 은 null 반환`() {
        handwritingViewModel.startLiveStroke(PageId.generate(), strokePoint(0L, 0L))
        handwritingViewModel.continueLiveStroke(strokePoint(100L, 100L))
        handwritingViewModel.cancelLiveStroke()

        val element = handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), 2.0f)

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.AddOverlay>()) }
        assertNull(element)
        assertNull(handwritingViewModel.liveStroke.value)
    }

    /**
     * point 수(2) 미만인 채 endLiveStroke 호출 시 무효 stroke 로 폐기 — dispatch 0 + 상태 reset.
     */
    @Test
    fun `point 1개 stroke 는 endLiveStroke 시 폐기`() {
        handwritingViewModel.startLiveStroke(PageId.generate(), strokePoint(0L, 0L))

        val element = handwritingViewModel.endLiveStroke(PenType.PEN, 0xFF000000.toInt(), 2.0f)

        verify(exactly = 0) { editorViewModel.dispatch(any<EditorCommand.AddOverlay>()) }
        assertNull(element)
        assertNull(handwritingViewModel.liveStroke.value)
    }

    /**
     * startLiveStroke 없는 continueLiveStroke 는 no-op — owner 없는 point 축적이 상태 null 유지로
     * 구조적으로 불가능함을 봉인한다(HandwritingViewModel.kt continueLiveStroke KDoc 계약).
     */
    @Test
    fun `startLiveStroke 없이 continueLiveStroke 호출 시 no-op`() {
        handwritingViewModel.continueLiveStroke(strokePoint(0L, 0L))

        assertNull(handwritingViewModel.liveStroke.value)
    }

    // ========================================
    // Fixture helpers
    // ========================================

    private fun strokePoint(x: Long, y: Long): StrokePoint =
        StrokePoint(x = x, y = y, pressure = 1.0f)

    private fun emptyDocument(): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }
}
