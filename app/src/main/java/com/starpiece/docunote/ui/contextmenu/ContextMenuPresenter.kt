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
     * Context Menu 표시 위치 계산
     *
     * 선택 영역 위쪽에 메뉴를 표시하되,
     * 화면 밖으로 나가지 않도록 자동 조정합니다.
     *
     * 위치 계산 알고리즘:
     * 1. 기본 위치: 선택 영역 중앙 위쪽 (top - menuHeight - 10px)
     * 2. 화면 경계 검사:
     *    - 왼쪽 경계: x < 10 → x = 10
     *    - 오른쪽 경계: x + menuWidth > screenWidth - 10 → x = screenWidth - menuWidth - 10
     *    - 위쪽 경계: y < 10 → 선택 영역 아래로 (bottom + 10)
     *    - 아래쪽 경계: y + menuHeight > screenHeight - 10 → y = screenHeight - menuHeight - 10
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
        // 1. 기본 위치: 선택 영역 중앙 위쪽
        var x = selectionBounds.centerX() - menuWidth / 2f
        var y = selectionBounds.top - menuHeight - 10f  // 10px 간격

        Log.d(TAG, "calculateMenuPosition: initial position=($x, $y), selectionBounds=$selectionBounds")

        // 2. 화면 경계 검사 및 조정

        // 왼쪽 경계
        if (x < 10f) {
            x = 10f
            Log.d(TAG, "  → Adjusted for left boundary: x=$x")
        }

        // 오른쪽 경계
        if (x + menuWidth > screenWidth - 10f) {
            x = screenWidth - menuWidth - 10f
            Log.d(TAG, "  → Adjusted for right boundary: x=$x")
        }

        // 위쪽 경계 (메뉴가 화면 밖으로 나가면 선택 영역 아래로)
        if (y < 10f) {
            y = selectionBounds.bottom + 10f
            Log.d(TAG, "  → Adjusted for top boundary (moved below): y=$y")
        }

        // 아래쪽 경계
        if (y + menuHeight > screenHeight - 10f) {
            y = screenHeight - menuHeight - 10f
            Log.d(TAG, "  → Adjusted for bottom boundary: y=$y")
        }

        val finalPosition = PointF(x, y)
        Log.d(TAG, "calculateMenuPosition: final position=$finalPosition")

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
