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
import com.starpiece.docunote.domain.layout.TransformState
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
 * DOCUNOTE-101 Stage 15: Canvas Transform 제거
 * - bounds는 이미 Screen 좌표로 계산됨 (PositionCalculator에서 Transform 적용)
 * - Canvas Transform 적용 시 Double Transformation 발생
 * - TransformState 파라미터 유지 (향후 필요 시 활용)
 *
 * DOCUNOTE-101 Stage 21: 좌표 변환 수정 (좌표 변환 아키텍처 재설계)
 * - calculateSelectionBounds()는 zoomLevel=1.0 고정으로 Content 좌표 반환
 * - transformState.contentToScreen()으로 Screen 좌표 변환 필수
 * - 줌/패닝 상태에서 선택 영역 및 핸들이 올바른 위치에 렌더링됨
 *
 * @param selectionState 선택 영역 상태 (SelectionManager에서 제공)
 * @param transformState 줌/패닝 변환 상태 (Content -> Screen 변환에 사용)
 * @param modifier Compose Modifier
 */
@Composable
fun SelectionLayer(
    selectionState: SelectionState = SelectionState.None,  // Stage 18: Default for backward compatibility
    transformState: TransformState = TransformState.IDENTITY,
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

                // DOCUNOTE-101 Stage 15/21: Canvas Transform 제거 & 좌표 변환 수정
                // - Stage 15: Canvas Transform 제거 (Double Transformation 방지)
                // - Stage 21: bounds는 Content 좌표 (zoomLevel=1.0 고정)
                //             transformState.contentToScreen()으로 Screen 좌표 변환 필수

                // 선택 영역 하이라이트 렌더링 (Range 또는 MultiRange)
                // DOCUNOTE-101 Stage 21: bounds는 Content 좌표 -> Screen 좌표 변환 필요
                when (selectionState) {
                    is SelectionState.Range -> {
                        // 단일 Paragraph 선택: 단일 사각형 렌더링
                        // DOCUNOTE-101 Stage 21: Content -> Screen 좌표 변환
                        val contentBounds = selectionState.bounds
                        val (screenLeft, screenTop) = transformState.contentToScreen(
                            contentBounds.left, contentBounds.top
                        )
                        val (screenRight, screenBottom) = transformState.contentToScreen(
                            contentBounds.right, contentBounds.bottom
                        )

                        drawRect(
                            color = Color(0x6633B5E5),  // 반투명 파란색 (#33B5E5, alpha=0.4)
                            topLeft = Offset(screenLeft, screenTop),
                            size = Size(
                                screenRight - screenLeft,
                                screenBottom - screenTop
                            )
                        )

                        // LOG: Selection bounds 정보
                        if (BuildConfig.DEBUG) {
                            Log.d(
                                "SelectionLayer",
                                "Highlight (Range): contentBounds=$contentBounds, " +
                                        "screenBounds=($screenLeft, $screenTop, $screenRight, $screenBottom), " +
                                        "start=${selectionState.start}, end=${selectionState.end}, " +
                                        "scale=${transformState.scale}"
                            )
                        }
                    }
                    is SelectionState.MultiRange -> {
                        // 다중 Paragraph 선택: 각 Paragraph별 사각형 렌더링
                        // DOCUNOTE-101 Stage 21: 각 bounds에 Content -> Screen 변환 적용
                        selectionState.boundsPerParagraph.forEach { (paragraphId, contentBounds) ->
                            val (screenLeft, screenTop) = transformState.contentToScreen(
                                contentBounds.left, contentBounds.top
                            )
                            val (screenRight, screenBottom) = transformState.contentToScreen(
                                contentBounds.right, contentBounds.bottom
                            )

                            drawRect(
                                color = Color(0x6633B5E5),  // 반투명 파란색 (#33B5E5, alpha=0.4)
                                topLeft = Offset(screenLeft, screenTop),
                                size = Size(
                                    screenRight - screenLeft,
                                    screenBottom - screenTop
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
                                        "totalBounds=${selectionState.totalBounds}, " +
                                        "scale=${transformState.scale}"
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
                // DOCUNOTE-101 Stage 21: transformState 전달하여 Content -> Screen 변환 적용
                if (selectionState.shouldShowSelectionHandles()) {
                    drawSelectionHandles(selectionState, density, transformState)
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
 * DOCUNOTE-101 Stage 21: 좌표 변환 수정
 * - SelectionHandleCalculator가 반환하는 좌표는 Content 좌표
 * - transformState.contentToScreen()으로 Screen 좌표 변환 필수
 *
 * @param selectionState 현재 선택 상태
 * @param density Compose Density (dp -> px 변환용)
 * @param transformState 줌/패닝 변환 상태 (Content -> Screen 변환에 사용)
 */
private fun DrawScope.drawSelectionHandles(
    selectionState: SelectionState,
    density: Density,
    transformState: TransformState
) {
    // 핸들 디자인 파라미터
    val barWidthPx = with(density) { 2.dp.toPx() }  // 세로 바 너비: 2dp
    val teardropDiameterPx = with(density) { 24.dp.toPx() }  // 물방울 직경: 24dp
    val teardropRadiusPx = teardropDiameterPx / 2f  // 물방울 반지름: 12dp

    // 핸들 색상: Material Blue 500 (#2196F3)
    val handleColor = Color(0xFF2196F3)

    // Stage 7: 시작/끝 핸들 각각의 bounds 계산 (다중 Paragraph 지원)
    // DOCUNOTE-101 Stage 21: bounds는 Content 좌표 (Screen 변환 필요)
    val startHandleBounds = SelectionHandleCalculator.getStartHandleBounds(selectionState)
    val endHandleBounds = SelectionHandleCalculator.getEndHandleBounds(selectionState)

    // 시작 핸들 위치 계산 (Content 좌표)
    val startHandleCenter = SelectionHandleCalculator.calculateStartHandlePosition(
        selectionState, density
    )

    // 끝 핸들 위치 계산 (Content 좌표)
    val endHandleCenter = SelectionHandleCalculator.calculateEndHandlePosition(
        selectionState, density
    )

    // 시작 핸들 렌더링 (세로 바 + 원형 핸들)
    startHandleCenter?.let { contentCenter ->
        startHandleBounds?.let { contentBounds ->
            // DOCUNOTE-101 Stage 21: Content -> Screen 좌표 변환
            val (screenCenterX, _) = transformState.contentToScreen(contentCenter.x, contentCenter.y)
            val (_, screenBoundsTop) = transformState.contentToScreen(contentBounds.left, contentBounds.top)
            val (_, screenBoundsBottom) = transformState.contentToScreen(contentBounds.left, contentBounds.bottom)

            // 세로 바: 시작 Paragraph bounds 기준 (Screen 좌표)
            drawLine(
                color = handleColor,
                start = Offset(screenCenterX, screenBoundsTop),
                end = Offset(screenCenterX, screenBoundsBottom),
                strokeWidth = barWidthPx
            )

            // 핸들: 세로 바 하단에 연결 (24dp 원형) (Screen 좌표)
            drawHandle(
                color = handleColor,
                center = Offset(screenCenterX, screenBoundsBottom),
                radius = teardropRadiusPx * transformState.scale // 핸들 크기도 scale 적용
            )
        }

        // LOG: 시작 핸들 위치
        if (BuildConfig.DEBUG) {
            val (screenX, screenY) = transformState.contentToScreen(contentCenter.x, contentCenter.y)
            Log.d(
                "SelectionLayer",
                "Start Handle: contentCenter=$contentCenter, contentBounds=$startHandleBounds, " +
                        "screenCenter=($screenX, $screenY), scale=${transformState.scale}"
            )
        }
    }

    // 끝 핸들 렌더링 (세로 바 + 원형 핸들)
    endHandleCenter?.let { contentCenter ->
        endHandleBounds?.let { contentBounds ->
            // DOCUNOTE-101 Stage 21: Content -> Screen 좌표 변환
            val (screenCenterX, _) = transformState.contentToScreen(contentCenter.x, contentCenter.y)
            val (_, screenBoundsTop) = transformState.contentToScreen(contentBounds.left, contentBounds.top)
            val (_, screenBoundsBottom) = transformState.contentToScreen(contentBounds.left, contentBounds.bottom)

            // 세로 바: 끝 Paragraph bounds 기준 (Screen 좌표)
            drawLine(
                color = handleColor,
                start = Offset(screenCenterX, screenBoundsTop),
                end = Offset(screenCenterX, screenBoundsBottom),
                strokeWidth = barWidthPx
            )

            // 핸들: 세로 바 하단에 연결 (24dp 원형) (Screen 좌표)
            drawHandle(
                color = handleColor,
                center = Offset(screenCenterX, screenBoundsBottom),
                radius = teardropRadiusPx * transformState.scale // 핸들 크기도 scale 적용
            )
        }

        // LOG: 끝 핸들 위치
        if (BuildConfig.DEBUG) {
            val (screenX, screenY) = transformState.contentToScreen(contentCenter.x, contentCenter.y)
            Log.d(
                "SelectionLayer",
                "End Handle: contentCenter=$contentCenter, contentBounds=$endHandleBounds, " +
                        "screenCenter=($screenX, $screenY), scale=${transformState.scale}"
            )
        }
    }
}

/**
 * DrawScope 확장 함수: 선택 핸들 원형 그리기
 *
 * @param color 핸들 색상
 * @param center 핸들 위치 (세로 바 하단)
 * @param radius 핸들 반지름 (12dp)
 */
private fun DrawScope.drawHandle(
    color: Color,
    center: Offset,
    radius: Float
) {
    // 원의 중심 (바 하단 아래로 radius만큼)
    val circleCenterY = center.y + radius

    drawCircle(
        color = color,
        radius = radius,
        center = Offset(center.x, circleCenterY)
    )
}
