package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage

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
 * # 판별 계약 (꼭짓점 종횡비 유지)
 *
 * 아래 corner 단언(비-정방 원본 종횡비 유지)은 꼭짓점 분기가 드래그 성장량을 대각선에 투영한
 * 균일 스케일로 종횡비를 유지할 때만 GREEN 이다. 만약 꼭짓점 분기가 잡은 정점을 2축 자유로
 * 이동한다면(비-uniform) 종횡비가 이탈해 RED 가 되므로, 이 비-정방 리터럴이 종횡비 유지
 * semantics 를 판별한다(정방 fixture 는 2축 자유와 종횡비 유지의 산출이 일치해 무-판별).
 * 4개 꼭짓점(TOP_LEFT / TOP_RIGHT / BOTTOM_LEFT / BOTTOM_RIGHT)은 각기 다른 대각 정점을
 * 고정하고 성장 부호가 다르므로 각각을 독립 리터럴로 봉인한다. edge 1축·collapse·legacy-scale
 * 가드는 종횡비 강제와 무관하게 유지된다.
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
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.MIDDLE_RIGHT, Emu(100L), Emu(0L))

        // 반대편(좌변) 고정 + width 1축 재산출 + height 불변 (변=1축, 종횡비 비강제).
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1000)), resized.bounds)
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
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        assertEquals(RectEMU(Emu(0), Emu(0), Emu(2120), Emu(1060)), resized.bounds)
        // 원본 종횡비(W:H = 2:1) 정확 유지: newW·H_orig == newH·W_orig.
        assertEquals(
            "종횡비 2:1 유지",
            0.0,
            (resized.bounds.width * 1000L - resized.bounds.height * 2000L).value.toDouble(),
            0.0
        )
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A2b/A2c/A2d — 나머지 세 꼭짓점: 각 대각 정점 고정 · 원본 종횡비(2:1) 유지 · 성장 방향
    //   (A2 는 BOTTOM_RIGHT 만 봉인 — 세 꼭짓점은 고정 정점과 성장 부호가 각기 달라 별도 리터럴 필요)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A2b — image TOP_LEFT 는 bottomRight 고정·원본 종횡비(2대1) 유지·좌상 성장`() {
        // 비-정방 base (0,0,2000,1000) 종횡비 2:1. TOP_LEFT (-100,-100) → 좌상으로 끌어 성장.
        // 잡은 정점의 폭·높이 성장량 (gw,gh) = (-Δx,-Δy) = (100,100).
        // s = 1 + (100·2000 + 100·1000)/(2000²+1000²) = 1 + 300000/5000000 = 1.06.
        // 고정 = bottomRight (2000,1000). newLeft = 2000 − 2000·1.06 = −120, newTop = 1000 − 1000·1.06 = −60.
        // → bounds (−120,−60,2000,1000), 폭 2120 / 높이 1060 → 종횡비 2:1 유지.
        val image = rectImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.TOP_LEFT, Emu(-100L), Emu(-100L))

        assertEquals(RectEMU(Emu(-120), Emu(-60), Emu(2000), Emu(1000)), resized.bounds)
        // 고정 대각 정점 = bottomRight 좌표 불변.
        assertEquals("bottomRight.x 고정", Emu(2000L), resized.bounds.right)
        assertEquals("bottomRight.y 고정", Emu(1000L), resized.bounds.bottom)
        // 종횡비 2:1 유지 + 성장(폭·높이 증가).
        assertEquals("종횡비 2:1 유지", 0.0, (resized.bounds.width * 1000L - resized.bounds.height * 2000L).value.toDouble(), 0.0)
        assertTrue("폭 성장", resized.bounds.width > Emu(2000L))
        assertTrue("높이 성장", resized.bounds.height > Emu(1000L))
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    @Test
    fun `AC1-A2c — image TOP_RIGHT 는 bottomLeft 고정·원본 종횡비(2대1) 유지·우상 성장`() {
        // 비-정방 base (0,0,2000,1000) 종횡비 2:1. TOP_RIGHT (100,-100) → 우상으로 끌어 성장.
        // (gw,gh) = (Δx,-Δy) = (100,100). s = 1.06.
        // 고정 = bottomLeft (0,1000). newRight = 0 + 2000·1.06 = 2120, newTop = 1000 − 1000·1.06 = −60.
        // → bounds (0,−60,2120,1000), 폭 2120 / 높이 1060 → 종횡비 2:1 유지.
        val image = rectImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.TOP_RIGHT, Emu(100L), Emu(-100L))

        assertEquals(RectEMU(Emu(0), Emu(-60), Emu(2120), Emu(1000)), resized.bounds)
        // 고정 대각 정점 = bottomLeft 좌표 불변.
        assertEquals("bottomLeft.x 고정", Emu(0L), resized.bounds.left)
        assertEquals("bottomLeft.y 고정", Emu(1000L), resized.bounds.bottom)
        assertEquals("종횡비 2:1 유지", 0.0, (resized.bounds.width * 1000L - resized.bounds.height * 2000L).value.toDouble(), 0.0)
        assertTrue("폭 성장", resized.bounds.width > Emu(2000L))
        assertTrue("높이 성장", resized.bounds.height > Emu(1000L))
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    @Test
    fun `AC1-A2d — image BOTTOM_LEFT 는 topRight 고정·원본 종횡비(2대1) 유지·좌하 성장`() {
        // 비-정방 base (0,0,2000,1000) 종횡비 2:1. BOTTOM_LEFT (-100,100) → 좌하로 끌어 성장.
        // (gw,gh) = (-Δx,Δy) = (100,100). s = 1.06.
        // 고정 = topRight (2000,0). newLeft = 2000 − 2000·1.06 = −120, newBottom = 0 + 1000·1.06 = 1060.
        // → bounds (−120,0,2000,1060), 폭 2120 / 높이 1060 → 종횡비 2:1 유지.
        val image = rectImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_LEFT, Emu(-100L), Emu(100L))

        assertEquals(RectEMU(Emu(-120), Emu(0), Emu(2000), Emu(1060)), resized.bounds)
        // 고정 대각 정점 = topRight 좌표 불변.
        assertEquals("topRight.x 고정", Emu(2000L), resized.bounds.right)
        assertEquals("topRight.y 고정", Emu(0L), resized.bounds.top)
        assertEquals("종횡비 2:1 유지", 0.0, (resized.bounds.width * 1000L - resized.bounds.height * 2000L).value.toDouble(), 0.0)
        assertTrue("폭 성장", resized.bounds.width > Emu(2000L))
        assertTrue("높이 성장", resized.bounds.height > Emu(1000L))
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A2e — image↔shape corner 대조: 동일 비-정방 delta 에서 image=종횡비 lock, shape=2축 자유
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A2e — 동일 비-정방 BOTTOM_RIGHT delta 에서 image 는 종횡비 lock, shape 는 2축 자유`() {
        // AC1: 종횡비 lock 은 이미지 전용 UX 다. 동일 비-정방(2:1) 원본 + 동일 delta (100,100) 에서
        // image 는 대각선 투영 균일 스케일로 2:1 을 유지하고(2120×1060), shape 는 정점 2축 자유
        // 이동으로 2:1 을 이탈한다(2100×1100). 이 대비를 봉인해 shape 자유-리사이즈 비회귀를 방어한다.
        val image = rectImage()
        val imageResized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        val shape = rectShape()
        val shapeResized = shapeRebuilder.rebuildResized(shape, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        // image: 종횡비 2:1 유지(균일 스케일).
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(2120), Emu(1060)), imageResized.bounds)
        assertEquals("image 종횡비 2:1 유지", 0.0, (imageResized.bounds.width * 1000L - imageResized.bounds.height * 2000L).value.toDouble(), 0.0)

        // shape: 2축 자유(종횡비 이탈).
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(2100), Emu(1100)), shapeResized.bounds)
        assertTrue(
            "shape 종횡비 이탈(2:1 미강제)",
            (shapeResized.bounds.width * 1000L - shapeResized.bounds.height * 2000L) != Emu.ZERO
        )
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A3/AC2 — 회전 이미지(θ=30°) corner: 반대편 정점 화면 좌표 불변 + 원본 종횡비(2:1) 유지
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A3 — 회전(30°) image BOTTOM_RIGHT resize 후 반대편 정점 화면 불변 + 원본 종횡비(2대1) 유지`() {
        // 비-정방 회전 base (0,0,2000,1000) 종횡비 2:1, θ=30°. corner 드래그의 종횡비 유지는
        // 이미지 로컬(비회전) 좌표계에서 성립해야 한다(사용자가 인지하는 이미지 비율).
        val base = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0), Emu(0), Emu(2000), Emu(1000)),
            zOrder = 0,
            media = testMedia("media/img-rot.png"),
            mimeType = "image/png",
            transform = ElementTransform(rotation = 30f)
        )
        val resized = imageRebuilder.rebuildResized(base, HandlePosition.BOTTOM_RIGHT, Emu(200L), Emu(120L))

        // (AC2) 잡은 핸들(BOTTOM_RIGHT)의 반대편 정점 = 로컬 topLeft 의 화면 좌표 불변.
        val anchor = PointEMU(base.bounds.left, base.bounds.top)
        val screenBefore = base.transform.apply(anchor, base.bounds.centerX, base.bounds.centerY)
        val screenAfter = resized.transform.apply(anchor, resized.bounds.centerX, resized.bounds.centerY)
        assertEquals("anchor 화면 X 불변", screenBefore.x.value.toDouble(), screenAfter.x.value.toDouble(), 2.0)
        assertEquals("anchor 화면 Y 불변", screenBefore.y.value.toDouble(), screenAfter.y.value.toDouble(), 2.0)

        // (AC2) 원본 종횡비(2:1) 로컬 유지 — 2축 자유였다면 회전 로컬 delta 로 비율이 이탈한다.
        val ratio = resized.bounds.width.value.toDouble() / resized.bounds.height.value.toDouble()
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
    fun `AC1-A4 — 회전(90°) Shape BOTTOM_RIGHT resize 후 반대편 정점 화면 좌표 불변 (회전 이미지 resize 가 정합할 오라클)`() {
        val base = ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
            zOrder = 0,
            shapeType = ShapeType.RECTANGLE,
            geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(1000)))),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(rotation = 90f)
        )
        val resized = shapeRebuilder.rebuildResized(base, HandlePosition.BOTTOM_RIGHT, Emu(200L), Emu(120L))

        val anchor = PointEMU(Emu(0), Emu(0)) // topLeft — BOTTOM_RIGHT 의 반대편 정점.
        val beforeBounds = base.geometry.calculateBounds()
        val afterBounds = resized.geometry.calculateBounds()
        val screenBefore = base.transform.apply(anchor, beforeBounds.centerX, beforeBounds.centerY)
        val screenAfter = resized.transform.apply(anchor, afterBounds.centerX, afterBounds.centerY)

        assertEquals("shape anchor 화면 X 불변", screenBefore.x.value.toDouble(), screenAfter.x.value.toDouble(), 2.0)
        assertEquals("shape anchor 화면 Y 불변", screenBefore.y.value.toDouble(), screenAfter.y.value.toDouble(), 2.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A5 — 종횡비 비강제: 변 핸들이 직교 축을 밀지 않음 (edge 는 정확히 1축)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A5 — image BOTTOM_CENTER 는 height 1축만 재산출 (width 불변, 종횡비 비강제)`() {
        // base (0,0,1000,1000). BOTTOM_CENTER +200(y) → (0,0,1000,1200) — height 만 변경.
        val image = squareImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_CENTER, Emu(0L), Emu(200L))

        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1200)), resized.bounds)
        // width 불변(종횡비 비강제 — uniform scale 이면 width 도 변함).
        assertEquals(Emu(1000L), resized.bounds.width)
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
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(-1500L), Emu(-1500L))

        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1), Emu(1)), resized.bounds)
        // 좌우/상하 반전 없음 (left < right, top < bottom).
        assertTrue("좌우 반전 없음", resized.bounds.right > resized.bounds.left)
        assertTrue("상하 반전 없음", resized.bounds.bottom > resized.bounds.top)
        assertEquals(Emu(1L), resized.bounds.width)
        assertEquals(Emu(1L), resized.bounds.height)
    }

    // aspectScale 의 `denom == 0.0 -> 1.0` 방어분기(퇴화 zero-size bounds)는 [ImageElement] 가
    // 도메인 불변식(양수 bounds)으로 zero-size 구성을 거부하므로 도메인 레벨에서 도달 불가능하다
    // — YAGNI 로 가드를 두지 않는다(구성 불가능한 상태에 대한 방어 코드).

    // ─────────────────────────────────────────────────────────────────────────
    // AC1-A7 — legacy scale≠1 은 첫 resize 시 identity 로 리셋 (UDQ-1=A, 신규-only 수용 latent)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC1-A7 — legacy scale2 이미지 resize 는 scale 을 identity 로 리셋 (bounds 가 크기 SSoT)`() {
        // scale 2 legacy 이미지, 비회전. BOTTOM_RIGHT (100,100) → bounds (0,0,1100,1100), scale→identity.
        val legacy = scaledImage(scale = 2f)
        val resized = imageRebuilder.rebuildResized(legacy, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1100)), resized.bounds)
        // 비회전이라 중심-이동 보상 없음 → offset 무변.
        assertEquals(0L, resized.transform.offsetX.value)
        assertEquals(0L, resized.transform.offsetY.value)
    }

    @Test
    fun `AC1-A7b — 회전(90°)+legacy scale2 corner 회전보정 δ 는 M=R·S(scale≠1) 선형부로 산출`() {
        // scale 2 + rot 90 (정방 base). BOTTOM_RIGHT (200,0) → local (0,-200).
        // 종횡비 유지 corner: s = 1 + (0·1000 + (-200)·1000)/(1000²+1000²) = 1 − 0.1 = 0.9
        //   → 새 폭/높이 = 900/900 → bounds (0,0,900,900), 중심차 dc = (450−500, 450−500) = (−50,−50).
        // δ = (M−I)·dc, M=R(90)·S(2)=[0,−2;2,0], M−I=[−1,−2;2,−1] → δ=(150,−50).
        // (scale 1 이면 M=R(90)=[0,−1;1,0], M−I=[−1,−1;1,−1] → δ=(100,0) — δ.x·δ.y 양측이 scale 판별.)
        val legacy = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
            zOrder = 0,
            media = testMedia("media/img-rot-scale.png"),
            mimeType = "image/png",
            transform = ElementTransform(rotation = 90f, scaleX = 2f, scaleY = 2f)
        )
        val resized = imageRebuilder.rebuildResized(legacy, HandlePosition.BOTTOM_RIGHT, Emu(200L), Emu(0L))

        // 종횡비 유지 bounds (정방 유지).
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(900), Emu(900)), resized.bounds)
        // scale identity 리셋 + 회전 보존.
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(90f, resized.transform.rotation, 1e-4f)
        // δ 가 grab M=R·S(scale 2) 선형부로 산출됨을 offset 리터럴로 봉인 (scale 1 이면 δ=(100,−100)).
        assertEquals("δ.x 는 M=R·S(scale2) 산출 == 150", 150.0, resized.transform.offsetX.value.toDouble(), 3.0)
        assertEquals("δ.y == −50", -50.0, resized.transform.offsetY.value.toDouble(), 3.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Fixtures
    // ─────────────────────────────────────────────────────────────────────────

    private fun scaledImage(scale: Float): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
        zOrder = 0,
        media = testMedia("media/img-scaled.png"),
        mimeType = "image/png",
        transform = ElementTransform(scaleX = scale, scaleY = scale)
    )

    private fun squareImage(): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
        zOrder = 0,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )

    /** 비-정방(2:1) 이미지 — 꼭짓점 종횡비 유지 판별용(정방이면 종횡비 유지/2축자유가 구분 안 됨). */
    private fun rectImage(): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0), Emu(0), Emu(2000), Emu(1000)),
        zOrder = 0,
        media = testMedia("media/img-rect.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )

    /** 비-정방(2:1) 사각 도형 — image 종횡비 lock ↔ shape 2축 자유 corner 대조용. */
    private fun rectShape(): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0), Emu(0), Emu(2000), Emu(1000)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(2000), Emu(1000)))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    init {
        // 픽스처 sanity — 사용 상수의 자명성 확인(테스트 자체 오타 방어, 실행엔 무영향).
        assertTrue(HandlePosition.MIDDLE_RIGHT.deltaXSign == 1)
    }
}
