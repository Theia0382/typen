package com.starpiece.typen.document.layout.domain.model

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import org.junit.Test

/**
 * HandlePosition crop 핸들 단위 테스트
 *
 * crop 편집 mode(CROPPING)에서 사용하는 CROP_* 핸들 8종의 분류(isCropHandle),
 * resize 핸들과의 분리(isResizeHandle), 방향 부호(resize 대칭),
 * 좌표 계산(cropHandlePositions)을 검증합니다.
 *
 * 좌표 기대값은 production 산식 재유도(replica)가 아닌 독립 리터럴로 계산합니다.
 */
class HandlePositionCropTest {

    private val cropHandles = listOf(
        HandlePosition.CROP_TOP_LEFT,
        HandlePosition.CROP_TOP_CENTER,
        HandlePosition.CROP_TOP_RIGHT,
        HandlePosition.CROP_MIDDLE_LEFT,
        HandlePosition.CROP_MIDDLE_RIGHT,
        HandlePosition.CROP_BOTTOM_LEFT,
        HandlePosition.CROP_BOTTOM_CENTER,
        HandlePosition.CROP_BOTTOM_RIGHT
    )

    // ========================================================================
    // isCropHandle 분류
    // ========================================================================

    @Test
    fun `isCropHandle should be true for all eight crop handles`() {
        cropHandles.forEach { handle ->
            assertThat(handle.isCropHandle()).isTrue()
        }
    }

    @Test
    fun `isCropHandle should be false for resize rotation and line handles`() {
        val nonCrop = listOf(
            HandlePosition.TOP_LEFT,
            HandlePosition.TOP_CENTER,
            HandlePosition.TOP_RIGHT,
            HandlePosition.MIDDLE_LEFT,
            HandlePosition.MIDDLE_RIGHT,
            HandlePosition.BOTTOM_LEFT,
            HandlePosition.BOTTOM_CENTER,
            HandlePosition.BOTTOM_RIGHT,
            HandlePosition.ROTATION,
            HandlePosition.LINE_START,
            HandlePosition.LINE_END
        )
        nonCrop.forEach { handle ->
            assertThat(handle.isCropHandle()).isFalse()
        }
    }

    @Test
    fun `CROP_HANDLES set should contain exactly the eight crop handles`() {
        assertThat(HandlePosition.CROP_HANDLES).containsExactlyElementsIn(cropHandles)
    }

    // ========================================================================
    // resize 핸들과의 분리 (crop 은 resize 핸들이 아님)
    // ========================================================================

    @Test
    fun `isResizeHandle should be false for crop handles`() {
        cropHandles.forEach { handle ->
            assertThat(handle.isResizeHandle()).isFalse()
        }
    }

    @Test
    fun `isResizeHandle should remain true for bounds resize handles`() {
        val resizeHandles = listOf(
            HandlePosition.TOP_LEFT,
            HandlePosition.TOP_CENTER,
            HandlePosition.TOP_RIGHT,
            HandlePosition.MIDDLE_LEFT,
            HandlePosition.MIDDLE_RIGHT,
            HandlePosition.BOTTOM_LEFT,
            HandlePosition.BOTTOM_CENTER,
            HandlePosition.BOTTOM_RIGHT
        )
        resizeHandles.forEach { handle ->
            assertThat(handle.isResizeHandle()).isTrue()
        }
    }

    // ========================================================================
    // 방향 부호 (resize 대칭 — adjustCropRect 가 부호를 소비)
    // ========================================================================

    @Test
    fun `crop handles should mirror resize direction signs`() {
        // 독립 리터럴: 각 핸들의 (deltaXSign, deltaYSign) 기대값.
        val expected = mapOf(
            HandlePosition.CROP_TOP_LEFT to Pair(-1, -1),
            HandlePosition.CROP_TOP_CENTER to Pair(0, -1),
            HandlePosition.CROP_TOP_RIGHT to Pair(1, -1),
            HandlePosition.CROP_MIDDLE_LEFT to Pair(-1, 0),
            HandlePosition.CROP_MIDDLE_RIGHT to Pair(1, 0),
            HandlePosition.CROP_BOTTOM_LEFT to Pair(-1, 1),
            HandlePosition.CROP_BOTTOM_CENTER to Pair(0, 1),
            HandlePosition.CROP_BOTTOM_RIGHT to Pair(1, 1)
        )
        expected.forEach { (handle, signs) ->
            assertThat(handle.deltaXSign).isEqualTo(signs.first)
            assertThat(handle.deltaYSign).isEqualTo(signs.second)
        }
    }

    // ========================================================================
    // cropHandlePositions 좌표 (독립 리터럴)
    // ========================================================================

    @Test
    fun `cropHandlePositions should compute eight positions without rotation`() {
        // cropRect: left=100, top=200, right=500, bottom=600
        // → centerX=300, centerY=400 (독립 계산).
        val cropRect = RectEMU(left = Emu(100), top = Emu(200), right = Emu(500), bottom = Emu(600))

        val positions = HandlePosition.cropHandlePositions(cropRect)

        assertThat(positions).hasSize(8)
        assertThat(positions.keys).containsExactlyElementsIn(cropHandles)
        assertThat(positions).doesNotContainKey(HandlePosition.ROTATION)

        assertThat(positions[HandlePosition.CROP_TOP_LEFT])
            .isEqualTo(PointEMU(Emu(100), Emu(200)))
        assertThat(positions[HandlePosition.CROP_TOP_CENTER])
            .isEqualTo(PointEMU(Emu(300), Emu(200)))
        assertThat(positions[HandlePosition.CROP_TOP_RIGHT])
            .isEqualTo(PointEMU(Emu(500), Emu(200)))
        assertThat(positions[HandlePosition.CROP_MIDDLE_LEFT])
            .isEqualTo(PointEMU(Emu(100), Emu(400)))
        assertThat(positions[HandlePosition.CROP_MIDDLE_RIGHT])
            .isEqualTo(PointEMU(Emu(500), Emu(400)))
        assertThat(positions[HandlePosition.CROP_BOTTOM_LEFT])
            .isEqualTo(PointEMU(Emu(100), Emu(600)))
        assertThat(positions[HandlePosition.CROP_BOTTOM_CENTER])
            .isEqualTo(PointEMU(Emu(300), Emu(600)))
        assertThat(positions[HandlePosition.CROP_BOTTOM_RIGHT])
            .isEqualTo(PointEMU(Emu(500), Emu(600)))
    }

    // ========================================================================
    // findHandleAt 는 crop 핸들 맵으로도 동작 (mode 분기 재사용)
    // ========================================================================

    @Test
    fun `findHandleAt should resolve a crop handle from crop position map`() {
        val cropRect = RectEMU(left = Emu(100), top = Emu(200), right = Emu(500), bottom = Emu(600))
        val positions = HandlePosition.cropHandlePositions(cropRect)

        // 작은 crop rect 에서 핸들 간 간격(200 EMU)보다 작은 반경으로 정확 히트만 판정.
        val hit = HandlePosition.findHandleAt(
            x = Emu(500),
            y = Emu(600),
            handles = positions,
            radius = Emu(100)
        )

        assertThat(hit).isEqualTo(HandlePosition.CROP_BOTTOM_RIGHT)
    }

    @Test
    fun `cropModeHandlePositions — crop 8방향 뒤에 회전 핸들이 crop rect 상단 중앙 위 오프셋 자리`() {
        val positions = HandlePosition.cropModeHandlePositions(RectEMU(Emu(1000), Emu(2000), Emu(5000), Emu(4000)), rotationHandleOffsetEmu = Emu(600))

        assertThat(positions.keys.toList()).containsExactly(
            HandlePosition.CROP_TOP_LEFT, HandlePosition.CROP_TOP_CENTER, HandlePosition.CROP_TOP_RIGHT,
            HandlePosition.CROP_MIDDLE_LEFT, HandlePosition.CROP_MIDDLE_RIGHT,
            HandlePosition.CROP_BOTTOM_LEFT, HandlePosition.CROP_BOTTOM_CENTER, HandlePosition.CROP_BOTTOM_RIGHT,
            HandlePosition.ROTATION
        ).inOrder()
        // 중심 x = 3000, 상단 2000 − 600 = 1400 — 일반 선택 9 핸들의 회전 핸들과 같은 자리.
        assertThat(positions[HandlePosition.ROTATION]).isEqualTo(PointEMU(Emu(3000), Emu(1400)))
        assertThat(HandlePosition.boundsHandlePositions(RectEMU(Emu(1000), Emu(2000), Emu(5000), Emu(4000)), Emu(600), includeEdgeMidpoints = true)[HandlePosition.ROTATION])
            .isEqualTo(PointEMU(Emu(3000), Emu(1400)))
    }

    @Test
    fun `rotationHandleWhileDragging — 중심 위 grab 반높이 + 오프셋 자리의 element 로컬 점`() {
        // 반지름 = grab 반높이 1000 + 오프셋 500 = 1500 — 중심 바로 위. 화면의 회전은 element 변환이 준다.
        assertThat(HandlePosition.rotationHandleWhileDragging(PointEMU(Emu(0), Emu(0)), Emu(1000), Emu(500))).isEqualTo(PointEMU(Emu(0), Emu(-1500)))
        assertThat(HandlePosition.rotationHandleWhileDragging(PointEMU(Emu(3000), Emu(2000)), Emu(1000), Emu(500))).isEqualTo(PointEMU(Emu(3000), Emu(500)))
        // crop rect 가 끄는 동안 줄어도(현재 반높이 < grab 반높이) 자리는 grab 반높이 기준이다.
        assertThat(HandlePosition.rotationHandleWhileDragging(PointEMU(Emu(3000), Emu(2000)), Emu(1200), Emu(500))).isEqualTo(PointEMU(Emu(3000), Emu(300)))
    }
}
