package com.starpiece.typen.presentation.compose.screens.model

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.core.testing.BaseTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * [selectedElementMenuAnchors] 단위 가드 (H1~H4, G12).
 *
 * 선택 element context menu 의 상·하 anchor 정의는 **회전 AABB 상단/하단 중앙에서 호출자가 주입하는
 * `topGapEmu`(상단) / `bottomGapEmu`(하단)만큼 수직으로 물러난 점**이다. 두 값은 서로 다르다 — 상단은
 * 회전 핸들이 그 자리에 있으므로 더 크게(53 dp 상당), 하단은 핸들이 없으므로 더 작게(13 dp 상당)
 * 물러난다. 이 파일이 그 dp→EMU 환산을 소유하지 않는다 — 호출자(EditorCanvas)가 화면 dp 를 표시
 * 시점 배율로 EMU 화해 두 값을 주입하고, 이 함수는 순수하게 그 두 EMU 값을 AABB 에 적용만 한다.
 *
 * 아래 리터럴 `topGapEmu = 302_895L` / `bottomGapEmu = 74_295L` 은 그 환산의 실제 산출값(53 dp / 13 dp,
 * mdpi 기준)이며, 이 테스트는 그 산출 자체가 아니라 "주입된 두 EMU 값을 AABB 상·하에 비대칭으로
 * 적용하는가" 만 검사한다.
 *
 * 두 EMU 리터럴은 **수기 독립 산출**이다 — mdpi(160 dpi)·배율 1 에서 1 dp = 1 px 이고 1 px =
 * 914,400 / 160 = 5,715 EMU 이므로 53 × 5,715 = 302,895, 13 × 5,715 = 74,295 다. 환산 함수를
 * 호출해 유도하지 않는다. 직전 값 297,180 / 68,580 은 상·하 gap 이 52 / 12 dp 였을 때의 같은
 * 산출이며, 그 dp 계약이 회전 핸들 원 테두리의 바깥 절반(1 dp)을 빠뜨려 눈에 보이는 여백이
 * 4 dp 가 아니라 3 dp 였던 것을 고치면서(DOCUNOTE-259 실기기 DV4) 53 / 13 으로 바뀌었다 —
 * 아래 기대 좌표는 그 계약 변경에 따른 **재산정**이지 실측에 맞춘 조정이 아니다.
 *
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
 *   담당하고, H3 는 다른 판별력(gap 이 상·하로 바뀌어 적용되는 결함이면 값이 섞여 RED)을 갖는다.
 * - **H4 회전 90° (필수)** — AABB 의 세로 extent 가 3_000_000 → 2_000_000 으로 실제로 바뀌는
 *   유일한 케이스다. H1~H3 만으로는 회전을 무시한 채 병진만 반영하는 구현이 전부 GREEN 을 통과하는
 *   false-green 이 성립하므로, 회전 반영을 판별하는 유일한 면으로서 **필수**다.
 *
 * # ±1 EMU 허용 (H3·H4 — 사전 규정)
 *
 * [ElementTransform.apply] 는 회전을 `Math.toRadians` → `sin`/`cos`(Double) 경유 후 `.toLong()` 으로
 * **절단**한다. 180°/90° 의 `sin`/`cos` 가 부동소수점 상 정확히 0 이 아니므로(예: `sin(180°) ≈
 * 1.2246e-16`) 좌표가 마지막 EMU 자리에서 ±1 흔들린다. 판별 delta 가 10⁵ EMU 규모이므로 이 허용이
 * 판별력을 손상시키지 않는다. 이 절단은 AABB 산출(코너 좌표) 단계에서 일어나고 gap 적용은 정수
 * 뺄셈/덧셈이라 절단을 새로 만들지 않으므로, gap 값이 무엇이든 이 허용 범위는 그대로 유지된다.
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
 * `selectedElementMenuAnchors` 는 그 결과의 상·하 중앙에서 주입된 두 gap 만큼 각각 물러난 점만 낸다.
 */
class SelectedElementMenuAnchorTest : BaseTest() {

    private val bounds = RectEMU(left = Emu(1_000_000), top = Emu(2_000_000), right = Emu(3_000_000), bottom = Emu(5_000_000))
    private val topGapEmu = 302_895L
    private val bottomGapEmu = 74_295L

    @Test
    fun `H1 identity — anchor 는 bounds 상하 중앙에서 각자의 gap 만큼 비대칭으로 물러난 점`() {
        val (top, bottom) = selectedElementMenuAnchors(bounds, ElementTransform.IDENTITY, Emu(topGapEmu), Emu(bottomGapEmu))

        assertEquals(PointEMU(Emu(2_000_000), Emu(1_697_105)), top)
        assertEquals(PointEMU(Emu(2_000_000), Emu(5_074_295)), bottom)
    }

    @Test
    fun `H2 이동 — anchor 는 이동량만큼 함께 이동`() {
        val transform = ElementTransform(offsetX = Emu(700_000), offsetY = Emu(-300_000))

        val (top, bottom) = selectedElementMenuAnchors(bounds, transform, Emu(topGapEmu), Emu(bottomGapEmu))

        assertEquals(PointEMU(Emu(2_700_000), Emu(1_397_105)), top)
        assertEquals(PointEMU(Emu(2_700_000), Emu(4_774_295)), bottom)
    }

    @Test
    fun `H3 회전 180도 — AABB 가 자기 복귀해 anchor 는 H1 과 동일`() {
        val transform = ElementTransform(rotation = 180f)

        val (top, bottom) = selectedElementMenuAnchors(bounds, transform, Emu(topGapEmu), Emu(bottomGapEmu))

        assertPointEmuWithinTolerance(PointEMU(Emu(2_000_000), Emu(1_697_105)), top)
        assertPointEmuWithinTolerance(PointEMU(Emu(2_000_000), Emu(5_074_295)), bottom)
    }

    @Test
    fun `H4 회전 90도 — AABB 세로 extent 축소로 anchor 이동 (회전 반영의 유일 판별면, 필수)`() {
        val transform = ElementTransform(rotation = 90f)

        val (top, bottom) = selectedElementMenuAnchors(bounds, transform, Emu(topGapEmu), Emu(bottomGapEmu))

        assertPointEmuWithinTolerance(PointEMU(Emu(2_000_000), Emu(2_197_105)), top)
        assertPointEmuWithinTolerance(PointEMU(Emu(2_000_000), Emu(4_574_295)), bottom)
    }

    @Test
    fun `G12 gap 비대칭 — top·bottom 이 AABB 로부터 서로 다른 거리에 놓인다`() {
        val (top, bottom) = selectedElementMenuAnchors(bounds, ElementTransform.IDENTITY, Emu(topGapEmu), Emu(bottomGapEmu))

        // identity 에서는 AABB == bounds 이므로, bounds 의 원시 필드(리터럴 데이터, 헬퍼 재사용 아님)를
        // 기준으로 거리를 직접 잰다.
        val topDistance = bounds.top - top.y
        val bottomDistance = bottom.y - bounds.bottom

        assertEquals(Emu(302_895L), topDistance)
        assertEquals(Emu(74_295L), bottomDistance)
        assertNotEquals(
            "topGapEmu != bottomGapEmu 인 입력인데 실제 거리가 같다면 비대칭이 반영되지 않은 결함이다",
            topDistance,
            bottomDistance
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
}
