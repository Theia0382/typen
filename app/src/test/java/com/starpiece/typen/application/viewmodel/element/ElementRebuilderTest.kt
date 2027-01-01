package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.Pt
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.LineDash
import com.starpiece.typen.document.LineStyle
import com.starpiece.typen.document.ShapeGeometry
import com.starpiece.typen.document.ShapeStyle
import com.starpiece.typen.document.ShapeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage

/**
 * [ElementRebuilder] 산술 골든 + 누적 동치 단위 테스트.
 *
 * # 검증 영역
 *
 * - **골든 동치**: rebuilder 출력이 기존 ViewModel 산식 (ShapeViewModel /
 *   ImageViewModel 의 move / resize) 과 동일 입력에 동일 결과를 산출(산술 이식
 *   무손실). rotate 는 결합이 아니라 값 지정이다 — 준 회전이 그대로 저장 회전이 된다. resize 골든 값은 [com.starpiece.typen.application.viewmodel.ShapeViewModel]
 *   단위 테스트의 BOTTOM_RIGHT delta(100,100) 케이스와 동일.
 * - **자식 필드 보존**: Shape(geometry/style/shapeType) / Image(referenceKey/mimeType/style).
 *   Image style 은 비기본(border 설정) fixture 로 3 변환(move/resize/rotate) 각각 보존을 검증
 *   — 기본값 fixture 만으로는 명시 재생성의 style 누락(기본값 silent reset)이 통과해 버리는
 *   false-green 을 차단.
 * - **누적 동치**: N-프레임 시퀀스 구동 결과 == 동일 총변위 단일 call.
 *   - move: frame-증분 additive 누적 == 단일 total.
 *   - resize: grab-base total-delta == 단일 total. Image resize 는 잡은 정점만 이동해 bounds 모서리를
 *     재산출(반대편 정점 고정)하고 `transform.scale` 을 identity 로 유지하므로(bounds 가 크기 SSoT)
 *     산술이 가법이라 곱산 drift 가 구조적으로 부재하며, grab-base 는 Shape resize 와의 규약 통일 목적.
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
        val moved = shapeRebuilder.rebuildMoved(shape, Emu(300L), Emu(-200L))

        assertEquals(ElementTransform(offsetX = Emu(300), offsetY = Emu(-200)), moved.transform)
        assertEquals(shape.geometry, moved.geometry)
        assertEquals(shape.style, moved.style)
        assertEquals(shape.shapeType, moved.shapeType)
        assertEquals(shape.id, moved.id)
        assertEquals(shape.zOrder, moved.zOrder)
    }

    @Test
    fun `Shape rebuildRotated — 회전을 그 값으로 둔다`() {
        val shape = squareShape()
        val rotated = shapeRebuilder.rebuildRotated(shape, 45f)

        assertEquals(ElementTransform(rotation = 45f), rotated.transform)
        assertEquals(shape.geometry, rotated.geometry)
    }

    @Test
    fun `Shape rebuildResized — BOTTOM_RIGHT geometry∕bounds 재산출 골든`() {
        // BOTTOM_RIGHT (100, 100) 확대 — 맞은편 정점 (0, 0) 고정.
        val shape = squareShape()
        val resized = shapeRebuilder.rebuildResized(shape, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        assertEquals(
            ShapeGeometry(vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1100), Emu(1100)))),
            resized.geometry
        )
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1100)), resized.bounds)
        assertEquals(shape.transform, resized.transform) // rotation 0 → 보정 없음.
        assertEquals(shape.style, resized.style)
    }

    @Test
    fun `Shape rebuildResized — CROP_ 핸들은 도형 geometry 불변 (D5=A 격리)`() {
        // crop 핸들은 이미지 crop rect 전용 — 도형 리사이즈에 적용되지 않아 geometry/bounds 불변.
        val shape = squareShape()

        val cropped = shapeRebuilder.rebuildResized(shape, HandlePosition.CROP_TOP_LEFT, Emu(100L), Emu(100L))

        assertEquals(shape.geometry, cropped.geometry)
        assertEquals(shape.bounds, cropped.bounds)
    }

    @Test
    fun `Shape rebuildResized — POLYGON 비율 재배치`() {
        val polygon = trianglePolygon()
        val resized = shapeRebuilder.rebuildResized(polygon, HandlePosition.BOTTOM_RIGHT, Emu(1000L), Emu(1000L))

        // bounds (0,0,1000,1000) → (0,0,2000,2000). 정점 x2 비율 확대.
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(2000), Emu(2000)), resized.bounds)
    }

    @Test
    fun `Shape rebuildResized — POLYGON 은 맞은편 변을 넘으면 거울상으로 뒤집힌다`() {
        val polygon = trianglePolygon()
        val flipped = shapeRebuilder.rebuildResized(polygon, HandlePosition.BOTTOM_RIGHT, Emu(-1500L), Emu(0L))

        // 오른변 1000 → −500 (폭 −500): x 비율 0 · 1 · 0.5 → 0 · −500 · −250, y 불변.
        assertEquals(
            listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(-500), Emu(0)), PointEMU(Emu(-250), Emu(1000))),
            flipped.geometry.vertices
        )
        assertEquals(RectEMU(Emu(-500), Emu(0), Emu(0), Emu(1000)), flipped.bounds)
    }

    @Test
    fun `Shape rebuildResized — POLYGON 높이가 정확히 0 인 프레임은 한 줄로 납작해진다`() {
        val polygon = trianglePolygon()
        val flat = shapeRebuilder.rebuildResized(polygon, HandlePosition.BOTTOM_RIGHT, Emu(0L), Emu(-1000L))

        // 아랫변 1000 → 0 (높이 0): 정점 y 전부 0. bounds 는 양수 폭·높이 불변식을 위해 1 EMU 로 편다.
        assertEquals(
            listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(0)), PointEMU(Emu(500), Emu(0))),
            flat.geometry.vertices
        )
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1)), flat.bounds)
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
        val resized = shapeRebuilder.rebuildResized(rotated, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        // 회전 90도 → 보정 transform 결합 (offset != 0). rotation 보존.
        assertEquals(90f, resized.transform.rotation)
        assertTrue(
            "회전보정 offset 결합 기대",
            resized.transform.offsetX.value != 0L || resized.transform.offsetY.value != 0L
        )
    }

    // ========================================
    // Image — 골든 동치
    // ========================================

    @Test
    fun `Image rebuildMoved — combine(offset) + 자식 필드 보존`() {
        val image = squareImage()
        val moved = imageRebuilder.rebuildMoved(image, Emu(300L), Emu(-200L))

        assertEquals(ElementTransform(offsetX = Emu(300), offsetY = Emu(-200)), moved.transform)
        assertEquals(image.bounds, moved.bounds)
        assertEquals(image.body.raw, moved.body.raw)
        assertSame(image.body, moved.body)
        assertEquals(image.mimeType, moved.mimeType)
    }

    @Test
    fun `Image rebuildRotated — 회전을 그 값으로 둔다`() {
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
        // 주: 정방+등량 delta 라 corner 종횡비 lock 과 2축 자유의 산출이 (0,0,1100,1100) 로 일치한다
        // — 종횡비 lock semantics 의 판별은 비-정방 fixture 를 쓰는 ImageResizeAnchorGuardTest 소관.
        val image = squareImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1100)), resized.bounds) // bounds 모서리 재산출.
    }

    // ========================================
    // Image — style 보존 (비기본 fixture)
    // ========================================

    @Test
    fun `Image rebuildMoved — 비기본 style 보존`() {
        val image = borderedImage()
        val moved = imageRebuilder.rebuildMoved(image, Emu(300L), Emu(-200L))

        assertEquals(ElementTransform(offsetX = Emu(300), offsetY = Emu(-200)), moved.transform)
        assertEquals(image.style, moved.style)
    }

    @Test
    fun `Image rebuildResized — 비기본 style 보존 (grabSnapshot 기준)`() {
        val image = borderedImage()
        val resized = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        // D1: bounds 모서리 재산출 + scale identity (bounds 가 크기 SSoT), style 보존.
        assertEquals(1f, resized.transform.scaleX, 1e-4f)
        assertEquals(1f, resized.transform.scaleY, 1e-4f)
        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1100)), resized.bounds)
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
        ephemeral = shapeRebuilder.rebuildMoved(ephemeral, Emu(100L), Emu(50L))
        ephemeral = shapeRebuilder.rebuildMoved(ephemeral, Emu(100L), Emu(50L))
        ephemeral = shapeRebuilder.rebuildMoved(ephemeral, Emu(100L), Emu(50L))

        val single = shapeRebuilder.rebuildMoved(shape, Emu(300L), Emu(150L))

        assertEquals(single.transform, ephemeral.transform)
    }

    /**
     * 회전은 결합이 아니라 값 지정이다 — 회전 30 · offset (400, 0) 인 도형에 75 를 주면 75(결합이면 105), offset · scale · bounds ·
     * geometry 는 그대로다.
     */
    @Test
    fun `Shape rebuildRotated — 기존 회전에 더하지 않고 값으로 둔다`() {
        val shape = shapeRebuilder.rebuildRotated(shapeRebuilder.rebuildMoved(squareShape(), Emu(400L), Emu(0L)), 30f)

        val rotated = shapeRebuilder.rebuildRotated(shape, 75f)

        assertEquals(ElementTransform(offsetX = Emu(400), offsetY = Emu(0), rotation = 75f), rotated.transform)
        assertEquals(shape.bounds, rotated.bounds)
        assertEquals(shape.geometry, rotated.geometry)
    }

    @Test
    fun `rotationDegrees · baseAxisDegrees — 저장 회전과 고유 축을 그대로 읽는다`() {
        val image = imageRebuilder.rebuildRotated(squareImage(), 450f)
        val lineGeometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(0), Emu(1000))))
        val line = ShapeElement(
            id = ElementId.generate(),
            bounds = lineGeometry.calculateBounds().ensurePositive(),
            zOrder = 0,
            shapeType = ShapeType.LINE,
            geometry = lineGeometry,
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform(rotation = 12f)
        )

        assertEquals(450f, imageRebuilder.rotationDegrees(image))
        assertEquals(0.0, imageRebuilder.baseAxisDegrees(image), 0.0)
        assertEquals(12f, shapeRebuilder.rotationDegrees(line))
        assertEquals(90.0, shapeRebuilder.baseAxisDegrees(line), 0.0)
    }

    @Test
    fun `Shape resize 누적 동치 — grab-base total == 단일 total`() {
        val shape = squareShape()

        // controller resize 흐름 모사: 매 프레임 grabSnapshot 에 누적 total 재적용.
        val grabSnapshot = shape
        var ephemeral = shapeRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, Emu(40L), Emu(40L))
        ephemeral = shapeRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        val single = shapeRebuilder.rebuildResized(shape, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        assertEquals(single.bounds, ephemeral.bounds)
        assertEquals(single.geometry, ephemeral.geometry)
    }

    @Test
    fun `Image resize 누적 동치 — grab-base total == 단일 total (bounds)`() {
        // D1: resize 는 bounds 를 재산출한다. grab-base total-delta 는 중간 프레임과 무관하게
        // 동일 bounds 를 산출한다(모두 grabSnapshot 기준 total-delta 적용).
        val image = squareImage()

        val grabSnapshot = image
        var ephemeral = imageRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, Emu(40L), Emu(40L))
        ephemeral = imageRebuilder.rebuildResized(grabSnapshot, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        val single = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        assertEquals(single.bounds, ephemeral.bounds)
        assertEquals(1f, ephemeral.transform.scaleX, 1e-4f)
        assertEquals(1f, ephemeral.transform.scaleY, 1e-4f)
    }

    @Test
    fun `Image resize — bounds 재산출은 가법이라 scale 곱산 drift 부재 (identity SSoT)`() {
        // frame-증분 scale 곱산이면 drift 한다(1.05 * 1.05 = 1.1025 ≠ 1.1). 이미지 resize 는 scale 을
        // 생산하지 않고 bounds 를 가법 재산출하므로, frame-증분 체이닝도 grab-base total 과 동일
        // bounds 로 수렴하고 scale 은 항상 identity — 곱산 drift 가 구조적으로 부재한다.
        val image = squareImage()
        val single = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(100L), Emu(100L))

        // frame-증분 체이닝: 직전 ephemeral 위 (50,50) 두 번.
        var chained = imageRebuilder.rebuildResized(image, HandlePosition.BOTTOM_RIGHT, Emu(50L), Emu(50L))
        chained = imageRebuilder.rebuildResized(chained, HandlePosition.BOTTOM_RIGHT, Emu(50L), Emu(50L))

        assertEquals(RectEMU(Emu(0), Emu(0), Emu(1100), Emu(1100)), single.bounds)
        assertEquals(single.bounds, chained.bounds) // 가법 재산출 → drift 없음(곱산과 대비).
        assertEquals(1f, single.transform.scaleX, 1e-4f)
        assertEquals(1f, chained.transform.scaleX, 1e-4f)
    }

    // ========================================
    // inverseTransformPoint
    // ========================================

    @Test
    fun `Shape inverseTransformPoint — identity 는 동일 점`() {
        val shape = squareShape()
        assertEquals(
            PointEMU(Emu(500), Emu(500)),
            shapeRebuilder.inverseTransformPoint(shape, PointEMU(Emu(500), Emu(500)))
        )
    }

    @Test
    fun `Image inverseTransformPoint — identity 는 동일 점`() {
        val image = squareImage()
        assertEquals(
            PointEMU(Emu(500), Emu(500)),
            imageRebuilder.inverseTransformPoint(image, PointEMU(Emu(500), Emu(500)))
        )
    }

    // ========================================
    // inverseTransformPoint — uniform bounds 중심 pivot (crop rect 중심 / mode 무관)
    // ========================================

    @Test
    fun `Image inverseTransformPoint — cropped 이미지는 bounds 중심 pivot (F 중심과 상이)`() {
        // 비-항등 transform(scale 2배) + off-center crop → bounds 중심(crop rect 중심) pivot 이
        // F 중심과 상이해야 어느 pivot 이 적용됐는지 화면점으로 판별할 수 있다(항등/정중앙 crop 은
        // 두 pivot 이 동일해 false-green).
        // bounds = (200,200)-(600,600), 중심 (400,400).
        // crop = (0.2,0.2,0.6,0.6) → cw=ch=0.4. F = source rect:
        //   fullW = 400/0.4 = 1000, fullH = 1000. fullLeft = 200 - 0.2*1000 = 0, fullTop = 0.
        //   F = (0,0,1000,1000), F 중심 (500,500). → bounds 중심(400,400) ≠ F 중심(500,500).
        val bounds = RectEMU(Emu(200), Emu(200), Emu(600), Emu(600))
        val crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f)
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val image = testImage(
            id = ElementId.generate(),
            bounds = bounds,
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle(crop = crop)
        )
        val point = PointEMU(Emu(700), Emu(700))

        // bounds 중심 pivot(400,400) 직접 적용과 정확 동치.
        // scale 2배, pivot (400,400): invX = (700-400)/2 + 400 = 550. invY = 550.
        val actual = imageRebuilder.inverseTransformPoint(image, point)
        assertEquals(PointEMU(Emu(550), Emu(550)), actual)
        assertEquals(transform.inverseApplyWithBounds(point, bounds), actual)

        // F 중심 경로와 실제로 상이(bounds 중심 pivot 활성 — false-green 차단).
        assertNotEquals(transform.inverseApply(point, Emu(500), Emu(500)), actual)
    }

    @Test
    fun `Image inverseTransformPoint — crop=null 이면 bounds 중심 (비-crop 무회귀)`() {
        // crop==null → F==bounds → pivot 이 bounds 중심으로 환원(비-crop 무회귀).
        val transform = ElementTransform(scaleX = 2f, scaleY = 2f)
        val image = testImage(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
            zOrder = 0,
            media = testMedia("media/img-test.png"),
            mimeType = "image/png",
            transform = transform,
            style = ImageStyle.DEFAULT
        )
        val point = PointEMU(Emu(700), Emu(700))
        val actual = imageRebuilder.inverseTransformPoint(image, point)
        assertEquals(transform.inverseApplyWithBounds(point, image.bounds), actual)
    }

    @Test
    fun `rotationCenter — bounds 중심`() {
        assertEquals(PointEMU(Emu(500), Emu(500)), shapeRebuilder.rotationCenter(squareShape()))
        assertEquals(PointEMU(Emu(500), Emu(500)), imageRebuilder.rotationCenter(squareImage()))
    }

    @Test
    fun `rotationCenter — cropped 이미지는 bounds 중심 + offset (F 중심과 상이)`() {
        // off-center crop 으로 bounds 중심(400,400)이 F 중심(500,500)과 상이. transform.offset(30,-40)
        // 가산 → 가시 중심 (430,360). crop 이미지의 회전 pivot 이 crop rect 중심(bounds 중심)과
        // 정합함을 입증한다(F 중심 500,500 + offset = 530,460 이면 RED — false-green 차단).
        // bounds=(200,200,600,600) 중심(400,400). crop=(0.2,0.2,0.6,0.6) → F=(0,0,1000,1000) 중심(500,500).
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

    // ========================================
    // Fixtures
    // ========================================

    private fun squareShape(): ShapeElement = ShapeElement(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
        zOrder = 0,
        shapeType = ShapeType.RECTANGLE,
        geometry = ShapeGeometry(vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(1000)))),
        style = ShapeStyle.DEFAULT,
        transform = ElementTransform.IDENTITY
    )

    private fun trianglePolygon(): ShapeElement {
        val vertices = listOf(PointEMU(Emu(0), Emu(0)), PointEMU(Emu(1000), Emu(0)), PointEMU(Emu(500), Emu(1000)))
        return ShapeElement(
            id = ElementId.generate(),
            bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
            zOrder = 0,
            shapeType = ShapeType.POLYGON,
            geometry = ShapeGeometry(vertices = vertices),
            style = ShapeStyle.DEFAULT,
            transform = ElementTransform.IDENTITY
        )
    }

    private fun squareImage(): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
        zOrder = 0,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY
    )

    /**
     * 비기본 style(border 설정) fixture — style 보존 검증 전용.
     *
     * [ImageStyle.DEFAULT] 와 내용 상이한 border 를 설정해, 명시 재생성에서 style 인자가
     * 누락(기본값 silent reset)되면 보존 단언이 RED 가 되도록 구성.
     */
    private fun borderedImage(): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(0), Emu(0), Emu(1000), Emu(1000)),
        zOrder = 0,
        media = testMedia("media/img-test.png"),
        mimeType = "image/png",
        transform = ElementTransform.IDENTITY,
        style = ImageStyle(
            border = LineStyle(
                color = 0xFFFF0000.toInt(),
                width = Pt(4.0f),
                dashPattern = LineDash.DASH
            )
        )
    )
}
