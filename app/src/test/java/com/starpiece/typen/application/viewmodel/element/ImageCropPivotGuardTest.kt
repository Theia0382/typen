package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.core.testing.BaseTest

/**
 * crop 이미지 pivot 통일 재발방지 가드 (AC2 — 제약2·hit) — crop 이미지의 회전 pivot 과 hit 역변환
 * pivot 이 **crop rect 중심(`bounds.center`)** 으로 통일됨을 독립 리터럴로 측정한다.
 *
 * # pivot 규약
 *
 * crop 이미지의 회전/hit pivot 은 `bounds.center`(crop rect 중심)로 통일된다. 기각된 구 규약은
 * pivot 을 source rect `F` 중심으로 강결합했는데, off-center crop 에서 `F.center ≠ bounds.center`
 * 라 회전이 가시 중심이 아닌 F 중심을 돌고(증상 B) hit 도 F 중심으로 판정되는 결함이 있었다.
 *
 * # 판별 계약 (off-center fixture)
 *
 * 아래 두 fixture 는 off-center crop 으로 `F.center ≠ bounds.center` 를 강제하므로, 기각된 F 중심 pivot
 * 값과 규약 `bounds.center` pivot 값이 **실제로 상이**하다 → 만약 pivot 이 F 중심으로 회귀하면 두 단언이
 * RED 로 실패한다(false-green 차단). (렌더-경로 실 CTM 봉인은
 * `core/rendering` 의 crop×rotate 실 CTM 가드가 담당하며, 본 파일은
 * rebuilder-레벨 pivot 산식을 봉인한다.)
 */
class ImageCropPivotGuardTest : BaseTest() {

    private val imageRebuilder = ImageElementRebuilder()

    // ─────────────────────────────────────────────────────────────────────────
    // AC2-제약2 — rotationCenter == bounds.center + offset (crop rect 중심)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC2-제약2 — off-center cropped 이미지의 rotationCenter 는 bounds_center + offset`() {
        // bounds (200,200,600,600) 중심 (400,400). crop (0.2,0.2,0.6,0.6) cw=0.4.
        //   F = source rect: fullW=400/0.4=1000, fullLeft=200-0.2*1000=0 → F=(0,0,1000,1000) 중심 (500,500).
        //   F.center(500,500) ≠ bounds.center(400,400) — off-center 확정.
        // offset (30,-40). 규약 rotationCenter = bounds.center + offset = (430,360).
        //   (기각된 구 F 중심 + offset = (530,460) → pivot 이 F 로 회귀하면 RED.)
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(200), Emu(200), Emu(600), Emu(600)),
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = ElementTransform(offsetX = Emu(30), offsetY = Emu(-40)),
            style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
        )
        assertEquals(PointEMU(Emu(430), Emu(360)), imageRebuilder.rotationCenter(image))
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC2-hit — inverseTransformPoint 가 bounds.center pivot 으로 역변환 (F 중심과 상이)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC2-hit — off-center cropped 이미지의 inverseTransformPoint 는 bounds_center pivot`() {
        // bounds (200,200,600,600) 중심 (400,400). scale 2배. crop off-center → F 중심 (500,500).
        // 점 (700,700). 규약(bounds.center pivot (400,400), scale2): (700-400)/2+400 = 550 → (550,550).
        //   (기각된 구 F 중심 (500,500): (700-500)/2+500 = 600 → (600,600) → pivot 이 F 로 회귀하면 RED.)
        val bounds = RectEMU(Emu(200), Emu(200), Emu(600), Emu(600))
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val image = testImage(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
        )
        val point = PointEMU(Emu(700), Emu(700))
        val actual = imageRebuilder.inverseTransformPoint(image, point)

        // 목표 = bounds.center pivot 역변환 (공용 inverseApplyWithBounds 와 동치).
        assertEquals(PointEMU(Emu(550), Emu(550)), actual)
        assertEquals(transform.inverseApplyWithBounds(point, bounds), actual)
        // F 중심 pivot(500,500) 경로와 실제로 상이 — off-center fixture 판별력 확인(false-green 차단).
        assertNotEquals(transform.inverseApply(point, Emu(500), Emu(500)), actual)
    }
}
