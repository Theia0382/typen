package com.starpiece.typen.document.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testStroke
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU

/**
 * [ElementTransform.transformedCorners] / [ElementTransform.transformedAabb] /
 * `PageElement.displayBoundsEmu` 단위 가드.
 *
 * 공통 입력 `bounds = RectEMU(1_000_000, 2_000_000, 3_000_000, 5_000_000)`
 * (centerX=2_000_000 / centerY=3_500_000 / width=2_000_000 / height=3_000_000) —
 * `SelectedElementMenuAnchorTest`
 * 와 같은 bounds 를 재사용해 두 테스트의 회전 절단 실측이 서로 교차 검증된다.
 *
 * # ±1 EMU 허용 (회전 leg — `SelectedElementMenuAnchorTest` H3·H4 규약 승계)
 *
 * [ElementTransform.apply] 는 회전을 `Math.toRadians` → `sin`/`cos`(Double) 경유 후
 * `.toLong()` 으로 절단한다. 180°/90° 의 `sin`/`cos` 가 부동소수점 상 정확히 0 이 아니므로
 * 좌표가 마지막 EMU 자리에서 ±1 흔들릴 수 있다 — 판별 delta 가 10⁵ EMU 규모이므로 이 허용이
 * 판별력을 손상시키지 않는다. 기대값은 전부 **리터럴 상수**다(손계산 — `apply`/`transformedCorners`
 * 재호출로 조립하지 않는다).
 */
class ElementDisplayBoundsTest {

    private val bounds = RectEMU(left = Emu(1_000_000), top = Emu(2_000_000), right = Emu(3_000_000), bottom = Emu(5_000_000))

    // ========================================================================
    // transformedAabb — 4 leg
    // ========================================================================

    @Test
    fun `transformedAabb identity — bounds 그대로`() {
        val aabb = ElementTransform.IDENTITY.transformedAabb(bounds)

        assertEquals(bounds, aabb)
    }

    @Test
    fun `transformedAabb 이동 — bounds 가 이동량만큼 평행이동`() {
        val transform = ElementTransform(offsetX = Emu(700_000), offsetY = Emu(-300_000))

        val aabb = transform.transformedAabb(bounds)

        assertEquals(RectEMU(left = Emu(1_700_000), top = Emu(1_700_000), right = Emu(3_700_000), bottom = Emu(4_700_000)), aabb)
    }

    @Test
    fun `transformedAabb 회전 180도 — 직사각형이 자기 복귀해 bounds 와 동일(허용오차)`() {
        val transform = ElementTransform(rotation = 180f)

        val aabb = transform.transformedAabb(bounds)

        assertRectEmuWithinTolerance(bounds, aabb)
    }

    @Test
    fun `transformedAabb 회전 90도 — 가로세로 extent 가 뒤바뀐다(회전 반영의 유일 판별면)`() {
        val transform = ElementTransform(rotation = 90f)

        val aabb = transform.transformedAabb(bounds)

        // 이상값: centerX=2_000_000 / centerY=3_500_000 를 중심으로 반너비 <-> 반높이가 교환된다
        // (반너비 1_000_000 -> 반높이가 되고, 반높이 1_500_000 -> 반너비가 된다).
        assertRectEmuWithinTolerance(
            RectEMU(left = Emu(500_000), top = Emu(2_500_000), right = Emu(3_500_000), bottom = Emu(4_500_000)),
            aabb
        )
    }

    // ========================================================================
    // transformedCorners — 2 leg
    // ========================================================================

    @Test
    fun `transformedCorners identity — 둘레 순서(topLeft to topRight to bottomRight to bottomLeft)`() {
        val corners = ElementTransform.IDENTITY.transformedCorners(bounds)

        assertEquals(
            listOf(
                PointEMU(Emu(1_000_000), Emu(2_000_000)), // topLeft
                PointEMU(Emu(3_000_000), Emu(2_000_000)), // topRight
                PointEMU(Emu(3_000_000), Emu(5_000_000)), // bottomRight
                PointEMU(Emu(1_000_000), Emu(5_000_000))  // bottomLeft
            ),
            corners
        )
    }

    @Test
    fun `transformedCorners 회전 90도 — 꼭짓점 4개가 둘레 순서를 유지한 채 회전`() {
        val transform = ElementTransform(rotation = 90f)

        val corners = transform.transformedCorners(bounds)

        val expected = listOf(
            PointEMU(Emu(3_500_000), Emu(2_500_000)), // topLeft 회전 결과
            PointEMU(Emu(3_500_000), Emu(4_500_000)), // topRight 회전 결과
            PointEMU(Emu(500_000), Emu(4_500_000)),   // bottomRight 회전 결과
            PointEMU(Emu(500_000), Emu(2_500_000))    // bottomLeft 회전 결과
        )
        assertEquals(expected.size, corners.size)
        expected.zip(corners).forEach { (e, a) -> assertPointEmuWithinTolerance(e, a) }
    }

    // ========================================================================
    // PageElement.displayBoundsEmu — 종류별 3 leg
    // ========================================================================

    @Test
    fun `displayBoundsEmu StrokeElement — transform 필드가 없으므로 bounds 그대로`() {
        val stroke = testStroke(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2f,
            points = emptyList()
        )

        assertEquals(bounds, stroke.displayBoundsEmu())
    }

    @Test
    fun `displayBoundsEmu ShapeElement — transform 이동이 표시 rect 에 반영`() {
        val transform = ElementTransform(offsetX = Emu(500_000), offsetY = Emu(-200_000))
        val shape = ShapeElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(
                vertices = listOf(
                    PointEMU(bounds.left, bounds.top),
                    PointEMU(bounds.right, bounds.bottom)
                )
            ),
            style = ShapeStyle.DEFAULT,
            transform = transform
        )

        val display = shape.displayBoundsEmu()

        assertEquals(RectEMU(left = Emu(1_500_000), top = Emu(1_800_000), right = Emu(3_500_000), bottom = Emu(4_800_000)), display)
    }

    @Test
    fun `displayBoundsEmu ImageElement — transform 회전이 표시 rect 에 반영`() {
        val transform = ElementTransform(rotation = 90f)
        val image = testImage(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = transform
        )

        val display = image.displayBoundsEmu()

        assertRectEmuWithinTolerance(
            RectEMU(left = Emu(500_000), top = Emu(2_500_000), right = Emu(3_500_000), bottom = Emu(4_500_000)),
            display
        )
    }

    /** [ElementTransform.apply] 의 Double 경유 회전 절단(±1 EMU, 사전 규정)을 흡수하는 근접 비교. */
    private fun assertPointEmuWithinTolerance(expected: PointEMU, actual: PointEMU, toleranceEmu: Long = 1L) {
        val dx = abs((expected.x - actual.x).value)
        val dy = abs((expected.y - actual.y).value)
        assertTrue(
            "expected=$expected actual=$actual (허용 오차 ${toleranceEmu}EMU 초과)",
            dx <= toleranceEmu && dy <= toleranceEmu
        )
    }

    /** [ElementTransform.apply] 의 Double 경유 회전 절단(±1 EMU, 사전 규정)을 흡수하는 근접 비교. */
    private fun assertRectEmuWithinTolerance(expected: RectEMU, actual: RectEMU, toleranceEmu: Long = 1L) {
        assertTrue(
            "expected=$expected actual=$actual (허용 오차 ${toleranceEmu}EMU 초과)",
            abs((expected.left - actual.left).value) <= toleranceEmu &&
                abs((expected.top - actual.top).value) <= toleranceEmu &&
                abs((expected.right - actual.right).value) <= toleranceEmu &&
                abs((expected.bottom - actual.bottom).value) <= toleranceEmu
        )
    }
}
