package com.starpiece.typen.document.layout.domain.crop

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.Vec2
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ConvexRegion
import com.starpiece.typen.document.HalfPlane
import com.starpiece.typen.document.HandlePosition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import com.starpiece.typen.document.SourcePlacement

/**
 * [ImageCropGeometry] 의 source 배치 산식(crop 평행사변형 — ImageCrop 4.0 표현) 단위 테스트.
 *
 * # 검증 영역
 *
 * - **축 정렬 리터럴**: 오프셋 0 의 crop 에서 [ImageCropGeometry.sourcePlacement] · [ImageCropGeometry.cropFor] ·
 *   [ImageCropGeometry.adjustCropRect] 가 축 정렬 source 의 손계산 리터럴(source 끝 · 최소 크기의 축별 clamp)을 낸다 — 4.0
 *   이전 축 정렬 crop 산식이 내던 값과 같은 fixture · 같은 리터럴이다.
 * - **방향 · fold**: 180° 돈 source 의 전체 crop 은 접지 않고(1, 1, 0, 0), 항등만 null. 90° 돈 source 위 crop 은 오프셋이
 *   변을 담는 평행사변형 리터럴이고 [ImageCropGeometry.sourcePlacement] 가 배치를 리터럴 그대로 되돌린다.
 * - **기운 source 포화 · 투영**: 45° 돈 정사각 source(마름모)에서 끄는 변 · 꼭짓점 · crop rect 이동이 마름모 변에서 멈추고
 *   가장 가까운 자리에 놓인다.
 * - **fitScale**: crop 없는 4:3 의 90° = 0.75(정확값), 45° = 1500 / (3500 · cos 45°).
 *
 * 기대값은 모두 손계산 리터럴이다(산식을 테스트 안에서 재유도하지 않는다). 45° 회전 리터럴의 근거: 한 변 4000 정사각을
 * 중심 (2000, 2000) 둘레로 45° 돌리면 `|x − 2000| + |y − 2000| ≤ 2000·√2 = 2828.427` 인 마름모다.
 */
class ImageCropSourcePlacementTest {

    private val eps = 1e-4f

    private fun assertCropEquals(expected: ImageCrop, actual: ImageCrop?) {
        assertNotNull(actual)
        actual!!
        assertEquals("left", expected.left, actual.left, eps)
        assertEquals("top", expected.top, actual.top, eps)
        assertEquals("right", expected.right, actual.right, eps)
        assertEquals("bottom", expected.bottom, actual.bottom, eps)
        assertEquals("topRightDy", expected.topRightDy, actual.topRightDy, eps)
        assertEquals("bottomLeftDx", expected.bottomLeftDx, actual.bottomLeftDx, eps)
    }

    private fun assertVecEquals(expected: Vec2, actual: Vec2, tolerance: Double = 1e-6) {
        assertEquals("x", expected.x, actual.x, tolerance)
        assertEquals("y", expected.y, actual.y, tolerance)
    }

    /**
     * 픽스처 — [center] 둘레로 [degrees] 만큼 돈 배치(화면 y 아래, 양수 시계 방향). 90° 배수는 sin · cos 정확값을 적어 넣는다
     * (산식의 정확값 갈래와 독립인 리터럴 표).
     */
    private fun SourcePlacement.turnedAbout(center: Vec2, degrees: Double): SourcePlacement {
        val (c, s) = when (degrees) {
            90.0 -> 0.0 to 1.0
            180.0 -> -1.0 to 0.0
            else -> Math.cos(Math.toRadians(degrees)) to Math.sin(Math.toRadians(degrees))
        }
        return linearAbout(center, c, -s, s, c)
    }

    /** 한 변 4000 정사각 source 를 중심 (2000, 2000) 둘레로 45° 돌린 배치(마름모). */
    private fun diamondSource(): SourcePlacement =
        DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(4000)), null).turnedAbout(Vec2(2000.0, 2000.0), 45.0)

    // ========================================
    // sourcePlacement — 축 정렬 동치
    // ========================================

    @Test
    fun `sourcePlacement — crop 없으면 crop rect 그대로`() {
        val placement = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(100), Emu(200), Emu(3100), Emu(1700)), null)

        assertVecEquals(Vec2(100.0, 200.0), placement.origin)
        assertVecEquals(Vec2(3000.0, 0.0), placement.xAxis)
        assertVecEquals(Vec2(0.0, 1500.0), placement.yAxis)
    }

    @Test
    fun `sourcePlacement — 중앙 4분면 crop 의 source rect 는 (0,0)-(4000,2000)`() {
        // crop rect 폭 2000 = source 폭 × 0.5 → source 폭 4000, 왼 끝 = 1000 − 0.25 × 4000 = 0 (높이도 같은 셈).
        val placement = DefaultImageCropGeometry().sourcePlacement(
            RectEMU(Emu(1000), Emu(500), Emu(3000), Emu(1500)),
            ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)
        )

        assertVecEquals(Vec2(0.0, 0.0), placement.origin)
        assertVecEquals(Vec2(4000.0, 0.0), placement.xAxis)
        assertVecEquals(Vec2(0.0, 2000.0), placement.yAxis)
    }

    @Test
    fun `sourcePlacement — 넓이 0 인 crop 은 non-throw 로 crop 없는 배치`() {
        val bounds = RectEMU(Emu(0), Emu(0), Emu(400), Emu(300))
        val placement = DefaultImageCropGeometry().sourcePlacement(bounds, ImageCrop(0.5f, 0.2f, 0.5f, 0.8f))

        assertVecEquals(Vec2(0.0, 0.0), placement.origin)
        assertVecEquals(Vec2(400.0, 0.0), placement.xAxis)
        assertVecEquals(Vec2(0.0, 300.0), placement.yAxis)
    }

    @Test
    fun `sourcePlacement — 값이 유한하지 않은 crop 은 non-throw 로 crop 없는 배치`() {
        // 계약 밖 값(로드된 손상 파일)이 산식에 무한값을 퍼뜨리지 않는다 — 렌더가 crop rect 에 원본 전체를 그린다.
        val bounds = RectEMU(Emu(0), Emu(0), Emu(400), Emu(300))
        val placement = DefaultImageCropGeometry().sourcePlacement(bounds, ImageCrop(Float.NaN, 0.2f, 0.7f, 0.8f))

        assertVecEquals(Vec2(0.0, 0.0), placement.origin)
        assertVecEquals(Vec2(400.0, 0.0), placement.xAxis)
        assertVecEquals(Vec2(0.0, 300.0), placement.yAxis)
    }

    // ========================================
    // cropFor — 분율화 · fold · 방향
    // ========================================

    @Test
    fun `cropFor — 축 정렬 source 위 crop rect 는 오프셋 0 분율`() {
        // 4.0 이전 축 정렬 분율화의 중앙 4분면 fixture.
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(2000)), null)

        val crop = DefaultImageCropGeometry().cropFor(RectEMU(Emu(1000), Emu(500), Emu(3000), Emu(1500)), source)

        assertCropEquals(ImageCrop(0.25f, 0.25f, 0.75f, 0.75f, 0f, 0f), crop)
    }

    @Test
    fun `cropFor — 항등이면 null 로 접는다`() {
        val bounds = RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000))

        assertNull(DefaultImageCropGeometry().cropFor(bounds, DefaultImageCropGeometry().sourcePlacement(bounds, null)))
    }

    @Test
    fun `cropFor — 항등에서 FOLD_EPSILON 이내면 null 로 접고 넘으면 남긴다`() {
        // source 폭 40000 — crop rect 오른 변 39999 는 분율 0.999975(1 − 2.5e-5 ≤ ε 1e-4) → 접음.
        // 39990 은 0.99975(1 − 2.5e-4 > ε) → 남김.
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(40_000), Emu(20_000)), null)

        assertNull(DefaultImageCropGeometry().cropFor(RectEMU(Emu(0), Emu(0), Emu(39_999), Emu(20_000)), source))
        assertCropEquals(
            ImageCrop(0f, 0f, 0.99975f, 1f, 0f, 0f),
            DefaultImageCropGeometry().cropFor(RectEMU(Emu(0), Emu(0), Emu(39_990), Emu(20_000)), source)
        )
    }

    @Test
    fun `cropFor — 180도 돈 전체 crop 은 접지 않고 방향을 담는다`() {
        // crop 없는 4000×3000 의 source 를 crop rect 중심 둘레로 180° — crop rect TL 은 source 의 BR(1,1).
        val bounds = RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000))
        val turned = DefaultImageCropGeometry().sourcePlacement(bounds, null).turnedAbout(Vec2(2000.0, 1500.0), 180.0)

        val crop = DefaultImageCropGeometry().cropFor(bounds, turned)

        assertCropEquals(ImageCrop(1f, 1f, 0f, 0f, 0f, 0f), crop)
    }

    @Test
    fun `cropFor — 90도 돈 source 위 0_75 배 crop rect 는 오프셋이 변을 담는 평행사변형이고 sourcePlacement 가 배치를 되돌린다`() {
        // crop 없는 4000×3000 의 source 를 중심 (2000, 1500) 둘레로 90° — origin (3500, −500) · xAxis (0, 4000) · yAxis (−3000, 0).
        // crop rect 3000×2250 (같은 중심): TL (500, 375) → 분율 (875/4000, 3000/3000) = (0.21875, 1),
        // TR (3500, 375) → (0.21875, 0), BL (500, 2625) → (3125/4000, 1) = (0.78125, 1).
        // left == right · top == bottom 이어도 오프셋(TR.y − TL.y = −1, BL.x − TL.x = 0.5625)이 두 변을 이룬다.
        val bounds = RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000))
        val turned = DefaultImageCropGeometry().sourcePlacement(bounds, null).turnedAbout(Vec2(2000.0, 1500.0), 90.0)
        val cropRect = RectEMU(Emu(500), Emu(375), Emu(3500), Emu(2625))

        val crop = DefaultImageCropGeometry().cropFor(cropRect, turned)

        assertCropEquals(ImageCrop(0.21875f, 1f, 0.21875f, 1f, topRightDy = -1f, bottomLeftDx = 0.5625f), crop)
        val restored = DefaultImageCropGeometry().sourcePlacement(cropRect, crop)
        assertVecEquals(Vec2(3500.0, -500.0), restored.origin)
        assertVecEquals(Vec2(0.0, 4000.0), restored.xAxis)
        assertVecEquals(Vec2(-3000.0, 0.0), restored.yAxis)
    }

    @Test
    fun `cropFor 와 sourcePlacement 는 기운 crop 에서 서로 되돌린다`() {
        // 4000×3000 source 를 중심 둘레로 30° 돌리고 crop rect 를 가운데 1000×800 으로 — 분율을 거쳐 배치가 돌아온다.
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000)), null)
            .turnedAbout(Vec2(2000.0, 1500.0), 30.0)
        val cropRect = RectEMU(Emu(1500), Emu(1100), Emu(2500), Emu(1900))

        val restored = DefaultImageCropGeometry().sourcePlacement(cropRect, DefaultImageCropGeometry().cropFor(cropRect, source))

        // ImageCrop 은 Float — 분율 1e-7 × 4000 EMU 수준의 차만 남는다.
        assertVecEquals(source.origin, restored.origin, tolerance = 0.05)
        assertVecEquals(source.xAxis, restored.xAxis, tolerance = 0.05)
        assertVecEquals(source.yAxis, restored.yAxis, tolerance = 0.05)
    }

    // ========================================
    // adjustCropRect — 축 정렬 source (source 끝 · 최소 크기의 축별 clamp 리터럴)
    // ========================================

    private val axisCropRect = RectEMU(Emu(1000), Emu(500), Emu(3000), Emu(1500))
    private val axisSource = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(2000)), null)

    @Test
    fun `adjustCropRect — 좌상단 핸들 source 안 이동`() {
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(2000)), null)

        val result = DefaultImageCropGeometry().adjustCropRect(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(2000)), HandlePosition.TOP_LEFT, Emu(500), Emu(300), source)

        assertEquals(RectEMU(Emu(500), Emu(300), Emu(4000), Emu(2000)), result)
    }

    @Test
    fun `adjustCropRect — 좌측 변 source 밖 drag 는 source 왼 끝에서 멈춤`() {
        val result = DefaultImageCropGeometry().adjustCropRect(axisCropRect, HandlePosition.MIDDLE_LEFT, Emu(-5000), Emu(0), axisSource)

        assertEquals(RectEMU(Emu(0), Emu(500), Emu(3000), Emu(1500)), result)
    }

    @Test
    fun `adjustCropRect — 좌측 변 안쪽 과다 drag 는 최소 폭 200 에서 멈춤`() {
        val result = DefaultImageCropGeometry().adjustCropRect(axisCropRect, HandlePosition.MIDDLE_LEFT, Emu(5000), Emu(0), axisSource)

        assertEquals(RectEMU(Emu(2800), Emu(500), Emu(3000), Emu(1500)), result)
    }

    @Test
    fun `adjustCropRect — 우측 변 source 밖 drag 는 source 오른 끝에서 멈춤`() {
        val result = DefaultImageCropGeometry().adjustCropRect(axisCropRect, HandlePosition.MIDDLE_RIGHT, Emu(5000), Emu(0), axisSource)

        assertEquals(RectEMU(Emu(1000), Emu(500), Emu(4000), Emu(1500)), result)
    }

    @Test
    fun `adjustCropRect — 우측 변 안쪽 과다 drag 는 최소 폭 200 에서 멈춤`() {
        val result = DefaultImageCropGeometry().adjustCropRect(axisCropRect, HandlePosition.MIDDLE_RIGHT, Emu(-5000), Emu(0), axisSource)

        assertEquals(RectEMU(Emu(1000), Emu(500), Emu(1200), Emu(1500)), result)
    }

    @Test
    fun `adjustCropRect — 아래 변 안쪽 과다 drag 는 최소 높이 100 에서 멈춤`() {
        val result = DefaultImageCropGeometry().adjustCropRect(axisCropRect, HandlePosition.BOTTOM_CENTER, Emu(0), Emu(-5000), axisSource)

        assertEquals(RectEMU(Emu(1000), Emu(500), Emu(3000), Emu(600)), result)
    }

    @Test
    fun `adjustCropRect — 아래 변 이동, X 부호 0 이면 X 불변`() {
        val result = DefaultImageCropGeometry().adjustCropRect(axisCropRect, HandlePosition.BOTTOM_CENTER, Emu(999), Emu(200), axisSource)

        assertEquals(RectEMU(Emu(1000), Emu(500), Emu(3000), Emu(1700)), result)
    }

    // ========================================
    // adjustCropRect — 기운 source 포화
    // ========================================

    @Test
    fun `adjustCropRect — 45도 source 에서 오른 변은 마름모 변에 두 꼭짓점이 닿는 자리에서 멈춤`() {
        // crop rect (1500,1500)-(2500,2500). 오른 변 x = R 의 두 꼭짓점 (R, 1500) · (R, 2500): |R − 2000| + 500 ≤ 2828.427
        // → R ≤ 4328.427 → 변위 1828.427 → 반올림 1828 → R = 4328.
        val result = DefaultImageCropGeometry().adjustCropRect(
            RectEMU(Emu(1500), Emu(1500), Emu(2500), Emu(2500)), HandlePosition.MIDDLE_RIGHT, Emu(10_000), Emu(0), diamondSource()
        )

        assertEquals(RectEMU(Emu(1500), Emu(1500), Emu(4328), Emu(2500)), result)
    }

    @Test
    fun `adjustCropRect — 45도 source 에서 오른 아래 꼭짓점은 마름모 변 위 가장 가까운 자리`() {
        // 끄는 꼭짓점 (R, B): (R − 2000) + (B − 2000) ≤ 2828.427. 목표 (12500, 12500) 의 가장 가까운 점은 대칭이라
        // R = B = 2000 + 1414.214 = 3414.214 → 변위 914.214 → 반올림 914 → 3414. 이웃 꼭짓점 (R,1500) · (1500,B) 의 한계
        // 4328.427 안이다.
        val result = DefaultImageCropGeometry().adjustCropRect(
            RectEMU(Emu(1500), Emu(1500), Emu(2500), Emu(2500)), HandlePosition.BOTTOM_RIGHT, Emu(10_000), Emu(10_000), diamondSource()
        )

        assertEquals(RectEMU(Emu(1500), Emu(1500), Emu(3414), Emu(3414)), result)
    }

    @Test
    fun `adjustCropRect — 움직이는 꼭짓점이 이미 source 밖이고 들어올 수 없으면 base 그대로`() {
        // 축 정렬 source (0,0)-(4000,2000) 인데 crop rect 위 변이 source 위로 넘친 계약 밖 상태 — 왼 변을 끌어도
        // 움직이는 TL (y = −500) 은 x 변위로 source 안에 들 수 없다.
        val base = RectEMU(Emu(1000), Emu(-500), Emu(3000), Emu(1500))

        val result = DefaultImageCropGeometry().adjustCropRect(base, HandlePosition.MIDDLE_LEFT, Emu(-200), Emu(0), axisSource)

        assertEquals(base, result)
    }

    @Test
    fun `adjustCropRect — 움직이지 않는 축의 꼭짓점 성분이 부동소수 잡음만큼 source 밖이어도 끄는 변은 움직인다`() {
        // source 위 변이 1e-9 EMU 아래 — crop rect 위 변(y = 0)의 분율이 −5e-13. 오른 변을 끌면 TR 의 y 성분은 변위와
        // 무관한데, 그 잡음을 계약 밖으로 보아 영역을 비우면 끌기가 그 프레임만 멈춘다. 오른 변은 +500 그대로 움직여야 한다.
        val source = SourcePlacement(Vec2(0.0, 1e-9), Vec2(4000.0, 0.0), Vec2(0.0, 2000.0))

        val result = DefaultImageCropGeometry().adjustCropRect(RectEMU(Emu(1000), Emu(0), Emu(3000), Emu(1500)), HandlePosition.MIDDLE_RIGHT, Emu(500), Emu(0), source)

        assertEquals(RectEMU(Emu(1000), Emu(0), Emu(3500), Emu(1500)), result)
    }

    @Test
    fun `adjustCropRect — 최소 폭보다 좁게 저장된 crop rect 도 non-throw 로 최소 폭 쪽으로만 움직인다`() {
        // source (0,0)-(5000,1000) 의 최소 폭 = 0.05 × 5000 = 250, crop rect 폭 100 (계약 밖으로 저장된 값).
        // 왼 변 안쪽 끌기: 왼 변은 source 왼 끝(변위 ≥ 0)과 최소 폭(변위 ≤ 100 − 250 = −150)을 함께 채울 수 없다 → 그대로.
        // 오른 변 안쪽 끌기: 최소 폭이 변위 ≥ 150 을 요구 → 오른 변이 250 까지 밀려난다.
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(5000), Emu(1000)), null)
        val base = RectEMU(Emu(0), Emu(0), Emu(100), Emu(1000))

        assertEquals(base, DefaultImageCropGeometry().adjustCropRect(base, HandlePosition.MIDDLE_LEFT, Emu(5000), Emu(0), source))
        assertEquals(
            RectEMU(Emu(0), Emu(0), Emu(250), Emu(1000)),
            DefaultImageCropGeometry().adjustCropRect(base, HandlePosition.MIDDLE_RIGHT, Emu(-5000), Emu(0), source)
        )
    }

    // ========================================
    // translateCropRect — crop rect 이동
    // ========================================

    @Test
    fun `translateCropRect — 축 정렬 source 에서 오른 끝에 닿으면 x 만 멈추고 y 는 따라간다`() {
        // crop rect (1000,500)-(3000,1500), 목표 (+5000, +200) → x 는 오른 끝 4000 까지(+1000), y 는 +200.
        val result = DefaultImageCropGeometry().translateCropRect(axisCropRect, Emu(5000), Emu(200), axisSource, null)

        assertEquals(RectEMU(Emu(2000), Emu(700), Emu(4000), Emu(1700)), result)
    }

    @Test
    fun `translateCropRect — 45도 source 에서는 마름모 안 가장 가까운 자리`() {
        // 반 변 500 정사각 crop rect 의 허용 변위는 |dx| + |dy| ≤ 2828.427 − 1000 = 1828.427. 목표 (10000, 0) → (1828.427, 0)
        // → 반올림 1828.
        val result = DefaultImageCropGeometry().translateCropRect(RectEMU(Emu(1500), Emu(1500), Emu(2500), Emu(2500)), Emu(10_000), Emu(0), diamondSource(), null)

        assertEquals(RectEMU(Emu(3328), Emu(1500), Emu(4328), Emu(2500)), result)
    }

    @Test
    fun `translateCropRect — 추가 영역(페이지)이 있으면 교집합 안에서 멈춘다`() {
        // 추가 제약 dx ≤ 1000 → (1000, 0).
        val page = ConvexRegion(listOf(HalfPlane(1.0, 0.0, 1000.0)))

        val result = DefaultImageCropGeometry().translateCropRect(RectEMU(Emu(1500), Emu(1500), Emu(2500), Emu(2500)), Emu(10_000), Emu(0), diamondSource(), page)

        assertEquals(RectEMU(Emu(2500), Emu(1500), Emu(3500), Emu(2500)), result)
    }

    @Test
    fun `translateCropRect — 교집합이 비면 source 제약만 쓴다`() {
        // 추가 제약 dx ≥ 5000 은 마름모 허용 변위(|dx| ≤ 1828.427)와 겹치지 않는다 → source 제약만 → (1828, 0).
        val impossible = ConvexRegion(listOf(HalfPlane(-1.0, 0.0, -5000.0)))

        val result = DefaultImageCropGeometry().translateCropRect(
            RectEMU(Emu(1500), Emu(1500), Emu(2500), Emu(2500)), Emu(10_000), Emu(0), diamondSource(), impossible
        )

        assertEquals(RectEMU(Emu(3328), Emu(1500), Emu(4328), Emu(2500)), result)
    }

    // ========================================
    // fitScale · sourceScreenAngleDegrees
    // ========================================

    @Test
    fun `fitScale — 돌리지 않은 crop 없는 source 는 1`() {
        val bounds = RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000))

        assertEquals(1.0, DefaultImageCropGeometry().fitScale(bounds, DefaultImageCropGeometry().sourcePlacement(bounds, null)), 0.0)
    }

    @Test
    fun `fitScale — crop 없는 4대3 을 90도 돌리면 정확히 0_75`() {
        // 4:3 crop rect 가 3:4 로 선 source 안에 들어가는 배율 — 높이 3000 → 폭 쪽 3000 / 4000 = 0.75. 90° 는 sin · cos 정확값.
        val bounds = RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000))
        val turned = DefaultImageCropGeometry().sourcePlacement(bounds, null).turnedAbout(Vec2(2000.0, 1500.0), 90.0)

        assertEquals(0.75, DefaultImageCropGeometry().fitScale(bounds, turned), 0.0)
    }

    @Test
    fun `fitScale — crop 없는 4대3 을 45도 돌리면 1500 나누기 3500 cos45`() {
        // 꼭짓점 (2000, −1500)·k 를 source 축으로 되돌린 세로 성분 = (2000 + 1500)·cos45°·k ≤ 1500 → k = 0.6060915.
        val bounds = RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000))
        val turned = DefaultImageCropGeometry().sourcePlacement(bounds, null).turnedAbout(Vec2(2000.0, 1500.0), 45.0)

        assertEquals(0.6060915, DefaultImageCropGeometry().fitScale(bounds, turned), 1e-6)
    }

    @Test
    fun `sourceForCropRectRotation — 균일 scale 에서 crop rect 를 90도 돌리면 source 는 crop rect 중심 둘레로 −90도`() {
        // 4000×3000 source, 중심 (2000, 1500). R(−90°): (x, y) ↦ (y, −x) — origin (0, 0) − 중심 = (−2000, −1500) → (−1500, 2000)
        // → (500, 3500), xAxis (4000, 0) → (0, −4000), yAxis (0, 3000) → (3000, 0). 90° 배수라 정확값.
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000)), null)

        val fixed = DefaultImageCropGeometry().sourceForCropRectRotation(source, Vec2(2000.0, 1500.0), ElementTransform(rotation = 10f), 90.0)

        assertVecEquals(Vec2(500.0, 3500.0), fixed.origin)
        assertVecEquals(Vec2(0.0, -4000.0), fixed.xAxis)
        assertVecEquals(Vec2(3000.0, 0.0), fixed.yAxis)
    }

    @Test
    fun `sourceForCropRectRotation — 비균일 scale 이면 S 역 R S 라 전단이 섞인다`() {
        // scaleX 2 · scaleY 1, δ 90° → S⁻¹ · R(−90°) · S = [0 0.5; −2 0]. xAxis (4000, 0) → (0, −8000), yAxis (0, 3000) →
        // (1500, 0), origin (0, 0) − 중심 (−2000, −1500) → (−750, 4000) → (1250, 5500).
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000)), null)

        val fixed = DefaultImageCropGeometry().sourceForCropRectRotation(
            source, Vec2(2000.0, 1500.0), ElementTransform(scaleX = 2f, scaleY = 1f), 90.0
        )

        assertVecEquals(Vec2(1250.0, 5500.0), fixed.origin)
        assertVecEquals(Vec2(0.0, -8000.0), fixed.xAxis)
        assertVecEquals(Vec2(1500.0, 0.0), fixed.yAxis)
    }

    @Test
    fun `sourceForCropRectRotation — 0도는 그대로, 360도는 정확값이라 잡음이 없다`() {
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000)), null)

        for (delta in listOf(0.0, 360.0, -360.0)) {
            val fixed = DefaultImageCropGeometry().sourceForCropRectRotation(source, Vec2(2000.0, 1500.0), ElementTransform.IDENTITY, delta)
            assertEquals(source, fixed)
        }
    }

    @Test
    fun `cropForImageAxis — 잡음 규모로 기운 source 위 crop 은 정확히 축 정렬로 접는다`() {
        // 4000×3000 source 를 중심 둘레로 0.0001° — 분율 공간 변 벡터의 작은 성분 / 큰 성분 ≈ 1.7e-6 × 종횡 ≤ 1e-5 라 접힌다.
        // crop rect (1000, 750)-(3000, 2250) 은 가운데 절반 — 접은 뒤 left · top 은 0.25 근처, 오프셋은 정확히 0.
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000)), null).turnedAbout(Vec2(2000.0, 1500.0), 0.0001)
        val cropRect = RectEMU(Emu(1000), Emu(750), Emu(3000), Emu(2250))
        assertNotEquals("전제 — 접지 않으면 기운다", 0f, DefaultImageCropGeometry().cropFor(cropRect, source)!!.topRightDy)

        val crop = DefaultImageCropGeometry().cropForImageAxis(cropRect, source)!!

        assertEquals(0f, crop.topRightDy)
        assertEquals(0f, crop.bottomLeftDx)
        assertEquals(0.25f, crop.left, 1e-5f)
        assertEquals(0.75f, crop.bottom, 1e-5f)
    }

    @Test
    fun `cropForImageAxis — 0_01도 기운 source 는 비율 밖이라 cropFor 와 같다`() {
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000)), null).turnedAbout(Vec2(2000.0, 1500.0), 0.01)
        val cropRect = RectEMU(Emu(1000), Emu(750), Emu(3000), Emu(2250))

        assertEquals(DefaultImageCropGeometry().cropFor(cropRect, source), DefaultImageCropGeometry().cropForImageAxis(cropRect, source))
    }

    @Test
    fun `cropForImageAxis — 전단 source 는 위 변만 접고 왼 변은 그대로`() {
        // source xAxis (4000, 0) · yAxis (1000, 3000)(구 문서 비균일 scale 의 평행사변형), origin (0, 0). crop rect
        // (1500, 750)-(3000, 2250): TL (1500, 750) → t = 750/3000 = 0.25, s = (1500 − 250)/4000 = 0.3125 · BL (1500, 2250) →
        // t = 0.75, s = (1500 − 750)/4000 = 0.1875 — 왼 변의 분율 벡터 (−0.125, 0.5) 는 비율 밖이라 bottomLeftDx −0.125 그대로.
        val source = SourcePlacement(Vec2(0.0, 0.0), Vec2(4000.0, 0.0), Vec2(1000.0, 3000.0))
        val cropRect = RectEMU(Emu(1500), Emu(750), Emu(3000), Emu(2250))

        val crop = DefaultImageCropGeometry().cropForImageAxis(cropRect, source)!!

        assertEquals(0f, crop.topRightDy)
        assertEquals(-0.125f, crop.bottomLeftDx, 1e-7f)
        assertEquals(0.3125f, crop.left, 1e-7f)
        assertEquals(0.25f, crop.top, 1e-7f)
    }

    @Test
    fun `sourceScreenAngleDegrees — 균일 scale 이면 로컬 각도 + element 회전`() {
        val source = DefaultImageCropGeometry().sourcePlacement(RectEMU(Emu(0), Emu(0), Emu(4000), Emu(3000)), null)
        val identity = ElementTransform.IDENTITY

        assertEquals(0.0, DefaultImageCropGeometry().sourceScreenAngleDegrees(source, identity), 1e-9)
        assertEquals(
            -60.0,
            DefaultImageCropGeometry().sourceScreenAngleDegrees(source.turnedAbout(Vec2(2000.0, 1500.0), -60.0), identity),
            1e-9
        )
        // 로컬 30° · element 회전 10 → 화면 40.
        assertEquals(
            40.0,
            DefaultImageCropGeometry().sourceScreenAngleDegrees(
                source.turnedAbout(Vec2(2000.0, 1500.0), 30.0),
                ElementTransform(rotation = 10f)
            ),
            1e-9
        )
    }

    @Test
    fun `sourceScreenAngleDegrees — 비균일 scale 이면 scale 이 바꾼 방향이다`() {
        // 로컬 xAxis (4000, −4000) 는 −45° 지만 scaleX 2 · scaleY 1 을 거치면 (8000, −4000) → atan(−0.5) = −26.56505117707799°.
        // element 회전 90 이면 그 방향을 시계 방향 90° → 63.43494882292201°(로컬 각도 + 회전 = 45 와 다르다).
        val source = SourcePlacement(Vec2(0.0, 4000.0), Vec2(4000.0, -4000.0), Vec2(0.0, 3000.0))

        assertEquals(
            -26.56505117707799,
            DefaultImageCropGeometry().sourceScreenAngleDegrees(source, ElementTransform(scaleX = 2f, scaleY = 1f)),
            1e-9
        )
        assertEquals(
            63.43494882292201,
            DefaultImageCropGeometry().sourceScreenAngleDegrees(source, ElementTransform(rotation = 90f, scaleX = 2f, scaleY = 1f)),
            1e-9
        )
    }
}
