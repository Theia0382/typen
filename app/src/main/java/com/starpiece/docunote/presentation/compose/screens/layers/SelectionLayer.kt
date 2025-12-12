package com.starpiece.docunote.presentation.compose.editor.layers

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
import com.starpiece.docunote.presentation.util.PerformanceMonitor
import com.starpiece.docunote.presentation.compose.selection.SelectionState

/**
 * SelectionLayer Composable - 선택 영역 하이라이트 렌더링 레이어
 *
 * 책임:
 * - 선택 영역 하이라이트 렌더링 (반투명 파란색)
 * - drawBehind modifier 사용 (Context7 패턴)
 * - ui.selection.SelectionState 기반 (SSoT 원칙)
 *
 * Phase 4: Pure Compose 애플리케이션
 * - AndroidView wrapper 0개
 * - State Hoisting 패턴 100% 준수
 * - derivedStateOf 사용 금지 (파라미터 값 직접 사용)
 *
 * DOCUNOTE-90 Stage 18: SelectionState 통합
 * - ui.selection.SelectionState 직접 사용
 * - Range.bounds는 이미 화면 좌표 (RectF) - 좌표 변환 불필요
 * - SelectionManager가 유일한 진실 공급원 (SSoT)
 *
 * @param selectionState 선택 영역 상태 (SelectionManager에서 제공)
 * @param modifier Compose Modifier
 */
@Composable
fun SelectionLayer(
    selectionState: SelectionState = SelectionState.None,  // Stage 18: Default for backward compatibility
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

                // 선택 영역 하이라이트 렌더링 (Range 또는 MultiRange)
                when (selectionState) {
                    is SelectionState.Range -> {
                        // 단일 Paragraph 선택: 단일 사각형 렌더링
                        // selectionState.bounds는 이미 RectF 화면 좌표
                        // PositionCalculator 변환 불필요
                        drawRect(
                            color = Color(0x6633B5E5),  // 반투명 파란색 (#33B5E5, alpha=0.4)
                            topLeft = Offset(selectionState.bounds.left, selectionState.bounds.top),
                            size = Size(
                                selectionState.bounds.width(),
                                selectionState.bounds.height()
                            )
                        )

                        // LOG: Selection bounds 정보
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "SelectionLayer",
                                "Highlight (Range): bounds=${selectionState.bounds}, " +
                                        "start=${selectionState.start}, end=${selectionState.end}"
                            )
                        }
                    }
                    is SelectionState.MultiRange -> {
                        // 다중 Paragraph 선택: 각 Paragraph별 사각형 렌더링
                        selectionState.boundsPerParagraph.forEach { (paragraphId, bounds) ->
                            drawRect(
                                color = Color(0x6633B5E5),  // 반투명 파란색 (#33B5E5, alpha=0.4)
                                topLeft = Offset(bounds.left, bounds.top),
                                size = Size(
                                    bounds.width(),
                                    bounds.height()
                                )
                            )
                        }

                        // LOG: MultiRange bounds 정보
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "SelectionLayer",
                                "Highlight (MultiRange): start=${selectionState.startParagraphId}:${selectionState.startOffset}, " +
                                        "end=${selectionState.endParagraphId}:${selectionState.endOffset}, " +
                                        "paragraphs=${selectionState.boundsPerParagraph.size}, " +
                                        "totalBounds=${selectionState.totalBounds}"
                            )
                        }
                    }
                    SelectionState.None -> {
                        // 렌더링하지 않음: Selection 없음
                    }
                    is SelectionState.Hidden -> {
                        // 렌더링하지 않음: Handle Drag/Scroll 중 (하이라이트 임시 숨김)
                    }
                }

                // DOCUNOTE-86 Stage 5: FPS 통계 로그 (DEBUG 빌드에서만)
                if (BuildConfig.DEBUG) {
                    performanceMonitor.logStats(enableWarning = true)
                }
            }
    )

    // LOG: SelectionLayer Recomposition
    SideEffect {
        if (BuildConfig.DEBUG) {
            Log.d(
                "SelectionLayer",
                "Recomposed: state=$selectionState"
            )
        }
    }
}
