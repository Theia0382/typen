package com.starpiece.docunote.application.viewmodel.element

import com.starpiece.docunote.BaseTest
import com.starpiece.docunote.domain.document.model.ElementId
import com.starpiece.docunote.domain.document.model.ImageElement
import com.starpiece.docunote.domain.document.model.ShapeElement
import com.starpiece.docunote.domain.image.model.ImageCrop
import com.starpiece.docunote.domain.image.model.ImageStyle
import com.starpiece.docunote.domain.layout.model.ElementTransform
import com.starpiece.docunote.domain.layout.model.HandlePosition
import com.starpiece.docunote.domain.layout.model.PointEMU
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.shape.model.LineDash
import com.starpiece.docunote.domain.shape.model.LineStyle
import com.starpiece.docunote.domain.shape.model.ShapeGeometry
import com.starpiece.docunote.domain.shape.model.ShapeStyle
import com.starpiece.docunote.domain.shape.model.ShapeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [ElementRebuilder] 산술 골든 + 누적 동치 단위 테스트.
 *
 * # 검증 영역
 *
 * - **골든 동치**: rebuilder 출력이 기존 ViewModel 산식 (ShapeViewModel /
 *   ImageViewModel 의 move / resize / rotate) 과 동일 입력에 동일 결과를 산출(산술 이식
 *   무손실). resize 골든 값은 [com.starpiece.docunote.application.viewmodel.ShapeViewModel]
 *   단위 테스트의 BOTTOM_RIGHT delta(100,100) 케이스와 동일.
 * - **자식 필드 보존**: Shape(geometry/style/shapeType) / Image(referenceKey/mimeType/style).
 *   Image style 은 비기본(border 설정) fixture 로 3 변환(move/resize/rotate) 각각 보존을 검증
 *   — 기본값 fixture 만으로는 명시 재생성의 style 누락(기본값 silent reset)이 통과해 버리는
 *   false-green 을 차단.
 * - **누적 동치 (R8 — UX 격상)**: N-프레임 시퀀스 구동 결과 == 동일 총변위 단일 call.
 *   - move / rotate: frame-증분 additive 누적 == 단일 total.
 *   - resize: grab-base total-delta == 단일 total. Image scale 곱산의 frame-증분 누적 drift
 *     가 grab-base total-delta 로 차단됨을 명시 검증(증분 곱산은 drift).
 */
class ElementRebuilderTest : BaseTest() {

    private val shapeRebuilder = ShapeElementRebuilder()
    private val imageRebuilder = ImageElementRebuilder()

    // ========================================
    // Shape — 골든 동치
    // ========================================

    @Test
    fun `Shape rebuildMoved — combine(offset) + 자식 필드 보존`() {
        val shape = squareShape()
        val moved = shapeRebuilder.rebuildMoved(shape, 300, -200)

        assertEquals(ElementTransform(offsetX = 300, offsetY = -200), moved.transform)
        assertEquals(shape.geometry, moved.geometry)
        assertEquals(shape.style, moved.style)
        assertEquals(shape.shapeType, moved.shapeType)
        assertEquals(shape.id, moved.id)
        assertEquals(shape.zOrder, moved.zOrder)
    }

    @Test
    fun `Shape rebuildRotated — combine(rotation)`() {
        val shape = squareShape()
        val rotated = shapeRebuilder.rebuildRotated(shape, 45f)

        assertEquals(ElementTransform(rotation = 45f), rotated.transform)
        assertEquals(shape.geometry, rotated.geometry)
    }

    @Test
    fun `Shape rebuildResized — BOTTOM_RIGHT geometry∕bounds 재산출 골든`() {
        // ShapeViewModelTest Test 7 과 동일 골든.
        val shape = squareShape()
        val resized = shapeRebuilder.rebuildResized(shape, HandlePosition.BOTTOM_RIGHT, 100, 100)

        assertEquals(
            ShapeGeometry(vertices = listOf(PointEMU(0, 0), PointEMU(1100, 1100))),
            resized.geometry
        )
        assertEquals(RectEMU(0, 0, 1100, 1100), resized.bounds)
        assertEquals(shape.transform, resized.transform) // rotation 0 → 보정 없음.
        assertEquals(shape.style, resized.style)
    }

    @Test
    fun `Shape rebuildResized — CROP_ 핸들은 도형 geometry 불변 (D5=A 격리)`() {
        // crop 핸들은 이미지 crop 창 전용 — 도형 리사이즈에 적용되지 않아 geometry/bounds 불변.
        val shape = squareShape()

        val cropped = shapeRebuilder.rebuildResized(shape, HandlePosition.CROP_TOP_LEFT, 100, 100)

        assertEquals(shape.geometry, cropped.geometry)
        assertEquals(shape.bounds, cropped.bounds)
    }

    @Test
    fun `Shape rebuildResized — POLYGON 비율 재배치`() {
        val polygon = trianglePolygon()
        val resized = shapeRebuilder.rebuildResized(polygon, HandlePosition.BOTTOM_RIGHT, 1000, 1000)

        // bounds (0,0,1000,1000) → (0,0,2000,2000). 정점 x2 비율 확대.
        assertEquals(RectEMU(0, 0, 2000, 2000), resized.bounds)
    }

    @Test
    fun `Shape rebuildResized — 회전 element 회전보정 적용`() {
        val rotated = squareShape().let {
            ShapeElement(
                id = it.id, bounds = it.bounds, zOrder = it.zOrder,
                shapeType = it.shapeType, geometry = it.geometry, style = it.style,
                transform = ElementTransform(rotation = 90f)
            )
        }
        val resized = shapeRebuilder.rebuildResized(rotated, HandlePosition.BOTTOM_RIGHT, 100, 100)

        // 회전 90도 → 보정 transform 결합 (offset != 0). rotation 보존.
        assertEquals(90f, resized.transform.rotation)
        assertTrue(
            "회전보정 offset 결합 기대",
            resized.transform.offsetX != 0L || resized.transform.offsetY != 0L
        )
    }

    // ========================================
    // Image — 골든 동치
    // ========================================

    @Test
    fun `Image rebuildMoved — combine(offset) + 자식 필드 보존`() {
        val image = squareImage()
        val moved = imageRebuilder.rebuildMoved(image, 300, -200)

        assertEquals(ElementTransform(offsetX = 300, offsetY = -200), moved.transform)
        assertEquals(image.bounds, moved.bounds)
        assertEquals(image.referenceKey, moved.referenceKey)
        assertEquals(image.mimeType, moved.mimeType)
    }

    @Test
    fun `Image rebuildRotated — combine(rotation)`() {
        val image = squareImage()
        val rotated = imageRebuilder.rebuildRotated(image, 30f)

        assertEquals(ElementTransform(rotation = 30f), rotated.transform)
        assertEquals(image.bounds, rotated.bounds)
    }

    @Test
    fun `Image rebuildResized — corner bounds 재산출 + scale identity`() {
        // 1000x1000 image, BOTTOM_RIGHT, delta (100, 100). 잡은 꼭짓점 bottomRight (1000,1000) 만
        // (1100,1100) 로 이동, 반대편 topLeft (0,0) 고정 → bounds 재산출 (0,0,1100,1100).
        // D1: bounds 가 크기 SSoT 이므로 transform.scale 은 identity 로 유지(scale 미생산).
        val image = squareImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, 100, 100)

        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(RectEMU(0, 0, 1100, 1100), resized.bounds) // bounds 모서리 재산출.
    }

    // ========================================
    // Image — style 보존 (비기본 fixture)
    // ========================================

    @Test
    fun `Image rebuildMoved — 비기본 style 보존`() {
        val image = borderedImage()
        val moved = imageRebuilder.rebuildMoved(image, 300, -200)

        assertEquals(ElementTransform(offsetX = 300, offsetY = -200), moved.transform)
        assertEquals(image.style, moved.style)
    }

    @Test
    fun `Image rebuildResized — 비기본 style 보존 (grabSnapshot 기준)`() {
        val image = borderedImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, 100, 100)

        // D1: bounds 모서리 재산출 + scale identity (bounds 가 크기 SSoT), style 보존.
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(RectEMU(0, 0, 1100, 1100), resized.bounds)
        assertEquals(image.style, resized.style)
    }

    @Test
    fun `Image rebuildRotated — 비기본 style 보존`() {
        val image = borderedImage()
        val rotated = imageRebuilder.rebuildRotated(image, 30f)

        assertEquals(ElementTransform(rotation = 30f), rotated.transform)
        assertEquals(image.style, rotated.style)
    }

    // ========================================
    // 누적 동치 (R8)
    // ========================================

    @Test
    fun `Shape move 누적 동치 — N-프레임 증분 == 단일 total`() {
        val shape = squareShape()

        // N-프레임 frame-증분 (controller 의 move 흐름 모사: 직전 ephemeral 위 증분 누적).
        var ephemeral = shape
        ephemeral = shapeRebuilder.rebuildMoved(ephemeral, 100, 50)
        ephemeral = shapeRebuilder.rebuildMoved(ephemeral, 100, 50)
        ephemeral = shapeRebuilder.rebuildMoved(ephemeral, 100, 50)

        val single = shapeRebuilder.rebuildMoved(shape, 300, 150)

        assertEquals(single.transform, ephemeral.transform)
    }

    @Test
    fun `Shape rotate 누적 동치 — N-프레임 증분 == 단일 total`() {
        val shape = squareShape()

        var ephemeral = shape
        repeat(3) { ephemeral = shapeRebuilder.rebuildRotated(ephemeral, 15f) }

        val single = shapeRebuilder.rebuildRotated(shape, 45f)

        assertEquals(single.transform.rotation, ephemeral.transform.rotation, 1e-4f)
    }

    @Test
    fun `Shape resize 누적 동치 — grab-base total == 단일 total`() {
        val shape = squareShape()

        // controller resize 흐름 모사: 매 프레임 grabSnapshot 에 누적 total 재적용.
        val grabSnapshot = shape
        var ephemeral = shapeRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, 40, 40)
        ephemeral = shapeRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, 100, 100)

        val single = shapeRebuilder.rebuildResized(shape, HandlePosition.BOTTOM_RIGHT, 100, 100)

        assertEquals(single.bounds, ephemeral.bounds)
        assertEquals(single.geometry, ephemeral.geometry)
    }

    @Test
    fun `Image resize 누적 동치 — grab-base total == 단일 total`() {
        val image = squareImage()

        val grabSnapshot = image
        var ephemeral = imageRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, 40, 40)
        ephemeral = imageRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, 100, 100)

        val single = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, 100, 100)

        assertEquals(single.transform.scaleX, ephemeral.transform.scaleX, 1e-4f)
        assertEquals(single.transform.scaleY, ephemeral.transform.scaleY, 1e-4f)
    }

    @Test
    fun `Image resize 곱산 drift — frame-증분 누적은 grab-base total 과 불일치 (R8 근거)`() {
        // 증분 곱산이 drift 함을 명시 — grab-base total-delta 설계 정당성.
        // 단일 total (100,100): scale = 1100/1000 = 1.1.
        val image = squareImage()
        val single = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, 100, 100)

        // frame-증분 곱산 (잘못된 방식): 매 프레임 직전 ephemeral 위 frame-증분 (50,50) 적용.
        // frame1: 1050/1000 = 1.05 곱 → scaleX = 1.05.
        // frame2: 직전 위 (50,50) → 1.05 * (1050/1000) = 1.1025 ≠ 1.1.
        var driftEphemeral = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, 50, 50)
        driftEphemeral = imageRebuilder.rebuildResized(driftEphemeral, HandlePosition.BOTTOM_RIGHT, 50, 50)

        assertEquals(1.1f, single.transform.scaleX, 1e-4f)
        assertEquals(1.1025f, driftEphemeral.transform.scaleX, 1e-4f)
        assertTrue(
            "frame-증분 곱산은 grab-base total 대비 drift",
            kotlin.math.abs(driftEphemeral.transform.scaleX - single.transform.scaleX) > 1e-3f
        )
    }

    // ========================================
    // inverseTransformPoint
    // ========================================

    @Test
    fun `Shape inverseTransformPoint — identity 는 동일 점`() {
        val shape = squareShape()
        assertEquals(
            PointEMU(500, 500),
            shapeRebuilder.inverseTransformPoint(shape, PointEMU(500, 500))
        )
    }

    @Test
    fun `Image inverseTransformPoint — identity 는 동일 점`() {
        val image = squareImage()
        assertEquals(
            PointEMU(500, 500),
            imageRebuilder.inverseTransformPoint(image, PointEMU(500, 500))
        )
    }

    // ========================================
    // inverseTransformPoint — uniform bounds 중심 pivot (가시 crop-window 중심 / mode 무관)
    // ========================================

    @Test
    fun `Image inverseTransformPoint — cropped 이미지는 bounds 중심 pivot (F 중심과 상이)`() {
        // 비-항등 transform(scale 2배) + off-center crop → bounds 중심(가시 crop-window 중심) pivot 이
        // F 중심과 상이해야 어느 pivot 이 적용됐는지 화면점으로 판별할 수 있다(항등/정중앙 crop 은
        // 두 pivot 이 동일해 false-green).
        // bounds = (200,200)-(600,600), 중심 (400,400).
        // crop = (0.2,0.2,0.6,0.6) → cw=ch=0.4. F = uncrop:
        //   fullW = 400/0.4 = 1000, fullH = 1000. fullLeft = 200 - 0.2*1000 = 0, fullTop = 0.
        //   F = (0,0,1000,1000), F 중심 (500,500). → bounds 중심(400,400) ≠ F 중심(500,500).
        val bounds = RectEMU(200, 200, 600, 600)
        val crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f)
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val image = ImageElement(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            referenceKey = "media/img-test.png",
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle(crop = crop)
        )
        val point = PointEMU(700, 700)

        // bounds 중심 pivot(400,400) 직접 적용과 정확 동치.
        // scale 2배, pivot (400,400): invX = (700-400)/2 + 400 = 550. invY = 550.
        val actual = imageRebuilder.inverseTransformPoint(image, point)
        assertEquals(PointEMU(550, 550), actual)
        assertEquals(transform.inverseApplyWithBounds(point, bounds), actual)

        // F 중심 경로와 실제로 상이(bounds 중심 pivot 활성 — false-green 차단).
        assertNotEquals(transform.inverseApply(point, 500, 500), actual)
    }

    @Test
    fun `Image inverseTransformPoint — crop=null 이면 bounds 중심 (비-crop 무회귀)`() {
        // crop==null → F==bounds → pivot 이 bounds 중심으로 환원(비-crop 무회귀).
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val image = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(0, 0, 1000, 1000),
            zOrder = 0,
            referenceKey = "media/img-test.png",
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle.DEFAULT
        )
        val point = PointEMU(700, 700)
        val actual = imageRebuilder.inverseTransformPoint(image, point)
        assertEquals(transform.inverseApplyWithBounds(point, image.bounds), actual)
    }

    @Test
    fun `rotationCenter — bounds 중심`() {
        assertEquals(PointEMU(500, 500), shapeRebuilder.rotationCenter(squareShape()))
        assertEquals(PointEMU(500, 500), imageRebuilder.rotationCenter(squareImage()))
    }

    @Test
    fun `rotationCenter — cropped 이미지는 bounds 중심 + offset (F 중심과 상이)`() {
        // off-center crop 으로 bounds 중심(400,400)이 F 중심(500,500)과 상이. transform.offset(30,-40)
        // 가산 → 가시 중심 (430,360). crop 이미지의 회전 pivot 이 가시 crop-window 중심(bounds 중심)과
        // 정합함을 입증한다(F 중심 500,500 + offset = 530,460 이면 RED — false-green 차단).
        // bounds=(200,200,600,600) 중심(400,400). crop=(0.2,0.2,0.6,0.6) → F=(0,0,1000,1000) 중심(500,500).
        val image = ImageElement(
            id = ElementId.generate(),
            bounds = RectEMU(200, 200, 600, 600),
            zOrder = 0,
            referenceKey = "media/img-test.png",
            mimeType = "image/png",
            transform = ElementTransform(offsetX = 30, offsetY = -40),
            style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
        )
        assertEquals(PointEMU(430, 360), imageRebuilder.rotationCenter(image))
    }

    // ========================================
    // Fixtures
    // ========================================

    private fun squareShape(): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(0, 0, 1000, 1000),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(0, 0), PointEMU(1000, 1000))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    private fun trianglePolygon(): ShapeElement {
        val vertices = listOf(PointEMU(0, 0), PointEMU(1000, 0), PointEMU(500, 1000))
        return ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(0, 0, 1000, 1000),
            zOrder = 0,
            shapeType = ShapeType.POLYGON,
            geometry = ShapeGeometry(vertices = vertices),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
    }

    private fun squareImage(): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(0, 0, 1000, 1000),
        zOrder = 0,
        referenceKey = "media/img-test.png",
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )

    /**
     * 비기본 style(border 설정) fixture — style 보존 검증 전용.
     *
     * [ImageStyle.DEFAULT] 와 내용 상이한 border 를 설정해, 명시 재생성에서 style 인자가
     * 누락(기본값 silent reset)되면 보존 단언이 RED 가 되도록 구성.
     */
    private fun borderedImage(): ImageElement = ImageElement(
        id = ElementId.generate(),
        bounds = RectEMU(0, 0, 1000, 1000),
        zOrder = 0,
        referenceKey = "media/img-test.png",
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY,
        style = ImageStyle(
            border = LineStyle(
                color = 0xFFFF0000.toInt(),
                width = 4.0f,
                dashPattern = LineDash.DASH
            )
        )
    )
}
