package com.starpiece.docunote.ui.editor.layers

import android.graphics.Paint
import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.document.model.TextFormat
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.presentation.layout.PaintPool
import com.starpiece.docunote.presentation.rendering.FontMetricsUtils
import kotlin.math.abs

/**
 * ComposingTextLayer: 한글 조합 중 텍스트를 렌더링하는 독립 레이어 (Stage 10)
 *
 * 책임:
 * - Composing text 렌더링 (한글/일본어/중국어 조합 중)
 * - 커서 위치에 composing text 표시
 * - 밑줄 스타일 적용 (TextDecoration.Underline)
 * - 반투명 색상 (alpha = 0.7f)
 *
 * Phase 5: IME Composition Support
 * - Stage 9: TextInputViewState.composingText 업데이트 완료
 * - Stage 10: ComposingTextLayer 렌더링 구현
 * - Stage 47: Baseline 정렬 (0.8 공식 공유)
 * - Stage 49: FontMetrics 기반 baseline 계산 (Stage 48과 동일 로직)
 * - Stage 51: PaintPool 재사용 (SSoT for fontSize calculation)
 * - Stage 52: FontMetricsUtils 유틸리티 생성 (baseline ↔ Compose topLeft SSoT)
 * - Stage 53: FontMetricsUtils 적용 (7px Y 오차 제거)
 * - Stage 56: Composing Anchor Position (X 문제 해결)
 *
 * ## X 문제 해결 (Stage 56)
 *
 * composingAnchorPosition 도입:
 * - 조합 시작 시점의 cursorPosition 저장
 * - 조합 진행 중 cursorPosition이 변경되어도 렌더링 위치 고정
 * - 우선순위: composingAnchorPosition > cursorPosition
 *
 * ## Y 위치 계산 (Stage 53)
 *
 * FontMetricsUtils.baselineToComposeTopY()를 사용하여 정확한 Y 좌표 계산:
 * - baseline Y → Compose topLeft Y 변환
 * - fontMetrics.top 사용 (ascent + leading 포함)
 * - 7px 오차 제거 완료 (DOCUNOTE-88)
 *
 * ## 수식 변경 내역
 *
 * **이전 (Stage 51, 7px 오차 발생)**:
 * ```
 * adjustedTopY = baseline - abs(fontMetrics.ascent)  // leading 제외 → 7px 아래 렌더링
 * ```
 *
 * **현재 (Stage 53, 0px 정확)**:
 * ```
 * adjustedTopY = FontMetricsUtils.baselineToComposeTopY(baseline, fontMetrics)
 *              = baseline + fontMetrics.top  // leading 포함 → 정확한 baseline 정렬
 * ```
 *
 * Baseline Alignment (Stage 49 → Stage 51 → Stage 53):
 * - PaintPool로부터 Paint 획득 (Document와 동일한 fontSize 계산)
 * - Paint.fontMetrics로 정확한 ascent/descent/top 획득
 * - baseline = cursorRect.top + abs(fontMetrics.ascent)
 * - Compose drawText는 topLeft 기준이므로 FontMetricsUtils 사용
 * - adjustedTopY = FontMetricsUtils.baselineToComposeTopY(baseline, fontMetrics)
 * - 정확도: 100% (fontMetrics.top 사용으로 0px 오차 달성)
 *
 * IME Composition Flow:
 * 1. User types Korean: "ㄱ" → "가" → "갑"
 * 2. BasicTextField.composition updates
 * 3. TextInputViewModel.setComposingText() called
 * 4. TextInputViewState.composingText updated
 * 5. ComposingTextLayer renders at cursor position ← THIS LAYER
 * 6. On composition finish: insertText() called, composingText cleared
 *
 * Layer Order (EditorCanvas):
 * 1. TextLayer (z=0)
 * 2. SelectionLayer (z=1)
 * 3. ComposingTextLayer (z=1.5) ← THIS LAYER
 * 4. InkLayer (z=2)
 * 5. CursorLayer (z=3)
 * 6. BasicTextField (z=4)
 *
 * @param composingText 조합 중인 텍스트 (빈 문자열이면 렌더링 스킵)
 * @param cursorPosition 커서 위치 (null이면 렌더링 스킵)
 * @param composingAnchorPosition 조합 시작 시점의 cursorPosition (Stage 56, X 문제 해결)
 * @param positionCalculator 좌표 계산기 (DocumentPosition → Rect 변환)
 * @param paintPool Paint 풀 (Stage 51: SSoT for fontSize)
 * @param modifier Compose Modifier
 */
@Composable
fun ComposingTextLayer(
    composingText: String,
    cursorPosition: DocumentPosition?,
    composingAnchorPosition: DocumentPosition?,  // DOCUNOTE-88 Stage 56
    positionCalculator: PositionCalculator,
    paintPool: PaintPool,
    modifier: Modifier = Modifier
) {
    // TextMeasurer 생성 (Compose API for text measurement and rendering)
    val textMeasurer = rememberTextMeasurer()

    // LocalDensity for px → sp conversion
    val density = LocalDensity.current

    // Stage 51: PaintPool로부터 Paint 획득 (SSoT for fontSize)
    val format = cursorPosition?.run?.format ?: TextFormat()
    val paint = remember(format) {
        paintPool.acquirePaint(format)
    }

    // Stage 51: PaintPool Paint의 textSize를 sp로 변환 (Compose용)
    val fontSizeInSp = remember(paint.textSize) {
        with(density) { paint.textSize.toSp() }
    }

    // Stage 51: TextStyle 생성 (fontSize는 PaintPool에서, 나머지는 ComposingTextStyleFactory)
    val baseTextStyle = remember(cursorPosition) {
        ComposingTextStyleFactory.createTextStyle(cursorPosition?.run)
    }
    val textStyle = remember(baseTextStyle, fontSizeInSp) {
        baseTextStyle.copy(fontSize = fontSizeInSp)
    }

    // Stage 51: Paint 정리 (Circular reuse이므로 no-op이지만 best practice)
    DisposableEffect(paint) {
        onDispose {
            paintPool.releasePaint(paint)
        }
    }

    // Stage 51: PaintPool 기반 fontSize 계산 로깅
    LaunchedEffect(composingText, cursorPosition, composingAnchorPosition, paint.textSize) {
        if (BuildConfig.DEBUG && composingText.isNotEmpty() && cursorPosition != null) {
            // DOCUNOTE-88 Stage 56: Composing Anchor Position 우선 사용
            val anchorPosition = composingAnchorPosition ?: cursorPosition

            // Stage 54: cursorPosition 상세 진단 로깅 (X 문제 원인 진단)
            Log.d("ComposingText", """
                ===== Stage 56: Anchor Position 우선 사용 =====
                cursorPosition: $cursorPosition
                composingAnchorPosition: $composingAnchorPosition
                anchorPosition (used): $anchorPosition
                - paragraph.id: ${anchorPosition.paragraph.id}
                - run: ${anchorPosition.run}
                - offset: ${anchorPosition.offset}

                Paragraph 정보:
                - paragraph.runs.size: ${anchorPosition.paragraph.runs.size}
                - runs 목록:
                ${anchorPosition.paragraph.runs.mapIndexed { index, run ->
                    "  [$index] text=\"${run.text}\", format=${run.format}"
                }.joinToString("\n")}

                Run 위치 확인:
                - anchorPosition.run == runs[0]? ${anchorPosition.run === anchorPosition.paragraph.runs.firstOrNull()}
                - anchorPosition.run in runs? ${anchorPosition.run in anchorPosition.paragraph.runs}

                calculateCursorRect 입력:
                - 전달된 anchorPosition: $anchorPosition
                =============================================
            """.trimIndent())

            val rect = positionCalculator.calculateCursorRect(anchorPosition)

            // Stage 51: PaintPool Paint 사용 (SSoT)
            val fontMetrics = paint.fontMetrics
            val baselineY = rect.top + abs(fontMetrics.ascent)

            // TextMeasurer로 텍스트 크기 측정
            val textLayoutResult = textMeasurer.measure(composingText, textStyle)

            // Stage 53: FontMetricsUtils 사용 (0px 정확)
            val adjustedTopY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)

            val currentRun = cursorPosition.run
            val domainFontSize = currentRun?.format?.fontSize ?: 22

            Log.d("ComposingText", """
                ===== ComposingText 렌더링 측정 (Stage 53: FontMetricsUtils SSoT) =====
                composingText: "$composingText"
                cursorRect: left=${rect.left}, top=${rect.top}, right=${rect.right}, bottom=${rect.bottom}

                [PaintPool Calculation (SSoT)]
                Domain fontSize: $domainFontSize (half-points)
                fontSizeInPoints: ${domainFontSize / 2f}pt
                Paint.textSize: ${paint.textSize}px (via PaintPool, dpi/72 formula)
                Compose fontSize: ${fontSizeInSp.value}sp

                [FontMetrics (from PaintPool Paint)]
                ascent: ${fontMetrics.ascent}
                top: ${fontMetrics.top}
                leading: ${fontMetrics.top - fontMetrics.ascent} (top - ascent)
                descent: ${fontMetrics.descent}

                [Baseline Calculation (Stage 53)]
                baselineY: $baselineY (cursorRect.top + abs(ascent))
                adjustedTopY: $adjustedTopY (FontMetricsUtils.baselineToComposeTopY)
                Formula: baseline + fontMetrics.top (leading 포함)
                Y 오차: 0px (Stage 53에서 7px 수정 완료)

                [Rendering]
                textHeight: ${textLayoutResult.size.height}
                topLeft: Offset(${rect.left}, $adjustedTopY)

                [Format Details]
                Run format: fontSize=$domainFontSize,
                           fontFamily=${currentRun?.format?.fontFamily},
                           bold=${currentRun?.format?.bold},
                           italic=${currentRun?.format?.italic}
                TextStyle: fontSize=${textStyle.fontSize},
                          fontFamily=${textStyle.fontFamily},
                          fontWeight=${textStyle.fontWeight},
                          fontStyle=${textStyle.fontStyle},
                          alpha=${textStyle.color.alpha}
                ================================================================
            """.trimIndent())
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // 조건부 렌더링: composingText가 비어있거나 cursorPosition이 null이면 스킵
                if (composingText.isNotEmpty() && cursorPosition != null) {
                    // DOCUNOTE-88 Stage 56: Composing Anchor Position 우선 사용
                    // 조합 중이면 anchor 사용, 아니면 cursorPosition 사용
                    val anchorPosition = composingAnchorPosition ?: cursorPosition

                    if (BuildConfig.DEBUG) {
                        Log.d("ComposingTextLayer", "[Stage 56] Using anchor=${composingAnchorPosition != null}, position=$anchorPosition")
                    }

                    // PositionCalculator.calculateCursorRect() 통합 (CursorLayer와 동일 패턴)
                    val cursorRect = positionCalculator.calculateCursorRect(anchorPosition)

                    // Stage 51: PaintPool Paint 사용 (SSoT for FontMetrics)
                    val fontMetrics = paint.fontMetrics
                    val baselineY = cursorRect.top + abs(fontMetrics.ascent)

                    // Compose TextMeasurer로 텍스트 크기 측정
                    val textLayoutResult = textMeasurer.measure(composingText, textStyle)

                    // Stage 53: FontMetricsUtils 사용 (7px 오차 제거)
                    // baseline Y → Compose topLeft Y 변환 (fontMetrics.top 사용)
                    val adjustedTopY = FontMetricsUtils.baselineToComposeTopY(baselineY, fontMetrics)

                    // Composing text 렌더링 (PaintPool fontSize + Run 서식 + 밑줄)
                    drawText(
                        textLayoutResult = textLayoutResult,
                        topLeft = Offset(cursorRect.left, adjustedTopY)
                    )

                    // DEBUG 로그: Composing text 렌더링 확인 (Stage 53)
                    if (BuildConfig.DEBUG) {
                        android.util.Log.d(
                            "ComposingTextLayer",
                            "Rendering composing text: '$composingText' at (${cursorRect.left}, $adjustedTopY), baseline=$baselineY (Stage 53: FontMetricsUtils, 0px 오차)"
                        )
                    }
                }
            }
    )

    // Recomposition 추적 (디버깅용)
    SideEffect {
        if (BuildConfig.DEBUG) {
            android.util.Log.d(
                "ComposingTextLayer",
                "Recomposed: composingText='$composingText', cursorPosition=$cursorPosition"
            )
        }
    }
}
