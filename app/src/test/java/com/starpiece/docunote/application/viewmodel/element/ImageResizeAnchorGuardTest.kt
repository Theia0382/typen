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
 * 이미지 resize anchor 가드 (AC1) — 이미지 리사이즈가 **반대편 고정 · 변=1축 · 꼭짓점=종횡비 유지**
 * 로 bounds 를 재산출하고 `transform.scale` 을 identity 로 유지하는지, 회전 이미지는 잡은 반대편
 * 정점의 **화면 좌표가 불변**인지를 실 [ElementTransform.apply] 로 측정한다.
 *
 * # 목표 semantics
 *
 * 이미지 resize 는 잡은 핸들 정점만 이동시켜 **bounds-모서리를 재산출**하고(반대편 정점 고정)
 * `transform.scale` 을 identity 로 유지한다(bounds 가 크기 SSoT):
 * - **변 중점 핸들(edge)**: 해당 1축만 이동(반대 변 고정), 직교 축 불변 → 종횡비 비강제.
 * - **꼭짓점 핸들(corner)**: 원본 bounds 종횡비(W:H) 유지 — 드래그 성장량을 대각선에 투영한
 *   균일 스케일 `s = 1 + (gw·W + gh·H)/(W²+H²)` 로 새 폭/높이 `W·s / H·s` 를 재구성하고
 *   대각 정점을 고정한다(표준 이미지 편집 UX).
 * - 산출 `transform.scale == identity`.
 * - 회전 이미지: 화면 delta 를 로컬 역회전 후 정점 이동 + 회전 element 중심-이동 보정
 *   `(M−I)·dc` → 잡은 반대편 정점의 **화면 좌표 불변**.
 *
 * # pre-fix RED 계약 (꼭짓점 종횡비 유지)
 *
 * 개정 전 `calculateResizedBounds` 의 꼭짓점 분기는 잡은 정점을 2축 자유로 이동해 종횡비를
 * 강제하지 않으므로(비-uniform), 아래 corner 단언(비-정방 원본 종횡비 유지)이 RED 다. 꼭짓점
 * 분기를 대각선 투영 균일 스케일로 전환하면 GREEN. edge 1축·collapse·legacy-scale 가드는
 * 비회귀 유지다.
 *
 * # 회전 Shape 반대편-정점 화면 불변 (양성대조·오라클)
 *
 * Shape `rebuildResized` 는 bounds 재산출 + `(R−I)·dc` 회전보정을 수행하므로 회전 Shape 의
 * 반대편-정점 화면 좌표 불변은 **GREEN**이다 — 회전 좌표계 보정의 참조 오라클로 함께 봉인한다.
 * (도형 꼭짓점은 벡터 자유 리사이즈가 표준이라 종횡비를 강제하지 않으며, 이미지 전용 UX 다.)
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
    // AC1-A2 — 꼭짓점 핸들(corner): 대각 정점 고정 · 원본 종횡비(2:1) 유지 · scale identity
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A2 — image BOTTOM_RIGHT 는 topLeft 고정·원본 종횡비(2대1) 유지·scale identity`() {
        // 비-정방 base (0,0,2000,1000) 종횡비 2:1. BOTTOM_RIGHT (100,100).
        // 대각선 투영: s = 1 + (100·2000 + 100·1000)/(2000² + 1000²) = 1 + 300000/5000000 = 1.06.
        // 새 폭/높이 = 2000·1.06 / 1000·1.06 = 2120 / 1060 → bounds (0,0,2120,1060), 종횡비 2:1 유지.
        // (2축 자유였다면 (0,0,2100,1100) 로 종횡비가 2:1 에서 이탈 — 이 리터럴이 판별.)
        val image = rectImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, 100, 100)

        assertEquals(RectEMU(0, 0, 2120, 1060), resized.bounds)
        // 원본 종횡비(W:H = 2:1) 정확 유지: newW·H_orig == newH·W_orig.
        assertEquals(
            "종횡비 2:1 유지",
            0.0,
            (resized.bounds.width * 1000L - resized.bounds.height * 2000L).toDouble(),
            0.0
        )
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A3/AC2 — 회전 이미지(θ=30°) corner: 반대편 정점 화면 좌표 불변 + 원본 종횡비(2:1) 유지
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A3 — 회전(30°) image BOTTOM_RIGHT resize 후 반대편 정점 화면 불변 + 원본 종횡비(2대1) 유지`() {
        // 비-정방 회전 base (0,0,2000,1000) 종횡비 2:1, θ=30°. corner 드래그의 종횡비 유지는
        // 이미지 로컬(비회전) 좌표계에서 성립해야 한다(사용자가 인지하는 이미지 비율).
        val base = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(0, 0, 2000, 1000),
            zOrder = 0,
            referenceKey = "media/img-rot.png",
            mimeType = "image/png",
            transform = ElementTransform(rotation = 30f)
        )
        val resized = imageRebuilder.rebuildResized(base, HandlePosition.BOTTOM_RIGHT, 200, 120)

        // (AC2) 잡은 핸들(BOTTOM_RIGHT)의 반대편 정점 = 로컬 topLeft 의 화면 좌표 불변.
        val anchor = PointEMU(base.bounds.left, base.bounds.top)
        val screenBefore = base.transform.apply(anchor, base.bounds.centerX, base.bounds.centerY)
        val screenAfter = resized.transform.apply(anchor, resized.bounds.centerX, resized.bounds.centerY)
        assertEquals("anchor 화면 X 불변", screenBefore.x.toDouble(), screenAfter.x.toDouble(), 2.0)
        assertEquals("anchor 화면 Y 불변", screenBefore.y.toDouble(), screenAfter.y.toDouble(), 2.0)

        // (AC2) 원본 종횡비(2:1) 로컬 유지 — 2축 자유였다면 회전 로컬 delta 로 비율이 이탈한다.
        val ratio = resized.bounds.width.toDouble() / resized.bounds.height.toDouble()
        assertEquals("로컬 종횡비 2:1 유지", 2.0, ratio, 0.01)

        // scale identity + 회전 보존.
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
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
    fun `AC1-A7b — 회전(90°)+legacy scale2 corner 회전보정 δ 는 M=R·S(scale≠1) 선형부로 산출`() {
        // scale 2 + rot 90 (정방 base). BOTTOM_RIGHT (200,0) → local (0,-200).
        // 종횡비 유지 corner: s = 1 + (0·1000 + (-200)·1000)/(1000²+1000²) = 1 − 0.1 = 0.9
        //   → 새 폭/높이 = 900/900 → bounds (0,0,900,900), 중심차 dc = (450−500, 450−500) = (−50,−50).
        // δ = (M−I)·dc, M=R(90)·S(2)=[0,−2;2,0], M−I=[−1,−2;2,−1] → δ=(150,−50).
        // (scale 1 이면 M=R(90), δ=(100,−100) — scale 판별 리터럴.)
        val legacy = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(0, 0, 1000, 1000),
            zOrder = 0,
            referenceKey = "media/img-rot-scale.png",
            mimeType = "image/png",
            transform = ElementTransform(rotation = 90f, scaleX = 2f, scaleY = 2f)
        )
        val resized = imageRebuilder.rebuildResized(legacy, HandlePosition.BOTTOM_RIGHT, 200, 0)

        // 종횡비 유지 bounds (정방 유지).
        assertEquals(RectEMU(0, 0, 900, 900), resized.bounds)
        // scale identity 리셋 + 회전 보존.
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(90f, resized.transform.rotation, 1e-4f)
        // δ 가 grab M=R·S(scale 2) 선형부로 산출됨을 offset 리터럴로 봉인 (scale 1 이면 δ=(100,−100)).
        assertEquals("δ.x 는 M=R·S(scale2) 산출 == 150", 150.0, resized.transform.offsetX.toDouble(), 3.0)
        assertEquals("δ.y == −50", -50.0, resized.transform.offsetY.toDouble(), 3.0)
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

    /** 비-정방(2:1) 이미지 — 꼭짓점 종횡비 유지 판별용(정방이면 종횡비 유지/2축자유가 구분 안 됨). */
    private fun rectImage(): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(0, 0, 2000, 1000),
        zOrder = 0,
        referenceKey = "media/img-rect.png",
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )

    init {
        // 픽스처 sanity — 사용 상수의 자명성 확인(테스트 자체 오타 방어, 실행엔 무영향).
        assertTrue(HandlePosition.MIDDLE_RIGHT.deltaXSign == 1)
    }
}
