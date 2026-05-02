package com.starpiece.docunote.presentation.compose.selection

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.starpiece.docunote.domain.editor.model.SelectionState
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import kotlin.math.sqrt

/**
 * Selection Handle 위치 계산 및 히트 테스트 유틸리티
 *
 * ## 책임
 * - 시작/끝 핸들의 화면 좌표 계산
 * - 터치 좌표가 핸들 영역 내인지 판별 (히트 테스트)
 * - 핸들 크기 및 터치 영역 상수 관리
 *
 * ## 설계 원칙
 * - SRP (Single Responsibility Principle): 핸들 관련 계산만 담당
 * - Compose 네이티브 타입 사용 (Offset, Density)
 * - SelectionState에 의존 (SSoT 원칙)
 * - Stateless: 모든 메서드는 파라미터로 상태를 받음
 *
 * ## 핸들 스펙
 * - 시각적 크기: 24dp (Material Design 권장)
 * - 터치 영역: 48dp (Android 최소 터치 영역) -> 반지름 24dp
 * - 색상: #2196F3 (Material Blue 500)
 * - 위치: Selection bounds 하단 + 4dp 오프셋
 *
 * ## 사용처
 * - SelectionLayer: 핸들 렌더링 위치 계산
 * - UnifiedGestureLayer: 터치 시 핸들 히트 테스트
 *
 * @see SelectionState
 * @see HandleType
 */
object SelectionHandleCalculator {

    /**
     * 시각적 핸들 크기 (Material Design 권장: 24dp)
     *
     * 실제로 화면에 그려지는 원의 직경입니다.
     */
    val HANDLE_VISUAL_SIZE_DP = 24.dp

    /**
     * 핸들 터치 영역 반지름 (Android 최소 터치 영역: 48dp -> 반지름 24dp)
     *
     * 사용자가 터치 시 핸들로 인식되는 영역의 반지름입니다.
     * 시각적 크기보다 크게 설정하여 터치 정확도를 높입니다.
     */
    val HANDLE_TOUCH_RADIUS_DP = 24.dp

    /**
     * 핸들과 선택 영역 사이 수직 간격 (4dp)
     *
     * Selection bounds 하단에서 핸들 중심까지의 거리입니다.
     */
    val HANDLE_OFFSET_DP = 4.dp

    /**
     * 시작 핸들 위치 계산
     *
     * ## 계산 방법
     * - Range: bounds.left, bounds.bottom + HANDLE_OFFSET
     * - MultiRange: 첫 번째 Paragraph의 bounds.left, bounds.bottom + HANDLE_OFFSET
     * - Hidden: previousRange 또는 previousMultiRange에서 추출
     * - None: null 반환 (핸들 표시 안 함)
     *
     * ## 좌표계
     * - 입력: SelectionState.bounds (화면 좌표, RectF)
     * - 출력: Offset (Compose 화면 좌표)
     *
     * @param selectionState 현재 선택 상태
     * @param density Compose Density (dp -> px 변환용)
     * @return 시작 핸들 중심 좌표, null이면 핸들 표시 안 함
     */
    fun calculateStartHandlePosition(
        selectionState: SelectionState,
        density: Density
    ): Offset? {
        return when (selectionState) {
            is SelectionState.Range -> with(density) {
                Offset(
                    selectionState.bounds.left,
                    selectionState.bounds.bottom + HANDLE_OFFSET_DP.toPx()
                )
            }
            is SelectionState.MultiRange -> with(density) {
                // 첫 번째 Paragraph의 bounds 사용
                selectionState.boundsPerParagraph.values.firstOrNull()?.let { bounds ->
                    Offset(bounds.left, bounds.bottom + HANDLE_OFFSET_DP.toPx())
                }
            }
            is SelectionState.Hidden -> {
                // previousRange 또는 previousMultiRange에서 추출
                selectionState.previousRange?.let {
                    with(density) {
                        Offset(it.bounds.left, it.bounds.bottom + HANDLE_OFFSET_DP.toPx())
                    }
                } ?: selectionState.previousMultiRange?.let { multi ->
                    with(density) {
                        multi.boundsPerParagraph.values.firstOrNull()?.let { bounds ->
                            Offset(bounds.left, bounds.bottom + HANDLE_OFFSET_DP.toPx())
                        }
                    }
                }
            }
            SelectionState.None -> null
        }
    }

    /**
     * 끝 핸들 위치 계산
     *
     * ## 계산 방법
     * - Range: bounds.right, bounds.bottom + HANDLE_OFFSET
     * - MultiRange: 마지막 Paragraph의 bounds.right, bounds.bottom + HANDLE_OFFSET
     * - Hidden: previousRange 또는 previousMultiRange에서 추출
     * - None: null 반환 (핸들 표시 안 함)
     *
     * ## 좌표계
     * - 입력: SelectionState.bounds (화면 좌표, RectF)
     * - 출력: Offset (Compose 화면 좌표)
     *
     * @param selectionState 현재 선택 상태
     * @param density Compose Density (dp -> px 변환용)
     * @return 끝 핸들 중심 좌표, null이면 핸들 표시 안 함
     */
    fun calculateEndHandlePosition(
        selectionState: SelectionState,
        density: Density
    ): Offset? {
        return when (selectionState) {
            is SelectionState.Range -> with(density) {
                Offset(
                    selectionState.bounds.right,
                    selectionState.bounds.bottom + HANDLE_OFFSET_DP.toPx()
                )
            }
            is SelectionState.MultiRange -> with(density) {
                // 마지막 Paragraph의 bounds 사용
                selectionState.boundsPerParagraph.values.lastOrNull()?.let { bounds ->
                    Offset(bounds.right, bounds.bottom + HANDLE_OFFSET_DP.toPx())
                }
            }
            is SelectionState.Hidden -> {
                selectionState.previousRange?.let {
                    with(density) {
                        Offset(it.bounds.right, it.bounds.bottom + HANDLE_OFFSET_DP.toPx())
                    }
                } ?: selectionState.previousMultiRange?.let { multi ->
                    with(density) {
                        multi.boundsPerParagraph.values.lastOrNull()?.let { bounds ->
                            Offset(bounds.right, bounds.bottom + HANDLE_OFFSET_DP.toPx())
                        }
                    }
                }
            }
            SelectionState.None -> null
        }
    }

    /**
     * 시작 핸들 히트 테스트
     *
     * 터치 좌표가 시작 핸들의 터치 영역 내에 있는지 확인합니다.
     *
     * ## 히트 판정 기준
     * - 터치 좌표와 핸들 중심 사이 거리 <= HANDLE_TOUCH_RADIUS_DP
     *
     * @param touchPosition 터치 좌표 (Compose 화면 좌표)
     * @param selectionState 현재 선택 상태
     * @param density Compose Density
     * @return 터치가 시작 핸들에 히트했으면 true
     */
    fun isStartHandleHit(
        touchPosition: Offset,
        selectionState: SelectionState,
        density: Density
    ): Boolean {
        val handleCenter = calculateStartHandlePosition(selectionState, density)
            ?: return false
        val touchRadiusPx = with(density) { HANDLE_TOUCH_RADIUS_DP.toPx() }
        return getDistance(touchPosition, handleCenter) <= touchRadiusPx
    }

    /**
     * 끝 핸들 히트 테스트
     *
     * 터치 좌표가 끝 핸들의 터치 영역 내에 있는지 확인합니다.
     *
     * ## 히트 판정 기준
     * - 터치 좌표와 핸들 중심 사이 거리 <= HANDLE_TOUCH_RADIUS_DP
     *
     * @param touchPosition 터치 좌표 (Compose 화면 좌표)
     * @param selectionState 현재 선택 상태
     * @param density Compose Density
     * @return 터치가 끝 핸들에 히트했으면 true
     */
    fun isEndHandleHit(
        touchPosition: Offset,
        selectionState: SelectionState,
        density: Density
    ): Boolean {
        val handleCenter = calculateEndHandlePosition(selectionState, density)
            ?: return false
        val touchRadiusPx = with(density) { HANDLE_TOUCH_RADIUS_DP.toPx() }
        return getDistance(touchPosition, handleCenter) <= touchRadiusPx
    }

    /**
     * 히트된 핸들 타입 반환
     *
     * 터치 좌표가 어느 핸들에 히트했는지 판별합니다.
     *
     * ## 우선순위
     * - START 핸들 우선 체크 (겹칠 경우 START 우선)
     * - END 핸들 체크
     * - 둘 다 아니면 null
     *
     * @param touchPosition 터치 좌표 (Compose 화면 좌표)
     * @param selectionState 현재 선택 상태
     * @param density Compose Density
     * @return 히트된 HandleType, 없으면 null
     */
    fun getHitHandleType(
        touchPosition: Offset,
        selectionState: SelectionState,
        density: Density
    ): HandleType? {
        // START 핸들 우선 체크 (겹칠 경우)
        if (isStartHandleHit(touchPosition, selectionState, density)) {
            return HandleType.START
        }
        if (isEndHandleHit(touchPosition, selectionState, density)) {
            return HandleType.END
        }
        return null
    }

    /**
     * 시작 핸들의 바 렌더링에 사용할 bounds 반환
     *
     * ## 반환 값
     * - Range: selectionState.bounds (단일 Paragraph)
     * - MultiRange: 첫 번째 Paragraph의 bounds (boundsPerParagraph.values.firstOrNull())
     * - Hidden(Range): previousRange.bounds
     * - Hidden(MultiRange): previousMultiRange.boundsPerParagraph.values.firstOrNull()
     * - None: null (핸들 표시 안 함)
     *
     * ## 설계 근거
     * - 기존 calculateStartHandlePosition()과 동일한 로직 패턴
     * - MultiRange에서 boundsPerParagraph.values.firstOrNull() 사용
     * - LinkedHashMap이므로 삽입 순서(= Paragraph 순서) 보장
     *
     * @param selectionState 현재 선택 상태
     * @return 시작 핸들의 바 렌더링에 사용할 Rectangle2D, null이면 핸들 표시 안 함
     *
     * DOCUNOTE-149 Stage 3 (D5): 반환 타입 `android.graphics.RectF?` → `Rectangle2D?` 변경
     * (SelectionState.Range/MultiRange 의 bounds 가 Rectangle2D 보유)
     */
    fun getStartHandleBounds(selectionState: SelectionState): Rectangle2D? {
        return when (selectionState) {
            is SelectionState.Range -> selectionState.bounds
            is SelectionState.MultiRange ->
                selectionState.boundsPerParagraph.values.firstOrNull()
            is SelectionState.Hidden -> {
                selectionState.previousRange?.bounds
                    ?: selectionState.previousMultiRange?.boundsPerParagraph?.values?.firstOrNull()
            }
            SelectionState.None -> null
        }
    }

    /**
     * 끝 핸들의 바 렌더링에 사용할 bounds 반환
     *
     * ## 반환 값
     * - Range: selectionState.bounds (단일 Paragraph이므로 동일)
     * - MultiRange: 마지막 Paragraph의 bounds (boundsPerParagraph.values.lastOrNull())
     * - Hidden(Range): previousRange.bounds
     * - Hidden(MultiRange): previousMultiRange.boundsPerParagraph.values.lastOrNull()
     * - None: null (핸들 표시 안 함)
     *
     * ## 설계 근거
     * - 기존 calculateEndHandlePosition()과 동일한 로직 패턴
     * - MultiRange에서 boundsPerParagraph.values.lastOrNull() 사용
     * - LinkedHashMap이므로 삽입 순서(= Paragraph 순서) 보장
     *
     * @param selectionState 현재 선택 상태
     * @return 끝 핸들의 바 렌더링에 사용할 Rectangle2D, null이면 핸들 표시 안 함
     *
     * DOCUNOTE-149 Stage 3 (D5): 반환 타입 `android.graphics.RectF?` → `Rectangle2D?` 변경
     */
    fun getEndHandleBounds(selectionState: SelectionState): Rectangle2D? {
        return when (selectionState) {
            is SelectionState.Range -> selectionState.bounds
            is SelectionState.MultiRange ->
                selectionState.boundsPerParagraph.values.lastOrNull()
            is SelectionState.Hidden -> {
                selectionState.previousRange?.bounds
                    ?: selectionState.previousMultiRange?.boundsPerParagraph?.values?.lastOrNull()
            }
            SelectionState.None -> null
        }
    }

    /**
     * 두 점 사이의 거리 계산 (유클리드 거리)
     *
     * @param p1 첫 번째 점
     * @param p2 두 번째 점
     * @return 두 점 사이의 거리 (px)
     */
    private fun getDistance(p1: Offset, p2: Offset): Float {
        val dx = p1.x - p2.x
        val dy = p1.y - p2.y
        return sqrt(dx * dx + dy * dy)
    }
}
