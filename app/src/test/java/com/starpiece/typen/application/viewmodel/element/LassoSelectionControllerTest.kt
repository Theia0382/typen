package com.starpiece.typen.application.viewmodel.element

import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.FakeImageIntake
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.ElementId
import com.starpiece.typen.document.model.Page
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.PenType
import com.starpiece.typen.document.StrokePoint
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.document.model.domain.testing.TestImageLodEncoder
import com.starpiece.typen.document.model.domain.testing.testCreateStroke
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorCommand
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger
import com.starpiece.typen.document.Emu

/**
 * [LassoSelectionController] — 올가미 결과 규칙 · 묶음 이동(벽 · 페이지 전환) · 삭제 · 문서 관찰을 실 [EditorViewModel] 위에서 본다.
 *
 * 문서: PermanentPage 두 장(`page-a` · `page-b`), 페이지 사각형은 테스트 고정 (0, 0)-(100 000, 100 000) EMU. 획은 PEN 2pt 의 두 점
 * 직선 — 잉크 반폭 1pt = 12 700 EMU, 잉크 경계는 점 범위를 반폭 + LOD 허용 오차 1 440 = 14 140 만큼 넓힌 것(손 계산 — 내부 점이
 * 없어 곡선 돌출 몫이 없다). 기대 좌표는 손으로 더한 리터럴, Undo 한 단위는 Undo 1회 뒤 문서 인스턴스 동일성으로 본다.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class LassoSelectionControllerTest : BaseTest() {

    private val pageA = PageId("page-a")
    private val pageB = PageId("page-b")
    private val pageRect = RectEMU(Emu(0L), Emu(0L), Emu(100_000L), Emu(100_000L))

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var shapeViewModel: ShapeViewModel
    private lateinit var elementControllers: ElementControllerSet
    private lateinit var lasso: LassoSelectionController

    private val lassoEngine = LayoutEngineImpl(
        textMeasurement = MockTextMeasurement(),
        lineBreaker = MockSingleLineBreaker(),
        cacheConfig = LayoutCacheConfig.default(),
        formulaFonts = TestFormulaFonts,
        logger = NoOpLogger
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun restoreRealMainDispatcher() {
        Dispatchers.resetMain()
    }

    private fun stroke(id: String, from: Pair<Long, Long>, to: Pair<Long, Long>): StrokeElement {
        val created = testCreateStroke(
            points = listOf(
                StrokePoint(x = Emu(from.first), y = Emu(from.second), pressure = 0.5f, timestamp = 0L),
                StrokePoint(x = Emu(to.first), y = Emu(to.second), pressure = 0.5f, timestamp = 1L)
            ),
            penType = PenType.PEN,
            color = 0xFF000000.toInt(),
            baseWidth = 2f
        )
        return StrokeElement(ElementId(id), created.bounds, created.zOrder, created.penType, created.color, created.baseWidth, created.body, created.lod)
    }

    private fun page(id: PageId, overlays: List<PageElement>, paragraph: String) = PermanentPage(
        id = id,
        pageSettings = EditorEngineFixtures.defaultPageSettings(),
        overlays = overlays,
        flow = TextFlow(listOf(Paragraph(ParagraphId("p-$paragraph"), ParagraphFormat(), listOf(Run(RunId("r-$paragraph"), "x", TextFormat()))))),
        ephemeralPageIds = emptyList()
    )

    private fun build(overlaysA: List<PageElement>, overlaysB: List<PageElement> = emptyList()) {
        val document = Document(
            id = DocumentId.generate(),
            pages = listOf<Page>(page(pageA, overlaysA, "a"), page(pageB, overlaysB, "b")),
            metadata = null
        )
        val engine = EditorEngineImpl(layoutEngine = StubLayoutEngine(), undoStack = DefaultUndoStack(bufferWindowMs = 0L), pageTranslation = DefaultElementPageTranslation())
        editorViewModel = EditorViewModel(editorEngine = engine, initialDocument = document, initialBodies = TestBodies.store)
        shapeViewModel = ShapeViewModel(shapeEngine = ShapeEngineImpl(), editorViewModel = editorViewModel, placement = DefaultElementPagePlacement(), cropGeometry = DefaultImageCropGeometry(), pageTranslation = DefaultElementPageTranslation())
        val imageViewModel = ImageViewModel(
            imageEngine = ImageEngineImpl(),
            editorViewModel = editorViewModel,
            contentResolver = mockk(relaxed = true),
            imageIntake = FakeImageIntake(),
            imageLodEncoder = TestImageLodEncoder,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )
        elementControllers = ElementControllerSet(
            shapeController = shapeViewModel.transformController,
            imageController = imageViewModel.transformController,
            onSelectShape = { shapeViewModel.selectShape(it) },
            onSelectImage = { imageViewModel.selectImage(it) },
            onDeselectShape = { shapeViewModel.deselectShape() },
            onDeselectImage = { imageViewModel.deselectImage() }
        )
        lasso = LassoSelectionController(
            editorViewModel = editorViewModel,
            elementControllers = elementControllers,
            hitTestLasso = { pageId, points, isCandidate ->
                lassoEngine.hitTestLasso(editorViewModel.document.value, pageId, points, isCandidate) { it.pointSource(editorViewModel.bodies) }
            },
            pageRect = { pageRect },
            scope = CoroutineScope(Dispatchers.Unconfined),
            placement = DefaultElementPagePlacement()
        )
    }

    /** (left, top)-(right, bottom) 사각형 올가미. */
    private fun square(left: Long, top: Long, right: Long, bottom: Long) =
        listOf(PointEMU(Emu(left), Emu(top)), PointEMU(Emu(right), Emu(top)), PointEMU(Emu(right), Emu(bottom)), PointEMU(Emu(left), Emu(bottom)))

    private val all = setOf(LassoKind.HANDWRITING, LassoKind.SHAPE, LassoKind.IMAGE)

    private fun overlaysOf(pageId: PageId): List<PageElement> =
        (editorViewModel.document.value.findPage(pageId) as PermanentPage).overlays

    @Test
    fun `nothing caught clears every selection`() {
        val box = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("box"))
        build(listOf(box))
        shapeViewModel.selectShape(ElementId("box"))

        val outcome = lasso.selectByLasso(pageA, square(50_000L, 50_000L, 60_000L, 60_000L), all)

        assertThat(outcome).isEqualTo(LassoOutcome.None)
        assertThat(lasso.selection.value).isNull()
        assertThat(shapeViewModel.transformController.selectedId.value).isNull()
    }

    @Test
    fun `select nothing clears both the bundle and the single selection`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val box = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("box"))
        build(listOf(s1, box))
        lasso.selectByLasso(pageA, square(9_000L, 9_000L, 16_000L, 16_000L), all)
        assertThat(lasso.selection.value).isNotNull()

        lasso.selectNothing()
        assertThat(lasso.selection.value).isNull()
        assertThat(lasso.menuRequest.value).isFalse()

        shapeViewModel.selectShape(ElementId("box"))
        lasso.selectNothing()
        assertThat(shapeViewModel.transformController.selectedId.value).isNull()
    }

    @Test
    fun `a single shape is handed to the single selection with its menu`() {
        val box = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("box"))
        build(listOf(box))

        val outcome = lasso.selectByLasso(pageA, square(0L, 0L, 1_000L, 1_000L), all)

        assertThat(outcome).isInstanceOf(LassoOutcome.Single::class.java)
        assertThat(shapeViewModel.transformController.selectedId.value).isEqualTo(ElementId("box"))
        assertThat(shapeViewModel.transformController.contextMenuRequest.value?.elementId).isEqualTo(ElementId("box"))
        assertThat(lasso.selection.value).isNull()
    }

    @Test
    fun `a single stroke or several elements become a bundle with union ink bounds and menu`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val s2 = stroke("s2", 30_000L to 15_000L, 40_000L to 25_000L)
        build(listOf(s1, s2))

        // 오른쪽 변 16 000 에서 s2 시작점 30 000 까지 14 000 — 반폭 12 700 밖이라 s1 만.
        val one = lasso.selectByLasso(pageA, square(9_000L, 9_000L, 16_000L, 16_000L), all)
        assertThat(one).isEqualTo(LassoOutcome.Bundle(BundleSelection(pageA, listOf(ElementId("s1")))))

        val both = lasso.selectByLasso(pageA, square(0L, 0L, 50_000L, 50_000L), all)
        assertThat(both).isEqualTo(LassoOutcome.Bundle(BundleSelection(pageA, listOf(ElementId("s1"), ElementId("s2")))))
        // 점 범위 (10 000, 10 000)-(40 000, 25 000) 를 14 140 만큼 넓힘.
        assertThat(lasso.boundsEmu.value).isEqualTo(RectEMU(Emu(-4_140L), Emu(-4_140L), Emu(54_140L), Emu(39_140L)))
        assertThat(lasso.menuRequest.value).isTrue()
    }

    @Test
    fun `turned off kinds are not candidates`() {
        val ink = stroke("ink", 100L to 100L, 200L to 200L)
        val box = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("box"))
        build(listOf(ink, box))

        val outcome = lasso.selectByLasso(pageA, square(0L, 0L, 1_000L, 1_000L), setOf(LassoKind.SHAPE))

        assertThat(outcome).isInstanceOf(LassoOutcome.Single::class.java)
        assertThat((outcome as LassoOutcome.Single).element.id).isEqualTo(ElementId("box"))
    }

    @Test
    fun `moving a bundle on the same page commits once and one undo restores it`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val s2 = stroke("s2", 30_000L to 15_000L, 40_000L to 25_000L)
        build(listOf(s1, s2))
        val before = editorViewModel.document.value
        lasso.selectByLasso(pageA, square(0L, 0L, 50_000L, 50_000L), all)

        lasso.beginMove()
        lasso.moveBy(Emu(5_000L), Emu(6_000L))
        assertThat(lasso.movePreview.value?.movedElements()?.map { it.bounds })
            .containsExactly(RectEMU(Emu(15_000L), Emu(16_000L), Emu(25_000L), Emu(26_000L)), RectEMU(Emu(35_000L), Emu(21_000L), Emu(45_000L), Emu(31_000L))).inOrder()
        lasso.finishMove()

        assertThat(overlaysOf(pageA).map { it.bounds })
            .containsExactly(RectEMU(Emu(15_000L), Emu(16_000L), Emu(25_000L), Emu(26_000L)), RectEMU(Emu(35_000L), Emu(21_000L), Emu(45_000L), Emu(31_000L))).inOrder()
        assertThat(lasso.selection.value).isEqualTo(BundleSelection(pageA, listOf(ElementId("s1"), ElementId("s2"))))
        assertThat(lasso.movePreview.value).isNull()
        // 옮긴 점 범위 (15 000, 16 000)-(45 000, 31 000) 를 14 140 만큼 넓힘.
        assertThat(lasso.boundsEmu.value).isEqualTo(RectEMU(Emu(860L), Emu(1_860L), Emu(59_140L), Emu(45_140L)))

        editorViewModel.dispatch(EditorCommand.Undo)
        assertThat(editorViewModel.document.value.pages).isEqualTo(before.pages)
        // Undo 로 제자리에 돌아온 묶음 — 선택은 남고 경계는 원래 자리로.
        assertThat(lasso.selection.value).isEqualTo(BundleSelection(pageA, listOf(ElementId("s1"), ElementId("s2"))))
        assertThat(lasso.boundsEmu.value).isEqualTo(RectEMU(Emu(-4_140L), Emu(-4_140L), Emu(54_140L), Emu(39_140L)))
    }

    @Test
    fun `move preview keeps the grabbed elements and carries only the offset`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val s2 = stroke("s2", 30_000L to 15_000L, 40_000L to 25_000L)
        build(listOf(s1, s2))
        lasso.selectByLasso(pageA, square(0L, 0L, 50_000L, 50_000L), all)
        val inDocument = overlaysOf(pageA)

        lasso.beginMove()
        lasso.moveBy(Emu(100L), Emu(0L))
        val first = lasso.movePreview.value!!
        lasso.moveBy(Emu(200L), Emu(0L))
        val second = lasso.movePreview.value!!

        // 끄는 프레임마다 사본을 만들지 않는다 — 잡은 목록은 같은 인스턴스이고 문서의 element 그대로다.
        assertThat(second.grabbed).isSameInstanceAs(first.grabbed)
        assertThat(second.grabbed[0]).isSameInstanceAs(inDocument[0])
        assertThat(second.grabbed[1]).isSameInstanceAs(inDocument[1])
        assertThat(second.offsetEmu).isEqualTo(PointEMU(Emu(200L), Emu(0L)))
        assertThat(second.sourcePageId).isEqualTo(pageA)
        assertThat(second.ownerPageId).isEqualTo(pageA)
        assertThat(second.movedElements().map { it.bounds })
            .containsExactly(RectEMU(Emu(10_200L), Emu(10_000L), Emu(20_200L), Emu(20_000L)), RectEMU(Emu(30_200L), Emu(15_000L), Emu(40_200L), Emu(25_000L))).inOrder()
        lasso.cancelMove()
    }

    @Test
    fun `bundle stops at the page wall per axis and a zero move commits nothing`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        build(listOf(s1))
        val before = editorViewModel.document.value
        lasso.selectByLasso(pageA, square(0L, 0L, 30_000L, 30_000L), all)

        lasso.beginMove()
        // 잉크 왼쪽 · 위 = 10 000 − 12 700 = −2 700 — grab 시점에 이미 2 700 밖. 더 왼쪽은 막히고 아래로는 따른다.
        lasso.moveBy(Emu(-20_000L), Emu(3_000L))
        assertThat(lasso.movePreview.value?.movedElements()?.single()?.bounds).isEqualTo(RectEMU(Emu(10_000L), Emu(13_000L), Emu(20_000L), Emu(23_000L)))
        assertThat(lasso.movePreview.value?.offsetEmu).isEqualTo(PointEMU(Emu(0L), Emu(3_000L)))
        lasso.cancelMove()
        assertThat(editorViewModel.document.value).isSameInstanceAs(before)

        // 새로 잡아 움직이지 않고 놓으면 dispatch 없음.
        lasso.beginMove()
        lasso.moveBy(Emu(0L), Emu(0L))
        lasso.finishMove()
        assertThat(editorViewModel.document.value).isSameInstanceAs(before)
    }

    @Test
    fun `switching page relocates the bundle into the new page`() {
        val s1 = stroke("s1", 10_000L to 90_000L, 20_000L to 95_000L)
        build(listOf(s1))
        lasso.selectByLasso(pageA, square(0L, 80_000L, 30_000L, 100_000L), all)

        lasso.beginMove()
        lasso.moveBy(Emu(0L), Emu(10_000L))
        // 아래 페이지 기준: 위 페이지 원점 − 아래 페이지 원점 = (0, −100 000).
        lasso.rebaseOwner(pageB, Emu(0L), Emu(-100_000L))
        // 전환 뒤에도 잡은 element 는 원천 페이지 기준 그대로 — 소유 페이지와 변위(원점 차 포함)만 바뀐다.
        val preview = lasso.movePreview.value!!
        assertThat(preview.sourcePageId).isEqualTo(pageA)
        assertThat(preview.ownerPageId).isEqualTo(pageB)
        assertThat(preview.grabbed.single().bounds).isEqualTo(s1.bounds)
        lasso.finishMove()

        assertThat(overlaysOf(pageA)).isEmpty()
        // 새 페이지 기준 점 범위 (10 000, 0)-(20 000, 5 000) — 잉크 경계 (−4 140, −14 140)-(34 140, 19 140) 의 왼쪽 · 위가 페이지 밖이라
        // 축마다 그만큼(4 140 · 14 140) 들인다. 점 범위 = (10 000 + 4 140, 0 + 14 140) …
        assertThat(overlaysOf(pageB).single().bounds).isEqualTo(RectEMU(Emu(14_140L), Emu(14_140L), Emu(24_140L), Emu(19_140L)))
        assertThat(lasso.selection.value).isEqualTo(BundleSelection(pageB, listOf(ElementId("s1"))))
    }

    @Test
    fun `delete removes the bundle in one undoable command and clears the selection`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val box = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("box"))
        build(listOf(s1, box))
        val before = editorViewModel.document.value
        lasso.selectByLasso(pageA, square(0L, 0L, 30_000L, 30_000L), all)

        lasso.delete()

        assertThat(overlaysOf(pageA)).isEmpty()
        assertThat(lasso.selection.value).isNull()
        editorViewModel.dispatch(EditorCommand.Undo)
        assertThat(editorViewModel.document.value.pages).isEqualTo(before.pages)
    }

    @Test
    fun `selection clears when a selected element disappears from the document`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        val s2 = stroke("s2", 30_000L to 15_000L, 40_000L to 25_000L)
        build(listOf(s1, s2))
        lasso.selectByLasso(pageA, square(0L, 0L, 50_000L, 50_000L), all)

        editorViewModel.dispatch(EditorCommand.RemoveOverlay(pageA, ElementId("s2")))

        assertThat(lasso.selection.value).isNull()
        assertThat(lasso.menuRequest.value).isFalse()
    }

    @Test
    fun `select by ids follows the same result rule as the lasso`() {
        val box = EditorEngineFixtures.newShapeOverlay(elementId = ElementId("box"))
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        build(listOf(box, s1))

        assertThat(lasso.select(pageA, listOf(ElementId("box")))).isInstanceOf(LassoOutcome.Single::class.java)
        assertThat(lasso.select(pageA, listOf(ElementId("s1"), ElementId("box"))))
            .isEqualTo(LassoOutcome.Bundle(BundleSelection(pageA, listOf(ElementId("box"), ElementId("s1")))))
    }

    @Test
    fun `contains checks the bundle bounds widened by the margin`() {
        val s1 = stroke("s1", 10_000L to 10_000L, 20_000L to 20_000L)
        build(listOf(s1))
        lasso.selectByLasso(pageA, square(0L, 0L, 30_000L, 30_000L), all)

        // 잉크 경계 (−4 140, −4 140)-(34 140, 34 140).
        assertThat(lasso.contains(PointEMU(Emu(34_140L), Emu(0L)), marginEmu = Emu(0L))).isTrue()
        assertThat(lasso.contains(PointEMU(Emu(34_500L), Emu(0L)), marginEmu = Emu(0L))).isFalse()
        assertThat(lasso.contains(PointEMU(Emu(34_500L), Emu(0L)), marginEmu = Emu(500L))).isTrue()
    }

    /**
     * 묶음 이동이 페이지 벽(100 000)에 막히면 소유 페이지 · 막힌 변 · 미리보기 위치의 합집합 잉크 경계([boundsEmu] 와 같은 값)를
     * 내고, 되돌리기 · 놓기 · 취소 · 선택 해제에서 끈다. 꺼짐 leg 는 모두 직전에 켜진 상태를 먼저 단언한다.
     */
    @Test
    fun `bundle pushed past the page wall reports the blocked side until it comes back or ends`() {
        val s1 = stroke("s1", 40_000L to 40_000L, 50_000L to 50_000L)
        build(listOf(s1))
        lasso.selectByLasso(pageA, square(30_000L, 30_000L, 60_000L, 60_000L), all)
        val right = com.starpiece.typen.document.PageSides(left = false, top = false, right = true, bottom = false)

        lasso.beginMove()
        assertThat(lasso.boundaryBlock.value).isNull()
        lasso.moveBy(Emu(100_000L), Emu(0L))
        val block = lasso.boundaryBlock.value!!
        assertThat(block.pageId).isEqualTo(pageA)
        assertThat(block.sides).isEqualTo(right)
        assertThat(block.contactBounds).isEqualTo(lasso.boundsEmu.value)
        assertThat(block.contactBounds.right).isEqualTo(Emu(100_000L))

        lasso.moveBy(Emu(0L), Emu(0L))
        assertThat(lasso.boundaryBlock.value).isNull()

        lasso.moveBy(Emu(100_000L), Emu(0L))
        assertThat(lasso.boundaryBlock.value).isNotNull()
        lasso.finishMove()
        assertThat(lasso.boundaryBlock.value).isNull()

        lasso.beginMove()
        lasso.moveBy(Emu(-100_000L), Emu(0L))
        assertThat(lasso.boundaryBlock.value).isNotNull()
        lasso.cancelMove()
        assertThat(lasso.boundaryBlock.value).isNull()

        lasso.beginMove()
        lasso.moveBy(Emu(-100_000L), Emu(0L))
        assertThat(lasso.boundaryBlock.value).isNotNull()
        lasso.clear()
        assertThat(lasso.boundaryBlock.value).isNull()
    }
}
