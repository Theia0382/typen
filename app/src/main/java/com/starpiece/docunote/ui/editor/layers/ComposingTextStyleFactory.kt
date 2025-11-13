package com.starpiece.docunote.ui.editor.layers

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import com.starpiece.docunote.domain.document.model.FontFamily
import com.starpiece.docunote.domain.document.model.Run

/**
 * ComposingTextStyleFactory: Run의 TextFormat을 Compose TextStyle로 변환 (DOCUNOTE-88 Stage 42, Stage 51 업데이트)
 *
 * 책임:
 * - Run의 TextFormat → Compose TextStyle 변환
 * - Half-points (Domain) → sp (Compose) 단위 변환 (Stage 51: PaintPool로 대체됨)
 * - FontFamily enum → Compose FontFamily 매핑
 * - Bold, Italic 서식 → FontWeight, FontStyle 변환
 * - 시각적 구분용 속성 (Underline, alpha 1.0) 항상 적용
 *
 * Stage 51 업데이트:
 * - fontSize는 PaintPool이 SSoT (Single Source of Truth)
 * - createTextStyle()이 반환하는 fontSize는 ComposingTextLayer에서 override됨
 * - 이 Factory는 fontFamily, fontWeight, fontStyle, textDecoration, color만 제공
 * - PaintPool의 dpi/72 공식을 따라야 Document 텍스트와 일치
 *
 * 사용 목적:
 * - ComposingTextLayer에서 조합 중 텍스트(composing text)를 렌더링할 때 사용
 * - Run의 서식을 정확하게 반영하여 committed text와 동일한 스타일 제공
 * - Underline으로 조합 중임을 시각적으로 표시
 *
 * Design Document:
 * /workspaces/Docunote/Docunote.wiki/Worklogs/202511/13/235846-DOCUNOTE-88-design-architect-ComposingText-렌더링-근본문제분석.md
 *
 * Architecture:
 * - Clean Architecture: Domain 모델 (Run, TextFormat) → Presentation 모델 (TextStyle) 변환
 * - SOLID SRP: 오직 TextStyle 생성만 담당
 * - Stateless: 상태 없는 순수 함수
 *
 * @see ComposingTextLayer
 * @see Run
 * @see com.starpiece.docunote.domain.document.model.TextFormat
 * @see com.starpiece.docunote.presentation.layout.PaintPool
 */
object ComposingTextStyleFactory {

    /**
     * Run의 TextFormat을 Compose TextStyle로 변환
     *
     * 변환 규칙:
     * 1. **fontSize**: half-points → sp
     *    - Domain: 22 (half-points = 11pt)
     *    - Compose: 11.sp
     *    - 공식: (fontSize / 2f).sp
     *
     * 2. **fontFamily**: FontFamily enum → Compose FontFamily
     *    - SANS_SERIF → FontFamily.SansSerif
     *    - SERIF → FontFamily.Serif
     *    - MONOSPACE → FontFamily.Monospace
     *
     * 3. **bold**: Boolean → FontWeight
     *    - true → FontWeight.Bold
     *    - false → FontWeight.Normal
     *
     * 4. **italic**: Boolean → FontStyle
     *    - true → FontStyle.Italic
     *    - false → FontStyle.Normal
     *
     * 5. **시각적 구분 (항상 적용)**:
     *    - textDecoration = TextDecoration.Underline (조합 중임을 표시)
     *    - color = Color.Black.copy(alpha = 1.0f) (document text와 동일, DOCUNOTE-88 Stage 46)
     *    - 변경 이유 (Stage 46): alpha 0.7 → 1.0으로 변경하여 사용자 요구사항 준수
     *      - 요구사항: "밑줄 빼고는 구분도 되면 안 되지"
     *      - 시각적 구분은 Underline 하나로만 충분 (alpha 차이 불필요)
     *
     * @param run 서식 정보를 가진 Run (null이면 기본 TextFormat 사용)
     * @return Compose TextStyle (ComposingTextLayer 렌더링용)
     *
     * 예시:
     * ```kotlin
     * val run = Run(
     *     text = "Test",
     *     format = TextFormat(fontSize = 44, fontFamily = FontFamily.SERIF, bold = true)
     * )
     * val style = createTextStyle(run)
     * // style.fontSize == 22.sp
     * // style.fontFamily == FontFamily.Serif
     * // style.fontWeight == FontWeight.Bold
     * // style.textDecoration == TextDecoration.Underline
     * // style.color.alpha == 1.0f
     * ```
     */
    fun createTextStyle(run: Run?): TextStyle {
        val format = run?.format ?: com.starpiece.docunote.domain.document.model.TextFormat()

        return TextStyle(
            fontSize = (format.fontSize / 2f).sp,
            fontFamily = when (format.fontFamily) {
                FontFamily.SANS_SERIF -> androidx.compose.ui.text.font.FontFamily.SansSerif
                FontFamily.SERIF -> androidx.compose.ui.text.font.FontFamily.Serif
                FontFamily.MONOSPACE -> androidx.compose.ui.text.font.FontFamily.Monospace
            },
            fontWeight = if (format.bold) FontWeight.Bold else FontWeight.Normal,
            fontStyle = if (format.italic) FontStyle.Italic else FontStyle.Normal,
            textDecoration = TextDecoration.Underline,
            color = Color.Black.copy(alpha = 1.0f)
        )
    }
}
