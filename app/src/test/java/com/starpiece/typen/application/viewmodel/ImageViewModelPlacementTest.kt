package com.starpiece.typen.application.viewmodel

import android.content.ContentResolver
import android.net.Uri
import android.os.Looper
import androidx.lifecycle.ViewModelStore
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Emu
import com.starpiece.typen.document.MediaFormat
import com.starpiece.typen.document.model.Document
import com.starpiece.typen.document.DocumentId
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.PageId
import com.starpiece.typen.document.PageSettings
import com.starpiece.typen.document.PageSize
import com.starpiece.typen.document.model.Paragraph
import com.starpiece.typen.document.ParagraphFormat
import com.starpiece.typen.document.ParagraphId
import com.starpiece.typen.document.model.PermanentPage
import com.starpiece.typen.document.model.Run
import com.starpiece.typen.document.RunId
import com.starpiece.typen.document.model.TextFlow
import com.starpiece.typen.document.TextFormat
import com.starpiece.typen.document.model.domain.testing.ReachabilityProbe
import com.starpiece.typen.document.layout.domain.LayoutEngineImpl
import com.starpiece.typen.document.LayoutCacheConfig
import com.starpiece.typen.document.layout.domain.testing.MockSingleLineBreaker
import com.starpiece.typen.document.layout.domain.testing.MockTextMeasurement
import com.starpiece.typen.core.rendering.image.PixelSize
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.editor.DefaultUndoStack
import com.starpiece.typen.domain.editor.EditorEngineImpl
import com.starpiece.typen.domain.image.ImageEngineImpl
import com.starpiece.typen.document.MediaBytes
import com.starpiece.typen.document.PointEMU
import com.starpiece.typen.document.RectEMU
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.starpiece.typen.document.model.domain.testing.TestBodies
import com.starpiece.typen.FakeImageIntake
import com.starpiece.typen.document.model.domain.testing.TestEncodedImageLodEncoder
import com.starpiece.typen.document.model.domain.testing.TestImageLodEncoder
import com.starpiece.typen.document.ImageLodEncoder
import com.starpiece.typen.document.model.domain.body.MemoryBodyStore
import com.starpiece.typen.document.MediaBodyKey
import com.starpiece.typen.document.model.domain.testing.mediaBytes
import com.starpiece.typen.document.layout.domain.testing.TestFormulaFonts
import com.starpiece.typen.document.BodyKey
import com.starpiece.typen.document.layout.domain.DefaultElementPagePlacement
import com.starpiece.typen.document.layout.domain.DefaultElementPageTranslation
import com.starpiece.typen.document.layout.domain.crop.DefaultImageCropGeometry
import com.starpiece.typen.platform.logging.api.NoOpLogger

/**
 * 이미지 배치 모드 — [ImageViewModel] 의 준비 · 고스트 · 확정 · 취소를 실 협력 객체로 결선해 잰다.
 *
 * # 결선
 *
 * 실 [EditorViewModel] + 실 [EditorEngineImpl] + 실 [LayoutEngineImpl](측정은 테스트용 fake) + 실
 * [ImageEngineImpl] 로 [ImageViewModel] 을 조립한다. 삽입 사각형은 mock 반환값이
 * 아니라 실 산식이 내고, 확정은 실제로 문서를 바꾸므로 선택·Undo 도 관측된다. SAF 만 경계에서 바꾼다 —
 * [ContentResolver] mock 이 바이트를 주고, 이미지 수용 포트는 코덱 없는 [FakeImageIntake] 가 바이트를 그대로 형식 · 픽셀
 * 크기(기본 PNG · 2048 × 1536)로 받아들인다.
 *
 * # 디스패처
 *
 * `Dispatchers.setMain` 을 쓰지 않는다 — 확정은 입력 콜백(main)에서 불리고 dispatch 가 반환 전에 결과를
 * 반영한다는 전제(editor Spec §11.6 `I-EE9`)를 테스트 디스패처가 아니라 실 main 루퍼 위에서 잰다. 준비의
 * IO 홉 뒤 이어지는 main 작업은 [awaitPrepared] 가 main 루퍼를 돌려 끝낸다.
 *
 * # 오라클
 *
 * 기대 사각형은 산식과 독립으로 손 계산한 리터럴이다. 원본 크기는 2048 × 1536 px @ 96 dpi(9,525 EMU/px)의
 * 19,507,200 × 14,630,400 EMU, 페이지는 기본 여백 40 mm 의 A4(본문 폭 4,680,000) · A5(본문 폭 2,448,000)다.
 * 폭 제한 맞춤 높이는 14,630,400 × 본문 폭 / 19,507,200(나누어떨어짐) — A4 3,510,000, A5 1,836,000.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE)
class ImageViewModelPlacementTest : BaseTest() {

    private val a4PageId = PageId.generate()
    private val a5PageId = PageId.generate()

    private lateinit var layoutEngine: LayoutEngineImpl
    private lateinit var editorViewModel: EditorViewModel
    private lateinit var contentResolver: ContentResolver
    private lateinit var imageViewModel: ImageViewModel
    private val intake = FakeImageIntake()

    /** 준비가 쓰는 LOD 인코더 — 기본은 성공(Encoded), 디코드 불가 갈래를 재는 테스트만 [TestImageLodEncoder] 로 바꾼다. */
    private var lodEncoder: ImageLodEncoder = TestEncodedImageLodEncoder

    private val a4Center = PointEMU(Emu(3_780_000L), Emu(5_346_000L))
    private val a5Center = PointEMU(Emu(2_664_000L), Emu(3_780_000L))

    @Before
    fun setUp() {
        Dispatchers.resetMain()

        layoutEngine = LayoutEngineImpl(
            textMeasurement = MockTextMeasurement(),
            lineBreaker = MockSingleLineBreaker(),
            cacheConfig = LayoutCacheConfig.default(),
            formulaFonts = TestFormulaFonts,
            logger = NoOpLogger
        )
        editorViewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(
                layoutEngine = layoutEngine,
                undoStack = DefaultUndoStack(bufferWindowMs = 0L),
                pageTranslation = DefaultElementPageTranslation()
            ),
            initialDocument = a4AndA5Document(),
            initialBodies = TestBodies.store
        )
        contentResolver = mockk(relaxed = true)
        imageViewModel = ImageViewModel(
            imageEngine = ImageEngineImpl(),
            editorViewModel = editorViewModel,
            contentResolver = contentResolver,
            imageIntake = intake,
            imageLodEncoder = ImageLodEncoder { lodEncoder.encode(it) },
            placement = DefaultElementPagePlacement(),
            cropGeometry = DefaultImageCropGeometry()
        )
    }

    // ========================================================================
    // 준비
    // ========================================================================

    @Test
    fun `준비 - 성공하면 배치 모드가 되고 원본 크기를 한 번 환산해 두며 문서는 바뀌지 않는다`() {
        val prepared = prepare(readableUri(byteArrayOf(1, 2, 3)))

        assertThat(prepared).isEqualTo(PlacementPrepareResult.PREPARED)
        val pending = imageViewModel.pendingPlacement.value!!
        assertThat(pending.natural).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(19_507_200L), Emu(14_630_400L)))
        assertThat(pending.mimeType).isEqualTo("image/png")
        assertThat(editorViewModel.bodies.peek(pending.body)!!.bytes.contentEquals(MediaBytes(byteArrayOf(1, 2, 3)))).isTrue()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.PLACING)
        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
    }

    /**
     * 긴 변이 상한(2048 px)을 넘는 이미지는 긴 변을 2048 로 줄인 픽셀 크기로 원본 크기를 정한다 — 4100 × 3000 px 는
     * 2048 × 1498 px(축척 2048 / 4100 의 Float 곱 뒤 버림), @ 96 dpi(9,525 EMU/px) 로 19,507,200 × 14,268,450 EMU.
     */
    @Test
    fun `준비 - 긴 변이 상한을 넘는 이미지는 줄인 픽셀 크기로 원본 크기를 정한다`() {
        intake.pixelSize = PixelSize(4100, 3000)

        prepare(readableUri(byteArrayOf(1, 2, 3)))

        assertThat(imageViewModel.pendingPlacement.value!!.natural).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(19_507_200L), Emu(14_268_450L)))
    }

    /**
     * 원본 크기는 기기 화면 밀도와 무관한 고정 96 dpi 로 환산한다 — ViewModel 은 dpi 를 받지 않는다(생성 인자에 dpi 가
     * 없다). 이 테스트는 환산 값과 삽입 사각형만 잰다. 300 × 200 px 는 본문 영역 안이라 맞춤 없이
     * 2,857,500 × 1,905,000 EMU(300 · 200 × 9,525)로 들어가고, A4 중심(3,780,000, 5,346,000)에 놓으면
     * left = 3,780,000 − 1,428,750, top = 5,346,000 − 952,500 이다.
     */
    @Test
    fun `G1 준비 - 원본 크기는 고정 96 dpi 로 환산해 본문 맞춤 아래 이미지도 그 크기로 들어간다`() {
        intake.pixelSize = PixelSize(300, 200)

        prepare(readableUri(byteArrayOf(1, 2, 3)))
        assertThat(imageViewModel.pendingPlacement.value!!.natural).isEqualTo(RectEMU(Emu(0L), Emu(0L), Emu(2_857_500L), Emu(1_905_000L)))

        imageViewModel.commitPlacement(a4PageId, a4Center, layoutEngine)

        val inserted = overlaysOf(a4PageId).single() as ImageElement
        assertThat(inserted.bounds).isEqualTo(RectEMU(Emu(2_351_250L), Emu(4_393_500L), Emu(5_208_750L), Emu(6_298_500L)))
    }

    /** 대조 — 본문보다 큰 이미지(2048 × 1536 px)는 환산 dpi 와 무관하게 본문 폭 4,680,000 EMU 에 맞춰 들어간다. */
    @Test
    fun `G1 대조 - 본문보다 큰 이미지는 본문 폭으로 들어간다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))

        imageViewModel.commitPlacement(a4PageId, a4Center, layoutEngine)

        val inserted = overlaysOf(a4PageId).single() as ImageElement
        assertThat(inserted.bounds.width).isEqualTo(Emu(4_680_000L))
    }

    /**
     * 원본의 MIME 과 원본 키 확장자는 수용 포트가 바이트로 판별한 형식에서 나온다 — 문서 선택기(ContentResolver)가 알려 준
     * MIME 은 쓰지 않는다. 선택기가 `image/jpeg` 라고 해도 수용 포트가 PNG 로 받아들였으면 `image/png` · `.png` 다.
     */
    @Test
    fun `G5 준비 - MIME 과 확장자는 선택기가 알려 준 값이 아니라 수용 포트의 형식이다`() {
        val uri = readableUri(byteArrayOf(1, 2, 3))
        every { contentResolver.getType(uri) } returns "image/jpeg"
        intake.format = MediaFormat.PNG

        prepare(uri)

        val pending = imageViewModel.pendingPlacement.value!!
        assertThat(pending.mimeType).isEqualTo("image/png")
        assertThat(pending.body.raw).endsWith(".png")
    }

    /** 대조 — 수용 포트가 JPEG 로 받아들이면 `image/jpeg` · `.jpg` 다(선택기 값과 같아도 근거는 수용 포트). */
    @Test
    fun `G5 대조 - 수용 포트가 JPEG 면 image jpeg 와 jpg 다`() {
        val uri = readableUri(byteArrayOf(1, 2, 3))
        every { contentResolver.getType(uri) } returns "image/jpeg"
        intake.format = MediaFormat.JPEG

        prepare(uri)

        val pending = imageViewModel.pendingPlacement.value!!
        assertThat(pending.mimeType).isEqualTo("image/jpeg")
        assertThat(pending.body.raw).endsWith(".jpg")
    }

    @Test
    fun `준비 - 수용 포트가 받아들이지 않으면 배치 모드에 들어가지 않는다`() {
        intake.reject = true

        val prepared = prepare(readableUri(byteArrayOf(1, 2, 3)))

        assertThat(prepared).isEqualTo(PlacementPrepareResult.UNREADABLE)
        assertThat(imageViewModel.pendingPlacement.value).isNull()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.IDLE)
    }

    /**
     * 고른 순간 LOD 를 만들 수 없으면(크기는 읽혔지만 전체 디코드가 실패) 받아들이지 못한 것이다 — 원본 키를 발급하지 않아
     * 원본이 고정되지 않고(고정 원본 무게 합이 그대로), 이전 대기 이미지도 그대로다. 고정 여부는 테스트 지역 저장소의
     * [MemoryBodyStore.pinnedBytes] 로 잰다(키가 발급되지 않으므로 키로는 조회할 수 없다).
     */
    @Test
    fun `G6 준비 - LOD 를 만들 수 없으면 받아들이지 못하고 원본을 고정하지 않는다`() {
        val store = MemoryBodyStore()
        val localViewModel = imageViewModelOver(store)
        localViewModel.prepareAndAwait(readableUri(byteArrayOf(1, 2, 3)))
        val first = localViewModel.pendingPlacement.value!!
        val pinnedBefore = store.pinnedBytes()
        lodEncoder = TestImageLodEncoder

        val result = localViewModel.prepareAndAwait(readableUri(byteArrayOf(7, 8, 9, 10)))

        assertThat(result).isEqualTo(PlacementPrepareResult.UNREADABLE)
        assertThat(store.pinnedBytes()).isEqualTo(pinnedBefore)
        assertThat(localViewModel.pendingPlacement.value).isSameInstanceAs(first)
        assertThat(localViewModel.insertMode.value).isEqualTo(ImageInsertMode.PLACING)
    }

    /** 대조 — 같은 저장소에서 LOD 를 만들 수 있는 이미지를 고르면 받아들여 원본이 고정된다(고정 무게 합이 는다). */
    @Test
    fun `G6 대조 - LOD 를 만들 수 있으면 받아들여 원본을 고정한다`() {
        val store = MemoryBodyStore()
        val localViewModel = imageViewModelOver(store)
        val pinnedBefore = store.pinnedBytes()

        val result = localViewModel.prepareAndAwait(readableUri(byteArrayOf(7, 8, 9, 10)))

        assertThat(result).isEqualTo(PlacementPrepareResult.PREPARED)
        assertThat(store.pinnedBytes()).isGreaterThan(pinnedBefore)
    }

    @Test
    fun `준비 - 읽지 못하면 배치 모드에 들어가지 않는다`() {
        val prepared = prepare(unreadableUri())

        assertThat(prepared).isEqualTo(PlacementPrepareResult.UNREADABLE)
        assertThat(imageViewModel.pendingPlacement.value).isNull()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.IDLE)
        assertThat(imageViewModel.placementGhost.value).isNull()
    }

    @Test
    fun `준비 - 배치 중 다시 고른 이미지를 읽지 못하면 이전 대기 이미지를 그대로 둔다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        val first = imageViewModel.pendingPlacement.value!!

        val prepared = prepare(unreadableUri())

        assertThat(prepared).isEqualTo(PlacementPrepareResult.UNREADABLE)
        assertThat(imageViewModel.pendingPlacement.value).isEqualTo(first)
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.PLACING)
        assertThat(imageViewModel.pendingPlacement.value!!.body).isSameInstanceAs(first.body)
    }

    @Test
    fun `준비 - 배치 중 다시 고른 이미지를 읽으면 그 이미지로 교체한다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        val first = imageViewModel.pendingPlacement.value!!

        prepare(readableUri(byteArrayOf(7, 8)))

        val second = imageViewModel.pendingPlacement.value!!
        assertThat(second.body.raw).isNotEqualTo(first.body.raw)
        assertThat(editorViewModel.bodies.peek(second.body)!!.bytes.contentEquals(MediaBytes(byteArrayOf(7, 8)))).isTrue()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.PLACING)
    }

    // ========================================================================
    // 고스트와 확정 — 같은 입력이면 같은 사각형
    // ========================================================================

    @Test
    fun `고스트 - A4 중앙을 누르면 본문 폭에 맞춘 사각형이 그 점을 중심으로 놓인다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))

        imageViewModel.updatePlacementGhost(a4PageId, a4Center, layoutEngine)

        val ghost = imageViewModel.placementGhost.value!!
        assertThat(ghost.pageId).isEqualTo(a4PageId)
        assertThat(ghost.element.bounds).isEqualTo(RectEMU(Emu(1_440_000L), Emu(3_591_000L), Emu(6_120_000L), Emu(7_101_000L)))
        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
    }

    @Test
    fun `고스트 - 크기가 다른 페이지로 옮기면 그 페이지 본문으로 다시 맞춘다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))

        imageViewModel.updatePlacementGhost(a5PageId, a5Center, layoutEngine)

        val ghost = imageViewModel.placementGhost.value!!
        assertThat(ghost.pageId).isEqualTo(a5PageId)
        assertThat(ghost.element.bounds).isEqualTo(RectEMU(Emu(1_440_000L), Emu(2_862_000L), Emu(3_888_000L), Emu(4_698_000L)))
    }

    @Test
    fun `확정 - 누른 페이지에 고스트와 같은 사각형으로 들어가고 배치 모드가 끝나며 새 이미지가 선택된다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        val pendingMedia = imageViewModel.pendingPlacement.value!!.body
        val referenceKey = pendingMedia.raw
        imageViewModel.updatePlacementGhost(a4PageId, a4Center, layoutEngine)

        imageViewModel.commitPlacement(a4PageId, a4Center, layoutEngine)

        val inserted = overlaysOf(a4PageId).single() as ImageElement
        assertThat(inserted.bounds).isEqualTo(RectEMU(Emu(1_440_000L), Emu(3_591_000L), Emu(6_120_000L), Emu(7_101_000L)))
        assertThat(inserted.body.raw).isEqualTo(referenceKey)
        // 대기 이미지의 원본 키가 그대로 문서 element 에 실리고, 그 원본은 고른 바이트다.
        assertThat(inserted.body).isSameInstanceAs(pendingMedia)
        assertThat(inserted.mediaBytes.contentEquals(MediaBytes(byteArrayOf(1, 2, 3)))).isTrue()
        assertThat(overlaysOf(a5PageId)).isEmpty()
        assertThat(imageViewModel.pendingPlacement.value).isNull()
        assertThat(imageViewModel.placementGhost.value).isNull()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.IDLE)
        assertThat(imageViewModel.selectedImageId.value).isEqualTo(inserted.id)
    }

    @Test
    fun `확정 - 커서가 없는 다른 페이지를 누르면 그 페이지에 그 페이지 본문으로 맞춘 사각형으로 들어간다`() {
        // 전제 — 커서는 A4 페이지 문단에 있다. 대상이 커서 페이지가 아니라 누른 페이지임을 이 조건이 가른다.
        val a4Paragraphs = (editorViewModel.document.value.pages.single { it.id == a4PageId } as PermanentPage)
            .flow.paragraphs.map { it.id }
        assertThat(a4Paragraphs).contains(editorViewModel.cursor.value.paragraphId)
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        imageViewModel.updatePlacementGhost(a5PageId, a5Center, layoutEngine)

        imageViewModel.commitPlacement(a5PageId, a5Center, layoutEngine)

        val inserted = overlaysOf(a5PageId).single() as ImageElement
        assertThat(inserted.bounds).isEqualTo(RectEMU(Emu(1_440_000L), Emu(2_862_000L), Emu(3_888_000L), Emu(4_698_000L)))
        assertThat(overlaysOf(a4PageId)).isEmpty()
        assertThat(imageViewModel.selectedImageId.value).isEqualTo(inserted.id)
    }

    @Test
    fun `확정 - Undo 1회로 삽입이 사라진다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        imageViewModel.commitPlacement(a4PageId, a4Center, layoutEngine)
        assertThat(overlaysOf(a4PageId)).hasSize(1)

        editorViewModel.undo()

        assertThat(overlaysOf(a4PageId)).isEmpty()
    }

    @Test
    fun `확정 - 대상 페이지가 문서에 없으면 넣지 않고 배치 모드를 유지한다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        imageViewModel.updatePlacementGhost(a4PageId, a4Center, layoutEngine)

        imageViewModel.commitPlacement(PageId.generate(), a4Center, layoutEngine)

        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
        assertThat(imageViewModel.placementGhost.value).isNull()
        assertThat(imageViewModel.pendingPlacement.value).isNotNull()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.PLACING)
    }

    // ========================================================================
    // 취소
    // ========================================================================

    @Test
    fun `취소 - 배치 모드를 끝내고 대기 이미지와 고스트를 놓으며 문서는 바뀌지 않는다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        imageViewModel.updatePlacementGhost(a4PageId, a4Center, layoutEngine)

        imageViewModel.cancelPlacement()

        assertThat(imageViewModel.pendingPlacement.value).isNull()
        assertThat(imageViewModel.placementGhost.value).isNull()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.IDLE)
        assertThat(editorViewModel.documentVersion.value).isEqualTo(0L)
    }

    /** 대기 이미지 · 고스트를 세운 뒤 그 원본 키와 원본 바이트의 약한 참조만 돌려준다 (강한 참조는 이 함수 밖으로 나가지 않는다). */
    private fun prepareWithGhostAndReferences(): Pair<WeakReference<MediaBodyKey>, WeakReference<MediaBytes>> {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        imageViewModel.updatePlacementGhost(a4PageId, a4Center, layoutEngine)
        val key = imageViewModel.pendingPlacement.value!!.body
        assertThat(imageViewModel.placementGhost.value!!.element.body).isSameInstanceAs(key)
        return WeakReference(key) to WeakReference(editorViewModel.bodies.peek(key)!!.bytes)
    }

    @Test
    fun `G4 취소 - 대기 이미지와 고스트를 놓으면 고른 이미지의 원본 키와 바이트가 해제된다`() {
        val (key, bytes) = prepareWithGhostAndReferences()

        imageViewModel.cancelPlacement()

        assertWithMessage("배치를 취소했는데 고른 이미지의 원본 키가 해제되지 않았다 — 문서 밖 보유가 남아 있다")
            .that(ReachabilityProbe.awaitCollected(key)).isTrue()
        // 본문 저장소는 풀린 키의 항목을 다음 접근에서 정리한다 — 기다리는 동안 저장소를 읽어 정리를 일으킨다.
        assertWithMessage("원본 키가 풀린 뒤 저장소를 읽었는데 고른 이미지의 바이트가 해제되지 않았다")
            .that(ReachabilityProbe.awaitCollected(bytes) { editorViewModel.bodies.peek(BodyKey.newStroke()) }).isTrue()
    }

    @Test
    fun `G4 대조 - 배치 중에는 고른 이미지의 원본 키와 바이트가 해제되지 않는다`() {
        val (key, bytes) = prepareWithGhostAndReferences()

        assertThat(ReachabilityProbe.awaitCollected(key)).isFalse()
        editorViewModel.bodies.peek(BodyKey.newStroke())
        assertThat(ReachabilityProbe.awaitCollected(bytes)).isFalse()
    }

    @Test
    fun `취소 - ViewModel 이 버려지면 대기 이미지와 고스트를 놓는다`() {
        prepare(readableUri(byteArrayOf(1, 2, 3)))
        imageViewModel.updatePlacementGhost(a4PageId, a4Center, layoutEngine)
        assertThat(imageViewModel.placementGhost.value).isNotNull()
        val viewModelStore = ViewModelStore()
        viewModelStore.put("image", imageViewModel)

        viewModelStore.clear()

        assertThat(imageViewModel.pendingPlacement.value).isNull()
        assertThat(imageViewModel.placementGhost.value).isNull()
    }

    @Test
    fun `취소 - 읽는 중에 취소한 읽기가 늦게 끝나도 그 뒤에 시작한 읽기와 그 읽기의 취소를 덮지 않는다`() {
        val first = BlockingUri(byteArrayOf(1, 2, 3))
        val second = BlockingUri(byteArrayOf(7, 8))
        val firstDone = CountDownLatch(1)
        val secondDone = CountDownLatch(1)
        var firstResult: PlacementPrepareResult? = null
        var secondResult: PlacementPrepareResult? = null

        // 첫 읽기가 IO 에서 멈춘 채 취소되고, 다시 고른 둘째 읽기가 IO 에서 멈춘다.
        imageViewModel.prepareImagePlacement(first.uri) { firstResult = it; firstDone.countDown() }
        first.awaitStarted()
        imageViewModel.cancelPlacement()
        imageViewModel.prepareImagePlacement(second.uri) { secondResult = it; secondDone.countDown() }
        second.awaitStarted()

        // 취소된 첫 읽기가 이제야 끝난다 — 둘째 읽기는 여전히 읽는 중이다.
        first.release()
        awaitPrepared(firstDone)
        // 취소된 읽기의 결과는 취소다(받아들이지 못함이 아니다 — 편집 화면이 알리지 않는다).
        assertThat(firstResult).isEqualTo(PlacementPrepareResult.CANCELLED)
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.INSERTING)

        // 둘째 읽기를 취소하면, 그 읽기가 끝나도 배치 모드에 들어가지 않고 바이트도 남지 않는다.
        imageViewModel.cancelPlacement()
        second.release()
        awaitPrepared(secondDone)
        assertThat(secondResult).isEqualTo(PlacementPrepareResult.CANCELLED)
        assertThat(imageViewModel.pendingPlacement.value).isNull()
        assertThat(imageViewModel.insertMode.value).isEqualTo(ImageInsertMode.IDLE)
        assertThat(imageViewModel.placementGhost.value).isNull()
    }

    // ========================================================================
    // helpers
    // ========================================================================

    /** IO 에서 바이트를 열다가 [release] 전까지 멈추는 Uri — 읽는 도중의 취소를 재현한다. */
    private inner class BlockingUri(bytes: ByteArray) {
        val uri: Uri = mockk(relaxed = true)
        private val started = CountDownLatch(1)
        private val gate = CountDownLatch(1)

        init {
            every { contentResolver.openInputStream(uri) } answers {
                started.countDown()
                gate.await(5L, TimeUnit.SECONDS)
                ByteArrayInputStream(bytes)
            }
        }

        fun awaitStarted() {
            check(started.await(5L, TimeUnit.SECONDS)) { "읽기가 IO 에서 시작되지 않았다" }
        }

        fun release() {
            gate.countDown()
        }
    }

    /** 이 테스트의 [imageViewModel] 로 [prepareAndAwait]. */
    private fun prepare(uri: Uri): PlacementPrepareResult = imageViewModel.prepareAndAwait(uri)

    /** [store] 를 본문 저장소로 쓰는 편집 세션 위의 새 이미지 ViewModel — 수용 포트 · LOD 인코더는 이 테스트의 것을 쓴다. */
    private fun imageViewModelOver(store: MemoryBodyStore): ImageViewModel = ImageViewModel(
        imageEngine = ImageEngineImpl(),
        editorViewModel = EditorViewModel(
            editorEngine = EditorEngineImpl(layoutEngine = layoutEngine, undoStack = DefaultUndoStack(bufferWindowMs = 0L), pageTranslation = DefaultElementPageTranslation()),
            initialDocument = a4AndA5Document(),
            initialBodies = store
        ),
        contentResolver = contentResolver,
        imageIntake = intake,
        imageLodEncoder = ImageLodEncoder { lodEncoder.encode(it) },
        placement = DefaultElementPagePlacement(),
        cropGeometry = DefaultImageCropGeometry()
    )

    /** 이 ViewModel 로 준비를 시작하고 IO 홉 뒤 main 작업까지 끝날 때까지 main 루퍼를 돌린다. 완료 콜백 값을 돌려준다. */
    private fun ImageViewModel.prepareAndAwait(uri: Uri): PlacementPrepareResult {
        var result: PlacementPrepareResult? = null
        val done = CountDownLatch(1)
        prepareImagePlacement(uri) {
            result = it
            done.countDown()
        }
        awaitPrepared(done)
        return result!!
    }

    private fun awaitPrepared(done: CountDownLatch) {
        assertThat(Looper.myLooper()).isEqualTo(Looper.getMainLooper())
        val deadline = System.currentTimeMillis() + 5_000L
        while (done.count > 0L) {
            check(System.currentTimeMillis() < deadline) { "prepareImagePlacement 가 시간 안에 끝나지 않았다" }
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5L)
        }
    }

    private fun readableUri(bytes: ByteArray): Uri {
        val uri = mockk<Uri>(relaxed = true)
        every { contentResolver.openInputStream(uri) } answers { ByteArrayInputStream(bytes) }
        return uri
    }

    private fun unreadableUri(): Uri {
        val uri = mockk<Uri>(relaxed = true)
        every { contentResolver.openInputStream(uri) } returns null
        return uri
    }

    private fun overlaysOf(pageId: PageId) =
        (editorViewModel.document.value.pages.single { it.id == pageId } as PermanentPage).overlays

    /** A4 PermanentPage 와 A5 PermanentPage — 둘 다 기본 여백 40 mm, 빈 문단 하나. */
    private fun a4AndA5Document(): Document = Document(
        id = DocumentId.generate(),
        pages = listOf(
            emptyPage(a4PageId, PageSettings(pageSize = PageSize.A4)),
            emptyPage(a5PageId, PageSettings(pageSize = PageSize.A5))
        ),
        metadata = null
    )

    private fun emptyPage(id: PageId, settings: PageSettings) = PermanentPage(
        id = id,
        pageSettings = settings,
        overlays = emptyList(),
        flow = TextFlow(
            paragraphs = listOf(
                Paragraph(
                    id = ParagraphId.generate(),
                    format = ParagraphFormat(),
                    runs = listOf(Run(id = RunId.generate(), text = "", format = TextFormat()))
                )
            )
        ),
        ephemeralPageIds = emptyList()
    )
}
