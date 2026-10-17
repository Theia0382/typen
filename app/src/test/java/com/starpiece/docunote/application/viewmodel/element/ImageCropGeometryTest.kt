package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [ImageCropGeometry.uncrop] (축 정렬 crop 의 full-source frame 역산) 단위 테스트.
 *
 * # 검증 영역
 *
 * - **종횡비 보존 (R4)**: `uncrop` 산출 F 의 종횡비가 `bounds.aspect × (ch/cw)` 항등(무왜곡 근거).
 * - **재-crop(비-null base) F 도출**: 이미 잘린 committed bounds + crop 분율로부터 full frame 역산.
 * - **malformed 흡수**: 역순 · 과소 폭 crop 의 non-throw.
 *
 * 새 산식(source 배치 · crop 평행사변형 · crop rect 조정)은 [ImageCropSourcePlacementTest] 가 덮는다. `uncrop` 의 마지막
 * 사용처(crop 미리보기 렌더)가 source 배치로 옮겨지면 이 파일도 함께 지운다.
 *
 * 모든 기대값은 **독립 리터럴**(테스트에서 손계산)이며 production 산식을 재유도하지 않습니다.
 */
class ImageCropGeometryTest : BaseTest() {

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
    fun `uncrop — 전체 crop 값이 들어와도 cw=ch 하한으로 F=bounds`() {
        // 전체(0,0,1,1) crop 은 null 이 아닌 실 값으로 들어와도 cw=ch=1.0 → F==bounds.
        val bounds = RectEMU(300, 400, 1300, 1400)
        val f = ImageCropGeometry.uncrop(bounds, ImageCrop(0f, 0f, 1f, 1f))
        assertEquals(bounds, f)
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
}
