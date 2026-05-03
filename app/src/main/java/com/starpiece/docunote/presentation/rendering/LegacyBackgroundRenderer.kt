package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.Log
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.PageInfo

/**
 * 용지 배경 렌더링 전담 클래스 (Legacy)
 *
 * 책임:
 * - 그림자, 용지, 테두리 렌더링
 * - 다중 페이지 배경 렌더링 (DOCUNOTE-115 Stage 6)
 * - Paint 객체 캐싱 (클래스 레벨)
 * - 단일 책임: 배경 렌더링만
 *
 * DRY 원칙 준수:
 * - RenderingPipeline과 TextLayer에서 공통으로 사용
 * - 배경 렌더링 로직이 이 클래스에만 존재
 *
 * GC 최적화:
 * - Paint 객체를 클래스 레벨로 캐싱
 * - 매 프레임 Paint 생성 제거 (360개/초 → 0개/초)
 *
 * Thread-Safety:
 * - 불필요: UI Thread에서만 호출됨
 *
 * 다중 페이지 렌더링 (DOCUNOTE-115 Stage 6):
 * - LayoutEngine.getPages()에서 PageInfo 목록을 받아 각 페이지마다 배경 렌더링
 * - Phase 1에서는 gap 없이 연속 렌더링 (테두리/그림자로 페이지 구분)
 * - 문서 좌표(EMU)와 렌더링 좌표(Pixel)가 동일하게 유지됨
 * - 각 페이지 하단에 페이지 번호 표시 ("N / Total" 형태)
 *
 * # DOCUNOTE-157 Stage 2 (UDQ-7 = A) — Legacy rename
 *
 * 본 클래스는 Renderer Pipeline 재설계 (DOCUNOTE-157) 의 임시 호환 레이어이다.
 * 동일 패키지의 신규 [BackgroundRenderer] interface 와의 이름 충돌을 해소하기 위해
 * `LegacyBackgroundRenderer` 로 임시 rename 되었으며, Stage 6 영역에서 최종 폐기 예정이다.
 *
 * - 신규 sub-renderer interface: [BackgroundRenderer]
 * - 사용처: `RenderingPipeline`, `ViewModelModule`,
 *   `ThumbnailRenderingStackFactory`, `PdfRenderingStackFactory`
 *   (Stage 6 영역에서 신규 impl 로 일괄 교체 예정).
 *
 * @property positionCalculator 좌표 변환기 (DPI 조회용)
 */
class LegacyBackgroundRenderer(
    private val positionCalculator: PositionCalculator
) {
    companion object {
        private const val TAG = "LegacyBackgroundRenderer"

        // ─────────────────────────────────────────────────────────────────────
        // 페이지 배경 렌더링 SSoT (DOCUNOTE-146 Stage 6 도입, Stage 8 KDoc 보강)
        //
        // BackgroundRenderer 본문과 외부 (RenderingPipeline 의 fallback 로직 등)
        // 에서 동일한 시각 결과를 보장하기 위한 단일 진실 공급원.
        //
        // # 정책
        //
        // - **하드코딩 금지**: 직접 hex 리터럴 ("#CCCCCC" 등) / magic number (4f, 8f 등)
        //   사용 시 Code Review 차단. 본 const 를 통해서만 참조.
        // - **단일 변경점**: 색상 / 치수 변경 시 본 companion 1 곳만 수정.
        // - **변경 시 영향**: 화면 (Editor) 페이지 배경 + 썸네일 (Library) 배경 +
        //   PDF Export 페이지 배경 시각 결과 모두 영향.
        //
        // # 호출처
        //
        // - [BackgroundRenderer] 본문 (Paint 초기화 / 렌더링)
        // - [com.starpiece.docunote.presentation.rendering.RenderingPipeline] fallback 분기
        //   (SHADOW_COLOR_HEX / BORDER_COLOR_HEX 참조)
        // ─────────────────────────────────────────────────────────────────────

        /**
         * 페이지 그림자 오프셋 (px)
         *
         * 페이지 카드 시각적 부유 효과를 위한 그림자 위치 오프셋.
         * Material Design elevation 4dp 와 유사한 시각 거리.
         */
        const val SHADOW_OFFSET_PX = 4f

        /**
         * 페이지 번호 padding (px)
         *
         * 페이지 하단 여백 안쪽에서 페이지 번호 텍스트가 띄워지는 거리.
         */
        const val PAGE_NUMBER_PADDING_PX = 8f

        /**
         * 페이지 번호 textSize (px)
         */
        const val PAGE_NUMBER_TEXT_SIZE_PX = 24f

        /**
         * 페이지 테두리 stroke 두께 (px)
         */
        const val BORDER_STROKE_WIDTH_PX = 1f

        /**
         * 페이지 그림자 색상 (hex)
         *
         * # DRY 정책 (DOCUNOTE-146 Stage 6)
         *
         * 본 색상은 `RenderingPipeline` fallback 로직에서도 사용된다.
         * 외부 사용처는 본 const 를 참조하며, 직접 hex 리터럴 (`"#CCCCCC"`) 사용 금지.
         *
         * @see RenderingPipeline.renderPageBackground (fallback 분기)
         */
        const val SHADOW_COLOR_HEX = "#CCCCCC"

        /**
         * 페이지 테두리 색상 (hex)
         *
         * # DRY 정책 (DOCUNOTE-146 Stage 6)
         *
         * 본 색상은 `RenderingPipeline` fallback 로직에서도 사용된다.
         * 외부 사용처는 본 const 를 참조하며, 직접 hex 리터럴 (`"#DDDDDD"`) 사용 금지.
         *
         * @see RenderingPipeline.renderPageBackground (fallback 분기)
         */
        const val BORDER_COLOR_HEX = "#DDDDDD"

        /**
         * 페이지 번호 색상 (hex)
         *
         * 본 색상은 현재 BackgroundRenderer 내부에서만 사용. 외부 위임 시 본 const 참조.
         */
        const val PAGE_NUMBER_COLOR_HEX = "#AAAAAA"
    }

    /**
     * 실제 화면 DPI
     *
     * DOCUNOTE-146 Stage 2: `PositionCalculator.getDPI()` 인터페이스 활용.
     * cast 패턴 제거 (DIP 충실). default implementation 이 fallback 보장.
     */
    private val actualDPI: Float by lazy {
        positionCalculator.getDPI()
    }

    /**
     * 그림자 Paint (캐싱)
     *
     * DOCUNOTE-146 Stage 6: 색상 SSoT (`SHADOW_COLOR_HEX`) 사용.
     */
    private val shadowPaint = Paint().apply {
        color = Color.parseColor(SHADOW_COLOR_HEX)
        style = Paint.Style.FILL
    }

    /**
     * 용지 Paint (캐싱)
     */
    private val pagePaint = Paint().apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    /**
     * 테두리 Paint (캐싱)
     *
     * DOCUNOTE-146 Stage 6: 색상/stroke SSoT (`BORDER_COLOR_HEX`, `BORDER_STROKE_WIDTH_PX`) 사용.
     */
    private val borderPaint = Paint().apply {
        color = Color.parseColor(BORDER_COLOR_HEX)
        style = Paint.Style.STROKE
        strokeWidth = BORDER_STROKE_WIDTH_PX
    }

    /**
     * 페이지 번호 텍스트 Paint (캐싱)
     *
     * DOCUNOTE-115 Stage 6: 각 페이지 하단에 페이지 번호 표시용
     * DOCUNOTE-146 Stage 6: 색상/textSize SSoT (`PAGE_NUMBER_COLOR_HEX`, `PAGE_NUMBER_TEXT_SIZE_PX`) 사용.
     */
    private val pageNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor(PAGE_NUMBER_COLOR_HEX)
        textSize = PAGE_NUMBER_TEXT_SIZE_PX
        textAlign = Paint.Align.CENTER
    }

    /**
     * 다중 페이지 배경 렌더링
     *
     * 모든 페이지에 대해 그림자 + 용지 + 테두리를 렌더링한다.
     * Phase 1에서는 gap 없이 연속 렌더링하며, 테두리/그림자로 페이지를 구분한다.
     *
     * 좌표계 설계 (Planning 7.2):
     * - 문서 좌표(EMU)에 gap을 포함하지 않는다.
     * - 문서 좌표와 렌더링 좌표가 완전히 동일하다 (변환 로직 불필요).
     * - hit test, 커서 계산에 gap 보정이 불필요하다.
     *
     * @param canvas 렌더링 대상
     * @param pages 페이지 정보 목록 (LayoutEngine.getPages())
     * @param pageWidthEMU 페이지 너비 (EMU)
     */
    fun renderMultiPageBackground(
        canvas: Canvas,
        pages: List<PageInfo>,
        pageWidthEMU: Int
    ) {
        if (pages.isEmpty()) return

        val pageWidthPx = CoordinateSystem.emuToPixel(pageWidthEMU, actualDPI)
        val pageLeft = 0f
        val shadowOffset = SHADOW_OFFSET_PX
        val totalPageCount = pages.last().pageNumber

        for (page in pages) {
            val pageTopPx = CoordinateSystem.emuToPixel(page.pageOffsetY, actualDPI)
            val pageHeightPx = CoordinateSystem.emuToPixel(page.pageHeight, actualDPI)

            // 1. 그림자
            canvas.drawRect(
                pageLeft + shadowOffset,
                pageTopPx + shadowOffset,
                pageLeft + pageWidthPx + shadowOffset,
                pageTopPx + pageHeightPx + shadowOffset,
                shadowPaint
            )

            // 2. 흰색 용지
            canvas.drawRect(
                pageLeft,
                pageTopPx,
                pageLeft + pageWidthPx,
                pageTopPx + pageHeightPx,
                pagePaint
            )

            // 3. 테두리
            canvas.drawRect(
                pageLeft,
                pageTopPx,
                pageLeft + pageWidthPx,
                pageTopPx + pageHeightPx,
                borderPaint
            )

            // 4. 페이지 번호 표시 (페이지 하단 중앙, 여백 영역)
            val pageNumberText = "${page.pageNumber} / $totalPageCount"
            val bottomMarginPx = pageTopPx + pageHeightPx
            // DOCUNOTE-146 Stage 6: PAGE_NUMBER_PADDING_PX (하단 여백 안쪽 거리, px)
            val pageNumberY = bottomMarginPx - PAGE_NUMBER_PADDING_PX
            val pageNumberX = pageLeft + pageWidthPx / 2f
            canvas.drawText(pageNumberText, pageNumberX, pageNumberY, pageNumberPaint)
        }

        Log.d(TAG, "renderMultiPageBackground() - ${pages.size} pages rendered (total=$totalPageCount)")
    }

    /**
     * 용지 배경 렌더링
     *
     * 회색 배경 위에 흰색 A4 용지를 렌더링합니다.
     *
     * @param canvas 렌더링 대상
     * @param document 문서 (PageSettings 조회용)
     *
     * 렌더링 순서:
     * 1. 그림자 (용지 아래 약간 오른쪽 아래)
     * 2. 흰색 용지
     * 3. 용지 테두리
     */
    fun renderPageBackground(canvas: Canvas, document: Document) {
        val section = document.sections.firstOrNull() ?: return
        val pageSettings = section.pageSettings

        // EMU → Pixel 변환
        val pageWidthPx = CoordinateSystem.emuToPixel(pageSettings.pageWidth, actualDPI)
        val pageHeightPx = CoordinateSystem.emuToPixel(pageSettings.pageHeight, actualDPI)

        // 용지 시작 위치 (MVP: 왼쪽 정렬)
        val pageLeft = 0f
        val pageTop = 0f
        val shadowOffset = SHADOW_OFFSET_PX

        // 1. 그림자 렌더링
        canvas.drawRect(
            pageLeft + shadowOffset,
            pageTop + shadowOffset,
            pageLeft + pageWidthPx + shadowOffset,
            pageTop + pageHeightPx + shadowOffset,
            shadowPaint
        )

        // 2. 흰색 용지 렌더링
        canvas.drawRect(
            pageLeft,
            pageTop,
            pageLeft + pageWidthPx,
            pageTop + pageHeightPx,
            pagePaint
        )

        // 3. 용지 테두리 렌더링
        canvas.drawRect(
            pageLeft,
            pageTop,
            pageLeft + pageWidthPx,
            pageTop + pageHeightPx,
            borderPaint
        )

        Log.d(TAG, "renderPageBackground() - rendered ${pageWidthPx}x${pageHeightPx}px (DPI=$actualDPI)")
    }
}
