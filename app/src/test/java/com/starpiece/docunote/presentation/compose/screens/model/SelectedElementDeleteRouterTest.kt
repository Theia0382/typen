package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.application.viewmodel.ImageViewModel
import com.starpiece.docunote.application.viewmodel.ShapeViewModel
import com.starpiece.docunote.application.viewmodel.element.ContextMenuRequest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.layout.model.PointEMU
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 선택 element context menu 삭제 라우팅 (TC-3) 단위 테스트.
 *
 * # 검증 영역
 *
 * 1. 순수 helper [resolveSelectedElementDeleteTarget] 의 라우팅 판정 (Compose 무의존, JVM 직접
 *    도달) — non-null request 측 식별 (SHAPE / IMAGE / NONE).
 * 2. EditorScreen `onSelectedElementDelete` hub 의 결선 동형 — 순수 helper 가 식별한 측 VM 의
 *    삭제 메서드 (`deleteSelectedShape` / `deleteSelectedImage`) 위임 + 삭제 후 양 VM
 *    `dismissContextMenu()` 동반 (dangling 신호 가드).
 *
 * helper 가 라우팅 SSoT 이므로 hub 의 라우팅 분기는 helper 결과를 그대로 소비한다. 본 테스트는
 * helper 판정 + relaxed-mockk VM 위임/dismiss 호출을 검증해, hub 결선이 helper 와 동형임을
 * 봉인한다. VM 은 relaxed mockk — 삭제/dismiss 호출 사실만 verify (종착 dispatch 는 VM 내부
 * 책임으로 ShapeViewModelTest / ImageViewModelTest 가 별도 검증).
 */
class SelectedElementDeleteRouterTest : BaseTest() {

    private fun request(id: String): ContextMenuRequest =
        ContextMenuRequest(elementId = ElementId(id), anchor = PointEMU(100L, 200L))

    // ==================== (1) 순수 helper 라우팅 판정 ====================

    @Test
    fun `shape request non-null 이면 SHAPE 로 라우팅`() {
        val target = resolveSelectedElementDeleteTarget(
            shapeRequest = request("shape-1"),
            imageRequest = null
        )
        assertEquals(SelectedElementDeleteTarget.SHAPE, target)
    }

    @Test
    fun `image request non-null 이면 IMAGE 로 라우팅`() {
        val target = resolveSelectedElementDeleteTarget(
            shapeRequest = null,
            imageRequest = request("image-1")
        )
        assertEquals(SelectedElementDeleteTarget.IMAGE, target)
    }

    @Test
    fun `양쪽 null 이면 NONE`() {
        val target = resolveSelectedElementDeleteTarget(
            shapeRequest = null,
            imageRequest = null
        )
        assertEquals(SelectedElementDeleteTarget.NONE, target)
    }

    @Test
    fun `방어적 우선순위 - 양쪽 non-null 이면 SHAPE 우선`() {
        // cross-type 단일 선택 불변상 발생하지 않으나, 방어적 결정성 봉인.
        val target = resolveSelectedElementDeleteTarget(
            shapeRequest = request("shape-1"),
            imageRequest = request("image-1")
        )
        assertEquals(SelectedElementDeleteTarget.SHAPE, target)
    }

    // ==================== (2) hub 결선 동형 (helper + relaxed-mockk VM) ====================

    /**
     * EditorScreen `onSelectedElementDelete` hub 와 동형인 라우팅 로직 — 순수 helper 결과를
     * 그대로 소비해 측 VM 삭제 위임 + 양 VM dismiss.
     */
    private fun dispatchDelete(
        shapeVm: ShapeViewModel,
        imageVm: ImageViewModel,
        shapeRequest: ContextMenuRequest?,
        imageRequest: ContextMenuRequest?
    ) {
        when (resolveSelectedElementDeleteTarget(shapeRequest, imageRequest)) {
            SelectedElementDeleteTarget.SHAPE -> shapeVm.deleteSelectedShape()
            SelectedElementDeleteTarget.IMAGE -> imageVm.deleteSelectedImage()
            SelectedElementDeleteTarget.NONE -> Unit
        }
        shapeVm.dismissContextMenu()
        imageVm.dismissContextMenu()
    }

    @Test
    fun `shape 신호 활성 시 deleteSelectedShape 위임 + 양 VM dismiss`() {
        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val imageVm = mockk<ImageViewModel>(relaxed = true)

        dispatchDelete(shapeVm, imageVm, request("shape-1"), null)

        verify(exactly = 1) { shapeVm.deleteSelectedShape() }
        verify(exactly = 0) { imageVm.deleteSelectedImage() }
        verify(exactly = 1) { shapeVm.dismissContextMenu() }
        verify(exactly = 1) { imageVm.dismissContextMenu() }
    }

    @Test
    fun `image 신호 활성 시 deleteSelectedImage 위임 + 양 VM dismiss`() {
        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val imageVm = mockk<ImageViewModel>(relaxed = true)

        dispatchDelete(shapeVm, imageVm, null, request("image-1"))

        verify(exactly = 1) { imageVm.deleteSelectedImage() }
        verify(exactly = 0) { shapeVm.deleteSelectedShape() }
        verify(exactly = 1) { shapeVm.dismissContextMenu() }
        verify(exactly = 1) { imageVm.dismissContextMenu() }
    }

    @Test
    fun `양쪽 신호 null 이면 삭제 위임 0회 + 양 VM dismiss는 여전히 호출`() {
        val shapeVm = mockk<ShapeViewModel>(relaxed = true)
        val imageVm = mockk<ImageViewModel>(relaxed = true)

        dispatchDelete(shapeVm, imageVm, null, null)

        verify(exactly = 0) { shapeVm.deleteSelectedShape() }
        verify(exactly = 0) { imageVm.deleteSelectedImage() }
        verify(exactly = 1) { shapeVm.dismissContextMenu() }
        verify(exactly = 1) { imageVm.dismissContextMenu() }
    }
}
