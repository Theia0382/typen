package com.starpiece.typen.presentation.compose.screens.layers

import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Px
import com.starpiece.typen.viewport.PointPx
import com.starpiece.typen.core.rendering.PageLocalHit
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.common.input.PointerKind
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.presentation.compose.screens.input.resolveInputPointerKind
import com.starpiece.typen.presentation.compose.screens.input.toGrabBase
import com.starpiece.typen.presentation.compose.screens.input.toPointPx
import com.starpiece.typen.presentation.compose.screens.input.toPointerKind
import com.starpiece.typen.presentation.gesture.GrabBase
import org.junit.Test

/**
 * 어댑터 경계 변환 helper 단위 테스트.
 *
 * 테스트 범위:
 * - `Offset → PointPx` 좌표 보존
 * - `PointerType → PointerKind` 5-arm 1:1 매핑
 * - 첫 down 입력 포인터 종류 해상 — 측면 버튼(`BUTTON_STYLUS_PRIMARY`)을 누른 스타일러스만 지우개 입력
 * - `PageLocalHit → GrabBase` 동등 분해
 */
class GestureBoundaryConversionsTest : BaseTest() {

    // ── Offset → PointPx ────────────────────────────────────────────────────

    @Test
    fun `toPointPx preserves coordinates`() {
        val result = Offset(12.5f, -7.25f).toPointPx()

        assertThat(result).isEqualTo(PointPx(Px(12.5f), Px(-7.25f)))
    }

    @Test
    fun `toPointPx maps zero offset to origin`() {
        assertThat(Offset.Zero.toPointPx()).isEqualTo(PointPx.ORIGIN)
    }

    // ── PointerType → PointerKind ───────────────────────────────────────────

    @Test
    fun `toPointerKind maps Touch`() {
        assertThat(PointerType.Touch.toPointerKind()).isEqualTo(PointerKind.Touch)
    }

    @Test
    fun `toPointerKind maps Stylus`() {
        assertThat(PointerType.Stylus.toPointerKind()).isEqualTo(PointerKind.Stylus)
    }

    @Test
    fun `toPointerKind maps Eraser`() {
        assertThat(PointerType.Eraser.toPointerKind()).isEqualTo(PointerKind.Eraser)
    }

    @Test
    fun `toPointerKind maps Mouse`() {
        assertThat(PointerType.Mouse.toPointerKind()).isEqualTo(PointerKind.Mouse)
    }

    @Test
    fun `toPointerKind maps Unknown to Unknown`() {
        assertThat(PointerType.Unknown.toPointerKind()).isEqualTo(PointerKind.Unknown)
    }

    // ── 첫 down 입력 포인터 종류 해상 ───────────────────────────────────────

    @Test
    fun `resolveInputPointerKind - 버튼 없는 스타일러스는 스타일러스`() {
        assertThat(resolveInputPointerKind(PointerType.Stylus, PointerButtons(0))).isEqualTo(PointerKind.Stylus)
    }

    @Test
    fun `resolveInputPointerKind - 측면 버튼을 누른 스타일러스는 지우개 입력`() {
        assertThat(resolveInputPointerKind(PointerType.Stylus, PointerButtons(MotionEvent.BUTTON_STYLUS_PRIMARY)))
            .isEqualTo(PointerKind.Eraser)
    }

    @Test
    fun `resolveInputPointerKind - 둘째 버튼을 누른 스타일러스는 스타일러스`() {
        assertThat(resolveInputPointerKind(PointerType.Stylus, PointerButtons(MotionEvent.BUTTON_STYLUS_SECONDARY)))
            .isEqualTo(PointerKind.Stylus)
    }

    @Test
    fun `resolveInputPointerKind - 마우스 좌클릭은 마우스`() {
        assertThat(resolveInputPointerKind(PointerType.Mouse, PointerButtons(MotionEvent.BUTTON_PRIMARY)))
            .isEqualTo(PointerKind.Mouse)
    }

    @Test
    fun `resolveInputPointerKind - 손가락은 버튼 상태와 무관하게 손가락`() {
        assertThat(resolveInputPointerKind(PointerType.Touch, PointerButtons(MotionEvent.BUTTON_STYLUS_PRIMARY)))
            .isEqualTo(PointerKind.Touch)
        assertThat(resolveInputPointerKind(PointerType.Touch, PointerButtons(0))).isEqualTo(PointerKind.Touch)
    }

    @Test
    fun `resolveInputPointerKind - 지우개 끝은 지우개 입력`() {
        assertThat(resolveInputPointerKind(PointerType.Eraser, PointerButtons(0))).isEqualTo(PointerKind.Eraser)
    }

    // ── PageLocalHit → GrabBase ─────────────────────────────────────────────

    @Test
    fun `toGrabBase carries pageId and point unchanged`() {
        val pageId = PageId("page-1")
        val point = PointEMU(Emu(914_400L), Emu(457_200L))

        val grabBase = PageLocalHit(pageId, point).toGrabBase()

        assertThat(grabBase).isEqualTo(GrabBase(pageId, point))
        assertThat(grabBase.pageId).isEqualTo(pageId)
        assertThat(grabBase.point).isEqualTo(point)
    }
}
