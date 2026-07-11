package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * crop delta 역변환 재발방지 가드 (AC3 / AC4) — resize 후 crop(scale≠1) 및 rotate 후 crop(θ≠0)
 * 에서 화면 delta 가 `S⁻¹`(de-scale) · `R⁻¹`(de-rotate) 로 로컬 공간에 진입함을 실 역변환으로 측정한다.
 *
 * # 두 층위
 *
 * 1. **§4.3 lemma 양성대조(현행 GREEN)** — 아래 활성 테스트. crop delta(D2)의 근간인 «두 hit 점
 *    `inverseTransformPoint` 차분 == `S⁻¹R⁻¹(cur−grab)`» 를 봉인한다. 두 점 차분에서 offset·pivot
 *    병진이 상쇄되어 선형부 `S⁻¹R⁻¹` 만 남으므로, pivot(F 중심/`bounds.center`) 규약과 무관하게
 *    현행에서 이미 성립한다(D2 pivot 결정과 독립 — Investigation §4.3). 회귀 시 RED.
 *
 * 2. **controller.crop 두 점 시그니처 RED 가드(파일 하단, 조건부 활성 주석 블록)** — 새 두 점
 *    시그니처 `crop(handle, grab, cur)` 가 내부에서 두 점을 각각 역변환·차분해 `adjustCropRect` 에
 *    de-scale/de-rotate 된 로컬 delta 를 넘기는지 검증한다. 현행 `crop(handle, totalDx, totalDy)` 는
 *    raw 화면 delta 를 그대로 넘겨 `S⁻¹R⁻¹` 미적용이라 RED 다. 두 점 시그니처가 아직 없어 지금 활성화
 *    하면 컴파일이 깨지므로(A/B 가드 우선 관측을 위해 본 활성 테스트만 컴파일), `crop` 이 두 점
 *    시그니처를 갖추면 하단 블록을 주석 해제하여 raw-delta RED → inverse-차분 GREEN 을 동일 가드로
 *    관측한다.
 */
class ImageCropInverseDeltaGuardTest : BaseTest() {

    private val imageRebuilder = ImageElementRebuilder()

    // ─────────────────────────────────────────────────────────────────────────
    // AC3 lemma — scale≠1: 두 hit 점 inverseTransformPoint 차분 == S⁻¹(cur−grab)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC3-lemma — scale2 이미지에서 두 점 역변환 차분은 S 역(de-scale) 화면 delta`() {
        // scale 2배. 화면 두 점 grab(700,700) cur(900,800), Δscreen=(200,100).
        // 두 점 각각 역변환 후 차분 → offset·pivot 병진 상쇄 → S⁻¹Δ = (200,100)/2 = (100,50).
        val image = croppedScaled(scale = 2f)
        val grab = PointEMU(700, 700)
        val cur = PointEMU(900, 800)

        val localGrab = imageRebuilder.inverseTransformPoint(image, grab)
        val localCur = imageRebuilder.inverseTransformPoint(image, cur)
        val localDelta = PointEMU(localCur.x - localGrab.x, localCur.y - localGrab.y)

        assertEquals("de-scale X", 100.0, localDelta.x.toDouble(), 1.0)
        assertEquals("de-scale Y", 50.0, localDelta.y.toDouble(), 1.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC4 lemma — θ≠0: 두 hit 점 inverseTransformPoint 차분 == R⁻¹(cur−grab)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC4-lemma — 회전(90°) 이미지에서 두 점 역변환 차분은 R 역(de-rotate) 화면 delta`() {
        // rotation 90°. inverseApply 의 회전 역행렬 R(-90): (dx,dy) → (dx·cos(-90) - dy·sin(-90),
        //   dx·sin(-90) + dy·cos(-90)) = (dy, -dx). Δscreen=(200,100) → R⁻¹Δ = (100,-200).
        val image = croppedRotated(rotationDeg = 90f)
        val grab = PointEMU(700, 700)
        val cur = PointEMU(900, 800) // Δscreen=(200,100)

        val localGrab = imageRebuilder.inverseTransformPoint(image, grab)
        val localCur = imageRebuilder.inverseTransformPoint(image, cur)
        val localDelta = PointEMU(localCur.x - localGrab.x, localCur.y - localGrab.y)

        assertEquals("de-rotate X (== Δy)", 100.0, localDelta.x.toDouble(), 1.0)
        assertEquals("de-rotate Y (== −Δx)", -200.0, localDelta.y.toDouble(), 1.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Fixtures — off-center crop 이라 pivot 규약(F/bounds)에 따라 절대 역변환값은 다르나,
    //   두 점 차분은 pivot 무관 동일(§4.3). 본 lemma 는 그 pivot-불변 상쇄를 봉인한다.
    // ─────────────────────────────────────────────────────────────────────────

    private fun croppedScaled(scale: Float): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(200, 200, 600, 600),
        zOrder = 0,
        referenceKey = "media/img-scaled.png",
        mimeType = "image/png",
        transform = ElementTransform(scaleX = scale, scaleY = scale),
        style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
    )

    private fun croppedRotated(rotationDeg: Float): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(200, 200, 600, 600),
        zOrder = 0,
        referenceKey = "media/img-rot.png",
        mimeType = "image/png",
        transform = ElementTransform(rotation = rotationDeg),
        style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
    )
}

/*
 * ═══════════════════════════════════════════════════════════════════════════════════════════
 * 조건부 활성 대상 — controller.crop 두 점 시그니처 de-scale/de-rotate RED 가드
 * ═══════════════════════════════════════════════════════════════════════════════════════════
 *
 * 아래 가드는 새 두 점 시그니처 `ElementTransformController.crop(handle, grab: PointEMU, cur: PointEMU)`
 * 를 전제로 작성되었다. 이 시그니처가 아직 없어 지금 활성화하면 컴파일이 깨지므로(A/B 가드 우선 관측),
 * `crop` 이 두 점 시그니처를 갖추면 본 블록을 주석 해제하여:
 *   - 내부가 raw delta `cur−grab` 일 때: de-scale/de-rotate 리터럴에 대해 pre-fix RED 관측.
 *   - 내부가 두 점 inverseTransformPoint 차분일 때: 동일 가드 GREEN 전환 (same-guard RED→GREEN).
 * 을 compile-stable 하게 관측한다.
 *
 * @Test
 * fun `AC3 — resize(scale2) 후 crop 은 S 역 de-scale 된 로컬 delta 로 crop window 를 조정`() = runTest {
 *     // scale2 이미지, CROP_BOTTOM_RIGHT. 화면 두 점 grab/cur, Δscreen=(200,100).
 *     // 목표: adjustCropRect 가 S⁻¹Δ=(100,50) 로 crop window 우/하 경계를 이동.
 *     // 현행 raw delta(200,100) → newRect 가 2배 과이동 → RED.
 *     val image = croppedScaledFixture()          // controller 배선 fixture
 *     val controller = newController(...)
 *     controller.select(image.id); controller.enterCropMode(); controller.beginTransform()
 *     controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(700,700), PointEMU(900,800))
 *     val ephemeral = controller.selectedElement.value!!
 *     // newRect 우/하 경계가 grab 대비 로컬 (100,50) 만큼 이동했는지 검증(독립 리터럴).
 *     assertCropWindowShiftedBy(image, ephemeral, expectLocalDx = 100, expectLocalDy = 50)
 * }
 *
 * @Test
 * fun `AC4 — rotate(90°) 후 crop 은 R 역 de-rotate 된 로컬 delta 로 crop window 를 조정`() = runTest {
 *     // rotation90 이미지, Δscreen=(200,100) → R⁻¹Δ=(100,-200) 로 로컬 경계 이동.
 *     // 현행 raw delta(200,100) → 회전 미역보정 → RED.
 *     ...
 *     controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(700,700), PointEMU(900,800))
 *     assertCropWindowShiftedBy(image, ephemeral, expectLocalDx = 100, expectLocalDy = -200)
 * }
 * ═══════════════════════════════════════════════════════════════════════════════════════════
 */
