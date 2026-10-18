package com.starpiece.docunote.presentation.layout

import android.graphics.Paint
import com.starpiece.docunote.domain.document.model.Run
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.formula.FormulaFontIdentity
import com.starpiece.docunote.domain.layout.FormulaBoxes
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.ITextMeasurement
import com.starpiece.docunote.domain.layout.model.FormulaBox
import kotlin.math.abs

/**
 * Android Paint 기반 텍스트 측정 구현
 *
 * Clean Architecture:
 * - Presentation Layer (Android Framework 의존성 허용)
 * - ITextMeasurement 인터페이스 구현
 * - Domain Layer의 ILineBreaker / LayoutEngine 에 주입
 *
 * 책임:
 * - android.graphics.Paint를 사용한 실제 텍스트 측정
 * - [paintPool] 을 통한 Paint 재사용으로 성능 최적화
 * - 내부 Paint 측정 결과를 CoordinateSystem을 통해 EMU (Long) 로 변환하여 반환
 * - 인라인 수식 상자 — 산식은 [FormulaBoxes.measure], 이 클래스는 유효 판정의 폰트 digest([formulaFonts])만 준다
 *
 * # 정준 측정 DPI
 *
 * [paintPool] 은 항상 [PaintPoolRole.MEASUREMENT] 역할이어야 한다 — [init] 이 이를 강제한다.
 * DPI 는 [paintPool]`.dpi`(항상 [CanonicalLayoutDpi.DPI])에서만 읽으며, 매체 DPI(렌더 시점의 매체 문맥
 * dpi) 는 이 클래스에 들어오지 않는다. 매체 DPI 는
 * [com.starpiece.docunote.presentation.rendering.TextRendererImpl] 이 그 dpi 로 만든 래스터 풀에서 소비한다.
 *
 * 사용 예:
 * ```kotlin
 * val paintPool = PaintPool.measurement(fontResolver)
 * val textMeasurement: ITextMeasurement = AndroidTextMeasurement(paintPool, formulaFonts)
 * val lineBreaker: ILineBreaker = AndroidLineBreaker(textMeasurement)
 * ```
 *
 * @property paintPool 측정 전용 Paint 객체 풀 ([PaintPoolRole.MEASUREMENT])
 * @property formulaFonts 수식 엔진에 등록하는 폰트의 정체 — 인라인 수식 저장 결과가 지금 폰트에 유효한지 가르는 digest
 * @see ITextMeasurement
 * @see PaintPool
 */
class AndroidTextMeasurement(
    private val paintPool: PaintPool,
    private val formulaFonts: FormulaFontIdentity
) : ITextMeasurement {

    init {
        require(paintPool.role == PaintPoolRole.MEASUREMENT) {
            "AndroidTextMeasurement requires a MEASUREMENT pool, got ${paintPool.role}"
        }
    }

    /** 정준 측정 DPI — [paintPool] 에서만 읽는다. */
    private val dpi: Float = paintPool.dpi

    /**
     * `measureText` 의 Java 층 `Math.ceil` 올림을 피하고 [android.graphics.Paint.getRunAdvance]
     * 의 서브픽셀 advance 를 그대로 쓴다. 컨텍스트는 `[start, end)` 세그먼트 — 커닝은 세그먼트
     * 안에서만 반영되고 세그먼트 경계는 넘지 않는다(현행과 동일).
     */
    private fun runAdvance(paint: Paint, text: String, start: Int, end: Int): Float =
        paint.getRunAdvance(text, start, end, start, end, /* isRtl = */ false, end)

    override fun measureTextWidth(format: TextFormat, text: String): Long {
        if (text.isEmpty()) return 0L
        val paint = paintPool.acquirePaint(format)
        val widthPixel = runAdvance(paint, text, 0, text.length)
        val widthEmu = CoordinateSystem.pixelToEMU(widthPixel, dpi)

        return widthEmu
    }

    override fun getTextHeight(format: TextFormat): Long {
        val metrics = paintPool.getFontMetrics(format)
        val heightPixel = metrics.descent - metrics.ascent
        return CoordinateSystem.pixelToEMU(heightPixel, dpi)
    }

    override fun measureTextWidth(format: TextFormat, text: String, start: Int, end: Int): Long {
        if (text.isEmpty() || start >= end) return 0L
        val paint = paintPool.acquirePaint(format)
        val widthPixel = runAdvance(paint, text, start, end)
        val widthEmu = CoordinateSystem.pixelToEMU(widthPixel, dpi)

        return widthEmu
    }

    /**
     * Baseline 오프셋 측정 (EMU)
     *
     * line top 에서 baseline 까지의 거리를 EMU 단위로 반환합니다.
     * Android Paint.FontMetrics.ascent 는 baseline 위 거리를 음수로 표현하므로
     * 절대값을 적용합니다.
     *
     * @param format TextFormat (폰트, 크기, 스타일)
     * @return baseline 오프셋 (EMU, 양수)
     */
    override fun getBaselineOffset(format: TextFormat): Long {
        val metrics = paintPool.getFontMetrics(format)
        val ascentPixel = abs(metrics.ascent)
        return CoordinateSystem.pixelToEMU(ascentPixel, dpi)
    }

    /**
     * 텍스트 줄 바꿈 위치 계산
     *
     * 입력 maxWidthEmu (EMU) 를 CoordinateSystem을 통해 Paint 단위로 변환 후
     * Android Paint.breakText() 에 전달한다. 반환값 (char count) 은 단위 무관 그대로 반환.
     *
     * @param format TextFormat (폰트, 크기, 스타일)
     * @param text 전체 텍스트
     * @param start 시작 인덱스 (inclusive)
     * @param end 종료 인덱스 (exclusive)
     * @param maxWidthEmu 최대 너비 (EMU)
     * @return maxWidthEmu 내에 들어가는 문자 수
     */
    override fun breakText(
        format: TextFormat,
        text: String,
        start: Int,
        end: Int,
        maxWidthEmu: Long
    ): Int {
        if (text.isEmpty() || start >= end || maxWidthEmu <= 0L) return 0
        val paint = paintPool.acquirePaint(format)
        val maxWidthPixel = CoordinateSystem.emuToPixel(maxWidthEmu, dpi)
        val count = paint.breakText(text, start, end, true, maxWidthPixel, null)

        return count
    }

    /** 수식 상자 — 산식은 [FormulaBoxes.measure], 유효 판정의 폰트 digest 는 [formulaFonts](수식 엔진에 등록하는 폰트와 같은 값). */
    override fun measureFormula(run: Run): FormulaBox = FormulaBoxes.measure(run, formulaFonts::fontDigest, this)
}
