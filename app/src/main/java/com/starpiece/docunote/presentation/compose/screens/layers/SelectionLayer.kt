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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.BuildConfig
import com.starpiece.docunote.presentation.util.PerformanceMonitor
import com.starpiece.docunote.presentation.compose.selection.SelectionState
import com.starpiece.docunote.presentation.compose.selection.SelectionHandleCalculator

/**
 * SelectionLayer Composable - 선택 영역 하이라이트 렌더링 레이어
 *
 * 책임:
 * - 선택 영역 하이라이트 렌더링 (반투명 파란색)
 * - 선택 핸들 렌더링 (DOCUNOTE-48 Stage 1)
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
 * DOCUNOTE-48 Stage 1: 선택 핸들 렌더링
 * - SelectionHandleCalculator를 사용하여 핸들 위치 계산
 * - Range, MultiRange, Hidden 상태일 때 핸들 표시
 * - 핸들 스펙: 24dp 원형, #2196F3 색상, bounds.bottom + 4dp 위치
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

    // DOCUNOTE-48 Stage 1: Density for handle position calculation
    val density = LocalDensity.current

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

                // DOCUNOTE-48 Stage 1: 선택 핸들 렌더링
                if (selectionState.shouldShowSelectionHandles()) {
                    drawSelectionHandles(selectionState, density)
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

/**
 * DrawScope 확장 함수: 선택 핸들 렌더링
 *
 * DOCUNOTE-48: 선택 핸들 렌더링 (세로 바 + 물방울 모양)
 *
 * ## 렌더링 내용
 * - 시작 핸들: SelectionHandleCalculator.calculateStartHandlePosition()
 * - 끝 핸들: SelectionHandleCalculator.calculateEndHandlePosition()
 * - 핸들 스펙: 세로 바 (2dp x 선택 영역 높이) + 물방울 (24dp Teardrop), #2196F3 색상
 *
 * ## 디자인 스펙 (2차 수정)
 * - 세로 바: 2dp 너비, 선택 영역 높이와 동일, 핸들 중심에서 위로 연장
 * - 물방울: 24dp 직경 Teardrop 모양 (Path 사용), 세로 바 하단에 연결
 * - 색상: Material Blue 500 (#2196F3)
 *
 * ## 상태별 처리
 * - Range: 단일 Paragraph 선택 -> 2개 핸들 (좌/우)
 * - MultiRange: 다중 Paragraph 선택 -> 2개 핸들 (첫/마지막 Paragraph)
 * - Hidden: 드래그 중 -> 2개 핸들 유지 (previousRange/previousMultiRange 기반)
 * - None: 핸들 표시 안 함
 *
 * @param selectionState 현재 선택 상태
 * @param density Compose Density (dp -> px 변환용)
 */
private fun DrawScope.drawSelectionHandles(
    selectionState: SelectionState,
    density: Density
) {
    // 핸들 디자인 파라미터
    val barWidthPx = with(density) { 2.dp.toPx() }  // 세로 바 너비: 2dp
    val teardropDiameterPx = with(density) { 24.dp.toPx() }  // 물방울 직경: 24dp
    val teardropRadiusPx = teardropDiameterPx / 2f  // 물방울 반지름: 12dp

    // 핸들 색상: Material Blue 500 (#2196F3)
    val handleColor = Color(0xFF2196F3)

    // 선택 영역 bounds 가져오기 (바 높이 계산용)
    val selectionBounds = when (selectionState) {
        is SelectionState.Range -> selectionState.bounds
        is SelectionState.MultiRange -> selectionState.totalBounds
        is SelectionState.Hidden -> selectionState.previousRange?.bounds
            ?: selectionState.previousMultiRange?.totalBounds
        SelectionState.None -> null
    }

    // 바 높이: 선택 영역 높이와 동일
    val barHeightPx = selectionBounds?.height() ?: with(density) { 20.dp.toPx() }

    // 시작 핸들 위치 계산
    val startHandleCenter = SelectionHandleCalculator.calculateStartHandlePosition(
        selectionState, density
    )

    // 끝 핸들 위치 계산
    val endHandleCenter = SelectionHandleCalculator.calculateEndHandlePosition(
        selectionState, density
    )

    // 시작 핸들 렌더링 (세로 바 + 물방울)
    startHandleCenter?.let { center ->
        selectionBounds?.let { bounds ->
            // 세로 바: 선택 영역 상단부터 하단까지 정확히 일치
            drawLine(
                color = handleColor,
                start = Offset(center.x, bounds.top),
                end = Offset(center.x, bounds.bottom),
                strokeWidth = barWidthPx
            )

            // 물방울: 세로 바 하단(bounds.bottom)에 연결 (24dp Teardrop)
            drawTeardrop(
                color = handleColor,
                center = Offset(center.x, bounds.bottom),
                radius = teardropRadiusPx
            )
        }

        // LOG: 시작 핸들 위치
        if (BuildConfig.DEBUG) {
            Log.d(
                "SelectionLayer",
                "Start Handle: center=$center, barHeight=$barHeightPx, teardropRadius=$teardropRadiusPx"
            )
        }
    }

    // 끝 핸들 렌더링 (세로 바 + 물방울)
    endHandleCenter?.let { center ->
        selectionBounds?.let { bounds ->
            // 세로 바: 선택 영역 상단부터 하단까지 정확히 일치
            drawLine(
                color = handleColor,
                start = Offset(center.x, bounds.top),
                end = Offset(center.x, bounds.bottom),
                strokeWidth = barWidthPx
            )

            // 물방울: 세로 바 하단(bounds.bottom)에 연결 (24dp Teardrop)
            drawTeardrop(
                color = handleColor,
                center = Offset(center.x, bounds.bottom),
                radius = teardropRadiusPx
            )
        }

        // LOG: 끝 핸들 위치
        if (BuildConfig.DEBUG) {
            Log.d(
                "SelectionLayer",
                "End Handle: center=$center, barHeight=$barHeightPx, teardropRadius=$teardropRadiusPx"
            )
        }
    }
}

/**
 * DrawScope 확장 함수: 물방울(Teardrop) 모양 그리기
 *
 * ## 모양 설명 (3차 수정)
 * - 위쪽: 뾰족한 꼭짓점 (세로 바 하단 = bounds.bottom과 일치)
 * - 아래쪽: 완전히 둥근 반원
 * - 전체 높이: radius * 2.2 (약 26.4dp, 24dp 직경 기준)
 *
 * ## Path 구조
 * ```
 *     ▽  ← 뾰족한 꼭짓점 (center.y)
 *    / \
 *   /   \
 *  (     ) ← 둥근 하단 (완전한 반원)
 *   \___/
 * ```
 *
 * ## 렌더링 순서
 * 1. 뾰족한 꼭짓점에서 시작 (center.x, center.y)
 * 2. 좌측으로 내려가며 곡선 (Quadratic Bezier)
 * 3. 하단 반원 (arcTo, 180도)
 * 4. 우측에서 꼭짓점으로 올라가며 곡선 (Quadratic Bezier)
 * 5. close()로 경로 닫기
 *
 * @param color 물방울 색상
 * @param center 물방울 꼭짓점 위치 (세로 바 하단 = bounds.bottom)
 * @param radius 물방울 반지름 (12dp)
 */
private fun DrawScope.drawTeardrop(
    color: Color,
    center: Offset,
    radius: Float
) {
    val path = Path().apply {
        // 1. 뾰족한 꼭짓점 (세로 바 하단, bounds.bottom)
        val tipX = center.x
        val tipY = center.y
        moveTo(tipX, tipY)

        // 원의 중심 Y 좌표 (꼭짓점 아래)
        val circleCenterY = tipY + radius * 1.2f

        // 2. 좌측으로 내려가며 곡선 (Quadratic Bezier: 꼭짓점 -> 원의 좌측)
        val leftCircleX = tipX - radius
        val leftCircleY = circleCenterY
        val controlLeftX = tipX - radius * 0.4f
        val controlLeftY = tipY + radius * 0.5f

        quadraticTo(
            controlLeftX, controlLeftY,  // 제어점
            leftCircleX, leftCircleY  // 원의 좌측
        )

        // 3. 하단 반원 (arcTo: 좌측 -> 하단 -> 우측)
        arcTo(
            rect = androidx.compose.ui.geometry.Rect(
                left = tipX - radius,
                top = circleCenterY - radius,
                right = tipX + radius,
                bottom = circleCenterY + radius
            ),
            startAngleDegrees = 180f,  // 좌측에서 시작
            sweepAngleDegrees = 180f,  // 하단을 거쳐 우측까지
            forceMoveTo = false
        )

        // 4. 우측에서 꼭짓점으로 올라가며 곡선 (Quadratic Bezier: 원의 우측 -> 꼭짓점)
        val controlRightX = tipX + radius * 0.4f
        val controlRightY = tipY + radius * 0.5f

        quadraticTo(
            controlRightX, controlRightY,  // 제어점
            tipX, tipY  // 꼭짓점으로 복귀
        )

        close()
    }

    drawPath(
        path = path,
        color = color,
        style = Fill
    )
}
