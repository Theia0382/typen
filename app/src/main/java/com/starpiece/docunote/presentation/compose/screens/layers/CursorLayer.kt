package com.starpiece.docunote.presentation.compose.editor.layers

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.TransformState
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.presentation.util.PerformanceMonitor

/**
 * CursorLayer: 깜빡이는 커서를 렌더링하는 독립 레이어
 *
 * 책임:
 * - 커서 위치 렌더링 (검은색 세로선, 2.dp 굵기)
 * - 커서 깜빡임 애니메이션 (500ms 주기, 부드러운 전환)
 * - 조건부 렌더링 (cursorPosition이 null일 때 스킵)
 * - 빈 단락 선택 시각적 피드백 (DOCUNOTE-88 Stage 23)
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 없음
 * - Compose Animation 활용 (rememberInfiniteTransition)
 * - MainEditorView.onDraw() 로직 제거
 *
 * Phase 3.5 교훈 반영:
 * - ✅ State Hoisting 패턴 (파라미터 값 직접 사용)
 * - ✅ SideEffect로 recomposition 추적
 * - ✅ BuildConfig.DEBUG 조건부 로그
 * - ❌ derivedStateOf 사용 금지
 *
 * DOCUNOTE-101 Stage 11: TransformState 적용
 * - Canvas에 scale/translate 변환 적용
 * - 줌/패닝 시 커서 위치가 텍스트와 동기화됨
 *
 * @param cursorPosition 커서 위치 (null이면 렌더링 스킵)
 * @param positionCalculator 좌표 계산기 (DocumentPosition → Rect 변환)
 * @param transformState 줌/패닝 변환 상태 (DOCUNOTE-101 Stage 11)
 * @param modifier Compose Modifier
 */
@Composable
fun CursorLayer(
    cursorPosition: DocumentPosition?,
    positionCalculator: PositionCalculator,
    transformState: TransformState = TransformState.IDENTITY,
    modifier: Modifier = Modifier
) {
    // DOCUNOTE-86 Stage 5: 성능 모니터링
    val performanceMonitor = remember { PerformanceMonitor("CursorLayer") }

    // DOCUNOTE-90 임시: 커서 깜빡임 비활성화 (RepeatMode.Reverse 버그 회피)
    // TODO: 깜빡임 애니메이션 수정 필요
    val alpha = 1f  // 항상 보이게 설정

    // 원래 코드 (주석 처리):
    // val infiniteTransition = rememberInfiniteTransition(label = "cursorBlink")
    // val alpha by infiniteTransition.animateFloat(
    //     initialValue = 1f,
    //     targetValue = 0f,
    //     animationSpec = infiniteRepeatable(
    //         animation = tween(durationMillis = 500),
    //         repeatMode = RepeatMode.Reverse
    //     ),
    //     label = "cursorAlpha"
    // )

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // DOCUNOTE-86 Stage 5: 프레임 시작 기록
                performanceMonitor.recordFrame()

                // 조건부 렌더링: cursorPosition이 null이면 스킵
                if (cursorPosition != null) {
                    // DOCUNOTE-101 Stage 11: Canvas Transform 적용
                    val nativeCanvas = drawContext.canvas.nativeCanvas
                    nativeCanvas.save()
                    nativeCanvas.scale(transformState.scale, transformState.scale)
                    nativeCanvas.translate(-transformState.offsetX, -transformState.offsetY)

                    // DOCUNOTE-86 Stage 1: PositionCalculator.calculateCursorRect() 통합
                    val cursorRect = positionCalculator.calculateCursorRect(cursorPosition)

                    // DOCUNOTE-88 Stage 23: 빈 단락 선택 시각적 피드백
                    val paragraph = cursorPosition.paragraph

                    // DOCUNOTE-90: 가설 C 검증 - Compose recomposition 시점의 paragraph.runs 상태
                    if (com.starpiece.docunote.BuildConfig.DEBUG) {
                        android.util.Log.d("CURSOR_LAYER", "[Render] paragraph.id=${paragraph.id}, runs=${paragraph.runs.map { it.text }}, runs.size=${paragraph.runs.size}, isEmpty=${paragraph.isEmpty()}")
                    }

                    val isEmptyParagraph = paragraph.isEmpty()

                    if (isEmptyParagraph) {
                        // 빈 단락: 얇은 선택 영역 표시 (반투명 파란색)
                        if (BuildConfig.DEBUG) {
                            android.util.Log.d(
                                "CursorLayer",
                                "[Stage 23] Empty paragraph cursor, drawing indicator for paragraph=${paragraph.id}"
                            )
                        }

                        val indicatorWidth = 2.dp.toPx()
                        drawRect(
                            color = Color.Blue.copy(alpha = 0.3f * alpha), // 애니메이션 적용
                            topLeft = Offset(cursorRect.left, cursorRect.top),
                            size = androidx.compose.ui.geometry.Size(
                                width = indicatorWidth,
                                height = cursorRect.bottom - cursorRect.top
                            )
                        )
                    } else {
                        // 일반 커서: 깜빡이는 검은색 세로선 (2.dp 굵기)
                        drawLine(
                            color = Color.Black.copy(alpha = alpha),
                            start = Offset(cursorRect.left, cursorRect.top),
                            end = Offset(cursorRect.left, cursorRect.bottom),
                            strokeWidth = 2.dp.toPx()
                        )
                    }

                    // DOCUNOTE-101 Stage 11: Transform 복원
                    nativeCanvas.restore()
                }

                // DOCUNOTE-86 Stage 5: FPS 통계 로그 (DEBUG 빌드에서만)
                if (BuildConfig.DEBUG) {
                    performanceMonitor.logStats(enableWarning = true)
                }
            }
    )

    // Recomposition 추적 (디버깅용)
    SideEffect {
        if (BuildConfig.DEBUG) {
            // DOCUNOTE-88 Stage 55: 상세 로깅 확장
            val cursorRect = if (cursorPosition != null) {
                positionCalculator.calculateCursorRect(cursorPosition)
            } else {
                null
            }

            android.util.Log.d("CursorDebug", """
                ===== CursorLayer SideEffect =====
                cursorPosition: $cursorPosition
                cursorPosition.run: ${cursorPosition?.run}
                cursorRect: left=${cursorRect?.left}, top=${cursorRect?.top},
                           width=${cursorRect?.width}, height=${cursorRect?.height}
                visible: ${cursorRect != null && cursorRect.height > 0}
                alpha: $alpha
                ===================================
            """.trimIndent())
        }
    }
}
