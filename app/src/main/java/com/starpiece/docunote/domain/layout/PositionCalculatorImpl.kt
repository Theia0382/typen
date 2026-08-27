package com.starpiece.docunote.domain.layout

import com.starpiece.docunote.domain.common.logging.Logger
import com.starpiece.docunote.domain.document.model.Document
import com.starpiece.docunote.domain.layout.model.PointPx
import com.starpiece.docunote.domain.layout.model.RectEMU
import com.starpiece.docunote.domain.layout.model.RectPx

/**
 * [PositionCalculator] 의 구현.
 *
 * # 책임
 *
 * **좌표 변환**: Screen ↔ Content ↔ Document EMU ↔ Page-local EMU 의 순수 좌표 변환.
 * DPI 기반 좌표계 변환 책임만 담당합니다. 이 영역은 entity 의존이 0 입니다.
 *
 * 터치 위치를 문서 구조(Paragraph, Run)로 매핑하는 hit test 는 본 클래스가 아니라
 * [LayoutEngine.hitTestText] 가 직접 담당합니다.
 *
 * # 메서드별 책임
 *
 * | 메서드 | 동작 | 책임 |
 * |--------|------|------|
 * | [getDPI] | DPI 등식 SSoT | 좌표 변환 |
 * | [documentToScreenPixel] | EMU → pixel 단순 변환 | 좌표 변환 |
 * | [documentToScreenRect] | 4-corner pixel 변환 | 좌표 변환 |
 *
 * # Domain Layer 순수성
 *
 * `android.*` / `androidx.*` 의존 0. 본 클래스는 [Document] + Layout 영역 entity
 * ([RectEMU] / [RectPx] / [PointPx]) + [ITextMeasurement] / [Logger] 만 의존합니다.
 *
 * @property document 대상 [Document] (immutable copy-on-write)
 * @property screenDensity 매체 density (dp scale). 화면 경로는 디바이스 density(대략 1.0 ~ 4.0)
 *                         를 그대로 쓰고, PDF·썸네일 매체 팩토리는 `targetDPI` 역산 density
 *                         (72dpi → 0.45f) 를 주입해 `getDPI() == targetDPI` 를 성립시킵니다.
 * @property textMeasurement 텍스트 측정 인터페이스 (Platform-independent — Clean Architecture)
 * @property logger Domain 로깅 인터페이스
 * @property layoutEngine [LayoutEngine] — 현재 이 클래스의 좌표 변환 메서드는 사용하지 않습니다.
 *
 * @see PositionCalculator
 * @see LayoutEngine
 */
class PositionCalculatorImpl(
    private val document: Document,
    val screenDensity: Float,
    private val textMeasurement: ITextMeasurement,
    private val logger: Logger,
    private val layoutEngine: LayoutEngine? = null
) : PositionCalculator {

    // ========================================================================
    // 좌표 변환 책임 (보존)
    // ========================================================================

    override fun getDPI(): Float {
        // DPI 등식 SSoT: density × 160
        return DpiConstants.densityToDpi(screenDensity)
    }

    @Throws(IllegalArgumentException::class)
    override fun documentToScreenPixel(emuX: Long, emuY: Long): PointPx {
        // EMU 인자는 Long 시그니처로 직접 검증한다.
        CoordinateValidator.requireValidEMU(emuX, "emuX")
        CoordinateValidator.requireValidEMU(emuY, "emuY")

        val dpi = getDPI()
        val pixelX = CoordinateSystem.emuToPixel(emuX, dpi)
        val pixelY = CoordinateSystem.emuToPixel(emuY, dpi)
        return PointPx(pixelX, pixelY)
    }

    override fun documentToScreenRect(rect: RectEMU): RectPx {
        // 4-corner pixel 변환 (Context Menu / Selection rect 산출 등에 사용).
        //    — RectEMU 영역 Long ↔ documentToScreenPixel(Long) 동형 정합 (변환 부재).
        val topLeft = documentToScreenPixel(rect.left, rect.top)
        val bottomRight = documentToScreenPixel(rect.right, rect.bottom)
        return RectPx(topLeft.x, topLeft.y, bottomRight.x, bottomRight.y)
    }

    // ========================================================================
    // private helper — Document 전체 좌표계 ↔ Page 식별
    // ========================================================================

    /**
     * [pageId] 에 해당하는 Page 의 Document 전체 좌표계 시작 Y 오프셋 (EMU).
     *
     * `document.pages` 순서대로 `pageSettings.pageSize.heightEmu` 누적. [pageId] 가 Document 에 없으면 null.
     */
    private fun computePageOffsetY(pageId: com.starpiece.docunote.domain.document.model.PageId): Int? {
        var accumulatedY = 0L
        for (page in document.pages) {
            if (page.id == pageId) {
                return accumulatedY.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
            accumulatedY += page.pageSettings.pageSize.heightEmu
        }
        return null
    }

}
