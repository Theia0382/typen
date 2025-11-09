package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.viewstate.EditorViewState
import com.starpiece.docunote.presentation.util.PerformanceMonitor

/**
 * SelectionLayer Composable - 선택 영역 하이라이트 렌더링 레이어
 *
 * 책임:
 * - 선택 영역 하이라이트 렌더링 (반투명 파란색)
 * - drawBehind modifier 사용 (Context7 패턴)
 * - EditorViewState.selectionState 기반
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 0개
 * - State Hoisting 패턴 100% 준수
 * - derivedStateOf 사용 금지 (파라미터 값 직접 사용)
 *
 * **Note**: Task 2.1에서는 임시 하이라이트로 기본 구조만 구현.
 * PositionCalculator.calculateRect() 메서드가 아직 구현되지 않아,
 * 향후 Task 2.2+에서 실제 좌표 계산 통합 예정.
 *
 * @param selectionState 선택 영역 상태 (null이면 렌더링 스킵)
 * @param positionCalculator 좌표 계산 인터페이스 (향후 calculateRect 사용)
 * @param modifier Compose Modifier
 */
@Composable
fun SelectionLayer(
    selectionState: EditorViewState.SelectionState?,
    positionCalculator: PositionCalculator,
    modifier: Modifier = Modifier
) {
    // DOCUNOTE-86 Stage 5: 성능 모니터링
    val performanceMonitor = remember { PerformanceMonitor("SelectionLayer") }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // DOCUNOTE-86 Stage 5: 프레임 시작 기록
                performanceMonitor.recordFrame()

                if (selectionState != null) {
                    // LOG-2.2.2: 선택 영역 DocumentPosition 정보
                    if (BuildConfig.DEBUG) {
                        val startText = selectionState.start.run?.text ?: ""
                        val endText = selectionState.end.run?.text ?: ""
                        Log.d(
                            "SelectionLayer",
                            "Start: text='$startText', offset=${selectionState.start.offset}"
                        )
                        Log.d(
                            "SelectionLayer",
                            "End: text='$endText', offset=${selectionState.end.offset}"
                        )
                    }

                    // DOCUNOTE-86 Stage 1: PositionCalculator.calculateRect() 통합
                    val startRect = positionCalculator.calculateRect(selectionState.start)
                    val endRect = positionCalculator.calculateRect(selectionState.end)

                    // LOG-2.2.1: PositionCalculator 호출 결과
                    if (BuildConfig.DEBUG) {
                        Log.d("SelectionLayer", "PositionCalculator.calculateRect() called")
                        Log.d("SelectionLayer", "startRect: [${startRect.left}, ${startRect.top}, ${startRect.right}, ${startRect.bottom}]")
                        Log.d("SelectionLayer", "endRect: [${endRect.left}, ${endRect.top}, ${endRect.right}, ${endRect.bottom}]")
                    }

                    // 선택 영역 하이라이트 계산
                    // 간단한 구현: start.left ~ end.right, 높이는 start와 end의 union
                    val highlightLeft = minOf(startRect.left, endRect.left)
                    val highlightTop = minOf(startRect.top, endRect.top)
                    val highlightRight = maxOf(startRect.right, endRect.right)
                    val highlightBottom = maxOf(startRect.bottom, endRect.bottom)

                    // 반투명 파란색 하이라이트
                    drawRect(
                        color = Color.Blue.copy(alpha = 0.3f),
                        topLeft = Offset(highlightLeft, highlightTop),
                        size = Size(
                            width = highlightRight - highlightLeft,
                            height = highlightBottom - highlightTop
                        )
                    )

                    // LOG-2.1.2: 하이라이트 영역 좌표
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            "SelectionLayer",
                            "Highlight rect: [${highlightLeft}, ${highlightTop}, ${highlightRight}, ${highlightBottom}]"
                        )
                    }
                }

                // DOCUNOTE-86 Stage 5: FPS 통계 로그 (DEBUG 빌드에서만)
                if (BuildConfig.DEBUG) {
                    performanceMonitor.logStats(enableWarning = true)
                }
            }
    )

    // LOG-2.1.1: SelectionLayer Recomposition
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d(
                "SelectionLayer",
                "Recomposed: selection=${selectionState != null}"
            )
        }
    }
}
