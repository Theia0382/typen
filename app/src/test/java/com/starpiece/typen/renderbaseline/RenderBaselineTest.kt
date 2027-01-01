package com.starpiece.typen.renderbaseline

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertWithMessage
import com.starpiece.typen.document.Px
import com.starpiece.typen.document.model.ImageElement
import com.starpiece.typen.document.model.StrokeElement
import com.starpiece.typen.document.model.OpenedDocument
import com.starpiece.typen.viewport.PageFlowAxis
import com.starpiece.typen.viewport.TransformState
import com.starpiece.typen.core.rendering.RenderMediaContext
import com.starpiece.typen.core.rendering.RenderTarget
import com.starpiece.typen.document.storage.adapter.typen.serializer.DocumentSerializer
import com.starpiece.typen.document.OpenMode
import com.starpiece.typen.core.testing.BaseTest
import com.starpiece.typen.domain.export.PdfExporter
import com.starpiece.typen.domain.library.thumbnail.ThumbnailGenerator
import com.starpiece.typen.presentation.compose.screens.editor.EDITOR_SCOPE_QUALIFIER
import com.starpiece.typen.presentation.compose.screens.editor.EditorDependencies
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.koin.core.Koin
import org.koin.core.context.GlobalContext
import org.koin.core.parameter.parametersOf
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * 기준 문서를 PDF · 썸네일 · 화면으로 그려 저장소의 기준 그림과 화소까지 비교한다. 허용 오차가 없다.
 *
 * # 무엇을 말하는가
 *
 * 렌더 결과가 **달라졌는지**만 말한다. 기준 그림은 그때의 코드가 그린 결과라 옳다는 증거가 아니다. 실패가 의도한 변경이면 기준을
 * 갱신하고, 아니면 회귀다 — 절차는 `docs/QA/테스트전략.md` §13.
 *
 * # 경로
 *
 * 문서는 앱의 저장기로 열고, 세 매체는 앱이 시작한 Koin 에서 얻는다(Robolectric 이 [com.starpiece.typen.TypenApplication] 을
 * 띄운다) — 렌더러뿐 아니라 읽기와 결선이 틀어져도 드러난다.
 *
 * - PDF: 실제 내보내기 코드가 [BitmapPdfDocumentShadow] 위에 그린 쪽. 플랫폼이 쓰는 PDF 파일은 보지 않는다
 * - 썸네일: 생성기가 쓴 WebP 파일을 디코드한 화소. 손실 압축이라 작은 변화가 주변으로 번진다 — 정확한 자리는 PDF 그림이 알려 준다
 * - 화면: 편집 스코프의 파이프라인을 편집 캔버스와 같은 변환으로 부른 결과. Compose 합성과 파이프라인 밖 레이어(선택 · 핸들 ·
 *   caret · 페이지 테두리)는 보지 않는다
 */
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [BitmapPdfDocumentShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RenderBaselineTest : BaseTest() {

    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var koin: Koin
    private lateinit var opened: OpenedDocument

    @Before
    fun openDocument() {
        // 다른 JVM 이 문서를 쓰는 중일 수 있다 — 열기 전에 끝낸다
        assumeTrue("기준 문서를 다시 쓰는 실행이다", RenderBaselineFiles.update != RenderBaselineUpdate.DOCUMENT)
        BitmapPdfDocumentShadow.clear()
        koin = GlobalContext.get()
        opened = koin.get<DocumentSerializer>().open(RenderBaselineFiles.document, OpenMode.EDIT)
    }

    @After
    fun closeDocument() {
        BitmapPdfDocumentShadow.clear()
        if (::opened.isInitialized) opened.close()
    }

    @Test
    fun `PDF 쪽이 기준과 같다`() {
        runBlocking { koin.get<PdfExporter>().export(opened.document, opened.bodies, ByteArrayOutputStream()) }.getOrThrow()

        RenderBaselineImages("pdf").check(
            BitmapPdfDocumentShadow.written.withIndex().associate { (index, page) -> "pdf-${index + 1}" to page }
        )
    }

    @Test
    fun `썸네일이 기준과 같다`() {
        val file = File(temp.root, "thumbnail.webp")
        val generated = runBlocking { koin.get<ThumbnailGenerator>().generate(opened.document, opened.bodies, file) }
        assertWithMessage("썸네일 생성").that(generated).isTrue()

        RenderBaselineImages("thumbnail").check(mapOf("thumbnail" to BitmapFactory.decodeFile(file.path)))
    }

    /**
     * 화면은 원본이 메모리에 없으면 LOD 를, 있으면 원본을 그린다 — 두 경로를 같은 자리에서 모두 그린다.
     *
     * content px 는 dpi 240 에서 1 px = 3,810 EMU 다. 상하로 놓으면 3 쪽은 y 5,640.9 에서 시작해 높이가 1,398.4 이고, 간격
     * 14.2 뒤 4 쪽이 7,053.5 에서 시작한다. 좌우로 놓으면 2 ~ 4 쪽이 x 1,998.4 ~ 7,507.1 이다.
     */
    @Test
    fun `화면이 기준과 같다`() {
        val scope = koin.createScope("render-baseline", EDITOR_SCOPE_QUALIFIER)
        try {
            val editor: EditorDependencies = scope.get { parametersOf(opened.document) }
            val overlays = editor.document.pages.flatMap { it.overlays }
            val strokes = overlays.filterIsInstance<StrokeElement>().map { it.body }
            val images = overlays.filterIsInstance<ImageElement>().map { it.body }.distinct()
            fun residentCount() = strokes.count { opened.bodies.peek(it) != null } + images.count { opened.bodies.peek(it) != null }

            // 3 · 4 쪽의 경계(y 7,053.5)와 쪽의 가로 중심(x 992)이 화면 가운데
            val pageBoundary = TransformState(scale = 0.6f, offsetX = Px(192f), offsetY = Px(6_353f))

            assertWithMessage("LOD 로 그릴 때 메모리에 있는 원본").that(residentCount()).isEqualTo(0)
            val lod = drawScreen(editor, PageFlowAxis.VERTICAL, pageBoundary)

            runBlocking {
                opened.bodies.load(strokes + images)
                val loaded = images.associateWith { checkNotNull(opened.bodies.peek(it)) }
                editor.screenOriginalBitmaps.retain(loaded.keys)
                editor.screenOriginalBitmaps.awaitDecoded(loaded, opened.bodies)
            }
            assertWithMessage("원본으로 그릴 때 메모리에 있는 원본").that(residentCount()).isEqualTo(strokes.size + images.size)
            val original = drawScreen(editor, PageFlowAxis.VERTICAL, pageBoundary)

            // 화면 가운데가 (5,000, 1,403) — 1,403 은 가장 높은 쪽(A4)의 세로 중심
            val horizontal = drawScreen(editor, PageFlowAxis.HORIZONTAL, TransformState(scale = 0.25f, offsetX = Px(4_200f), offsetY = Px(703f)))

            RenderBaselineImages("screen").check(
                mapOf("screen-lod" to lod, "screen-original" to original, "screen-horizontal" to horizontal)
            )
        } finally {
            scope.close()
        }
    }

    private fun drawScreen(editor: EditorDependencies, axis: PageFlowAxis, transform: TransformState): Bitmap {
        val bitmap = Bitmap.createBitmap(SCREEN.width, SCREEN.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val (originX, originY) = transform.contentToScreen(Px(0f), Px(0f), Px(SCREEN.width / 2f), Px(SCREEN.height / 2f))
        canvas.translate(originX.value, originY.value)
        canvas.scale(transform.scale, transform.scale)
        editor.renderingPipeline.renderViewport(
            canvas = canvas,
            document = editor.document,
            viewportPages = editor.viewportCalculatorFor(axis).getPageViewports(editor.document, transform, SCREEN, SCREEN_DPI),
            mediaContext = RenderMediaContext(RenderTarget.Screen, SCREEN_DPI, opened.bodies),
        )
        return bitmap
    }

    private companion object {
        val SCREEN = IntSize(1600, 1400)

        /** PDF · 썸네일의 72 와도 하네스 기본 밀도의 160 과도 다르다 — 매체의 dpi 를 섞어 쓰면 드러난다. */
        const val SCREEN_DPI = 240f
    }
}
