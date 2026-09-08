package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.editor.CursorTarget
import com.starpiece.docunote.domain.editor.EditorCommand
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.rendering.InputCoordinateResolver
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Test

/**
 * [dispatchTapAtContentPixel] 의 여백(페이지 밖, `hit == null`) tap 소거 결선 단위 검증 —
 * `EditorInputLayer` pointer pump 전체를 호스팅하지 않고, resolver 를 stub 해 이 함수 하나만
 * 관측한다([SelectWordAtDispatchTest] 동형).
 *
 * 대조군(`hit resolved dispatches MoveCursor and does not collapse`) 은 무조건 호출로의
 * 과결선(hit 유무 불문 collapse 호출)을 잡는다.
 */
class TapOutsidePageCollapseGuardTest : BaseTest() {

    private val dpi = 160f
    private val document = Document(id = DocumentId.generate(), pages = emptyList(), metadata = null)

    @Test
    fun `hit miss collapses selection and dispatches nothing`() {
        val resolver = mockk<InputCoordinateResolver>()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every {
            resolver.contentPixelToPageLocalEMU(
                document = document,
                contentX = any(),
                contentY = any(),
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns null

        var onTapDispatchedCalls = 0

        dispatchTapAtContentPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            contentX = 999f,
            contentY = 999f,
            pointerType = PointerType.Touch,
            onTapDispatched = { onTapDispatchedCalls++ }
        )

        verify(exactly = 1) { editorViewModel.collapseSelectionIfActive() }
        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assertThat(onTapDispatchedCalls).isEqualTo(0)
    }

    @Test
    fun `hit resolved dispatches MoveCursor and does not collapse`() {
        val expectedPageId = PageId.generate()
        val expectedPoint = PointEMU(123_000L, 456_000L)
        val resolver = mockk<InputCoordinateResolver>()
        val editorViewModel = mockk<EditorViewModel>(relaxed = true)
        every {
            resolver.contentPixelToPageLocalEMU(
                document = document,
                contentX = 40f,
                contentY = 50f,
                dpi = dpi,
                transformStateProvider = any(),
                transformOriginScreenXProvider = any(),
                transformOriginScreenYProvider = any()
            )
        } returns PageLocalHit(expectedPageId, expectedPoint)

        var onTapDispatchedCalls = 0

        dispatchTapAtContentPixel(
            documentProvider = { document },
            editorViewModel = editorViewModel,
            inputCoordinateResolver = resolver,
            transformStateProvider = { TransformState.IDENTITY },
            transformOriginScreenXProvider = { 0f },
            transformOriginScreenYProvider = { 0f },
            dpi = dpi,
            contentX = 40f,
            contentY = 50f,
            pointerType = PointerType.Touch,
            onTapDispatched = { onTapDispatchedCalls++ }
        )

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.MoveCursor(
                    target = CursorTarget.Coordinate(pageId = expectedPageId, pointPageLocal = expectedPoint)
                )
            )
        }
        verify(exactly = 0) { editorViewModel.collapseSelectionIfActive() }
        assertThat(onTapDispatchedCalls).isEqualTo(1)
    }
}
