package com.starpiece.docunote.presentation.rendering

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint

/**
 * 커서 렌더러
 *
 * 책임:
 * - 텍스트 커서 수직 라인 렌더링
 * - 깜박임 애니메이션 관리
 * - 커서 가시성 상태 관리
 *
 * MVP Phase 1 간소화:
 * - 단순 수직 라인 커서
 * - 기본 깜박임 (500ms 주기)
 * - 고정된 색상 (검은색) 및 두께 (2px)
 *
 * Phase 2+ 추가:
 * - 커서 스타일 (블록, 밑줄, 세로선)
 * - 커서 색상 설정 가능
 * - 커서 두께 조정
 * - 부드러운 애니메이션 효과
 *
 * 사용 예:
 * ```kotlin
 * val cursorRenderer = CursorRenderer()
 * cursorRenderer.startBlink()
 * // 렌더링 루프에서
 * cursorRenderer.render(canvas, cursorX, cursorY, cursorHeight)
 * ```
 *
 * @see TextRenderer
 * @see RenderingPipeline
 */
class CursorRenderer {

    // 깜박임 애니메이터
    private var blinkAnimator: ValueAnimator? = null

    // 커서 가시성 (깜박임 상태)
    @Volatile
    private var cursorVisible: Boolean = true

    // 커서 색상 (MVP: 고정값, Phase 2: 설정 가능)
    private val cursorColor: Int = 0xFF000000.toInt()  // 검은색

    // 커서 두께 (픽셀)
    private val cursorStrokeWidth: Float = 2f

    // 깜박임 주기 (밀리초)
    private val blinkPeriodMs: Long = 500L

    /**
     * 커서 렌더링
     *
     * 지정된 위치에 커서를 수직 라인으로 렌더링합니다.
     * 깜박임 상태에 따라 렌더링 여부가 결정됩니다.
     *
     * @param canvas Android Canvas 객체
     * @param x 커서 X 좌표 (픽셀, 화면 좌표계)
     * @param y 커서 상단 Y 좌표 (픽셀, 화면 좌표계)
     * @param height 커서 높이 (픽셀)
     *
     * MVP 간소화:
     * - 단순 수직 라인 (drawLine)
     * - 깜박임 OFF 상태에서는 렌더링하지 않음
     *
     * Phase 2+ 개선:
     * - 블록 커서 (drawRect)
     * - 밑줄 커서 (하단 라인)
     * - 커서 애니메이션 효과 (페이드 인/아웃)
     *
     * 주의:
     * - cursorVisible이 false인 경우 렌더링하지 않습니다.
     * - y는 커서 상단 위치이며, 하단은 y + height입니다.
     */
    fun render(canvas: Canvas, x: Float, y: Float, height: Float) {
        // 깜박임 OFF 상태에서는 렌더링하지 않음
        if (!cursorVisible) {
            return
        }

        // 커서 Paint 생성
        val paint = createCursorPaint()

        // 수직 라인 그리기
        // (x, y) → (x, y + height)
        canvas.drawLine(x, y, x, y + height, paint)
    }

    /**
     * 깜박임 시작
     *
     * 500ms 주기로 cursorVisible을 토글하는 애니메이터를 시작합니다.
     * 이미 실행 중인 애니메이터가 있으면 먼저 정리합니다.
     *
     * MVP 간소화:
     * - ValueAnimator를 사용한 단순 토글
     * - 고정 주기 (500ms)
     *
     * Phase 2+ 개선:
     * - 부드러운 페이드 애니메이션
     * - 설정 가능한 깜박임 주기
     * - 타이핑 중 깜박임 중단 (UX 개선)
     *
     * 주의:
     * - 이 메서드는 UI Thread에서 호출되어야 합니다.
     * - 실제로는 RenderingEngine에서 invalidate 요청이 필요합니다.
     */
    fun startBlink() {
        // 기존 애니메이터 정리
        stopBlink()

        // ValueAnimator 생성 (0 → 1 반복)
        blinkAnimator = ValueAnimator.ofInt(0, 1).apply {
            duration = blinkPeriodMs  // 500ms 주기
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART

            addUpdateListener {
                // 깜박임 토글
                cursorVisible = !cursorVisible

                // MVP: 실제로는 RenderingEngine에 invalidate 요청 필요
                // Phase 2: onCursorBlinkListener?.onBlink()
            }

            start()
        }
    }

    /**
     * 깜박임 중지
     *
     * 실행 중인 애니메이터를 중지하고 정리합니다.
     * 커서는 visible 상태로 리셋됩니다.
     *
     * 용도:
     * - 포커스 상실 시
     * - 문서 닫기 시
     * - 텍스트 선택 중 (커서 숨김)
     */
    fun stopBlink() {
        blinkAnimator?.cancel()
        blinkAnimator = null
        cursorVisible = true  // 중지 후 visible 상태로 리셋
    }

    /**
     * 커서 즉시 표시
     *
     * 깜박임 상태를 무시하고 커서를 즉시 visible 상태로 만듭니다.
     * 텍스트 입력 시 사용자에게 즉각적인 피드백을 제공합니다.
     *
     * 용도:
     * - 키 입력 시
     * - 커서 이동 시
     */
    fun showImmediately() {
        cursorVisible = true
    }

    /**
     * 커서 즉시 숨김
     *
     * 깜박임 상태를 무시하고 커서를 즉시 invisible 상태로 만듭니다.
     *
     * 용도:
     * - 텍스트 선택 중
     * - 포커스 상실 시
     */
    fun hide() {
        cursorVisible = false
    }

    /**
     * 현재 가시성 상태 반환
     *
     * @return true if cursor is visible, false otherwise
     */
    fun isVisible(): Boolean = cursorVisible

    /**
     * 커서 Paint 생성
     *
     * 커서 렌더링에 사용할 Paint 객체를 생성합니다.
     *
     * MVP 고정 속성:
     * - 색상: 검은색 (0xFF000000)
     * - 두께: 2픽셀
     * - 스타일: STROKE (라인)
     *
     * Phase 2 설정 가능:
     * - color: 사용자 설정
     * - strokeWidth: 사용자 설정
     * - style: FILL (블록 커서)
     */
    private fun createCursorPaint(): Paint {
        return Paint().apply {
            color = cursorColor
            strokeWidth = cursorStrokeWidth
            style = Paint.Style.STROKE  // 라인 스타일
            isAntiAlias = true  // 부드러운 라인
        }
    }

    /**
     * 리소스 정리
     *
     * 커서 렌더러 사용 종료 시 호출됩니다.
     * 애니메이터를 정리합니다.
     *
     * 용도:
     * - Activity/Fragment onDestroy
     * - ViewModel onCleared
     */
    fun cleanup() {
        stopBlink()
    }
}

/**
 * 커서 깜박임 리스너 (Phase 2+)
 *
 * 커서 깜박임 상태 변경 시 알림을 받습니다.
 * RenderingEngine에서 자동 invalidate를 구현할 때 사용합니다.
 */
interface CursorBlinkListener {
    /**
     * 커서 깜박임 상태 변경 시 호출
     *
     * @param visible 현재 커서 가시성
     */
    fun onCursorBlink(visible: Boolean)
}
