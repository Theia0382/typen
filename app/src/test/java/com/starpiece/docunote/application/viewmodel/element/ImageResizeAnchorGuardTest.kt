package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 이미지 resize anchor 재발방지 가드 (AC1) — 이미지 리사이즈가 **반대편 고정 · 변=1축 · 꼭짓점=2축**
 * 으로 bounds 를 재산출하고 `transform.scale` 을 identity 로 유지하는지, 회전 이미지는 잡은 반대편
 * 정점의 **화면 좌표가 불변**인지를 실 [ElementTransform.apply] 로 측정한다.
 *
 * # 목표 semantics (D1=A)
 *
 * 현행 이미지 resize 는 bounds 를 고정한 채 종횡비-강제 uniform scale(`scaleX==scaleY`)을 결합한다.
 * 목표는 Shape `calculateResizedGeometry` 와 동일한 **bounds-모서리 재산출**이다:
 * - **변 핸들(edge)**: 해당 1축만 이동(반대 변 고정), 직교 축 불변 → 종횡비 비강제.
 * - **꼭짓점 핸들(corner)**: 잡은 정점 2축 자유, 대각 정점 고정.
 * - 산출 `transform.scale == identity`(bounds 가 크기 SSoT).
 * - 회전 이미지: 화면 delta 를 로컬 역회전 후 정점 이동 + 회전 element 중심-이동 보정
 *   `(M−I)·dc` → 잡은 반대편 정점의 **화면 좌표 불변**.
 *
 * # pre-fix RED 계약
 *
 * 현행 `rebuildResized` 는 (i) bounds 를 그대로 두고(재산출 안 함), (ii) `scaleX==scaleY==1.1`
 * 를 생산하며, (iii) 반대편 정점 화면 좌표가 scale 로 밀린다 → 아래 단언이 모두 RED.
 * bounds 재산출 + scale identity + 회전보정으로 전환하면 GREEN.
 *
 * # 회전 Shape 반대편-정점 화면 불변 (양성대조·오라클)
 *
 * Shape `rebuildResized` 는 이미 bounds 재산출 + `(R−I)·dc` 회전보정을 수행하므로 회전 Shape 의
 * 반대편-정점 화면 좌표 불변은 **현행에서 GREEN**이다 — 이미지 D1 이 반드시 정합해야 할 참조
 * 오라클로 함께 봉인한다(image RED / shape GREEN 의 대조로 목표를 특정).
 */
class ImageResizeAnchorGuardTest : BaseTest() {

    private val imageRebuilder = ImageElementRebuilder()
    private val shapeRebuilder = ShapeElementRebuilder()

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A1 — 변 핸들(edge): 반대 변 고정 · width 1축 재산출 · height 불변 · scale identity
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A1 — image MIDDLE_RIGHT 는 좌변 고정·width 1축 재산출·height 불변·scale identity`() {
        // base bounds (0,0,1000,1000). MIDDLE_RIGHT +100 → 우변만 이동: (0,0,1100,1000).
        val image = squareImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.MIDDLE_RIGHT, 100, 0)

        // 반대편(좌변) 고정 + width 1축 재산출 + height 불변 (변=1축, 종횡비 비강제).
        assertEquals(RectEMU(0, 0, 1100, 1000), resized.bounds)
        // scale identity (bounds 가 크기 SSoT).
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A2 — 꼭짓점 핸들(corner): 대각 정점 고정 · 2축 자유 재산출 · scale identity
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A2 — image BOTTOM_RIGHT 는 topLeft 고정·2축 재산출(비-uniform)·scale identity`() {
        // base (0,0,1000,1000). BOTTOM_RIGHT (100,50) → (0,0,1100,1050) — 2축 독립(비-uniform).
        val image = squareImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, 100, 50)

        assertEquals(RectEMU(0, 0, 1100, 1050), resized.bounds)
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A3 — 회전 이미지(θ=30°): 잡은 반대편 정점 화면 좌표 불변 + scale identity
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A3 — 회전(30°) image BOTTOM_RIGHT resize 후 반대편 정점(topLeft) 화면 좌표 불변`() {
        val base = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(0, 0, 1000, 1000),
            zOrder = 0,
            referenceKey = "media/img-rot.png",
            mimeType = "image/png",
            transform = ElementTransform(rotation = 30f)
        )
        val resized = imageRebuilder.rebuildResized(base, HandlePosition.BOTTOM_RIGHT, 200, 120)

        // 잡은 핸들(BOTTOM_RIGHT)의 반대편 정점 = topLeft (geometry 위치 불변).
        val anchor = PointEMU(base.bounds.left, base.bounds.top)
        val screenBefore = base.transform.apply(anchor, base.bounds.centerX, base.bounds.centerY)
        val screenAfter = resized.transform.apply(anchor, resized.bounds.centerX, resized.bounds.centerY)

        // 회전 element 중심-이동 보정 `(M−I)·dc` 로 anchor 화면 좌표 불변 (허용오차 = 회전 정수 반올림).
        assertEquals("anchor 화면 X 불변", screenBefore.x.toDouble(), screenAfter.x.toDouble(), 2.0)
        assertEquals("anchor 화면 Y 불변", screenBefore.y.toDouble(), screenAfter.y.toDouble(), 2.0)
        // scale identity 유지.
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        // 회전 보존.
        assertEquals(30f, resized.transform.rotation, 1e-4f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A4 — 회전 Shape(θ=90°) 반대편-정점 화면 불변 (참조 오라클 · 현행 GREEN 양성대조)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A4 — 회전(90°) Shape BOTTOM_RIGHT resize 후 반대편 정점 화면 좌표 불변 (D1 이 정합할 오라클)`() {
        val base = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(0, 0, 1000, 1000),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(0, 0), PointEMU(1000, 1000))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(rotation = 90f)
        )
        val resized = shapeRebuilder.rebuildResized(base, HandlePosition.BOTTOM_RIGHT, 200, 120)

        val anchor = PointEMU(0, 0) // topLeft — BOTTOM_RIGHT 의 반대편 정점.
        val beforeBounds = base.geometry.calculateBounds()
        val afterBounds = resized.geometry.calculateBounds()
        val screenBefore = base.transform.apply(anchor, beforeBounds.centerX, beforeBounds.centerY)
        val screenAfter = resized.transform.apply(anchor, afterBounds.centerX, afterBounds.centerY)

        assertEquals("shape anchor 화면 X 불변", screenBefore.x.toDouble(), screenAfter.x.toDouble(), 2.0)
        assertEquals("shape anchor 화면 Y 불변", screenBefore.y.toDouble(), screenAfter.y.toDouble(), 2.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A5 — 종횡비 비강제: 변 핸들이 직교 축을 밀지 않음 (edge 는 정확히 1축)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A5 — image BOTTOM_CENTER 는 height 1축만 재산출 (width 불변, 종횡비 비강제)`() {
        // base (0,0,1000,1000). BOTTOM_CENTER +200(y) → (0,0,1000,1200) — height 만 변경.
        val image = squareImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_CENTER, 0, 200)

        assertEquals(RectEMU(0, 0, 1000, 1200), resized.bounds)
        // width 불변(종횡비 비강제 — uniform scale 이면 width 도 변함).
        assertEquals(1000L, resized.bounds.width)
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A6 — 반대편 정점 너머 drag: bounds 붕괴/반전 방지 (ensurePositive EPSILON 클램프)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A6 — BOTTOM_RIGHT 를 topLeft 너머로 끌면 bounds 가 EPSILON 최소폭으로 클램프(반전 없음)`() {
        // base (0,0,1000,1000). BOTTOM_RIGHT (-1500,-1500) → 우/하 경계가 좌/상 너머(-500,-500).
        // ensurePositive: right<=left → left+EPSILON, bottom<=top → top+EPSILON → (0,0,1,1).
        val image = squareImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, -1500, -1500)

        assertEquals(RectEMU(0, 0, 1, 1), resized.bounds)
        // 좌우/상하 반전 없음 (left < right, top < bottom).
        assertTrue("좌우 반전 없음", resized.bounds.right > resized.bounds.left)
        assertTrue("상하 반전 없음", resized.bounds.bottom > resized.bounds.top)
        assertEquals(1L, resized.bounds.width)
        assertEquals(1L, resized.bounds.height)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A7 — legacy scale≠1 은 첫 resize 시 identity 로 리셋 (UDQ-1=A, 신규-only 수용 latent)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A7 — legacy scale2 이미지 resize 는 scale 을 identity 로 리셋 (bounds 가 크기 SSoT)`() {
        // scale 2 legacy 이미지, 비회전. BOTTOM_RIGHT (100,100) → bounds (0,0,1100,1100), scale→identity.
        val legacy = scaledImage(scale = 2f)
        val resized = imageRebuilder.rebuildResized(legacy, HandlePosition.BOTTOM_RIGHT, 100, 100)

        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(RectEMU(0, 0, 1100, 1100), resized.bounds)
        // 비회전이라 중심-이동 보상 없음 → offset 무변.
        assertEquals(0L, resized.transform.offsetX)
        assertEquals(0L, resized.transform.offsetY)
    }

    @Test
    fun `AC1-A7b — 회전(90°)+legacy scale2 resize 의 회전보정 δ 는 M=R·S(scale≠1) 선형부로 산출`() {
        // scale 2 + rot 90. BOTTOM_RIGHT (200,0) → local (0,-200) → bounds (0,0,1000,800),
        // 중심차 dc=(0,-100). δ = (M−I)·dc, M=R(90)·S(2). δ.x=200 (scale1 이면 100 — 판별) / δ.y≈100.
        val legacy = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(0, 0, 1000, 1000),
            zOrder = 0,
            referenceKey = "media/img-rot-scale.png",
            mimeType = "image/png",
            transform = ElementTransform(rotation = 90f, scaleX = 2f, scaleY = 2f)
        )
        val resized = imageRebuilder.rebuildResized(legacy, HandlePosition.BOTTOM_RIGHT, 200, 0)

        // scale identity 리셋 + 회전 보존.
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(90f, resized.transform.rotation, 1e-4f)
        // δ 가 grab M=R·S(scale 2) 선형부로 산출됨을 offset 리터럴로 봉인 (scale 1 이면 δ.x=100).
        assertEquals("δ.x 는 M=R·S(scale2) 산출 == 200", 200.0, resized.transform.offsetX.toDouble(), 3.0)
        assertEquals("δ.y ≈ 100", 100.0, resized.transform.offsetY.toDouble(), 3.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Fixtures
    // ─────────────────────────────────────────────────────────────────────────

    private fun scaledImage(scale: Float): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(0, 0, 1000, 1000),
        zOrder = 0,
        referenceKey = "media/img-scaled.png",
        mimeType = "image/png",
        transform = ElementTransform(scaleX = scale, scaleY = scale)
    )

    private fun squareImage(): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(0, 0, 1000, 1000),
        zOrder = 0,
        referenceKey = "media/img-test.png",
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )

    init {
        // 픽스처 sanity — 사용 상수의 자명성 확인(테스트 자체 오타 방어, 실행엔 무영향).
        assertTrue(HandlePosition.MIDDLE_RIGHT.deltaXSign == 1)
    }
}
