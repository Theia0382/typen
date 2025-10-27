package com.starpiece.docunote.presentation.rendering

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.PositionCalculator

/**
 * 텍스트 렌더러 (Run 단위)
 *
 * 책임:
 * - Run의 텍스트와 서식을 Canvas에 렌더링
 * - TextFormat → Android Paint 변환
 * - 텍스트 크기 측정
 *
 * MVP Phase 1 간소화:
 * - 기본 서식만 지원 (Bold, Italic, FontSize, FontFamily, Color)
 * - 단순 drawText() 호출
 * - 밑줄, 취소선 등 고급 서식 제외
 * - Paint 객체 재사용 없음 (Phase 2에서 풀링 추가)
 *
 * Phase 2+ 추가:
 * - 밑줄, 취소선
 * - 배경색
 * - Paint 풀링을 통한 성능 최적화
 * - 복잡한 타이포그래피 지원
 *
 * 사용 예:
 * ```kotlin
 * val textRenderer = TextRenderer(positionCalculator)
 * canvas.withTranslation(x, y) {
 *     textRenderer.renderRun(canvas, run, 0f, 0f)
 * }
 * ```
 *
 * @property positionCalculator 좌표 변환기 (EMU ↔ Pixel)
 *
 * @see CursorRenderer
 * @see RenderingPipeline
 */
class TextRenderer(
    private val positionCalculator: PositionCalculator
) {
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
        if (run.text.isEmpty()) {
            Log.w("TextRenderer", "Skipping empty run")
            return
        }

        // 1. 서식 적용된 Paint 생성
        val paint = createPaint(run.format)

        Log.d("TextRenderer", "renderRun() - text='${run.text}', x=$x, y=$y, textSize=${paint.textSize}, color=${paint.color}")

        // 2. 텍스트 그리기
        // drawText는 baseline 기준으로 그리므로 y 좌표는 baseline 위치
        canvas.drawText(run.text, x, y, paint)
    }

    /**
     * TextFormat을 Android Paint 객체로 변환
     *
     * Run의 서식 정보를 Canvas 렌더링에 사용할 Paint 객체로 변환합니다.
     *
     * @param format 텍스트 서식
     * @return 설정된 Paint 객체
     *
     * MVP Phase 1 지원 속성:
     * - fontFamily: 폰트 패밀리 (SANS_SERIF, SERIF, MONOSPACE)
     * - fontSize: Half-points 단위 (220 = 11pt)
     * - bold: 굵게
     * - italic: 기울임
     * - underline: 밑줄
     * - color: ARGB 색상
     *
     * Phase 2 추가 속성:
     * - strikethrough: 취소선
     * - backgroundColor: 배경색
     *
     * 주의:
     * - MVP에서는 매번 새 Paint 객체를 생성합니다.
     * - Phase 2에서 Paint 풀을 사용하여 GC 압력 감소 예정
     */
    private fun createPaint(format: TextFormat): Paint {
        return Paint().apply {
            // 1. 스타일 플래그 계산 (Bold + Italic 조합)
            val style = when {
                format.bold && format.italic -> Typeface.BOLD_ITALIC
                format.bold -> Typeface.BOLD
                format.italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }

            // 2. 폰트 패밀리와 스타일을 함께 적용하여 Typeface 생성
            typeface = Typeface.create(
                format.fontFamily.toAndroidFontFamily(), // FontFamily enum → Android 폰트 이름
                style // NORMAL, BOLD, ITALIC, BOLD_ITALIC
            )

            // 3. 폰트 크기 설정
            // format.fontSize는 Half-points 단위 (22 = 11pt)
            // Android textSize는 픽셀 단위이므로 SP(Scalable Pixels)로 변환
            val fontSizeInPoints = format.fontSize / 2.0f
            val dpi = (positionCalculator as? com.starpiece.docunote.domain.layout.PositionCalculatorImpl)?.getDPI()
                ?: CoordinateSystem.DEFAULT_DPI
            // 포인트 → 픽셀 변환: points × (DPI / 72)
            textSize = fontSizeInPoints * (dpi / 72f)

            // 4. 색상 설정
            color = format.color

            // 5. 안티앨리어싱 활성화 (부드러운 텍스트 렌더링)
            isAntiAlias = true

            // 6. 밑줄 설정
            isUnderlineText = format.underline

            // MVP: 취소선은 Phase 2에서 지원
            // if (format.strikethrough) {
            //     flags = flags or Paint.STRIKE_THRU_TEXT_FLAG
            // }
        }
    }

    /**
     * Run 텍스트 크기 측정
     *
     * Run의 텍스트가 차지하는 화면 크기를 측정합니다.
     * LayoutEngine에서 정확한 레이아웃 계산 시 사용됩니다.
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (픽셀 → EMU 변환용, 필수)
     * @return 텍스트 크기 (EMU 단위)
     *
     * MVP 간소화:
     * - Paint.measureText()로 너비 측정
     * - Paint.fontMetrics로 높이 측정
     * - 고정 DPI 사용 (Phase 3: 실제 화면 DPI 적용)
     *
     * Phase 2+ 개선:
     * - StaticLayout을 사용한 정확한 측정
     * - 줄바꿈 고려
     * - 복잡한 타이포그래피 지원
     *
     * 주의:
     * - 반환값은 EMU 단위입니다 (문서 좌표계).
     * - 실제 렌더링 시 화면 DPI에 따라 픽셀 크기가 달라집니다.
     * - DPI 파라미터 누락 방지를 위해 기본값 제거됨 (Section 6.1)
     */
    fun measureText(run: Run, dpi: Float): SizeEMU {
        // 빈 텍스트는 크기 0
        if (run.text.isEmpty()) {
            return SizeEMU(0, 0)
        }

        // 서식 적용된 Paint 생성
        val paint = createPaint(run.format)

        // 너비 측정 (픽셀 단위)
        val widthPixel = paint.measureText(run.text)

        // 높이 측정 (픽셀 단위)
        // descent - ascent = 실제 문자가 차지하는 수직 공간
        val heightPixel = paint.fontMetrics.let { metrics ->
            metrics.descent - metrics.ascent
        }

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
     * @param run 측정할 Run
     * @param dpi 화면 DPI (필수)
     * @return 텍스트 높이 (EMU 단위)
     *
     * 주의:
     * - DPI 파라미터 누락 방지를 위해 기본값 제거됨 (Section 6.1)
     */
    fun measureHeight(run: Run, dpi: Float): Int {
        val paint = createPaint(run.format)
        val heightPixel = paint.fontMetrics.let { metrics ->
            metrics.descent - metrics.ascent
        }
        return CoordinateSystem.pixelToEMU(heightPixel, dpi)
    }

    /**
     * Run 텍스트 너비만 측정 (최적화)
     *
     * 레이아웃 계산 시 너비만 필요한 경우 사용합니다.
     *
     * @param run 측정할 Run
     * @param dpi 화면 DPI (필수)
     * @return 텍스트 너비 (EMU 단위)
     *
     * 주의:
     * - DPI 파라미터 누락 방지를 위해 기본값 제거됨 (Section 6.1)
     */
    fun measureWidth(run: Run, dpi: Float): Int {
        if (run.text.isEmpty()) {
            return 0
        }
        val paint = createPaint(run.format)
        val widthPixel = paint.measureText(run.text)
        return CoordinateSystem.pixelToEMU(widthPixel, dpi)
    }

    /**
     * SimpleTextFormat의 텍스트 높이 측정 (픽셀)
     *
     * 주로 빈 Paragraph에서 커서 높이를 계산할 때 사용됩니다.
     * currentFormat을 기반으로 커서 크기를 정확히 반영합니다.
     *
     * @param format SimpleTextFormat (현재 편집 서식)
     * @return 텍스트 높이 (픽셀, descent - ascent)
     *
     * MVP Phase 1:
     * - SimpleTextFormat → TextFormat 변환
     * - 기존 createPaint() 재사용
     * - fontMetrics로 높이 계산
     *
     * Phase 2+:
     * - 정확한 폰트 메트릭 적용 (leading 포함)
     * - 캐싱 최적화
     *
     * 사용 예:
     * ```kotlin
     * val cursorHeight = textRenderer.measureHeightPixel(vm.currentFormat)
     * ```
     *
     * 참고:
     * - 기존 measureHeight(run, dpi)는 EMU 반환 (LayoutEngine용)
     * - 이 메서드는 픽셀 반환 (렌더링용)
     * - Run이 없는 경우(빈 Paragraph, Composing 텍스트)에 사용
     */
    fun measureHeightPixel(format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat): Float {
        // 1. SimpleTextFormat → TextFormat 변환 (기존 메서드 재사용)
        val textFormat = simpleFormatToTextFormat(format)

        // 2. Paint 생성 (기존 메서드 재사용)
        val paint = createPaint(textFormat)

        // 3. 폰트 메트릭으로 높이 계산
        val metrics = paint.fontMetrics
        val height = metrics.descent - metrics.ascent

        Log.d("TextRenderer", "measureHeightPixel(SimpleTextFormat) - fontSize=${format.fontSize}, height=$height")

        return height
    }

    /**
     * Run의 텍스트 높이 측정 (픽셀)
     *
     * 오버로드: Run을 받아 직접 높이를 픽셀로 반환합니다.
     * 커서가 Run 위에 있을 때 사용합니다.
     *
     * @param run 측정할 Run
     * @return 텍스트 높이 (픽셀, Float)
     *
     * 사용 예:
     * ```kotlin
     * val cursorHeight = textRenderer.measureHeightPixel(targetRun)
     * ```
     */
    fun measureHeightPixel(run: Run): Float {
        val paint = createPaint(run.format)
        val metrics = paint.fontMetrics
        val height = metrics.descent - metrics.ascent

        Log.d("TextRenderer", "measureHeightPixel(Run) - text='${run.text}', fontSize=${run.format.fontSize}, height=$height")

        return height
    }

    /**
     * SimpleTextFormat으로부터 텍스트 ascent를 계산합니다 (픽셀).
     *
     * 주로 빈 Paragraph에서 커서의 top Y 좌표를 계산할 때 사용됩니다.
     * baseline + ascent = top (ascent는 음수)
     *
     * @param format SimpleTextFormat (현재 편집 서식)
     * @return 텍스트 ascent (픽셀, 음수)
     *
     * MVP Phase 1:
     * - SimpleTextFormat → TextFormat 변환
     * - 기존 createPaint() 재사용
     * - fontMetrics.ascent 반환
     *
     * Phase 2+:
     * - 정확한 폰트 메트릭 적용
     * - 캐싱 최적화
     *
     * 사용 예:
     * ```kotlin
     * val ascent = textRenderer.measureAscentPixel(vm.currentFormat)
     * val cursorTopY = baselineY + ascent
     * ```
     */
    fun measureAscentPixel(format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat): Float {
        // SimpleTextFormat → TextFormat 변환 (기존 로직 재사용)
        val textFormat = simpleFormatToTextFormat(format)

        // Paint 생성 (기존 createPaint() 재사용)
        val paint = createPaint(textFormat)

        // fontMetrics에서 ascent 추출 (음수 값)
        val ascent = paint.fontMetrics.ascent

        Log.d("TextRenderer", "measureAscentPixel(SimpleTextFormat) - fontSize=${format.fontSize}, ascent=$ascent")

        return ascent
    }

    /**
     * Run의 서식으로부터 텍스트 ascent를 계산합니다 (픽셀).
     *
     * @param run Run 객체
     * @return 텍스트 ascent (픽셀, 음수)
     *
     * 사용 예:
     * ```kotlin
     * val ascent = textRenderer.measureAscentPixel(targetRun)
     * val cursorTopY = baselineY + ascent
     * ```
     */
    fun measureAscentPixel(run: Run): Float {
        val paint = createPaint(run.format)
        val ascent = paint.fontMetrics.ascent

        Log.d("TextRenderer", "measureAscentPixel(Run) - text='${run.text}', fontSize=${run.format.fontSize}, ascent=$ascent")

        return ascent
    }

    /**
     * Run의 텍스트 너비 측정 (픽셀)
     *
     * 커서 X 좌표 계산 시 사용됩니다.
     * Run의 서식(폰트, 크기, Bold, Italic)을 반영하여 정확한 너비를 측정합니다.
     *
     * Phase 2 Clean Architecture 완성 (방안 C):
     * - MainEditorView에서 Paint 생성 로직 제거
     * - TextRenderer가 모든 텍스트 메트릭 계산 책임
     * - SRP (Single Responsibility Principle) 준수
     *
     * @param run 측정할 Run
     * @param text 측정할 텍스트 (Run.text의 일부일 수 있음)
     * @return 텍스트 너비 (픽셀)
     *
     * 사용 예:
     * ```kotlin
     * // 커서 이전 텍스트 너비 계산
     * val textBeforeCursor = run.text.substring(0, cursorOffset)
     * val width = textRenderer.measureWidthPixel(run, textBeforeCursor)
     * ```
     */
    fun measureWidthPixel(run: Run, text: String): Float {
        val paint = createPaint(run.format)
        return paint.measureText(text)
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
        if (text.isEmpty()) {
            Log.w("TextRenderer", "Skipping empty composing text")
            return
        }

        // 2. SimpleTextFormat → TextFormat 변환
        val textFormat = simpleFormatToTextFormat(format)

        // 3. 기존 createPaint() 재사용
        val paint = createPaint(textFormat)

        Log.d("TextRenderer", "renderComposingText() - text='$text', x=$x, y=$y, bold=${format.isBold}, italic=${format.isItalic}, fontSize=${format.fontSize}")

        // 4. 텍스트 렌더링
        canvas.drawText(text, x, y, paint)

        // 5. 밑줄 표시 (조합 중임을 나타냄 - MS Word 스타일)
        if (showUnderline) {
            val textWidth = paint.measureText(text)
            val underlinePaint = Paint().apply {
                color = paint.color  // 텍스트와 동일한 색상
                strokeWidth = 2f
                isAntiAlias = true
            }
            canvas.drawLine(x, y + 5f, x + textWidth, y + 5f, underlinePaint)

            Log.d("TextRenderer", "Composing underline drawn: width=$textWidth")
        }
    }

    /**
     * SimpleTextFormat을 TextFormat으로 변환
     *
     * Presentation 레이어의 SimpleTextFormat을 Domain 레이어의 TextFormat으로 변환합니다.
     */
    private fun simpleFormatToTextFormat(
        format: com.starpiece.docunote.domain.editor.model.SimpleTextFormat
    ): TextFormat {
        return TextFormat(
            fontFamily = format.fontFamily,  // FontFamily enum 직접 전달
            fontSize = when (format.fontSize) {
                com.starpiece.docunote.domain.editor.model.FontSize.SMALL -> 24   // 12pt
                com.starpiece.docunote.domain.editor.model.FontSize.NORMAL -> 28  // 14pt
                com.starpiece.docunote.domain.editor.model.FontSize.LARGE -> 36   // 18pt
            },
            bold = format.isBold,
            italic = format.isItalic,
            underline = format.isUnderline
            // color는 SimpleTextFormat에 없으므로 TextFormat의 기본값 사용
        )
    }
}

/**
 * EMU 단위 크기
 *
 * 문서 좌표계 (EMU)에서의 크기를 표현합니다.
 *
 * @property width 너비 (EMU)
 * @property height 높이 (EMU)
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
