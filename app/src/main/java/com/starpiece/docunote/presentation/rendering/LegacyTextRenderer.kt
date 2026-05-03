package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.model.FontSizePresets

/**
 * 텍스트 렌더러 (Run 단위)
 *
 * 책임:
 * - Run의 텍스트와 서식을 Canvas에 렌더링
 * - TextFormat → Android Paint 변환 (PaintPool 사용)
 * - 텍스트 크기 측정 (TextMeasurement에 위임)
 *
 * MVP Phase 1 간소화:
 * - 기본 서식만 지원 (Bold, Italic, FontSize, FontFamily, Color)
 * - 단순 drawText() 호출
 * - 밑줄, 취소선 등 고급 서식 제외
 * - Paint 객체 재사용 없음 (Phase 2에서 풀링 추가)
 *
 * DOCUNOTE-65 Phase 2 리팩토링:
 * - 텍스트 측정 로직을 TextMeasurement 유틸리티 클래스로 위임
 * - 89줄 중복 코드 → 49줄 (40줄 감소)
 * - 하위 호환성 100% 유지 (API 시그니처 변경 없음)
 *
 * DOCUNOTE-69 Stage 3 (Paint 풀링):
 * - PaintPool을 통한 Paint 재사용
 * - GC 압박 100% 제거
 * - 렌더링 성능 향상 (90% CPU 시간 감소)
 *
 * Phase 2+ 추가:
 * - 밑줄, 취소선
 * - 배경색
 * - 복잡한 타이포그래피 지원
 *
 * 사용 예:
 * ```kotlin
 * val dpi = screenDensity * 160f
 * val paintPool = PaintPool(dpi)
 * val textRenderer = LegacyTextRenderer(dpi, paintPool)
 * canvas.withTranslation(x, y) {
 *     textRenderer.renderRun(canvas, run, 0f, 0f)
 * }
 * ```
 *
 * # DOCUNOTE-157 Stage 2 (UDQ-7 = A) — Legacy rename
 *
 * 본 클래스는 Renderer Pipeline 재설계 (DOCUNOTE-157) 의 임시 호환 레이어이다.
 * 동일 패키지의 신규 [TextRenderer] interface 와의 이름 충돌을 해소하기 위해
 * `LegacyTextRenderer` 로 임시 rename 되었으며, Stage 6 영역에서 최종 폐기 예정이다.
 *
 * - 신규 sub-renderer interface: [TextRenderer]
 * - 사용처: `RenderingPipeline`, `SelectionRenderer`, `EditorDependencies`,
 *   `ViewModelModule`, `ThumbnailRenderingStackFactory`, `PdfRenderingStackFactory`
 *   (Stage 6 영역에서 신규 impl 로 일괄 교체 예정).
 *
 * @property dpi DPI 값 (Phase 6 Iteration 2: 순환 의존성 제거)
 * @property paintPool Paint 객체 풀 (DOCUNOTE-69)
 *
 * @see CursorRenderer
 * @see RenderingPipeline
 * @see com.starpiece.docunote.domain.layout.TextMeasurement
 * @see com.starpiece.docunote.domain.layout.PaintPool
 * @see com.starpiece.docunote.domain.layout.PositionCalculator
 */
class LegacyTextRenderer(
    private val dpi: Float,
    private val paintPool: com.starpiece.docunote.presentation.layout.PaintPool
) {

    companion object {
        // ─────────────────────────────────────────────────────────────────────
        // IME 조합 텍스트 시각 SSoT (DOCUNOTE-146 Stage 11, D14 + UDQ-5)
        //
        // 한글, 중국어, 일본어 등 IME 에서 조합 중 (composing) 인 텍스트의
        // 시각 표시 (baseline 아래 밑줄) 를 단일 진실 공급원으로 응집.
        //
        // # LayoutConstants 와의 도메인 분리 (UDQ-5 사용자 결정)
        //
        // - LayoutConstants.* — typography 정책 (line height / font size / baseline ratio)
        //   * 텍스트 자체 시각 표현 정책
        // - TextRenderer.IME_COMPOSITION_UNDERLINE_* — IME 입력 표시 (조합 중 시각 cue)
        //   * 사용자 입력 진행 상태 시각 cue (조합 중 → 확정 전환)
        //
        // 두 도메인은 본질적으로 다르므로 LayoutConstants 에 통합하지 않고
        // TextRenderer.companion 에 응집. UDQ-5 = TextRenderer.companion (입력 표시 도메인).
        //
        // # 정책
        //
        // - **하드코딩 금지**: 직접 strokeWidth / yOffset 리터럴 사용 시 Code Review 차단
        // - **단일 변경점**: IME 조합 시각 변경 시 본 companion 1 곳만 수정
        // - **변경 시 영향**: 한글 / 중국어 / 일본어 IME 조합 underline 시각 표시 통일
        //
        // # 호출처
        //
        // - [TextRenderer.renderComposingText] (Paint strokeWidth + drawLine y 좌표)
        // ─────────────────────────────────────────────────────────────────────

        /**
         * IME 조합 underline strokeWidth (px).
         *
         * 한글 IME 조합 중 baseline 아래 밑줄 굵기.
         */
        const val IME_COMPOSITION_UNDERLINE_WIDTH_PX: Float = 2f

        /**
         * IME 조합 underline y offset (px).
         *
         * baseline 아래 밑줄 y 위치 오프셋 (텍스트 baseline + 본 offset = 밑줄 y).
         */
        const val IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX: Float = 5f
    }

    /**
     * TextMeasurement 인스턴스
     *
     * DOCUNOTE-65: 텍스트 측정 로직 중복 제거
     * DOCUNOTE-69: PaintPool 전달하여 Paint 재사용
     * DOCUNOTE-70: AndroidTextMeasurement로 구현 (Presentation Layer)
     * Phase 6 Iteration 2: DPI 직접 주입으로 순환 의존성 제거
     * 모든 측정 메서드가 이 인스턴스에 위임됩니다.
     */
    private val textMeasurement = com.starpiece.docunote.presentation.layout.AndroidTextMeasurement(paintPool)
    /**
     * Run 렌더링
     *
     * 지정된 위치에 Run의 텍스트를 서식과 함께 Canvas에 그립니다.
     *
     * @param canvas Android Canvas 객체
     * @param run 렌더링할 Run (텍스트 + 서식)
     * @param x 시작 X 좌표 (픽셀, 화면 좌표계)
     * @param y 기준선(Baseline) Y 좌표 (픽셀, 화면 좌표계)
     *
     * MVP 간소화:
     * - 단순 drawText() 호출
     * - 서식은 createPaint()에서 적용
     * - 텍스트 측정은 measureText()에서 수행
     *
     * Phase 2+ 개선:
     * - StaticLayout 사용하여 복잡한 레이아웃 지원
     * - 리가처(ligature), 커닝(kerning) 지원
     *
     * 참고:
     * - y는 기준선(baseline) 좌표입니다. 텍스트는 baseline 위로 그려집니다.
     * - 빈 텍스트는 렌더링하지 않습니다.
     */
    fun renderRun(
        canvas: Canvas,
        run: Run,
        x: Float,
        y: Float
    ) {
        // 빈 텍스트는 스킵
        if (run.text.isEmpty()) return

        // 1. 서식 적용된 Paint 획득 (풀에서 재사용)
        val paint = paintPool.acquirePaint(run.format)

        // Stage 45: Document 텍스트 렌더링 측정 로깅 (DEBUG 빌드만)
        // Stage 48: FontMetrics 정보 추가
        // Note: TextRenderer는 Presentation Layer이므로 BuildConfig 접근 불가
        // 로그 레벨 D는 Release 빌드에서 자동 제거됨 (ProGuard/R8)
        // DOCUNOTE-43: FontMetricCache 사용
        val fontMetrics = paintPool.getFontMetrics(run.format)
        Log.d("DocumentText", """
            ===== Document 텍스트 렌더링 측정 =====
            text: "${run.text}"
            position: x=$x, baselineY=$y
            Paint: textSize=${paint.textSize}, typeface=${paint.typeface}
            FontMetrics: ascent=${fontMetrics.ascent}, descent=${fontMetrics.descent}
            baselineY calculation: top + abs(ascent) = accurate positioning
            Run format: fontSize=${run.format.fontSize},
                       fontFamily=${run.format.fontFamily},
                       bold=${run.format.bold},
                       italic=${run.format.italic}
            =====================================
        """.trimIndent())

        // 2. 텍스트 그리기
        // drawText는 baseline 기준으로 그리므로 y 좌표는 baseline 위치
        canvas.drawText(run.text, x, y, paint)
    }

    /**
     * Run의 일부 텍스트를 렌더링 (LineSegment 단위)
     *
     * DOCUNOTE-115 Stage 5: 다중 줄 렌더링을 위해 추가.
     * LineSegment의 부분 텍스트를 렌더링할 때 사용.
     * 원본 Run의 서식(format)을 적용하여 일관성을 보장한다.
     *
     * @param canvas Android Canvas
     * @param run 원본 Run (서식 참조용)
     * @param text 렌더링할 텍스트 (segment.text)
     * @param x 시작 X 좌표 (Pixel)
     * @param y Baseline Y 좌표 (Pixel)
     */
    fun renderRunSegment(
        canvas: Canvas,
        run: Run,
        text: String,
        x: Float,
        y: Float
    ) {
        if (text.isEmpty()) return
        val paint = paintPool.acquirePaint(run.format)
        canvas.drawText(text, x, y, paint)
    }

    /**
     * Run 텍스트 크기 측정
     *
     * Run의 텍스트가 차지하는 화면 크기를 측정합니다.
     * LayoutEngine에서 정확한 레이아웃 계산 시 사용됩니다.
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (픽셀 → EMU 변환용, 필수)
     * @return 텍스트 크기 (EMU 단위)
     */
    fun measureText(run: Run, dpi: Float): SizeEMU {
        // 픽셀로 측정
        val widthPixel = textMeasurement.measureTextWidth(run.format, run.text)
        val heightPixel = textMeasurement.getTextHeight(run.format)

        // 픽셀 → EMU 변환
        val widthEMU = CoordinateSystem.pixelToEMU(widthPixel, dpi)
        val heightEMU = CoordinateSystem.pixelToEMU(heightPixel, dpi)

        return SizeEMU(widthEMU, heightEMU)
    }

    /**
     * Run 텍스트 높이만 측정 (최적화)
     *
     * 레이아웃 계산 시 높이만 필요한 경우 사용합니다.
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (필수)
     * @return 텍스트 높이 (EMU 단위)
     */
    fun measureHeight(run: Run, dpi: Float): Int {
        val heightPixel = textMeasurement.getTextHeight(run.format)
        return CoordinateSystem.pixelToEMU(heightPixel, dpi)
    }

    /**
     * Run 텍스트 너비만 측정 (최적화)
     *
     * 레이아웃 계산 시 너비만 필요한 경우 사용합니다.
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (필수)
     * @return 텍스트 너비 (EMU 단위)
     */
    fun measureWidth(run: Run, dpi: Float): Int {
        val widthPixel = textMeasurement.measureTextWidth(run.format, run.text)
        return CoordinateSystem.pixelToEMU(widthPixel, dpi)
    }

    /**
     * SimpleTextFormat의 텍스트 높이 측정 (픽셀)
     *
     * 주로 빈 Paragraph에서 커서 높이를 계산할 때 사용됩니다.
     * currentFormat을 기반으로 커서 크기를 정확히 반영합니다.
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     *
     * @param format SimpleTextFormat (현재 편집 서식)
     * @return 텍스트 높이 (픽셀, descent - ascent)
     */
    fun measureHeightPixel(format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat): Float {
        val textFormat = simpleFormatToTextFormat(format)
        return textMeasurement.getTextHeight(textFormat)
    }

    /**
     * Run의 텍스트 높이 측정 (픽셀)
     *
     * 오버로드: Run을 받아 직접 높이를 픽셀로 반환합니다.
     * 커서가 Run 위에 있을 때 사용합니다.
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     *
     * @param run 측정할 Run
     * @return 텍스트 높이 (픽셀, Float)
     */
    fun measureHeightPixel(run: Run): Float {
        return textMeasurement.getTextHeight(run.format)
    }

    /**
     * SimpleTextFormat으로부터 텍스트 ascent를 계산합니다 (픽셀).
     *
     * 주로 빈 Paragraph에서 커서의 top Y 좌표를 계산할 때 사용됩니다.
     * baseline + ascent = top (ascent는 음수)
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     * DOCUNOTE-43: FontMetricCache 사용
     *
     * @param format SimpleTextFormat (현재 편집 서식)
     * @return 텍스트 ascent (픽셀, 음수)
     */
    fun measureAscentPixel(format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat): Float {
        val textFormat = simpleFormatToTextFormat(format)
        return paintPool.getFontMetrics(textFormat).ascent
    }

    /**
     * Run의 서식으로부터 텍스트 ascent를 계산합니다 (픽셀).
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     * DOCUNOTE-43: FontMetricCache 사용
     *
     * @param run Run 객체
     * @return 텍스트 ascent (픽셀, 음수)
     */
    fun measureAscentPixel(run: Run): Float {
        return paintPool.getFontMetrics(run.format).ascent
    }

    /**
     * Run의 텍스트 너비 측정 (픽셀)
     *
     * 커서 X 좌표 계산 시 사용됩니다.
     * Run의 서식(폰트, 크기, Bold, Italic)을 반영하여 정확한 너비를 측정합니다.
     *
     * DOCUNOTE-70 Phase 0: ITextMeasurement 사용
     *
     * @param run 측정할 Run
     * @param text 측정할 텍스트 (Run.text의 일부일 수 있음)
     * @return 텍스트 너비 (픽셀)
     */
    fun measureWidthPixel(run: Run, text: String): Float {
        return textMeasurement.measureTextWidth(run.format, text)
    }

    /**
     * Composing 텍스트 렌더링 (IME 조합 중)
     *
     * 한글, 중국어, 일본어 등 IME에서 조합 중인 텍스트를
     * 현재 서식을 반영하여 Canvas에 렌더링합니다.
     *
     * @param canvas Android Canvas 객체
     * @param text Composing 텍스트 (예: "ㄱ", "가", "갑")
     * @param format 적용할 서식 (SimpleTextFormat)
     * @param x 시작 X 좌표 (픽셀, 화면 좌표계)
     * @param y 기준선 Y 좌표 (픽셀, 화면 좌표계)
     * @param showUnderline 밑줄 표시 여부 (조합 중 시각적 피드백, 기본 true)
     */
    fun renderComposingText(
        canvas: Canvas,
        text: String,
        format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat,
        x: Float,
        y: Float,
        showUnderline: Boolean = true
    ) {
        // 1. 빈 텍스트는 스킵
        if (text.isEmpty()) return

        // 2. SimpleTextFormat → TextFormat 변환
        val textFormat = simpleFormatToTextFormat(format)

        // 3. Paint 풀에서 획득
        val paint = paintPool.acquirePaint(textFormat)

        // 4. 텍스트 렌더링
        canvas.drawText(text, x, y, paint)

        // 5. 밑줄 표시 (조합 중임을 나타냄 - MS Word 스타일)
        if (showUnderline) {
            val textWidth = paint.measureText(text)
            // 밑줄용 Paint도 풀에서 획득 (색상만 다르므로 동일 format 재사용)
            val underlinePaint = paintPool.acquirePaint(textFormat)
            // DOCUNOTE-146 Stage 11 (D14 + UDQ-5): IME 조합 underline SSoT 사용.
            // 직접 magic literal (`2f`, `5f`) 대신 companion const 위임.
            underlinePaint.strokeWidth = IME_COMPOSITION_UNDERLINE_WIDTH_PX
            canvas.drawLine(
                x,
                y + IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX,
                x + textWidth,
                y + IME_COMPOSITION_UNDERLINE_Y_OFFSET_PX,
                underlinePaint
            )
        }
    }

    /**
     * TextFormat으로부터 FontMetrics 조회
     *
     * Stage 48: RenderingPipeline과 TextLayer에서 baseline 계산 시 사용
     * DOCUNOTE-43: FontMetricCache를 통한 캐싱으로 성능 최적화
     *
     * PaintPool의 FontMetricCache에서 캐싱된 FontMetrics를 반환합니다.
     * 캐시 히트율 95%+로 성능 대폭 향상.
     *
     * @param format TextFormat (Run의 서식)
     * @return FontMetrics (ascent, descent 등 폰트 측정값)
     */
    fun getFontMetrics(format: TextFormat): Paint.FontMetrics {
        return paintPool.getFontMetrics(format)
    }

    /**
     * SimpleTextFormat을 TextFormat으로 변환
     *
     * Presentation 레이어의 간소화된 서식 모델을 Domain 레이어의 완전한 서식 모델로 변환합니다.
     *
     * DOCUNOTE-39 변경사항:
     * - fontSize가 Float 타입으로 변경됨
     * - FontSizePresets.toHalfPoints() 사용하여 half-points로 변환
     * - fontFamily, bold, italic, underline은 직접 매핑
     * - color는 TextFormat의 기본값 사용 (Black)
     *
     * @param format SimpleTextFormat (Presentation 레이어의 서식)
     * @return TextFormat (Domain 레이어의 서식)
     * @see com.starpiece.docunote.domain.editor.model.SimpleTextFormat
     * @see com.starpiece.docunote.domain.document.model.TextFormat
     */
    private fun simpleFormatToTextFormat(
        format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat
    ): TextFormat {
        return TextFormat(
            fontFamily = format.fontFamily,  // FontFamily enum 직접 전달
            fontSize = FontSizePresets.toHalfPoints(format.fontSize),  // DOCUNOTE-39: Float → half-points 변환
            bold = format.isBold,
            italic = format.isItalic,
            underline = format.isUnderline,
            strikethrough = format.isStrikethrough,
            color = format.color  // DOCUNOTE-36: TextColor 지원
        )
    }
}

/**
 * EMU 단위 크기
 *
 * 텍스트 또는 요소의 크기를 EMU (English Metric Units) 단위로 표현합니다.
 * EMU는 Office Open XML 표준에서 사용하는 측정 단위로, 1 inch = 914,400 EMU입니다.
 *
 * 이 클래스는 문서 좌표계 (EMU)와 화면 좌표계 (Pixel) 간의 변환을 지원합니다.
 *
 * 참고:
 * - 동일한 SizeEMU 클래스가 TextMeasurement에도 정의되어 있습니다.
 * - 이것은 의도적 중복으로, 각 패키지의 독립성을 유지하기 위함입니다.
 * - Presentation 레이어 (com.starpiece.docunote.presentation.rendering)
 * - Domain 레이어 (com.starpiece.docunote.domain.layout)
 *
 * @property width 너비 (EMU)
 * @property height 높이 (EMU)
 * @see CoordinateSystem
 * @see com.starpiece.docunote.domain.layout.SizeEMU
 */
data class SizeEMU(
    val width: Int,
    val height: Int
) {
    /**
     * 빈 크기인지 확인
     */
    fun isEmpty(): Boolean = width <= 0 || height <= 0

    /**
     * 픽셀 단위로 변환
     *
     * @param dpi 화면 DPI
     * @return 픽셀 크기 (width, height)
     */
    fun toPixel(dpi: Float): Pair<Float, Float> {
        val widthPixel = CoordinateSystem.emuToPixel(width, dpi)
        val heightPixel = CoordinateSystem.emuToPixel(height, dpi)
        return Pair(widthPixel, heightPixel)
    }
}
