package com.starpiece.typen.presentation.compose.screens.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.LineStyle
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.core.testing.BaseTest

/**
 * insert 탭 Image 스타일 패널 라우팅 / 표시값 derive 순수 helper 단위 테스트.
 *
 * # 검증 영역
 *
 * 1. [resolveImageStyleTarget] 라우팅 판정 (Compose 무의존, JVM 직접 도달) — 이미지 선택
 *    유무에 따른 SELECTED_ELEMENT / NONE 식별. Image 는 다음-그리기 스타일 상태가 없으므로
 *    Shape 의 NEXT_DRAW 등가물이 존재하지 않는다 — 비선택 = 적용 대상 없음 (drop).
 * 2. [resolvePanelImageStyle] derive — 선택 중 = 선택 element 의 style (non-null 이 InsertTab
 *    의 Image 스타일 섹션 전환 게이트를 겸한다), 비선택 = null (패널은 Shape 섹션 표시).
 * 3. EditorScreen `onImageStyleChanged` hub 의 결선 동형 — helper 판정을 when 으로 소비해
 *    SELECTED_ELEMENT → [ImageViewModel.updateSelectedImageStyle] 위임 / NONE → no-op drop
 *    (relaxed-mockk VM verify, SelectedShapeStyleRouterTest 의 hub 동형 패턴). 종착 dispatch
 *    는 VM 내부 책임으로 ImageViewModelTest 가 별도 검증한다.
 *
 * 두 함수는 `selectedImageElement` 단일 입력을 공유하므로 라우팅 판정 = 표시값 = builder base
 * 가 같은 snapshot 에서 파생된다 (동일-source 불변).
 */
class SelectedImageStyleRouterTest : BaseTest() {

    /** element 고유 style — 기본값(DEFAULT = border null)과 상이한 값 (빨강 8pt 테두리). */
    private val elementStyle = ImageStyle(
        border = LineStyle(color = 0xFFFF0000.toInt(), width = Pt(8.0f))
    )

    /** 비기본 style 의 ImageElement fixture. */
    private fun selectedElement(): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(left = Emu(0L), top = Emu(0L), right = Emu(1000L), bottom = Emu(1000L)),
        zOrder = 0,
        media = testMedia("img-fixture"),
        mimeType = "image/png",
        style = elementStyle
    )

    // ==================== 라우팅 판정 ====================

    @Test
    fun `이미지 선택 중이면 SELECTED_ELEMENT 로 라우팅`() {
        val target = resolveImageStyleTarget(selectedImageElement = selectedElement())
        assertEquals(ImageStyleTarget.SELECTED_ELEMENT, target)
    }

    @Test
    fun `이미지 선택 없음이면 NONE 으로 라우팅 - NEXT_DRAW 등가물 부재`() {
        val target = resolveImageStyleTarget(selectedImageElement = null)
        assertEquals(ImageStyleTarget.NONE, target)
    }

    // ==================== panel style derive ====================

    @Test
    fun `선택 중 패널 표시 style 은 선택 element 의 style`() {
        val style = resolvePanelImageStyle(selectedImageElement = selectedElement())
        assertEquals(elementStyle, style)
    }

    @Test
    fun `비선택이면 패널 표시 style 은 null - 전환 게이트 off`() {
        val style = resolvePanelImageStyle(selectedImageElement = null)
        assertNull(style)
    }

    // ==================== hub 결선 동형 ====================

    /**
     * EditorScreen `onImageStyleChanged` hub 와 동형인 라우팅 로직 — helper 판정을
     * `val target` 1회 바인딩으로 산출하고 when 분기가 그대로 소비한다 (판정-소비 단일
     * snapshot). NONE 은 no-op drop (패널 게이트로 정상 도달 불가 — emit↔deselect race
     * 방어 분기).
     */
    private fun dispatchStyle(
        imageVm: ImageViewModel,
        selectedImageElement: ImageElement?,
        imageStyle: ImageStyle
    ) {
        val target = resolveImageStyleTarget(selectedImageElement)
        when (target) {
            ImageStyleTarget.SELECTED_ELEMENT -> imageVm.updateSelectedImageStyle(imageStyle)
            ImageStyleTarget.NONE -> Unit
        }
    }

    @Test
    fun `이미지 선택 중 emit 은 updateSelectedImageStyle 로 위임`() {
        val imageVm = mockk<ImageViewModel>(relaxed = true)
        val emitted = elementStyle.withBorderWidth(Pt(5.0f))

        dispatchStyle(imageVm, selectedImageElement = selectedElement(), imageStyle = emitted)

        verify(exactly = 1) { imageVm.updateSelectedImageStyle(emitted) }
    }

    @Test
    fun `이미지 비선택 emit 은 drop - updateSelectedImageStyle 0회`() {
        val imageVm = mockk<ImageViewModel>(relaxed = true)
        val emitted = elementStyle.withBorderWidth(Pt(5.0f))

        dispatchStyle(imageVm, selectedImageElement = null, imageStyle = emitted)

        verify(exactly = 0) { imageVm.updateSelectedImageStyle(any()) }
    }
}
