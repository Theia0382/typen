package com.starpiece.docunote.ui.editor.layers

import android.util.Log
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.presentation.viewstate.EditorViewState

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
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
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

                    // TODO: Task 2.2 - PositionCalculator.calculateRect() 통합
                    // LOG-2.2.1: PositionCalculator 호출 (향후 구현 시)
                    // if (BuildConfig.DEBUG) {
                    //     Log.d("SelectionLayer", "PositionCalculator.calculateRect() called")
                    // }
                    // val startRect = positionCalculator.calculateRect(selectionState.start)
                    // val endRect = positionCalculator.calculateRect(selectionState.end)

                    // 임시 하이라이트 (기본 구조 검증용)
                    // 실제 좌표는 PositionCalculator.calculateRect() 구현 후 계산
                    val tempStartX = 100f
                    val tempStartY = 100f
                    val tempWidth = 200f
                    val tempHeight = 30f

                    // 반투명 파란색 하이라이트
                    drawRect(
                        color = Color.Blue.copy(alpha = 0.3f),
                        topLeft = Offset(tempStartX, tempStartY),
                        size = Size(width = tempWidth, height = tempHeight)
                    )

                    // LOG-2.1.2: 하이라이트 영역 좌표 (임시)
                    if (BuildConfig.DEBUG) {
                        Log.d(
                            "SelectionLayer",
                            "Highlight rect (temp): [${tempStartX}, ${tempStartY}, " +
                                    "${tempStartX + tempWidth}, ${tempStartY + tempHeight}]"
                        )
                    }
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
