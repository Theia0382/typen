package com.starpiece.docunote.ui.contextmenu

import android.graphics.PointF
import android.graphics.RectF
import android.util.Log
import com.starpiece.docunote.domain.editor.SelectionManager
import com.starpiece.docunote.domain.layout.PositionCalculator

/**
 * Context Menu 표시 위치 계산 및 Presenter 로직 (DOCUNOTE-33 Phase 2)
 *
 * MVP Pattern의 Presenter 역할:
 * - View와 Model 사이의 비즈니스 로직 처리
 * - 선택 영역 좌표 → 화면 좌표 변환
 * - 메뉴 표시 위치 계산 (화면 경계 검사 포함)
 *
 * 설계 문서: 방안 C 구현 계획 Section 3.2
 *
 * @property positionCalculator 좌표 변환 담당 (문서 EMU ↔ 화면 픽셀)
 * @property selectionManager 선택 영역 관리
 *
 * 사용 예시:
 * ```kotlin
 * val presenter = ContextMenuPresenter(positionCalculator, selectionManager)
 *
 * // 선택 영역 bounds 가져오기
 * val selectionBounds = presenter.getSelectionBounds()
 *
 * // 메뉴 표시 위치 계산
 * val position = presenter.calculateMenuPosition(
 *     selectionBounds = selectionBounds,
 *     menuWidth = 200,
 *     menuHeight = 150,
 *     screenWidth = 1920,
 *     screenHeight = 1080
 * )
 * // → PointF(x=860, y=450) // 선택 영역 위쪽, 화면 경계 내
 * ```
 */
class ContextMenuPresenter(
    private val positionCalculator: PositionCalculator,
    private val selectionManager: SelectionManager
) {

    /**
     * Context Menu 표시 위치 계산 (DOCUNOTE-88 Stage 22: Enhanced Boundary-Aware Positioning)
     *
     * 선택 영역 위쪽에 메뉴를 표시하되,
     * 화면 밖으로 나가지 않도록 자동 조정합니다.
     *
     * 위치 계산 알고리즘:
     * 1. 기본 위치: 선택 영역 중앙 위쪽 (top - menuHeight - margin)
     * 2. 화면 경계 검사 및 조정 (16px margin):
     *    - 왼쪽 경계: x < margin → x = margin
     *    - 오른쪽 경계: x + menuWidth > screenWidth - margin → x = screenWidth - menuWidth - margin
     *    - 위쪽 경계: y < margin → 선택 영역 아래로 (bottom + margin)
     *    - 아래쪽 경계: y + menuHeight > screenHeight - margin → y = screenHeight - menuHeight - margin
     * 3. 최종 위치가 화면 내에 있는지 검증
     *
     * Stage 22 개선사항:
     * - 안전 여백 증가: 10px → 16px (터치 편의성 향상)
     * - 위치 검증 로직 추가 (최종 bounds 확인)
     * - 상세 로깅 (디버깅 용이성)
     *
     * @param selectionBounds 선택 영역 화면 좌표 (RectF, 픽셀)
     * @param menuWidth 메뉴 너비 (픽셀)
     * @param menuHeight 메뉴 높이 (픽셀)
     * @param screenWidth 화면 너비 (픽셀)
     * @param screenHeight 화면 높이 (픽셀)
     * @return 메뉴 표시 위치 (PointF, 픽셀)
     */
    fun calculateMenuPosition(
        selectionBounds: RectF,
        menuWidth: Int,
        menuHeight: Int,
        screenWidth: Int,
        screenHeight: Int
    ): PointF {
        // Stage 22: 안전 여백 증가 (10px → 16px)
        val safeMargin = 16f

        // 1. 기본 위치: 선택 영역 중앙 위쪽
        var x = selectionBounds.centerX() - menuWidth / 2f
        var y = selectionBounds.top - menuHeight - safeMargin

        Log.d(TAG, "[Stage 22] calculateMenuPosition: initial position=($x, $y)")
        Log.d(TAG, "[Stage 22]   selectionBounds=$selectionBounds")
        Log.d(TAG, "[Stage 22]   menuSize=($menuWidth x $menuHeight)")
        Log.d(TAG, "[Stage 22]   screenSize=($screenWidth x $screenHeight)")

        // 2. 화면 경계 검사 및 조정

        // 왼쪽 경계
        if (x < safeMargin) {
            Log.d(TAG, "[Stage 22]   → Left boundary exceeded (x=$x < $safeMargin)")
            x = safeMargin
            Log.d(TAG, "[Stage 22]   → Adjusted x=$x")
        }

        // 오른쪽 경계
        val rightBoundary = screenWidth - menuWidth - safeMargin
        if (x + menuWidth > screenWidth - safeMargin) {
            Log.d(TAG, "[Stage 22]   → Right boundary exceeded (x + width=${x + menuWidth} > ${screenWidth - safeMargin})")
            x = rightBoundary.coerceAtLeast(safeMargin)  // 메뉴가 너무 크면 최소 margin 유지
            Log.d(TAG, "[Stage 22]   → Adjusted x=$x")
        }

        // 위쪽 경계 (메뉴가 화면 밖으로 나가면 선택 영역 아래로)
        if (y < safeMargin) {
            Log.d(TAG, "[Stage 22]   → Top boundary exceeded (y=$y < $safeMargin)")
            y = selectionBounds.bottom + safeMargin
            Log.d(TAG, "[Stage 22]   → Moved below selection: y=$y")
        }

        // 아래쪽 경계
        val bottomBoundary = screenHeight - menuHeight - safeMargin
        if (y + menuHeight > screenHeight - safeMargin) {
            Log.d(TAG, "[Stage 22]   → Bottom boundary exceeded (y + height=${y + menuHeight} > ${screenHeight - safeMargin})")
            y = bottomBoundary.coerceAtLeast(safeMargin)  // 메뉴가 너무 크면 최소 margin 유지
            Log.d(TAG, "[Stage 22]   → Adjusted y=$y")
        }

        val finalPosition = PointF(x, y)

        // 3. Stage 22: 최종 위치 검증
        val finalRight = x + menuWidth
        val finalBottom = y + menuHeight
        val isWithinBounds = (x >= 0 && finalRight <= screenWidth &&
                              y >= 0 && finalBottom <= screenHeight)

        Log.d(TAG, "[Stage 22] calculateMenuPosition: final position=$finalPosition")
        Log.d(TAG, "[Stage 22]   final bounds: (${x}, ${y}) - (${finalRight}, ${finalBottom})")
        Log.d(TAG, "[Stage 22]   within screen: $isWithinBounds")

        if (!isWithinBounds) {
            Log.w(TAG, "[Stage 22] WARNING: Menu may be partially off-screen!")
            Log.w(TAG, "[Stage 22]   This can happen if menu is larger than available screen space")
        }

        return finalPosition
    }

    /**
     * 현재 선택 영역의 화면 좌표 bounds 반환
     *
     * SelectionManager에서 문서 좌표(EMU) bounds를 가져와서
     * PositionCalculator로 화면 좌표(픽셀)로 변환합니다.
     *
     * @return 선택 영역의 화면 좌표 bounds (RectF), 선택이 없으면 null
     */
    fun getSelectionBounds(): RectF? {
        // 1. SelectionManager에서 문서 좌표 bounds 가져오기
        val documentBounds = selectionManager.getSelectionBounds() ?: run {
            Log.w(TAG, "getSelectionBounds: No selection")
            return null
        }

        // 2. 문서 좌표 → 화면 좌표 변환 (Rectangle2D → RectF)
        val screenBounds = positionCalculator.documentToScreenRect(documentBounds)

        Log.d(TAG, "getSelectionBounds: documentBounds=$documentBounds → screenBounds=$screenBounds")

        // 3. Rectangle2D → RectF 변환
        return screenBounds.toAndroidRectF()
    }

    companion object {
        private const val TAG = "ContextMenuPresenter"
    }
}
