package com.starpiece.docunote.presentation.compose.screens.layers

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import com.google.common.truth.Truth.assertThat
import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.common.input.PointerKind
import com.starpiece.docunote.domain.document.model.PageId
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.presentation.gesture.GrabBase
import com.starpiece.docunote.presentation.rendering.PageLocalHit
import org.junit.Test

/**
 * 어댑터 경계 변환 helper 단위 테스트.
 *
 * 테스트 범위:
 * - `Offset → PointPx` 좌표 보존
 * - `PointerType → PointerKind` 5-arm 1:1 매핑
 * - `PageLocalHit → GrabBase` 동등 분해
 */
class GestureBoundaryConversionsTest : BaseTest() {

    // ── Offset → PointPx ────────────────────────────────────────────────────

    @Test
    fun `toPointPx preserves coordinates`() {
        val result = Offset(12.5f, -7.25f).toPointPx()

        assertThat(result).isEqualTo(PointPx(12.5f, -7.25f))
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

    // ── PageLocalHit → GrabBase ─────────────────────────────────────────────

    @Test
    fun `toGrabBase carries pageId and point unchanged`() {
        val pageId = PageId("page-1")
        val point = PointEMU(914_400L, 457_200L)

        val grabBase = PageLocalHit(pageId, point).toGrabBase()

        assertThat(grabBase).isEqualTo(GrabBase(pageId, point))
        assertThat(grabBase.pageId).isEqualTo(pageId)
        assertThat(grabBase.point).isEqualTo(point)
    }
}
