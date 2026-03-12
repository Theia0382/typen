package com.starpiece.docunote.domain.layout.model

import com.starpiece.docunote.domain.document.model.Paragraph
import com.starpiece.docunote.domain.document.model.Section

/**
 * 문서 좌표 (EMU 단위)
 *
 * 화면 픽셀 좌표를 문서의 EMU 좌표로 변환한 결과를 표현합니다.
 * 손글씨, 도형 등의 입력 시 터치 좌표를 문서 좌표로 변환하는 데 사용됩니다.
 *
 * @property section 좌표가 속한 Section
 * @property paragraph 좌표가 속한 Paragraph (가장 가까운 Paragraph)
 * @property x_EMU 문서 좌표계 기준 X 좌표 (EMU)
 * @property y_EMU 문서 좌표계 기준 Y 좌표 (EMU)
 *
 * 사용 예:
 * ```kotlin
 * // 손글씨 입력 시
 * val coord = positionCalculator.screenToDocumentEMU(touchX, touchY)
 * handwritingEngine.addStrokePoint(coord.x_EMU, coord.y_EMU)
 * ```
 */
data class DocumentCoordinate(
    val section: Section,
    val paragraph: Paragraph,
    val x_EMU: Int,
    val y_EMU: Int
) {
    /**
     * 좌표의 거리 계산 (유클리드 거리)
     *
     * @param other 비교할 다른 좌표
     * @return 거리 (EMU 단위)
     */
    fun distanceTo(other: DocumentCoordinate): Float {
        val dx = (x_EMU - other.x_EMU).toFloat()
        val dy = (y_EMU - other.y_EMU).toFloat()
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
