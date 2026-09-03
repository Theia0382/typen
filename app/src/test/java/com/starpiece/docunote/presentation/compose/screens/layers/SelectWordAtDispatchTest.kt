package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.input.pointer.PointerType
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.EditorViewModel
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.document.model.DocumentId
import com.starpiece.docunote.domain.document.model.PageId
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
 * [dispatchSelectWordAtContentPixel] 단위 검증 (T-P7) — `EditorInputLayer` pointer pump 전체를
 * 호스팅하지 않고, resolver 를 stub 해 이 함수 하나만 관측한다.
 *
 * `onTapDispatched` 미호출 단언은 이 함수가 그 파라미터 자체를 갖지 않으므로 여기 두지 않는다
 * (그 단언이 항상 참이 되는 vacuous 오라클을 피한다) — P10 검증은
 * [TextLongPressExecuteGuardTest](실 [EditorInputLayer] 호스팅)가 봉인한다.
 */
class SelectWordAtDispatchTest : BaseTest() {

    private val dpi = 160f
    private val document = Document(id = DocumentId.generate(), pages = emptyList(), metadata = null)

    @Test
    fun `hit resolved dispatches SelectWordAt with literal pageId and point then calls onDispatched`() {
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

        var onDispatchedCalls = 0

        dispatchSelectWordAtContentPixel(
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
            onDispatched = { onDispatchedCalls++ }
        )

        verify(exactly = 1) {
            editorViewModel.dispatch(
                EditorCommand.SelectWordAt(pageId = expectedPageId, pointPageLocal = expectedPoint)
            )
        }
        assert(onDispatchedCalls == 1) { "onDispatched must be called exactly once, was $onDispatchedCalls" }
    }

    @Test
    fun `hit miss dispatches nothing and does not call onDispatched`() {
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

        var onDispatchedCalls = 0

        dispatchSelectWordAtContentPixel(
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
            onDispatched = { onDispatchedCalls++ }
        )

        verify(exactly = 0) { editorViewModel.dispatch(any()) }
        assert(onDispatchedCalls == 0) { "onDispatched must not be called on hit miss, was $onDispatchedCalls" }
    }
}
