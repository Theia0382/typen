package com.starpiece.docunote.presentation.compose.screens.model

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * [selectedElementMenuAnchors] 단위 가드 (H1~H4).
 *
 * 선택 element context menu 의 상·하 anchor 정의는 **회전 AABB 상단/하단 중앙에서
 * `HandlePosition.ROTATION_HANDLE_OFFSET`(180000 EMU) 만큼 수직으로 물러난 점**이다 —
 * 사용자가 확정한 "메뉴는 어떤 각도에서도 element 를 덮지 않는다"(UDQ-1=B) 와 "간격은 회전 핸들
 * 오프셋을 재사용해 zoom 비례한다"(UDQ-2=C) 를 함께 만족하는 유일한 정합 해석(B×C 종합안)이다.
 * 공통 입력 `bounds = RectEMU(1_000_000, 2_000_000, 3_000_000, 5_000_000)`
 * (centerX=2_000_000 / centerY=3_500_000 / width=2_000_000 / height=3_000_000).
 *
 * # 케이스 구성 (H1~H4)
 *
 * - **H1 identity** — transform 없음. AABB = bounds 그대로.
 * - **H2 이동** — 병진만. AABB 는 bounds 를 그대로 평행이동한 것과 같다.
 * - **H3 회전 180°** — AABB 가 자기 자신으로 복귀한다(직사각형을 180° 돌리면 축 정렬 경계가
 *   그대로다). 기대값은 H1 과 **동일**해진다. 이 케이스 단독으로는 "회전을 통째로 무시하는 구현"
 *   과 구별되지 않으므로(회전 반영 여부에 무관하게 같은 결과), 병진과 회전을 가르는 판별력은 H2 가
 *   담당하고, H3 는 "핸들 정합(구 UDQ-1=A) 구현이면 상·하가 교환돼 RED" 라는 **다른** 판별력을 갖는다
 *   (핸들 정합안의 H3 기대값은 상·하 교환 — `(2_000_000, 5_180_000)` / `(2_000_000, 1_820_000)`).
 * - **H4 회전 90° (필수)** — AABB 의 세로 extent 가 3_000_000 → 2_000_000 으로 실제로 바뀌는
 *   유일한 케이스다. H1~H3 만으로는 회전을 무시한 채 병진만 반영하는 구현이 전부 GREEN 을 통과하는
 *   false-green 이 성립하므로, 회전 반영을 판별하는 유일한 면으로서 **필수**다.
 *
 * # ±1 EMU 허용 (H3·H4 — 사전 규정)
 *
 * [ElementTransform.apply] 는 회전을 `Math.toRadians` → `sin`/`cos`(Double) 경유 후 `.toLong()` 으로
 * **절단**한다. 180°/90° 의 `sin`/`cos` 가 부동소수점 상 정확히 0 이 아니므로(예: `sin(180°) ≈
 * 1.2246e-16`) 좌표가 마지막 EMU 자리에서 ±1 흔들린다. 판별 delta 가 10⁵ EMU 규모이므로 이 허용이
 * 판별력을 손상시키지 않는다.
 *
 * 절단이 실제로 만드는 산출값(실측)은 아래와 같다 — `apply` 의 회전 절단과 AABB 중앙 x 의 Long
 * 나눗셈 절단이 겹친 결과이며, 위 리터럴은 무한정밀 이상값이다:
 *
 * | 케이스 | 상단 anchor (실측) | 하단 anchor (실측) | 이상값 대비 |
 * |---|---|---|---|
 * | H3 (180°) | `(1_999_999, 1_819_999)` | `(1_999_999, 5_180_000)` | x −1 / 상단 y −1 |
 * | H4 (90°)  | `(2_000_000, 2_320_000)` | `(2_000_000, 4_680_000)` | 정확 일치 |
 *
 * H4 가 정확 일치인 이유는 `dx * cos - dy * sin + pivot` 의 **중간 결과 반올림**이다 — 90° 에서
 * `cos ≈ 6.12e-17` 이 만드는 편차가 그 크기(10⁶ 규모)의 double 간격 절반보다 작아 중간항이 정수로
 * 되돌아온다. 각도별로 절단이 나타나는지가 이렇게 갈리므로 리터럴은 이상값으로 두고 ±1 허용으로
 * 흡수한다.
 *
 * 실측이 이 값과 다르되 ±1 이내면 정상이고, ±1 을 넘으면 **산식 결함**이다 — 어느 경우에도 위
 * 리터럴이나 허용 오차를 실측값에 맞춰 조정하지 않는다.
 *
 * # replica 차단
 *
 * 기대값은 전부 **리터럴 상수**다 — [ElementTransform.apply] / `RectEMU`·`PointEMU` 의
 * `topCenter`·`bottomCenter`·`centerX` 확장을 호출·참조해 기대값을 조립하지 않는다(헬퍼 내부
 * 구성요소를 오라클로 재사용하면 테스트가 구현의 복제가 되어 판별력을 잃는다).
 *
 * AABB 산식은 [ElementTransform.transformedAabb] 가 소유하며 본 테스트는 위임 후 동치를 봉인한다 —
 * `selectedElementMenuAnchors` 는 그 결과의 상·하 중앙에서 회전 핸들 오프셋만큼 물러난 점만 낸다.
 */
class SelectedElementMenuAnchorTest : BaseTest() {

    private val bounds = RectEMU(left = 1_000_000, top = 2_000_000, right = 3_000_000, bottom = 5_000_000)

    @Test
    fun `H1 identity — anchor 는 bounds 상하 중앙에서 180000 EMU 물러난 점`() {
        val (top, bottom) = selectedElementMenuAnchors(bounds, ElementTransform.IDENTITY)

        assertEquals(PointEMU(2_000_000, 1_820_000), top)
        assertEquals(PointEMU(2_000_000, 5_180_000), bottom)
    }

    @Test
    fun `H2 이동 — anchor 는 이동량만큼 함께 이동`() {
        val transform = ElementTransform(offsetX = 700_000, offsetY = -300_000)

        val (top, bottom) = selectedElementMenuAnchors(bounds, transform)

        assertEquals(PointEMU(2_700_000, 1_520_000), top)
        assertEquals(PointEMU(2_700_000, 4_880_000), bottom)
    }

    @Test
    fun `H3 회전 180도 — AABB 가 자기 복귀해 anchor 는 H1 과 동일 (핸들 정합안이면 상하 교환돼 RED)`() {
        val transform = ElementTransform(rotation = 180f)

        val (top, bottom) = selectedElementMenuAnchors(bounds, transform)

        assertPointEmuWithinTolerance(PointEMU(2_000_000, 1_820_000), top)
        assertPointEmuWithinTolerance(PointEMU(2_000_000, 5_180_000), bottom)
    }

    @Test
    fun `H4 회전 90도 — AABB 세로 extent 축소로 anchor 이동 (회전 반영의 유일 판별면, 필수)`() {
        val transform = ElementTransform(rotation = 90f)

        val (top, bottom) = selectedElementMenuAnchors(bounds, transform)

        assertPointEmuWithinTolerance(PointEMU(2_000_000, 2_320_000), top)
        assertPointEmuWithinTolerance(PointEMU(2_000_000, 4_680_000), bottom)
    }

    /** [ElementTransform.apply] 의 Double 경유 회전 절단(±1 EMU, 사전 규정)을 흡수하는 근접 비교. */
    private fun assertPointEmuWithinTolerance(expected: PointEMU, actual: PointEMU, toleranceEmu: Long = 1L) {
        val dx = abs(expected.x - actual.x)
        val dy = abs(expected.y - actual.y)
        assertTrue(
            "expected=$expected actual=$actual (허용 오차 ${toleranceEmu}EMU 초과)",
            dx <= toleranceEmu && dy <= toleranceEmu
        )
    }
}
