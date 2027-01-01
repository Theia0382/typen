package com.starpiece.typen.application.viewmodel

import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.shape.ShapeEngine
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
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * [ShapeViewModel] 도형 생성(creation) owner SSoT 단위 가드 — 그리기 시작이 각인한 owner 가 확정 dispatch 의 대상이다.
 *
 * # 검증 축
 *
 * [ShapeViewModel.startDrawing] 이 각인한 owner([LiveShapeState.ownerPageId])만이
 * [ShapeViewModel.commitShape] 의 [EditorCommand.AddOverlay] dispatch target 으로 흐름을 봉인한다.
 * [ElementCreationAttributionTest] 가 실 [com.starpiece.typen.presentation.compose.screens.input.EditorInputLayer]
 * pointer pump 로 "owner=band 각인" 원천을 봉인하는 것과 달리, 본 test 는 owner 를 시작에서 각인하고 확정에서는
 * page 인자를 받지 않는 구조가 만드는 seam — "각인된 상태 owner 가 커밋 dispatch 까지 실제로 흐르는가" — 을 ViewModel 단위로 봉인한다.
 *
 * # 비검증 영역
 *
 * [ShapeViewModelTest] 가 다루는 delete / style(ReplaceOverlay · RemoveOverlay) path 는
 * 본 test 영역 밖 — commitShape(AddOverlay) path 만 다룬다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShapeViewModelCommitOwnerTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private lateinit var shapeEngine: ShapeEngine
    private lateinit var shapeViewModel: ShapeViewModel

    @Before
    fun setUp() {
        // viewModelScope (Dispatchers.Main) → UnconfinedTestDispatcher 로 교체.
        Dispatchers.setMain(UnconfinedTestDispatcher())

        editorViewModel = mockk(relaxed = true)
        shapeEngine = mockk(relaxed = true)

        documentFlow = MutableStateFlow(emptyDocument())
        every { editorViewModel.document } returns documentFlow.asStateFlow()

        shapeViewModel = ShapeViewModel(
            shapeEngine = shapeEngine,
            editorViewModel = editorViewModel,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry(),
            pageTranslation = DefaultElementPageTranslation()
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * startDrawing(ownerPageId, …) 으로 각인한 owner 가 commitShape() 의 AddOverlay dispatch
     * target 으로 그대로 흐른다 — 인자 없는 commitShape 이 각인된 상태만을 소비함을 봉인한다.
     */
    @Test
    fun `startDrawing 각인 owner 로 commitShape 이 AddOverlay dispatch`() = runTest {
        val ownerPageId = PageId.generate()
        val builtElement = shapeElementFixture()
        every {
            shapeEngine.buildShape(any(), any(), any(), any())
        } returns builtElement

        shapeViewModel.startDrawing(ownerPageId, PointEMU(Emu(0L), Emu(0L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(200_000L), Emu(200_000L)))

        val captured = slot<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(capture(captured)) } returns Unit

        shapeViewModel.commitShape()

        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertEquals(EditorCommand.AddOverlay.Target.Page(ownerPageId), captured.captured.target)
        assertEquals(builtElement, captured.captured.element)
    }

    /**
     * 두 번 연속 그리기(owner 가 다른 page 로 바뀌는 시나리오) — 매 commitShape 이 그 회차의
     * startDrawing 각인값만을 소비하고 이전 각인값이 잔존하지 않음을 봉인한다.
     */
    @Test
    fun `연속 그리기 — 각 commitShape 은 직전 startDrawing 각인값만 소비`() = runTest {
        val firstOwner = PageId.generate()
        val secondOwner = PageId.generate()
        every {
            shapeEngine.buildShape(any(), any(), any(), any())
        } returns shapeElementFixture()

        val captured = mutableListOf<EditorCommand.AddOverlay>()
        every { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) } answers {
            captured.add(firstArg<EditorCommand.AddOverlay>())
        }

        shapeViewModel.startDrawing(firstOwner, PointEMU(Emu(0L), Emu(0L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(200_000L), Emu(200_000L)))
        shapeViewModel.commitShape()

        shapeViewModel.startDrawing(secondOwner, PointEMU(Emu(0L), Emu(0L)))
        shapeViewModel.updateDrawing(PointEMU(Emu(200_000L), Emu(200_000L)))
        shapeViewModel.commitShape()

        assertEquals(2, captured.size)
        assertEquals(EditorCommand.AddOverlay.Target.Page(firstOwner), captured[0].target)
        assertEquals(EditorCommand.AddOverlay.Target.Page(secondOwner), captured[1].target)
    }

    /**
     * startDrawing 없이 commitShape() 호출 시 dispatch 0 — 상태 null 이면 no-op(현행 보존).
     */
    @Test
    fun `startDrawing 없이 commitShape 호출 시 dispatch 0`() = runTest {
        shapeViewModel.commitShape()

        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
    }

    // ========================================
    // Fixture helpers
    // ========================================

    private fun shapeElementFixture(): ShapeElement =
        ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(200_000L), bottom = Emu(200_000L)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(PointEMU(Emu(0L), Emu(0L)), PointEMU(Emu(200_000L), Emu(200_000L)))
            ),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )

    private fun emptyDocument(): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = PageId.generate(),
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }
}
