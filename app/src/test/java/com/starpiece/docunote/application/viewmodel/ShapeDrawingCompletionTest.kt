package com.starpiece.docunote.application.viewmodel

import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.Page
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.document.model.PageSettings
import com.starpiece.docunote.domain.document.model.PermanentPage
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.ShapeEngine
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import io.mockk.every
import io.mockk.mockk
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
import org.junit.Before
import org.junit.Test

/**
 * [ShapeViewModel.completedDrawings] — 도형 그리기 완결 횟수는 손을 떼어 마친 그리기(확정 · 너무 작음 폐기 · 확정 실패
 * 복귀)에서만 1 늘고, 취소([ShapeViewModel.cancelDrawing])에서는 늘지 않는다. 도형 도구의 1회성 무장은 이 증가로만
 * 풀린다.
 *
 * | 경로 | 완결 횟수 |
 * |---|---|
 * | 그리기 시작 → 취소 | 0 (불변) |
 * | 그리기 시작 → 확정(크기 충분) | 1 |
 * | 그리기 시작 → 너무 작음 폐기(이동 0) | 1 |
 * | 그리기 시작 → 확정 중 예외 | 1 |
 *
 * 너무 작음 기준은 0.1 inch = 91,440 EMU — 이동 0 은 그 아래, (200,000, 200,000) 대각선은 위다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ShapeDrawingCompletionTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var shapeEngine: ShapeEngine
    private lateinit var shapeViewModel: ShapeViewModel
    private val ownerPageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        shapeEngine = mockk(relaxed = true)
        every { editorViewModel.document } returns MutableStateFlow(document()).asStateFlow()
        shapeViewModel = ShapeViewModel(shapeEngine = shapeEngine, editorViewModel = editorViewModel)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `취소는 완결 횟수를 늘리지 않는다`() = runTest {
        shapeViewModel.startDrawing(ownerPageId, PointEMU(0L, 0L))
        shapeViewModel.updateDrawing(PointEMU(200_000L, 200_000L))

        shapeViewModel.cancelDrawing()

        assertThat(shapeViewModel.completedDrawings.value).isEqualTo(0L)
        assertThat(shapeViewModel.drawingMode.value).isEqualTo(ShapeDrawingMode.IDLE)
    }

    @Test
    fun `확정은 완결 횟수를 1 늘린다`() = runTest {
        every { shapeEngine.buildShape(any(), any(), any(), any()) } returns shapeFixture()
        shapeViewModel.startDrawing(ownerPageId, PointEMU(0L, 0L))
        shapeViewModel.updateDrawing(PointEMU(200_000L, 200_000L))

        shapeViewModel.commitShape()

        // 확정 성공 경로를 지났다 — 도형 추가 dispatch 1회(예외 복귀 경로가 아니다).
        verify(exactly = 1) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertThat(shapeViewModel.completedDrawings.value).isEqualTo(1L)
    }

    @Test
    fun `너무 작아 버린 그리기도 완결이다`() = runTest {
        shapeViewModel.startDrawing(ownerPageId, PointEMU(0L, 0L))

        shapeViewModel.commitShape()

        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertThat(shapeViewModel.completedDrawings.value).isEqualTo(1L)
        assertThat(shapeViewModel.liveShapeState.value).isNull()
    }

    @Test
    fun `확정 중 예외로 복귀한 그리기도 완결이다`() = runTest {
        every { shapeEngine.buildShape(any(), any(), any(), any()) } throws IllegalStateException("build failed")
        shapeViewModel.startDrawing(ownerPageId, PointEMU(0L, 0L))
        shapeViewModel.updateDrawing(PointEMU(200_000L, 200_000L))

        shapeViewModel.commitShape()

        verify(exactly = 0) { editorViewModel.dispatch(match { it is EditorCommand.AddOverlay }) }
        assertThat(shapeViewModel.completedDrawings.value).isEqualTo(1L)
        assertThat(shapeViewModel.liveShapeState.value).isNull()
    }

    private fun shapeFixture(): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(left = 0L, top = 0L, right = 200_000L, bottom = 200_000L),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(0L, 0L), PointEMU(200_000L, 200_000L))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    private fun document(): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val page = PermanentPage(
            id = ownerPageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = emptyList(),
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(page), metadata = null)
    }
}
