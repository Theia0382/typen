package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [ImageCropGeometry] crop 산식 단위 테스트.
 *
 * # 검증 영역
 *
 * - **round-trip**: `cropRectToFraction` → `uncrop` 이 정확-표현 가능한 분율 fixture 에서 원
 *   full-source frame 을 복원(Float 양자화·EMU roundToLong 이 무영향인 근사 round-trip).
 * - **종횡비 보존 (R4)**: `uncrop` 산출 F 의 종횡비가 `bounds.aspect × (ch/cw)` 항등(무왜곡 근거).
 * - **재-crop(비-null base) F 도출**: 이미 잘린 committed bounds + crop 분율로부터 full frame 역산.
 * - **adjustCropRect**: grab-base total-delta 경계 이동, frame clamp, 최소 crop window 보장.
 * - **normalizeAndFold**: [0..1] clamp + 순서 보정 + 최소 분율(D7=C), (0,0,1,1)±ε → null fold(D6=B).
 *
 * 모든 기대값은 **독립 리터럴**(테스트에서 손계산)이며 production 산식을 재유도하지 않습니다.
 */
class ImageCropGeometryTest : BaseTest() {

    private val eps = 1e-5f

    private fun assertCropEquals(expected: ImageCrop, actual: ImageCrop) {
        assertEquals("left", expected.left, actual.left, eps)
        assertEquals("top", expected.top, actual.top, eps)
        assertEquals("right", expected.right, actual.right, eps)
        assertEquals("bottom", expected.bottom, actual.bottom, eps)
    }

    // ========================================
    // cropRectToFraction — 독립 리터럴
    // ========================================

    @Test
    fun `cropRectToFraction — 중앙 4분면 crop 분율 산출`() {
        // frame 4000×2000, crop window (1000,500)-(3000,1500) → 각 분율 손계산.
        val frame = RectEMU(0, 0, 4000, 2000)
        val cropRect = RectEMU(1000, 500, 3000, 1500)

        val frac = ImageCropGeometry.cropRectToFraction(cropRect, frame)

        // left=1000/4000=0.25, top=500/2000=0.25, right=3000/4000=0.75, bottom=1500/2000=0.75
        assertCropEquals(ImageCrop(0.25f, 0.25f, 0.75f, 0.75f), frac)
    }

    @Test
    fun `cropRectToFraction — frame origin offset 반영`() {
        // frame 이 원점 아닌 경우 frame.left/top 을 빼고 분율화.
        val frame = RectEMU(500, 200, 4500, 2200) // 4000×2000
        val cropRect = RectEMU(1500, 700, 3500, 1700)

        val frac = ImageCropGeometry.cropRectToFraction(cropRect, frame)

        // left=(1500-500)/4000=0.25, top=(700-200)/2000=0.25, right=(3500-500)/4000=0.75, bottom=(1700-200)/2000=0.75
        assertCropEquals(ImageCrop(0.25f, 0.25f, 0.75f, 0.75f), frac)
    }

    // ========================================
    // uncrop — 재-crop F 도출 (비-null base, 독립 리터럴)
    // ========================================

    @Test
    fun `uncrop — 무-crop(null)이면 bounds 그대로`() {
        val bounds = RectEMU(100, 200, 3000, 1500)
        assertEquals(bounds, ImageCropGeometry.uncrop(bounds, null))
    }

    @Test
    fun `uncrop — 중앙 4분면 committed bounds 로부터 full frame 역산`() {
        // committed crop window (1000,500)-(3000,1500), crop 분율 (0.25,0.25,0.75,0.75).
        val bounds = RectEMU(1000, 500, 3000, 1500)
        val crop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)

        val f = ImageCropGeometry.uncrop(bounds, crop)

        // cw=ch=0.5 → fullW=2000/0.5=4000, fullH=1000/0.5=2000.
        // fullLeft=1000-0.25*4000=0, fullTop=500-0.25*2000=0.
        assertEquals(RectEMU(0, 0, 4000, 2000), f)
    }

    @Test
    fun `uncrop — 우하단 4분면 재-crop F 도출`() {
        // 소스 우하단 4분면만 잘린 committed bounds.
        val bounds = RectEMU(2000, 1000, 3000, 2000)
        val crop = ImageCrop(0.5f, 0.5f, 1.0f, 1.0f)

        val f = ImageCropGeometry.uncrop(bounds, crop)

        // cw=ch=0.5 → fullW=1000/0.5=2000, fullH=1000/0.5=2000.
        // fullLeft=2000-0.5*2000=1000, fullTop=1000-0.5*2000=0.
        assertEquals(RectEMU(1000, 0, 3000, 2000), f)
    }

    @Test
    fun `uncrop — 역순(inverted) malformed crop 도 non-throw 로 유한 F 산출 (R7)`() {
        // right<left, bottom<top 인 malformed loose-decode 값. 예외 없이 흡수되어야 한다.
        val bounds = RectEMU(0, 0, 1000, 1000)
        val crop = ImageCrop(left = 0.8f, top = 0.8f, right = 0.2f, bottom = 0.2f)

        // 순서 보정으로 cw=ch=0.6, nl=nt=0.2 → fullW=fullH=round(1000/0.6)=1667.
        // fullLeft=0-round(0.2*1667)=-333, fullTop 동일.
        val f = ImageCropGeometry.uncrop(bounds, crop)

        assertEquals(RectEMU(-333, -333, 1334, 1334), f)
    }

    @Test
    fun `uncrop — 과소 폭(sub-minimum) malformed crop 은 최소 분율 하한으로 F 유계 (R7 크래시 방어)`() {
        // cw=0.02 < MIN_CROP_FRACTION(0.05). 하한 0.05 로 clamp 되어 F 가 과대 팽창하지 않는다.
        // 하한 미적용 시 fullW=bounds.w/0.02=50배로 팽창 → adjustCropRect minW>base.width → 크래시.
        val bounds = RectEMU(0, 0, 1000, 1000)
        val crop = ImageCrop(left = 0.0f, top = 0.0f, right = 0.02f, bottom = 1.0f)

        // cw=max(0.02,0.05)=0.05 → fullW=round(1000/0.05)=20000. fullH=1000.
        val f = ImageCropGeometry.uncrop(bounds, crop)

        assertEquals(RectEMU(0, 0, 20000, 1000), f)
        // 불변식: minW = 0.05*F.width = 1000 <= bounds.width(1000) → adjustCropRect 크래시 없음.
    }

    @Test
    fun `adjustCropRect — sub-minimum committed crop 재-crop 도 non-throw (coerceIn 방어)`() {
        // bounds(=base crop window) 가 minW 보다 좁은 계약 위반 (base, frame) 쌍.
        // 방어 coerceIn(lower<=upper) 로 예외 없이 최소 window 로 흡수해야 한다.
        val frame = RectEMU(0, 0, 5000, 1000) // minW = 0.05*5000 = 250
        val base = RectEMU(0, 0, 100, 1000)   // width 100 < minW 250 (계약 위반)

        // 좌측 경계 안쪽 drag — 정상이면 base.right-minW = 100-250 = -150 < frame.left(0) 로 min>max.
        // 방어로 upper=(base.right-minW).coerceAtLeast(frame.left)=0 → coerceIn(0,0)=0.
        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.MIDDLE_LEFT, 5000, 0, frame)

        assertEquals(RectEMU(0, 0, 100, 1000), result)
    }

    @Test
    fun `uncrop — 전체 crop 값이 들어와도 cw=ch 하한으로 F=bounds`() {
        // 전체(0,0,1,1) crop 은 null 이 아닌 실 값으로 들어와도 cw=ch=1.0 → F==bounds.
        val bounds = RectEMU(300, 400, 1300, 1400)
        val f = ImageCropGeometry.uncrop(bounds, ImageCrop(0f, 0f, 1f, 1f))
        assertEquals(bounds, f)
    }

    // ========================================
    // cropRectToFraction — degenerate frame 방어
    // ========================================

    @Test
    fun `cropRectToFraction — degenerate frame(폭 0)은 전체 (0,0,1,1) 반환`() {
        val frame = RectEMU(0, 0, 0, 2000) // width 0
        val cropRect = RectEMU(0, 500, 0, 1500)

        val frac = ImageCropGeometry.cropRectToFraction(cropRect, frame)

        assertCropEquals(ImageCrop(0f, 0f, 1f, 1f), frac)
    }

    // ========================================
    // round-trip — cropRectToFraction ↔ uncrop (무손실)
    // ========================================

    @Test
    fun `round-trip — cropRectToFraction 후 uncrop 이 원 frame 복원`() {
        val frame = RectEMU(500, 200, 4500, 2200)
        val cropRect = RectEMU(1500, 700, 3500, 1700)

        val frac = ImageCropGeometry.cropRectToFraction(cropRect, frame)
        // committed 상태 = (bounds=cropRect, crop=frac). 재편집 시 uncrop 이 frame 을 복원해야 함.
        val recovered = ImageCropGeometry.uncrop(cropRect, frac)

        assertEquals(frame, recovered)
    }

    // ========================================
    // 종횡비 보존 (R4) — 독립 리터럴
    // ========================================

    @Test
    fun `uncrop — F 종횡비는 bounds 종횡비 × (ch÷cw) 항등 (무왜곡 근거)`() {
        // bounds 3:1, crop cw=0.5 ch=1.0 → F 종횡비 = 3 × (1.0/0.5) = 6:1.
        val bounds = RectEMU(0, 0, 3000, 1000)
        val crop = ImageCrop(0.0f, 0.0f, 0.5f, 1.0f)

        val f = ImageCropGeometry.uncrop(bounds, crop)

        // fullW=3000/0.5=6000, fullH=1000/1.0=1000.
        assertEquals(RectEMU(0, 0, 6000, 1000), f)
        assertEquals(6.0, f.width.toDouble() / f.height.toDouble(), 1e-9)
    }

    // ========================================
    // adjustCropRect — grab-base delta, frame clamp, min window
    // ========================================

    @Test
    fun `adjustCropRect — 좌상단 핸들 frame 내부 이동`() {
        val frame = RectEMU(0, 0, 4000, 2000)
        val base = RectEMU(0, 0, 4000, 2000)

        // TOP_LEFT 부호(dx=-1,dy=-1) = 향후 CROP_TOP_LEFT 동형.
        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.TOP_LEFT, 500, 300, frame)

        // left=0+500=500 (∈[0,3800]), top=0+300=300 (∈[0,1900]).
        assertEquals(RectEMU(500, 300, 4000, 2000), result)
    }

    @Test
    fun `adjustCropRect — 좌측 경계 frame 밖 drag 는 frame_left 로 clamp`() {
        val frame = RectEMU(0, 0, 4000, 2000)
        val base = RectEMU(1000, 500, 3000, 1500)

        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.MIDDLE_LEFT, -5000, 0, frame)

        // left=1000-5000=-4000 → clamp to frame.left=0. 나머지 불변.
        assertEquals(RectEMU(0, 500, 3000, 1500), result)
    }

    @Test
    fun `adjustCropRect — 좌측 경계 안쪽 과다 drag 는 최소 window 로 clamp`() {
        val frame = RectEMU(0, 0, 4000, 2000) // minW = 0.05*4000 = 200
        val base = RectEMU(1000, 500, 3000, 1500)

        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.MIDDLE_LEFT, 5000, 0, frame)

        // left=1000+5000=6000 → clamp to base.right-minW = 3000-200 = 2800.
        assertEquals(RectEMU(2800, 500, 3000, 1500), result)
        assertEquals(200L, result.width)
    }

    @Test
    fun `adjustCropRect — 우측 경계 frame 밖 drag 는 frame_right 로 clamp`() {
        val frame = RectEMU(0, 0, 4000, 2000)
        val base = RectEMU(1000, 500, 3000, 1500)

        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.MIDDLE_RIGHT, 5000, 0, frame)

        // right=3000+5000=8000 → clamp to frame.right=4000. 나머지 불변.
        assertEquals(RectEMU(1000, 500, 4000, 1500), result)
    }

    @Test
    fun `adjustCropRect — 우측 경계 안쪽 과다 drag 는 최소 window 로 clamp (부호 대칭)`() {
        val frame = RectEMU(0, 0, 4000, 2000) // minW = 200
        val base = RectEMU(1000, 500, 3000, 1500)

        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.MIDDLE_RIGHT, -5000, 0, frame)

        // right=3000-5000=-2000 → clamp to base.left+minW = 1000+200 = 1200.
        assertEquals(RectEMU(1000, 500, 1200, 1500), result)
        assertEquals(200L, result.width)
    }

    @Test
    fun `adjustCropRect — 하단 경계 안쪽 과다 drag 는 최소 window 로 clamp (부호 대칭)`() {
        val frame = RectEMU(0, 0, 4000, 2000) // minH = 100
        val base = RectEMU(1000, 500, 3000, 1500)

        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.BOTTOM_CENTER, 0, -5000, frame)

        // bottom=1500-5000=-3500 → clamp to base.top+minH = 500+100 = 600.
        assertEquals(RectEMU(1000, 500, 3000, 600), result)
        assertEquals(100L, result.height)
    }

    @Test
    fun `adjustCropRect — 하단 경계 이동, X 부호 0 이면 X 불변`() {
        val frame = RectEMU(0, 0, 4000, 2000) // minH = 0.05*2000 = 100
        val base = RectEMU(1000, 500, 3000, 1500)

        val result = ImageCropGeometry.adjustCropRect(base, HandlePosition.BOTTOM_CENTER, 999, 200, frame)

        // BOTTOM_CENTER dx=0(X 불변), dy=+1: bottom=1500+200=1700 (∈[600,2000]).
        assertEquals(RectEMU(1000, 500, 3000, 1700), result)
    }

    // ========================================
    // normalizeAndFold — clamp + fold
    // ========================================

    @Test
    fun `normalizeAndFold — 전체 crop (0,0,1,1) 은 null 로 fold`() {
        assertNull(ImageCropGeometry.normalizeAndFold(ImageCrop(0f, 0f, 1f, 1f)))
    }

    @Test
    fun `normalizeAndFold — 전체 crop ε 이내는 null 로 fold`() {
        // FOLD_EPSILON = 1e-4 이내 근사 전체.
        assertNull(ImageCropGeometry.normalizeAndFold(ImageCrop(0.00005f, 0.00005f, 0.99995f, 0.99995f)))
    }

    @Test
    fun `normalizeAndFold — 부분 crop 은 값 보존`() {
        val crop = ImageCrop(0.25f, 0.25f, 0.75f, 0.75f)
        assertCropEquals(crop, ImageCropGeometry.normalizeAndFold(crop)!!)
    }

    @Test
    fun `normalizeAndFold — 범위 밖 값은 0,1 로 clamp`() {
        val result = ImageCropGeometry.normalizeAndFold(ImageCrop(-0.5f, -0.2f, 0.6f, 0.7f))!!
        // left/top → 0, right/bottom 보존.
        assertCropEquals(ImageCrop(0f, 0f, 0.6f, 0.7f), result)
    }

    @Test
    fun `normalizeAndFold — 최소 분율 미만은 최소 window 로 확장`() {
        // MIN_CROP_FRACTION = 0.05. (0.5,0.5,0.51,0.52) → 각 축 0.05 폭 보장.
        val result = ImageCropGeometry.normalizeAndFold(ImageCrop(0.5f, 0.5f, 0.51f, 0.52f))!!
        assertCropEquals(ImageCrop(0.5f, 0.5f, 0.55f, 0.55f), result)
    }

    @Test
    fun `normalizeAndFold — 역순 입력은 순서 보정 (swap)`() {
        // right<left, bottom<top 인 뒤집힌 분율 → 오름차순 정렬.
        val result = ImageCropGeometry.normalizeAndFold(ImageCrop(0.75f, 0.75f, 0.25f, 0.25f))!!
        assertCropEquals(ImageCrop(0.25f, 0.25f, 0.75f, 0.75f), result)
    }

    @Test
    fun `normalizeAndFold — far-edge 최소 분율 확장은 1_0 초과 시 좌_상 경계를 당김`() {
        // 우/하 경계가 1.0 에 붙은 과소 crop. r=(l+MIN).coerceAtMost(1)=1.0 후
        // l=(r-MIN).coerceAtLeast(0)=0.95 로 좌/상 경계를 되당겨 폭 0.05 보장 (fold 아님, l>ε).
        val result = ImageCropGeometry.normalizeAndFold(ImageCrop(0.98f, 0.98f, 0.99f, 0.99f))!!
        assertCropEquals(ImageCrop(0.95f, 0.95f, 1.0f, 1.0f), result)
    }

    // ========================================
    // effectiveTransformPivot — F 중심 pivot SSoT — 독립 리터럴
    // ========================================

    @Test
    fun `effectiveTransformPivot — crop=null 이면 bounds 중심 (무-crop 무회귀)`() {
        // crop==null → F==bounds → pivot = bounds 중심.
        val bounds = RectEMU(200, 200, 600, 600)
        assertEquals(PointEMU(400, 400), ImageCropGeometry.effectiveTransformPivot(bounds, null))
    }

    @Test
    fun `effectiveTransformPivot — off-center crop 이면 F 중심 (bounds 중심과 상이)`() {
        // bounds (200,200)-(600,600), 중심 (400,400).
        // crop (0.2,0.2,0.6,0.6) → cw=ch=0.4. F = uncrop:
        //   fullW = 400/0.4 = 1000, fullH = 1000. fullLeft = 200 - 0.2*1000 = 0, fullTop = 0.
        //   F = (0,0,1000,1000), 중심 (500,500) ≠ bounds 중심 (400,400).
        val bounds = RectEMU(200, 200, 600, 600)
        val crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f)
        val pivot = ImageCropGeometry.effectiveTransformPivot(bounds, crop)
        assertEquals(PointEMU(500, 500), pivot)
        assertNotEquals(PointEMU(bounds.centerX, bounds.centerY), pivot)
    }

    @Test
    fun `effectiveTransformPivot — crop window 이동에도 F 중심 pivot 세션-불변`() {
        // 편집-중 crop 창 이동(bounds/crop 동시 갱신)에도 pivot=F 중심이 고정됨을 검증 —
        // uncrop 왕복 항등이 pivot 을 세션-불변으로 만든다(버그 X 편집-중 본체 정지 근거).
        // grab: bounds (200,200)-(600,600), crop (0.2,0.2,0.6,0.6) → F=(0,0,1000,1000), 중심 (500,500).
        val grabBounds = RectEMU(200, 200, 600, 600)
        val grabCrop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f)
        val grabPivot = ImageCropGeometry.effectiveTransformPivot(grabBounds, grabCrop)
        assertEquals(PointEMU(500, 500), grabPivot)

        // crop 창을 F 안 다른 위치로 이동: newRect (100,100)-(700,700).
        // newCrop = cropRectToFraction(newRect, F) = (0.1,0.1,0.7,0.7).
        //   uncrop(newRect, newCrop): cw=ch=0.6. fullW=600/0.6=1000. fullLeft=100-0.1*1000=0.
        //   F' = (0,0,1000,1000), 중심 (500,500) == grabPivot (세션-불변).
        val newRect = RectEMU(100, 100, 700, 700)
        val newCrop = ImageCropGeometry.cropRectToFraction(newRect, RectEMU(0, 0, 1000, 1000))
        val movedPivot = ImageCropGeometry.effectiveTransformPivot(newRect, newCrop)
        assertEquals(grabPivot, movedPivot)
    }
}
