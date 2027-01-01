package com.starpiece.typen.document.layout.domain.model

import com.starpiece.typen.document.Emu
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.document.RectEMU
import org.junit.Test

/**
 * [HandlePosition.findHandleAt] 겹침 최근접 판정 단위 테스트.
 *
 * 반경 안에 후보가 여럿일 때 순회상 첫 매치가 아니라 거리 최소(최근접)를 반환하고,
 * 거리가 동률이면 순회 순서상 먼저 나온 핸들을 반환함을 검증합니다.
 * 기대값은 손계산 독립 리터럴입니다(production 산식 재유도 없음).
 */
class HandlePositionNearestHitTest {

    private val bounds = RectEMU(left = Emu(0), top = Emu(0), right = Emu(1_000_000), bottom = Emu(1_000_000))

    @Test
    fun `findHandleAt should return nearest handle not first match when rotation center is within top center radius`() {
        // ROTATION = (500000, 0 - 180000) = (500000, -180000) — 회전 오프셋 180,000 EMU 고정.
        // TOP_CENTER = (500000, 0). 질의점 (500000, -180000) 과의 거리 — TOP_CENTER 180,000 / ROTATION 0.
        // 반경 200,000 안에 둘 다 든다. 순회 순서(TOP_LEFT..BOTTOM_RIGHT..ROTATION)상 TOP_CENTER 가
        // ROTATION 보다 먼저 나오므로 첫 매치는 TOP_CENTER 이지만, 최근접은 거리 0 인 ROTATION 이다.
        val handles = HandlePosition.boundsHandlePositions(bounds, rotationHandleOffsetEmu = Emu(180_000L), includeEdgeMidpoints = true)

        val result = HandlePosition.findHandleAt(
            x = Emu(500_000L),
            y = Emu(-180_000L),
            handles = handles,
            radius = Emu(200_000)
        )

        assertThat(result).isEqualTo(HandlePosition.ROTATION)
    }

    @Test
    fun `findHandleAt should break ties by iteration order when two candidates are equidistant`() {
        // BOTTOM_CENTER = (500000, 1000000), BOTTOM_RIGHT = (1000000, 1000000).
        // 질의점 (750000, 1000000) 과의 거리 — 둘 다 250,000 로 동률.
        // 순회 순서상 BOTTOM_CENTER 가 BOTTOM_RIGHT 보다 먼저 나오므로 동률 시 BOTTOM_CENTER 를 반환한다.
        val handles = HandlePosition.boundsHandlePositions(bounds, rotationHandleOffsetEmu = Emu(180_000L), includeEdgeMidpoints = true)

        val result = HandlePosition.findHandleAt(
            x = Emu(750_000L),
            y = Emu(1_000_000L),
            handles = handles,
            radius = Emu(300_000)
        )

        assertThat(result).isEqualTo(HandlePosition.BOTTOM_CENTER)
    }

    /**
     * 변 중점을 빼면(기운 crop 의 이미지) 꼭짓점 4 + 회전만 남고, 순서는 9 핸들 순서에서 변 중점만 빠진 것이다.
     * TOP_CENTER 자리 (500000, 0) 는 어느 핸들 반경(100,000)에도 들지 않는다 — TOP_LEFT · TOP_RIGHT 와 500,000,
     * ROTATION(500000, −180000) 과 180,000 떨어져 있다.
     */
    @Test
    fun `boundsHandlePositions without edge midpoints keeps corners and rotation in order`() {
        val handles = HandlePosition.boundsHandlePositions(bounds, rotationHandleOffsetEmu = Emu(180_000L), includeEdgeMidpoints = false)

        assertThat(handles.keys).containsExactly(
            HandlePosition.TOP_LEFT, HandlePosition.TOP_RIGHT,
            HandlePosition.BOTTOM_LEFT, HandlePosition.BOTTOM_RIGHT,
            HandlePosition.ROTATION
        ).inOrder()
        assertThat(HandlePosition.findHandleAt(x = Emu(500_000L), y = Emu(0L), handles = handles, radius = Emu(100_000))).isNull()
        assertThat(
            HandlePosition.boundsHandlePositions(bounds, rotationHandleOffsetEmu = Emu(180_000L), includeEdgeMidpoints = true).keys
        ).hasSize(9)
    }
}
