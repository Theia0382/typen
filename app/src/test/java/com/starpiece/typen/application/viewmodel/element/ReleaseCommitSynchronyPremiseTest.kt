package com.starpiece.typen.application.viewmodel.element

import android.os.Looper
import com.google.common.truth.Truth.assertThat
import com.starpiece.typen.application.viewmodel.EditorViewModel
import com.starpiece.typen.application.viewmodel.ImageViewModel
import com.starpiece.typen.application.viewmodel.ShapeViewModel
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.PageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.ShapeElement
import com.starpiece.typen.document.RectEMU
import com.starpiece.typen.document.HandlePosition
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.editor.fixtures.DocumentBuilderResult
import com.starpiece.typen.domain.editor.fixtures.EditorEngineFixtures
import com.starpiece.typen.domain.editor.fixtures.StubLayoutEngine
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.domain.shape.ShapeEngineImpl
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.FakeImageIntake
import com.starpiece.typen.document.model.domain.testing.TestImageLodEncoder
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.document.Emu

/**
 * element release 커밋이 호출자 반환 전에 이미 반영돼 있다는 전제를 실 main 루퍼에서 고정한다.
 *
 * [EditorViewModel.dispatch] 는 main 스레드에서, 진행 중인 즉시 실행 구간 밖(이 클래스처럼 테스트
 * 스레드에서 코루틴 밖으로 부르는 경우)에서 부르면 반환 시점에 결과(Document ·
 * [EditorViewModel.documentVersion] 등)를 이미 반영해 있다(editor Spec §11.6 `I-EE9`). 본 클래스는
 * [ElementTransformController.finishTransform] / `ImageViewModel.commitImageCrop` 이 그 dispatch
 * 를 호출하는 release 경로 네 종을 실 [EditorViewModel] · [ShapeViewModel] · [ImageViewModel] 로
 * 구동해, 반환 직후 값이 이미 커밋 후 상태라는 사실을 단언한다.
 *
 * `Dispatchers.setMain` 을 부르지 않는다 — 이 클래스 스레드(Robolectric 의 main 루퍼)에서
 * `Dispatchers.Main` 은 그 루퍼로 실행을 위임하는 실 래퍼이므로, `viewModelScope` 의
 * `launch { }` 본문이 호출 스레드에서 즉시 완주한다. 이 클래스가 부르면 아래 단언은 production 의
 * `Main.immediate` 가 아니라 테스트 디스패처의 거동을 재게 된다 — `UnconfinedTestDispatcher` 는
 * production 과 무관하게 본문을 즉시 실행해 단언을 통과시키고(false-green),
 * `StandardTestDispatcher` 는 본문을 큐에 남겨 단언을 실패시킨다. 반환 직후 단언이 지연 dispatch
 * 를 실제로 가른다는 판별력은
 * [lS11_4_delayedMainDispatcher_showsDeferredCommitOnlyAfterAdvancing] 가 메서드 국소로
 * 별도 확인한다(이 leg만 예외로 `setMain` 을 쓴다). 같은 JVM 에서 먼저 돈 다른 클래스가
 * `setMain` 을 원복하지 않고 남긴 테스트 디스패처가 이 클래스의 단언을 오염시키지 않도록, 매 테스트
 * 전에 `Dispatchers.resetMain()` 으로 실 main 위임 상태를 복구한다.
 *
 * @see EditorViewModel.dispatch
 * @see ElementTransformController.finishTransform
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ReleaseCommitSynchronyPremiseTest : BaseTest() {

    private lateinit var editorViewModel: EditorViewModel
    private lateinit var shapeViewModel: ShapeViewModel
    private lateinit var imageViewModel: ImageViewModel

    /** 다른 클래스가 남긴 `setMain` 을 걷어 `Dispatchers.Main` 을 실 main 위임 상태로 되돌린다. */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Before
    fun restoreRealMainDispatcher() {
        Dispatchers.resetMain()
    }

    /** 테스트 스레드가 실 main 루퍼인지 확인한다 — 이 클래스의 모든 단언이 실 main 문맥 위에 선다. */
    private fun assertRunningOnMainLooper() {
        assertThat(Looper.myLooper()).isEqualTo(Looper.getMainLooper())
    }

    /** [built] 의 첫 PermanentPage 에 [overlay] 하나만 실은 [Document] 를 만든다. */
    private fun documentWithOverlayOnFirstPage(
        built: DocumentBuilderResult,
        overlay: PageElement
    ): Document {
        val firstPage = built.document.pages.first() as PermanentPage
        val overlaidFirstPage = PermanentPage(
            id = firstPage.id,
            pageSettings = firstPage.pageSettings,
            overlays = listOf(overlay),
            flow = firstPage.flow,
            ephemeralPageIds = firstPage.ephemeralPageIds
        )
        val pages = built.document.pages.toMutableList()
        pages[0] = overlaidFirstPage
        return Document(id = built.document.id, pages = pages, metadata = built.document.metadata)
    }

    /** 실 [EditorViewModel] + 실 [ShapeViewModel] + 실 [ImageViewModel] 을 [document] 로 조립한다. */
    private fun buildPipeline(document: Document) {
        val engine = EditorEngineImpl(
            layoutEngine = StubLayoutEngine(),
            undoStack = DefaultUndoStack(bufferWindowMs = 0L),
            pageTranslation = DefaultElementPageTranslation()
        )
        editorViewModel = EditorViewModel(editorEngine = engine, initialDocument = document, initialBodies = TestBodies.store)
        shapeViewModel = ShapeViewModel(
            shapeEngine = ShapeEngineImpl(),
            editorViewModel = editorViewModel,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry(),
            pageTranslation = DefaultElementPageTranslation()
        )
        imageViewModel = ImageViewModel(
            imageEngine = ImageEngineImpl(),
            editorViewModel = editorViewModel,
            contentResolver = mockk(relaxed = true),
            imageIntake = FakeImageIntake(),
            imageLodEncoder = TestImageLodEncoder,
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )
    }

    /**
     * P-S11-1 — same-page drag release.
     *
     * select → begin → 한 번의 [ElementTransformController.move] → 반환 직후 반영 확인.
     */
    @Test
    fun pS11_1_samePageDragRelease_commitsBeforeReturn() {
        assertRunningOnMainLooper()
        val built = EditorEngineFixtures.singleParagraphDocument("")
        // 벽과 무관한 동기성 검증 — 기본 fixture (300, 100) 은 잉크(기본 2pt 돌출 12,700)가 위쪽 벽 밖이라
        // 놓는 순간 평행 이동이 끼어든다. 잉크가 페이지 안에 들도록 모서리에서 띄운다.
        val shape = EditorEngineFixtures.newShapeOverlay(bounds = RectEMU(left = Emu(1_000_000), top = Emu(1_000_000), right = Emu(1_000_200), bottom = Emu(1_000_200)))
        buildPipeline(documentWithOverlayOnFirstPage(built, shape))

        shapeViewModel.transformController.select(shape.id)
        shapeViewModel.transformController.beginTransform()
        shapeViewModel.transformController.move(Emu(457_200L), Emu(0L))
        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
        shapeViewModel.transformController.finishTransform()

        assertThat(editorViewModel.documentVersion.value).isEqualTo(1L)
        val committedPage = editorViewModel.document.value.pages.first() as PermanentPage
        val committedShape = committedPage.overlays.single() as ShapeElement
        assertThat(committedShape.transform.offsetX.value).isEqualTo(457_200L)
        assertThat(committedShape.transform.offsetY.value).isEqualTo(0L)
        assertThat(committedShape).isSameInstanceAs(shapeViewModel.selectedShapeElement.value)
        assertThat(shapeViewModel.shapeMode.value).isEqualTo(ElementTransformMode.SELECTED)
    }

    /**
     * P-S11-2 — cross-page relocate release.
     *
     * 2 PermanentPage 위에서 select(A) → begin → move(mode MOVING 유지) →
     * [ElementTransformController.rebaseOwner](B) → 반환 직후 반영 확인.
     */
    @Test
    fun pS11_2_crossPageRelocateRelease_commitsBeforeReturn() {
        assertRunningOnMainLooper()
        val built = EditorEngineFixtures.twoPermanentPagesDocument("", "")
        val shape = EditorEngineFixtures.newShapeOverlay()
        val pageAId: PageId = built.permanentPageIds[0]
        val pageBId: PageId = built.permanentPageIds[1]
        buildPipeline(documentWithOverlayOnFirstPage(built, shape))

        shapeViewModel.transformController.select(shape.id)
        shapeViewModel.transformController.beginTransform()
        shapeViewModel.transformController.move(Emu(0L), Emu(500_000L))
        shapeViewModel.transformController.rebaseOwner(pageBId, Emu(0L), Emu(500_000L))
        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
        shapeViewModel.transformController.finishTransform()

        assertThat(editorViewModel.documentVersion.value).isEqualTo(1L)
        val document = editorViewModel.document.value
        val pageA = document.pages.first { it.id == pageAId } as PermanentPage
        val pageB = document.pages.first { it.id == pageBId } as PermanentPage
        assertThat(pageA.overlays.any { it.id == shape.id }).isFalse()
        assertThat(pageB.overlays.any { it.id == shape.id }).isTrue()
        assertThat(shapeViewModel.shapeEphemeralOwnerPageId.value).isEqualTo(pageBId)
    }

    /**
     * P-S11-3 — 변경 있는 crop 커밋.
     *
     * select → `beginImageCrop` → [ElementTransformController.crop](가로 차분 ≠ 0) →
     * `commitImageCrop` → 반환 직후 반영 확인.
     */
    @Test
    fun pS11_3_imageCropCommitWithChange_commitsBeforeReturn() {
        assertRunningOnMainLooper()
        val built = EditorEngineFixtures.singleParagraphDocument("")
        val image: ImageElement = EditorEngineFixtures.newImageOverlay()
        buildPipeline(documentWithOverlayOnFirstPage(built, image))

        val midY = (image.bounds.top + image.bounds.bottom) / 2
        imageViewModel.transformController.select(image.id)
        imageViewModel.beginImageCrop()
        imageViewModel.transformController.crop(
            HandlePosition.CROP_MIDDLE_RIGHT,
            grab = PointEMU(x = image.bounds.right, y = midY),
            cur = PointEMU(x = image.bounds.right - Emu(50L), y = midY)
        )
        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
        imageViewModel.commitImageCrop()

        assertThat(editorViewModel.documentVersion.value).isEqualTo(1L)
        val committedPage = editorViewModel.document.value.pages.first() as PermanentPage
        val committedImage = committedPage.overlays.single() as ImageElement
        assertThat(committedImage).isSameInstanceAs(imageViewModel.selectedImageElement.value)
        assertThat(imageViewModel.imageMode.value).isEqualTo(ElementTransformMode.SELECTED)
    }

    /**
     * P-S11-4 — 무커밋 종료 대조.
     *
     * select → begin → move → [ElementTransformController.cancelTransform] 은 dispatch 를
     * 내지 않는다 — version 불변, 선택 element 는 grab 시점 인스턴스로 원복.
     */
    @Test
    fun pS11_4_cancelledTransform_dispatchesNothing() {
        assertRunningOnMainLooper()
        val built = EditorEngineFixtures.singleParagraphDocument("")
        val shape = EditorEngineFixtures.newShapeOverlay()
        buildPipeline(documentWithOverlayOnFirstPage(built, shape))

        shapeViewModel.transformController.select(shape.id)
        val grabTimeInstance = shapeViewModel.selectedShapeElement.value
        shapeViewModel.transformController.beginTransform()
        shapeViewModel.transformController.move(Emu(457_200L), Emu(0L))
        shapeViewModel.transformController.cancelTransform()

        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
        assertThat(shapeViewModel.shapeMode.value).isEqualTo(ElementTransformMode.SELECTED)
        assertThat(shapeViewModel.selectedShapeElement.value).isSameInstanceAs(grabTimeInstance)
    }

    /**
     * L-S11-4 — 판별력 대조 leg.
     *
     * P-S11-1~4 는 항상 GREEN 이므로, 그 반환-직후 단언이 실제로 동기·지연을 가른다는 사실을
     * 별도로 보여야 한다. 이 메서드 국소로만 `Dispatchers.setMain(StandardTestDispatcher())` 를
     * 걸고 그 안에서 새로 조립한 VM 으로 P-S11-1 과 같은 release 를 한다 — 반환 직후에는
     * `documentVersion` 이 아직 0L(dispatch 본문이 테스트 스케줄러 큐에 남음)이고,
     * `advanceUntilIdle()` 뒤에야 1L 이 된다. 같은 단언 틀이 실 main 에서는 반환 직후 1L
     * (P-S11-1)이므로, 그 반환-직후 단언이 지연 dispatch 를 실제로 잡아낸다는 사실이 이 대조로
     * 선다.
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun lS11_4_delayedMainDispatcher_showsDeferredCommitOnlyAfterAdvancing() {
        assertRunningOnMainLooper()
        val testDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(testDispatcher)
        try {
            val built = EditorEngineFixtures.singleParagraphDocument("")
            val shape = EditorEngineFixtures.newShapeOverlay()
            buildPipeline(documentWithOverlayOnFirstPage(built, shape))

            shapeViewModel.transformController.select(shape.id)
            shapeViewModel.transformController.beginTransform()
            shapeViewModel.transformController.move(Emu(457_200L), Emu(0L))
            shapeViewModel.transformController.finishTransform()

            assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
            testDispatcher.scheduler.advanceUntilIdle()
            assertThat(editorViewModel.documentVersion.value).isEqualTo(1L)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
