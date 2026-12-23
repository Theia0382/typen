package com.starpiece.typen.renderbaseline

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.pdf.PdfDocument
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import java.io.OutputStream

/**
 * [PdfDocument] 대역 — PDF 쪽을 비트맵으로 받아, 실제 내보내기 코드가 그린 것을 화소로 볼 수 있게 한다.
 *
 * 호스트의 네이티브 그래픽에는 PDF 기록기가 없어 실제 [PdfDocument] 는 만들자마자 닫힌 상태로 읽힌다. 이 대역은 쪽마다
 * [PIXELS_PER_POINT] 배 크기의 투명 비트맵을 주고, 끝낸 쪽만 [writeTo] 에서 결과로 옮긴다 — 쪽을 끝내지 않거나 문서를 쓰지
 * 않으면 [written] 에 나타나지 않는다. PDF 파일의 글꼴 임베딩 · 벡터 출력은 보지 않는다.
 *
 * `close` 는 대역하지 않는다. 실제 구현은 네이티브 핸들이 0 이면 자원 표지를 닫지 않으므로 [nativeCreateDocument] 가 0 이 아닌
 * 값을 준다.
 *
 * 쓰는 테스트가 `@Config(shadows = …)` 로 등록하고, 테스트마다 [clear] 로 결과를 비운다(Robolectric 은 이렇게 등록한 대역의
 * 정적 상태를 지우지 않는다).
 */
@Implements(PdfDocument::class)
internal class BitmapPdfDocumentShadow {

    private var open: Pair<PdfDocument.Page, Bitmap>? = null
    private val finished = mutableListOf<Bitmap>()

    @Implementation
    fun nativeCreateDocument(): Long = 1L

    @Implementation
    fun startPage(info: PdfDocument.PageInfo): PdfDocument.Page {
        check(open == null) { "앞 쪽을 끝내기 전에 새 쪽을 시작했다" }
        val bitmap = Bitmap.createBitmap(
            info.pageWidth * PIXELS_PER_POINT, info.pageHeight * PIXELS_PER_POINT, Bitmap.Config.ARGB_8888,
        )
        val canvas = Canvas(bitmap).apply { scale(PIXELS_PER_POINT.toFloat(), PIXELS_PER_POINT.toFloat()) }
        val page = PdfDocument.Page::class.java
            .getDeclaredConstructor(Canvas::class.java, PdfDocument.PageInfo::class.java)
            .apply { isAccessible = true }
            .newInstance(canvas, info)
        open = page to bitmap
        return page
    }

    @Implementation
    fun finishPage(page: PdfDocument.Page) {
        val (started, bitmap) = checkNotNull(open) { "시작하지 않은 쪽을 끝냈다" }
        check(started === page) { "시작한 쪽이 아닌 쪽을 끝냈다" }
        finished += bitmap
        open = null
    }

    @Implementation
    fun writeTo(@Suppress("UNUSED_PARAMETER") out: OutputStream) {
        check(open == null) { "끝내지 않은 쪽이 있다" }
        writtenPages += finished
    }

    companion object {
        /** PDF 의 1 pt 를 그리는 화소 수 — 72 dpi 그대로면 작은 글자의 획이 화소에 뭉갠다. */
        private const val PIXELS_PER_POINT = 2

        private val writtenPages = mutableListOf<Bitmap>()

        /** 문서로 쓴 쪽의 그림 — 쓴 순서. */
        val written: List<Bitmap> get() = writtenPages

        fun clear() = writtenPages.clear()
    }
}
