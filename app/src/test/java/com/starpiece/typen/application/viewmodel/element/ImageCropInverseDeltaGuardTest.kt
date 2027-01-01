package com.starpiece.typen.application.viewmodel.element

import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.ImageCrop
import com.starpiece.typen.document.ImageStyle
import com.starpiece.typen.document.ElementTransform
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import io.mockk.every
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import com.starpiece.typen.document.model.domain.testing.testMedia
import com.starpiece.typen.document.model.domain.testing.testImage
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry

/**
 * crop delta 역변환 재발방지 가드 (AC3 / AC4) — resize 후 crop(scale≠1) 및 rotate 후 crop(θ≠0)
 * 에서 화면 delta 가 `S⁻¹`(de-scale) · `R⁻¹`(de-rotate) 로 로컬 공간에 진입함을 실 역변환으로 측정한다.
 *
 * # 두 층위
 *
 * 1. **역변환 차분 lemma 양성대조(현행 GREEN)** — `AC3-lemma` / `AC4-lemma`. crop delta 의 근간인 «두 hit
 *    점 `inverseTransformPoint` 차분 == `S⁻¹R⁻¹(cur−grab)`» 를 봉인한다. 두 점 차분에서 offset·pivot
 *    병진이 상쇄되어 선형부 `S⁻¹R⁻¹` 만 남으므로, pivot(`bounds.center`) 규약과 무관하게 성립한다.
 *    회귀 시 RED.
 *
 * 2. **controller.crop 두 점 시그니처 de-scale/de-rotate 가드** — `AC3` / `AC4`. 두 점 시그니처
 *    `crop(handle, grab, cur)` 가 내부에서 두 점을 각각 역변환·차분해 `adjustCropRect` 에
 *    de-scale/de-rotate 된 로컬 delta 를 넘기는지, 결과 crop rect(`bounds`)로 검증한다. crop 내부가
 *    raw 화면 delta `cur−grab` 를 그대로 넘기면 `S⁻¹R⁻¹` 미적용이라 crop rect 가 과/오이동해 RED,
 *    두 점 각각 `inverseTransformPoint` 차분이면 GREEN — 동일 가드로 raw→inverse 전환을 관측한다.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ImageCropInverseDeltaGuardTest : BaseTest() {

    private val imageRebuilder = ImageElementRebuilder()

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var documentFlow: MutableStateFlow<Document>
    private val pageId: PageId = PageId.generate()

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        editorViewModel = mockk(relaxed = true)
        documentFlow = MutableStateFlow(documentWithOverlays(emptyList()))
        every { editorViewModel.document } returns documentFlow.asStateFlow()
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC3 lemma — scale≠1: 두 hit 점 inverseTransformPoint 차분 == S⁻¹(cur−grab)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC3-lemma — scale2 이미지에서 두 점 역변환 차분은 S 역(de-scale) 화면 delta`() {
        // scale 2배. 화면 두 점 grab(700,700) cur(900,800), Δscreen=(200,100).
        // 두 점 각각 역변환 후 차분 → offset·pivot 병진 상쇄 → S⁻¹Δ = (200,100)/2 = (100,50).
        val image = croppedScaled(scale = 2f)
        val grab = PointEMU(Emu(700), Emu(700))
        val cur = PointEMU(Emu(900), Emu(800))

        val localGrab = imageRebuilder.inverseTransformPoint(image, grab)
        val localCur = imageRebuilder.inverseTransformPoint(image, cur)
        val localDelta = PointEMU(localCur.x - localGrab.x, localCur.y - localGrab.y)

        assertEquals("de-scale X", 100.0, localDelta.x.value.toDouble(), 1.0)
        assertEquals("de-scale Y", 50.0, localDelta.y.value.toDouble(), 1.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC4 lemma — θ≠0: 두 hit 점 inverseTransformPoint 차분 == R⁻¹(cur−grab)
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC4-lemma — 회전(90°) 이미지에서 두 점 역변환 차분은 R 역(de-rotate) 화면 delta`() {
        // rotation 90°. inverseApply 의 회전 역행렬 R(-90): (dx,dy) → (dx·cos(-90) - dy·sin(-90),
        //   dx·sin(-90) + dy·cos(-90)) = (dy, -dx). Δscreen=(200,100) → R⁻¹Δ = (100,-200).
        val image = croppedRotated(rotationDeg = 90f)
        val grab = PointEMU(Emu(700), Emu(700))
        val cur = PointEMU(Emu(900), Emu(800)) // Δscreen=(200,100)

        val localGrab = imageRebuilder.inverseTransformPoint(image, grab)
        val localCur = imageRebuilder.inverseTransformPoint(image, cur)
        val localDelta = PointEMU(localCur.x - localGrab.x, localCur.y - localGrab.y)

        assertEquals("de-rotate X (== Δy)", 100.0, localDelta.x.value.toDouble(), 1.0)
        assertEquals("de-rotate Y (== −Δx)", -200.0, localDelta.y.value.toDouble(), 1.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC3 — resize(scale2) 후 crop: controller.crop 이 S⁻¹ de-scale 된 로컬 delta 로 crop rect 조정
    //   raw delta(200,100)  → newRect 우/하 (800,700) 2배 과이동 → RED
    //   S⁻¹ 차분(100,50)     → newRect 우/하 (700,650)          → GREEN
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC3 — resize(scale2) 후 crop 은 S 역 de-scale 된 로컬 delta 로 crop rect 를 조정`() = runTest {
        val image = croppedScaled(scale = 2f)
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        // 화면 두 점 grab(700,700) cur(900,800), Δscreen=(200,100). CROP_BOTTOM_RIGHT.
        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(700), Emu(700)), PointEMU(Emu(900), Emu(800)))

        // base crop rect 우/하 경계 = (600,600). 목표 로컬 delta S⁻¹Δ=(100,50) → (700,650).
        val bounds = controller.selectedElement.value!!.bounds
        assertEquals("de-scale right (600 + S⁻¹Δx=100)", 700.0, bounds.right.value.toDouble(), 2.0)
        assertEquals("de-scale bottom (600 + S⁻¹Δy=50)", 650.0, bounds.bottom.value.toDouble(), 2.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC4 — rotate(90°) 후 crop: controller.crop 이 R⁻¹ de-rotate 된 로컬 delta 로 crop rect 조정
    //   raw delta(200,100)   → newRect 우/하 (800,700) 회전 미역보정 → RED
    //   R⁻¹ 차분(100,-200)    → newRect 우/하 (700,400)             → GREEN
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC4 — rotate(90°) 후 crop 은 R 역 de-rotate 된 로컬 delta 로 crop rect 를 조정`() = runTest {
        val image = croppedRotated(rotationDeg = 90f)
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(700), Emu(700)), PointEMU(Emu(900), Emu(800)))

        // base crop rect 우/하 경계 = (600,600). 목표 로컬 delta R⁻¹Δ=(100,-200) → (700,400).
        val bounds = controller.selectedElement.value!!.bounds
        assertEquals("de-rotate right (600 + R⁻¹Δx=100)", 700.0, bounds.right.value.toDouble(), 2.0)
        assertEquals("de-rotate bottom (600 + R⁻¹Δy=-200)", 400.0, bounds.bottom.value.toDouble(), 2.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC34 lemma — scale2 AND θ90 결합: 두 점 역변환 차분 == S⁻¹R⁻¹(cur−grab) (동시 정합)
    //   inverseApply 는 R(−θ) 후 S⁻¹ 순. Δscreen=(200,100) → R⁻¹Δ=(100,−200) → S⁻¹=(50,−100).
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC34-lemma — scale2+회전(90°) 결합 이미지에서 두 점 역변환 차분은 S 역·R 역 동시 적용`() {
        val image = croppedScaledRotated(scale = 2f, rotationDeg = 90f)
        val grab = PointEMU(Emu(700), Emu(700))
        val cur = PointEMU(Emu(900), Emu(800)) // Δscreen=(200,100)

        val localGrab = imageRebuilder.inverseTransformPoint(image, grab)
        val localCur = imageRebuilder.inverseTransformPoint(image, cur)
        val localDelta = PointEMU(localCur.x - localGrab.x, localCur.y - localGrab.y)

        // S⁻¹R⁻¹Δ = S⁻¹(R⁻¹(200,100)) = S⁻¹(100,−200) = (50,−100).
        assertEquals("de-scale·de-rotate X", 50.0, localDelta.x.value.toDouble(), 2.0)
        assertEquals("de-scale·de-rotate Y", -100.0, localDelta.y.value.toDouble(), 2.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // AC34 — resize(scale2) 후 rotate(90°) 후 crop: controller.crop 이 S⁻¹R⁻¹ 로컬 delta 로 조정
    //   base crop rect 우/하 = (600,600). S⁻¹R⁻¹Δ=(50,−100) → newRect 우/하 (650,500).
    // ─────────────────────────────────────────────────────────────────────────

    @Test
    fun `AC34 — scale2+회전(90°) 후 crop 은 S 역·R 역 동시 적용된 로컬 delta 로 crop rect 를 조정`() = runTest {
        val image = croppedScaledRotated(scale = 2f, rotationDeg = 90f)
        documentFlow.value = documentWithOverlays(listOf(image))
        val controller = newController(backgroundScope)
        controller.select(image.id)
        controller.enterCropMode()
        controller.beginTransform()

        controller.crop(HandlePosition.CROP_BOTTOM_RIGHT, PointEMU(Emu(700), Emu(700)), PointEMU(Emu(900), Emu(800)))

        val bounds = controller.selectedElement.value!!.bounds
        assertEquals("de-scale·de-rotate right (600 + 50)", 650.0, bounds.right.value.toDouble(), 2.0)
        assertEquals("de-scale·de-rotate bottom (600 − 100)", 500.0, bounds.bottom.value.toDouble(), 2.0)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Fixtures — off-center crop 이라 pivot 규약(F/bounds)에 따라 절대 역변환값은 다르나,
    //   두 점 차분은 pivot 무관 동일(§4.3). bounds=(200,200,600,600), crop=(0.2,0.2,0.6,0.6)
    //   → source rect F=(0,0,1000,1000).
    // ─────────────────────────────────────────────────────────────────────────

    private fun croppedScaled(scale: Float): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(200), Emu(200), Emu(600), Emu(600)),
        zOrder = 0,
        media = testMedia("media/img-scaled.png"),
        mimeType = "image/png",
        transform = ElementTransform(scaleX = scale, scaleY = scale),
        style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
    )

    private fun croppedRotated(rotationDeg: Float): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(200), Emu(200), Emu(600), Emu(600)),
        zOrder = 0,
        media = testMedia("media/img-rot.png"),
        mimeType = "image/png",
        transform = ElementTransform(rotation = rotationDeg),
        style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
    )

    private fun croppedScaledRotated(scale: Float, rotationDeg: Float): ImageElement = testImage(
        id = ElementId.generate(),
        bounds = RectEMU(Emu(200), Emu(200), Emu(600), Emu(600)),
        zOrder = 0,
        media = testMedia("media/img-scaled-rot.png"),
        mimeType = "image/png",
        transform = ElementTransform(rotation = rotationDeg, scaleX = scale, scaleY = scale),
        style = ImageStyle(crop = ImageCrop(0.2f, 0.2f, 0.6f, 0.6f))
    )

    private fun newController(scope: CoroutineScope) =
        ElementTransformController(
            editorViewModel = editorViewModel,
            rebuilder = ImageElementRebuilder(),
            elementType = ImageElement::class,
            scope = scope,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )

    private fun documentWithOverlays(overlays: List<ImageElement>): Document {
        val base = Document.createEmpty()
        val basePage = base.pages.first() as PermanentPage
        val customPage = PermanentPage(
            id = pageId,
            pageSettings = PageSettings.DEFAULT,
            overlays = overlays,
            flow = basePage.flow,
            ephemeralPageIds = emptyList()
        )
        return Document(id = base.id, pages = listOf<Page>(customPage), metadata = null)
    }
}
