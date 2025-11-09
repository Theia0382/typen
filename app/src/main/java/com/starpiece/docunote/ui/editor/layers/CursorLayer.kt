package com.starpiece.docunote.ui.editor.layers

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
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.model.DocumentPosition
import com.starpiece.docunote.presentation.util.PerformanceMonitor

/**
 * CursorLayer: 깜빡이는 커서를 렌더링하는 독립 레이어
 *
 * 책임:
 * - 커서 위치 렌더링 (검은색 세로선, 2.dp 굵기)
 * - 커서 깜빡임 애니메이션 (500ms 주기, 부드러운 전환)
 * - 조건부 렌더링 (cursorPosition이 null일 때 스킵)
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
 * @param cursorPosition 커서 위치 (null이면 렌더링 스킵)
 * @param positionCalculator 좌표 계산기 (DocumentPosition → Rect 변환)
 * @param modifier Compose Modifier
 */
@Composable
fun CursorLayer(
    cursorPosition: DocumentPosition?,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    // DOCUNOTE-86 Stage 5: 성능 모니터링
    val performanceMonitor = remember { PerformanceMonitor("CursorLayer") }

    // 커서 깜빡임 애니메이션 (500ms 주기, 부드러운 전환)
    val infiniteTransition = rememberInfiniteTransition(label = "cursorBlink")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursorAlpha"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // DOCUNOTE-86 Stage 5: 프레임 시작 기록
                performanceMonitor.recordFrame()

                // 조건부 렌더링: cursorPosition이 null이면 스킵
                if (cursorPosition != null) {
                    // DOCUNOTE-86 Stage 1: PositionCalculator.calculateCursorRect() 통합
                    val cursorRect = positionCalculator.calculateCursorRect(cursorPosition)

                    // 깜빡이는 커서 렌더링 (검은색 세로선, 2.dp 굵기)
                    drawLine(
                        color = Color.Black.copy(alpha = alpha),
                        start = Offset(cursorRect.left, cursorRect.top),
                        end = Offset(cursorRect.left, cursorRect.bottom),
                        strokeWidth = 2.dp.toPx()
                    )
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
            android.util.Log.d(
                "CursorLayer",
                "Recomposed: position=$cursorPosition, alpha=$alpha"
            )
        }
    }
}
