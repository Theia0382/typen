package com.starpiece.docunote.domain.editor

import com.starpiece.docunote.domain.editor.model.CursorPosition
import com.starpiece.docunote.domain.layout.CoordinateSystem
import com.starpiece.docunote.domain.layout.LayoutEngine
import com.starpiece.docunote.domain.layout.PositionCalculator
import com.starpiece.docunote.domain.layout.PositionCalculatorImpl
import com.starpiece.docunote.domain.layout.model.Rectangle2D
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 커서 표시 및 애니메이션 관리
 *
 * 텍스트 편집 중 커서 표시와 깜빡임 애니메이션을 담당합니다.
 * 편집 로직(TextEditorEngine)과 독립적으로 동작합니다.
 *
 * MVP Phase 1:
 * - 기본 깜빡임 애니메이션 (500ms 주기)
 * - 커서 위치 표시
 *
 * Phase 2 추가:
 * - 선택 영역 핸들 표시
 * - 커서 색상 커스터마이징
 *
 * 사용 예시:
 * ```kotlin
 * val cursorManager = CursorManager()
 * cursorManager.showCursor()
 *
 * // 커서 위치 변경 시
 * cursorManager.updatePosition(newPosition)
 *
 * // 렌더링 시
 * val cursorRect = cursorManager.getCursorRect(positionCalculator, layoutEngine)
 * if (cursorRect != null && cursorManager.isCurrentlyVisible()) {
 *     canvas.drawRect(cursorRect, cursorPaint)
 * }
 * ```
 */
class CursorManager {

    // 현재 커서 위치
    private var cursorPosition: CursorPosition? = null

    // 커서 가시성 (깜빡임으로 토글됨)
    private var isVisible: Boolean = true

    // 깜빡임 애니메이션 Job
    private var blinkJob: Job? = null

    // 깜빡임 주기 (밀리초)
    private val blinkIntervalMs: Long = 500L

    // 렌더링 필요 콜백 (UI Module에서 설정)
    private var renderCallback: (() -> Unit)? = null

    /**
     * 커서 표시 및 깜빡임 시작
     */
    fun showCursor() {
        isVisible = true
        startBlinking()
    }

    /**
     * 커서 숨김 및 깜빡임 중지
     */
    fun hideCursor() {
        isVisible = false
        stopBlinking()
    }

    /**
     * 커서 위치 업데이트
     *
     * 위치가 변경되면 즉시 표시하고 깜빡임을 재시작합니다.
     *
     * Phase 1.5 변경:
     * - CursorPosition이 Paragraph 기반으로 단순화됨 (run 필드 제거)
     *
     * @param position 새 커서 위치
     */
    fun updatePosition(position: CursorPosition) {
        cursorPosition = position
        isVisible = true // 위치 변경 시 즉시 표시
        restartBlinking()
    }

    /**
     * 현재 커서 위치 반환
     *
     * @return 현재 커서 위치 또는 null
     */
    fun getPosition(): CursorPosition? = cursorPosition

    /**
     * 깜빡임 시작
     *
     * 500ms 주기로 커서를 표시/숨김 토글합니다.
     */
    fun startBlinking() {
        stopBlinking() // 기존 Job 정리

        blinkJob = CoroutineScope(Dispatchers.Main).launch {
            while (isActive) {
                delay(blinkIntervalMs)
                isVisible = !isVisible
                // 렌더링 트리거
                renderCallback?.invoke()
            }
        }
    }

    /**
     * 깜빡임 중지
     */
    fun stopBlinking() {
        blinkJob?.cancel()
        blinkJob = null
    }

    /**
     * 깜빡임 재시작 (위치 변경 시)
     *
     * 커서를 즉시 표시 상태로 설정하고 깜빡임을 재시작합니다.
     */
    private fun restartBlinking() {
        stopBlinking()
        isVisible = true
        startBlinking()
    }

    /**
     * 커서 렌더링을 위한 화면 좌표 사각형 반환
     *
     * LayoutEngine과 PositionCalculator를 사용하여
     * 커서의 화면 좌표를 계산합니다.
     *
     * MVP 간소화:
     * - Paragraph 시작점에 커서 표시
     * - 2px 너비, Paragraph 높이
     *
     * Phase 2 개선:
     * - Run 및 offset 정밀도 지원
     * - 정확한 문자 위치에 커서 표시
     *
     * @param positionCalculator 좌표 변환기
     * @param layoutEngine 레이아웃 엔진
     * @return 커서 표시 위치 (화면 좌표) 또는 null (커서 위치 미설정 시)
     */
    fun getCursorRect(
        positionCalculator: PositionCalculator,
        layoutEngine: LayoutEngine
    ): Rectangle2D? {
        val pos = cursorPosition ?: return null

        // 1. Paragraph 경계 가져오기
        val paragraphBounds = layoutEngine.getParagraphBounds(pos.paragraph)

        // 2. MVP: Paragraph 시작점에 커서 표시
        //    Phase 2: Run 및 offset 정밀도 지원
        val cursorX_EMU = paragraphBounds.left
        val cursorY_EMU = paragraphBounds.top

        // 3. EMU → 화면 픽셀 변환
        val screenCoord = positionCalculator.documentToScreenPixel(cursorX_EMU, cursorY_EMU)

        // 4. 커서 사각형 반환 (2px 너비, Paragraph 높이)
        val screenDensity = if (positionCalculator is PositionCalculatorImpl) {
            positionCalculator.screenDensity
        } else {
            320f // 기본값
        }
        val cursorHeight = CoordinateSystem.emuToPixel(
            paragraphBounds.height,
            screenDensity
        )

        return Rectangle2D(
            screenCoord.x,
            screenCoord.y,
            screenCoord.x + 2f, // 2px 너비
            screenCoord.y + cursorHeight
        )
    }

    /**
     * 커서가 현재 표시 상태인지 확인
     *
     * 깜빡임 애니메이션으로 인해 가시성이 토글됩니다.
     *
     * @return 현재 표시 상태이면 true
     */
    fun isCurrentlyVisible(): Boolean = isVisible

    /**
     * 렌더링 필요 콜백 설정
     *
     * UI Module에서 설정하여 커서 깜빡임 시 화면을 갱신합니다.
     *
     * @param callback 렌더링 콜백
     */
    fun setRenderCallback(callback: () -> Unit) {
        renderCallback = callback
    }

    /**
     * 리소스 정리
     *
     * ViewModel의 onCleared()에서 호출하여
     * 깜빡임 애니메이션을 중지합니다.
     */
    fun release() {
        stopBlinking()
        renderCallback = null
    }
}
