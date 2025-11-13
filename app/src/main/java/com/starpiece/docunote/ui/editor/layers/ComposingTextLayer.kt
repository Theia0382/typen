package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition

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
 *
 * Baseline Alignment (Stage 47):
 * - RenderingPipeline과 동일한 0.8 공식 사용
 * - baseline = cursorRect.top + height * 0.8f
 * - Compose drawText는 topLeft 기준이므로 역산 필요
 * - topLeft.y = baseline - textHeight * 0.8f
 * - 이를 통해 Document 텍스트와 ComposingText의 baseline 일치 보장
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
 * @param positionCalculator 좌표 계산기 (DocumentPosition → Rect 변환)
 * @param modifier Compose Modifier
 */
@Composable
fun ComposingTextLayer(
    composingText: String,
    cursorPosition: DocumentPosition?,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    // TextMeasurer 생성 (Compose API for text measurement and rendering)
    val textMeasurer = rememberTextMeasurer()

    // TextStyle 생성: cursorPosition의 Run 서식 기반 (Stage 42)
    val textStyle = remember(cursorPosition) {
        ComposingTextStyleFactory.createTextStyle(cursorPosition?.run)
    }

    // Stage 45: ComposingText 위치/크기 측정 로깅
    // Stage 47: Baseline 정렬 로깅 추가
    LaunchedEffect(composingText, cursorPosition) {
        if (BuildConfig.DEBUG && composingText.isNotEmpty() && cursorPosition != null) {
            val rect = positionCalculator.calculateCursorRect(cursorPosition)
            val boundsHeight = rect.bottom - rect.top
            val baselineY = rect.top + boundsHeight * 0.8f

            // TextMeasurer로 텍스트 크기 측정
            val textLayoutResult = textMeasurer.measure(composingText, textStyle)
            val adjustedTopY = baselineY - textLayoutResult.size.height * 0.8f

            Log.d("ComposingText", """
                ===== ComposingText 렌더링 측정 =====
                composingText: "$composingText"
                cursorRect: left=${rect.left}, top=${rect.top}, right=${rect.right}, bottom=${rect.bottom}
                boundsHeight: $boundsHeight
                baselineY: $baselineY (top + height * 0.8)
                textHeight: ${textLayoutResult.size.height}
                adjusted topY: $adjustedTopY (baseline - textHeight * 0.8)
                topLeft: Offset(${rect.left}, $adjustedTopY)
                Run format: fontSize=${cursorPosition.run?.format?.fontSize},
                           fontFamily=${cursorPosition.run?.format?.fontFamily},
                           bold=${cursorPosition.run?.format?.bold},
                           italic=${cursorPosition.run?.format?.italic}
                TextStyle: fontSize=${textStyle.fontSize},
                          fontFamily=${textStyle.fontFamily},
                          fontWeight=${textStyle.fontWeight},
                          fontStyle=${textStyle.fontStyle},
                          alpha=${textStyle.color.alpha}
                =====================================
            """.trimIndent())
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // 조건부 렌더링: composingText가 비어있거나 cursorPosition이 null이면 스킵
                if (composingText.isNotEmpty() && cursorPosition != null) {
                    // PositionCalculator.calculateCursorRect() 통합 (CursorLayer와 동일 패턴)
                    val cursorRect = positionCalculator.calculateCursorRect(cursorPosition)

                    // Stage 47: 0.8 공식으로 baseline 계산 (RenderingPipeline과 동일)
                    val boundsHeight = cursorRect.bottom - cursorRect.top
                    val baselineY = cursorRect.top + boundsHeight * 0.8f

                    // Compose TextMeasurer로 텍스트 크기 측정
                    val textLayoutResult = textMeasurer.measure(composingText, textStyle)

                    // baseline에서 텍스트 높이의 0.8을 빼서 topLeft Y 계산
                    // (Compose drawText는 topLeft 기준, Canvas drawText는 baseline 기준)
                    val adjustedTopY = baselineY - textLayoutResult.size.height * 0.8f

                    // Composing text 렌더링 (Run 서식 + 밑줄 + 반투명)
                    drawText(
                        textLayoutResult = textLayoutResult,
                        topLeft = Offset(cursorRect.left, adjustedTopY)
                    )

                    // DEBUG 로그: Composing text 렌더링 확인
                    if (BuildConfig.DEBUG) {
                        android.util.Log.d(
                            "ComposingTextLayer",
                            "Rendering composing text: '$composingText' at (${cursorRect.left}, $adjustedTopY), baseline=$baselineY"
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
